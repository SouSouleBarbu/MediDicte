package org.diclair.ime;

import android.app.Instrumentation;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Selection;
import android.view.MotionEvent;
import android.view.View;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.FutureTask;
import android.view.inputmethod.EditorInfo;
import static android.text.InputType.*;

/** Tap and edit only the in-memory editor of the verification APK. */
final class GrammarEditorCheck {
  private static final String GRAMMAR="autoGrammar", TYPOS="autoCorrect", ACCENTS="autoAccents";
  private final KeyboardCheck service;
  private final Typing typing;
  private final Azerty board;
  private int anchor,head;

  private GrammarEditorCheck(Instrumentation test)throws Exception{
    service=new KeyboardCheck(test.getTargetContext());
    Field field=DictationService.class.getDeclaredField("typing");
    field.setAccessible(true);
    typing=(Typing)field.get(service);
    board=typing.board;
  }
  private void open(int type){
    service.onWindowHidden();
    service.editor.getEditable().clear();
    Selection.setSelection(service.editor.getEditable(),0);
    service.info.initialSelStart=service.info.initialSelEnd=anchor=head=0;
    service.info.inputType=type;
    service.onStartInput(service.info,false);
    service.onStartInputView(service.info,false);
    if(EditorMode.detect(service.info)==EditorMode.TEXT)service.toBoard();
    service.onWindowShown();
    service.root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    service.root.layout(0,0,1080,service.root.getMeasuredHeight());
  }
  // BaseInputConnection needs the cursor callbacks normally supplied by the editor.
  private void sync(){
    int a=Selection.getSelectionStart(service.editor.getEditable());
    int b=Selection.getSelectionEnd(service.editor.getEditable());
    if(anchor!=a||head!=b)service.onUpdateSelection(anchor,head,a,b,-1,-1);
    anchor=a;head=b;
  }
  private void action(String value){typing.action(value);sync();}
  private void type(String text){
    for(int i=0;i<text.length();i++)action(text.substring(i,i+1));
  }
  private void tap(String key){
    for(Azerty.Key item:board.keys)if(item.title.equalsIgnoreCase(key)){
      float x=item.rect.centerX()*board.sx,y=item.rect.centerY()*board.sy;
      long t=SystemClock.uptimeMillis();
      for(int event:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
        MotionEvent e=MotionEvent.obtain(t,t+50L*event,event,x,y,0);
        try{board.onTouchEvent(e);}finally{e.recycle();}
      }
      sync();return;
    }
    throw new AssertionError("Touche absente "+key);
  }
  private void expect(String step,String expected){expect(step,expected,expected.length());}
  private void expect(String step,String expected,int cursor){
    if(!expected.contentEquals(service.editor.getEditable())||anchor!=cursor||head!=cursor)
      throw new AssertionError(step+" dans l’éditeur fictif, attendu « "+expected+" » à "+cursor+
          ", obtenu « "+service.editor.getEditable()+" » à "+anchor+"/"+head);
  }
  private void begin(String raw){
    open(TYPE_CLASS_TEXT);type(raw);expect("Avant séparateur",raw);
  }
  private void agreements(){
    begin("les patient");tap("space");expect("Accord du nom","les patients ");
    tap("del");expect("Refus immédiat","les patient");
    tap("space");expect("Conserver le choix explicite","les patient ");

    begin("Ils sont arrivé");tap(",");expect("Accord masculin et virgule","Ils sont arrivés,");
    action("undo");expect("Annuler l’accord et la virgule","Ils sont arrivé");
    action("redo");expect("Rétablir en une opération","Ils sont arrivés,");
    begin("Elles sont arrivé");tap("space");expect("Accord féminin","Elles sont arrivées ");
    tap("del");expect("Restaurer le participe original","Elles sont arrivé");

    begin("ils arrive");tap("space");expect("Accord du verbe","ils arrivent ");
    begin("les patient");action("?");expect("Espace fine avant le point d’interrogation","les patients\u202f?");
    tap("del");expect("Retirer aussi l’espace fine","les patient");

    // Exercise the touch path including automatic sentence casing and both word boundaries.
    open(TYPE_CLASS_TEXT);
    for(String key:new String[]{"l","e","s","space","p","a","t","i","e","n","t"})tap(key);
    expect("Mot encore en cours de frappe","Les patient");
    tap(".");expect("Accord et point final","Les patients.");
  }

  private void options(){
    begin("Des meubles en bois");tap("space");expect("Matière après en","Des meubles en bois ");
    begin("Ils en parle");tap("space");expect("Pronom en","Ils en parlent ");
    begin("Les traitements en cours");tap("space");expect("Locution avec en","Les traitements en cours ");
    begin("Le patient ");tap("a");tap("space");expect("Auxiliaire","Le patient a ");
    begin("Il y ");tap("a");tap("space");expect("Il y a","Il y a ");
    begin("je vais ");tap("a");expect("Accent à la frappe","je vais à");
    tap("space");type("Paris");expect("Préposition","je vais à Paris");
    begin("Je suis ");tap("a");tap("del");tap("space");expect("Refus d’accent","Je suis a ");

    board.prefs.edit().putBoolean(GRAMMAR,false).apply();
    begin("les patient");tap("space");expect("Grammaire désactivée","les patient ");
    begin("bonjoru");tap("space");expect("Orthographe indépendante","bonjour ");
    begin("je vais ");tap("a");expect("Accents indépendants","je vais à");

    board.prefs.edit().putBoolean(GRAMMAR,true).putBoolean(TYPOS,false).putBoolean(ACCENTS,false).apply();
    begin("les patient");tap("space");expect("Grammaire seule","les patients ");
    begin("bonjoru");tap("space");expect("Orthographe désactivée","bonjoru ");
    begin("je vais ");tap("a");expect("Accents immédiats désactivés","je vais a");
    board.prefs.edit().putBoolean(TYPOS,true).putBoolean(ACCENTS,true).apply();
  }

  private void protectedFields(){
    for(int variation:new int[]{TYPE_TEXT_VARIATION_EMAIL_ADDRESS,TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
        TYPE_TEXT_VARIATION_URI,TYPE_TEXT_VARIATION_PASSWORD,TYPE_TEXT_FLAG_NO_SUGGESTIONS,
        TYPE_TEXT_VARIATION_PERSON_NAME,TYPE_TEXT_VARIATION_POSTAL_ADDRESS}){
      open(TYPE_CLASS_TEXT|variation);
      type("les patient ");expect("Champ spécialisé "+variation,"les patient ");
    }
    int flags=service.info.imeOptions;
    try{
      service.info.imeOptions=flags|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
      begin("les patient");tap("space");expect("Champ privé","les patient ");
    }finally{service.info.imeOptions=flags;}
    open(TYPE_CLASS_TEXT);
    service.editor.commitText("les patient",1);sync();
    tap("space");expect("Mot fourni par l’application","les patient ");
  }

  private void staleEdits(){
    begin("les patientXX");
    Selection.setSelection(service.editor.getEditable(),11,13);sync();
    tap("space");expect("Remplacement de sélection","les patient ");
    begin("les patient");
    Selection.setSelection(service.editor.getEditable(),7);sync();
    tap("space");expect("Déplacement du curseur","les pat ient",8);
    begin("les patient");tap("space");expect("Avant changement de champ","les patients ");
    open(TYPE_CLASS_TEXT);
    service.editor.commitText("les patients ",1);sync();
    tap("del");expect("Aucune annulation de la session précédente","les patients");
  }

  private void swipe(String word){
    begin("les ");
    long t=SystemClock.uptimeMillis();float px=0,py=0;
    for(int i=0;i<word.length();i++){
      Azerty.Key key=null;
      for(Azerty.Key k:board.keys)if(k.title.equalsIgnoreCase(word.substring(i,i+1)))key=k;
      if(key==null)throw new AssertionError("Touche de glissement");
      float x=key.rect.centerX(),y=key.rect.centerY();
      if(i==0)finger(MotionEvent.ACTION_DOWN,x,y,t,0);
      else for(int j=1;j<=9;j++)
        finger(MotionEvent.ACTION_MOVE,px+(x-px)*j/9,py+(y-py)*j/9,t,((i-1)*9+j)*11);
      px=x;py=y;
    }
    finger(MotionEvent.ACTION_UP,px,py,t,word.length()*100);
  }
  private void finger(int action,float x,float y,long t,long delta){
    MotionEvent e=MotionEvent.obtain(t,t+delta,action,x*board.sx,y*board.sy,0);
    try{board.onTouchEvent(e);}finally{e.recycle();}
  }
  private static void swipeCheck(Instrumentation test,Bundle out)throws Exception{
    FutureTask<GrammarEditorCheck> start=new FutureTask<>(()->{
      GrammarEditorCheck g=new GrammarEditorCheck(test);
      g.swipe("patient");return g;
    });
    test.runOnMainSync(start);
    GrammarEditorCheck g=start.get();
    long end=SystemClock.uptimeMillis()+12000;
    do{
      FutureTask<Boolean> poll=new FutureTask<>(()->{
        String raw=g.service.editor.getEditable().toString();
        if(raw.equals("les "))return false;
        g.sync();
        if(!raw.equals("les patient")&&!raw.equals("les patients"))
          throw new AssertionError("Geste synthétique patient, reçu "+raw);
        if(g.board.suggestions.length==0)throw new AssertionError("Bandeau glissé absent");
        g.tap("space");g.expect("Accord du mot glissé","les patients ");
        g.tap("del");g.expect("Retour arrière après le geste",raw);
        if(raw.equals("les patient")){
          g.tap("space");g.expect("Refus de l’accord après geste","les patient ");
        }
        g.service.onWindowHidden();
        out.putString("grammar_glide_original",raw);
        return true;
      });
      test.runOnMainSync(poll);
      if(poll.get()){out.putString("grammar_swipe","PASS");return;}
      Thread.sleep(30);
    }while(SystemClock.uptimeMillis()<end);
    throw new AssertionError("Geste synthétique non reçu");
  }
  // Paired, isolated editor replay. Only the prefix is seeded. The final word goes
  // through the production key handler and a real tap on the space bar.
  private String replay(String left,String raw){
    typing.forget();
    service.editor.getEditable().clear();
    Selection.setSelection(service.editor.getEditable(),0);sync();
    service.editor.commitText(left,1);sync();
    type(raw);tap("space");
    String text=service.editor.getEditable().toString();
    if(!text.startsWith(left)||!text.endsWith(" ")||text.length()<=left.length())
      throw new AssertionError("Contexte modifié dans la phrase fictive "+left+raw);
    return text.substring(left.length(),text.length()-1);
  }
  private static void replaySuite(Instrumentation test,Bundle out)throws Exception{
    FutureTask<GrammarEditorCheck> init=new FutureTask<>(()->{
      GrammarEditorCheck g=new GrammarEditorCheck(test);
      g.open(TYPE_CLASS_TEXT);return g;
    });
    test.runOnMainSync(init);
    GrammarEditorCheck g=init.get();
    SharedPreferences p=g.board.prefs;
    boolean had=p.contains(GRAMMAR),value=p.getBoolean(GRAMMAR,true);
    try{
      for(boolean enabled:new boolean[]{false,true}){
        p.edit().putBoolean(GRAMMAR,enabled).apply();
        String tag=enabled?"ime_on_":"ime_off_";
        int[] count={0};
        AuditGrammarFixtures.run((left,raw)->{
          if(left.isEmpty())return raw; // No-context scores are measured by the stand-alone engine.
          FutureTask<String> call=new FutureTask<>(()->g.replay(left,raw));
          test.runOnMainSync(call);
          count[0]++;
          try{return call.get();}catch(Exception e){throw new AssertionError(e);}
        },(k,v)->{
          if(!k.contains("_sans")&&!k.endsWith("_info")&&!k.endsWith("_bench"))
            out.putString(tag+k.substring("gram_audit_".length()),v);
        });
        if(count[0]!=480)throw new AssertionError("Nombre de tests d’édition "+count[0]);
      }
      out.putString("grammar_replay","PASS");
    }finally{
      if(had)p.edit().putBoolean(GRAMMAR,value).apply();else p.edit().remove(GRAMMAR).apply();
      test.runOnMainSync(g.service::onWindowHidden);
    }
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))return;
    TypoCorrector.load(test.getTargetContext().getAssets());
    FutureTask<Void> task=new FutureTask<>(()->{
      GrammarEditorCheck checks=new GrammarEditorCheck(test);
      SharedPreferences p=checks.board.prefs;
      String[] keys={GRAMMAR,TYPOS,ACCENTS,"ctxPhrase","autoCaps",FrenchSpacing.SETTING};
      Map<String,?> saved=p.getAll();
      try{
        SharedPreferences.Editor defaults=p.edit();
        for(String key:keys)defaults.remove(key);
        defaults.apply();
        checks.agreements();
        checks.options();
        checks.protectedFields();
        checks.staleEdits();
      }finally{
        checks.service.onWindowHidden();
        SharedPreferences.Editor restore=p.edit();
        for(String key:keys){
          if(saved.containsKey(key))restore.putBoolean(key,(Boolean)saved.get(key));
          else restore.remove(key);
        }
        restore.apply();
      }
      return null;
    });
    test.runOnMainSync(task);task.get();
    out.putString("grammar_editor","PASS");
    swipeCheck(test,out);
    replaySuite(test,out);
  }
}
