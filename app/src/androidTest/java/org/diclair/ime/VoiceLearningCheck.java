package org.diclair.ime;

import android.app.Instrumentation;
import android.content.*;
import android.os.Bundle;
import java.util.*;

final class VoiceLearningCheck {
  private static void require(boolean ok){if(!ok)throw new AssertionError("Apprentissage de dictée");}
  private static CorrectionBook correct(Context c,String raw,String from,String to,boolean manual){
    CorrectionBook b=new CorrectionBook((i,v,w,a,s)->{});
    b.voice("session",5,raw,VoiceLearning.watch(c,raw,w->false));
    int pos=5+raw.indexOf(from);
    require(pos>=5);
    if(manual){
      b.edit(pos,pos+from.length(),"","manual");
      b.checkpoint();
      for(int i=0;i<to.length();i++)b.edit(pos+i,pos+i,to.substring(i,i+1),"manual");
    }else b.edit(pos,pos+from.length(),to,"suggestion");
    b.checkpoint();
    return b;
  }
  private static void bench(Context c,Bundle out,String name,String[][] rows,String[] controls){
    int before=0,after=0,stable=0;
    for(String[] r:rows){
      String sample=r[0]+r[1]+".",held="Aujourd’hui, "+r[0]+r[1]+r[3],expected="Aujourd’hui, "+r[0]+r[2]+r[3];
      if(VoiceLearning.adapt(c,held).equals(expected))before++;
      for(int i=0;i<3;i++){
        CorrectionBook b=correct(c,sample,r[1],r[2],i!=1);
        require(VoiceLearning.adapt(c,held).equals(held));
        b.finish();
      }
      if(VoiceLearning.adapt(c,held).equals(expected))after++;
      require(VoiceLearning.adapt(c,held,w->true).equals(held));
    }
    for(String control:controls)if(VoiceLearning.adapt(c,control).equals(control))stable++;
    require(before==0&&after==rows.length&&stable==controls.length);
    out.putString("voice_profile_"+name,"n="+rows.length+",before="+before+",after="+after+",controls="+controls.length+",preserved="+stable);
  }
  static void run(Instrumentation test,Bundle out){
    Context c=test.getTargetContext();
    require(c.getPackageName().equals("org.diclair.ime.verification"));
    SharedPreferences settings=c.getSharedPreferences("format-dictee",0);
    boolean set=settings.contains("voiceLearning"),old=VoiceLearning.enabled(c);
    settings.edit().putBoolean("voiceLearning",true).apply();
    VoiceLearning.reset(c);
    String a="La toux est grâce.",b="La toux est grasse.";
    try{
      for(int i=0;i<3;i++){
        correct(c,a,"grâce","grasse",true).invalidate();
        CorrectionBook reverted=correct(c,a,"grâce","grasse",false);
        int start=5+a.indexOf("grâce");
        reverted.edit(start,start+6,"grâce","manual");reverted.finish();
      }
      require(VoiceLearning.adapt(c,a).equals(a));
      require(VoiceLearning.confirm(c,a,b));
      require(VoiceLearning.adapt(c,a).equals(b));
      settings.edit().putBoolean("voiceLearning",false).apply();
      require(VoiceLearning.adapt(c,a).equals(a)&&!VoiceLearning.confirm(c,a,b));
      settings.edit().putBoolean("voiceLearning",true).apply();
      correct(c,b,"grasse","grâce",true).finish();
      require(VoiceLearning.adapt(c,a).equals(a)&&VoiceLearning.adapt(c,b).equals(b));
      CorrectionBook pending=correct(c,a,"grâce","grasse",false);
      VoiceLearning.reset(c);pending.finish();
      bench(c,out,"courant",new String[][]{
        {"je reçois le ","coli","colis"," lundi."},{"on prend le ","verre","vert"," demain."},
        {"je regarde la ","meteo","météo"," locale."},{"je vais en ","cour","cours"," de français."},
        {"elle arrive en ","tramwai","tramway"," demain."},{"on a une ","reunion","réunion"," cet après-midi."}
      },new String[]{"Je bois un verre.","Il joue dans la cour.","Grâce à lui.","Je reçois le colis.","Je vais en voiture.","Le petit verre."});
      bench(c,out,"medical",new String[][]{
        {"la toux est ","grâce","grasse"," depuis hier."},{"le patient décrit une ","dispnée","dyspnée"," d’effort."},
        {"la radio montre un ","epanchement","épanchement"," pleural."},{"on demande un ","ionograme","ionogramme"," demain."},
        {"le patient présente une ","disphonie","dysphonie"," persistante."},{"je demande une ","echographie","échographie"," demain."}
      },new String[]{"La toux est sèche.","Il va mieux grâce à elle.","La toux est grâce à lui.","La patiente décrit une douleur.","Douleur à gauche.","Le patient a 65 ans."});
      out.putString("voice_profile","PASS");
    }finally{
      VoiceLearning.reset(c);
      if(set)settings.edit().putBoolean("voiceLearning",old).apply();else settings.edit().remove("voiceLearning").apply();
    }
  }
}
