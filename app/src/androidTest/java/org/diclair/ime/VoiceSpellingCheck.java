package org.diclair.ime;

import android.app.Instrumentation;
import android.os.Bundle;
import java.io.*;
import java.nio.*;
import org.json.JSONObject;

final class VoiceSpellingCheck {
  private static final String[] EXPECTED={"ACFA","ECG","IRM","BPCO","CRP","TDM","TGV","PDF","USB","SNCF","GPS","RSVP","ACFA","ECG","TGV","PDF","","","",""};
  static short[] read(Instrumentation test,String name)throws Exception{
    try(InputStream in=test.getContext().getAssets().open("voiceEdits/"+name+".pcm");
        ByteArrayOutputStream data=new ByteArrayOutputStream()){
      byte[] b=new byte[16384];
      for(int n;(n=in.read(b))!=-1;)data.write(b,0,n);
      short[] pcm=new short[data.size()/2];
      ByteBuffer.wrap(data.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
      return pcm;
    }
  }
  static void run(Instrumentation test,Bundle out,Engine e)throws Exception{
    int[] correct=new int[5];
    int changed=0,unrecognized=0;
    for(int i=0;i<EXPECTED.length;i++){
      short[] pcm=read(test,"letters"+(i+1));
      String raw=e.transcribe(pcm,pcm.length);
      VoiceSpelling.Result s=VoiceSpelling.parse(raw);
      boolean control=i>=16;
      boolean ok=control?(!raw.isEmpty()&&s.count==0&&!s.uncertain&&raw.equals(s.text)):
          (s.count==1&&!s.uncertain&&s.text.replaceAll("[.?!]$","").equals(EXPECTED[i]));
      if(ok)correct[i<6?0:i<12?1:i<14?2:i<16?3:4]++;
      else if(s.count>0)changed++;else unrecognized++;
      out.putString("spell_sample_"+(i+1),new JSONObject().put("raw",raw).put("text",s.text)
          .put("target",EXPECTED[i]).put("ok",ok).put("uncertain",s.uncertain).put("count",s.count).toString());
    }
    out.putString("spell_radio_medical",correct[0]+"/6");
    out.putString("spell_radio_courant",correct[1]+"/6");
    out.putString("spell_direct_medical",correct[2]+"/2");
    out.putString("spell_direct_courant",correct[3]+"/2");
    out.putString("spell_controls",correct[4]+"/4");
    out.putInt("spell_missed",unrecognized);
    out.putInt("spell_wrong",changed);
    if(correct[4]!=4)throw new AssertionError("Épellation déclenchée sur la parole courante");
    out.putString("spell_audio","PASS");
    String[] targets={"ACFA","ECG","IRM","BPCO","CRP","TDM","TGV","PDF","USB","SNCF","GPS","RSVP","ACFA","ECG","TGV","PDF","ACFA","ECG","IRM","BPCO","CRP","TDM","TGV","PDF","USB","SNCF","GPS","RSVP","ACFA","ECG","TGV","PDF","ACFA","ECG","IRM","BPCO","CRP","TDM","TGV","PDF","USB","SNCF","GPS","RSVP","ACFA","ECG","IRM","BPCO","CRP","TDM","TGV","PDF","USB","SNCF","GPS","RSVP","ACFA","ECG","IRM","BPCO","CRP","TDM","TGV","PDF","USB","SNCF","GPS","RSVP","ECBU","VNI","AVC","FAV","OAP","IMC","VTC","FAQ","TVA","SMS","RDV","RIB"};
    int[] scores=new int[8];
    int errors=0;
    for(int i=0;i<targets.length;i++){
      short[] pcm=read(test,"letters"+(i+21));
      String raw=e.transcribe(pcm,pcm.length);
      VoiceSpelling.Result s=VoiceSpelling.parse(raw);
      boolean ok=s.count==1&&!s.uncertain&&s.text.replaceAll("[.?!]$","").equals(targets[i]);
      if(ok)scores[i<12?0:i<16?1:i<28?2:i<32?3:i<44?4:i<56?5:i<68?6:7]++;
      else if(s.count>0)errors++;
      out.putString("spell_sample_"+(i+21),new JSONObject().put("raw",raw).put("text",s.text)
          .put("target",targets[i]).put("ok",ok).put("uncertain",s.uncertain).put("count",s.count).toString());
    }
    out.putString("spell_extra",java.util.Arrays.toString(scores));
    out.putInt("spell_extra_wrong",errors);
  }
}
