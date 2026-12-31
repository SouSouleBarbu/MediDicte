package org.diclair.ime;

import static android.view.ViewGroup.LayoutParams.*;
import static org.diclair.ime.Ui.*;

import android.app.*;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.text.Collator;
import java.util.*;

/** Private word preferences. Never enumerate learned words or inspect journal entries. */
public final class RulesActivity extends Activity {
  private ListView list;
  private TextView heading;
  private EditText source,target;
  private LinearLayout replacement;
  private String original;
  private boolean busy;

  @Override protected void onCreate(Bundle state){
    super.onCreate(state);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    display(getIntent());
  }
  @Override protected void onNewIntent(Intent intent){
    super.onNewIntent(intent);
    setIntent(intent);
    recreate();
  }
  private void display(Intent intent){
    String word=intent.getStringExtra("word");
    boolean editing=word!=null&&!WordRules.key(word).isEmpty();
    boolean form=editing||intent.getBooleanExtra("add",false);
    LinearLayout root=col(this);
    root.setBackgroundColor(PAPER);
    root.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
    root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
    root.setOnApplyWindowInsetsListener((v,in)->{
      int side=dp(this,16);
      v.setPadding(in.getSystemWindowInsetLeft()+side,in.getSystemWindowInsetTop()+dp(this,8),
          in.getSystemWindowInsetRight()+side,in.getSystemWindowInsetBottom()+dp(this,8));
      return in;
    });
    LinearLayout bar=row(this);
    flex(bar,label(this,form?"Gérer un mot":"Mes suggestions",21,INK,true),WRAP_CONTENT,1);
    bar.addView(btn(this,"Fermer",false,v->finish()),WRAP_CONTENT,dp(this,48));
    root.addView(bar);space(root,12);
    if(form)editor(root,editing?word:"");
    else overview(root);
    setContentView(root);
  }
  private Button action(LinearLayout parent,String name,boolean primary,View.OnClickListener click){
    Button b=btn(this,name,primary,click);
    b.setMinHeight(dp(this,48));parent.addView(b,MATCH_PARENT,WRAP_CONTENT);
    return b;
  }
  private void overview(LinearLayout root){
    list=new ListView(this);list.setDividerHeight(dp(this,8));
    LinearLayout intro=col(this);
    intro.addView(label(this,"Tes règles s’appliquent sur ce téléphone. Tu peux aussi maintenir le doigt sur une suggestion du clavier.",14,MUTED,false));
    space(intro,12);
    action(intro,"Gérer un mot",true,v->startActivity(new Intent(this,RulesActivity.class).putExtra("add",true)));
    space(intro,16);
    heading=label(this,"",15,INK,true);intro.addView(heading);space(intro,4);
    list.addHeaderView(intro,null,false);
    root.addView(list,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
  }
  @Override protected void onResume(){
    super.onResume();
    if(list!=null)refresh();
  }
  private void refresh(){
    Map<String,String> rules=WordRules.all(this);
    List<String> words=new ArrayList<>(rules.keySet());
    words.sort(Collator.getInstance(Locale.FRENCH));
    heading.setText(words.isEmpty()?"Aucune règle enregistrée":words.size()==1?"1 règle":words.size()+" règles");
    list.setAdapter(new BaseAdapter(){
      public int getCount(){return words.size();}
      public String getItem(int i){return words.get(i);}
      public long getItemId(int i){return i;}
      public View getView(int i,View unused,ViewGroup parent){
        String from=getItem(i),to=rules.get(from);
        LinearLayout item=col(RulesActivity.this);
        item.setBackground(bg(RulesActivity.this,WHITE,16));pad(item,14,12);
        item.addView(label(RulesActivity.this,to.isEmpty()?"Suggestion masquée":"Remplacement automatique",13,JADE,true));
        space(item,4);
        item.addView(label(RulesActivity.this,to.isEmpty()?from:from+"  →  "+to,18,INK,true));
        space(item,10);
        LinearLayout tools=row(RulesActivity.this);
        Button change=btn(RulesActivity.this,"Modifier",false,v->startActivity(
            new Intent(RulesActivity.this,RulesActivity.class).putExtra("word",from).putExtra("edit",true)));
        change.setContentDescription("Modifier la règle pour "+from);
        flex(tools,change,48,1);space(tools,8);
        Button drop=btn(RulesActivity.this,"Retirer",false,v->confirm("Retirer cette règle ?",
            to.isEmpty()?"« "+from+" » pourra de nouveau être proposé.":"« "+from+" » ne sera plus remplacé par « "+to+" ».",
            "Retirer",()->{WordRules.remove(RulesActivity.this,from);refresh();}));
        drop.setContentDescription("Retirer la règle pour "+from);
        tint(drop,PAPER,RED);flex(tools,drop,48,1);
        item.addView(tools);
        return item;
      }
    });
  }
  private EditText field(LinearLayout parent,String caption,String hint){
    TextView title=label(this,caption,14,INK,true);
    parent.addView(title);space(parent,6);
    EditText input=new EditText(this);
    input.setId(View.generateViewId());title.setLabelFor(input.getId());
    input.setHint(hint);input.setHintTextColor(MUTED);input.setTextColor(INK);
    input.setTextSize(17);input.setBackground(bg(this,PAPER,12));pad(input,12,10);
    input.setSingleLine(true);input.setSaveEnabled(false);
    input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    input.setImeOptions(EditorInfo.IME_ACTION_DONE|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    input.setPrivateImeOptions("org.diclair.ime.literal");
    input.setMinHeight(dp(this,50));parent.addView(input,MATCH_PARENT,WRAP_CONTENT);
    return input;
  }
  private void editor(LinearLayout root,String word){
    ScrollView scroll=new ScrollView(this);
    root.addView(scroll,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
    LinearLayout panel=col(this);panel.setBackground(bg(this,WHITE,20));pad(panel,16,16);
    scroll.addView(panel,MATCH_PARENT,WRAP_CONTENT);
    source=field(panel,"Mot ou sigle","Ex. AQFA");
    source.setText(word);source.setSelection(word.length());
    Map<String,String> rules=WordRules.all(this);
    String key=WordRules.key(word);
    for(String name:rules.keySet()){
      if(key.equals(WordRules.key(name))){original=name;break;}
    }
    String value=original==null?null:rules.get(original);
    if(value!=null){
      space(panel,6);
      panel.addView(label(this,value.isEmpty()?"Ce mot est masqué dans les suggestions.":"Ce mot est remplacé par « "+value+" ».",13,JADE,false));
    }
    space(panel,14);
    action(panel,"Toujours remplacer par…",true,v->showTarget());
    replacement=col(this);space(replacement,12);
    target=field(replacement,"Remplacer par","Ex. ACFA");
    target.setOnEditorActionListener((v,id,e)->{
      if(id!=EditorInfo.IME_ACTION_DONE)return false;
      saveReplacement();return true;
    });
    space(replacement,6);
    replacement.addView(label(this,"La nouvelle orthographe s’applique à la frappe, au glissement et à la dictée.",13,MUTED,false));
    space(replacement,10);
    action(replacement,"Enregistrer",true,v->saveReplacement());
    replacement.setVisibility(View.GONE);panel.addView(replacement);
    if(value!=null&&!value.isEmpty()){
      target.setText(value);
      if(getIntent().getBooleanExtra("edit",false))replacement.setVisibility(View.VISIBLE);
    }
    space(panel,10);
    action(panel,"Ne plus proposer",false,v->{
      String from=checked(source);
      if(from==null||busy)return;
      confirm("Masquer ce mot ?","« "+from+" » n’apparaîtra plus dans les suggestions. Tu pourras toujours le taper. Cette règle remplace la précédente pour ce mot.",
          "Masquer",()->save(from,""));
    });
    space(panel,10);
    action(panel,"Oublier ce mot appris",false,v->{
      String from=checked(source);
      if(from==null||busy)return;
      confirm("Oublier « "+from+" » ?","Les choix appris pour ce mot seront supprimés. Il pourra être appris à nouveau. Tes règles, ton dictionnaire et tes journaux restent intacts.",
          "Oublier",()->forget(from));
    });
    space(panel,12);
    panel.addView(label(this,"Masquer un mot le retire des suggestions. L’oublier supprime ce que le clavier a appris à son sujet.",13,MUTED,false));
  }
  private String checked(EditText input){
    String word=input.getText().toString().trim();
    if(!WordRules.key(word).isEmpty())return word;
    input.setError("Saisis un seul mot de 1 à 60 caractères, sans espace.");
    input.requestFocus();return null;
  }
  private void showTarget(){
    if(busy||checked(source)==null)return;
    replacement.setVisibility(View.VISIBLE);
    target.requestFocus();target.selectAll();
    target.post(()->getSystemService(InputMethodManager.class).showSoftInput(target,InputMethodManager.SHOW_IMPLICIT));
  }
  private void saveReplacement(){
    if(busy)return;
    String from=checked(source);if(from==null)return;
    String to=checked(target);if(to==null)return;
    save(from,to);
  }
  private void save(String from,String to){
    if(busy)return;
    String error=WordRules.save(this,original,from,to);
    if(!error.isEmpty()){
      EditText field=to.isEmpty()?source:target;
      field.setError(error);field.requestFocus();return;
    }
    done(to.isEmpty()?"Suggestion masquée.":"Remplacement enregistré.");
  }
  private void forget(String from){
    if(busy)return;
    busy=true;
    PersonalMemory.forgetWord(Journal.get(this).options,from,count->{
      if(isFinishing()||isDestroyed())return;
      busy=false;
      if(count<0){source.setError("Impossible d’oublier ce mot pour le moment.");source.requestFocus();return;}
      if(count==0){done("Aucun choix appris pour ce mot.");return;}
      done(count==1?"Un choix appris a été supprimé.":count+" choix appris ont été supprimés.");
    });
  }
  private void done(String message){
    Toast.makeText(this,message,Toast.LENGTH_SHORT).show();finish();
  }
  private void confirm(String title,String message,String action,Runnable accept){
    AlertDialog dialog=new AlertDialog.Builder(this).setTitle(title).setMessage(message)
        .setNegativeButton("Annuler",null).setPositiveButton(action,(d,id)->accept.run()).create();
    dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    dialog.show();
  }
}
