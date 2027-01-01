package org.diclair.ime;

import static android.view.ViewGroup.LayoutParams.*;
import static org.diclair.ime.Ui.*;
import android.text.TextUtils;
import android.view.View;
import android.view.inputmethod.InputConnection;
import android.widget.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** A single, horizontally scrollable row of per-span actions for the last dictation.
 * No global undo or user keystroke is treated as a rejection. */
final class SpeechStrip extends HorizontalScrollView {
  private final DictationService service;
  private final Typing typing;
  private final LinearLayout row;
  private final List<Action> actions=new ArrayList<>();
  private InputConnection owner;
  private EditHistory.Mark anchor;
  private boolean writing;

  private static final class Action {
    final AutoSpeech.Edit edit;
    int start;
    Action(AutoSpeech.Edit e,int at){edit=e;start=at;}
  }
  SpeechStrip(DictationService service,Typing typing){
    super(service);this.service=service;this.typing=typing;
    setBackgroundColor(PAPER);setFillViewport(true);
    row=Ui.row(service);pad(row,6,2);addView(row,WRAP_CONTENT,WRAP_CONTENT);
    setVisibility(GONE);
  }
  void dismiss(){
    owner=null;anchor=null;actions.clear();row.removeAllViews();setVisibility(GONE);
  }
  void moved(int a,int b){
    if(!writing&&anchor!=null&&(a!=anchor.start()||b!=anchor.end()))dismiss();
  }
  void present(InputConnection ic,int at,AutoSpeech.Result result){
    dismiss();
    if(result==null||result.applied.isEmpty()&&result.suggestions.isEmpty()||ic!=service.typingConnection())return;
    EditHistory.Mark after=typing.edits.voiceAnchor(ic,at,result.text);
    if(after==null)return;
    owner=ic;anchor=after;
    List<AutoSpeech.Edit> all=new ArrayList<>(result.applied);all.addAll(result.suggestions);
    all.sort(Comparator.comparingInt(e->e.a));
    int offset=at;
    for(AutoSpeech.Edit e:all){
      actions.add(new Action(e,offset+e.a));
      if(e.level>AutoSpeech.REVIEW)offset+=e.to.length()-e.from.length();
    }
    // Surface the corrections requiring attention before the discreet undo buttons.
    actions.sort(Comparator.comparingInt(a->a.edit.level==AutoSpeech.VISIBLE?0:
         a.edit.level==AutoSpeech.QUIET?1:2));
    render();
  }
  private void render(){
    row.removeAllViews();
    if(actions.isEmpty()){dismiss();return;}
    for(Action action:actions){
      AutoSpeech.Edit edit=action.edit;
      boolean undo=edit.level!=AutoSpeech.REVIEW;
      String title=undo?(edit.level==AutoSpeech.VISIBLE?"Corrigé · "+edit.to+"   ↶ Annuler":"↶ Annuler · "+edit.to)
          :edit.from+"  →  "+edit.to;
      Button button=btn(service,title,edit.level==AutoSpeech.VISIBLE,v->choose(action));
      button.setTextSize(13);button.setMaxLines(1);button.setEllipsize(TextUtils.TruncateAt.END);
      button.setContentDescription(undo?"Annuler la correction de "+edit.from+" en "+edit.to:
          "Proposer "+edit.to+" à la place de "+edit.from);
      row.addView(button,WRAP_CONTENT,dp(service,44));space(row,6);
    }
    Button close=btn(service,"×",false,v->dismiss());close.setContentDescription("Fermer les corrections");
    row.addView(close,dp(service,44),dp(service,44));
    setVisibility(VISIBLE);scrollTo(0,0);
  }
  private void choose(Action action){
    if(writing||!actions.contains(action))return;
    AutoSpeech.Edit e=action.edit;
    boolean undo=e.level!=AutoSpeech.REVIEW;
    String old=undo?e.to:e.from, replacement=undo?e.from:e.to;
    InputConnection ic=owner;
    if(ic==null||ic!=service.typingConnection()||!typing.speechPermitted()) {dismiss();return;}
    EditHistory.Mark updated;
    writing=true;
    try{updated=typing.reviseSpeech(ic,anchor,action.start,old,replacement,undo);}
    finally{writing=false;}
    if(updated==null||owner!=ic||ic!=service.typingConnection()||!typing.speechPermitted()){
      dismiss();return;
    }
    anchor=updated;
    actions.remove(action);
    for(Action a:actions)if(a.start>action.start)a.start+=replacement.length()-old.length();
    render();
    if(undo){
      boolean remember=typing.speechMayLearn(e);
      if(remember)SpeechFeedback.reject(service,e.from,e.to);
      typing.board.notice(remember?"Annulé · Je proposerai ce changement":"Correction annulée");
    }else typing.board.notice("Suggestion appliquée");
  }
}
