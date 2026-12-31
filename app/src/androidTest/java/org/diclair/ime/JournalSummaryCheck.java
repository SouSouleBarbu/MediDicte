package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

/** Fake data, an independent database and an independent key in the verification package only. */
final class JournalSummaryCheck {
  private static void add(JournalSummary s,String id,String kind,String status,boolean personal)throws Exception{
    byte[] plain=new JSONObject().put("id",id).put("type",kind).put("status",status)
        .put("personalized",personal).put("after","textefictif")
        .put("context",new JSONObject().put("previous","autrefictif"))
        .toString().getBytes(StandardCharsets.UTF_8);
    s.accept(s.lastSeq+1,plain);
  }
  private static void count(JSONObject j,String key,int expected)throws Exception{
    if(j.getLong(key)!=expected)throw new AssertionError(key);
  }
  private static void testPlain(Context c,Journal j)throws Exception{
    if(j.options.getBoolean(Journal.PLAIN,false))throw new AssertionError("Format initial");
    try{
      j.pack(0,Journal.LIMIT,null,true);
      throw new AssertionError("Consentement absent");
    }catch(IOException expected){}
    j.options.edit().putBoolean(Journal.PLAIN,true).commit();
    Journal.Batch encrypted=j.pack(0,Journal.LIMIT);
    if(encrypted.clearText||!encrypted.name.endsWith(".mdlog")||encrypted.file[0]!='M')
      throw new AssertionError("Fichier ponctuel en clair");
    JournalSummary summary=new JournalSummary();
    Journal.Batch b=j.pack(0,Journal.LIMIT,summary,true);
    if(!b.clearText||!b.name.matches("MediDicte-[a-f0-9]{12}-[0-9]{8}-[a-f0-9]{12}[.]jsonl"))
      throw new AssertionError("Format du nom");
    count(summary.totals(),"confirmed",1);
    Uri uri=null;
    try{
      j.options.edit().putBoolean(Journal.PLAIN,false).commit();
      try{
        uri=j.publish(Journal.USB,b);
        throw new AssertionError("Révocation du format ignorée");
      }catch(IOException expected){}
      j.options.edit().putBoolean(Journal.PLAIN,true).putBoolean("daily",false).commit();
      try{
        uri=j.publish(Journal.USB,b,true);
        throw new AssertionError("Arrêt de la tâche ignoré");
      }catch(IOException expected){}
      j.options.edit().putBoolean("daily",true).commit();
      uri=j.publish(Journal.USB,b,true);
      try(Cursor row=c.getContentResolver().query(uri,new String[]{MediaStore.MediaColumns.DISPLAY_NAME},null,null,null)){
        if(row==null||!row.moveToFirst()||!b.name.equals(row.getString(0)))throw new AssertionError("Nom JSONL");
      }
      try(InputStream in=c.getContentResolver().openInputStream(uri);
          BufferedReader reader=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))){
        String line;int n=0;
        while((line=reader.readLine())!=null){
          JSONObject x=new JSONObject(line);
          if(!"test".equals(x.getString("id"))||!x.getString("source").matches("[a-f0-9]{12}")||
              x.length()!=5||x.getLong("seq")!=++n)throw new AssertionError("Ligne JSONL");
        }
        if(n!=3)throw new AssertionError("Nombre de lignes");
      }
    }finally{
      Arrays.fill(b.file,(byte)0);
      if(uri!=null)c.getContentResolver().delete(uri,null,null);
      j.options.edit().remove(Journal.PLAIN).commit();
    }
  }
  private static void checkJSON(JSONObject j)throws Exception{
    for(Iterator<String> it=j.keys();it.hasNext();){
      String k=it.next();
      if(!(j.get(k) instanceof Number)||j.getLong(k)<0)throw new AssertionError("Bilan non numérique");
    }
    if(j.length()!=20||j.toString().contains("fictif"))throw new AssertionError("Bilan non minimal");
    count(j,"v",1);count(j,"gestures",11);count(j,"inserted",7);count(j,"confirmed",1);
    count(j,"noCorrectionObserved",1);count(j,"suggestionCorrections",1);count(j,"otherEdits",1);
    count(j,"deleted",1);count(j,"unknown",2);count(j,"pending",1);count(j,"noMatch",1);
    count(j,"cancelled",1);count(j,"otherFailures",1);count(j,"voiceEdits",1);
    count(j,"personalized",3);count(j,"personalizedConfirmed",1);
    count(j,"personalizedSuggestionCorrections",1);count(j,"personalizedOtherEdits",1);
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    Context c=test.getTargetContext();
    if(!"org.diclair.ime.verification".equals(c.getPackageName()))return;
    Journal.IO.submit(()->{
      JournalSummary s=new JournalSummary();
      String[] cases={"confirmed","suggestion","manual","deleted","no_correction_observed","unknown",""};
      for(int n=0;n<11;n++){
        String id="fictif"+n;
        add(s,id,"gesture","pending",false);
        if(n==10)continue;
        String status=n<7?"inserted":n==7?"cancelled":n==8?"no_match":"not_ready";
        add(s,id,"gesture_result",status,n<=2);
        if(n==1){
          add(s,id,"gesture_outcome","manual",false);
          s=JournalSummary.restore(s.checkpoint());
        }
        if(n<6)add(s,id,"gesture_outcome",cases[n],false);
      }
      add(s,"orphelin","gesture_outcome","manual",false);
      add(s,"dict1","voice_insert","inserted",false);
      add(s,"dict1-2","voice_edit","manual",false);
      add(s,"dict1-2","voice_edit","suggestion",false);
      checkJSON(s.totals());
      final String db="journal-summary-test.db",key="org.diclair.ime.verification.metrics";
      Journal j=new Journal(c,db,key);
      Uri uri=null;
      try{
        j.options.edit().clear().putLong("last",s.lastSeq).putString("source","abc012345678").commit();
        if(j.publishSummary(Journal.USB,s,false)!=null)throw new AssertionError("Sans consentement");
        j.options.edit().putBoolean(Journal.METRICS,true).commit();
        if(j.publishSummary("content://fictif",s,false)!=null||j.publishSummary(Journal.USB,s,true)!=null)
          throw new AssertionError("Destination ou tâche non autorisée");
        j.options.edit().putBoolean("daily",true).commit();
        j.insert(new JSONObject().put("type","gesture").put("id","test").put("points",
            new org.json.JSONArray("[[8,2,4],[12,3,8]]")));
        j.insert(new JSONObject().put("type","gesture_result").put("id","test").put("status","inserted"));
        j.insert(new JSONObject().put("type","gesture_outcome").put("id","test").put("status","confirmed"));
        JSONObject fromRows=j.loadSummary(3,true).totals();
        count(fromRows,"events",3);count(fromRows,"confirmed",1);count(fromRows,"gestures",1);
        uri=j.publishSummary(Journal.USB,s,true);
        if(uri==null||j.publishSummary(Journal.USB,s,true)!=null)throw new AssertionError("Doublon");
        checkJSON(j.loadSummary(s.lastSeq,true).totals());
        try(Cursor row=c.getContentResolver().query(uri,new String[]{MediaStore.MediaColumns.DISPLAY_NAME},null,null,null)){
          if(row==null||!row.moveToFirst()||!row.getString(0).matches("MediDicte-Bilan-abc012345678-[0-9]{8}-"+s.lastSeq+"[.]json"))
            throw new AssertionError("Nom du bilan");
        }
        try(InputStream in=c.getContentResolver().openInputStream(uri);
            BufferedReader reader=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))){
          checkJSON(new JSONObject(reader.readLine()));
        }
        if(j.export(Journal.USB,false,true)!=0)throw new AssertionError("Réémission");
        testPlain(c,j);
      }finally{
        if(uri!=null)c.getContentResolver().delete(uri,null,null);
        j.erase();j.close();j.options.edit().clear().commit();c.deleteDatabase(db);
      }
      return true;
    }).get(20,TimeUnit.SECONDS);
    out.putString("journal_summary","PASS");
    out.putString("journal_plain_usb","PASS");
  }
}
