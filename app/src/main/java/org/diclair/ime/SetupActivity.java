package org.diclair.ime;

import static android.view.ViewGroup.LayoutParams.*;
import static org.diclair.ime.Ui.*;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

public final class SetupActivity extends Activity {
  private final TextView[] steps = new TextView[3];
  private final Button[] buttons = new Button[3];
  private TextView title, subtitle;
  private LinearLayout check, modelLinks;
  private InputMethodManager keyboard;
  private EditText sample;
  private Switch clipControl,contactControl;
  private TextView contactStatus;
  private boolean syncingContacts;
  private final SharedPreferences.OnSharedPreferenceChangeListener clipSetting=(prefs,key)->{
    if(ClipHistory.ENABLED.equals(key)&&clipControl!=null)
      clipControl.setChecked(prefs.getBoolean(key,false));
  };
  private final Runnable tick = this::refresh;
  private boolean asked;

  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    Models.ensureBundle(this);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    getWindow()
        .setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
    keyboard = getSystemService(InputMethodManager.class);
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.setBackgroundColor(PAPER);
    scroll.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          v.setPadding(
              insets.getSystemWindowInsetLeft(),
              insets.getSystemWindowInsetTop(),
              insets.getSystemWindowInsetRight(),
              insets.getSystemWindowInsetBottom());
          return insets;
        });
    LinearLayout root = col(this);
    pad(root, 20, 20);
    scroll.addView(root, MATCH_PARENT, WRAP_CONTENT);
    LinearLayout brand = brand(this, false);
    flex(brand, new Space(this), 1, 1);
    TextView tag = label(this, "HORS LIGNE", 11, JADE, true);
    tag.setLetterSpacing(.08f);
    pad(tag, 12, 8);
    tag.setBackground(bg(this, PALE, 18));
    brand.addView(tag);
    root.addView(brand);
    space(root, 24);
    title = label(this, "Préparer la dictée", 27, INK, true);
    root.addView(title);
    space(root, 6);
    subtitle = label(this, "", 15, MUTED, false);
    root.addView(subtitle);
    space(root, 14);
    Button commands=btn(this,"Commandes de dictée",true,
        v->startActivity(new Intent(this,DictationHelpActivity.class)));
    commands.setMinHeight(dp(this,52));
    root.addView(commands,MATCH_PARENT,WRAP_CONTENT);
    space(root,6);
    root.addView(label(this,"Retrouve les phrases à dire pour corriger, annuler ou terminer. Pendant la dictée, touche « Commandes ».",14,MUTED,false));
    space(root, 18);
    Button advanced=btn(this,"Reconnaissance vocale avancée",false,v->startActivity(new Intent(this,SpeechSettingsActivity.class)));
    advanced.setMinHeight(dp(this,52));root.addView(advanced,MATCH_PARENT,WRAP_CONTENT);space(root,8);
    Button style=btn(this,"Mon style d’écriture",false,v->startActivity(new Intent(this,HistoryActivity.class)));
    style.setMinHeight(dp(this,52));root.addView(style,MATCH_PARENT,WRAP_CONTENT);space(root,6);
    root.addView(label(this,"Apprends au clavier tes habitudes à partir de tes envois Gmail, WhatsApp et SMS/MMS.",14,MUTED,false));
    space(root,14);
    Button calibration=btn(this,"Ma voix",false,v->startActivity(new Intent(this,VoiceCalibrationActivity.class)));
    calibration.setMinHeight(dp(this,52));
    root.addView(calibration,MATCH_PARENT,WRAP_CONTENT);
    space(root,6);
    root.addView(label(this,"Lis 16 phrases pour personnaliser la dictée, puis 16 autres pour mesurer la précision. Aucun audio conservé.",14,MUTED,false));
    space(root,18);
    LinearLayout controls=col(this);controls.setBackground(bg(this,WHITE,22));pad(controls,16,12);
    controls.addView(label(this,"Clavier AZERTY",18,INK,true));
    controls.addView(label(this,"Chiffres visibles  ·  Accents et symboles en 200 ms",13,MUTED,false));
    controls.addView(label(this,"Glisse sur la barre d’espace pour déplacer le curseur. Gauche et droite avancent par caractère, haut et bas par ligne dans les champs multilignes. Un appui long immobile ouvre le choix du clavier.",13,MUTED,false));
    controls.addView(label(this,"Maintiens Maj (⇧) et glisse sur Espace avec un deuxième doigt pour sélectionner du texte. Relâche les deux doigts pour copier, couper, supprimer, changer la casse ou remplacer par dictée. Les flèches affinent la sélection. Touche ABC pour retrouver les lettres du clavier.",13,MUTED,false));
    option(controls,"Dicter dès l’ouverture","auto",false);
    option(controls,"Adapter les zones de frappe","touchAdapt",true);
    controls.addView(label(this,"Les touches restent en place. Le clavier s’ajuste aux petits décalages réguliers de ton doigt.",13,MUTED,false));
    controls.addView(btn(this,"Réinitialiser les zones de frappe",false,v->
      new AlertDialog.Builder(this).setTitle("Réinitialiser les zones de frappe ?")
        .setMessage("Tes mots appris et tes tracés seront conservés.")
        .setNegativeButton("Annuler",null).setPositiveButton("Réinitialiser",(d,w)->{
          TouchStore.reset(this);Toast.makeText(this,"Zones réinitialisées",Toast.LENGTH_SHORT).show();
        }).show()),MATCH_PARENT,WRAP_CONTENT);
    option(controls,"Majuscules automatiques","autoCaps",true);
    controls.addView(label(this,"Au début des phrases, en frappe et en glissement. La dictée et les textes collés restent inchangés.",13,MUTED,false));
    option(controls,"Espacement français","frenchSpacing",true);
    controls.addView(label(this,"Espaces insécables avant les signes doubles et dans les guillemets. La virgule et le point restent accolés au mot. Les champs spécialisés gardent leur saisie directe.",13,MUTED,false));
    option(controls,"Prédiction du mot suivant","nextWords",true);
    controls.addView(label(this,"Après une espace ou le choix d’un mot, touche une suite proposée pour l’insérer. Les choix tiennent compte des mots précédents.",13,MUTED,false));
    option(controls,"Accents automatiques","autoAccents",true);
    controls.addView(label(this,"Par exemple « je suis à » et « il a ». Continue à taper pour écrire « avec ». Retour arrière juste après l’accent restitue la lettre d’origine.",13,MUTED,false));
    option(controls,"Correction automatique","autoCorrect",true);
    controls.addView(label(this,"À l’espace ou à la ponctuation, corrige les fautes de frappe probables. Retour arrière rétablit le mot saisi. Les médicaments reconnus sont exclus.",13,MUTED,false));
    option(controls,"Correction grammaticale","autoGrammar",true);
    controls.addView(label(this,"À l’espace ou à la ponctuation, accorde le dernier mot avec les mots précédents. « Les patient » devient « les patients ». Retour arrière annule la correction.",13,MUTED,false));
    option(controls,"Suggestions à la frappe","typedSuggestions",true);
    controls.addView(label(this,"Touche une suggestion pour la choisir. Maintiens le doigt dessus pour la masquer, l’oublier ou choisir un remplacement.",13,MUTED,false));
    option(controls,"Corriger un mot au toucher","retapWords",true);
    controls.addView(label(this,"Touche un mot déjà écrit, puis choisis une proposition pour remplacer ce mot. Le bandeau tient compte de la phrase et peut retrouver les choix d’un glissement récent. Annuler restaure le mot d’origine.",13,MUTED,false));
    space(controls,8);
    full(controls,btn(this,"Dictionnaire personnel",false,v->startActivity(new Intent(this,WordsActivity.class))),46);
    space(controls,8);
    full(controls,btn(this,"Mes suggestions",false,v->startActivity(new Intent(this,RulesActivity.class))),46);
    controls.addView(label(this,"Gère les mots masqués, les remplacements automatiques et l’oubli d’un mot appris.",13,MUTED,false));
    option(controls,"Majuscules des noms propres","nameCaps",true);
    controls.addView(label(this,"Majuscule aux prénoms et noms reconnus en fin de mot ou par glissement. Les homonymes dépendent du contexte.",13,MUTED,false));
    contactControl=new Switch(this);
    contactControl.setText("Noms de mes contacts");
    contactControl.setTextColor(INK);contactControl.setTextSize(15);
    contactControl.setMinHeight(dp(this,48));contactControl.setSwitchPadding(dp(this,8));
    controls.addView(contactControl,MATCH_PARENT,WRAP_CONTENT);
    contactStatus=label(this,"",13,MUTED,false);controls.addView(contactStatus);
    contactControl.setOnCheckedChangeListener((contactSwitch,on)->{
      if(syncingContacts)return;
      if(on&&checkSelfPermission(Manifest.permission.READ_CONTACTS)!=PackageManager.PERMISSION_GRANTED){
        syncContacts();
        requestPermissions(new String[]{Manifest.permission.READ_CONTACTS},54);
      }else setContacts(on);
    });
    controls.addView(label(this,"Les noms et prénoms servent aux suggestions, en mémoire sur ce téléphone. MédiDicte ne demande ni numéros ni adresses dans sa requête au carnet.",13,MUTED,false));
    controls.addView(label(this,"Glissement · Un point sur la suggestion indique une hésitation du moteur.",13,MUTED,false));
    option(controls,"Élargir les marges latérales","wide",false);
    root.addView(controls);space(root,12);
    LinearLayout clipboard=col(this);clipboard.setBackground(bg(this,WHITE,22));pad(clipboard,16,12);
    clipboard.addView(label(this,"Presse-papiers",18,INK,true));
    option(clipboard,"Conserver mes prochaines copies",ClipHistory.ENABLED,false);
    clipboard.addView(label(this,"Historique chiffré sur ce téléphone jusqu’à suppression manuelle, sans export. Les textes copiés peuvent être privés. Désactiver arrête les nouvelles copies et conserve les anciennes.",13,MUTED,false));
    space(clipboard,8);
    clipboard.addView(label(this,"Dans le clavier, touche le presse-papiers pour consulter ou supprimer des copies. Maintiens 200 ms pour coller la dernière copie Android.",13,MUTED,false));
    root.addView(clipboard);space(root,12);
      LinearLayout ctx=col(this);ctx.setBackground(bg(this,WHITE,22));pad(ctx,16,12);
      ctx.addView(label(this,"Contexte du glissement",18,INK,true));
      ctx.addView(label(this,"Ces aides réordonnent les suggestions sur le téléphone. Un point signale aussi un changement de premier choix.",13,MUTED,false));
      String[] aids={"Mots précédents","Contexte médical","Dernière dictée"};
      String[] help={"Suites de deux ou trois mots. Nécessaire aux prédictions, à la grammaire et aux accents automatiques.","Repère les indices cliniques et les prescriptions dans la phrase.","Favorise les mots déjà dictés dans ce champ pendant cinq minutes au maximum."};
      for(int i=0;i<aids.length;i++){
        option(ctx,aids[i],SwipeContext.KEYS[i],SwipeContext.enabled(i));
        ctx.addView(label(this,help[i],13,MUTED,false));
      }
      root.addView(ctx);space(root,12);
    full(root,btn(this,"Journal et sauvegardes",false,v->startActivity(new Intent(this,JournalActivity.class))),54);
    space(root,14);
    check = col(this);
    check.setBackground(bg(this, WHITE, 22));
    pad(check, 16, 16);
    check.addView(label(this, "Essayer le clavier", 18, INK, true));
    space(check, 6);
    check.addView(
        label(
            this,
            "Choisis MédiDicte, glisse sur les lettres ou touche le micro. Après la dictée, « Terminer » ouvre le clavier.",
            14,
            MUTED,
            false));
    space(check, 10);
    sample = new EditText(this);
    sample.setBackground(bg(this, PAPER, 14));
    pad(sample, 12, 10);
    sample.setGravity(Gravity.TOP | Gravity.START);
    sample.setTextColor(INK);
    sample.setHintTextColor(MUTED);
    sample.setTextSize(16);
    sample.setHint("Essaie une phrase fictive…");
    sample.setSaveEnabled(false);
    sample.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    sample.setPrivateImeOptions("org.diclair.ime.demo");
    sample.setInputType(
        InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    sample.setImeOptions(
        EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    full(check, sample, 108);
    space(check, 10);
    LinearLayout cr = row(this);
    flex(cr, btn(this, "Choisir le clavier", true, v -> keyboard.showInputMethodPicker()), 50, 2);
    space(cr, 8);
    flex(cr, btn(this, "Effacer", false, v -> sample.setText("")), 50, 1);
    check.addView(cr);
    check.setVisibility(View.GONE);
    root.addView(check);
    space(root, 12);
    String[] names = {"UltiMed v2.1", "Microphone", "Clavier Android"};
    for (int i = 0; i < 3; i++) {
      int id = i;
      LinearLayout box = col(this);
      pad(box, 16, 14);
      box.setBackground(bg(this, WHITE, 20));
      LinearLayout r = row(this);
      LinearLayout texts = col(this);
      texts.addView(label(this, names[i], 17, INK, true));
      space(texts, 4);
      steps[i] = label(this, "", 13, MUTED, false);
      texts.addView(steps[i]);
      flex(r, texts, WRAP_CONTENT, 1);
      space(r, 6);
      buttons[i] = btn(this, "", false, v -> action(id));
      buttons[i].setMinimumHeight(dp(this, 48));
      r.addView(buttons[i]);
      box.addView(r);
      if (i == 0) {
        modelLinks = col(this);
        space(modelLinks, 10);
        modelLinks.addView(
            label(
                this,
                "Télécharge le fichier ZIP puis importe-le ici sans le décompresser.",
                14,
                MUTED,
                false));
        space(modelLinks, 10);
        full(
            modelLinks,
            btn(
                this,
                "Télécharger le modèle · 668 Mo",
                true,
                v ->
                    browser(
                        "https://github.com/SouSouleBarbu/MediDicte/releases/download/v0.2.0/"
                            + Models.BUNDLE)),
            52);
        box.addView(modelLinks);
      }
      root.addView(box);
      space(root, 10);
    }
    space(root, 4);
    root.addView(label(this, "Confidentialité et relecture", 15, INK, true));
    space(root, 5);
    root.addView(
        label(
            this,
            "La reconnaissance fonctionne hors ligne. Le journal est facultatif. Seul un export choisi dans les réglages peut quitter l’application."
                + " « Terminer » écrit dans le champ actif. Relis les termes, les"
                + " doses, les unités et les négations. Utilise uniquement les outils autorisés par"
                + " ton établissement.",
            14,
            MUTED,
            false));
    space(root, 14);
    full(
        root,
        btn(
            this,
            getString(R.string.app_name)
                + " "
                + BuildConfig.VERSION_NAME
                + "  ·  Crédits et licences",
            false,
            v -> credits()),
        50);
    setContentView(scroll);
    if(b==null&&getIntent().getBooleanExtra("observationTrial",false))startActivity(new Intent(this,ObservationTrialActivity.class));
    else if(b==null&&getIntent().getBooleanExtra("compareSpeech",false))startActivity(new Intent(this,SpeechTrialActivity.class).putExtra("archiveTrial",getIntent().getBooleanExtra("archiveTrial",false)));
  }

  private void option(LinearLayout parent,String name,String key,boolean fallback) {
    SharedPreferences prefs=getSharedPreferences("azerty",0);
    Switch control=new Switch(this);control.setText(name);control.setTextColor(INK);control.setTextSize(15);
    if(key.equals(ClipHistory.ENABLED))clipControl=control;
    control.setSwitchPadding(dp(this,8));control.setMinHeight(dp(this,48));control.setChecked(prefs.getBoolean(key,fallback));
    control.setOnCheckedChangeListener((b,on)->prefs.edit().putBoolean(key,on).apply());
    parent.addView(control,MATCH_PARENT,WRAP_CONTENT);
  }
  private void setContacts(boolean on){
    getSharedPreferences("azerty",0).edit().putBoolean("contacts",on).apply();
    ContactNames.refresh(this);syncContacts();
  }
  private void syncContacts(){
    boolean on=ContactNames.enabled(this);
    syncingContacts=true;
    contactControl.setChecked(on);syncingContacts=false;
    contactStatus.setText(on?"Activé sur ce téléphone":"Facultatif · nécessite l’autorisation Contacts");
  }
  private void browser(String link) {
    try {
      startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
    } catch (ActivityNotFoundException e) {
      Toast.makeText(this, "Aucun navigateur disponible", Toast.LENGTH_SHORT).show();
    }
  }

  private void action(int id) {
    if (id == 0) {
      Models.status=""; Models.ensureBundle(this);refresh();
    } else if (id == 1) {
      if (asked && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO))
        startActivity(
            new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName())));
      else {
        asked = true;
        requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 12);
      }
    } else startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request == 17 && result == RESULT_OK && data != null && data.getData() != null)
      Models.start(this, data.getData());
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
    super.onRequestPermissionsResult(code, permissions, grants);
    if(code==54){
      boolean granted=grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED;
      setContacts(granted);
      if(!granted){
        if(!shouldShowRequestPermissionRationale(Manifest.permission.READ_CONTACTS))
          new AlertDialog.Builder(this).setTitle("Autorisation Contacts")
             .setMessage("Pour utiliser le carnet, autorise Contacts dans les paramètres Android de MédiDicte puis active cette option.")
             .setNegativeButton("Fermer",null).setPositiveButton("Paramètres",(d,w)->startActivity(
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())))).show();
        else Toast.makeText(this,"Contacts désactivés. Le clavier reste utilisable.",Toast.LENGTH_SHORT).show();
      }
    }
    refresh();
  }

  @Override
  protected void onNewIntent(Intent intent){
    super.onNewIntent(intent);
    if(intent.getBooleanExtra("observationTrial",false))startActivity(new Intent(this,ObservationTrialActivity.class));
    else if(intent.getBooleanExtra("compareSpeech",false))startActivity(new Intent(this,SpeechTrialActivity.class).putExtra("archiveTrial",intent.getBooleanExtra("archiveTrial",false)));
  }

  @Override
  protected void onResume() {
    super.onResume();
    SharedPreferences keys=getSharedPreferences("azerty",0);
    keys.registerOnSharedPreferenceChangeListener(clipSetting);
    clipSetting.onSharedPreferenceChanged(keys,ClipHistory.ENABLED);
    syncContacts();
    File bundle = Models.staged(this);
    if (!Models.ready(this) && bundle != null && bundle.isFile() && Models.status.isEmpty())
      Models.start(this, null);
    refresh();
  }

  @Override
  protected void onPause() {
    getSharedPreferences("azerty",0).unregisterOnSharedPreferenceChangeListener(clipSetting);
    Models.MAIN.removeCallbacks(tick);
    super.onPause();
  }

  @Override
  protected void onStop() {
    if (sample != null) sample.setText("");
    super.onStop();
  }

  private void refresh() {
    Models.MAIN.removeCallbacks(tick);
    boolean model = Models.ready(this),
        mic =
            checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    boolean ime = false;
    for (InputMethodInfo i : keyboard.getEnabledInputMethodList())
      if (getPackageName().equals(i.getPackageName())) ime = true;
    boolean ok = model && mic && ime;
    title.setText(ime ? "Clavier prêt" : "Activer le clavier");
    subtitle.setText(
        ok
            ? "Français médical  ·  Dictée et glissement"
            : "Le glissement fonctionne sans micro. Active MédiDicte dans Android.");
    check.setVisibility(View.VISIBLE);
    boolean busy = Models.importing >= 0;
    modelLinks.setVisibility(View.GONE);
    step(
        0,
        model,
        model
            ? "Modèle vérifié sur l’appareil"
            : busy
                ? "Vérification   " + Math.max(0, Models.importing) + " %"
                : Models.status.isEmpty() ? "Modèle à importer" : Models.status,
        "Réessayer");
    if (busy) {
      buttons[0].setVisibility(View.GONE);
      Models.MAIN.postDelayed(tick, 250);
    }
    step(1, mic, mic ? "Autorisé" : "Nécessaire pour dicter", "Autoriser");
    step(2, ime, ime ? "Activé dans Android" : "Activer MédiDicte dans la liste", "Activer");
  }

  private void step(int id, boolean ok, String details, String action) {
    steps[id].setText(details);
    steps[id].setTextColor(ok ? JADE : MUTED);
    buttons[id].setText(ok ? "✓" : action);
    buttons[id].setEnabled(!ok);
    buttons[id].setVisibility(View.VISIBLE);
  }

  private void credits() {
    try (InputStream in = getAssets().open("NOTICE.txt");
        ByteArrayOutputStream buf = new ByteArrayOutputStream()) {
      byte[] b = new byte[4096];
      for (int n; (n = in.read(b)) != -1; ) buf.write(b, 0, n);
      new AlertDialog.Builder(this)
          .setTitle(R.string.app_name)
          .setMessage(new String(buf.toByteArray(), StandardCharsets.UTF_8))
          .setPositiveButton("Fermer", null)
          .show();
    } catch (IOException ignored) {
    }
  }
}
