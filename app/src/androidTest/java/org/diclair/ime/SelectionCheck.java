package org.diclair.ime;

import android.app.Dialog;
import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.*;
import android.widget.Button;
import android.widget.EditText;
import java.lang.reflect.Field;
import java.util.concurrent.FutureTask;
import static android.text.InputType.*;
import static android.view.MotionEvent.*;

/** Multi-touch IME exercise with a real, off-screen Android text layout. */
final class SelectionCheck extends DictationService {
  private static final int MULTI=TYPE_CLASS_TEXT|TYPE_TEXT_FLAG_MULTI_LINE;
  // IDs intentionally differ from their indexes, including after a pointer leaves.
  private static final int SHIFT=3,SPACE=7,THIRD=11;
  private final Dialog dialog;
  private final EditorInfo info=new EditorInfo();
  private final View root;
  private final Azerty board;
  private final EditText editor;
  private InputConnection connection;
  private int anchor,head,checks,verticalKeys;
  private int shiftStart=-1,heldArrow;
  private String original;
  private float shiftX,shiftY,spaceX,spaceY;
  private long since,elapsed;

  private SelectionCheck(Context c)throws Exception {
    attachBaseContext(c);
    dialog=new Dialog(c);
    editor=new EditText(c);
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
  @Override void showPicker(){throw new AssertionError("Sélecteur de clavier inattendu");}

  private static void layout(View v,int width){
    v.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    v.layout(0,0,width,v.getMeasuredHeight());
  }
  private Azerty.Key key(String title){
    for(Azerty.Key k:board.keys)if(title.equals(k.title))return k;
    throw new AssertionError("Touche absente "+title);
  }
  private void open(String text,int pos,int type,int width){
    onWindowHidden();
    original=text;
    editor.getLayoutParams().width=width;
    editor.setRawInputType(type);
    editor.setText(text);
    editor.setSelection(pos);
    layout(editor,width);
    InputConnection nativeEditor=editor.onCreateInputConnection(new EditorInfo());
    if(nativeEditor==null)throw new AssertionError("Éditeur Android indisponible");
    connection=new InputConnectionWrapper(nativeEditor,false){
      @Override public boolean sendKeyEvent(KeyEvent e){
        int k=e.getKeyCode(),action=e.getAction();
        if(type!=MULTI||(action!=KeyEvent.ACTION_DOWN&&action!=KeyEvent.ACTION_UP))
          throw new AssertionError("Touche inattendue "+k);
        if(k==KeyEvent.KEYCODE_SHIFT_LEFT){
          if(action==KeyEvent.ACTION_DOWN){
            if(shiftStart!=-1)throw new AssertionError("Double appui sur Maj");
            shiftStart=verticalKeys;
          }else{
            if(shiftStart<0||heldArrow!=0||verticalKeys==shiftStart)
              throw new AssertionError("Relâchement de Maj sans flèche complète");
            shiftStart=-1;
          }
        }else{
          if(k!=KeyEvent.KEYCODE_DPAD_UP&&k!=KeyEvent.KEYCODE_DPAD_DOWN)
            throw new AssertionError("Touche inattendue "+k);
          if(shiftStart<0)throw new AssertionError("Flèche en dehors de Maj");
          if(action==KeyEvent.ACTION_DOWN){
            if(!e.isShiftPressed()||heldArrow!=0)throw new AssertionError("Flèche verticale sans Maj ou répétée");
            heldArrow=k;verticalKeys++;
          }else{
            if(heldArrow!=k)throw new AssertionError("Flèche relâchée sans appui");
            heldArrow=0;
          }
        }
        return editor.dispatchKeyEvent(e);
      }
      @Override public boolean performContextMenuAction(int id){
        throw new AssertionError("Aucune commande de presse-papiers dans un geste");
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
    shiftX=key("shift").rect.centerX();shiftY=key("shift").rect.centerY();
    spaceX=key("space").rect.centerX();spaceY=key("space").rect.centerY();
  }
  private void open(String text,int pos){open(text,pos,MULTI,900);}
  private void sync(){
    int a=editor.getSelectionStart(),b=editor.getSelectionEnd();
    if(a!=anchor||b!=head)onUpdateSelection(anchor,head,a,b,-1,-1);
    anchor=a;head=b;
  }
  private void event(int action,int delta,float dx,float dy,int... ids){
    if(action==ACTION_DOWN){since=SystemClock.uptimeMillis();elapsed=0;}
    elapsed+=delta;
    PointerProperties[] props=new PointerProperties[ids.length];
    PointerCoords[] coords=new PointerCoords[ids.length];
    for(int i=0;i<ids.length;i++){
      int id=ids[i];
      props[i]=new PointerProperties();props[i].id=id;props[i].toolType=TOOL_TYPE_FINGER;
      PointerCoords point=coords[i]=new PointerCoords();
      point.x=(id==SHIFT?shiftX:id==SPACE?spaceX+dx:860)*board.sx;
      point.y=(id==SHIFT?shiftY:id==SPACE?spaceY+dy:530)*board.sy;
      point.pressure=1;point.size=1;
    }
    MotionEvent e=MotionEvent.obtain(since,since+elapsed,action,ids.length,props,coords,
        0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
    try{board.onTouchEvent(e);}finally{e.recycle();}
    if(shiftStart!=-1||heldArrow!=0)throw new AssertionError("Maj ou flèche encore appuyée");
    sync();
  }
  private void begin(){
    event(ACTION_DOWN,0,0,0,SHIFT);
    event(ACTION_POINTER_DOWN|(1<<ACTION_POINTER_INDEX_SHIFT),80,0,0,SHIFT,SPACE);
  }
  private void move(float dx,float dy){event(ACTION_MOVE,55,dx,dy,SHIFT,SPACE);}
  private void release(float dx,float dy,boolean shiftFirst){
    int first=shiftFirst?0:1;
    event(ACTION_POINTER_UP|(first<<ACTION_POINTER_INDEX_SHIFT),15,dx,dy,SHIFT,SPACE);
    if(tools.getVisibility()==View.VISIBLE)
      throw new AssertionError("Panneau ouvert avant le retrait du dernier doigt");
    event(ACTION_UP,25,dx,dy,shiftFirst?SPACE:SHIFT);
  }
  private void drag(float dx,float dy,boolean shiftFirst){
    begin();move(dx,dy);release(dx,dy,shiftFirst);
  }
  private void expect(String step,int a,int b,boolean panel){
    boolean visible=tools.getVisibility()==View.VISIBLE;
    if(!original.contentEquals(editor.getText())||anchor!=a||head!=b||visible!=panel||
        (board.getVisibility()==View.VISIBLE)==panel){
      throw new AssertionError(step+" attendu "+a+"/"+b+" panneau="+panel+
          ", obtenu "+anchor+"/"+head+" panneau="+visible+
          ", texte intact="+original.contentEquals(editor.getText()));
    }
    checks++;
  }
  private static Button findButton(View view,String description){
    if(view.getVisibility()!=View.VISIBLE)return null;
    if(view instanceof Button button&&description.equals(button.getContentDescription()))return button;
    if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){
      Button button=findButton(group.getChildAt(i),description);
      if(button!=null)return button;
    }
    return null;
  }
  private void press(String description,String label,String expected,int a,int b){
    layout(root,1080);
    Button button=findButton(tools,description);
    if(button==null||!label.contentEquals(button.getText())||!button.isEnabled()||
        button.getWidth()<=0||button.getHeight()<=0||!button.performClick())
      throw new AssertionError("Action absente ou inaccessible "+description);
    sync();
    original=expected;
    expect(description,a,b,!"ABC".equals(label));
  }
  private void verifyPanel(){
    String mixed="Mot (éTat).",upper="Mot (ÉTAT).",empty="Mot ().";
    open(mixed,5);drag(132,0,false);
    expect("Geste avant édition",5,9,true);
    press("Gauche","←",mixed,5,8);
    press("Droite","→",mixed,5,9);
    press("Mettre en minuscules","minuscules","Mot (état).",5,9);
    press("Mettre la première lettre en majuscule","Majuscule","Mot (État).",5,9);
    press("Mettre en majuscules","MAJUSCULES",upper,5,9);
    press("Supprimer la sélection","Supprimer",empty,5,5);
    press("Annuler la dernière modification","Annuler",upper,5,9);
    press("Rétablir la modification annulée","Rétablir",empty,5,5);
    press("Revenir au clavier","ABC",empty,5,5);
  }
  private void verify(Bundle out){
    String common="Je vais au marché demain.";
    open(common,3);
    begin();move(132,1);expect("Extension en cours",3,7,false);
    release(132,1,false);expect("Espace relâchée en premier",3,7,true);
    open(common,7);drag(-132,-2,true);expect("Maj relâchée en premier",7,3,true);
    open(common,7);
    begin();move(100,0);expect("Trois pas à droite",7,10,false);
    move(-66,0);release(-66,0,true);expect("Inversion autour de l’ancre",7,5,true);
    open(common,7);
    begin();move(-98,0);move(0,0);release(0,0,false);
    expect("Retour à l’ancre",7,7,false);
    String accents="aé\uD83E\uDE7Ae\u0301b";
    open(accents,1);drag(100,0,false);expect("Graphèmes entiers",1,accents.length()-1,true);
    open(common,1);drag(-132,0,false);expect("Limite gauche",1,0,true);
    open(common,common.length());drag(66,0,true);
    expect("Fin du texte sans sélection",common.length(),common.length(),false);
    out.putString("selection_horizontal","PASS");

    String medical="ACFA stable\nRythme sinusal\nSuivi prévu";
    int second=medical.indexOf("Rythme"),third=medical.indexOf("Suivi");
    open(medical,third+4);drag(-2,-99,false);expect("Deux lignes vers le haut",third+4,4,true);
    open(medical,second+4);drag(2,53,true);expect("Ligne vers le bas",second+4,third+4,true);
    String wrapped="Le patient décrit une douleur modérée du genou droit après la marche.";
    open(wrapped,0,MULTI,310);
    if(editor.getLineCount()<3)throw new AssertionError("Texte de test non replié");
    int middle=editor.getLayout().getLineStart(1)+2;
    editor.setSelection(middle);sync();
    drag(1,-52,true);expect("Ligne visuelle précédente",middle,2,true);
    open(wrapped,2,MULTI,310);
    drag(1,52,false);expect("Ligne visuelle suivante",2,middle,true);
    if(verticalKeys!=5)throw new AssertionError("Nombre de flèches Maj "+verticalKeys);
    out.putString("selection_visual","PASS");

    open(common,4);
    begin();move(65,0);event(ACTION_CANCEL,10,65,0,SHIFT,SPACE);
    expect("Annulation d’une sélection",4,4,false);
    open(common,4);drag(2,1,false);expect("Appui sans déplacement",4,4,false);
    open(common,4);
    begin();event(ACTION_POINTER_DOWN|(2<<ACTION_POINTER_INDEX_SHIFT),25,0,0,SHIFT,SPACE,THIRD);
    event(ACTION_POINTER_UP|(2<<ACTION_POINTER_INDEX_SHIFT),25,0,0,SHIFT,SPACE,THIRD);
    move(99,0);release(99,0,false);expect("Contact parasite",4,4,false);
    open(common,3);begin();move(65,0);
    open(medical,2);release(65,0,false);expect("Changement de champ",2,2,false);
    out.putString("selection_cancel","PASS");

    open("abc123",4,TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_PASSWORD,900);
    drag(-100,0,false);expect("Mot de passe",4,4,false);
    open("nom@exemple.fr",2,TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_EMAIL_ADDRESS,900);
    drag(65,0,true);expect("Adresse électronique",2,2,false);
    open(common,3,TYPE_CLASS_TEXT,900);
    drag(0,-52,true);expect("Vertical en monoligne",3,3,false);
    out.putString("selection_protected","PASS");

    open(common,3);
    if(board.shift!=0)throw new AssertionError("Casse initiale inattendue");
    event(ACTION_DOWN,0,0,0,SHIFT);event(ACTION_UP,50,0,0,SHIFT);
    if(board.shift!=1)throw new AssertionError("Appui simple sur Maj perdu");
    expect("Maj ordinaire",3,3,false);
    open("Bonjour",7);
    event(ACTION_DOWN,0,0,0,SPACE);event(ACTION_UP,55,0,0,SPACE);
    original="Bonjour ";expect("Espace ordinaire",8,8,false);
    open(common,3);
    event(ACTION_DOWN,0,0,0,SPACE);event(ACTION_MOVE,60,67,0,SPACE);
    event(ACTION_UP,15,67,0,SPACE);expect("Curseur sans Maj",5,5,false);
    verifyPanel();
    out.putString("selection_gesture_panel","PASS");
    out.putString("selection_gesture_checks",Integer.toString(checks));
    out.putString("selection_gesture","PASS");
  }
  private static <T> T onUi(Instrumentation test,java.util.concurrent.Callable<T> action)throws Exception{
    FutureTask<T> call=new FutureTask<>(action);test.runOnMainSync(call);return call.get();
  }
  private static void press(View view,float x,float y){
    long t=SystemClock.uptimeMillis();
    for(int action:new int[]{ACTION_DOWN,ACTION_UP}){
      MotionEvent ev=MotionEvent.obtain(t,t+45*action,action,x,y,0);
      ev.setSource(InputDevice.SOURCE_TOUCHSCREEN);
      try{view.dispatchTouchEvent(ev);}finally{ev.recycle();}
    }
  }
  // The actual TextView determines the caret from the touch, as it does in a client app.
  // Only the OS selection notification is forwarded manually to this off-screen IME.
  static void touchWord(Instrumentation test,Bundle out)throws Exception{
    SelectionCheck s=onUi(test,()->new SelectionCheck(test.getTargetContext()));
    try{
      for(String[] row:new String[][]{
          {"Je vais ","a"," Paris.","à"},
          {"Le patient a une ","voie"," rauque.","voix"},
          {"Douleur ","thoracik"," depuis hier.","thoracique"}}){
        String input=row[0]+row[1]+row[2];
        onUi(test,()->{
          s.editor.setShowSoftInputOnFocus(false);
          s.open(input,input.length());
          s.editor.setFocusableInTouchMode(true);s.editor.requestFocus();
          android.text.Layout lines=s.editor.getLayout();
          int position=row[0].length()+row[1].length()/2;
          int line=lines.getLineForOffset(position);
          float x=lines.getPrimaryHorizontal(position)+1;
          float y=(lines.getLineTop(line)+lines.getLineBottom(line))/2f;
          press(s.editor,x,y);s.sync();
          if(s.anchor!=s.head||s.anchor<row[0].length()||s.anchor>row[0].length()+row[1].length())
            throw new AssertionError("Position du toucher "+s.anchor+" pour "+row[1]);
          return null;
        });
        long end=SystemClock.uptimeMillis()+3500;
        while(onUi(test,()->s.board.suggestions.length==0)&&SystemClock.uptimeMillis()<end)Thread.sleep(24);
        onUi(test,()->{
          int count=s.board.suggestions.length;
          if(count==0||!s.board.suggestions[0].equals(row[3])||!input.contentEquals(s.editor.getText()))
            throw new AssertionError("Propositions après toucher "+row[1]+" "+java.util.Arrays.toString(s.board.suggestions));
          press(s.board,(120+408f/count)*s.board.sx,64*s.board.sy);s.sync();
          if(!(row[0]+row[3]+row[2]).contentEquals(s.editor.getText()))
            throw new AssertionError("Correction sur EditText "+row[1]);
          return null;
        });
      }
      out.putString("retap_touch","PASS");
    }finally{test.runOnMainSync(s::onWindowHidden);}
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    FutureTask<Void> task=new FutureTask<>(()->{
      SelectionCheck service=new SelectionCheck(test.getTargetContext());
      try{service.verify(out);}finally{service.onWindowHidden();}
      return null;
    });
    test.runOnMainSync(task);task.get();
  }
}
