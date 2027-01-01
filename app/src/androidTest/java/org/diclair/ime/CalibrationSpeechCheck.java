package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.util.Arrays;

/** The reference phrase never enters the engine. A single synthetic speaker
 * reads the same prompts used by Ma voix in two distinct sets. */
final class CalibrationSpeechCheck {
  static void run(Instrumentation test,Bundle out,Engine e)throws Exception{
    Context c=test.getTargetContext();
    if(!"org.diclair.ime.verification".equals(c.getPackageName())||!VoiceLearning.enabled(c))
      throw new AssertionError("Copie de test requise");
    int[][] counts=new int[2][8];
    VoiceLearning.reset(c);
    try{
      for(int set=0;set<2;set++)for(int i=0;i<VoiceCalibration.SIZE;i++){
        short[] pcm=VoiceSpellingCheck.read(test,"calib"+(set*VoiceCalibration.SIZE+i+1));
        String raw;
        try{raw=e.transcribe(pcm,pcm.length);}finally{Arrays.fill(pcm,(short)0);}
        String expected=VoiceCalibration.prompt(set==1,i);
        int[] row=counts[VoiceCalibration.medical(i)?1:0];
        if(set==0){
          if(!VoiceLearning.candidate(raw,expected).isEmpty()&&VoiceLearning.confirm(c,raw,expected))row[0]++;
          continue;
        }
        VoiceCalibration.Score score=new VoiceCalibration.Score(expected,raw,VoiceLearning.adapt(c,raw));
        row[1]++;row[2]+=score.words;row[3]+=score.rawErrors;row[4]+=score.personalErrors;
        if(score.rawErrors==0)row[5]++;
        if(score.personalErrors==0)row[6]++;
        if(score.personalErrors>score.rawErrors)row[7]++;
      }
      for(int i=0;i<counts.length;i++){
        int[] r=counts[i];
        if(r[1]!=8||r[2]==0||r[7]!=0)throw new AssertionError("Mesure voix synthétique "+Arrays.toString(r));
        out.putString(i==0?"calibration_pcm_courant":"calibration_pcm_medical",
          "learned="+r[0]+",n="+r[1]+",words="+r[2]+",before="+r[3]+",after="+r[4]+",rawExact="+r[5]+",personalExact="+r[6]+",loss="+r[7]);
      }
      out.putString("calibration_pcm","PASS");
    }finally{VoiceLearning.reset(c);}
  }
}
