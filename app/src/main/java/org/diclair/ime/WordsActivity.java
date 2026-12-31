package org.diclair.ime;

import static org.diclair.ime.Ui.*;
import static android.view.ViewGroup.LayoutParams.*;
import android.app.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;

public final class WordsActivity extends Activity {
  private EditText input;
  private TextView status;
  private ListView list;
  @Override public void onCreate(Bundle state){
    super.onCreate(state);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    LinearLayout root=col(this);root.setBackgroundColor(PAPER);
    root.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
    root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
    root.setOnApplyWindowInsetsListener((v,in)->{
      int side=dp(this,16);
      v.setPadding(in.getSystemWindowInsetLeft()+side,in.getSystemWindowInsetTop()+side,
          in.getSystemWindowInsetRight()+side,in.getSystemWindowInsetBottom()+dp(this,6));
      return in;
    });
    LinearLayout top=row(this);
    flex(top,label(this,"Dictionnaire personnel",21,INK,true),WRAP_CONTENT,1);
    top.addView(btn(this,"Fermer",false,v->finish()));
    root.addView(top);space(root,8);
    root.addView(label(this,"Tes mots et sigles seront proposés à la frappe avec la casse choisie. Ils restent sur ce téléphone.",14,MUTED,false));
    space(root,14);
    LinearLayout bar=row(this);
    input=new EditText(this);
    input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    input.setPrivateImeOptions("org.diclair.ime.literal");
    input.setImeOptions(EditorInfo.IME_ACTION_DONE|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    input.setOnEditorActionListener((v,id,event)->{if(id==EditorInfo.IME_ACTION_DONE){add();return true;}return false;});
    input.setHint("Ex. ACFA");input.setHintTextColor(MUTED);input.setSaveEnabled(false);
    input.setBackground(bg(this,WHITE,14));input.setTextColor(INK);pad(input,10,5);
    flex(bar,input,49,1);space(bar,8);
    bar.addView(btn(this,"Ajouter",true,v->add()),WRAP_CONTENT,dp(this,49));root.addView(bar);
    status=label(this,"",13,MUTED,false);pad(status,1,9);root.addView(status);
    list=new ListView(this);list.setDividerHeight(dp(this,5));
    root.addView(list,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
    setContentView(root);load(null,-1);
  }
  private void add(){
    String value=PersonalWords.clean(input.getText());
    if(value.isEmpty()){status.setText("Entre un mot ou un sigle de 1 à 60 caractères, sans espace.");return;}
    load(value,-1);
  }
  private void load(String word,long id){
    PersonalWords.change(this,word,id,items->{
      if(isFinishing()||isDestroyed())return;
      if(items==null){status.setText("Dictionnaire indisponible. Réessaie après déverrouillage.");return;}
      if(word!=null&&word.equals(PersonalWords.clean(input.getText())))input.setText("");
      status.setText(items.isEmpty()?"Aucun mot enregistré":items.size()+(items.size()==1?" entrée":" entrées"));
      list.setAdapter(new BaseAdapter(){
        public int getCount(){return items.size();}
        public ClipStore.Item getItem(int i){return items.get(i);}
        public long getItemId(int i){return getItem(i).id;}
        public View getView(int i,View convert,ViewGroup parent){
          ClipStore.Item item=getItem(i);
          LinearLayout line=row(WordsActivity.this);line.setBackground(bg(WordsActivity.this,WHITE,14));pad(line,12,6);
          flex(line,label(WordsActivity.this,item.text,17,INK,true),WRAP_CONTENT,1);
          Button drop=btn(WordsActivity.this,"Retirer",false,v->new AlertDialog.Builder(WordsActivity.this)
              .setMessage("Retirer ce mot du dictionnaire ?").setNegativeButton("Annuler",null)
              .setPositiveButton("Retirer",(d,n)->load(null,item.id)).show());
          line.addView(drop,WRAP_CONTENT,dp(WordsActivity.this,46));return line;
        }
      });
    });
  }
}
