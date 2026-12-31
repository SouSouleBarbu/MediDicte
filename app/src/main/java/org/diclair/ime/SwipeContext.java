package org.diclair.ime;

import java.io.*;
import java.util.*;
import java.util.regex.*;
import java.text.Normalizer;

/** Local, immutable context. Candidate generation is independent of these three signals. */
final class SwipeContext {
  static final int PHRASE=1, MEDICAL=2, VOICE=4;
  static final int DEFAULTS=PHRASE|MEDICAL;
  static final String[] KEYS={"ctxPhrase","ctxMedical","ctxVoice"};
  static boolean enabled(int i){return (DEFAULTS & (1<<i))!=0;}
  private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{M}]+");
  private static final Pattern END=Pattern.compile("[.!?;…\\r\\n]");
  private static String clean(String s){
    return Normalizer.normalize(s.toLowerCase(Locale.FRENCH),Normalizer.Form.NFC);
  }
  static Set<String> spoken(String text){
    if(text==null||text.isEmpty())return Collections.emptySet();
    Matcher m=WORD.matcher(clean(text.substring(Math.max(0,text.length()-3000))));
    Set<String> tokens=new HashSet<>();
    while(m.find())if(m.end()-m.start()>=5)tokens.add(m.group());
    return Collections.unmodifiableSet(tokens);
  }
  static final class Hint {
    final String x,y;
    final int kind,mask;
    final Set<String> spoken;
    Hint(String left,Set<String> voice,int options){
      mask=options&7;
      spoken=(mask&VOICE)==0?Collections.emptySet():voice;
      String prev="-",last="-";
      int domain=0;
      if((mask&3)!=0&&left!=null&&!left.isEmpty()){
        String tail=clean(left.substring(Math.max(0,left.length()-140)));
        Matcher boundary=END.matcher(tail);
        int start=0;
        while(boundary.find())start=boundary.end();
        Matcher m=WORD.matcher(tail).region(start,tail.length());
        boolean chart=false,rx=false;
        while(m.find()){
          prev=last;last=m.group();
          if(CHART.contains(last))chart=true;
          if(MEDICATION.contains(last))rx=true;
        }
        if((mask&MEDICAL)!=0){
          String pair=prev+" "+last;
          if(RX.contains(pair)||rx||chart&&("sous".equals(last)||"reçoit".equals(last)))domain=2;
          else if(CLINIC.contains(pair)||chart)domain=1;
        }
      }
      x=prev;y=last;kind=domain;
    }
    boolean empty(){return kind==0&&((mask&PHRASE)==0||y.equals("-"))&&spoken.isEmpty();}
  }

  private static Set<String> words(String list){return new HashSet<>(Arrays.asList(list.split("\\|")));}
  private static final Set<String> RX=words("traitement par|actuellement sous|prescription de|prise de|administration de|traité par|traitée par|mise sous|mis sous|recevant du|sous traitement|association de|posologie de");
  private static final Set<String> CLINIC=words("présente une|on retrouve|apparition de|recherche de|faveur de|présence de|absence de|bilan de|présentait une|apparition d|pour une|diagnostic de|un tableau|une suspicion");
  private static final Set<String> CHART=words("patient|patiente|clinique|hospitalisé|hospitalisée|symptômes|diagnostic|antécédents|examen|consultation|douleur|bilan|suspicion|auscultation|urgence|urgences|ordonnance|échographie|radiographie|scanner|irm|biologie|ecg|chirurgie|opératoire|hospitalisation|infirmière|symptôme");
  private static final Set<String> MEDICATION=words("médicament|médicaments|posologie|prescrit|prescrite|prescription|injection|perfusion|administration|traité|traitée|dose|comprimé|comprimés|gélules|mg");

  private final long[] keys;
  private final byte[] weights;
  private final Set<String> medical,drugs;
  private static Set<String> read(File f)throws IOException{
    HashSet<String> s=new HashSet<>();
    try(BufferedReader r=new BufferedReader(new InputStreamReader(new FileInputStream(f),"UTF-8"))){
      for(String w;(w=r.readLine())!=null;)s.add(w);
    }
    return s;
  }
  SwipeContext(File home)throws IOException{
    this(new FileInputStream(new File(home,"grams.bin")),read(new File(home,"clinical.txt")),read(new File(home,"substances.txt")));
  }
  SwipeContext(InputStream data,Set<String> medical,Set<String> drugs)throws IOException{
    this.medical=medical;this.drugs=drugs;
    try(DataInputStream d=new DataInputStream(new BufferedInputStream(data,65536))){
      int n=d.readInt();
      if(n<0||n>500000)throw new IOException("Taille des fréquences");
      keys=new long[n];weights=new byte[n];
      for(int i=0;i<n;i++){
        keys[i]=d.readLong();weights[i]=d.readByte();
        if(i>0&&keys[i-1]>=keys[i])throw new IOException("Index des fréquences");
      }
      if(d.read()!=-1)throw new IOException("Format des fréquences");
    }
  }
  static long code(String s){
    long h=0;
    for(int i=0;i<s.length();i++)h=1000003L*h+s.charAt(i);
    return h;
  }
  private double weight(String key){
    int q=Arrays.binarySearch(keys,code(key));
    return q<0?0:(weights[q]&255)/51.;
  }
  double bonus(Hint h,String w){
    double b=0;
    if((h.mask&PHRASE)!=0&&!h.y.equals("-")){
      String suffix=" "+h.y+" "+w;
      b=.44*Math.min(6,.76*weight("-"+suffix)+(h.x.equals("-")?0:.85*weight(h.x+suffix)));
    }
    if(h.kind==2&&drugs.contains(w))b+=2.8;
    else if(h.kind==1&&medical.contains(w))b+=1.15;
    if(h.spoken.contains(w))b+=1.75;
    return Math.min(4,b);
  }
  // The rescue result retains priority when no contextual evidence separates the candidates.
  SwipeModel.Result apply(SwipeModel.Pool p,Hint hint){
    if(hint==null||hint.empty()||p.words.length<2)return p.firstThree();
    String[] best=new String[Math.min(3,p.words.length)];
    double[] score=new double[best.length];
    Arrays.fill(score,Double.NEGATIVE_INFINITY);
    for(int i=0;i<p.words.length;i++){
      double s=p.scores[i]+bonus(hint,p.words[i]);
      for(int j=0;j<best.length;j++)if(s>score[j]){
        for(int k=best.length-1;k>j;k--){best[k]=best[k-1];score[k]=score[k-1];}
        best[j]=p.words[i];score[j]=s;break;
      }
    }
    return new SwipeModel.Result(best,p.warning||score[0]-score[1]<=.5||!p.words[0].equals(best[0]));
  }
}
