package org.diclair.ime;

import java.util.Arrays;

/** Short-lived PCM only. No stream or file API. Calls may come from the UI or the inference thread. */
final class SpeechAudio {
  private short[] prior,tail;
  private long validUntil;
  private Object owner;
  private boolean permit;
  private static void wipe(short[] a){if(a!=null)Arrays.fill(a,(short)0);}
  synchronized void reset(){wipe(prior);prior=null;owner=null;permit=false;validUntil=0;cancel();}
  synchronized void cancel(){wipe(tail);tail=null;permit=false;}
  synchronized boolean available(Object field,long now){
    if(prior!=null&&(owner!=field||now>=validUntil))reset();
    return prior!=null;
  }
  synchronized boolean allow(Object field,long now){return permit=available(field,now);}
  synchronized void collect(Segments.Part part,int seconds){
    int n=Math.min(part.to-part.from,Math.min(10,seconds)*Engine.RATE);
    if(n<=0)return;
    int prefix=tail==null?0:Math.min(tail.length,Math.min(10,seconds)*Engine.RATE-n);
    short[] next=new short[n+prefix];
    if(prefix>0)System.arraycopy(tail,tail.length-prefix,next,0,prefix);
    System.arraycopy(part.audio,part.to-n,next,prefix,n);wipe(tail);tail=next;
  }
  synchronized short[] detach(){short[] a=tail;tail=null;return a;}
  synchronized void remember(Object field,short[] previous,long now,int expiry){
    reset();
    if(field==null||previous==null||expiry<=0){wipe(previous);return;}
    prior=previous;owner=field;validUntil=now+Math.min(expiry,90)*1000L;
  }
  synchronized Segments.Part withContext(Segments.Part p,long now){
    if(!permit||prior==null||p.from!=0||p.to!=p.audio.length||p.to>Engine.RATE*5||now>=validUntil)return null;
    int gap=Engine.RATE;
    short[] joined=Arrays.copyOf(prior,prior.length+gap+p.to);
    System.arraycopy(p.audio,0,joined,prior.length+gap,p.to);
    return new Segments.Part(joined,prior.length+gap/2,joined.length);
  }
  /** Reduce only internal very quiet runs over 1.2 s, keeping 600 ms and both edges intact. */
  static Segments.Part trim(Segments.Part p){
    if(p.from!=0||p.to!=p.audio.length||p.to<Engine.RATE*2)return p;
    int window=Engine.RATE/50,count=0,from=0,w=0;short[] result=null;
    for(int pos=0;pos+window<=p.to;pos+=window){
      long sum=0;
      for(int i=pos;i<pos+window;i++)sum+=(long)p.audio[i]*p.audio[i];
      if(sum<window*38L*38L){count++;continue;}
      int first=pos-count*window;
      if(count>60&&first>0){
        if(result==null)result=new short[p.to];
        int end=first+window*15;
        System.arraycopy(p.audio,from,result,w,end-from);
        w+=end-from;from=pos-window*15;
      }
      count=0;
    }
    if(result==null)return p;
    System.arraycopy(p.audio,from,result,w,p.to-from);w+=p.to-from;
    short[] made=Arrays.copyOf(result,w);wipe(result);
    return new Segments.Part(made,0,w);
  }
}
