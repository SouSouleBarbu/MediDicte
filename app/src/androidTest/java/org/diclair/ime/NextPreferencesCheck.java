package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import java.util.*;
import java.util.concurrent.*;

/** Uses only the isolated verification package, synthetic choices and a disposable preferences file. */
final class NextPreferencesCheck {
  private static void waitIO()throws Exception{
    PersonalMemory.IO.submit(()->{}).get(15,TimeUnit.SECONDS);
  }
  private static void check(boolean ok,String message){
    if(!ok)throw new AssertionError(message);
  }
  private static void expect(SharedPreferences p,String context,String... words){
    check(NextPreferences.favorites(p,context).equals(Arrays.asList(words)),"Ordre des suites");
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    Context c=test.getTargetContext();
    if(!"org.diclair.ime.verification".equals(c.getPackageName()))return;
    waitIO();
    Journal j=Journal.get(c);
    check(!j.options.contains("learnData")&&!j.options.contains("nextChoiceData"),"Banc vierge requis");
    long before=Journal.IO.submit(j::count).get(10,TimeUnit.SECONDS);
    String name="next_preferences_fixture";
    SharedPreferences p=c.getSharedPreferences(name,Context.MODE_PRIVATE);
    try{
      p.edit().clear().putBoolean("on",true).commit();
      PersonalMemory.setting(p,true);waitIO();
      NextPreferences.choose(p,NextPreferences.epoch(p),"je suis","en");waitIO();
      check(!p.contains(NextPreferences.COUNT),"Contexte désactivé");
      p.edit().putBoolean(Journal.CONTEXT,true).commit();
      int v=NextPreferences.epoch(p);
      NextPreferences.choose(p,v,"je suis","à");
      NextPreferences.choose(p,v,"Je suis","À");
      NextPreferences.choose(p,v,"je suis","en");
      NextPreferences.choose(p,v,"merci","beaucoup");
      NextPreferences.choose(p,v,"merci","deux mots");
      NextPreferences.choose(p,v,"https://exemple.fr","par");
      waitIO();
      expect(p,"je suis","à","en");expect(p,"merci","beaucoup");expect(p,"il");
      check(p.getInt(NextPreferences.COUNT,0)==4,"Nombre de choix");
      String sealed=p.getString("nextChoiceData","");
      check(!sealed.isEmpty()&&!sealed.contains("je suis")&&!sealed.contains("beaucoup"),"Stockage privé");
      NextPreferences.forgetCache();NextPreferences.prepare(p);waitIO();
      expect(p,"je suis","à","en");
      // Revoke and re-enable context before a queued tap can reach the persistence worker.
      CountDownLatch gate=new CountDownLatch(1);
      PersonalMemory.IO.submit(()->gate.await(10,TimeUnit.SECONDS));
      try{
        NextPreferences.choose(p,v,"merci","pour");
        p.edit().remove(Journal.CONTEXT).putInt("contextEpoch",1).commit();
        expect(p,"merci");
        p.edit().putBoolean(Journal.CONTEXT,true).commit();
      }finally{gate.countDown();}
      NextPreferences.prepare(p);waitIO();expect(p,"merci","beaucoup");
      PersonalMemory.setting(p,false);waitIO();expect(p,"je suis");
      NextPreferences.choose(p,NextPreferences.epoch(p),"merci","pour");
      PersonalMemory.setting(p,true);waitIO();expect(p,"merci","beaucoup");
      int active=NextPreferences.epoch(p);
      NextPreferences.choose(p,active,"merci","pour");waitIO();
      expect(p,"merci","pour","beaucoup");
      check(PersonalMemory.IO.submit(()->PersonalMemory.read(p).size()).get(10,TimeUnit.SECONDS)==0,
          "Mélange avec les choix de glissement");
      PersonalMemory.reset(p);
      NextPreferences.choose(p,active,"merci","pour");waitIO();expect(p,"merci");
      check(!p.contains(NextPreferences.COUNT)&&!p.contains("nextChoiceData"),"Réinitialisation incomplète");
      check(before==Journal.IO.submit(j::count).get(10,TimeUnit.SECONDS),"Écriture indue dans le journal");
      out.putString("next_preferences","PASS");
    }finally{
      PersonalMemory.setting(p,false);PersonalMemory.reset(p);waitIO();
      p.edit().clear().commit();c.deleteSharedPreferences(name);
    }
  }
}
