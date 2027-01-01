package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/** Exercise the real preview, confirmation and insertion with synthetic transcript segments. */
final class VoiceEditorCheck {
  private static final String PREFIX="Déjà écrit. ";
  private static final String AMBIGUOUS="Douleur gauche. Main gauche. Remplace gauche par droite.";
  private static final String SELECTED="Douleur gauche. Main droite.";
  private final KeyboardCheck k;
  private final Instrumentation test;
  private int checks;

  private VoiceEditorCheck(Instrumentation t){
    test=t;k=new KeyboardCheck(t.getTargetContext());
  }
  private static Field field(String name)throws Exception{
    Field f=DictationService.class.getDeclaredField(name);f.setAccessible(true);return f;
  }
  private static Method method(String name,Class<?>... params)throws Exception{
    Method m=DictationService.class.getDeclaredMethod(name,params);m.setAccessible(true);return m;
  }
  private static <T> T ui(Instrumentation t,Callable<T> code)throws Exception{
    FutureTask<T> task=new FutureTask<>(code);t.runOnMainSync(task);return task.get();
  }
  private void check(boolean ok,String step){
    if(!ok)throw new AssertionError(step);
    checks++;
  }
  private Button button(String name)throws Exception{return (Button)field(name).get(k);}
  private String preview()throws Exception{return ((TextView)field("message").get(k)).getText().toString();}
  private boolean reviewing()throws Exception{return field("phase").get(k)==DictationService.Phase.REVIEW;}
  private void expect(String suffix,String step){
    check((PREFIX+suffix).contentEquals(k.editor.getEditable()),step+" : texte obtenu « "+k.editor.getEditable()+" »");
  }
  private void begin()throws Exception{
    k.onWindowHidden();
    k.editor.getEditable().clear();k.editor.commitText(PREFIX,1);
    int pos=PREFIX.length();
    k.info.initialSelStart=k.info.initialSelEnd=pos;
    k.onStartInput(k.info,false);k.onStartInputView(k.info,false);
    // Disarm automatic microphone startup. Only inject the recorder's text callbacks.
    k.toBoard();k.onWindowShown();
    method("displayBoard",boolean.class).invoke(k,false);
    field("phase").set(k,DictationService.Phase.RECORD);
    field("target").set(k,k.editor);
    field("atStart").setInt(k,pos);field("atEnd").setInt(k,pos);
  }
  private void append(String fragment)throws Exception{
    method("appendText",String.class).invoke(k,fragment);
    expect("","Insertion avant Terminer");
  }
  private void finish()throws Exception{
    field("finishRequested").setBoolean(k,true);
    method("waitForResult").invoke(k);
    method("insertResult",String.class).invoke(k,field("observation").get(k).toString());
  }
  private void single(String raw,String expected)throws Exception{
    begin();append(raw);finish();
    expect(expected,raw);
  }
  private void ambiguity()throws Exception{
    begin();append(AMBIGUOUS);finish();
    check(reviewing(),"La commande ambiguë doit demander une confirmation");
    expect("","Écriture avant choix");
  }
  private void beginGuide()throws Exception{
    begin();
    // Render the live recording UI without starting a microphone in this test double.
    method("show",DictationService.Phase.class,CharSequence.class,String.class,String.class)
        .invoke(k,DictationService.Phase.RECORD,"Je t’écoute…","« Terminer » écrit dans le champ.","Terminer");
  }
  private void guideChecks(Bundle out)throws Exception{
    android.widget.LinearLayout reference=VoiceGuideView.build(k,false);
    int rows=0;
    for(int i=0;i<reference.getChildCount();i++){
      if(!(reference.getChildAt(i) instanceof android.widget.LinearLayout card))continue;
      VoiceGuide.Entry item=VoiceGuide.ENTRIES.get(rows++);
      TextView sample=null;
      for(int child=0;child<card.getChildCount();child++){
        if(card.getChildAt(child) instanceof TextView text&&
            text.getText().toString().equals(item.example+"\n→ "+item.result))sample=text;
      }
      check(sample!=null,"Texte introuvable "+item.action);
      check(sample.getVisibility()==View.GONE&&card.performClick()&&sample.getVisibility()==View.VISIBLE
          &&sample.getText().toString().equals(item.example+"\n→ "+item.result),"Exemple manquant "+item.action);
      check(card.performClick()&&sample.getVisibility()==View.GONE,"Fermeture de l’exemple");
    }
    check(rows==12,"Liste de commandes incomplète");
    out.putInt("guide_examples",rows);
    beginGuide();
    Button toggle=button("guideButton");
    View guide=(View)field("guide").get(k),scroll=(View)field("scroll").get(k);
    append("Rendez-vous lundi.");
    check(preview().contains("lundi")&&scroll.getVisibility()==View.VISIBLE,"Brouillon avant l’aide");
    check(toggle.getVisibility()==View.VISIBLE&&toggle.isEnabled()&&toggle.performClick(),"Ouverture de l’aide");
    check(guide.getVisibility()==View.VISIBLE&&scroll.getVisibility()==View.GONE,"Aide visible à la place du brouillon");
    check(field("phase").get(k)==DictationService.Phase.RECORD&&"Terminer".contentEquals(button("primary").getText()),
        "La consultation de l’aide a interrompu la dictée");
    k.capture(test,"voiceGuide");
    append("Je corrige, mardi.");
    check(guide.getVisibility()==View.VISIBLE&&scroll.getVisibility()==View.GONE,"Aide fermée par un segment ordinaire");
    check(toggle.performClick()&&guide.getVisibility()==View.GONE&&scroll.getVisibility()==View.VISIBLE,
        "Retour au brouillon depuis l’aide");
    check(preview().contains("Rendez-vous mardi")&&!preview().contains("lundi")&&!preview().contains("corrige"),
        "Correction pendant la consultation de l’aide");
    check(toggle.performClick()&&guide.getVisibility()==View.VISIBLE,"Réouverture de l’aide");
    expect("","Écriture pendant la consultation de l’aide");
    finish();
    expect("Rendez-vous mardi.","Terminer depuis l’aide");
    check(guide.getVisibility()==View.GONE,"Aide encore ouverte après la dictée");

    beginGuide();
    check(toggle.performClick()&&guide.getVisibility()==View.VISIBLE,"Aide avant une ambiguïté");
    append(AMBIGUOUS);
    android.view.ViewGroup options=(android.view.ViewGroup)field("choicesRow").get(k);
    check(guide.getVisibility()==View.GONE&&scroll.getVisibility()==View.VISIBLE
        &&((View)field("choicesBar").get(k)).getVisibility()==View.VISIBLE&&options.getChildCount()==2,
        "Une ambiguïté doit réafficher le brouillon et les deux occurrences");
    check(options.getChildAt(1).performClick(),"Deuxième occurrence inaccessible après l’aide");
    expect("","Écriture avant validation de la dictée");
    finish();
    expect(SELECTED,"Choix pendant la dictée après l’aide");
    out.putString("voice_guide","PASS");
  }
  private void enabled(Bundle out)throws Exception{
    guideChecks(out);
    begin();
    String drug="Le dossier mentionne la venlafaxine.";
    String heard="Le dossier mentionne l’avant la faxine.";
    k.appendSpeech(new SpeechPipeline.Result(heard,java.util.Collections.singletonList(drug)));
    finish();check(reviewing(),"Vérifier le médicament");expect("","Aucune écriture de médicament en attente");
    ((android.widget.LinearLayout)field("choicesRow").get(k)).getChildAt(0).performClick();
    expect("","Aucune insertion avant validation finale");
    check(button("primary").performClick(),"Confirmer le médicament");expect(drug,"Médicament choisi");
    begin();
    k.appendSpeech(new SpeechPipeline.Result(heard,java.util.Collections.singletonList(drug)));
    finish();
    ((android.widget.LinearLayout)field("alternatives").get(k)).getChildAt(0).performClick();
    check(button("primary").performClick(),"Garder la dictée d’origine");expect(heard,"Proposition refusée");
    out.putString("advanced_review","PASS");
    String raw="La toux est grâce.",correct="La toux est grasse.";
    VoiceLearning.reset(k);
    int flags=k.info.imeOptions;
    try{
      Method commit=Typing.class.getDeclaredMethod("commit",android.view.inputmethod.InputConnection.class,String.class);
      commit.setAccessible(true);
      for(int i=0;i<3;i++){
        single(raw,raw);
        int pos=PREFIX.length()+raw.indexOf("grâce");
        k.editor.setSelection(pos,pos+5);
        k.onUpdateSelection(0,0,pos,pos+5,-1,-1);
        commit.invoke(field("typing").get(k),k.editor,"grasse");
        expect(correct,"Correction manuelle après dictée");
        k.onWindowHidden();
      }
      begin();append(raw);
      check(preview().contains("grasse"),"Aperçu de la correction apprise");
      finish();expect(correct,"Insertion de la correction apprise");
      single("Il va mieux grâce à elle.","Il va mieux grâce à elle.");
      k.info.imeOptions|=android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
      single(raw,raw);
      out.putString("voice_profile_editor","PASS");
    }finally{
      k.info.imeOptions=flags;
      VoiceLearning.reset(k);
    }
    single("Rendez-vous lundi, euh non mardi.","Rendez-vous mardi.");
    beginGuide();append("Douleur à droite, pardon à gauche.");finish();
    check(reviewing(),"Confirmation du changement de côté");
    expect("","Aucune insertion avant validation");
    k.chooseVoiceEdit(1);
    check(button("primary").performClick(),"Confirmer le changement de côté");
    expect("Douleur à gauche.","Changement de côté explicite");
    out.putString("natural_editor","PASS");
    beginGuide();append("Épelle Alpha Charlie Foxtrot Alpha.");
    check(preview().equals("ACFA."),"Aperçu de l’épellation");
    k.capture(test,"spelling");
    finish();expect("ACFA.","Épellation radio");
    single("Épelle P D F fin épellation joint.","PDF joint.");
    single("Épelle Alpha Québec Foxtrot Alpha.","AQFA.");
    single("Le bilan est normal. Je corrige, épelle Écho Charlie Golf.","Le bilan est ECG.");
    single("Elle épelle son nom.","Elle épelle son nom.");
    single("Épelle Alpha inconnu Charlie.","Épelle Alpha inconnu Charlie.");
    out.putString("spelling_editor","PASS");
    begin();append("Rendez-vous lundi.");
    check(preview().contains("lundi"),"Aperçu du premier segment");
    append("Je corrige, mardi.");
    String corrected=preview();
    check(corrected.contains("Rendez-vous mardi")&&!corrected.contains("lundi")&&!corrected.contains("corrige"),
        "Aperçu entre deux segments : "+corrected);
    finish();expect("Rendez-vous mardi.","Correction du mot précédent");
    out.putString("voice_edits_preview","PASS");

    begin();append("Le train arrive lundi. Je corrige mardi.");
    append("Clavier, termine la dictée.");
    check(field("phase").get(k)==DictationService.Phase.WAIT&&field("finishRequested").getBoolean(k)
        &&field("stopping").getBoolean(k),"Arrêt à la voix");
    method("insertResult",String.class).invoke(k,field("observation").get(k).toString());
    expect("Le train arrive mardi.","Validation mains libres");
    out.putString("voice_edits_finish","PASS");

    single("Douleur au genou gauche. Remplace gauche par droit.","Douleur au genou droit.");
    single("Je rentre. Il pleut. Supprime la dernière phrase.","Je rentre.");
    single("Je rentre. Il pleut. Supprime la dernière phrase. Annule la suppression.","Je rentre. Il pleut.");
    single("Rendez-vous lundi. Je corrige, mardi. Annule la correction.","Rendez-vous lundi.");
    single(AMBIGUOUS+" La deuxième occurrence.",SELECTED);

    ambiguity();
    k.capture(test,"voiceReview");
    k.chooseVoiceEdit(2);
    expect("","Écriture avant validation du choix");
    Button primary=button("primary");
    check(primary.isEnabled()&&"Insérer".contentEquals(primary.getText()),"Action Insérer indisponible");
    check(primary.performClick(),"Validation de l’occurrence");
    expect(SELECTED,"Modifier seulement la deuxième occurrence");
    check(!reviewing(),"Confirmation non fermée");
    out.putString("voice_edits_review","PASS");

    ambiguity();
    Button back=button("secondary");
    check(back.getVisibility()==View.VISIBLE&&back.isEnabled()&&back.performClick(),"Annuler indisponible");
    check(!reviewing(),"Annulation de la confirmation");
    expect("","Après annulation de la confirmation");
    ambiguity();
    k.editor.setSelection(0,0);
    k.onUpdateSelection(PREFIX.length(),PREFIX.length(),0,0,-1,-1);
    check(!reviewing()&&field("target").get(k)==null,"Confirmation après déplacement du curseur");
    expect("","Après déplacement du curseur");
    out.putString("voice_edits_cancel","PASS");
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    Context c=test.getTargetContext();
    if(!"org.diclair.ime.verification".equals(c.getPackageName()))throw new AssertionError("Copie de test requise");
    SharedPreferences p=c.getSharedPreferences("format-dictee",Context.MODE_PRIVATE);
    boolean wasSet=p.contains("edits"),old=p.getBoolean("edits",true);
    boolean wasSpelling=p.contains("spelling"),oldSpelling=p.getBoolean("spelling",true);
    VoiceEditorCheck r=ui(test,()->new VoiceEditorCheck(test));
    try{
      if(!p.edit().putBoolean("edits",true).putBoolean("spelling",true).commit())throw new AssertionError("Activation du test vocal");
      ui(test,()->{r.enabled(out);return null;});
      if(!p.edit().putBoolean("edits",false).commit())throw new AssertionError("Désactivation du test vocal");
      ui(test,()->{r.single(AMBIGUOUS,AMBIGUOUS);return null;});
      ui(test,()->{r.single("Épelle Alpha Charlie Foxtrot Alpha.","ACFA.");return null;});
      if(!p.edit().putBoolean("spelling",false).putBoolean("edits",true).commit())throw new AssertionError("Épellation");
      ui(test,()->{r.single("Épelle Alpha Charlie Foxtrot Alpha.","Épelle Alpha Charlie Foxtrot Alpha.");return null;});
      out.putString("spelling_disabled","PASS");
      out.putString("voice_edits_disabled","PASS");
      out.putInt("voice_edits_editor_checks",r.checks);
      out.putString("voice_edits_editor","PASS");
    }finally{
      test.runOnMainSync(r.k::onWindowHidden);
      SharedPreferences.Editor restore=p.edit();
      if(wasSet)restore.putBoolean("edits",old);else restore.remove("edits");
      if(wasSpelling)restore.putBoolean("spelling",oldSpelling);else restore.remove("spelling");
      if(!restore.commit())throw new AssertionError("Restauration des options de dictée");
    }
  }
}
