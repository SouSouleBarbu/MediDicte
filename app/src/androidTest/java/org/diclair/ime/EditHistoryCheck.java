package org.diclair.ime;

import android.app.Instrumentation;
import android.os.Bundle;
import android.text.Editable;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.widget.EditText;
import java.util.concurrent.atomic.AtomicReference;

/** In-memory fixture. Copy/cut never reach the system clipboard or an actual editor. */
final class EditHistoryCheck {
  private static final class Editor extends BaseInputConnection {
    final Editable buffer=new SpannableStringBuilder();
    String copied;
    boolean refuse,base;
    Editor(Instrumentation runner,String content){
      super(new EditText(runner.getTargetContext()),true);
      buffer.append(content);Selection.setSelection(buffer,buffer.length());
    }
    @Override public Editable getEditable(){return buffer;}
    int start(){return Selection.getSelectionStart(buffer);}
    int end(){return Selection.getSelectionEnd(buffer);}
    @Override public boolean setSelection(int a,int b){
      if(refuse)return false;
      Selection.setSelection(buffer,a,b);return true;
    }
    @Override public ExtractedText getExtractedText(ExtractedTextRequest req,int flags){
      if(base)return null;
      ExtractedText t=new ExtractedText();
      t.text=buffer;t.selectionStart=start();t.selectionEnd=end();
      t.partialStartOffset=-1;t.partialEndOffset=-1;
      return t;
    }
    @Override public boolean performContextMenuAction(int action){
      if(action!=android.R.id.copy&&action!=android.R.id.cut)return false;
      copied=buffer.subSequence(Math.min(start(),end()),Math.max(start(),end())).toString();
      return action==android.R.id.copy||commitText("",1);
    }
    void expect(String text){
      require(text.contentEquals(buffer),"Contenu de l’éditeur");
    }
  }
  private static void require(boolean valid,String description){
    if(!valid)throw new AssertionError(description);
  }
  private static void commit(EditHistory h,Editor e,String text){
    EditHistory.Mark mark=h.before(e,0,0); // Deliberately stale selection in IME callbacks.
    require(e.commitText(text,1),"Saisie");
    h.record(e,mark);
  }
  private static void exercise(Instrumentation test){
    EditHistory h=new EditHistory();
    Editor e=new Editor(test,"Avant  après");
    e.setSelection(6,6);
    commit(h,e,"É");
    commit(h,e,"cho 👨‍👩‍👧");
    commit(h,e,". Phrase dictée.");
    e.expect("Avant Écho 👨‍👩‍👧. Phrase dictée. après");
    require(h.canUndo()&&!h.canRedo(),"Piles initiales");
    require(h.undo(e)&&h.undo(e),"Annuler deux fois");
    e.expect("Avant É après");
    require(h.redo(e)&&h.redo(e),"Rétablir deux fois");
    e.expect("Avant Écho 👨‍👩‍👧. Phrase dictée. après");
    require(h.undo(e),"Nouvelle branche");
    commit(h,e," !");
    require(!h.canRedo(),"Futur invalidé");
    e.setSelection(10,6);
    commit(h,e,"Copie");
    e.expect("Avant Copie 👨‍👩‍👧 ! après");
    require(h.undo(e)&&e.start()==10&&e.end()==6,"Sélection inversée restaurée");
    require(h.action(e,"copy",0,0)&&"Écho".equals(e.copied),"Copier");
    require(h.action(e,"cut",0,0)&&h.undo(e),"Couper et annuler");
    e.expect("Avant Écho 👨‍👩‍👧 ! après");
    require(h.action(e,"all",0,0)&&e.start()==0&&e.end()==e.buffer.length(),"Tout sélectionner");
    require(h.action(e,"home",0,0)&&h.action(e,"select",0,0)&&h.selecting(),"Mode sélection");
    require(h.action(e,"right",0,0)&&e.start()==0&&e.end()==1,"Étendre la sélection");
    h.stopSelecting();
    require(!h.selecting()&&h.action(e,"end",0,0)&&e.end()==e.buffer.length(),"Fin du champ");

    Editor g=new Editor(test,"A👨‍👩‍👧e\u0301\nBb");
    g.base=true;
    require(h.action(g,"up",0,0)&&g.end()=="A👨‍👩‍👧".length(),"Ligne supérieure");
    require(h.action(g,"down",0,0)&&g.end()==g.buffer.length(),"Ligne inférieure");
    g.setSelection("A👨‍👩‍👧e\u0301".length(),"A👨‍👩‍👧e\u0301".length());
    require(h.action(g,"left",0,0)&&g.end()=="A👨‍👩‍👧".length(),"Accent combiné");
    require(h.action(g,"left",0,0)&&g.end()==1,"Séquence emoji");

    Editor w=new Editor(test,"Test l’équipe demain");
    w.setSelection(13,5);
    require(h.preview(w,0,0,2)&&h.preview(w,0,0,0)&&h.finishSwipe(w,true)
        &&w.start()==13&&w.end()==5,"Désarmement avec sélection préalable");
    w.expect("Test l’équipe demain");
    w.setSelection(w.buffer.length(),w.buffer.length());
    require(h.preview(w,0,0,1)&&w.start()==14,"Sélection du dernier mot");
    require(h.preview(w,0,0,2)&&w.start()==5,"Apostrophe française");
    require(h.preview(w,0,0,0)&&h.finishSwipe(w,false)&&w.start()==w.buffer.length(),"Annuler le geste");
    require(h.preview(w,0,0,2)&&h.finishSwipe(w,true),"Effacer plusieurs mots");
    w.expect("Test ");
    require(h.undo(w)&&w.start()==w.buffer.length(),"Annuler la suppression glissée");
    w.expect("Test l’équipe demain");
    require(h.redo(w),"Rétablir la suppression glissée");
    w.expect("Test ");
    commit(h,w,"mot");
    EditHistory.Mark change=h.before(w,0,0);
    w.deleteSurroundingText(4,0);w.commitText(" autre",1);
    h.record(w,change);
    require(h.undo(w),"Annuler la suggestion");
    w.expect("Test mot");
    require(h.redo(w),"Restaurer la suggestion");
    w.expect("Test autre");
    Editor wrong=new Editor(test,"Test autre");
    require(!h.undo(wrong),"Mauvais champ");
    wrong.expect("Test autre");
    w.buffer.append("!");
    require(!h.undo(w),"Modification externe");
    w.expect("Test autre!");
    commit(h,w,"Z");w.refuse=true;
    String unchanged=w.buffer.toString();
    require(!h.undo(w),"Sélection refusée");
    w.expect(unchanged);
    w.refuse=false;
    require(h.preview(w,0,0,1),"Aperçu");
    w.buffer.append("Y");
    require(!h.finishSwipe(w,true),"Aperçu périmé");
    w.expect(unchanged+"Y");
    h.reset();
    require(!h.canUndo()&&!h.canRedo()&&!h.selecting()&&!h.swiping(),"Fin de session");
  }

  static void run(Instrumentation test,Bundle out)throws Exception{
    AtomicReference<Throwable> err=new AtomicReference<>();
    test.runOnMainSync(()->{
      try{exercise(test);}catch(Throwable e){err.set(e);}
    });
    if(err.get()!=null)throw new Exception(err.get());
    out.putString("edit_history","PASS");
  }
}
