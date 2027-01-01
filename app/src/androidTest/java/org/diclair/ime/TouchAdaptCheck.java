package org.diclair.ime;

import android.app.Instrumentation;
import android.content.*;
import android.content.res.AssetManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import java.io.*;
import java.util.*;
import java.util.concurrent.FutureTask;

/** Synthetic drift and held-out gesture replays. No live editor, journal or learned profile. */
final class TouchAdaptCheck implements Azerty.Host {
  private static final String[] COMMON="bonjour merci maison voiture demain jardin travail famille partir manger soleil musique cadeau voyage".split(" ");
  private static final String[] MEDICAL="patient tension diabète douleur migraine fièvre toux infection asthme allergie rhume fracture examen vaccin".split(" ");
  private static final String[] TRAIN="livre salut ami vélo hiver carte train matin".split(" ");
  private static final class Score {
    int n,before,after,gain,loss;
    void add(boolean a,boolean b){
      n++;if(a)before++;if(b)after++;if(!a&&b)gain++;if(a&&!b)loss++;
    }
    void add(String target,String[] a,String[] b){
      add(a.length>0&&target.equals(a[0]),b.length>0&&target.equals(b[0]));
    }
    @Override public String toString(){return n+","+before+","+after+","+gain+","+loss;}
  }
  private static void require(boolean valid,String message){
    if(!valid)throw new AssertionError(message);
  }
  private final Context context;
  private final Azerty board;
  private String emitted;
  private TouchAdaptCheck(Context target){
    context=new ContextWrapper(target){
      @Override public SharedPreferences getSharedPreferences(String name,int mode){
        return super.getSharedPreferences("touch_check_"+name,mode);
      }
    };
    context.getSharedPreferences(TouchStore.FILE,0).edit().clear().apply();
    board=new Azerty(context,this);
    board.prefs.edit().clear().apply();
    board.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    board.layout(0,0,1080,board.getMeasuredHeight());
  }
  @Override public void action(String value){emitted=value;}
  @Override public void glide(float[] coords,int shift){throw new AssertionError("Unexpected swipe");}
  private void start(int type,int flags){
    EditorInfo field=new EditorInfo();field.inputType=type;field.imeOptions=flags;
    board.start(field,false);
  }
  private Azerty.Key key(char c){
    for(Azerty.Key k:board.keys)if(k.title.equals(String.valueOf(c)))return k;
    throw new AssertionError("Missing test key");
  }
  private String tap(char letter,float dx,float dy){
    Azerty.Key k=key(letter);
    float x=(k.rect.centerX()+dx*board.pitch)*board.sx,y=(k.rect.centerY()+dy*152.5f)*board.sy;
    emitted=null;
    long down=SystemClock.uptimeMillis();
    for(int a:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
      MotionEvent ev=MotionEvent.obtain(down,down+(a==MotionEvent.ACTION_UP?40:0),a,x,y,0);
      try{board.onTouchEvent(ev);}finally{ev.recycle();}
    }
    return emitted;
  }
  private void type(String[] words,String domain,Bundle out){
    Random random=new Random(4927);
    Score letters=new Score(),whole=new Score();
    for(String word:words){
      boolean before=true,after=true;
      // Tap every letter, including repetitions. The test measures base keys, not accent choices.
      String keys=java.text.Normalizer.normalize(word,java.text.Normalizer.Form.NFD).replaceAll("[^a-z]","");
      for(char c:keys.toCharArray()){
        Azerty.Key k=key(c);
        float sign=k.rect.centerX()<540?1:-1;
        float x=k.rect.centerX()+board.pitch*(sign*.18f+.24f*(float)random.nextGaussian());
        float y=k.rect.centerY()+152.5f*(.10f+.14f*(float)random.nextGaussian());
        Azerty.Key raw=board.hit(x,y);
        // Freeze both models throughout the benchmark.
        Azerty.Key corrected=board.tapTarget(raw,x,y,false);
        letters.add(k==raw,k==corrected);before&=k==raw;after&=k==corrected;
        x=k.rect.centerX();y=k.rect.centerY();
        require(board.tapTarget(board.hit(x,y),x,y,false)==k,"Centered tap changed");
      }
      whole.add(before,after);
    }
    require(letters.after>letters.before,"Synthetic drift not reduced");
    out.putString("touch_tap_"+domain,whole.toString());
    out.putString("touch_letters_"+domain,letters.toString());
  }
  private void keyboard(Bundle out){
    int text=InputType.TYPE_CLASS_TEXT;
    SharedPreferences data=context.getSharedPreferences(TouchStore.FILE,0);
    try{
      start(text,0);
      require("r".equals(tap('e',.56f,0)),"Cold start");
      for(int i=0;i<48;i++){
        tap("azerqsdf".charAt(i%8),.18f,.10f);
        tap("uiopjklm".charAt(i%8),-.18f,.10f);
      }
      require("e".equals(tap('e',.56f,0))&&"i".equals(tap('i',-.56f,0)),"Tap integration");
      require("e".equals(tap('e',0,.54f)),"Vertical adaptation");
      type(COMMON,"courant",out);type(MEDICAL,"medical",out);
      start(text,0);
      Map<String,?> saved=data.getAll();
      require(!saved.isEmpty(),"Aggregate persistence");
      board.prefs.edit().putBoolean("touchAdapt",false).apply();
      require("r".equals(tap('e',.56f,0)),"Disabled switch");
      require(board.adaptSwipe(path("ami",.2f,.1f),false)==null,"Disabled swipe");
      board.prefs.edit().putBoolean("touchAdapt",true).apply();
      for(int[] mode:new int[][]{{text,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING},
          {text|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,0},{text|InputType.TYPE_TEXT_VARIATION_PASSWORD,0},
          {text|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,0}}){
        start(mode[0],mode[1]);
        require("r".equals(tap('e',.56f,0)),"Protected field changed");
        tap('e',.12f,0);require(board.adaptSwipe(path("ami",.2f,.1f),false)==null,"Protected swipe");
      }
      start(text,0);
      require(data.getAll().equals(saved),"Protected field reached the model");
      board.prefs.edit().putBoolean("wide",true).apply();board.build();
      require("r".equals(tap('e',.56f,0)),"Inset profiles mixed");
      board.prefs.edit().putBoolean("wide",false).apply();board.build();
      require("e".equals(tap('e',.56f,0)),"Profile not restored");
      float[] original=path("ami",.20f,.1f);
      for(int i=0;i<48;i++){
        TouchStore.Gesture g=board.adaptSwipe(original.clone(),false);
        board.confirmSwipe(g,"ami");
      }
      float[] changed=original.clone();
      TouchStore.Gesture pending=board.adaptSwipe(changed,false);
      require(!Arrays.equals(original,changed),"Swipe feedback not applied");
      TouchStore.reset(context);
      board.confirmSwipe(pending,"ami");
      require("r".equals(tap('e',.56f,0))&&data.getAll().isEmpty(),"Reset failed");
    }finally{
      data.edit().clear().apply();board.prefs.edit().clear().apply();
    }
  }
  private static float[] path(String word,float dx,float dy){
    String letters=SwipeMotion.fold(word);
    int last=(letters.length()-1)*8;
    float[] points=new float[3*(last+1)];
    for(int i=0;i<=last;i++){
      int j=Math.min(i/8,letters.length()-2),a=letters.charAt(j)-'a',b=letters.charAt(j+1)-'a';
      float f=(i-j*8)/8f;
      points[3*i]=(float)(108*((1-f)*SwipeMotion.X[a]+f*SwipeMotion.X[b]+dx));
      points[3*i+1]=(float)(108*((1-f)*SwipeMotion.Y[a]+f*SwipeMotion.Y[b])+161*dy);
      points[3*i+2]=i*10;
    }
    return points;
  }
  private static String[] recognize(Context c,float[] p)throws IOException{
    return Glide.rank(Glide.pool(c,p,SwipeModel.Profile.NONE),null).words;
  }
  private static void gestures(Context c,String[] words,String domain,Bundle out)throws IOException{
    TouchAdapt trained=new TouchAdapt(),control=new TouchAdapt();
    for(int i=0;i<48;i++){
      String w=TRAIN[i%TRAIN.length];
      trained.confirm(new TouchAdapt.Ends(path(w,.2f,.10f),SwipeModel.Profile.NONE),w);
      control.confirm(new TouchAdapt.Ends(path(w,0,0),SwipeModel.Profile.NONE),w);
    }
    Score score=new Score();
    for(String w:words){
      float[] centered=path(w,0,0),check=centered.clone();
      require(!control.adjust(check)&&Arrays.equals(centered,check),"No-drift profile changed path");
      float[] raw=path(w,.2f,.10f),adapted=raw.clone();
      require(trained.adjust(adapted),"Synthetic gesture did not adapt");
      score.add(w,recognize(c,raw),recognize(c,adapted));
    }
    out.putString("touch_swipe_"+domain,score.toString());
  }
  private static BufferedReader file(AssetManager assets,String name)throws IOException{
    return new BufferedReader(new InputStreamReader(assets.open("personalReplay/"+name+".tsv"),"UTF-8"));
  }
  private static void replay(Instrumentation test,Bundle out)throws IOException{
    AssetManager assets=test.getContext().getAssets();
    String[] available=assets.list("personalReplay");
    if(available==null||available.length==0){out.putString("touch_replay","SKIP_PRIVATE_FIXTURES");return;}
    Map<String,String> labels=new HashMap<>();
    Map<String,float[]> paths=new HashMap<>();
    List<String[]> rows=new ArrayList<>();
    try(BufferedReader br=file(assets,"groups")){
      for(String line;(line=br.readLine())!=null;){
        String[] parts=line.split("\t");
        if("1".equals(parts[3]))rows.add(parts); // first attempts only
      }
    }
    try(BufferedReader br=file(assets,"gold")){
      for(String line;(line=br.readLine())!=null;){
        String[] parts=line.split("\t");labels.put(parts[0],parts[1]);
      }
    }
    try(BufferedReader br=file(assets,"gestures")){
      for(String line;(line=br.readLine())!=null;){
        StringTokenizer st=new StringTokenizer(line);
        String id=st.nextToken();int n=Integer.parseInt(st.nextToken());
        require(n>=2&&n<=4000,"Invalid trace");
        float[] p=new float[n*3];
        for(int j=0;j<p.length;j++)p[j]=Float.parseFloat(st.nextToken());
        paths.put(id,p);
      }
    }
    Context c=test.getTargetContext();
    for(boolean pixel:new boolean[]{true,false}){
      SwipeModel.Profile profile=pixel?SwipeModel.Profile.PIXEL:SwipeModel.Profile.SAMSUNG;
      String name=pixel?"pixel":"samsung";
      TouchAdapt model=new TouchAdapt();
      Set<String> train=new HashSet<>();
      int visible=0,accepted=0;
      // Only B/C prompts which could have been tapped in the visible choices.
      for(String[] r:rows){
        if(pixel!="P".equals(r[1])||!("B".equals(r[2])||"C".equals(r[2])))continue;
        float[] p=paths.get(r[0]);String w=labels.get(r[0]);train.add(w);
        String[] choices=Glide.replay(c,p,pixel);
        int pos=Arrays.asList(choices).indexOf(w);
        if(pos<0||pos>=3)continue;
        visible++;
        if(model.confirm(new TouchAdapt.Ends(p,profile),w))accepted++;
      }
      String frozen=model.encode();
      Score common=new Score(),medical=new Score();
      for(String[] r:rows){
        if(pixel!="P".equals(r[1])||!"D".equals(r[2]))continue;
        float[] p=paths.get(r[0]),copy=p.clone();
        String[] before=Glide.replay(c,p,pixel);
        String[] after=model.adjust(copy)?Glide.replay(c,copy,pixel):before;
        String target=labels.get(r[0]);
        require(!train.contains(target),"Hold-out overlaps training words");
        ("courant".equals(r[5])?common:medical).add(target,before,after);
      }
      require(train.size()==150&&common.n+medical.n==100&&frozen.equals(model.encode()),"Invalid split");
      out.putString("touch_train_"+name,train.size()+","+visible+","+accepted+","+
          model.dx(TouchAdapt.GLIDE_LIMIT)+","+model.dy(TouchAdapt.GLIDE_LIMIT));
      out.putString("touch_replay_"+name+"_courant",common.toString());
      out.putString("touch_replay_"+name+"_medical",medical.toString());
    }
  }

  static void run(Instrumentation test,Bundle out)throws Exception{
    out.putString("touch_columns","n,before,after,gain,loss");
    out.putString("touch_train_columns","n,visible,accepted,dx,dy");
    FutureTask<Void> ui=new FutureTask<>(()->{new TouchAdaptCheck(test.getTargetContext()).keyboard(out);return null;});
    test.runOnMainSync(ui);ui.get();
    gestures(test.getTargetContext(),COMMON,"courant",out);
    gestures(test.getTargetContext(),MEDICAL,"medical",out);
    replay(test,out);
    out.putString("touch_adapt","PASS");
  }
}
