package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.json.JSONObject;

/** Runs only under the isolated verification package, never on a user's real journal. */
final class JournalCheck {
  static void run(Instrumentation test,Bundle result)throws Exception{
    Context c=test.getTargetContext();
    if(!"org.diclair.ime.verification".equals(c.getPackageName()))return;
    Journal j=Journal.get(c);
    if(j.count()!=0||j.options.getBoolean("on",false))throw new AssertionError("Journal non vierge");
    j.record("off","gesture",o->o.put("text","exclu"));
    Journal.IO.submit(()->{}).get(5,TimeUnit.SECONDS);
    if(j.count()!=0)throw new AssertionError("Journal désactivé");
    j.options.edit().putBoolean("on",true).putBoolean("voice",true).commit();
    try{
      test.runOnMainSync(()->{
        try{
          KeyboardCheck service=new KeyboardCheck(c);
          service.toBoard();service.onWindowShown();
          java.lang.reflect.Field field=DictationService.class.getDeclaredField("typing");
          field.setAccessible(true);Typing k=(Typing)field.get(service);
          String sentence="Exemple aqfa fictif.";
          service.editor.commitText(sentence,1);
          k.rememberDictation(0,sentence);
          android.text.Selection.setSelection(service.editor.getEditable(),9,10);
          service.onUpdateSelection(0,0,9,10,-1,-1);
          k.action("c");k.forget();service.onWindowHidden();
        }catch(Exception e){throw new AssertionError(e);}
      });
      KeyboardCheck.checkBoard(test,result);
      Journal.IO.submit(()->{}).get(10,TimeUnit.SECONDS);
      Journal.Batch a=j.pack(0,Journal.LIMIT);
      if(a==null||a.count!=5)throw new AssertionError("Nombre de lignes "+j.count());
      byte[] secret=Base64.decode(j.readerKey(),Base64.NO_WRAP);
      try{
        Cipher dc=Cipher.getInstance("AES/GCM/NoPadding");
        dc.init(Cipher.DECRYPT_MODE,new SecretKeySpec(secret,"AES"),new GCMParameterSpec(128,a.file,6,12));
        dc.updateAAD(Journal.HEADER);
        String raw=new String(dc.doFinal(a.file,18,a.file.length-18),StandardCharsets.UTF_8);
        if(!raw.contains("contextOptions")||!raw.contains("metformine")||!raw.contains("points")||!raw.contains("deleted")||raw.contains("traitement")||raw.contains("Exemple")||raw.contains("fictif")||!raw.contains("aqfa")||!raw.contains("acfa"))
          throw new AssertionError("Minimisation");
        int idx=0;for(String line:raw.split("\n")){
          JSONObject o=new JSONObject(line);if(o.getLong("seq")<=idx++)throw new AssertionError("séquence");
        }
        if(idx!=5||j.pack(a.last,Journal.LIMIT)!=null)throw new AssertionError("Export incrémental");
        if(Arrays.equals(a.file,j.pack(0,Journal.LIMIT).file))throw new AssertionError("Nonce");
      }finally{Arrays.fill(secret,(byte)0);}
      result.putString("journal_crypto_and_voice","PASS");
      android.net.Uri uri=j.publish(Journal.USB,a);
      try{
        String[] cols={android.provider.MediaStore.MediaColumns.DISPLAY_NAME};
        try(android.database.Cursor r=c.getContentResolver().query(uri,cols,null,null,null)){
          if(r==null||!r.moveToFirst()||!a.name.equals(r.getString(0)))throw new AssertionError("Nom du lot");
        }
        result.putString("journal_USB","PASS");
      }finally{c.getContentResolver().delete(uri,null,null);}
    }finally{
      j.options.edit().putBoolean("on",false).putBoolean("voice",false).apply();
      j.erase();
    }
    if(j.count()!=0)throw new AssertionError("Effacement");
  }
}
