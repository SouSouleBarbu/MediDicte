package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.view.inputmethod.EditorInfo;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;
import static android.text.InputType.*;

/** Uses only synthetic pairs, a dedicated test database, preferences and key. No USB export. */
final class VoiceLogCheck {
  private static void check(boolean ok,String step){
    if(!ok)throw new AssertionError(step);
  }
  private static void exercise(Context c,Journal journal){
    KeyboardCheck service=new KeyboardCheck(c);
    service.toBoard();service.onWindowShown();
    Typing keys=new Typing(service,journal);
    List<VoiceEdits.Change> forbidden=Collections.singletonList(
        new VoiceEdits.Change("correct","interdit","secret"));
    try{
      journal.options.edit().putBoolean("voice",true).apply();
      keys.rememberVoiceEdits(forbidden);
      journal.options.edit().putBoolean("on",true).putBoolean("voice",false).apply();
      keys.rememberVoiceEdits(forbidden);
      journal.options.edit().putBoolean("voice",true).apply();
      for(int flag:new int[]{TYPE_TEXT_VARIATION_PASSWORD,TYPE_TEXT_VARIATION_URI,
          TYPE_TEXT_VARIATION_EMAIL_ADDRESS,TYPE_TEXT_FLAG_NO_SUGGESTIONS}){
        service.info.inputType=TYPE_CLASS_TEXT|flag;
        keys.rememberVoiceEdits(forbidden);
      }
      service.info.inputType=TYPE_CLASS_TEXT;
      service.info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
      keys.rememberVoiceEdits(forbidden);
      service.info.imeOptions=0;
      service.info.privateImeOptions="org.diclair.ime.literal";
      keys.rememberVoiceEdits(forbidden);
      service.info.privateImeOptions=null;
      keys.rememberVoiceEdits(Arrays.asList(
          new VoiceEdits.Change("correct","lundi","mardi"),
          new VoiceEdits.Change("replace","gauche","droit"),
          new VoiceEdits.Change("delete","Exemple sensible à retirer.",""),
          new VoiceEdits.Change("replace","une phrase","un passage"),
          new VoiceEdits.Change("correct","455391","938782"),
          new VoiceEdits.Change("replace","Alice","Sophie"),
          new VoiceEdits.Change("correct","d’Alice","demain"),
          new VoiceEdits.Change("correct","pareil","pareil"),
          new VoiceEdits.Change("unknown","interdit","secret")));
    }finally{keys.forget();service.onWindowHidden();}
    keys.rememberVoiceEdits(forbidden);
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    Context c=test.getTargetContext();
    check("org.diclair.ime.verification".equals(c.getPackageName()),"Copie de vérification obligatoire");
    String alias="org.diclair.ime.voicecheck."+Journal.uid(),db=alias+".db";
    Journal journal=new Journal(c,db,alias);
    try{
      FutureTask<Void> task=new FutureTask<>(()->{exercise(c,journal);return null;});
      test.runOnMainSync(task);task.get();
      JournalSummary summary=new JournalSummary();
      Journal.Batch batch=Journal.IO.submit(()->{
        journal.options.edit().putString("dest",Journal.USB).putBoolean(Journal.PLAIN,true).commit();
        return journal.pack(0,Journal.LIMIT,summary,true);
      }).get(15,TimeUnit.SECONDS);
      check(batch!=null&&batch.count==5,"Filtrage du journal vocal");
      String[] statuses={"voice_correct","voice_replace","voice_delete","voice_replace","voice_correct"};
      String[] lines=new String(batch.file,StandardCharsets.UTF_8).split("\n");
      Arrays.fill(batch.file,(byte)0);
      check(lines.length==5,"Nombre de commandes journalisées");
      Set<String> ids=new HashSet<>();
      for(int i=0;i<lines.length;i++){
        JSONObject o=new JSONObject(lines[i]);
        check(ids.add(o.getString("id"))&&"voice_edit".equals(o.getString("type"))
            &&statuses[i].equals(o.getString("status")),"Type ou statut de commande");
        check(o.length()==(i<2?10:8),"Colonnes inattendues");
        if(i<2){
          check((i==0?"lundi":"gauche").equals(o.getString("before"))
              &&(i==0?"mardi":"droit").equals(o.getString("after")),"Paire de mots");
        }else check(!o.has("before")&&!o.has("after"),"Suppression ou phrase en clair");
      }
      check(summary.totals().getInt("voiceEdits")==5&&summary.totals().getInt("gestures")==0,
          "Séparation des gestes et des commandes");
      out.putString("voice_edits_log","PASS");
    }finally{
      Journal.IO.submit(()->{journal.close();}).get(15,TimeUnit.SECONDS);
      c.deleteDatabase(db);c.deleteSharedPreferences(alias);
      KeyStore keys=KeyStore.getInstance("AndroidKeyStore");keys.load(null);
      if(keys.containsAlias(alias))keys.deleteEntry(alias);
    }
  }
}
