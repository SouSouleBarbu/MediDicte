package org.diclair.ime;

import android.content.SharedPreferences;
import android.util.Base64;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Reorders model candidates after an explicit selection. Never observes raw keystrokes or journal rows. */
final class NextPreferences {
  static final String COUNT="nextChoiceCount", ERROR="nextChoiceError";
  private static final String DATA="nextChoiceData";
  private static final int LIMIT=512;
  private static final byte[] AAD="NextChoices/1".getBytes(StandardCharsets.US_ASCII);
  private static final Pattern WORD=Pattern.compile("[\\p{L}][\\p{L}\\p{M}'-]{0,59}");
  private static volatile Snapshot cache;
  private NextPreferences(){}

  static int epoch(SharedPreferences p){
    // Both counters only increase. A pause followed by reactivation invalidates old taps.
    return PersonalMemory.epoch(p)+p.getInt("contextEpoch",0);
  }
  private static boolean valid(SharedPreferences p,int version){
    return PersonalMemory.enabled(p)&&p.getBoolean(Journal.CONTEXT,false)&&epoch(p)==version;
  }
  private static String normalize(String value){
    return Normalizer.normalize(value.replace('’','\'').toLowerCase(Locale.FRENCH),Normalizer.Form.NFC);
  }
  private static String contextId(String value){
    if(value==null||value.isEmpty()||value.length()>121)return null;
    String context=normalize(value);
    String[] tokens=context.split(" ",-1);
    if(tokens.length>2)return null;
    for(String token:tokens)if(!WORD.matcher(token).matches())return null;
    // Do not store even the preceding words in the encrypted record.
    byte[] plain=context.getBytes(StandardCharsets.UTF_8);
    try{return Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(plain),Base64.NO_WRAP);}
    catch(NoSuchAlgorithmException e){return null;}
    finally{Arrays.fill(plain,(byte)0);}
  }
  private static final class Vote {
    final String key,word;
    Vote(String key,String word){this.key=key;this.word=word;}
  }
  private static final class Snapshot {
    final SharedPreferences owner;
    final int version;
    final List<Vote> votes;
    Snapshot(SharedPreferences owner,int version,List<Vote> votes){
      this.owner=owner;this.version=version;this.votes=Collections.unmodifiableList(votes);
    }
    boolean matches(SharedPreferences p,int v){return owner==p&&version==v;}
  }
  static void forgetCache(){cache=null;}
  static SharedPreferences.Editor clear(SharedPreferences.Editor editor){
    forgetCache();
    return editor.remove(DATA).remove(COUNT).remove(ERROR);
  }
  // Stage both kinds of learning in one preferences commit. The stored key
  // identifies a complete context, never the individual words of a pair.
  static int stageForget(SharedPreferences p,String word,SharedPreferences.Editor editor)throws Exception{
    String target=normalize(word),context=contextId(target);
    Snapshot existing=read(p,epoch(p));
    ArrayList<Vote> kept=new ArrayList<>(existing.votes);
    kept.removeIf(v->target.equals(v.word)||v.key.equals(context));
    int removed=existing.votes.size()-kept.size();
    if(removed>0){
      if(kept.isEmpty())editor.remove(DATA).remove(COUNT);
      else editor.putString(DATA,PersonalMemory.seal(encode(kept),AAD)).putInt(COUNT,kept.size());
      editor.remove(ERROR);
    }
    return removed;
  }
  private static byte[] encode(List<Vote> votes)throws IOException{
    ByteArrayOutputStream buf=new ByteArrayOutputStream();
    try(DataOutputStream out=new DataOutputStream(buf)){
      out.writeInt(votes.size());
      for(Vote v:votes){out.writeUTF(v.key);out.writeUTF(v.word);}
    }
    return buf.toByteArray();
  }
  private static Snapshot read(SharedPreferences p,int version)throws Exception{
    String data=p.getString(DATA,null);
    ArrayList<Vote> votes=new ArrayList<>();
    if(data!=null){
      byte[] bytes=PersonalMemory.unseal(data,AAD);
      try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){
        int n=in.readInt();
        if(n<0||n>LIMIT)throw new IOException();
        for(int i=0;i<n;i++){
          String k=in.readUTF(),w=in.readUTF();
          if(k.length()!=44||!WORD.matcher(w).matches())throw new IOException();
          votes.add(new Vote(k,w));
        }
        if(in.read()!=-1)throw new IOException();
      }finally{Arrays.fill(bytes,(byte)0);}
    }
    return new Snapshot(p,version,votes);
  }
  private static void failed(SharedPreferences p,int v){
    synchronized(PersonalMemory.class){
      if(valid(p,v)){
        cache=null;
        p.edit().putBoolean(ERROR,true).apply();
      }
    }
  }
  static void prepare(SharedPreferences p){
    int v=epoch(p);
    Snapshot s=cache;
    if(!valid(p,v)||s!=null&&s.matches(p,v))return;
    PersonalMemory.IO.execute(()->{
      Snapshot current=cache;
      if(!valid(p,v)||current!=null&&current.matches(p,v))return;
      try{
        Snapshot loaded=read(p,v);
        synchronized(PersonalMemory.class){
          if(valid(p,v)){
            cache=loaded;
            if(p.contains(ERROR))p.edit().remove(ERROR).apply();
          }
        }
      }catch(Exception e){failed(p,v);}
    });
  }
  /** Synchronous cache lookup. A cold read initially leaves the base order intact. */
  static List<String> favorites(SharedPreferences p,String context){
    int v=epoch(p);
    if(!valid(p,v))return Collections.emptyList();
    Snapshot s=cache;
    if(s==null||!s.matches(p,v)){prepare(p);return Collections.emptyList();}
    if(s.votes.isEmpty())return Collections.emptyList();
    String k=contextId(context);
    if(k==null)return Collections.emptyList();
    // Frequency first, most recent choice first on ties.
    Map<String,Integer> counts=new LinkedHashMap<>();
    for(int i=s.votes.size()-1;i>=0;i--){
      Vote vote=s.votes.get(i);
      if(k.equals(vote.key))counts.put(vote.word,counts.getOrDefault(vote.word,0)+1);
    }
    List<String> result=new ArrayList<>(counts.keySet());
    result.sort((a,b)->Integer.compare(counts.get(b),counts.get(a)));
    if(!valid(p,v))return Collections.emptyList();
    return Collections.unmodifiableList(result.subList(0,Math.min(3,result.size())));
  }
  /** The caller passes only a shown model word, after its insertion succeeded. */
  static void choose(SharedPreferences p,int v,String context,String word){
    if(!valid(p,v)||word==null||word.length()>60)return;
    String chosen=normalize(word);
    if(!WORD.matcher(chosen).matches())return;
    String k=contextId(context);
    if(k==null)return;
    PersonalMemory.IO.execute(()->{
      if(!valid(p,v))return;
      try{
        Snapshot s=cache;
        if(s==null||!s.matches(p,v))s=read(p,v);
        ArrayList<Vote> votes=new ArrayList<>(s.votes);
        if(votes.size()>=LIMIT)votes.remove(0);
        votes.add(new Vote(k,chosen));
        String text=PersonalMemory.seal(encode(votes),AAD);
        synchronized(PersonalMemory.class){
          if(!valid(p,v))return;
          if(!p.edit().putString(DATA,text).putInt(COUNT,votes.size()).remove(ERROR).commit())
            throw new IOException();
          cache=new Snapshot(p,v,votes);
        }
      }catch(Exception e){failed(p,v);}
    });
  }
}
