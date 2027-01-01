package org.diclair.ime;

import android.content.SharedPreferences;
import android.util.Base64;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.regex.*;

/** Explicit choices from the correction strip only. Writes run on PersonalMemory.IO. */
final class RetapMemory {
  static final String COUNT="retapCount",ERROR="retapError";
  private static final String DATA="retapData";
  private static final byte[] AAD="RetapChoices/1".getBytes(StandardCharsets.US_ASCII);
  private static final int LIMIT=512;
  private static final String LETTERS="[\\p{L}\\p{M}’'\\-]";
  private static final Pattern LEFT=Pattern.compile("(?:^|[\\p{Zs}\\t])("+LETTERS+"{1,60})[\\p{Zs}\\t]+\\z");
  private static final Pattern RIGHT=Pattern.compile("^[\\p{Zs}\\t]+("+LETTERS+"{1,60})(?=$|[\\p{Zs}\\t.,;:!?»)])");
  private record Key(String raw,String left,String right){}
  private record Vote(Key key,String chosen){}
  private record Snapshot(SharedPreferences owner,int epoch,String data,List<Vote> votes){}
  private static volatile Snapshot cache;
  private RetapMemory(){}

  static void forgetCache(){cache=null;}
  static SharedPreferences.Editor clear(SharedPreferences.Editor editor){
    forgetCache();
    return editor.remove(DATA).remove(COUNT).remove(ERROR);
  }
  private static boolean valid(SharedPreferences p,int version){
    return PersonalMemory.enabled(p)&&NextPreferences.epoch(p)==version;
  }
  // Neither the original spelling nor surrounding text is needed for display.
  private static String id(String word)throws GeneralSecurityException{
    String key=WordRules.key(word);
    if(key.isEmpty())return "";
    byte[] bytes=key.getBytes(StandardCharsets.UTF_8);
    try{return Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes),Base64.NO_WRAP);}
    finally{Arrays.fill(bytes,(byte)0);}
  }
  private static String neighbor(Pattern side,String text)throws GeneralSecurityException{
    if(text==null||text.isEmpty())return "";
    Matcher m=side.matcher(text);
    return m.find()?id(m.group(1)):"";
  }
  private static Key key(SharedPreferences p,String left,String raw,String right)throws GeneralSecurityException{
    String word=id(raw);
    if(word.isEmpty())return null;
    return p.getBoolean(Journal.CONTEXT,false)?
        new Key(word,neighbor(LEFT,left),neighbor(RIGHT,right)):new Key(word,"","");
  }

  static String lookup(SharedPreferences p,String left,String raw,String right){
    int epoch=NextPreferences.epoch(p);
    if(!valid(p,epoch)||!p.contains(DATA))return "";
    try{
      Key current=key(p,left,raw,right);
      if(current==null)return "";
      List<Vote> votes=read(p,epoch);
      boolean contextual=!current.left.isEmpty()||!current.right.isEmpty();
      String pick="";
      int count=0;
      boolean conflict=false;
      for(int i=votes.size()-1;i>=0;i--){
        Vote v=votes.get(i);
        if(!current.raw.equals(v.key.raw))continue;
        // The latest explicit choice for this precise phrase wins, including
        // a change of mind. A lone vote must never generalize to another phrase.
        if(contextual&&current.equals(v.key))return valid(p,epoch)?v.chosen:"";
        if(count==0)pick=v.chosen;
        else if(!pick.equalsIgnoreCase(v.chosen))conflict=true;
        count++;
      }
      return count>=2&&!conflict&&valid(p,epoch)?pick:"";
    }catch(Exception e){failure(p,epoch);return "";}
  }
  static void learn(SharedPreferences p,String left,String raw,String right,String chosen){
    update(p,left,raw,right,chosen,false);
  }
  static void unlearn(SharedPreferences p,String left,String raw,String right,String chosen){
    update(p,left,raw,right,chosen,true);
  }
  private static void update(SharedPreferences p,String left,String raw,String right,String chosen,boolean undo){
    int epoch=NextPreferences.epoch(p);
    if(!valid(p,epoch)||chosen==null||chosen.length()>60||WordRules.key(chosen).isEmpty()
        ||!chosen.equals(chosen.trim())||WordRules.key(raw).equals(WordRules.key(chosen)))return;
    try{
      Key current=key(p,left,raw,right);
      if(current==null)return;
      Vote vote=new Vote(current,chosen);
      ArrayList<Vote> votes=new ArrayList<>(read(p,epoch));
      if(undo){
        int index=votes.lastIndexOf(vote);
        if(index<0)return;
        votes.remove(index);
      }else{
        if(votes.size()>=LIMIT)votes.remove(0);
        votes.add(vote);
      }
      SharedPreferences.Editor editor=p.edit();
      String data=stage(editor,votes);
      synchronized(PersonalMemory.class){
        if(!valid(p,epoch))return;
        if(!editor.commit())throw new IOException();
        cache=new Snapshot(p,epoch,data,Collections.unmodifiableList(votes));
      }
    }catch(Exception e){failure(p,epoch);}
  }
  private static void failure(SharedPreferences p,int epoch){
    synchronized(PersonalMemory.class){
      if(valid(p,epoch)){forgetCache();p.edit().putBoolean(ERROR,true).apply();}
    }
  }

  // Joined to the swipe and next-word transaction, even if learning is paused.
  static int stageForget(SharedPreferences p,String word,SharedPreferences.Editor editor)throws Exception{
    String target=id(word),spelling=WordRules.key(word);
    if(target.isEmpty()||!p.contains(DATA))return 0;
    List<Vote> original=read(p,NextPreferences.epoch(p));
    ArrayList<Vote> kept=new ArrayList<>(original);
    kept.removeIf(v->target.equals(v.key.raw)||target.equals(v.key.left)||target.equals(v.key.right)
        ||spelling.equals(WordRules.key(v.chosen)));
    if(original.size()!=kept.size())stage(editor,kept);
    return original.size()-kept.size();
  }
  private static String stage(SharedPreferences.Editor editor,List<Vote> votes)throws Exception{
    editor.remove(ERROR);
    if(votes.isEmpty()){editor.remove(DATA).remove(COUNT);return null;}
    ByteArrayOutputStream bytes=new ByteArrayOutputStream();
    try(DataOutputStream out=new DataOutputStream(bytes)){
      out.writeInt(votes.size());
      for(Vote v:votes){
        out.writeUTF(v.key.raw);out.writeUTF(v.key.left);out.writeUTF(v.key.right);out.writeUTF(v.chosen);
      }
    }
    String data=PersonalMemory.seal(bytes.toByteArray(),AAD);
    editor.putString(DATA,data).putInt(COUNT,votes.size());
    return data;
  }
  private static List<Vote> read(SharedPreferences p,int epoch)throws Exception{
    String data=p.getString(DATA,null);
    if(data==null)return Collections.emptyList();
    Snapshot current=cache;
    if(current!=null&&current.owner==p&&current.epoch==epoch&&data.equals(current.data))return current.votes;
    ArrayList<Vote> votes=new ArrayList<>();
    byte[] bytes=PersonalMemory.unseal(data,AAD);
    try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){
      int n=in.readInt();
      if(n<1||n>LIMIT)throw new IOException();
      for(int i=0;i<n;i++){
        Key k=new Key(in.readUTF(),in.readUTF(),in.readUTF());
        String word=in.readUTF();
        if(k.raw.length()!=44||!k.left.isEmpty()&&k.left.length()!=44||!k.right.isEmpty()&&k.right.length()!=44
            ||word.length()>60||WordRules.key(word).isEmpty())throw new IOException();
        votes.add(new Vote(k,word));
      }
      if(in.read()!=-1)throw new IOException();
    }finally{Arrays.fill(bytes,(byte)0);}
    synchronized(PersonalMemory.class){
      if(valid(p,epoch)&&data.equals(p.getString(DATA,null))){
        cache=new Snapshot(p,epoch,data,Collections.unmodifiableList(votes));
        if(p.contains(ERROR))p.edit().remove(ERROR).apply();
      }
    }
    return votes;
  }
}
