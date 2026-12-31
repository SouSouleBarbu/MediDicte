package org.diclair.ime;

import android.app.Instrumentation;
import android.content.ClipData;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Selection;
import android.util.Base64;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import static android.text.InputType.*;

/** Real views and touch routing, synthetic EditorInfo and an off-screen BaseInputConnection.
 * Never accesses a live editor, the clipboard, SMS, contacts, or a microphone. */
final class FieldModesCheck {
  private final KeyboardCheck service;
  private final Typing typing;
  private final Azerty board;
  private final Instrumentation test;
  private int caret;

  private FieldModesCheck(Instrumentation test) throws Exception {
    this.test=test;
    service=new KeyboardCheck(test.getTargetContext());
    Field f=DictationService.class.getDeclaredField("typing");
    f.setAccessible(true);
    typing=(Typing)f.get(service);
    board=typing.board;
  }

  private void require(boolean valid,String message){
    if(!valid)throw new AssertionError(board.layout+" / "+message);
  }

  private void open(int type,EditorMode expected){
    open(type,expected,null,false);
  }

  private void open(int type,EditorMode expected,String hint,boolean restart){
    if(!restart)service.onWindowHidden();
    service.editor.getEditable().clear();
    Selection.setSelection(service.editor.getEditable(),0);
    service.info.inputType=type;
    service.info.hintText=hint;
    service.info.initialSelStart=service.info.initialSelEnd=caret=0;
    service.info.imeOptions=EditorInfo.IME_ACTION_DONE;
    service.onStartInput(service.info,restart);
    service.onStartInputView(service.info,restart);
    // KeyboardCheck deliberately enables voice auto-start. Only ordinary text should need
    // an explicit switch back to the key grid, before the test double reports a shown window.
    if(expected==EditorMode.TEXT)service.toBoard();
    if(!restart)service.onWindowShown();
    service.root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    service.root.layout(0,0,1080,service.root.getMeasuredHeight());
    require(board.getVisibility()==View.VISIBLE&&board.getWidth()==1080&&board.getHeight()>0,
        "Le clavier doit apparaître directement pour "+expected);
    require(board.layout==expected,"Disposition attendue "+expected);
    require(service.typingConnection()==service.editor,"Connexion de saisie");
    require(!typing.edits.canUndo()&&!typing.edits.canRedo(),"Historique hérité du champ précédent");
    require(board.suggestions.length==0,"Suggestions héritées");
    for(Azerty.Key item:board.keys){
      require(board.hit(item.rect.centerX(),item.rect.centerY())==item,"Touche masquée "+item.title);
    }
    if(expected!=EditorMode.TEXT){
      require(!board.learning&&!typing.tracking(),"Collecte active dans un champ spécialisé");
      require(board.shift==0,"Majuscule automatique indésirable");
      absent("mic","undo","grid","history");
      if(expected.sensitive())absent("paste");
    }
  }

  private Azerty.Key find(String name){
    for(Azerty.Key k:board.keys)if(name.equalsIgnoreCase(k.title))return k;
    return null;
  }

  private void absent(String... names){
    for(String name:names)require(find(name)==null,"Touche inattendue "+name);
  }

  private Azerty.Key key(String name){
    Azerty.Key k=find(name);
    require(k!=null,"Touche absente "+name);
    require(k.rect.width()>0&&k.rect.height()>0&&k.rect.left>=0&&k.rect.top>=0
        &&k.rect.right*board.sx<=board.getWidth()+.5f&&k.rect.bottom*board.sy<=board.getHeight()+.5f,
        "Touche hors du clavier "+name);
    return k;
  }

  private void event(Azerty.Key key,int action,long start,int elapsed){
    MotionEvent e=MotionEvent.obtain(start,start+elapsed,action,
        key.rect.centerX()*board.sx,key.rect.centerY()*board.sy,0);
    try{board.onTouchEvent(e);}finally{e.recycle();}
  }

  private void tap(String name){
    Azerty.Key k=key(name);
    long start=SystemClock.uptimeMillis();
    event(k,MotionEvent.ACTION_DOWN,start,0);
    event(k,MotionEvent.ACTION_UP,start,48);
    int next=Selection.getSelectionEnd(service.editor.getEditable());
    if(next!=caret)service.onUpdateSelection(caret,caret,next,next,-1,-1);
    caret=next;
  }

  private void type(String text){
    for(int i=0;i<text.length();i++)tap(text.charAt(i)==' '?"space":text.substring(i,i+1));
  }

  private void expect(String text){
    // No editor content is printed, even in this isolated test.
    require(text.contentEquals(service.editor.getEditable()),"Texte obtenu différent, longueur attendue "+text.length());
    if(board.layout!=EditorMode.TEXT){
      require(board.suggestions.length==0,"Suggestions lexicales dans un champ spécialisé");
      require(!board.learning&&!typing.tracking(),"Collecte active après saisie");
    }
    if(board.layout.sensitive())
      require(!typing.edits.canUndo()&&!typing.edits.canRedo(),"Historique d’édition en mode sensible");
  }

  private void noSwipe(){
    long start=SystemClock.uptimeMillis();
    event(key("a"),MotionEvent.ACTION_DOWN,start,0);
    event(key("t"),MotionEvent.ACTION_MOVE,start,90);
    require(!board.dragging,"Glissement activé");
    event(key("t"),MotionEvent.ACTION_CANCEL,start,100);
    expect("");
  }

  private void capture(String name){
    expect("");
    Bitmap b=Bitmap.createBitmap(service.root.getWidth(),service.root.getHeight(),Bitmap.Config.ARGB_8888);
    try{
      service.root.draw(new Canvas(b));
      ByteArrayOutputStream bytes=new ByteArrayOutputStream();
      require(b.compress(Bitmap.CompressFormat.PNG,100,bytes),"Capture "+name);
      Bundle status=new Bundle();
      status.putString(name+"_panel",Base64.encodeToString(bytes.toByteArray(),Base64.NO_WRAP));
      test.sendStatus(1,status);
    }finally{b.recycle();}
  }

  private void addresses(Bundle result){
    open(TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_URI,EditorMode.URL);
    capture("url");
    noSwipe();
    tap("https://");type("exemple");tap(".fr");type("/abc");
    expect("https://exemple.fr/abc");
    open(TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_URI,EditorMode.URL);
    type("exemple.");tap(".fr");expect("exemple.fr");
    open(TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_URI,EditorMode.URL);
    type("site");tap(".com");expect("site.com");
    result.putString("field_url","PASS");

    // Restart while the IME is visible, without re-opening the window.
    open(TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_EMAIL_ADDRESS,EditorMode.EMAIL,null,true);
    capture("email");
    noSwipe();
    type("test_p.x@");tap("domain:gmail.com");expect("test_p.x@gmail.com");
    open(TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,EditorMode.EMAIL);
    type("toto@gm");tap("domain:gmail.com");expect("toto@gmail.com");
    open(TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_EMAIL_ADDRESS,EditorMode.EMAIL);
    type("test");tap("domain:orange.fr");expect("test@orange.fr");
    result.putString("field_email","PASS");
  }

  private void numbers(Bundle result){
    open(TYPE_CLASS_PHONE,EditorMode.PHONE);
    capture("phone");
    type("+33123456789*#");expect("+33123456789*#");
    tap("del");expect("+33123456789*");
    result.putString("field_phone","PASS");

    open(TYPE_CLASS_NUMBER,EditorMode.NUMBER);
    absent(",",".","+","-");
    type("0123456789");expect("0123456789");
    open(TYPE_CLASS_NUMBER|TYPE_NUMBER_FLAG_SIGNED,EditorMode.NUMBER);
    absent(",",".");type("-12");expect("-12");
    open(TYPE_CLASS_NUMBER|TYPE_NUMBER_FLAG_DECIMAL,EditorMode.NUMBER);
    absent("+","-");type("12.5");expect("12.5");
    int both=TYPE_CLASS_NUMBER|TYPE_NUMBER_FLAG_SIGNED|TYPE_NUMBER_FLAG_DECIMAL;
    open(both,EditorMode.NUMBER);
    capture("number");
    type("-12,5");expect("-12,5");
    open(both,EditorMode.NUMBER);
    type("+12.5");expect("+12.5");
    result.putString("field_number","PASS");

    open(TYPE_CLASS_DATETIME|TYPE_DATETIME_VARIATION_DATE,EditorMode.DATE);
    capture("date");
    type("31/12/2026");expect("31/12/2026");
    open(TYPE_CLASS_DATETIME|TYPE_DATETIME_VARIATION_TIME,EditorMode.TIME);
    type("09:15");expect("09:15");
    open(TYPE_CLASS_DATETIME|TYPE_DATETIME_VARIATION_TIME,EditorMode.TIME);
    type("21:");tap("00");expect("21:00");
    open(TYPE_CLASS_DATETIME,EditorMode.DATETIME);
    type("31/12/2026 09:15");expect("31/12/2026 09:15");
    result.putString("field_datetime","PASS");
  }

  private void confidential(Bundle result,CompletableFuture<Boolean> otpPrivate){
    open(TYPE_CLASS_NUMBER|TYPE_NUMBER_VARIATION_PASSWORD,EditorMode.PIN);
    absent(",",".","+","-","*","#");
    type("0214");tap("del");expect("021");
    for(int variation:new int[]{TYPE_TEXT_VARIATION_PASSWORD,TYPE_TEXT_VARIATION_WEB_PASSWORD,
        TYPE_TEXT_VARIATION_VISIBLE_PASSWORD}){
      open(TYPE_CLASS_TEXT|variation,EditorMode.PASSWORD);
      if(variation==TYPE_TEXT_VARIATION_PASSWORD)capture("password");
      noSwipe();
      type("a");tap("shift");type("b4");tap("?123");tap("@");expect("aB4@");
      tap("del");expect("aB4");
    }
    result.putString("field_password_pin","PASS");

    open(TYPE_CLASS_NUMBER,EditorMode.OTP,"Code de vérification",false);
    type("012345");expect("012345");
    open(TYPE_CLASS_TEXT,EditorMode.OTP,"OTP",false);
    // ClipPanelCheck left the isolated clip store empty. No system listener is attached.
    ClipHistory history=service.clipHistory;
    history.enable();
    require(history.enabled(),"Historique fictif inactif");
    history.accept(ClipData.newPlainText("Essai OTP","902170"));
    history.page(0,1,items->{
      boolean untouched=items!=null&&items.isEmpty()&&!history.captureFailed;
      history.stop();
      otpPrivate.complete(untouched);
    });
    service.openHistory();
    require(!service.clips.showing(),"Historique visible dans le champ OTP");
    type("90");tap("ABC");type("ab");tap("123");type("17");expect("90ab17");
    result.putString("field_otp","PASS");
  }

  static void run(Instrumentation test,Bundle result)throws Exception{
    Context app=test.getTargetContext();
    if(!"org.diclair.ime.verification".equals(app.getPackageName()))
      throw new AssertionError("Vérification réservée à l’application isolée");
    CompletableFuture<Boolean> otpPrivate=new CompletableFuture<>();
    SharedPreferences prefs=app.getSharedPreferences("azerty",0);
    boolean clipSet=prefs.contains(ClipHistory.ENABLED),clips=prefs.getBoolean(ClipHistory.ENABLED,false);
    Journal journal=Journal.get(app);
    long count=journal.count();
    boolean old=journal.options.getBoolean("on",false),present=journal.options.contains("on");
    if(!journal.options.edit().putBoolean("on",true).commit())throw new AssertionError("Préférence du test");
    try{
      FutureTask<Void> task=new FutureTask<>(()->{
        FieldModesCheck check=new FieldModesCheck(test);
        try{
          check.addresses(result);
          check.numbers(result);
          check.confidential(result,otpPrivate);
          check.open(TYPE_CLASS_TEXT,EditorMode.TEXT);
          check.require(check.typing.tracking(),"Le journal de test doit rester activé en texte courant");
          check.type("bonjour");check.expect("Bonjour");
          result.putString("field_switching","PASS");
          return null;
        }finally{check.service.onWindowHidden();}
      });
      test.runOnMainSync(task);
      task.get();
      if(!otpPrivate.get(5,TimeUnit.SECONDS))throw new AssertionError("Copie en champ OTP");
      result.putString("field_otp_clipboard","PASS");
      Journal.IO.submit(()->{}).get(5,TimeUnit.SECONDS);
      if(journal.count()!=count)throw new AssertionError("Écriture inattendue dans le journal");
      result.putString("field_privacy","PASS");
    }finally{
      SharedPreferences.Editor clipRestore=prefs.edit();
      if(clipSet)clipRestore.putBoolean(ClipHistory.ENABLED,clips);else clipRestore.remove(ClipHistory.ENABLED);
      clipRestore.commit();
      SharedPreferences.Editor restore=journal.options.edit();
      if(present)restore.putBoolean("on",old);else restore.remove("on");
      restore.commit();
    }
  }
}
