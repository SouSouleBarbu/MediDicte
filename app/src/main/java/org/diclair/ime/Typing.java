package org.diclair.ime;

import android.content.*;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.*;
import java.util.*;
import org.json.*;

final class Typing implements Azerty.Host {
  private final DictationService service;
  final Azerty board;
  private long ticket,session;
  private String applied="",prefix="",suffix="",lastId="";
  private int expected=-1;
  private boolean writing;
  private InputConnection owner;
  private final Journal store;
  private final CorrectionBook changes;
  private final Runnable checkpoint;
  private Set<String> spoken=Collections.emptySet();
  private final Runnable forgetVoice=()->spoken=Collections.emptySet();
  private void clearVoice(){
    Models.MAIN.removeCallbacks(forgetVoice);
    forgetVoice.run();
  }
  private int contextMask(){
    EditorInfo field=service.getCurrentInputEditorInfo();
    if(field==null||!service.deviceReady()||!CorrectionBook.allowed(field.inputType,field.imeOptions)){
      clearVoice();
      return 0;
    }
    int options=0;
    for(int i=0;i<SwipeContext.KEYS.length;i++)
      if(board.prefs.getBoolean(SwipeContext.KEYS[i],SwipeContext.enabled(i)))options|=1<<i;
    if((options&SwipeContext.VOICE)==0)clearVoice();
    return options;
  }
  SwipeContext.Hint hint(String left){
    int options=contextMask();
    return new SwipeContext.Hint(left,spoken,options);
  }
  Typing(DictationService context){
    service=context;board=new Azerty(context,this);
    store=Journal.get(context);
    changes=new CorrectionBook((id,voice,original,after,status)->{
      if(!store.options.getBoolean("on",false))return;
      if(voice&&(!store.options.getBoolean("voice",false)||after.equals(original)))return;
      store.record(id,voice?"voice_edit":"gesture_outcome",o->{
        o.put("status",status);
        if(voice)o.put("before",Journal.cleanWord(original));
        if(!"ambiguous".equals(status)&&!"unknown".equals(status))
          o.put("after",Journal.cleanWord(after));
      });
    });
    checkpoint=changes::checkpoint;
  }
  boolean tracking(){
    EditorInfo field=service.getCurrentInputEditorInfo();
    return store.options.getBoolean("on",false)&&field!=null&&
        CorrectionBook.allowed(field.inputType,field.imeOptions)&&service.deviceReady();
  }
  void forget(){
    session++;
    clearVoice();
    Models.MAIN.removeCallbacks(checkpoint);
    changes.finish();clear();board.cancelTouch();
  }
  void releaseSuggestions(){clear();board.cancelTouch();}
  void rememberDictation(int at,String inserted){
    clearVoice();
    if((contextMask()&SwipeContext.VOICE)!=0){
      spoken=SwipeContext.spoken(inserted);
      Models.MAIN.postDelayed(forgetVoice,300000);
    }
    if(!tracking()||at<0)return;
    changes.edit(at,at,inserted,"dictation");
    if(store.options.getBoolean("voice",false)){
      String id=Journal.uid();
      store.record(id,"voice_insert",o->o.put("status","inserted"));
      changes.voice(id,at,inserted);
    }
    queue();
  }
  private void queue(){
    Models.MAIN.removeCallbacks(checkpoint);
    Models.MAIN.postDelayed(checkpoint,1800);
  }
  void clear(){
    ticket++;lastId=applied=prefix=suffix="";expected=-1;owner=null;board.setChoices(new String[0],false);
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
  private String begin(float[] points,int shift,boolean calibrated,int mask){
    if(!tracking())return "";
    String id=Journal.uid();float[] trace=points.clone();
    float edge=board.edge;int width=board.getWidth(),height=board.getHeight();
    String profile=Glide.profile(calibrated).name().toLowerCase(Locale.ROOT);
    store.record(id,"gesture",o->{
      try{
        JSONArray pts=new JSONArray();
        for(int j=0;j+2<trace.length;j+=3)
          pts.put(new JSONArray().put(Math.round(trace[j])).put(Math.round(trace[j+1])).put(Math.round(trace[j+2])));
        o.put("points",pts).put("layout","azerty-1068x460-ms").put("profile",profile)
          .put("calibrated",calibrated).put("width",width).put("height",height).put("edge",edge)
          .put("shift",shift).put("model","generic-ctx").put("contextOptions",mask).put("status","pending");
      }finally{Arrays.fill(trace,0);}
    });
    return id;
  }
  private void answer(String id,String status,String[] suggestions,boolean warn,TraceContext snapshot,String[] matches){
    if(id.isEmpty())return;
    Journal journal=store;
    TraceContext allowed=snapshot!=null&&snapshot.session==session&&tracking()&&journal.contextEnabled()?snapshot:null;
    journal.record(id,"gesture_result",o->{
      o.put("status",status).put("choices",new JSONArray(Arrays.asList(suggestions))).put("uncertain",warn);
      if(allowed!=null)journal.addContext(o,allowed,matches);
    });
  }
  @Override public void glide(float[] coords,int shift){
    clear();
    InputConnection ic=service.typingConnection();
    if(ic==null)return;
    boolean calibrated=false;
    int mask=contextMask();
    String id=begin(coords,shift,calibrated,mask);
    boolean capture=!id.isEmpty()&&store.contextEnabled();
    int consent=store.contextConsent();
    long activeSession=session;
    boolean selection=!TextUtils.isEmpty(ic.getSelectedText(0)),ready=Glide.ready();
    String left=capture||(!selection&&ready)?before(ic):"";
    SwipeContext.Hint used=new SwipeContext.Hint(left,spoken,mask);
    TraceContext snapshot=TraceContext.capture(capture,left,used,consent,activeSession);
    if(selection){answer(id,"selection",new String[0],false,snapshot,new String[0]);return;}
    if(!ready){answer(id,"not_ready",new String[0],false,snapshot,new String[0]);board.notice("Chargement du glissement…");return;}
    String right=after(ic);
    int pos=service.cursor();
    long now=++ticket;
    Glide.run(service,coords,calibrated,used,snapshot!=null&&snapshot.voiceAvailable,(result,risk,matches)->{
      if(now!=ticket||service.typingConnection()!=ic||pos!=service.cursor()||
          !left.equals(before(ic))||!right.equals(after(ic))||!TextUtils.isEmpty(ic.getSelectedText(0))){
        answer(id,"cancelled",result,risk,snapshot,matches);return;
      }
      if(result.length==0){answer(id,"no_match",result,risk,snapshot,matches);board.notice("Geste non reconnu");return;}
      for(int i=0;i<result.length;i++)result[i]=cap(result[i],shift);
      boolean pad=left.length()>0&&!Character.isWhitespace(left.charAt(left.length()-1))&&"([«’'-/".indexOf(left.charAt(left.length()-1))<0;
      String insertion=(pad?" ":"")+result[0];
      writing=true;boolean success;
      try{success=ic.commitText(insertion,1);}finally{writing=false;}
      if(success&&now==ticket&&service.typingConnection()==ic){
        prefix=left;suffix=right;applied=insertion;owner=ic;expected=pos<0?-1:pos+insertion.length();
        board.setChoices(result,risk);
        if(!id.isEmpty()&&tracking()){
          lastId=id;answer(id,"inserted",result,risk,snapshot,matches);
          changes.edit(pos,pos,insertion,"glide");
          changes.gesture(id,pos<0?-1:pos+(pad?1:0),result[0]);
          queue();
        }
      }else answer(id,success?"unknown":"rejected",result,risk,snapshot,matches);
    });
  }
  private boolean replace(InputConnection ic,String word){
    if(applied.isEmpty()||owner!=ic||!TextUtils.isEmpty(ic.getSelectedText(0)))return false;
    String last=prefix+applied;
    if(!before(ic).equals(last.substring(Math.max(0,last.length()-140)))||!after(ic).equals(suffix))return false;
    int position=service.cursor();
    if(expected>=0&&position!=expected)return false;
    String value=word.isEmpty()?"":(applied.startsWith(" ")?" ":"")+word;
    if(value.equals(applied)){if(tracking())changes.confirm(lastId);clear();return true;}
    String prior=applied;
    clear();writing=true;ic.beginBatchEdit();
    try{
      if(!ic.deleteSurroundingText(prior.length(),0))return false;
      if(!value.isEmpty()&&!ic.commitText(value,1)){ic.commitText(prior,1);return false;}
      if(tracking()){
        changes.edit(position-prior.length(),position,value,"suggestion");
        changes.checkpoint();queue();
      }
      return true;
    }finally{ic.endBatchEdit();writing=false;}
  }
  private void commit(InputConnection ic,String text){
    int a=service.rangeFrom(),b=service.rangeTo();
    if(ic.commitText(text,1)&&tracking()){
      changes.edit(a,b,text,"manual");
      if(!CorrectionBook.piece(text))changes.checkpoint();
      queue();
    }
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
      case "paste":clearVoice();changes.invalidate();ic.performContextMenuAction(android.R.id.paste);return;
      case "left":case "right":
        service.sendDownUpKeyEvents(value.equals("left")?KeyEvent.KEYCODE_DPAD_LEFT:KeyEvent.KEYCODE_DPAD_RIGHT);return;
      case "return":
        if(!service.sendDefaultEditorAction(true))commit(ic,"\n");else {clearVoice();changes.finish();}
        return;
      case "del":
        if(!TextUtils.isEmpty(ic.getSelectedText(0))){commit(ic,"");return;}
        int pos=service.cursor();
        boolean track=tracking();
        CharSequence prev=track?ic.getTextBeforeCursor(2,0):null;
        if(!ic.deleteSurroundingTextInCodePoints(1,0)){
          changes.invalidate();service.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        }else if(track&&prev!=null&&prev.length()>0){
          int n=Character.charCount(Character.codePointBefore(prev,prev.length()));
          changes.edit(pos-n,pos,"","manual");queue();
        }
        return;
      default:commit(ic,value);
    }
  }
}
