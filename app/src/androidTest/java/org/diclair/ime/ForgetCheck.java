package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Looper;
import java.util.Arrays;
import java.util.concurrent.*;

/** Synthetic choices in a disposable preferences file in the verification package. */
final class ForgetCheck {
  private static final float[] PATH={200,100,0,350,140,10,700,210,23};
  private static final String[] BAD={"acfa","aqfa"},GOOD={"aqfa","acfa"},OTHER={"pulls","pouls"};
  private static void check(boolean ok,String message){
    if(!ok)throw new AssertionError(message);
  }
  private static void idle()throws Exception{
    PersonalMemory.IO.submit(()->{}).get(15,TimeUnit.SECONDS);
  }
  private static CompletableFuture<Integer> remove(SharedPreferences p,String word){
    CompletableFuture<Integer> result=new CompletableFuture<>();
    PersonalMemory.forgetWord(p,word,n->{
      if(Looper.myLooper()!=Looper.getMainLooper())result.completeExceptionally(new AssertionError("Fil du rappel"));
      else result.complete(n);
    });
    return result;
  }
  private static int forget(SharedPreferences p,String word)throws Exception{
    return remove(p,word).get(15,TimeUnit.SECONDS);
  }
  private static void expect(SharedPreferences p,String context,String... words){
    check(NextPreferences.favorites(p,context).equals(Arrays.asList(words)),"Prédictions après oubli");
  }
  private static void preserved(SharedPreferences p)throws Exception{
    check(p.getInt(PersonalMemory.COUNT,0)==1&&p.getInt(NextPreferences.COUNT,0)==3,"Compteurs ciblés");
    check(PersonalMemory.read(p).size()==1,"Relecture des préférences");
    PersonalMemory.Sample sample=new PersonalMemory.Sample(PATH,0,p);
    check(sample.order(p,BAD)==BAD,"Choix de glissement conservé par erreur");
    check("pouls".equals(sample.order(p,OTHER)[0]),"Choix de glissement indépendant perdu");
    expect(p,"suspicion de","douleur");
    expect(p,"aqfa");
    expect(p,"acfa","stable");
    expect(p,"merci","beaucoup");
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    Context app=test.getTargetContext();
    check("org.diclair.ime.verification".equals(app.getPackageName()),"Paquet isolé requis");
    idle();
    Journal journal=Journal.get(app);
    long before=Journal.IO.submit(journal::count).get(10,TimeUnit.SECONDS);
    String name="forget_word_fixture";
    SharedPreferences p=app.getSharedPreferences(name,Context.MODE_PRIVATE);
    try{
      p.edit().clear().putBoolean("on",true).putBoolean(Journal.CONTEXT,true).commit();
      PersonalMemory.setting(p,true);idle();
      PersonalMemory.Sample stale=new PersonalMemory.Sample(PATH,0,p);
      stale.choose(p,BAD,"AQFA");
      stale.choose(p,OTHER,"pouls");
      new PersonalMemory.Sample(PATH,2,p).choose(p,GOOD,"ACFA");
      int epoch=NextPreferences.epoch(p);
      NextPreferences.choose(p,epoch,"suspicion de","douleur");
      NextPreferences.choose(p,epoch,"suspicion de","AQFA");
      NextPreferences.choose(p,epoch,"aqfa","stable");
      NextPreferences.choose(p,epoch,"acfa","stable");
      NextPreferences.choose(p,epoch,"merci","beaucoup");
      idle();
      check("aqfa".equals(stale.order(p,BAD)[0]),"Préférence de départ");
      expect(p,"suspicion de","aqfa","douleur");
      expect(p,"aqfa","stable");
      check(p.getInt(PersonalMemory.COUNT,0)==3&&p.getInt(NextPreferences.COUNT,0)==5,"Préparation");

      CountDownLatch gate=new CountDownLatch(1);
      PersonalMemory.IO.submit(()->gate.await(10,TimeUnit.SECONDS));
      CompletableFuture<Integer> removed;
      try{
        removed=remove(p,"AqFa");
        stale.choose(p,BAD,"AQFA");
        NextPreferences.choose(p,epoch,"suspicion de","AQFA");
      }finally{gate.countDown();}
      check(removed.get(15,TimeUnit.SECONDS)==4,"Nombre d’observations supprimées");
      preserved(p);
      check(forget(p,"AQFA")==0,"Oubli répété");
      stale.choose(p,BAD,"aqfa");
      NextPreferences.choose(p,epoch,"suspicion de","AQFA");
      PersonalMemory.setting(p,false);PersonalMemory.setting(p,true);idle();
      preserved(p);
      // Failing to read one of the two models must not partially edit the other.
      String next=p.getString("nextChoiceData",null);
      p.edit().putString("nextChoiceData","broken").commit();
      check(forget(p,"pouls")==-1&&PersonalMemory.read(p).size()==1,"Suppression partielle");
      p.edit().putString("nextChoiceData",next).commit();

      PersonalMemory.setting(p,false);idle();
      check(forget(p,"POULS")==1&&forget(p,"douleur")==1,"Oubli en pause");
      check(!PersonalMemory.enabled(p)&&!p.contains("learnData"),"Réactivation ou résidu de glissement");
      PersonalMemory.setting(p,true);idle();
      expect(p,"suspicion de");expect(p,"acfa","stable");expect(p,"merci","beaucoup");
      PersonalMemory.Sample fresh=new PersonalMemory.Sample(PATH,0,p);
      fresh.choose(p,BAD,"aqfa");idle();
      check("aqfa".equals(fresh.order(p,BAD)[0]),"L’oubli ne doit pas interdire un nouvel apprentissage");
      check(before==Journal.IO.submit(journal::count).get(10,TimeUnit.SECONDS),"Journal modifié");
      out.putString("forget_word","PASS");
    }finally{
      PersonalMemory.setting(p,false);idle();
      p.edit().clear().commit();app.deleteSharedPreferences(name);
    }
  }
}
