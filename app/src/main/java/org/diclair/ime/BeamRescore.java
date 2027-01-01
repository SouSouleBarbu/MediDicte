package org.diclair.ime;

import ai.onnxruntime.OrtException;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;
import static org.diclair.ime.BeamDecoder.*;

/** Limited, forced-token second pass over spans in the greedy transcript.
 * The encoder isn't run again. No accepted hypothesis is applied here. */
final class BeamRescore {
  private static final int MAX_CALLS=96,MAX_TOKENS=18;
  private static final Pattern CORE=Pattern.compile("(?iu)^([^\\p{L}\\p{N}]*(?:[ldnmjtcs]['’])?)([\\p{L}][\\p{L}’'\\- ]{1,73})([^\\p{L}\\p{N}]*)$");
  private static final Pattern CANDIDATE=Pattern.compile("[\\p{L}][\\p{L}\\p{M}’'\\-]{1,39}(?: [\\p{L}][\\p{L}\\p{M}’'\\-]{1,30}){0,2}");

  // SentencePiece BPE vocabulary IDs give the ordering of merged pieces.
  // Used only to force a candidate, never for the normal acoustic path.
  static final class Tokenizer {
    final Map<String,Integer> ids=new HashMap<>();
    Tokenizer(String[] vocab){
      for(int i=0;i<BLANK;i++)if(vocab[i]!=null&&visible(vocab[i]))ids.put(vocab[i],i);
    }
    int[] encode(String text){
      text="▁"+Normalizer.normalize(text,Normalizer.Form.NFKC).replace(' ','▁');
      if(text.length()>64)return null;
      ArrayList<String> pieces=new ArrayList<>(text.length());
      for(int i=0;i<text.length();i++)pieces.add(text.substring(i,i+1));
      while(true){
        int rank=Integer.MAX_VALUE,best=-1;
        for(int i=0;i+1<pieces.size();i++){
          if(pieces.get(i+1).startsWith("▁"))continue;
          Integer id=ids.get(pieces.get(i)+pieces.get(i+1));
          if(id!=null&&id<rank){rank=id;best=i;}
        }
        if(best<0)break;
        pieces.set(best,pieces.get(best)+pieces.remove(best+1));
      }
      if(pieces.size()>MAX_TOKENS)return null;
      int[] result=new int[pieces.size()];
      for(int i=0;i<result.length;i++){
        Integer token=ids.get(pieces.get(i));
        if(token==null)return null;
        result[i]=token;
      }
      return result;
    }
  }

  private static final class Word {
    int first,last,offset;
    String spelling="";
  }

  static List<Word> spans(String[] vocab,List<Step> path,int from,int to,String greedy){
    List<Word> words=new ArrayList<>();Word w=null;
    for(int i=0;i<path.size();i++){
      int id=path.get(i).row.ids[0];
      if(id==BLANK||!visible(vocab[id]))continue;
      String piece=vocab[id];
      if(w==null||piece.startsWith("▁")){
        w=new Word();words.add(w);w.first=i;
      }
      w.last=i;w.spelling+=piece;
    }
    int start=0;
    for(Iterator<Word> it=words.iterator();it.hasNext();){
      Word item=it.next();
      int mid=(path.get(item.first).frame+path.get(item.last).frame+1)*Segments.STEP/2;
      if(mid<from||mid>=to||!item.spelling.startsWith("▁")){it.remove();continue;}
      item.spelling=item.spelling.substring(1);
      if(item.spelling.isEmpty()){it.remove();continue;}
      item.offset=greedy.indexOf(item.spelling,start);
      if(item.offset<0)return Collections.emptyList();
      start=item.offset+item.spelling.length();
    }
    return words;
  }
  private static final class Point {
    final int t,position,repeats;
    final float score;
    final State state;
    Point(int t,int position,int repeats,float score,State state){
      this.t=t;this.position=position;this.repeats=repeats;this.score=score;this.state=state;
    }
  }
  private static void place(Point[] top,Point p){
    int i=0;
    for(;i<top.length;i++){
      Point old=top[i];
      if(old==null)break;
      if(old.position==p.position&&old.t==p.t&&old.repeats==p.repeats){
        if(p.score<=old.score)return;
        System.arraycopy(top,i+1,top,i,top.length-i-1);
        top[top.length-1]=null;
        break;
      }
    }
    int k=0;
    while(k<top.length&&top[k]!=null&&top[k].score>=p.score)k++;
    if(k<top.length){System.arraycopy(top,k,top,k+1,top.length-k-1);top[k]=p;}
  }
  private static float align(Joint joint,Step start,int end,int frames,int[] tokens,float floor,
                             Engine.Options o,int limit)throws OrtException{
    // Keep at most two alignments for a forced token sequence. A blank is
    // allowed between its pieces. Every candidate must end at the same
    // observed frame as the original word, even if the last jump is zero.
    Point[] open={new Point(start.frame,0,start.repeats,0,start.state),null};
    float best=Float.NEGATIVE_INFINITY;
    for(int k=0;k<tokens.length+end-start.frame+1&&open[0]!=null;k++){
      Point[] next=new Point[2];
      for(Point p:open){
        if(p==null||p.t>=frames||p.score<floor||p.score<=best)continue;
        if(o.calls>=limit||Thread.currentThread().isInterrupted())return best;
        int previous=p.position==0?start.previous:tokens[p.position-1];
        int forced=p.position<tokens.length?tokens[p.position]:-1;
        Row row=joint.step(p.t,previous,p.state,forced);o.calls++;
        for(int emit=1;emit>=0;emit--){
          if(emit==1&&forced<0)continue;
          int id=emit==1?forced:BLANK;
          float score=p.score+(emit==1?row.forced:row.blank);
          if(score<floor||score<=best)continue;
          for(int d=0;d<5;d++){
            int jump=advance(id,d,p.repeats),t=p.t+jump;
            float cost=score+row.duration[d];
            if(t>end||cost<floor||cost<=best)continue;
            int pos=p.position+emit;
            if(t==end&&pos==tokens.length){best=cost;continue;}
            place(next,new Point(t,pos,jump==0?p.repeats+1:0,cost,emit==1?row.next:p.state));
          }
        }
      }
      open=next;
    }
    return best;
  }

  private static String caseLike(String original,String word){
    if(Character.isUpperCase(original.charAt(0))&&Character.isLowerCase(word.charAt(0)))
      return Character.toUpperCase(word.charAt(0))+word.substring(1);
    return word;
  }
  static List<String> propose(Joint joint,String[] vocab,List<Step> path,Engine.Options o,
                               Tokenizer bpe,int frames,int from,int to)throws OrtException{
    List<Word> words=spans(vocab,path,from,to,o.greedy);
    LinkedHashMap<String,Float> scores=new LinkedHashMap<>();
    int limit=o.calls+MAX_CALLS;
    for(int index=0;index<words.size();index++){
      Word w=words.get(index);
      for(int stop=Math.min(index+4,words.size()-1);stop>=index;stop--){
        if(o.calls>=limit||Thread.currentThread().isInterrupted())break;
        Word finalWord=words.get(stop);
        int after=finalWord.offset+finalWord.spelling.length();
        Matcher m=CORE.matcher(o.greedy.substring(w.offset,after));
        if(!m.matches())continue;
        String original=m.group(2);
        List<String> candidates=o.confusions.apply(original);
        if(candidates==null||candidates.isEmpty())continue;
        Step anchor=path.get(w.first),last=path.get(finalWord.last);
        int end=last.frame+advance(last.row.ids[0],last.row.jump,last.repeats);
        if(end-anchor.frame>32||finalWord.last-w.first>MAX_TOKENS)continue;
        float baseline=0;
        for(int i=w.first;i<=finalWord.last;i++){
          Row r=path.get(i).row;
          baseline+=r.logp[0]+r.duration[r.jump];
        }
        // A borderline alternative is enough to offer a review, not to
        // substitute it. Don't force variants with negligible evidence.
        float floor=baseline-4.6f;
        int tested=0;
        for(String candidate:candidates){
          if(o.calls>=limit||tested>=4||Thread.currentThread().isInterrupted())break;
          if(candidate==null||candidate.equalsIgnoreCase(original)||!CANDIDATE.matcher(candidate).matches())continue;
          String replacement=m.group(1)+caseLike(original,candidate)+m.group(3);
          int[] tokens=bpe.encode(replacement);
          if(tokens==null||tokens.length>limit-o.calls)continue;
          tested++;
          float value=align(joint,anchor,end,frames,tokens,floor,o,limit);
          o.rescored++;
          if(value>=floor){
            String phrase=o.greedy.substring(0,w.offset)+replacement+o.greedy.substring(after);
            scores.put(phrase,value-baseline);
          }
        }
      }
    }
    List<String> result=new ArrayList<>(scores.keySet());
    result.sort((a,b)->Float.compare(scores.get(b),scores.get(a)));
    return result.subList(0,Math.min(3,result.size()));
  }
}
