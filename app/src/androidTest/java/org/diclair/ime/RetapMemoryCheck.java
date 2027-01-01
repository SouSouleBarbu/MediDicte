package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.*;

/** Synthetic, isolated choices. No user preferences or clipboard reads. */
final class RetapMemoryCheck {
  private static void check(boolean ok,String step){if(!ok)throw new AssertionError(step);}
  private static void expect(SharedPreferences p,String left,String word,String right,String expected){
    check(expected.equals(RetapMemory.lookup(p,left,word,right)),"Choix mémorisé pour "+word+" vers "+expected);
  }
  private static void idle()throws Exception{
    PersonalMemory.IO.submit(()->{}).get(15,TimeUnit.SECONDS);
  }
  private static int forget(SharedPreferences p,String word)throws Exception{
    CompletableFuture<Integer> done=new CompletableFuture<>();
    PersonalMemory.forgetWord(p,word,done::complete);
    return done.get(15,TimeUnit.SECONDS);
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    Context app=test.getTargetContext();
    check("org.diclair.ime.verification".equals(app.getPackageName()),"Essai isolé requis");
    idle();
    String name="retap_memory_fixture";
    SharedPreferences p=app.getSharedPreferences(name,Context.MODE_PRIVATE);
    try{
      p.edit().clear().putBoolean("on",true).putBoolean(Journal.CONTEXT,true).commit();
      RetapMemory.learn(p,"Une ","voie"," rauque.","voix");
      check(!p.contains(RetapMemory.COUNT),"Écriture avant consentement");
      PersonalMemory.setting(p,true);idle();
      RetapMemory.learn(p,"Une ","voie"," rauque.","voix");
      expect(p,"Une ","voie"," veineuse.","");
      expect(p,"Cette ","voie"," rauque.","");
      expect(p,"Elle a une ","VOIE"," rauque !","voix");
      RetapMemory.learn(p,"Une ","voie"," rauque.","voûte");
      expect(p,"une ","voie"," rauque","voûte");
      RetapMemory.unlearn(p,"Une ","voie"," rauque.","voûte");
      expect(p,"une ","voie"," rauque","voix");
      RetapMemory.learn(p,"Je vais ","a"," Paris","à");
      expect(p,"Demain je VAIS ","a"," Paris","à");
      expect(p,"Il ","a"," faim","");
      RetapMemory.learn(p,"Douleur ","thoracik"," stable","thoracique");
      RetapMemory.learn(p,"","1234","","un");
      RetapMemory.learn(p,"","autre","","deux mots");
      RetapMemory.learn(p,"","rien","","RIEN");
      check(p.getInt(RetapMemory.COUNT,0)==3,"Choix valides uniquement");
      String sealed=p.getString("retapData","");
      check(!sealed.isEmpty()&&!sealed.contains("thoracique"),"Stockage local protégé");
      byte[] decoded=PersonalMemory.unseal(sealed,"RetapChoices/1".getBytes(StandardCharsets.US_ASCII));
      try{
        String text=new String(decoded,StandardCharsets.ISO_8859_1);
        check(!text.contains("rauque")&&!text.contains("Paris")&&!text.contains("paris")
            &&!text.contains("stable")&&!text.contains("thoracik"),"Contexte ou faute en clair");
      }finally{Arrays.fill(decoded,(byte)0);}
      RetapMemory.forgetCache();
      expect(p,"Douleur ","thoracik"," stable","thoracique");
      p.edit().remove(Journal.CONTEXT).putInt("contextEpoch",1).commit();
      expect(p,"Douleur ","thoracik"," stable","");
      RetapMemory.learn(p,"Un ","bonjor"," amical","bonjour");
      expect(p,"Un ","bonjor"," amical","");
      RetapMemory.learn(p,"","Bonjor","","bonjour");
      expect(p,"Autre ","bonjor","","bonjour");
      RetapMemory.unlearn(p,"","Bonjor","","bonjour");
      expect(p,"","bonjor","","");
      p.edit().putBoolean(Journal.CONTEXT,true).commit();
      PersonalMemory.setting(p,false);idle();
      expect(p,"Douleur ","thoracik"," stable","");
      RetapMemory.learn(p,"Douleur ","thoracik"," stable","thoraciques");
      check(forget(p,"VOIX")==1&&forget(p,"VOIX")==0,"Oubli de la cible pendant la pause");
      check(forget(p,"a")==1,"Oubli de la source");
      check(p.getInt(RetapMemory.COUNT,0)==2,"Conservation des choix indépendants");
      PersonalMemory.setting(p,true);idle();
      expect(p,"Douleur ","thoracik"," stable","thoracique");
      expect(p,"Une ","voie"," rauque.","");
      check(forget(p,"STABLE")==1,"Oubli d’un voisin");
      expect(p,"Douleur ","thoracik"," stable","");
      check(!p.contains(PersonalMemory.COUNT)&&!p.contains(NextPreferences.COUNT),"Compartiments distincts");
      String saved=p.getString("retapData","");
      p.edit().putString("retapData","bad").commit();
      expect(p,"","bonjor","","");
      check(p.getBoolean(RetapMemory.ERROR,false),"Lecture invalide signalée");
      p.edit().putString("retapData",saved).commit();
      expect(p,"","bonjor","","");
      check(!p.contains(RetapMemory.ERROR),"Récupération du stockage");
      // Exercise the same staged operation as reset without deleting the shared
      // Keystore key while unrelated verification fixtures may still exist.
      RetapMemory.clear(p.edit()).commit();
      check(!p.contains("retapData")&&!p.contains(RetapMemory.COUNT),"Réinitialisation incomplète");
      out.putString("retap_memory","PASS");
    }finally{
      PersonalMemory.setting(p,false);idle();
      p.edit().clear().commit();app.deleteSharedPreferences(name);
    }
  }
}
