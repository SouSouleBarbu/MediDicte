package org.diclair.ime;

import java.util.*;
import java.util.regex.*;

/** Small pre-insertion snapshot. It never retains the editor text or dictation word set. */
final class TraceContext {
  private static final Pattern WORD=Pattern.compile("\\p{L}[\\p{L}\\p{M}]{0,59}");
  private static final Pattern SPACE=Pattern.compile("[\\s\\p{Z}]");
  private static final Pattern SENSITIVE=Pattern.compile("[^\\s\\p{Z}]*[@:/=\\\\#\\p{N}][^\\s\\p{Z}]*");
  final String[] previous;
  final int domain,consent;
  final boolean voiceAvailable;
  final long session;

  private TraceContext(String[] previous,int domain,boolean voice,int consent,long session){
    this.previous=previous;this.domain=domain;voiceAvailable=voice;
    this.consent=consent;this.session=session;
  }
  static TraceContext capture(boolean enabled,String left,SwipeContext.Hint used,int consent,long session){
    if(!enabled)return null;
    String tail=left==null?"":left.substring(Math.max(0,left.length()-140));
    // Domain is a description of the field even when clinical ranking was switched off.
    SwipeContext.Hint all=new SwipeContext.Hint(tail,Collections.emptySet(),SwipeContext.PHRASE|SwipeContext.MEDICAL);
    // Discard a possible split first word and everything through the last identifier-like token.
    // Never skip an unsafe word to join two nonconsecutive words into a false bigram.
    int from=0;
    if(tail.length()==140){
      Matcher space=SPACE.matcher(tail);
      from=space.find()?space.end():tail.length();
    }
    Matcher sensitive=SENSITIVE.matcher(tail);
    while(sensitive.find())from=Math.max(from,sensitive.end());
    SwipeContext.Hint safe=from==0?all:
        new SwipeContext.Hint(tail.substring(from),Collections.emptySet(),SwipeContext.PHRASE);
    String[] previous=!WORD.matcher(safe.y).matches()?new String[0]:
        WORD.matcher(safe.x).matches()?new String[]{safe.x,safe.y}:new String[]{safe.y};
    return new TraceContext(previous,all.kind,!used.spoken.isEmpty(),consent,session);
  }

  /** Called on the inference worker before reducing the ranked pool to the three suggestions. */
  static String[] matches(SwipeContext.Hint used,String[] candidates){
    if(used.spoken.isEmpty())return new String[0];
    LinkedHashSet<String> matched=new LinkedHashSet<>();
    for(String w:candidates)
      if(w!=null&&w.length()>=5&&used.spoken.contains(w)&&WORD.matcher(w).matches())matched.add(w);
    return matched.toArray(new String[0]);
  }
}
