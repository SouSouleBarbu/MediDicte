package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

final class HistoryCheck {
  private static void require(boolean v){if(!v)throw new AssertionError();}
  private static HistoryProfile fake(Context c,boolean mail)throws Exception{
    // Deliberately separate synthetic sources. None of the benchmark references are used.
    StringBuilder data=new StringBuilder();
    String[] end={"le lundi","le mardi","le jeudi","le dimanche","le vendredi","au printemps",
                  "le soir","après le repas","pour la semaine","à la maison","sur le port","en ville"};
    for(String when:end){
      if(mail)data.append("From demo@example.org Thu Jan  1 08:15:00 2026\nFrom: demo@example.org\nX-Gmail-Labels: Sent\nContent-Type: text/plain; charset=UTF-8\n\nNotre prochaine réunion de travail ").append(when).append(".\n");
      else data.append("01/01/2026, 12:05 - Démo: Pour le prochain voyage en famille ").append(when).append(".\n");
    }
    if(mail)data.append("From other@example.org Thu Jan  1 08:16:00 2026\nFrom: other@example.org\n\nAutre envoi.\n");
    else data.append("01/01/2026, 12:06 - Autre: Autre envoi.\n");
    HistoryProfile.Builder b=new HistoryProfile.Builder(HistoryProfile.vocabulary(c.getAssets().open("glide/lex.tsv")));
    HistoryImport.Stats s=HistoryImport.read(new ByteArrayInputStream(data.toString().getBytes(StandardCharsets.UTF_8)),mail,
        Collections.singleton(mail?"demo@example.org":"Démo"),b::accept);
    HistoryProfile p=b.finish();
    require(s.accepted==12&&p.messages==12&&p.size()>0);
    ByteArrayOutputStream bytes=new ByteArrayOutputStream();p.write(bytes);
    return HistoryProfile.read(new ByteArrayInputStream(bytes.toByteArray()));
  }
  private static HistoryProfile load(Context c,boolean gmail,String kind)throws Exception{
    if(kind.equals("fixture"))return fake(c,gmail);
    require(kind.equals("personal"));
    try(InputStream input=new FileInputStream(new File(c.getExternalFilesDir(null),gmail?"Gmail.hist":"WhatsApp.hist"))){
      return HistoryProfile.read(input);
    }
  }
  static void run(Instrumentation test,Bundle out,String mode)throws Exception{
    Context app=test.getTargetContext();require("org.diclair.ime.verification".equals(app.getPackageName()));
    String[] args=mode.split("-");require(args.length==2);
    HistoryProfile g=load(app,true,args[0]),w=load(app,false,args[0]);
    HistoryProfile sms;
    if(args[0].equals("fixture")){
      HistoryProfile.Builder b=new HistoryProfile.Builder(HistoryProfile.vocabulary(app.getAssets().open("glide/lex.tsv")));
      String xml="<smses><sms type='1' body='autre message'/><sms type='2' body='à la plage lundi'/><sms type='2' body='à la plage mardi'/><mms msg_box='2'><parts><part ct='text/plain' text='à la plage jeudi'/></parts></mms></smses>";
      HistoryImport.Stats st=HistoryImport.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)),2,Collections.emptySet(),b::accept);
      sms=b.finish();require(st.seen==4&&st.accepted==3&&sms.count("plage")==3);
    }else try(InputStream in=new FileInputStream(new File(app.getExternalFilesDir(null),"Sms.hist"))){
      sms=HistoryProfile.read(in);
    }
    out.putInt("sms_messages",sms.messages);
    require(args[0].equals("fixture")||g.size()+w.size()+sms.size()>0);
    out.putInt("gmail_messages",g.messages);out.putInt("whatsapp_messages",w.messages);
    if(args[0].equals("fixture")){
      HistoryProfile both=HistoryProfile.combine(g,w);
      require(both.favorites("notre prochaine",Collections.emptyList()).contains("réunion"));
      require(both.favorites("le prochain",Collections.emptyList()).contains("voyage"));
      require(!g.favorites("le prochain",Collections.emptyList()).contains("voyage"));
      require(!w.favorites("notre prochaine",Collections.emptyList()).contains("réunion"));
      String[] choices={"village","voyage"};
      require("voyage".equals(both.rerank(choices,"le prochain")[0])&&"village".equals(g.rerank(choices,"le prochain")[0]));
      require("village".equals(both.rerank(choices,"")[0])&&"village".equals(both.rerank(choices,"dans ce")[0]));
      NextWords m=new NextWords(new ByteArrayInputStream("le prochain\tmois jour train\n".getBytes(StandardCharsets.UTF_8)));
      require(!HistoryStore.priority(app));
      require(Arrays.equals(m.predict("le prochain "),both.next(m,"le prochain ",Collections.emptyList(),false)));
      require("voyage".equals(both.next(m,"le prochain ",Collections.emptyList(),true)[0]));
      AutoSpeech motor=new AutoSpeech(app);
      String raw="Notre prochaine reunion de travail.";
      require(motor.apply(raw,(a,b)->false,both).text.contains("réunion"));
      require(motor.apply(raw,(a,b)->true,both).text.equals(raw));
      require(motor.apply(raw,(a,b)->false,w).text.equals(raw));
      out.putString("history_control","PASS");
    }
    if(args[1].equals("swipe"))HistorySwipeCheck.run(test,out,g,w,sms);
    else if(args[1].equals("voice"))HistoryVoiceCheck.run(test,out,g,w,sms);
    else require(args[1].equals("control"));
  }
}
