package org.diclair.ime;

import android.app.Dialog;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.inputmethod.*;
import android.widget.EditText;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.FutureTask;
import static android.text.InputType.*;

/** Exercises Typing and the final transcript hand-off. No system clipboard, microphone or app editor. */
final class SelectionActionsCheck extends DictationService {
  private static final int TEXT=TYPE_CLASS_TEXT|TYPE_TEXT_FLAG_MULTI_LINE;
  private static final String LEFT="Avant 👩‍⚕️\n(",RIGHT=") après.";
  private static final int FIRST=LEFT.length();
  private final Dialog dialog;
  private final EditorInfo info=new EditorInfo();
  private final Typing keys;
  private Editor editor;
  private int anchor,head,checks;

  private static final class Editor extends BaseInputConnection {
    final Editable buffer;
    String copied;
    int commits;
    boolean protectedField,refuse;
    Editor(Context c,String text){
      super(new EditText(c),true);
      buffer=new SpannableStringBuilder(text);
    }
    int start(){return Selection.getSelectionStart(buffer);}
    int end(){return Selection.getSelectionEnd(buffer);}
    @Override public Editable getEditable(){
      if(protectedField)throw new AssertionError("Lecture du champ protégé");
      return buffer;
    }
    @Override public boolean setSelection(int a,int b){
      Selection.setSelection(buffer,a,b);return true;
    }
    @Override public ExtractedText getExtractedText(ExtractedTextRequest req,int flags){
      ExtractedText t=new ExtractedText();
      t.text=getEditable();t.selectionStart=start();t.selectionEnd=end();
      t.partialStartOffset=t.partialEndOffset=-1;
      return t;
    }
    @Override public boolean commitText(CharSequence text,int cursor){
      commits++;
      return !refuse&&super.commitText(text,cursor);
    }
    @Override public boolean performContextMenuAction(int id){
      if(id!=android.R.id.copy&&id!=android.R.id.cut)throw new AssertionError("Menu "+id);
      copied=buffer.subSequence(Math.min(start(),end()),Math.max(start(),end())).toString();
      return id==android.R.id.copy||commitText("",1);
    }
  }

  private SelectionActionsCheck(Context c)throws Exception{
    attachBaseContext(c);
    dialog=new Dialog(c);
    info.inputType=TEXT;
    onCreateInputView();
    keys=(Typing)field("typing").get(this);
  }
  @Override public Dialog getWindow(){return dialog;}
  @Override public EditorInfo getCurrentInputEditorInfo(){return info;}
  @Override public InputConnection getCurrentInputConnection(){return editor;}
  @Override boolean autoVoice(){return false;}
  @Override boolean deviceReady(){return true;}
  private static Field field(String name)throws Exception{
    Field f=DictationService.class.getDeclaredField(name);
    f.setAccessible(true);return f;
  }
  private void check(boolean ok,String step){
    if(!ok)throw new AssertionError(step);
    checks++;
  }
  private void open(String word,boolean reverse,int type){
    onWindowHidden();
    editor=new Editor(this,LEFT+word+RIGHT);
    info.inputType=type;
    info.initialSelStart=anchor=reverse?FIRST+word.length():FIRST;
    info.initialSelEnd=head=reverse?FIRST:FIRST+word.length();
    editor.setSelection(anchor,head);
    editor.protectedField=EditorMode.detect(info).sensitive();
    onStartInput(info,false);onStartInputView(info,false);onWindowShown();
    check(typingConnection()==editor,"Connexion de test");
  }
  private void sync(){
    int a=editor.start(),b=editor.end();
    if(anchor!=a||head!=b)onUpdateSelection(anchor,head,a,b,-1,-1);
    anchor=a;head=b;
  }
  private void edit(String key){keys.edit(key);sync();}
  private void expect(String step,String word){
    check((LEFT+word+RIGHT).contentEquals(editor.buffer),step+" : texte");
  }
  private void selected(String step,String word){
    expect(step,word);
    check(Math.min(anchor,head)==FIRST&&Math.max(anchor,head)==FIRST+word.length(),
        step+" : plage "+anchor+"/"+head);
  }
  private void clipboard(){
    String word="Écho 👨‍👩‍👧\nœdème";
    open(word,true,TEXT);
    edit("copy");selected("Copier",word);
    check(word.equals(editor.copied)&&editor.commits==0&&!keys.edits.canUndo(),"Copie seule");
    editor.copied=null;
    edit("cut");selected("Couper","");
    check(word.equals(editor.copied),"Coupe de la sélection inversée");
    edit("undo");selected("Annuler la coupe",word);
    check(anchor>head,"Sens de la sélection restauré");
    edit("redo");selected("Rétablir la coupe","");
    edit("undo");
    editor.copied=null;
    edit("deleteSelection");selected("Supprimer","");
    check(editor.copied==null&&!keys.edits.canRedo(),"Suppression sans copie, nouvelle branche");
    edit("undo");selected("Annuler la suppression",word);
    edit("redo");selected("Rétablir la suppression","");
  }
  private void changeCase(){
    String word="ÉTÉ ŒIL e\u0301COLE 👋 straße";
    String lower="été œil e\u0301cole 👋 straße",initial="Été œil e\u0301cole 👋 straße";
    String upper="ÉTÉ ŒIL E\u0301COLE 👋 STRASSE";
    open(word,true,TEXT);
    edit("lower");selected("Minuscules",lower);
    edit("initial");selected("Initiale",initial);
    edit("upper");selected("Capitales et longueur modifiée",upper);
    edit("undo");selected("Annuler les capitales",initial);
    edit("undo");selected("Annuler l’initiale",lower);
    edit("undo");selected("Annuler les minuscules",word);
    check(anchor>head&&!keys.edits.canUndo(),"Trois modifications réversibles");
    edit("redo");edit("redo");edit("redo");selected("Trois rétablissements",upper);
    check(editor.copied==null,"Casse sans copie");
    open("« éTÉ À PARIS »",false,TEXT);
    edit("initial");selected("Ponctuation avant la première lettre","« Été à paris »");
    open(word,false,TEXT);
    editor.refuse=true;
    edit("upper");selected("Éditeur refusant la modification",word);
    check(!keys.edits.canUndo(),"Pas d’historique après un refus");
  }
  private void unavailable(String word,int type){
    open(word,false,type);
    for(String key:new String[]{"copy","cut","deleteSelection","lower","initial","upper","undo","redo"}){
      edit(key);selected("Action indisponible "+key,word);
      check(editor.copied==null&&editor.commits==0&&!keys.edits.canUndo(),"Aucun effet "+key);
    }
  }

  // Simulate only the audio result. The actual service checks the target, formats, and commits.
  private void waitForResult(boolean replace)throws Exception{
    EditHistory.Selection snapshot=replace?EditHistory.selection(editor):null;
    if(replace)check(snapshot!=null,"Capture avant dictée");
    field("replacement").set(this,snapshot);
    field("phase").set(this,Phase.WAIT);
    field("finishRequested").setBoolean(this,true);
    field("target").set(this,editor);
    field("atStart").setInt(this,anchor);
    field("atEnd").setInt(this,head);
  }
  private void transcript()throws Exception{
    Method insert=DictationService.class.getDeclaredMethod("insertResult",String.class);
    insert.setAccessible(true);insert.invoke(this,"AQFA");
    sync();
  }
  private void speech()throws Exception{
    open("FA",true,TEXT);
    waitForResult(true);transcript();expect("Remplacement dicté dans la phrase","ACFA");
    check(editor.commits==1,"Une seule insertion dictée");
    edit("undo");selected("Annuler le remplacement dicté","FA");
    edit("redo");expect("Rétablir le remplacement dicté","ACFA");

    open("FA",false,TEXT);
    waitForResult(true);
    editor.buffer.replace(FIRST,FIRST+2,"EC");
    editor.setSelection(anchor,head);
    transcript();selected("Sélection modifiée sans déplacement","EC");
    check(editor.commits==0&&!keys.edits.canUndo(),"Résultat périmé ignoré");

    open("FA",false,TEXT);
    waitForResult(false);transcript();selected("Dictée ordinaire sur sélection","FA");
    check(editor.commits==0&&!keys.edits.canUndo(),"Remplacement non demandé bloqué");

    open("FA",true,TEXT);
    waitForResult(true);
    editor.setSelection(FIRST,FIRST);sync();
    transcript();expect("Annulation au déplacement du curseur","FA");
    check(editor.commits==0&&anchor==FIRST&&head==FIRST,"Aucune insertion après déplacement");
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    FutureTask<Void> task=new FutureTask<>(()->{
      SelectionActionsCheck s=new SelectionActionsCheck(test.getTargetContext());
      try{
        s.clipboard();
        s.changeCase();
        s.unavailable("",TEXT);
        s.unavailable("Secret",TYPE_CLASS_TEXT|TYPE_TEXT_VARIATION_PASSWORD);
        s.unavailable("1234",TYPE_CLASS_NUMBER|TYPE_NUMBER_VARIATION_PASSWORD);
        s.speech();
        out.putInt("selection_actions_checks",s.checks);
        out.putString("selection_actions","PASS");
      }finally{s.onWindowHidden();}
      return null;
    });
    test.runOnMainSync(task);task.get();
  }
}
