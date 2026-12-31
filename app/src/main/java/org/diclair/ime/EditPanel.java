package org.diclair.ime;

import android.view.*;
import android.widget.*;
import static android.view.ViewGroup.LayoutParams.*;
import static org.diclair.ime.Ui.*;

/** Keyboard-height editing tools. State is tied to one input session, never saved to disk. */
final class EditPanel extends LinearLayout {
  private final DictationService service;
  private final Typing typing;
  private final Azerty board;
  private final TextView message;
  private final Button back,selecting,undo,redo,mic,replace,history,all,paste,remove;
  private final LinearLayout tools,casing;
  private boolean selectionMode;
  boolean selectingRange(){return selectionMode&&getVisibility()==VISIBLE;}

  EditPanel(DictationService context,Typing host){
    super(context);service=context;typing=host;board=host.board;
    setVisibility(GONE);setOrientation(VERTICAL);setBackgroundColor(board.paper);
    setSaveFromParentEnabled(false);
    pad(this,5,4);
    LinearLayout head=line();
    back=key(head,"ABC","close","Revenir au clavier",1);
    message=label(context,"Édition",15,board.ink,true);
    message.setGravity(Gravity.CENTER);message.setMaxLines(2);
    message.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
    message.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
    head.addView(message,new LayoutParams(0,MATCH_PARENT,2.4f));
    mic=key(head,"Micro","mic","Ouvrir la dictée",1);
    replace=key(head,"Remplacer par dictée","dictateSelection","Remplacer par dictée",2.65f);
    replace.setMaxLines(2);
    tint(replace,board.accent,board.paper);
    LinearLayout corrections=line();
    undo=key(corrections,"Annuler","undo","Annuler la dernière modification",1);
    redo=key(corrections,"Rétablir","redo","Rétablir la modification annulée",1);
    history=key(corrections,"Historique","history","Historique du presse-papiers",1.25f);
    LinearLayout actions=line();
    all=key(actions,"Tout","all","Tout sélectionner",.8f);
    key(actions,"Couper","cut","Couper la sélection",1);
    key(actions,"Copier","copy","Copier la sélection",1);
    paste=key(actions,"Coller","paste","Coller la dernière copie Android",1);
    remove=key(actions,"Supprimer","deleteSelection","Supprimer la sélection",1.12f);
    boolean dark=android.graphics.Color.luminance(board.paper)<.5f;
    tint(remove,dark?0xff492b34:0xffffe8e9,dark?0xffffb1b8:RED);
    casing=line();
    key(casing,"minuscules","lower","Mettre en minuscules",1);
    key(casing,"Majuscule","initial","Mettre la première lettre en majuscule",1);
    key(casing,"MAJUSCULES","upper","Mettre en majuscules",1.15f);
    LinearLayout navigation=line();
    key(navigation,"←","left","Gauche",.8f);
    key(navigation,"↑","up","Haut",.8f);
    selecting=key(navigation,"Sélection","select","Mode sélection",1.5f);
    key(navigation,"↓","down","Bas",.8f);
    key(navigation,"→","right","Droite",.8f);
    tools=line();
    key(tools,"Début","home","Début",.85f);
    key(tools,"Fin","end","Fin",.65f);
    key(tools,"Ajouter le mot","add","Ajouter au dictionnaire personnel",1.6f);
    key(tools,"Dico","dict","Gérer le dictionnaire",.8f);
    selection(false);
  }
  void selection(boolean show){
    selectionMode=show;
    // Hide the ordinary microphone while the explicit replacement action is visible.
    int normal=show?GONE:VISIBLE,selected=show?VISIBLE:GONE;
    mic.setVisibility(normal);history.setVisibility(normal);all.setVisibility(normal);
    paste.setVisibility(normal);tools.setVisibility(normal);selecting.setVisibility(normal);
    replace.setVisibility(selected);remove.setVisibility(selected);casing.setVisibility(selected);
    tint(back,show?board.extra:board.accent,show?board.ink:board.paper);
    feedback(show?"Sélection":"Édition");
  }
  private LinearLayout line(){
    LinearLayout l=row(getContext());
    addView(l,new LayoutParams(MATCH_PARENT,0,1));return l;
  }
  private Button key(LinearLayout line,String name,String action,String description,float weight){
    Button b=btn(getContext(),name,false,v->{
      if(v.getVisibility()==VISIBLE&&line.getVisibility()==VISIBLE)run(action);
    });
    b.setTextSize(name.length()==1?22:14);
    b.setContentDescription(description);pad(b,2,1);b.setMaxLines(1);
    b.setAutoSizeTextTypeUniformWithConfiguration(10,name.length()==1?24:15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
    tint(b,action.equals("close")?board.accent:board.key,action.equals("close")?board.paper:board.ink);
    LayoutParams params=new LayoutParams(0,MATCH_PARENT,weight);
    int d=dp(getContext(),3);params.setMargins(d,d,d,d);line.addView(b,params);return b;
  }
  @Override protected void onMeasure(int ws,int hs){
    int w=MeasureSpec.getSize(ws);float d=getResources().getDisplayMetrics().density;
    int h=ImeEdges.boardHeight(Math.min(w/1080f,d/2.625f),d,getResources().getDisplayMetrics().heightPixels,board.navigationHeight);
    super.onMeasure(ws,MeasureSpec.makeMeasureSpec(resolveSize(h,hs),MeasureSpec.EXACTLY));
  }
  void feedback(String status){
    message.setText(selectionMode&&"Édition".equals(status)?"Sélection":status);
    boolean on=typing.edits.selecting();
    tint(selecting,on?board.accent:board.extra,on?board.paper:board.ink);
    selecting.setSelected(on);
    undo.setEnabled(typing.edits.canUndo());undo.setAlpha(undo.isEnabled()?1f:.46f);
    redo.setEnabled(typing.edits.canRedo());redo.setAlpha(redo.isEnabled()?1f:.46f);
  }
  private void run(String key){
    if(getVisibility()!=VISIBLE||service.typingConnection()==null)return;
    switch(key){
      case "close":service.closeHistory();break;
      case "mic":service.closeHistory();service.toVoice();break;
      case "history":service.closeHistory();service.openHistory();break;
      case "dict":service.closeHistory();service.openDictionary();break;
      case "add":typing.addWord();break;
      case "paste":
        feedback(typing.paste(service.typingConnection(),null)?"Texte collé":"Collage impossible");break;
      default:typing.edit(key);
    }
  }
}
