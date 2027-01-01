package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Test-only comparison of final IME text for identical audio-only decodes.
 * Neither references nor grades are sent to the service. No contact reader,
 * microphone, real editor, profile importer, journal or feedback action.
 */
final class HistoryVoiceCheck {
  private static final String[] MODES=HistorySwipeCheck.MODES;
  private static void require(boolean valid){
    if(!valid)throw new AssertionError("Invalid history voice replay or nonempty test state");
  }
  private static void isolated(Context app){
    require("org.diclair.ime.verification".equals(app.getPackageName()));
    require(!HistoryStore.busy()&&SpeechFeedback.enabled(app)&&SpeechFeedback.count(app)==0
        &&SpeechConfig.read(app).nativeOnly()&&VoiceLearning.enabled(app)
        &&!Journal.prefs(app).getBoolean("on",false)&&!ContactNames.enabled(app)
        &&PersonalWords.words(app).isEmpty()
        &&WordRules.all(app).equals(Collections.singletonMap("AQFA","ACFA")));
    for(String k:app.getSharedPreferences("voice-learning-v1",0).getAll().keySet())
      require(!k.startsWith("w."));
    for(int source=0;source<3;source++){
      HistoryStore.State state=HistoryStore.state(app,source);
      require(!state.enabled&&state.size==0&&state.messages==0);
    }
  }
  private static JSONArray read(File root)throws Exception{
    File file=new File(root,"AudioOnly04.json");
    require(file.isFile()&&file.length()<=500000);
    JSONArray raw;
    try(FileInputStream in=new FileInputStream(file)){
      raw=new JSONArray(new String(TrialReplay.read(in,500000),StandardCharsets.UTF_8));
    }
    require(raw.length()==37);
    Set<String> seen=new HashSet<>();
    for(int i=0;i<raw.length();i++){
      JSONObject r=raw.getJSONObject(i);
      String id=r.getString("id"),transcript=r.getString("transcript");
      require(seen.add(id)&&UUID.fromString(id).toString().equals(id)&&!transcript.trim().isEmpty()
          &&transcript.length()<=32768&&r.getInt("n")>0);
    }
    return raw;
  }
  private static void select(Field active,HistoryProfile profile)throws Exception{
    synchronized(HistoryStore.class){
      active.set(null,profile);
      require(HistoryStore.current()==profile);
    }
  }
  static void run(Instrumentation test,Bundle out,HistoryProfile gmail,HistoryProfile whatsapp,
                  HistoryProfile sms)throws Exception{
    Context app=test.getTargetContext();
    isolated(app);
    HistoryStore.prepare(app);
    require(HistoryStore.current().size()==0&&!PharmaLexicon.medicines(app).isEmpty());
    File root=app.getExternalFilesDir(null);require(root!=null);
    JSONArray raw=read(root),rows=new JSONArray();
    for(int i=0;i<raw.length();i++)rows.put(new JSONObject().put("id",raw.getJSONObject(i).getString("id")));
    HistorySwipeCheck.Conditions conditions=new HistorySwipeCheck.Conditions(gmail,whatsapp,sms);
    HistoryProfile[] profiles=conditions.profiles;
    int passes=0;
    int epoch=HistoryStore.epoch();
    Field active=HistoryStore.class.getDeclaredField("active");active.setAccessible(true);
    try{
      for(int m=0;m<profiles.length;m++){
        HistoryProfile selected=profiles[m];
        int present=m&conditions.available;
        if(present!=m){
          require(profiles[present]==selected&&present<m);
          for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            row.put(MODES[m],row.getString(MODES[present]));
          }
          continue;
        }
        select(active,selected);
        AutoSpeechUiCheck editor=AutoSpeechUiCheck.replayEditor(test);
        try{
          for(int i=0;i<raw.length();i++){
            require(HistoryStore.current()==selected&&HistoryStore.epoch()==epoch);
            String inserted=editor.insertForReplay(raw.getJSONObject(i).getString("transcript"));
            require(HistoryStore.current()==selected&&HistoryStore.epoch()==epoch);
            JSONObject row=rows.getJSONObject(i);
            row.put(MODES[m],inserted);
          }
        }finally{editor.closeReplay();}
        isolated(app);
        passes++;
      }
    }finally{select(active,HistoryProfile.empty());}
    require(passes==(1<<Integer.bitCount(conditions.available)));
    AudioOnly04.save(root,"HistoryVoice.json",rows);
    out.putString("history_voice_aliases",conditions.aliases().toString());
    out.putInt("history_voice_passes",passes);
    out.putString("history_voice","PASS");
  }
}
