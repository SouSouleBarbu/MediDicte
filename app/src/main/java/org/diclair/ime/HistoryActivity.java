package org.diclair.ime;

import static android.view.ViewGroup.LayoutParams.*;
import static org.diclair.ime.Ui.*;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Source files are read through temporary document grants, never through account access. */
public final class HistoryActivity extends Activity {
  private static final int PICK=71, MAIL=0, CHAT=1, SMS=2;
  private final NumberFormat format=NumberFormat.getIntegerInstance(Locale.FRANCE);
  private final Runnable poll=this::refresh;
  private Source mail,chat,sms;
  private ScrollView scroll;
  private TextView notice;
  private RadioGroup modes;
  private TextView modeHint;
  private Button medicalBrowser,medicalApps;
  private boolean resumed;

  @Override protected void onCreate(Bundle state){
    super.onCreate(state);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    scroll=new ScrollView(this);
    scroll.setBackgroundColor(PAPER);
    scroll.setOnApplyWindowInsetsListener((v,i)->{
      v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
          i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
      return i;
    });
    LinearLayout body=col(this);
    pad(body,18,16);
    scroll.addView(body,MATCH_PARENT,WRAP_CONTENT);
    LinearLayout nav=row(this);
    flex(nav,label(this,"Mon style d’écriture",23,INK,true),WRAP_CONTENT,1);
    space(nav,8);
    nav.addView(action("Retour",false,this::finish));
    body.addView(nav);
    space(body,12);
    body.addView(label(this,"Tes messages envoyés aident le clavier à classer ses propositions sur ce téléphone. Tu peux désactiver chaque profil sans l’effacer.",15,INK,false));
    space(body,12);
    notice=label(this,"",14,JADE,true);
    notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    notice.setBackground(bg(this,PALE,16));
    pad(notice,14,12);
    notice.setVisibility(View.GONE);
    body.addView(notice);
    nextWordModes(body);
    mail=new Source(body,MAIL);
    chat=new Source(body,CHAT);
    sms=new Source(body,SMS);
    space(body,20);
    body.addView(label(this,"Sur ce téléphone",17,INK,true));
    space(body,6);
    body.addView(label(this,"MédiDicte conserve les statistiques des mots retenus et de leurs enchaînements. Il ne copie pas les conversations dans le profil et ne les envoie pas. Tes fichiers restent à leur emplacement.",14,MUTED,false));
    space(body,8);
    body.addView(label(this,"Le filtrage peut laisser passer des informations privées. Écarte les conversations sensibles et les discussions où un autre auteur porte ton nom.",14,MUTED,false));
    space(body,14);
    setContentView(scroll);
    refresh();
  }

  private void nextWordModes(LinearLayout body){
    LinearLayout card=col(this);
    pad(card,16,14);card.setBackground(bg(this,WHITE,22));
    body.addView(card,MATCH_PARENT,WRAP_CONTENT);
    TextView title=label(this,"Prédiction du mot suivant",18,INK,true);
    title.setAccessibilityHeading(true);
    card.addView(title);
    space(card,4);
    modes=new RadioGroup(this);
    modes.setOrientation(LinearLayout.VERTICAL);
    modes.setSaveEnabled(false);
    card.addView(modes,MATCH_PARENT,WRAP_CONTENT);
    addMode(NextMode.PRUDENT,"Prudent");
    addMode(NextMode.ADAPTIVE,"Adaptatif");
    addMode(NextMode.PRIORITY,"Prioritaire");
    modeHint=label(this,"",14,JADE,false);
    modeHint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    modeHint.setBackground(bg(this,PALE,14));pad(modeHint,12,10);
    card.addView(modeHint,MATCH_PARENT,WRAP_CONTENT);
    space(card,8);
    medicalApps=action("Applications médicales",false,()->MedicalAppPicker.show(this,()->{
      describeMode(HistoryStore.mode(this));
      message("Applications médicales enregistrées.");
    }));
    card.addView(medicalApps,MATCH_PARENT,WRAP_CONTENT);
    medicalBrowser=action("Navigateur médical",false,this::chooseBrowser);
    card.addView(medicalBrowser,MATCH_PARENT,WRAP_CONTENT);
    syncMode();
    modes.setOnCheckedChangeListener((group,id)->{
      RadioButton selected=group.findViewById(id);
      if(selected==null)return;
      NextMode choice=(NextMode)selected.getTag();
      HistoryStore.mode(this,choice);
      describeMode(choice);
    });
  }
  private void addMode(NextMode choice,String title){
    RadioButton button=new RadioButton(this);
    button.setId(View.generateViewId());
    button.setSaveEnabled(false);
    button.setTag(choice);button.setText(title);
    button.setTextColor(INK);button.setTextSize(16);button.setMinHeight(dp(this,48));
    button.setButtonTintList(android.content.res.ColorStateList.valueOf(JADE));
    modes.addView(button,MATCH_PARENT,WRAP_CONTENT);
  }
  private void syncMode(){
    NextMode chosen=HistoryStore.mode(this);
    for(int i=0;i<modes.getChildCount();i++){
      View button=modes.getChildAt(i);
      if(button.getTag()==chosen){
        if(modes.getCheckedRadioButtonId()!=button.getId())modes.check(button.getId());
        break;
      }
    }
    describeMode(chosen);
  }
  private void chooseBrowser(){
    String saved=HistoryStore.medicalBrowser(this);
    ArrayList<String> ids=new ArrayList<>(),labels=new ArrayList<>();
    ids.add("");labels.add("Aucun · détection selon le texte");
    for(String id:NextRoute.BROWSERS.keySet()){
      if(!id.equals(saved)&&getPackageManager().getLaunchIntentForPackage(id)==null)continue;
      ids.add(id);labels.add(NextRoute.BROWSERS.get(id));
    }
    new AlertDialog.Builder(this).setTitle("Appliquer le mode prudent à tous les onglets de ce navigateur")
        .setSingleChoiceItems(labels.toArray(new String[0]),ids.indexOf(saved),(d,i)->{
          HistoryStore.medicalBrowser(this,ids.get(i));
          describeMode(HistoryStore.mode(this));
          d.dismiss();
        }).setNegativeButton("Annuler",null).show();
  }
  private void describeMode(NextMode choice){
    medicalApps.setVisibility(choice==NextMode.ADAPTIVE?View.VISIBLE:View.GONE);
    medicalBrowser.setVisibility(choice==NextMode.ADAPTIVE?View.VISIBLE:View.GONE);
    String browser=NextRoute.BROWSERS.get(HistoryStore.medicalBrowser(this));
    medicalBrowser.setText(browser==null?"Choisir un navigateur médical":"Navigateur médical · "+browser);
    modeHint.setText(switch(choice){
      case PRUDENT->"Tes habitudes complètent les places libres après les suggestions habituelles du clavier.";
      case ADAPTIVE->"Tes habitudes passent en premier dans WhatsApp, Google Messages et les SMS. Le clavier reste prudent dans les applications médicales cochées et dans tous les onglets du navigateur choisi. Ailleurs, il se fie au texte.";
      case PRIORITY->"Tes habitudes passent en priorité. Certaines suggestions médicales peuvent reculer.";
    });
  }

  private Button action(String title,boolean strong,Runnable task){
    Button b=btn(this,title,strong,v->task.run());
    b.setMinHeight(dp(this,48));
    return b;
  }
  private void message(String text){
    notice.setText(text);notice.setVisibility(View.VISIBLE);
    scroll.post(()->scroll.smoothScrollTo(0,0));
  }
  private final class Source {
    final int source;
    final String name;
    final TextView summary;
    final Switch enabled;
    final Button choose,forget,transfer;
    Source(LinearLayout body,int source){
      this.source=source;
      name=source==MAIL?"Gmail":source==CHAT?"WhatsApp":"SMS/MMS";
      HistoryActivity c=HistoryActivity.this;
      LinearLayout card=col(c);pad(card,16,16);
      card.setBackground(bg(c,WHITE,22));
      space(body,14);
      body.addView(card,MATCH_PARENT,WRAP_CONTENT);
      LinearLayout top=row(c);
      TextView title=label(c,name,20,INK,true);
      title.setAccessibilityHeading(true);
      flex(top,title,WRAP_CONTENT,1);
      TextView tag=label(c,source==MAIL?"MBOX ou ZIP":source==CHAT?"TXT ou ZIP":"XML ou ZIP",12,JADE,true);
      tag.setBackground(bg(c,PALE,14));pad(tag,10,5);
      top.addView(tag);
      card.addView(top);
      space(card,8);
      summary=label(c,"",14,JADE,true);
      card.addView(summary);
      space(card,6);
      String help=switch(source){
        case MAIL->"Dans Google Takeout, exporte seulement les messages envoyés de Gmail.";
        case CHAT->"Dans chaque discussion, ouvre le menu ⋮ puis « Plus » et « Exporter discussion ». Choisis « Sans médias ».";
        default->"Choisis une sauvegarde de SMS Backup & Restore. MédiDicte utilise uniquement les messages marqués comme envoyés, y compris les RCS présents dans la sauvegarde.";
      };
      card.addView(label(c,help,14,MUTED,false));
      space(card,12);
      choose=action("Choisir les fichiers "+name,true,()->pick(this));
      card.addView(choose,MATCH_PARENT,WRAP_CONTENT);
      transfer=action("Importer le profil PC · "+name,false,()->new AlertDialog.Builder(c)
          .setTitle("Importer le profil "+name+" ?")
          .setMessage("Les fréquences de mots préparées sur ton ordinateur remplaceront le profil de cette source. La copie de transfert sera supprimée après import.")
          .setNegativeButton("Annuler",null)
          .setPositiveButton("Importer",(d,w)->{
            HistoryStore.loadTransfer(c,source,result->{if(!c.isDestroyed()){message(result);refresh();}});
            refresh();
          }).show());
      card.addView(transfer,MATCH_PARENT,WRAP_CONTENT);
      enabled=new Switch(c);
      enabled.setText("Utiliser le profil "+name);
      enabled.setTextColor(INK);enabled.setTextSize(15);
      enabled.setSwitchPadding(dp(c,8));enabled.setMinHeight(dp(c,52));
      card.addView(enabled,MATCH_PARENT,WRAP_CONTENT);
      forget=action("Oublier le profil "+name,false,()->confirmForget(this));
      card.addView(forget,MATCH_PARENT,WRAP_CONTENT);
    }
    void update(boolean busy){
      HistoryStore.State state=HistoryStore.state(HistoryActivity.this,source);
      boolean available=state.messages>0||state.size>0;
      summary.setText(available
          ?format.format(state.messages)+(state.messages==1?" message":" messages")+"  ·  "+
              format.format(state.size)+(state.size==1?" mot":" mots")
          :"Aucun profil importé");
      enabled.setOnCheckedChangeListener(null);
      enabled.setChecked(available&&state.enabled);
      enabled.setEnabled(available&&!busy);
      enabled.setAlpha(available&&!busy?1f:.55f);
      enabled.setOnCheckedChangeListener((v,on)->{
        if(!HistoryStore.busy())HistoryStore.enable(HistoryActivity.this,source,on);
        refresh();
      });
      transfer.setVisibility(HistoryStore.hasTransfer(HistoryActivity.this,source)?View.VISIBLE:View.GONE);
      transfer.setEnabled(!busy);
      choose.setEnabled(!busy);choose.setAlpha(busy?.55f:1f);
      forget.setVisibility(available?View.VISIBLE:View.GONE);
      forget.setEnabled(!busy);forget.setAlpha(busy?.55f:1f);
    }
  }

  private void confirmForget(Source s){
    new AlertDialog.Builder(this).setTitle("Oublier le profil "+s.name+" ?")
        .setMessage("Les statistiques de cette source seront effacées sur ce téléphone. Tes fichiers, les autres profils et le reste de l’apprentissage seront conservés.")
        .setNegativeButton("Annuler",null)
        .setPositiveButton("Oublier",(d,w)->{
          if(!HistoryStore.busy()){
            HistoryStore.clear(this,s.source);
            notice.setVisibility(View.GONE);
          }
          refresh();
        }).show();
  }
  private void refresh(){
    scroll.removeCallbacks(poll);
    boolean busy=HistoryStore.busy();
    mail.update(busy);chat.update(busy);sms.update(busy);
    if(busy&&resumed)scroll.postDelayed(poll,800);
  }
  @Override protected void onResume(){
    super.onResume();resumed=true;syncMode();refresh();
  }
  @Override protected void onPause(){
    resumed=false;scroll.removeCallbacks(poll);super.onPause();
  }
  private void pick(Source s){
    if(HistoryStore.busy())return;
    // Exported MBOX and ZIP documents often have generic provider MIME types.
    Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
        .setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    try{startActivityForResult(intent,PICK+s.source);}
    catch(ActivityNotFoundException|SecurityException e){message("Impossible d’ouvrir le sélecteur de fichiers.");}
  }
  @Override protected void onActivityResult(int request,int result,Intent data){
    super.onActivityResult(request,result,data);
    if(request<PICK||request>PICK+SMS||result!=RESULT_OK||data==null)return;
    if(HistoryStore.busy()){message("Attends la fin de l’import en cours.");return;}
    Set<Uri> files=new LinkedHashSet<>();
    ClipData selection=data.getClipData();
    if(selection!=null)for(int i=0;i<selection.getItemCount();i++)files.add(selection.getItemAt(i).getUri());
    if(data.getData()!=null)files.add(data.getData());
    if(files.isEmpty()||files.stream().anyMatch(u->u==null||!"content".equals(u.getScheme()))){
      message("Sélectionne un ou plusieurs documents lisibles.");return;
    }
    ArrayList<Uri> selected=new ArrayList<>(files);
    if(request==PICK+SMS){
      new AlertDialog.Builder(this).setTitle("SMS/MMS  ·  "+files.size()+(files.size()==1?" fichier":" fichiers"))
          .setMessage("Seuls les messages marqués comme envoyés seront analysés. Choisis ensemble tous les fichiers de cette source. Seul un import réussi remplace le profil SMS/MMS précédent.")
          .setNegativeButton("Annuler",null)
          .setPositiveButton("Importer",(d,w)->start(sms,selected,new LinkedHashSet<>())).show();
    }else identify(request==PICK+MAIL?mail:chat,selected);
  }

  private void identify(Source s,ArrayList<Uri> files){
    ScrollView form=new ScrollView(this);
    LinearLayout content=col(this);pad(content,22,12);content.setBackgroundColor(WHITE);
    form.addView(content,MATCH_PARENT,WRAP_CONTENT);
    content.addView(label(this,s.source==MAIL?"Tes adresses d’expéditeur":"Ton nom ou numéro dans l’export",16,INK,true));
    space(content,8);
    content.addView(label(this,"Recopie chaque identité exactement comme elle apparaît dans tes messages. Sépare-les par une virgule ou un retour à la ligne.",14,MUTED,false));
    space(content,10);
    EditText input=new EditText(this);
    input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD|
        InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    input.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    input.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO);
    input.setSaveEnabled(false);
    input.setMaxLines(5);input.setMinHeight(dp(this,54));
    input.setHint(s.source==MAIL?"moi@exemple.fr":"Nom affiché ou numéro");
    input.setTextColor(INK);input.setHintTextColor(MUTED);
    input.setBackground(bg(this,PAPER,14));pad(input,10,12);
    content.addView(input,MATCH_PARENT,WRAP_CONTENT);
    space(content,10);
    content.addView(label(this,"Ces identifiants servent uniquement à cet import. Vérifie que les fichiers ne contiennent pas d’informations sensibles.",14,MUTED,false));
    space(content,10);
    content.addView(label(this,"Sélectionne ensemble tous les fichiers de cette source. Seul un import réussi remplace le profil "+s.name+" précédent.",14,INK,true));
    AlertDialog dialog=new AlertDialog.Builder(this)
        .setTitle(s.name+"  ·  "+files.size()+(files.size()==1?" fichier":" fichiers"))
        .setView(form).setNegativeButton("Annuler",null).setPositiveButton("Importer",null).create();
    dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    dialog.setOnDismissListener(d->input.getText().clear());
    dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
      Set<String> names=new LinkedHashSet<>();
      for(String item:input.getText().toString().split("[,\\r\\n]+")){
        String identity=item.trim();
        if(identity.isEmpty())continue;
        if(s.source==MAIL&&(!identity.matches("[^\\s@]+@[^\\s@]+"))){
          input.setError("Vérifie chaque adresse d’expéditeur.");return;
        }
        names.add(identity);
      }
      if(names.isEmpty()){input.setError("Indique au moins une identité.");return;}
      dialog.dismiss();
      start(s,files,names);
    }));
    dialog.show();
  }

  private void start(Source s,ArrayList<Uri> files,Set<String> names){
    if(HistoryStore.busy()){message("Un import est déjà en cours.");return;}
    message("Import "+s.name+" en cours…");
    WeakReference<HistoryActivity> owner=new WeakReference<>(this);
    HistoryStore.startImport(getApplicationContext(),s.source,files,names,result->{
      HistoryActivity a=owner.get();
      if(a!=null&&!a.isFinishing()&&!a.isDestroyed()){
        a.message(result);a.refresh();
      }
    });
    refresh();
  }
}
