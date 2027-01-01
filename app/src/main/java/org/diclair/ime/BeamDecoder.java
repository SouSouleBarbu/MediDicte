package org.diclair.ime;

import ai.onnxruntime.OrtException;
import java.util.*;

/** Step-synchronous TDT search. Multiple paths may have reached different
 * acoustic frames. Both heads contribute log probabilities to path scores. */
final class BeamDecoder {
  static final int BLANK=8192, DURATION=8193, N=8;
  static final class State {
    final float[] h=new float[1280],c=new float[1280];
  }
  interface Joint {
    Row step(int frame,int previous,State state,int forced)throws OrtException;
  }
  static final class Row {
    final State next;
    final int[] ids=new int[N];
    final float[] logp=new float[N],duration=new float[5];
    final int jump;
    final float blank,forced;
    private static float partition(float[] v,int start,int stop,float max){
      double sum=0;
      // Contributions below this threshold have combined mass < 0.00002.
      for(int i=start;i<stop;i++){
        float delta=v[i]-max;
        if(delta>=-20)sum+=Math.exp(delta);
      }
      return (float)(max+Math.log(sum));
    }
    Row(float[] logits,State next,int requested){
      this.next=next;
      Arrays.fill(logp,Float.NEGATIVE_INFINITY);
      for(int i=0;i<=BLANK;i++){
        float v=logits[i];
        if(v<=logp[N-1])continue;
        int j=N-1;
        while(j>0&&v>logp[j-1]){
          logp[j]=logp[j-1];ids[j]=ids[j-1];j--;
        }
        logp[j]=v;ids[j]=i;
      }
      float z=partition(logits,0,DURATION,logp[0]);
      for(int i=0;i<N;i++)logp[i]-=z;
      blank=logits[BLANK]-z;
      forced=requested<0?Float.NEGATIVE_INFINITY:logits[requested]-z;
      int best=0;
      for(int i=1;i<5;i++)if(logits[DURATION+i]>logits[DURATION+best])best=i;
      float normal=partition(logits,DURATION,DURATION+5,logits[DURATION+best]);
      for(int i=0;i<5;i++)duration[i]=logits[DURATION+i]-normal;
      jump=best;
    }
  }

  static final class Step {
    final int frame,repeats,previous;
    final Row row;
    final State state;
    Step(int frame,int repeats,int previous,State state,Row row){
      this.frame=frame;this.repeats=repeats;this.previous=previous;this.state=state;this.row=row;
    }
  }
  static boolean visible(String piece){
    return !piece.startsWith("<|")&&!piece.equals("<unk>")&&!piece.equals("<pad>");
  }
  static int advance(int token,int duration,int repeats){
    return duration==0&&(token==BLANK||repeats>=9)?1:duration;
  }
  private static final class Piece {
    final int id,frame,count;
    final Piece before;
    final long hash;
    Piece(Piece before,int id,int frame){
      this.before=before;this.id=id;this.frame=frame;
      count=before==null?1:before.count+1;
      hash=(before==null?17:before.hash)*1000003L+id;
    }
    boolean same(Piece other){
      if(this==other)return true;
      if(other==null||hash!=other.hash||count!=other.count)return false;
      for(Piece a=this,b=other;a!=b;a=a.before,b=b.before)if(a.id!=b.id||a.frame!=b.frame)return false;
      return true;
    }
  }
  private static final class Path {
    int t,repeats,boosted;
    int previous=BLANK;
    float score;
    State state;
    Piece last;
    String tail="";
    boolean baseline=true;
    boolean same(Path other){
      return t==other.t&&repeats==other.repeats&&
          (last==null?other.last==null:last.same(other.last));
    }
    String render(String[] vocab,int from,int to){
      if(last==null)return "";
      Piece[] pieces=new Piece[last.count];
      for(Piece p=last;p!=null;p=p.before)pieces[p.count-1]=p;
      Engine.Words words=new Engine.Words(from,to);
      for(Piece p:pieces)if(visible(vocab[p.id]))words.add(vocab[p.id],p.frame);
      return words.finish();
    }
  }
  private static final class Top {
    final Path[] values;
    int count;
    Top(int width){values=new Path[width];}
    boolean fits(float score){
      return count<values.length||score>values[count-1].score;
    }
    void add(Path path){
      if(!fits(path.score))return;
      for(int i=0;i<count;i++){
        if(!values[i].same(path))continue;
        if(values[i].score>=path.score)return;
        System.arraycopy(values,i+1,values,i,count-i-1);
        count--;break;
      }
      int i=Math.min(count,values.length-1);
      while(i>0&&path.score>values[i-1].score){values[i]=values[i-1];i--;}
      values[i]=path;
      if(count<values.length)count++;
    }
  }

  private static void branch(Path old,Row row,int token,float logp,int duration,
                             BiasGlossary.Match boost,Top next){
    float credit=boost==null?0:boost.reward;
    float score=old.score+logp+row.duration[duration]+credit;
    if(!next.fits(score))return;
    int jump=advance(token,duration,old.repeats);
    Path p=new Path();p.score=score;p.t=old.t+jump;p.repeats=jump==0?old.repeats+1:0;
    p.state=token==BLANK?old.state:row.next;
    p.previous=token==BLANK?old.previous:token;
    p.last=token==BLANK?old.last:new Piece(old.last,token,old.t);
    p.tail=boost==null?old.tail:boost.tail;
    p.boosted=old.boosted+(credit>0?1:0);
    p.baseline=old.baseline&&token==row.ids[0]&&jump==advance(token,row.jump,old.repeats);
    next.add(p);
  }

  private static Top decode(Joint joint,String[] vocab,int frames,List<Step> reference,
                            Engine.Options o,BiasGlossary glossary)throws OrtException{
    int width=o.usedBeam;
    Top active=new Top(width);
    Path start=new Path();start.state=reference.get(0).state;active.add(start);
    for(int depth=0;depth<frames*10;depth++){
      if(Thread.currentThread().isInterrupted())break;
      boolean done=true;
      Top next=new Top(width);
      for(int i=0;i<active.count;i++){
        Path p=active.values[i];
        if(p.t>=frames){next.add(p);continue;}
        done=false;
        Row row;
        if(p.baseline&&depth<reference.size())row=reference.get(depth).row;
        else{
          row=joint.step(p.t,p.previous,p.state,-1);
          o.calls++;
        }
        for(int k=0;k<N;k++){
          int id=row.ids[k];float delta=row.logp[k]-row.logp[0];
          if(delta < -3.2f)break;
          BiasGlossary.Match boost=glossary==null||id==BLANK||!visible(vocab[id])?null:
              glossary.advance(p.tail,vocab[id],o.intensity,delta);
          branch(p,row,id,row.logp[k],row.jump,boost,next);
          if(width==1)continue;
          for(int d=0;d<5;d++){
            if(d==row.jump||delta+row.duration[d]-row.duration[row.jump]<-2.7f)continue;
            branch(p,row,id,row.logp[k],d,boost,next);
          }
        }
      }
      active=next;
      if(done||active.count==0)break;
    }
    return active;
  }

  static String search(Joint joint,String[] vocab,int frames,int from,int to,
                        Engine.Options o,BiasGlossary glossary,BeamSafety safety,
                        BeamRescore.Tokenizer tokenizer)throws OrtException{
    ArrayList<Step> reference=new ArrayList<>(Math.max(frames,0));
    int t=0,repeats=0,previous=BLANK,uncertain=0,veryClose=0;
    State state=new State();
    Engine.Words words=new Engine.Words(from,to);
    while(t<frames){
      if(Thread.currentThread().isInterrupted())return "";
      Row row=joint.step(t,previous,state,-1);o.calls++;
      reference.add(new Step(t,repeats,previous,state,row));
      int token=row.ids[0];
      float gap=row.logp[0]-row.logp[1];
      if(gap<1.6f)uncertain++;
      if(gap<.5f)veryClose++;
      if(token!=BLANK){
        previous=token;
        state=row.next;
        if(visible(vocab[token]))words.add(vocab[token],t);
      }
      int jump=advance(token,row.jump,repeats);
      repeats=jump==0?repeats+1:0;t+=jump;
    }
    String base=o.greedy=words.finish();
    if(base.isEmpty()||reference.isEmpty())return base;
    o.uncertain=uncertain>0;
    o.usedBeam=o.beam!=0?o.beam:uncertain==0?1:
        veryClose>=2&&frames<=95?5:3;
    String result=base;
    LinkedHashSet<String> choices=new LinkedHashSet<>();
    if(o.usedBeam>1||glossary!=null){
      Top ranked=decode(joint,vocab,frames,reference,o,glossary);
      if(Thread.currentThread().isInterrupted())return "";
      for(int i=0;i<ranked.count;i++){
        Path p=ranked.values[i];
        if(p.t<frames)continue;
        String text=p.render(vocab,from,to);
        if(text.isEmpty())continue;
        if(i==0){
          result=text;o.boosted=p.boosted;
        }
        if(!text.equals(base))choices.add(text);
      }
      if(!base.equals(result)&&safety.review(base,result)){
        o.review=true;result=base;
      }
    }
    if(o.confusions!=null&&tokenizer!=null&&choices.size()<8){
      List<String> ambiguous=BeamRescore.propose(joint,vocab,reference,o,tokenizer,frames,from,to);
      if(!ambiguous.isEmpty()){
        choices.addAll(ambiguous);o.review=true;result=base;
      }
    }
    if(Thread.currentThread().isInterrupted())return "";
    if(!result.equals(base))choices.add(base);
    choices.remove(result);
    o.alternatives=choices.toArray(new String[0]);
    return result;
  }
}
