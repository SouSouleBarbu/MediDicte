package org.diclair.ime;

import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Kept outside the exportable journal. All disk/Keystore operations run on a serial worker. */
final class PersonalMemory {
  static final String ENABLED="learnSwipe", COUNT="learnCount", ERROR="learnError";
  private static final String EPOCH="learnEpoch", DATA="learnData", ALIAS="org.diclair.ime.ranking.1";
  private static final byte[] AAD="PersonalRanker/1".getBytes(StandardCharsets.US_ASCII);
  static final ExecutorService IO=Executors.newSingleThreadExecutor();
  private static volatile PersonalRanker model;
  private static volatile int loaded=-1;
  static boolean enabled(SharedPreferences p){
    return p.getBoolean("on",false)&&p.getBoolean(ENABLED,false);
  }
  static int epoch(SharedPreferences p){return p.getInt(EPOCH,0);}
  static synchronized void setting(SharedPreferences p,boolean on){
    p.edit().putBoolean(ENABLED,on).putInt(EPOCH,epoch(p)+1).apply();
    loaded=-1;model=null;NextPreferences.forgetCache();RetapMemory.forgetCache();
    if(on)prepare(p);
  }
  static synchronized void reset(SharedPreferences p){
    RetapMemory.clear(NextPreferences.clear(p.edit())).remove(DATA).remove(ERROR).remove(COUNT).putInt(EPOCH,epoch(p)+1).apply();
    loaded=-1;model=null;
    IO.execute(()->{
      try{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(ALIAS))ks.deleteEntry(ALIAS);
      }catch(Exception e){p.edit().putBoolean(ERROR,true).apply();}
    });
    if(enabled(p))prepare(p);
  }
  // This is a user-requested edit, including while learning is paused.
  // Serialize it with pending choices and invalidate older delayed callbacks
  // even when the requested word has not yet been written to disk.
  static void forgetWord(SharedPreferences p,String word,Consumer<Integer> done){
    String target=PersonalWords.clean(word);
    if(target.isEmpty()){Models.MAIN.post(()->done.accept(-1));return;}
    IO.execute(()->{
      int version=epoch(p);
      try{
        PersonalRanker next=read(p);
        int gestures=next.forgetWord(target);
        SharedPreferences.Editor change=p.edit();
        if(gestures>0){
          if(next.size()==0)change.remove(DATA).remove(COUNT);
          else change.putString(DATA,seal(next.encode(),AAD)).putInt(COUNT,next.size());
          change.remove(ERROR);
        }
        int removed=gestures+NextPreferences.stageForget(p,target,change)+RetapMemory.stageForget(p,target,change);
        synchronized(PersonalMemory.class){
          if(epoch(p)!=version)throw new java.io.IOException();
          if(!change.putInt(EPOCH,version+1).commit())throw new java.io.IOException();
          model=enabled(p)?next:null;
          loaded=model==null?-1:version+1;
          NextPreferences.forgetCache();RetapMemory.forgetCache();
          NextPreferences.prepare(p);
        }
        // Deliver success only after any next-word cache refresh queued above.
        IO.execute(()->Models.MAIN.post(()->done.accept(removed)));
      }catch(Exception e){Models.MAIN.post(()->done.accept(-1));}
    });
  }
  private static SecretKey secret(boolean create)throws Exception{
    KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
    if(ks.containsAlias(ALIAS))return (SecretKey)ks.getKey(ALIAS,null);
    if(!create)throw new GeneralSecurityException();
    KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
    g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setKeySize(256)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
    return g.generateKey();
  }
  // Independent payloads use the device key, each with its own authenticated type.
  static String seal(byte[] bytes,byte[] aad)throws Exception{
    try{return Base64.encodeToString(Journal.encrypt(secret(true),bytes,aad),Base64.NO_WRAP);}
    finally{Arrays.fill(bytes,(byte)0);}
  }
  static byte[] unseal(String data,byte[] aad)throws Exception{
    byte[] blob=Base64.decode(data,Base64.NO_WRAP);
    if(blob.length<32||blob.length>350000)throw new GeneralSecurityException();
    Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.DECRYPT_MODE,secret(false),new GCMParameterSpec(128,blob,0,12));
    cipher.updateAAD(aad);
    return cipher.doFinal(blob,12,blob.length-12);
  }
  static PersonalRanker read(SharedPreferences p)throws Exception{
    String data=p.getString(DATA,null);
    if(data==null)return new PersonalRanker();
    byte[] bytes=unseal(data,AAD);
    try{return PersonalRanker.decode(bytes);}finally{Arrays.fill(bytes,(byte)0);}
  }
  private static boolean valid(SharedPreferences p,int version){return enabled(p)&&epoch(p)==version;}
  static void prepare(SharedPreferences p){
    NextPreferences.prepare(p);
    int version=epoch(p);
    if(!enabled(p)||loaded==version)return;
    IO.execute(()->{
      if(!valid(p,version)||loaded==version)return;
      try{
        PersonalRanker m=read(p);
        synchronized(PersonalMemory.class){
          if(valid(p,version)){model=m;loaded=version;}
        }
      }catch(Exception failure){if(valid(p,version))p.edit().putBoolean(ERROR,true).apply();}
    });
  }
  static final class Sample {
    final short[] path;
    final int domain,version;
    Sample(float[] points,int d,SharedPreferences p){
      path=PersonalRanker.path(points);domain=d;version=epoch(p);
    }
    String[] order(SharedPreferences p,String[] base){
      PersonalRanker m=model;
      return m==null||loaded!=version||!valid(p,version)?base:m.order(path,base,domain);
    }
    void choose(SharedPreferences p,String[] displayed,String chosen){
      if(!valid(p,version)||path==null)return;
      String[] words=displayed.clone();
      IO.execute(()->{
        if(!valid(p,version))return;
        try{
          PersonalRanker next=read(p);
          if(!next.add(path,words,chosen,domain))return;
          String text=seal(next.encode(),AAD);
          synchronized(PersonalMemory.class){
            if(!valid(p,version))return;
            if(!p.edit().putString(DATA,text).putInt(COUNT,next.size()).remove(ERROR).commit())
              throw new java.io.IOException();
            model=next;loaded=version;
          }
        }catch(Exception failure){if(valid(p,version))p.edit().putBoolean(ERROR,true).apply();}
      });
    }
  }
}
