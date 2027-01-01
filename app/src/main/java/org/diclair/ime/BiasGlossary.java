package org.diclair.ime;

import java.util.*;
import java.util.regex.*;

/**
 * An ordered surface lexicon instead of a BPE-specific trie. Works with
 * competing segmentations of exactly the same word. Prefix lookup costs
 * O(log n) per plausible piece, independent of the number of descendants.
 */
final class BiasGlossary {
  static final class Entry implements Comparable<Entry>{
    final String text;
    final float weight;
    Entry(String s,float w){text=s;weight=w;}
    @Override public int compareTo(Entry o){return text.compareTo(o.text);}
  }
  static final class Match {
    final String tail;
    final float reward;
    Match(String tail,float reward){this.tail=tail;this.reward=reward;}
  }
  private final Entry[] entries;
  private static final Pattern SPACE=Pattern.compile("[\\s\\p{Z}]+");
  static String key(String value){
    return value.toLowerCase(Locale.FRANCE).replace('’','\'');
  }
  BiasGlossary(Map<String,Float> phrases){
    ArrayList<Entry> list=new ArrayList<>(phrases.size());
    for(Map.Entry<String,Float> e:phrases.entrySet()){
      if(e.getKey()==null||e.getValue()==null||e.getKey().length()>96)continue;
      float w=e.getValue();
      if(!(w>0)||!Float.isFinite(w))continue;
      String text=key(e.getKey().trim());
      if(text.indexOf(' ')>=0)text=SPACE.matcher(text).replaceAll(" ");
      if(text.length()<2||text.indexOf('\n')>=0)continue;
      list.add(new Entry(text,Math.min(3,w)));
    }
    Collections.sort(list);
    int end=0;
    for(Entry item:list){
      if(end>0&&item.text.equals(list.get(end-1).text)){
        if(item.weight>list.get(end-1).weight)list.set(end-1,item);
      }else list.set(end++,item);
    }
    entries=list.subList(0,end).toArray(new Entry[0]);
  }
  private Entry prefix(String text){
    int lo=0,hi=entries.length;
    while(lo<hi){
      int mid=(lo+hi)>>>1;
      if(entries[mid].text.compareTo(text)<0)lo=mid+1;else hi=mid;
    }
    return lo<entries.length&&entries[lo].text.startsWith(text)?entries[lo]:null;
  }
  // Delay substantial rewards until enough of a term is identifiable.
  // Never rescue an implausible token even with a large personal vocabulary.
  Match advance(String tail,String piece,int level,float relative){
    String add=key(piece.replace('▁',' '));
    if(add.isEmpty())return new Match(tail,0);
    String s=tail+add;
    int end=s.length();
    while(end>0&&".,:;!?…»)]".indexOf(s.charAt(end-1))>=0)end--;
    boolean delimiter=end!=s.length();
    int start=Math.max(0,end-96);
    float best=0;
    String carry="";
    boolean plausible=relative>=-2.3025851f&&level>0&&end>tail.length()&&!add.trim().isEmpty();
    for(int i=start;i<end;i++){
      if(i!=0&&s.charAt(i-1)!=' '&&s.charAt(i-1)!='\'')continue;
      if(s.charAt(i)==' ')continue;
      String fragment=s.substring(i,end);
      Entry item=prefix(fragment);
      if(item==null)continue;
      if(carry.isEmpty()&&!delimiter)carry=fragment;
      if(!plausible||fragment.length()<2)continue;
      boolean whole=item.text.equals(fragment);
      float depth=Math.min(1f,fragment.length()/7f);
      float reward=whole?(fragment.length()<=3?.23f:.62f)*item.weight:
          .14f*depth*Math.min(item.weight,1.35f);
      if(!whole&&delimiter)continue;
      if(reward>best)best=reward;
    }
    // A continuation after a failed prefix cannot start a new word.
    if(!delimiter&&carry.isEmpty()&&!s.endsWith(" ")&&!s.endsWith("'"))carry="\u0001";
    float scale=level>=3?1.55f:level==2?1f:.52f;
    return new Match(carry,Math.min(2.1f,scale*best));
  }
}
