package org.diclair.ime;

import android.content.*;
import java.util.*;
import java.util.function.Predicate;

/** Text post-processing only. No audio, no journal dependency and no network. */
final class VoiceLearning {
  private static final String PROFILE="voice-learning-v1";
  private static final int LIMIT=384,THRESHOLD=3;
  private static SharedPreferences prefs(Context c){return c.getSharedPreferences(PROFILE,Context.MODE_PRIVATE);}
  static boolean enabled(Context c){
    return c.getSharedPreferences("format-dictee",Context.MODE_PRIVATE).getBoolean("voiceLearning",true);
  }
  static Set<String> learned(Context c){
    Set<String> words=new HashSet<>();
    for(Map.Entry<String,?> entry:prefs(c).getAll().entrySet()){
      if(entry.getKey().startsWith("w.")&&entry.getValue() instanceof String){
        String value=(String)entry.getValue();
        if(value.startsWith(THRESHOLD+" ")&&value.length()>2)words.add(value.substring(2));
      }
    }
    return words;
  }
  static void reset(Context c){
    SharedPreferences p=prefs(c);
    p.edit().clear().putLong("epoch",p.getLong("epoch",0)+1).apply();
  }
  static String candidate(String raw,String expected){
    VoiceProfile.Pair pair=VoiceProfile.candidate(raw,expected);
    return pair==null?"":pair.label();
  }
  static boolean confirm(Context c,String raw,String expected){
    VoiceProfile.Pair pair=VoiceProfile.candidate(raw,expected);
    return pair!=null&&enabled(c)&&vote(prefs(c),pair.slot,pair.target,true);
  }
  private static boolean vote(SharedPreferences p,VoiceProfile.Slot slot,String target,boolean confirmed){
    if(!VoiceProfile.allowed(slot.word,target))return false;
    String key=slot.key(slot.word),reverse=slot.key(target);
    String prior=p.getString(key,"");
    if(p.getString(reverse,"").endsWith(" "+slot.word)){
      // A user restored the original wording. Remove the rule, never learn its inverse by accident.
      p.edit().remove(reverse).remove(key).apply();
      if(!confirmed)return false;
    }
    if(prior.isEmpty()&&p.getAll().size()>=LIMIT)return false;
    int count=confirmed?THRESHOLD:prior.endsWith(" "+target)?Math.min(THRESHOLD,prior.charAt(0)-'0'+1):1;
    p.edit().putString(key,count+" "+target).apply();return count>=THRESHOLD;
  }
  static CorrectionBook.FinalWord watch(Context c,String inserted,Predicate<String> confidential){
    Map<Integer,VoiceProfile.Slot> slots=new HashMap<>();
    for(VoiceProfile.Slot s:VoiceProfile.slots(inserted))if(!confidential.test(s.word))slots.put(s.start,s);
    if(slots.isEmpty())return null;
    SharedPreferences p=prefs(c);long epoch=p.getLong("epoch",0);
    Set<String> seen=new HashSet<>();
    return (at,original,after)->{
      VoiceProfile.Slot slot=slots.get(at);
      if(slot!=null&&enabled(c)&&epoch==p.getLong("epoch",0)&&!confidential.test(after)&&
          original.equals(slot.word)&&VoiceProfile.allowed(original,after)&&seen.add(slot.key(original)))
        vote(p,slot,after,false);
    };
  }
  static String adapt(Context c,String raw){return adapt(c,raw,w->false);}
  static String adapt(Context c,String raw,Predicate<String> confidential){
    if(!enabled(c))return raw;
    SharedPreferences p=prefs(c);
    int end=0;StringBuilder out=new StringBuilder();
    for(VoiceProfile.Slot slot:VoiceProfile.slots(raw)){
      String value=p.getString(slot.key(slot.word),"");
      if(!value.startsWith(THRESHOLD+" "))continue;
      String target=value.substring(2);
      if(!VoiceProfile.allowed(slot.word,target)||confidential.test(slot.word)||confidential.test(target))continue;
      out.append(raw,end,slot.start).append(target);end=slot.end;
    }
    return end==0?raw:out.append(raw,end,raw.length()).toString();
  }
}
