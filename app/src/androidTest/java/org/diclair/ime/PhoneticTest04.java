package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

final class PhoneticTest04 {
 static final String[] MODES={"legacy","span","context","both"};
 static void testSynthetic(SpanPhonetics04 engine)throws Exception{
  engine.old.selfCheck();
  for(String input:new String[]{"Le colis est en route.","Le patient prend 500 mg de paracétamol.","Elle ne prend pas de traitement, sans douleur.","Ordonnance de Mme Amoksissiline.","Mon adresse est test@example.com","Trajet vers le théâtre. Le billet coûte trois euros.","Traitement par amoxicilline."}){
    for(int k=0;k<4;k++){
      List<SpanPhonetics04.Pick> options=engine.propose(input,(k&1)!=0,k>=2);
      if(!options.isEmpty())throw new AssertionError();
    }
  }
  String fake="Prescription de paracé tamolle.";
  // The target may be known or filtered by the installed vocabulary. Test a synthetic split with unknown fragments.
  boolean found=false;
  for(String sample:new String[]{"Prescription de amoxici lline.","Prescription de amoksissi line.","Traitement par céftri axone.","Prescription de azithro mycine.",fake}){
   List<SpanPhonetics04.Pick> opts=engine.propose(sample,true,true);
   for(SpanPhonetics04.Pick option:opts) if(option.source.equals("span")&&option.n>1)found=true;
  }
  if(!found)throw new AssertionError();
  for(String phrase:new String[]{"Prescription de amoxici-lline.","Prescription de amoxici lline.","Prescription de amoxici‑lline."}){
   List<SpanPhonetics04.Pick> opts=engine.propose(phrase,true,true);
   if(opts.isEmpty()||!PharmaCatalog.key(opts.get(0).to).equals("amoxicilline"))throw new AssertionError();
  }
  for(String phrase:new String[]{"Prescription de amoxici. Lline.","Prescription de amoxici 5 lline.","Prescription de amoxici sans lline.","Prescription de amoxici/lline.","Prescription de Mme Amoxici-lline.","Prescription de amoxici + lline.","Prescription de amoxici 50 mg lline.","Ordonnance de la patiente. Elle lit le journal."}){
   for(int k=0;k<4;k++)for(SpanPhonetics04.Pick p:engine.propose(phrase,(k&1)!=0,k>=2))
     if(p.n>1)throw new AssertionError();
  }
 }
 static void run(Instrumentation test,Bundle out)throws Exception{
  Context c=test.getTargetContext();AudioOnly04.check(AudioOnly04.PKG.equals(c.getPackageName()));
  File root=c.getExternalFilesDir(null);AudioOnly04.check(root!=null);
  long start=System.nanoTime();
  SpanPhonetics04 engine=new SpanPhonetics04(c);
  out.putString("init_ms",String.valueOf((System.nanoTime()-start)/1e6));
  testSynthetic(engine);out.putString("controls","PASS");
  JSONArray raw;
  try(InputStream in=new FileInputStream(new File(root,"AudioOnly04.json"))){
   raw=new JSONArray(new String(TrialReplay.read(in,500000),StandardCharsets.UTF_8));
  }
  AudioOnly04.check(raw.length()==37);
  JSONArray result=new JSONArray();
  for(int i=0;i<raw.length();i++){
   JSONObject r=raw.getJSONObject(i);
   String text=r.getString("transcript");JSONObject tests=new JSONObject();
   for(int j=0;j<4;j++){
    int k=(i+j)%4;
    long ns=System.nanoTime();List<SpanPhonetics04.Pick> choices=engine.propose(text,(k&1)!=0,k>=2);
    double ms=(System.nanoTime()-ns)/1e6;
    JSONArray proposals=new JSONArray();
    for(SpanPhonetics04.Pick p:choices)proposals.put(p.json(text));
    tests.put(MODES[k],new JSONObject().put("ms",ms).put("suggestions",proposals));
   }
   result.put(new JSONObject().put("id",r.getString("id")).put("tests",tests));
  }
  AudioOnly04.save(root,"Phonetic04.json",result);
  Controls04.run(c,root,engine);out.putString("phon04","PASS");
 }
}
