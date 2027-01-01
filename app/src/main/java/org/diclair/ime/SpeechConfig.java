package org.diclair.ime;

import android.content.*;

/** Immutable per-dictation snapshot, with no writes to the original keyboard settings. */
final class SpeechConfig {
  static final String STORE="speech-options-v1";
  static final int BASE=1,PLUMED=2,PERSONAL=4,LEARNED=8,DRUG=16,RECHECK=32,TERMS=64,SILENCE=128;
  static final int[] FLAGS={BASE,PLUMED,PERSONAL,LEARNED,DRUG,RECHECK,TERMS,SILENCE};
  static final String[] NAMES={"Vocabulaire médical français","Expressions du pack Plumed","Mon dictionnaire et mes règles",
    "Corrections vocales déjà apprises","Médicaments · proposer les alternatives","Réécouter les confusions sur le signal",
    "Règles du pack médical · demander confirmation","Raccourcir les silences prolongés"};
  static final String[] PROFILES={"Réglages 0.6.8","Rapide","Équilibré","Précision maximale"};
  final int beam,strength,mask,post,seconds,expiry,profile;
  SpeechConfig(int profile,int beam,int strength,int mask,int post,int seconds,int expiry){
    this.profile=profile;this.beam=beam;this.strength=strength;this.mask=mask;
    this.post=post;this.seconds=seconds;this.expiry=expiry;
  }
  static SpeechConfig preset(int i){
    switch(i){
      case 1:return new SpeechConfig(i,1,1,PERSONAL|LEARNED,PostProcess.TYPOGRAPHY,0,45);
      case 2:return new SpeechConfig(i,0,1,BASE|PERSONAL|LEARNED|DRUG|RECHECK|SILENCE,PostProcess.BALANCED,0,45);
      case 3:return new SpeechConfig(i,5,2,255,PostProcess.ALL,0,45);
      default:return new SpeechConfig(0,1,0,0,0,0,45);
    }
  }
  boolean has(int flag){return (mask&flag)!=0;}
  boolean nativeOnly(){return beam==1&&strength==0&&mask==0&&post==0&&seconds==0;}
  static SpeechConfig read(Context c){
    SharedPreferences p=c.getSharedPreferences(STORE,0);
    return new SpeechConfig(p.getInt("profile",0),p.getInt("beam",1),p.getInt("strength",0),
        p.getInt("mask",0),p.getInt("post",0),p.getInt("seconds",0),p.getInt("expiry",45));
  }
  void save(Context c){
    c.getSharedPreferences(STORE,0).edit().putInt("profile",profile).putInt("beam",beam)
      .putInt("strength",strength).putInt("mask",mask).putInt("post",post)
      .putInt("seconds",seconds).putInt("expiry",expiry).apply();
  }
}
