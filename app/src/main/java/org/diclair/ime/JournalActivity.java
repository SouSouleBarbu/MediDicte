package org.diclair.ime;

import static android.view.ViewGroup.LayoutParams.*;
import static org.diclair.ime.Ui.*;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class JournalActivity extends Activity {
  private static final int TREE=14,ONE=15,AUTH=16;
  private static final int GRANTS=Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
  private Journal data;
  private SharedPreferences prefs;
  private LinearLayout root;
  private TextView status,destination;
  private Switch enabled,voice,context,daily;
  private boolean refreshing;
  private AlertDialog secret;
  private final Handler ui=new Handler(Looper.getMainLooper());
  private final Runnable hide=()->{if(secret!=null)secret.dismiss();secret=null;};
  @Override public void onCreate(Bundle b){
    super.onCreate(b);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    data=Journal.get(this);prefs=data.options;
    ScrollView scroll=new ScrollView(this);
    scroll.setBackgroundColor(PAPER);
    scroll.setOnApplyWindowInsetsListener((v,i)->{
      v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
          i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
    root=col(this);pad(root,18,16);scroll.addView(root,MATCH_PARENT,WRAP_CONTENT);
    LinearLayout brand=brand(this,false);flex(brand,new Space(this),1,1);
    brand.addView(btn(this,"Retour",false,v->finish()),WRAP_CONTENT,dp(this,46));root.addView(brand);
    space(root,18);root.addView(label(this,"Journal personnel",26,INK,true));space(root,8);
    root.addView(label(this,"Tes tracés et les mots corrigés peuvent révéler des informations de santé. Active ce journal uniquement pour des saisies que tu peux conserver.",15,MUTED,false));
    LinearLayout card=card("Ce qui est enregistré");
    enabled=toggle(card,"Tracés et corrections","on");
    note(card,"Coordonnées, temps, propositions et modifications observées dans le même champ. L’absence de correction ne confirme pas le mot.");
    voice=toggle(card,"Corrections de dictée","voice");
    note(card,"Pour chaque dictée, un identifiant et les mots modifiés avec ce clavier. Pas d’audio ni de copie intégrale du champ. Les champs privés signalés par Android sont exclus.");
    context=toggle(card,"Contexte du glissement",Journal.CONTEXT);
    note(card,"Jusqu’à deux mots avant le geste et un indice de contexte médical. Si la mémoire de dictée est active, les mots candidats déjà dictés sont aussi enregistrés. Cette option est indépendante du suivi des corrections vocales.");
    status=label(this,"",14,JADE,true);space(card,12);card.addView(status);
    LinearLayout transfer=card("Sauvegardes chiffrées");
    note(transfer,"La clé est propre à ce téléphone. Garde-la séparément sur ton PC avant de désinstaller l’application. Toute personne ayant la clé et les fichiers pourra les lire.");
    action(transfer,"Afficher ma clé de lecture",v->authenticate(),false);
    destination=label(this,"",14,INK,true);space(transfer,16);transfer.addView(destination);
    action(transfer,"Documents / MediDicte · USB",v->select(Journal.USB),false);
    action(transfer,"Choisir un dossier Android",v->chooseTree(),false);
    note(transfer,"Un dossier synchronisé peut envoyer les fichiers en ligne. Si Drive ne propose pas de dossier, utilise la copie USB sur PC ou l’export ponctuel.");
    daily=toggle(transfer,"Nouveaux éléments chaque jour","daily");
    note(transfer,"Android choisit l’heure. Les échecs restent en attente. Le journal du téléphone est conservé après export.");
    action(transfer,"Exporter les nouveautés",v->export(false),true);
    action(transfer,"Tout exporter dans ce dossier",v->export(true),false);
    action(transfer,"Enregistrer un fichier ailleurs…",v->chooseFile(),false);
    LinearLayout danger=card("Effacement");
    note(danger,"L’effacement local ne retire pas les sauvegardes déjà exportées. Aucune suppression automatique.");
    action(danger,"Effacer le journal local…",v->erase(),false);
    setContentView(scroll);
  }
  private LinearLayout card(String title){
    space(root,16);LinearLayout card=col(this);card.setBackground(bg(this,WHITE,20));pad(card,16,16);
    card.addView(label(this,title,18,INK,true));space(card,6);root.addView(card,MATCH_PARENT,WRAP_CONTENT);return card;
  }
  private void note(LinearLayout card,String text){card.addView(label(this,text,14,MUTED,false));}
  private void action(LinearLayout card,String title,View.OnClickListener tap,boolean primary){
    space(card,9);Button b=btn(this,title,primary,tap);b.setMinimumHeight(dp(this,48));card.addView(b,MATCH_PARENT,WRAP_CONTENT);
  }
  private Switch toggle(LinearLayout card,String title,String key){
    Switch b=new Switch(this);b.setText(title);b.setTextSize(15);b.setTextColor(INK);b.setSwitchPadding(dp(this,8));
    b.setMinimumHeight(dp(this,52));card.addView(b,MATCH_PARENT,WRAP_CONTENT);
    b.setOnCheckedChangeListener((v,on)->{
      if(refreshing)return;
      if(on){
        refreshing=true;b.setChecked(false);refreshing=false;
        String note=key.equals("on")?"Une mention sur la barre d’espace indiquera que le journal est actif. Les mots glissés et leurs corrections restent sensibles, même chiffrés. Évite de saisir des informations identifiantes.":
          key.equals("voice")?"Les corrections de mots dictés observées dans ce champ seront ajoutées au journal. Elles peuvent contenir des noms propres ou des données de santé.":
          key.equals(Journal.CONTEXT)?"Le journal chiffré et ses exports pourront contenir jusqu’à deux mots précédents, le domaine détecté et les candidats retrouvés dans la dernière dictée. Ces mots peuvent révéler une identité ou des données de santé. Aucun audio n’est conservé. Désactiver cette option ne retire pas les entrées existantes.":
          "Les nouveaux enregistrements seront exportés chaque jour vers le dossier affiché. S’il est synchronisé, les fichiers chiffrés pourront quitter le téléphone. Conserve ta clé à part.";
        new AlertDialog.Builder(this).setTitle(title).setMessage(note).setNegativeButton("Annuler",null)
           .setPositiveButton("Activer",(d,x)->apply(key,true)).show();
      }else apply(key,false);
    });return b;
  }
  private void apply(String key,boolean on){
    if(key.equals(Journal.CONTEXT)&&on&&!prefs.getBoolean("on",false)){refresh();return;}
    if(key.equals("daily")&&!JournalJob.configure(this,on)){toast("Planification impossible");refresh();return;}
    SharedPreferences.Editor e=prefs.edit().putBoolean(key,on);
    if(key.equals("on")&&!on)e.putBoolean("voice",false);
    if(!on&&(key.equals("on")||key.equals(Journal.CONTEXT)))data.disableContext(e);
    e.apply();refresh();
  }
  private void toast(String text){Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
  private String dest(){return prefs.getString("dest",Journal.USB);}
  private void select(String d){
    String previous=dest();
    if(!previous.equals(d)){
      JournalJob.configure(this,false);
      prefs.edit().putString("dest",d).putBoolean("daily",false).putLong("last",0)
         .remove("export_error").remove("sent").apply();
      if(!previous.equals(Journal.USB))try{getContentResolver().releasePersistableUriPermission(Uri.parse(previous),GRANTS);}catch(Exception ignored){}
      toast("Dossier modifié. Export quotidien à réactiver.");
    }
    refresh();
  }
  private void refresh(){
    refreshing=true;enabled.setChecked(prefs.getBoolean("on",false));
    voice.setChecked(prefs.getBoolean("voice",false));voice.setEnabled(enabled.isChecked());
    context.setChecked(data.contextEnabled());context.setEnabled(enabled.isChecked());
    daily.setChecked(prefs.getBoolean("daily",false));refreshing=false;
    String d=dest();
    destination.setText(d.equals(Journal.USB)?"Sur le téléphone · Documents/MediDicte":
        "Dossier choisi · "+DocumentsContract.getTreeDocumentId(Uri.parse(d)));
    Journal.IO.execute(()->{
      try{
        long n=data.count(),p=data.pending(),ts=prefs.getLong("sent",0);
        String msg=n+" événements, "+p+" à exporter"+(ts>0?"\nDernier export le "+android.text.format.DateFormat.format("dd/MM à HH:mm",ts):"");
        if(prefs.getBoolean("write_error",false))msg+="\nÉchec d’écriture. Certains gestes n’ont pas été conservés.";
        if(prefs.getBoolean("export_error",false))msg+="\nÉchec d’export. Vérifie le dossier choisi.";
        String summary=msg;ui.post(()->status.setText(summary));
      }catch(Exception e){ui.post(()->status.setText("Journal inaccessible"));}
    });
  }
  private void export(boolean all){
    String d=dest();toast("Préparation des fichiers chiffrés…");
    Journal.IO.execute(()->{
      try{int n=data.export(d,all,false);ui.post(()->{toast(n==0?"Aucun nouvel élément":n+" événements exportés");refresh();});}
      catch(Exception e){prefs.edit().putBoolean("export_error",true).apply();ui.post(()->{toast("Export impossible. Journal local conservé.");refresh();});}
    });
  }
  private void chooseTree(){
    try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        .addFlags(GRANTS|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION),TREE);}
    catch(Exception e){toast("Aucun sélecteur de dossier");}
  }
  private void chooseFile(){
    Journal.IO.execute(()->{
      try{
        if(data.count()==0){ui.post(()->toast("Journal vide"));return;}
        data.readerKey();
        String name="MediDicte-"+prefs.getString("source","")+"-"+new java.text.SimpleDateFormat("yyyyMMdd",Locale.ROOT).format(new Date())+"-"+Journal.uid().substring(0,12)+".mdlog";
        ui.post(()->{
          try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
              .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,name),ONE);}
          catch(Exception e){toast("Aucun sélecteur de fichier");}
        });
      }catch(Exception e){ui.post(()->toast("Journal inaccessible"));}
    });
  }
  private void authenticate(){
    KeyguardManager km=getSystemService(KeyguardManager.class);
    Intent i=km.createConfirmDeviceCredentialIntent("Clé MédiDicte","Confirme ton identité pour voir la clé de lecture");
    if(i==null){toast("Configure d’abord le verrouillage Android");return;}
    startActivityForResult(i,AUTH);
  }
  private void reveal(){
    Journal.IO.execute(()->{
      try{
        String key=data.readerKey();
        ui.post(()->{
          if(isFinishing()||isDestroyed()||!resumed)return;
          TextView code=label(this,key,16,INK,true);code.setTypeface(android.graphics.Typeface.MONOSPACE);
          code.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);pad(code,24,16);
          secret=new AlertDialog.Builder(this).setTitle("Clé privée · "+prefs.getString("source",""))
             .setMessage("À saisir uniquement dans le lecteur local sur ton PC. Ne la partage pas.").setView(code)
             .setPositiveButton("Masquer",null).create();
          secret.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
          secret.setOnDismissListener(d->{code.setText("");ui.removeCallbacks(hide);});
          secret.show();ui.postDelayed(hide,90000);
        });
      }catch(Exception e){ui.post(()->toast("Clé indisponible"));}
    });
  }
  private boolean resumed,authorized;
  @Override public void onResume(){super.onResume();resumed=true;refresh();if(authorized){authorized=false;reveal();}}
  @Override public void onPause(){resumed=false;hide.run();super.onPause();}
  @Override public void onActivityResult(int request,int result,Intent intent){
    super.onActivityResult(request,result,intent);
    if(result!=RESULT_OK)return;
    if(request==AUTH){authorized=true;return;}
    if(intent==null||intent.getData()==null)return;
    Uri u=intent.getData();
    if(!"content".equals(u.getScheme()))return;
    if(request==TREE){
      try{getContentResolver().takePersistableUriPermission(u,GRANTS);select(u.toString());}
      catch(Exception e){toast("Ce dossier n’autorise pas les exports récurrents");}
    }else if(request==ONE)Journal.IO.execute(()->{
      try{int n=data.writeSingle(u);ui.post(()->toast(n+" événements écrits"));}
      catch(Exception e){ui.post(()->toast("Export impossible. Essaie l’export par dossier pour les lots volumineux."));}
    });
  }
  private void erase(){
    new AlertDialog.Builder(this).setTitle("Effacer tous les événements locaux ?")
       .setMessage("La collecte et les exports quotidiens seront arrêtés. Les copies exportées et leur clé resteront disponibles.")
       .setNegativeButton("Annuler",null).setPositiveButton("Effacer",(d,i)->{
          data.disableContext(prefs.edit()).putBoolean("on",false).putBoolean("voice",false).putBoolean("daily",false)
            .putInt("generation",prefs.getInt("generation",0)+1).apply();
          JournalJob.configure(this,false);
          Journal.IO.execute(()->{try{data.erase();ui.post(this::refresh);}catch(Exception e){ui.post(()->toast("Effacement impossible"));}});
       }).show();
  }
}
