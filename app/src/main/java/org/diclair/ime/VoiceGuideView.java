package org.diclair.ime;

import android.content.Context;
import android.view.View;
import android.widget.*;
import static android.view.ViewGroup.LayoutParams.*;
import static org.diclair.ime.Ui.*;

/** Keyboard is read-only. In the activity, each phrase expands to a worked example. */
final class VoiceGuideView {
  private VoiceGuideView() {}
  static LinearLayout build(Context c,boolean compact){
    LinearLayout list=col(c);
    list.setBackground(bg(c,WHITE,16));
    pad(list,compact?12:14,6);
    int index=0;
    for(VoiceGuide.Entry item:VoiceGuide.ENTRIES){
      if(index++>0){
        View line=new View(c);
        line.setBackgroundColor(PALE);
        full(list,line,1);
      }
      LinearLayout card=col(c);
      pad(card,0,compact?7:11);
      LinearLayout title=row(c);
      flex(title,label(c,item.action,compact?12:14,MUTED,false),WRAP_CONTENT,1);
      card.addView(title,MATCH_PARENT,WRAP_CONTENT);
      space(card,3);
      card.addView(label(c,"« "+item.phrase+" »",compact?15:16,JADE,true),MATCH_PARENT,WRAP_CONTENT);
      if(!compact){
        TextView hint=label(c,"Exemple  ＋",13,JADE,true);
        title.addView(hint);
        TextView example=label(c,item.example+"\n→ "+item.result,15,INK,false);
        example.setPadding(0,dp(c,8),0,0);
        example.setVisibility(View.GONE);
        card.addView(example,MATCH_PARENT,WRAP_CONTENT);
        card.setFocusable(true);
        card.setOnClickListener(v->{
          boolean reveal=example.getVisibility()!=View.VISIBLE;
          example.setVisibility(reveal?View.VISIBLE:View.GONE);
          hint.setText(reveal?"Masquer  −":"Exemple  ＋");
          if(reveal)example.announceForAccessibility(example.getText());
        });
      }
      list.addView(card,MATCH_PARENT,WRAP_CONTENT);
    }
    space(list,12);
    list.addView(label(c,"Alphabet radio",16,JADE,true));
    space(list,6);
    TextView alphabet=label(c,VoiceGuide.RADIO,14,INK,false);
    alphabet.setLineSpacing(dp(c,6),1);
    list.addView(alphabet,MATCH_PARENT,WRAP_CONTENT);
    for(String tip:new String[]{VoiceGuide.SPELL,VoiceGuide.NATURAL,VoiceGuide.LIMITS,VoiceGuide.CHOICES,VoiceGuide.SKIP,VoiceGuide.UNDO}){
      space(list,10);
      list.addView(label(c,tip,14,MUTED,false),MATCH_PARENT,WRAP_CONTENT);
    }
    space(list,10);
    return list;
  }
}
