package org.diclair.ime;

import java.io.*;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Only promotes a visible alternative for a similar correction. Never invents a word. */
final class PersonalRanker {
  static final int LIMIT=512, STEPS=24;
  private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{M}’'\\-]{2,60}");
  private static final class Choice {
    final String rejected,chosen;
    final int domain;
    final short[] path;
    Choice(String a,String b,int d,short[] p){rejected=a;chosen=b;domain=d;path=p;}
  }
  private final ArrayList<Choice> history=new ArrayList<>();
  private static String key(String word){
    if(word==null||!WORD.matcher(word).matches())return "";
    return Normalizer.normalize(word.toLowerCase(Locale.FRENCH),Normalizer.Form.NFC);
  }
  // Arc-length resampling ignores timing, duplicate samples and pauses. Coordinates in board pixels.
  static short[] path(float[] raw){
    if(raw==null||raw.length<6||raw.length%3!=0||raw.length>15000)return null;
    int n=raw.length/3;
    double[] cumulative=new double[n];
    for(int i=0;i<n;i++){
      float x=raw[3*i],y=raw[3*i+1];
      if(!(x>=-200&&x<=1268&&y>=-200&&y<=660))return null;
      if(i!=0)cumulative[i]=cumulative[i-1]+Math.hypot(x-raw[3*i-3],y-raw[3*i-2]);
    }
    if(cumulative[n-1]<45)return null;
    short[] p=new short[STEPS*2];
    for(int j=0,k=1;j<STEPS;j++){
      double dist=cumulative[n-1]*j/(STEPS-1);
      while(k<n-1&&cumulative[k]<=dist)k++;
      double span=cumulative[k]-cumulative[k-1], alpha=span==0?1:(dist-cumulative[k-1])/span;
      for(int axis=0;axis<2;axis++){
        int i=k*3+axis;
        p[j*2+axis]=(short)Math.round(raw[i-3]+(raw[i]-raw[i-3])*alpha);
      }
    }
    return p;
  }
  private static double distance(short[] a,short[] b){
    double total=0;
    for(int i=0;i<STEPS*2;i+=2){
      int dx=a[i]-b[i],dy=a[i+1]-b[i+1];
      double d=(double)dx*dx+(double)dy*dy;
      if((i==0||i==2*STEPS-2)&&d>90*90)return Double.POSITIVE_INFINITY;
      total+=d;
    }
    return Math.sqrt(total/STEPS);
  }
  int size(){return history.size();}
  int forgetWord(String word){
    String target=key(word).replace('’','\'');
    if(target.isEmpty())return 0;
    int before=history.size();
    history.removeIf(h->target.equals(h.chosen.replace('’','\''))||
        target.equals(h.rejected.replace('’','\'')));
    return before-history.size();
  }
  boolean learn(float[] raw,String[] base,String target,int domain){
    return add(path(raw),base,target,domain);
  }
  boolean add(short[] p,String[] base,String target,int domain){
    if(p==null||p.length!=2*STEPS||base==null||base.length<2||domain<0||domain>2)return false;
    String a=key(base[0]),b=key(target);
    if(a.isEmpty()||b.isEmpty()||a.equals(b))return false;
    boolean visible=false;
    for(int i=1;i<Math.min(3,base.length);i++)if(key(base[i]).equals(b))visible=true;
    if(!visible)return false;
    // The latest explicit choice can undo a prior promotion in the same neighbourhood.
    history.removeIf(h->h.domain==domain&&distance(h.path,p)<=63&&
        ((h.chosen.equals(a)&&h.rejected.equals(b))||
         (h.rejected.equals(a)&&!h.chosen.equals(b))));
    history.add(new Choice(a,b,domain,p.clone()));
    if(history.size()>LIMIT)history.remove(0);
    return true;
  }
  String[] rank(float[] raw,String[] base,int domain){return order(path(raw),base,domain);}
  String[] order(short[] p,String[] base,int domain){
    if(p==null||p.length!=2*STEPS||base==null||base.length<2||history.isEmpty())return base;
    String a=key(base[0]);
    if(a.isEmpty())return base;
    int best=0;
    double bestScore=0,second=0;
    for(int i=1;i<Math.min(3,base.length);i++){
      String b=key(base[i]);
      if(b.isEmpty()||a.equals(b))continue;
      double score=0;int votes=0;
      for(Choice h:history){
        if(h.domain!=domain||!h.chosen.equals(b))continue;
        double d=distance(h.path,p);
        if(h.rejected.equals(a)&&d<=63)score+=1.8-d/90;
        else if(d<=40)votes++;
      }
      // A new competitor needs at least two independent explicit choices.
      if(votes>=2)score+=1.05;
      if(score>bestScore){second=bestScore;bestScore=score;best=i;}
      else if(score>second)second=score;
    }
    if(best==0||bestScore-second<0.7)return base;
    String[] changed=base.clone();
    System.arraycopy(base,0,changed,1,best);
    changed[0]=base[best];
    return changed;
  }
  byte[] encode()throws IOException{
    ByteArrayOutputStream bytes=new ByteArrayOutputStream();
    try(DataOutputStream out=new DataOutputStream(bytes)){
      out.writeInt(history.size());
      for(Choice h:history){
        out.writeUTF(h.rejected);out.writeUTF(h.chosen);out.writeByte(h.domain);
        for(short coord:h.path)out.writeShort(coord);
      }
    }
    return bytes.toByteArray();
  }
  static PersonalRanker decode(byte[] bytes)throws IOException{
    DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes));
    int n=in.readInt();
    if(n<0||n>LIMIT)throw new IOException();
    PersonalRanker ranker=new PersonalRanker();
    for(int i=0;i<n;i++){
      String a=in.readUTF(),b=in.readUTF();int d=in.readUnsignedByte();
      if(a.isEmpty()||b.isEmpty()||!key(a).equals(a)||!key(b).equals(b)||a.equals(b)||d>2)throw new IOException();
      short[] p=new short[STEPS*2];
      for(int j=0;j<p.length;j++)p[j]=in.readShort();
      ranker.history.add(new Choice(a,b,d,p));
    }
    if(in.read()!=-1)throw new IOException();
    return ranker;
  }
}
