package org.diclair.ime;

import android.app.Dialog;
import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.*;
import android.widget.EditText;
import java.lang.reflect.Field;
import java.util.concurrent.FutureTask;
import static android.text.InputType.*;
import static android.view.MotionEvent.*;

/** Real keyboard gestures and Android text layout. No live editor, picker or microphone. */
final class CursorCheck extends DictationService {
  private static final int MULTI=TYPE_CLASS_TEXT|TYPE_TEXT_FLAG_MULTI_LINE;
  private final Dialog dialog;
  private final EditorInfo info=new EditorInfo();
  private final View root;
  private final Azerty board;
  private final EditText editor;
  private InputConnection connection;
  private int anchor,head,pickers,checks,verticalKeys;
  private float x,y;
  private long since;

  private CursorCheck(Context c)throws Exception {
    attachBaseContext(c);
    dialog=new Dialog(c);
    editor=new EditText(c);
    // TextView consults these params when a selection span moves, even off-screen.
    editor.setLayoutParams(new ViewGroup.LayoutParams(900,ViewGroup.LayoutParams.WRAP_CONTENT));
    editor.setBackground(null);
    editor.setPadding(0,0,0,0);
    editor.setTypeface(Typeface.MONOSPACE);
    editor.setTextSize(TypedValue.COMPLEX_UNIT_PX,28);
    editor.setHorizontallyScrolling(false);
    info.inputType=MULTI;
    root=onCreateInputView();
    Field field=DictationService.class.getDeclaredField("typing");
    field.setAccessible(true);
    board=((Typing)field.get(this)).board;
  }
  @Override public Dialog getWindow(){return dialog;}
  @Override public EditorInfo getCurrentInputEditorInfo(){return info;}
  @Override public InputConnection getCurrentInputConnection(){return connection;}
  @Override boolean autoVoice(){return false;}
  @Override boolean deviceReady(){return true;}
  @Override void showPicker(){pickers++;}

  private static void layout(View v,int width){
    v.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    v.layout(0,0,width,v.getMeasuredHeight());
  }
  private void open(String text,int pos,int type,int width){
    onWindowHidden();
    editor.getLayoutParams().width=width;
    editor.setRawInputType(type);
    editor.setText(text);
    editor.setSelection(pos);
    layout(editor,width);
    InputConnection nativeEditor=editor.onCreateInputConnection(new EditorInfo());
    if(nativeEditor==null)throw new AssertionError("Éditeur Android indisponible");
    connection=new InputConnectionWrapper(nativeEditor,false){
      // The editor is off-screen. Deliver only arrow events directly to its normal key handler.
      @Override public boolean sendKeyEvent(KeyEvent e){
        int key=e.getKeyCode();
        if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){
          if(type!=MULTI)throw new AssertionError("Sortie verticale du champ");
          if(e.getAction()==KeyEvent.ACTION_DOWN)verticalKeys++;
        }else if(key!=KeyEvent.KEYCODE_DPAD_LEFT&&key!=KeyEvent.KEYCODE_DPAD_RIGHT)
          throw new AssertionError("Touche inattendue "+key);
        return editor.dispatchKeyEvent(e);
      }
      private void checkRead(){
        if((type&TYPE_MASK_VARIATION)==TYPE_TEXT_VARIATION_PASSWORD)
          throw new AssertionError("Lecture du champ protégé");
      }
      @Override public CharSequence getTextBeforeCursor(int n,int f){checkRead();return super.getTextBeforeCursor(n,f);}
      @Override public CharSequence getTextAfterCursor(int n,int f){checkRead();return super.getTextAfterCursor(n,f);}
      @Override public CharSequence getSelectedText(int f){checkRead();return super.getSelectedText(f);}
      @Override public ExtractedText getExtractedText(ExtractedTextRequest r,int f){checkRead();return super.getExtractedText(r,f);}
      @Override public SurroundingText getSurroundingText(int l,int r,int f){checkRead();return super.getSurroundingText(l,r,f);}
    };
    info.inputType=type;
    info.initialSelStart=anchor=pos;
    info.initialSelEnd=head=pos;
    onStartInput(info,false);onStartInputView(info,false);onWindowShown();
    layout(root,1080);
    if(typingConnection()!=connection)throw new AssertionError("Champ de test inactif");
    for(Azerty.Key k:board.keys)if(k.title.equals("space")){
      x=k.rect.centerX();y=k.rect.centerY();return;
    }
    throw new AssertionError("Barre d’espace absente");
  }
  private void open(String text,int pos){open(text,pos,MULTI,900);}
  private void sync(){
    int a=editor.getSelectionStart(),b=editor.getSelectionEnd();
    if(a!=anchor||b!=head)onUpdateSelection(anchor,head,a,b,-1,-1);
    anchor=a;head=b;
  }
  private void finger(int action,float dx,float dy,long elapsed){
    if(action==ACTION_DOWN)since=SystemClock.uptimeMillis();
    MotionEvent event=MotionEvent.obtain(since,since+elapsed,action,
        (x+dx)*board.sx,(y+dy)*board.sy,0);
    try{board.onTouchEvent(event);}finally{event.recycle();}
    sync();
  }
  private void drag(float dx,float dy){
    finger(ACTION_DOWN,0,0,0);
    finger(ACTION_MOVE,dx,dy,60);
    finger(ACTION_UP,dx,dy,90);
  }
  private void expect(String name,String text,int pos){
    if(!text.contentEquals(editor.getText())||anchor!=pos||head!=pos||pickers!=0)
      throw new AssertionError(name+" attendu "+pos+", obtenu "+anchor+"/"+head+
          ", texte intact="+text.contentEquals(editor.getText())+", sélecteur="+pickers);
    checks++;
  }
  private int line(){return editor.getLayout().getLineForOffset(head);}
  private void verify(Bundle out){
    String common="Je vais au marché demain.";
    open(common,3);
    drag(100,3);expect("Trois pas rapides",common,6);
    drag(-36,-4);expect("Un pas à gauche",common,5);
    finger(ACTION_DOWN,0,0,0);
    for(int i=1;i<=10;i++)finger(ACTION_MOVE,10*i,2,12*i);
    expect("Mouvement lent",common,8);
    finger(ACTION_MOVE,0,0,185);
    finger(ACTION_UP,0,0,260);
    expect("Retour au départ sans sélecteur",common,5);
    editor.setSelection(3,10);sync();
    drag(-36,0);expect("Sélection vers le début",common,3);
    editor.setSelection(10,3);sync();
    drag(36,0);expect("Sélection vers la fin",common,10);
    open(common,1);drag(-100,0);expect("Borne gauche",common,0);
    open(common,common.length()-1);drag(100,0);expect("Borne droite",common,common.length());
    String accents="aé\uD83E\uDE7Ae\u0301b";
    open(accents,1);
    drag(100,0);expect("Accent, emoji et accent décomposé",accents,accents.length()-1);
    drag(-100,0);expect("Graphèmes en sens inverse",accents,1);

    String medical="ACFA stable\nRythme sinusal\nSuivi prévu";
    int second=medical.indexOf("Rythme"),third=medical.indexOf("Suivi");
    open(medical,third+4);
    drag(-4,-98);expect("Deux lignes vers le haut",medical,4);
    drag(3,52);expect("Une ligne vers le bas",medical,second+4);
    drag(0,52);expect("Retour au point de départ",medical,third+4);
    String wrapped="Le patient décrit une douleur modérée du genou droit après la marche.";
    open(wrapped,0,MULTI,310);
    if(editor.getLineCount()<3)throw new AssertionError("Texte de test non replié");
    int middle=editor.getLayout().getLineStart(1)+2;
    editor.setSelection(middle);sync();
    drag(0,-52);expect("Remonter une ligne visuelle",wrapped,2);
    if(line()!=0)throw new AssertionError("Repli vers le haut");
    drag(0,52);expect("Descendre une ligne visuelle",wrapped,middle);
    if(line()!=1)throw new AssertionError("Repli vers le bas");
    if(verticalKeys!=6)throw new AssertionError("Flèches verticales reçues "+verticalKeys);
    out.putString("cursor_visual","PASS");

    open(medical,0);
    drag(1,-100);expect("Début de document",medical,0);
    editor.setSelection(medical.length());sync();
    drag(0,53);expect("Fin de document",medical,medical.length());
    if(verticalKeys!=6)throw new AssertionError("Sortie verticale du document");
    open(medical,third+4);
    finger(ACTION_DOWN,0,0,0);
    finger(ACTION_MOVE,66,2,65);
    finger(ACTION_MOVE,66,-52,136);
    finger(ACTION_UP,66,-52,205);
    expect("Virage sans lever le doigt",medical,second+6);
    finger(ACTION_DOWN,0,0,0);
    finger(ACTION_UP,-97,0,50);
    expect("Déplacement sans événement intermédiaire",medical,second+3);
    finger(ACTION_DOWN,0,0,0);
    finger(ACTION_MOVE,65,0,60);
    finger(ACTION_CANCEL,65,0,80);
    finger(ACTION_UP,130,0,90);
    expect("Interruption après deux pas",medical,second+5);
    finger(ACTION_DOWN,0,0,0);
    open(common,3);
    finger(ACTION_UP,130,0,90);
    expect("Autre champ avant le relâchement",common,3);
    out.putString("cursor_edges","PASS");

    open(common,5,TYPE_CLASS_TEXT,900);
    drag(0,-100);expect("Monoligne",common,5);
    open("abc123",4,TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_PASSWORD,900);
    drag(-36,0);expect("Déplacement protégé","abc123",3);
    drag(0,52);expect("Monoligne protégé","abc123",3);
    out.putString("cursor_protected","PASS");
    open("Bonjour",7);
    finger(ACTION_DOWN,0,0,0);
    finger(ACTION_CANCEL,0,0,50);
    finger(ACTION_UP,100,0,80);
    expect("Geste annulé","Bonjour",7);
    drag(3,-2);expect("Espace avec léger tremblement","Bonjour ",8);
    finger(ACTION_DOWN,0,0,0);
    board.hold();
    finger(ACTION_UP,0,0,650);
    if(pickers!=1||!"Bonjour ".contentEquals(editor.getText())||head!=8)
      throw new AssertionError("Appui long immobile");
    out.putString("cursor_space_checks",Integer.toString(checks+1));
    out.putString("cursor_space","PASS");
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    FutureTask<Void> task=new FutureTask<>(()->{
      CursorCheck service=new CursorCheck(test.getTargetContext());
      try{service.verify(out);}finally{service.onWindowHidden();}
      return null;
    });
    test.runOnMainSync(task);
    task.get();
  }
}
