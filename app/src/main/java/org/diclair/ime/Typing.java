package org.diclair.ime;

import android.content.*;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.*;
import java.util.*;

final class Typing implements Azerty.Host {
  private final DictationService service;
  final Azerty board;
  private long ticket;
  private String applied="",prefix="",suffix="",voice="";
  private int expected=-1;
  private boolean writing;
  private InputConnection owner;
  Typing(DictationService context){
    service=context;board=new Azerty(context,this);
  }
  void forget(){
    voice="";clear();board.cancelTouch();
  }
  void remember(String text){
    voice=Glide.memory(text);
  }
  void clear(){
    ticket++;applied=prefix=suffix="";expected=-1;owner=null;board.setChoices(new String[0],false);
  }
  void moved(int start,int end){
    if(writing)return;
    if(start!=end||(expected!=-1&&start!=expected))clear();
  }
  private String before(InputConnection ic){
    CharSequence v=ic.getTextBeforeCursor(140,0);return v==null?"":v.toString();
  }
  private String after(InputConnection ic){
    CharSequence v=ic.getTextAfterCursor(24,0);return v==null?"":v.toString();
  }
  private static String cap(String s,int shift){
    if(shift==0||s.isEmpty())return s;
    if(shift==2)return s.toUpperCase(Locale.FRANCE);
    return s.substring(0,1).toUpperCase(Locale.FRANCE)+s.substring(1);
  }
  @Override public void glide(float[] coords,int shift){
    clear();
    InputConnection ic=service.typingConnection();
    if(ic==null||!TextUtils.isEmpty(ic.getSelectedText(0)))return;
    if(!Glide.ready()){board.notice("Chargement du glissement…");return;}
    String left=before(ic),right=after(ic);
    boolean useContext=board.prefs.getBoolean("context",true);
    String[] words=Glide.context(useContext?left:"");
    int pos=service.cursor();
    long now=++ticket;
    boolean calibrated=board.prefs.getBoolean("cal",true);
    Glide.run(service,coords,words,useContext?voice:"",calibrated,(result,risk)->{
      if(now!=ticket||service.typingConnection()!=ic||pos!=service.cursor()||
          !left.equals(before(ic))||!right.equals(after(ic))||!TextUtils.isEmpty(ic.getSelectedText(0)))return;
      if(result.length==0){board.notice("Geste non reconnu");return;}
      for(int i=0;i<result.length;i++)result[i]=cap(result[i],shift);
      boolean pad=left.length()>0&&!Character.isWhitespace(left.charAt(left.length()-1))&&"([«’'-/".indexOf(left.charAt(left.length()-1))<0;
      String insertion=(pad?" ":"")+result[0];
      writing=true;boolean success;
      try{success=ic.commitText(insertion,1);}finally{writing=false;}
      if(success&&now==ticket&&service.typingConnection()==ic){
        prefix=left;suffix=right;applied=insertion;owner=ic;expected=pos<0?-1:pos+insertion.length();
        board.setChoices(result,risk);
      }
    });
  }
  private boolean replace(InputConnection ic,String word){
    if(applied.isEmpty()||owner!=ic||!TextUtils.isEmpty(ic.getSelectedText(0)))return false;
    String last=prefix+applied;
    if(!before(ic).equals(last.substring(Math.max(0,last.length()-140)))||!after(ic).equals(suffix))return false;
    int position=service.cursor();
    if(expected>=0&&position!=expected)return false;
    String value=word.isEmpty()?"":(applied.startsWith(" ")?" ":"")+word;
    if(value.equals(applied)){clear();return true;}
    String prior=applied;
    clear();writing=true;ic.beginBatchEdit();
    try{
      if(!ic.deleteSurroundingText(prior.length(),0))return false;
      if(!value.isEmpty()&&!ic.commitText(value,1)){ic.commitText(prior,1);return false;}
      return true;
    }finally{ic.endBatchEdit();writing=false;}
  }
  @Override public void action(String value){
    InputConnection ic=service.typingConnection();if(ic==null)return;
    if(value.startsWith("choice")){
      int k=value.charAt(6)-'0';
      if(k<board.suggestions.length&&!replace(ic,board.suggestions[k])){clear();board.notice("Curseur déplacé");}
      return;
    }
    if(value.equals("undo")||value.equals("del")&&!applied.isEmpty()){
      boolean ok=replace(ic,"");clear();
      if(!ok)board.notice("Aucun geste à annuler");
      return;
    }
    clear();
    switch(value){
      case "grid":service.showPicker();return;
      case "settings":service.openOptions();return;
      case "mic":service.toVoice();return;
      case "undo":return;
      case "paste":ic.performContextMenuAction(android.R.id.paste);return;
      case "left":case "right":
        service.sendDownUpKeyEvents(value.equals("left")?KeyEvent.KEYCODE_DPAD_LEFT:KeyEvent.KEYCODE_DPAD_RIGHT);return;
      case "return":
        if(!service.sendDefaultEditorAction(true))ic.commitText("\n",1);return;
      case "del":
        if(!TextUtils.isEmpty(ic.getSelectedText(0))){ic.commitText("",1);return;}
        if(!ic.deleteSurroundingTextInCodePoints(1,0))service.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        return;
      default:ic.commitText(value,1);
    }
  }
}
