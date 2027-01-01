package org.diclair.ime;

import ai.onnxruntime.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** UltiMed v2.1, NeMo TDT. All access, including close(), is on the inference thread. */
final class Engine implements AutoCloseable {
  static final int RATE = 16000;
  static final String[] FILES = {
    "nemo128.onnx", "encoder-model.int8.onnx", "decoder_joint-model.int8.onnx", "vocab.txt"
  };
  static final String[] SHA = {
    "a9fde1486ebfcc08f328d75ad4610c67835fea58c73ba57e3209a6f6cf019e9f",
    "d3b52eab89cb0358ed8b5b9562c475c2fbb8f102cec0d8aa99b34156513247fc",
    "6af91234ded61c8ebfd1ae92b8d40c6492d19eae598f246a6c2633420228da6d",
    "d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d"
  };
  static final long[] SIZES = {139764, 649431592, 18203490, 93939};
  private static final int BLANK = 8192, WIDTH = 1024, STATE = 1280;
  private static final Set<String> REQUESTED =
      new LinkedHashSet<>(Arrays.asList("outputs", "output_states_1", "output_states_2"));
  private final String[] tokens = new String[BLANK + 1];
  private final OrtEnvironment env = OrtEnvironment.getEnvironment();
  private OrtSession mel, encoder, decoder;

  /** One request, used and inspected only on the inference thread. Supply
   * immutable collections and replace them when a vocabulary changes. */
  static final class Options {
    final int beam,intensity;
    final Map<String,Float> phrases;
    final Set<String> medicines;
    java.util.function.Function<String,List<String>> confusions;
    String greedy="";
    String[] alternatives=new String[0];
    boolean review,uncertain;
    int usedBeam=1,calls,boosted,rescored;
    long decodeNanos,lexiconNanos;
    Options(int beam,int intensity,Map<String,Float> phrases,Set<String> medicines){
      this.beam=beam==0||beam==3||beam==5?beam:1;
      this.intensity=Math.max(0,Math.min(3,intensity));
      this.phrases=phrases==null?Collections.emptyMap():phrases;
      this.medicines=medicines==null?Collections.emptySet():medicines;
    }
    void reset(){
      greedy="";alternatives=new String[0];review=uncertain=false;
      usedBeam=1;calls=boosted=rescored=0;decodeNanos=lexiconNanos=0;
    }
  }
  private Map<String,Float> lastPhrases;
  private BiasGlossary glossary;
  // Only for alternating configurations in a multi-decode benchmark.
  private Map<String,Float> largestPhrases;
  private BiasGlossary largest;
  private Set<String> lastMedicines;
  private BeamSafety safety;
  private BeamRescore.Tokenizer tokenizer;

  Engine(File dir) throws Exception {
    try (BufferedReader in =
        new BufferedReader(
            new InputStreamReader(
                new FileInputStream(new File(dir, FILES[3])), StandardCharsets.UTF_8))) {
      for (String line; (line = in.readLine()) != null; ) {
        int i = line.lastIndexOf(' ');
        tokens[Integer.parseInt(line.substring(i + 1))] = line.substring(0, i);
      }
    }
    if (!"<blk>".equals(tokens[BLANK])) throw new IOException("Vocabulaire incompatible");
    try {
      mel = open(dir, 0, 1);
      decoder = open(dir, 2, 1);
      encoder = open(dir, 1, Math.min(4, Runtime.getRuntime().availableProcessors()));
    } catch (Exception | Error ex) {
      close();
      throw ex;
    }
  }

  private OrtSession open(File dir, int index, int threads) throws OrtException {
    try (OrtSession.SessionOptions opts = new OrtSession.SessionOptions()) {
      opts.setIntraOpNumThreads(threads);
      opts.setInterOpNumThreads(1);
      opts.setMemoryPatternOptimization(false);
      opts.setCPUArenaAllocator(false);
      opts.addConfigEntry("session.intra_op.allow_spinning", "0");
      opts.addConfigEntry("session.inter_op.allow_spinning", "0");
      opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT);
      return env.createSession(new File(dir, FILES[index]).getAbsolutePath(), opts);
    }
  }

  static boolean audible(short[] pcm, int n) {
    if (n < 4000) return false;
    int voiced = 0;
    for (int p = 0; p + 320 <= n; p += 320) {
      long power = 0;
      for (int j = p; j < p + 320; j++) power += (long) pcm[j] * pcm[j];
      if (power > 320L * 70 * 70 && ++voiced >= 5) return true;
    }
    return false;
  }

  private static OnnxTensor get(OrtSession.Result r, String key) {
    return (OnnxTensor) r.get(key).get();
  }

  String transcribe(short[] pcm, int n) throws OrtException {
    return transcribe(pcm,n,null);
  }

  String transcribe(Segments.Part part) throws OrtException {
    return transcribe(part,null);
  }

  String transcribe(Segments.Part part,Options option) throws OrtException {
    return infer(part.audio,part.audio.length,part.from,part.to,new Options[]{option})[0];
  }
  String transcribe(short[] pcm,int n,Options option) throws OrtException {
    return transcribeMany(pcm,n,new Options[]{option})[0];
  }
  String[] transcribeMany(short[] pcm,int n,Options[] options) throws OrtException {
    return infer(pcm,n,0,n,options);
  }
  private String[] infer(short[] pcm,int n,int from,int to,Options[] options) throws OrtException {
    if (from < 0 || from > to || to > n || n > Segments.WINDOW || n > pcm.length)
      throw new IllegalArgumentException("Fenêtre audio invalide");
    String[] outputs=new String[options.length];
    if(options.length==1){
      largestPhrases=null;largest=null;
      if(options[0]==null||options[0].intensity==0||options[0].phrases.isEmpty()){
        lastPhrases=null;glossary=null;
      }
    }
    Arrays.fill(outputs,"");
    for(Options o:options)if(o!=null)o.reset();
    if(outputs.length==0||!audible(pcm,n))return outputs;
    float[] wave = new float[n];
    for (int i = 0; i < n; i++) wave[i] = pcm[i] / 32768f;
    try (OnnxTensor audio =
            OnnxTensor.createTensor(env, FloatBuffer.wrap(wave), new long[] {1, n});
        OnnxTensor len = OnnxTensor.createTensor(env, new long[] {n})) {
      Map<String, OnnxTensor> inputs = new HashMap<>();
      inputs.put("waveforms", audio);
      inputs.put("waveforms_lens", len);
      try (OrtSession.Result m = mel.run(inputs)) {
        inputs.clear();
        inputs.put("audio_signal", get(m, "features"));
        inputs.put("length", get(m, "features_lens"));
        try (OrtSession.Result e = encoder.run(inputs)) {
          OnnxTensor enc = get(e, "outputs");
          int stride = (int) enc.getInfo().getShape()[2];
          int frames = (int) get(e, "encoded_lengths").getLongBuffer().get(0);
          FloatBuffer features=enc.getFloatBuffer();
          int end=to==n?Integer.MAX_VALUE:to;
          for(int k=0;k<options.length&&!Thread.currentThread().isInterrupted();k++){
            Options option=options[k];
            long start=System.nanoTime();
            if(option==null||option.beam==1&&(option.intensity==0||option.phrases.isEmpty())&&option.confusions==null){
              outputs[k]=decode(features,stride,Math.min(stride,frames),from,end,option);
              if(option!=null)option.greedy=outputs[k];
            }else{
              outputs[k]=search(features,stride,Math.min(stride,frames),from,end,option,options.length>1);
            }
            if(option!=null)option.decodeNanos=System.nanoTime()-start;
          }
          return outputs;
        }
      }
    } finally {
      Arrays.fill(wave, 0);
    }
  }

  private static int max(FloatBuffer values, int first, int end) {
    int idx = first;
    for (int i = first + 1; i < end; i++) if (values.get(i) > values.get(idx)) idx = i;
    return idx;
  }

  private String decode(FloatBuffer encoded, int stride, int frames, int from, int to,Options option)
      throws OrtException {
    float[] frame = new float[WIDTH], h = new float[STATE], c = new float[STATE];
    int prev = BLANK, repeats = 0;
    Words text = new Words(from, to);
    long[] shape = {2, 1, 640};
    Map<String, OnnxTensor> feed = new HashMap<>();
    try (OnnxTensor one = OnnxTensor.createTensor(env, new int[] {1})) {
      feed.put("target_length", one);
      for (int t = 0; t < frames; ) {
        if (Thread.currentThread().isInterrupted()) return "";
        for (int j = 0; j < WIDTH; j++) frame[j] = encoded.get(j * stride + t);
        try (OnnxTensor enc =
                OnnxTensor.createTensor(env, FloatBuffer.wrap(frame), new long[] {1, WIDTH, 1});
            OnnxTensor target = OnnxTensor.createTensor(env, new int[][] {{prev}});
            OnnxTensor hidden = OnnxTensor.createTensor(env, FloatBuffer.wrap(h), shape);
            OnnxTensor cell = OnnxTensor.createTensor(env, FloatBuffer.wrap(c), shape)) {
          feed.put("encoder_outputs", enc);
          feed.put("targets", target);
          feed.put("input_states_1", hidden);
          feed.put("input_states_2", cell);
          if(option!=null)option.calls++;
          try (OrtSession.Result r = decoder.run(feed, REQUESTED)) {
            FloatBuffer logits = get(r, "outputs").getFloatBuffer();
            int token = max(logits, 0, BLANK + 1);
            int jump = max(logits, BLANK + 1, BLANK + 6) - (BLANK + 1);
            if (token != BLANK) {
              prev = token;
              get(r, "output_states_1").getFloatBuffer().get(h);
              get(r, "output_states_2").getFloatBuffer().get(c);
              String piece = tokens[token];
              if (!piece.startsWith("<|") && !piece.equals("<unk>") && !piece.equals("<pad>"))
                text.add(piece, t);
            }
            if (jump == 0 && (token == BLANK || ++repeats >= 10)) jump = 1;
            if (jump > 0) repeats = 0;
            t += jump;
          }
        }
      }
    }
    return text.finish();
  }

  private String search(FloatBuffer encoded,int stride,int frames,int from,int to,Options o,boolean batch)
      throws OrtException {
    boolean bias=o.intensity>0&&!o.phrases.isEmpty();
    BiasGlossary current=null;
    if(bias){
      if(largestPhrases==o.phrases)current=largest;
      else if(lastPhrases==o.phrases)current=glossary;
      else{
        long start=System.nanoTime();
        current=new BiasGlossary(o.phrases);
        o.lexiconNanos+=System.nanoTime()-start;
        if(batch&&(largestPhrases==null||o.phrases.size()>=largestPhrases.size())){
          if(largestPhrases!=null){lastPhrases=largestPhrases;glossary=largest;}
          largestPhrases=o.phrases;largest=current;
        }else{lastPhrases=o.phrases;glossary=current;}
      }
    }
    if(safety==null||lastMedicines!=o.medicines){
      long start=System.nanoTime();
      safety=new BeamSafety(o.medicines);
      lastMedicines=o.medicines;
      o.lexiconNanos+=System.nanoTime()-start;
    }
    if(o.confusions!=null&&tokenizer==null){
      long start=System.nanoTime();
      tokenizer=new BeamRescore.Tokenizer(tokens);
      o.lexiconNanos+=System.nanoTime()-start;
    }
    try(Bridge bridge=new Bridge(encoded,stride)){
      return BeamDecoder.search(bridge,tokens,frames,from,to,o,current,safety,tokenizer);
    }
  }

  /** One inference, reusable tensor inputs. Output buffers are never shared
   * between decoder.run calls. The encoder features stay inside infer(). */
  private final class Bridge implements BeamDecoder.Joint,AutoCloseable {
    private final Map<String,OnnxTensor> feed=new HashMap<>();
    private final FloatBuffer encoded;
    private final int stride;
    private final FloatBuffer frame=direct(WIDTH),hidden=direct(STATE),cell=direct(STATE);
    private final IntBuffer target=ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer();
    private final float[] values=new float[BLANK+6];
    private int cached=-1;
    private FloatBuffer direct(int n){
      return ByteBuffer.allocateDirect(n*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }
    Bridge(FloatBuffer encoded,int stride)throws OrtException{
      this.encoded=encoded;this.stride=stride;
      boolean ready=false;
      try{
        feed.put("target_length",OnnxTensor.createTensor(env,new int[]{1}));
        feed.put("encoder_outputs",OnnxTensor.createTensor(env,frame,new long[]{1,WIDTH,1}));
        feed.put("targets",OnnxTensor.createTensor(env,target,new long[]{1,1}));
        feed.put("input_states_1",OnnxTensor.createTensor(env,hidden,new long[]{2,1,640}));
        feed.put("input_states_2",OnnxTensor.createTensor(env,cell,new long[]{2,1,640}));
        ready=true;
      }finally{if(!ready)close();}
    }
    @Override public BeamDecoder.Row step(int t,int previous,BeamDecoder.State state,int forced)throws OrtException{
      if(cached!=t){
        for(int j=0;j<WIDTH;j++)frame.put(j,encoded.get(j*stride+t));
        cached=t;
      }
      target.put(0,previous);
      hidden.clear();hidden.put(state.h);hidden.rewind();
      cell.clear();cell.put(state.c);cell.rewind();
      try(OrtSession.Result result=decoder.run(feed,REQUESTED)){
        get(result,"outputs").getFloatBuffer().get(values);
        BeamDecoder.State next=new BeamDecoder.State();
        get(result,"output_states_1").getFloatBuffer().get(next.h);
        get(result,"output_states_2").getFloatBuffer().get(next.c);
        return new BeamDecoder.Row(values,next,forced);
      }
    }
    @Override public void close(){
      for(OnnxTensor t:feed.values())t.close();
      frame.clear();hidden.clear();cell.clear();
      while(frame.hasRemaining())frame.put(0);
      while(hidden.hasRemaining())hidden.put(0);
      while(cell.hasRemaining())cell.put(0);
      Arrays.fill(values,0);
    }
  }

  // Keep complete words across overlapping windows. A word is assigned to the
  // half-open interval containing the centre of its emitted token frames.
  static final class Words {
    final int from, to;
    final StringBuilder output = new StringBuilder(), word = new StringBuilder();
    int first, last;

    Words(int from, int to) {
      this.from = from;
      this.to = to;
    }

    void add(String piece, int frame) {
      if (piece.startsWith("▁")) flush();
      if (word.length() == 0) first = frame;
      last = frame;
      word.append(piece);
    }

    private void flush() {
      int mid = (first + last + 1) * Segments.STEP / 2;
      if (mid >= from && mid < to) output.append(word);
      word.setLength(0);
    }

    String finish() {
      flush();
      return output.toString().replace('▁', ' ').trim();
    }
  }

  @Override
  public void close() {
    for (OrtSession s : new OrtSession[] {decoder, encoder, mel})
      if (s != null)
        try {
          s.close();
        } catch (OrtException ignored) {
        }
    decoder = null;
    encoder = null;
    mel = null;
    lastPhrases=null;glossary=null;lastMedicines=null;safety=null;tokenizer=null;
    largestPhrases=null;largest=null;
  }
}
