package org.diclair.ime;

import static android.view.ViewGroup.LayoutParams.*;
import static org.diclair.ime.Ui.*;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** Offline command reference and local settings. */
public final class DictationHelpActivity extends Activity {
  private static final String STORE = "format-dictee";
  private static final String LAYOUT = "layout";
  private static final String MEDICAL = "medical";
  private static final String EDITS = "edits";
  private static final String SPELLING = "spelling";
  private static final String NATURAL="natural",LEARN="voiceLearning";
  static boolean natural(Context c){return c.getSharedPreferences(STORE,MODE_PRIVATE).getBoolean(NATURAL,true);}
  static boolean spelling(Context c){return c.getSharedPreferences(STORE,MODE_PRIVATE).getBoolean(SPELLING,true);}
  static boolean edits(Context c){return c.getSharedPreferences(STORE,MODE_PRIVATE).getBoolean(EDITS,true);}
  private LinearLayout list;

  static String insertion(Context context, CharSequence before, String text) {
    SharedPreferences p = context.getSharedPreferences(STORE, MODE_PRIVATE);
    return DictationCommands.insertion(before, text, p.getBoolean(LAYOUT, false),
        p.getBoolean(MEDICAL, false));
  }

  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    ScrollView scroll = new ScrollView(this);
    scroll.setId(0x015d01);
    scroll.setFillViewport(true);
    scroll.setBackgroundColor(PAPER);
    scroll.setOnApplyWindowInsetsListener((view, insets) -> {
      view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
          insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
      return insets;
    });
    list = col(this);
    pad(list, 18, 18);
    scroll.addView(list, new ScrollView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
    setContentView(scroll);
    LinearLayout nav = row(this);
    nav.addView(brand(this, true), new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
    Button back = btn(this, "Retour", false, v -> finish());
    back.setMinHeight(dp(this, 48));
    nav.addView(back, WRAP_CONTENT, WRAP_CONTENT);
    list.addView(nav, MATCH_PARENT, WRAP_CONTENT);
    heading("Commandes de dictée", 26);
    list.addView(label(this, "Touche une formule pour voir le résultat. Le bouton « Commandes » reste accessible pendant la dictée. Pour couper le micro, touche « Pause ». Quand « En pause » apparaît, tu peux reprendre ou terminer. Reste dans le même champ. Un changement de champ ou un verrouillage efface le brouillon.", 15, MUTED, false));
    space(list, 14);
    option(EDITS,"Correction vocale à la volée",
        "Corrige le brouillon en cours après une pause. Le texte déjà présent dans le champ reste intact.");
    space(list,8);
    option(NATURAL,"Rectifications naturelles",VoiceGuide.NATURAL+" Cette option utilise la correction vocale à la volée.");
    space(list,8);
    option(LEARN,"Apprentissage de la dictée","Après trois dictées corrigées de la même façon, le clavier retient certaines confusions dans le même contexte de deux mots. Dans Ma voix, une confirmation suffit. Tu peux revenir au mot d’origine pour retirer la correction.");
    Button clear=btn(this,"Oublier les corrections apprises",false,v->
        new android.app.AlertDialog.Builder(this).setTitle("Oublier les corrections vocales ?")
          .setMessage("Les résultats de Ma voix et les réglages du clavier sont conservés.")
          .setNegativeButton("Annuler",null).setPositiveButton("Oublier",(d,w)->{
            VoiceLearning.reset(this);
            Toast.makeText(this,"Corrections oubliées",Toast.LENGTH_SHORT).show();
          }).show());
    list.addView(clear,MATCH_PARENT,WRAP_CONTENT);
    space(list,8);
    option(SPELLING,"Épellation vocale","Dis « Code radio » ou « Épelle » puis détache chaque lettre ou mot radio. L’alphabet complet figure sous les exemples.");
    heading("Corriger et épeler à la voix",20);
    list.addView(VoiceGuideView.build(this,false),MATCH_PARENT,WRAP_CONTENT);
    space(list, 16);
    option(LAYOUT, "Mise en page et ponctuation",
        "Transforme les expressions dictées en signes ou en retours à la ligne.");
    space(list, 8);
    option(MEDICAL, "Abréviations médicales",
        "Abrège les unités et les mesures. Relis les valeurs et les unités après chaque dictée.");
    space(list, 16);
    list.addView(label(this, "Commence par la formule en gras. Pour une liste, dis « nouveau tiret » "
        + "en entier. La mise en forme dépend des mots reconnus et de la prise en charge "
        + "des retours à la ligne par le champ.", 15, INK, false));

    LinearLayout page = group("Mise en page");
    entry(page, "↵  Ligne suivante", "retour à la ligne", "à la ligne", "aller à la ligne", "saute une ligne");
    entry(page, "↵↵  Ligne vide", "saut de ligne");
    entry(page, ".↵↵  Paragraphe", "paragraphe suivant");
    entry(page, "-  Élément de liste", "nouveau tiret");

    LinearLayout signs = group("Ponctuation");
    entry(signs, ",", "virgule");
    entry(signs, ".", "point final", "point");
    entry(signs, ";", "point virgule");
    entry(signs, ":", "deux points");
    entry(signs, "?", "point d’interrogation");
    entry(signs, "!", "point d’exclamation");
    entry(signs, "...", "points de suspension", "trois petits points");
    entry(signs, "-", "trait d’union");
    entry(signs, "\"  Ouverture", "ouvrez les guillemets", "ouvrir les guillemets", "début de citation");
    entry(signs, "\"  Fermeture", "fermez les guillemets", "fin de citation");
    entry(signs, "(", "ouvrez la parenthèse", "ouvrir la parenthèse");
    entry(signs, ")", "fermez la parenthèse");
    entry(signs, "/", "slash");
    entry(signs, "#", "dièse", "hashtag");
    space(list, 10);
    list.addView(label(this, "Le clavier garde certains emplois de « point » et de « ligne » en toutes lettres, "
        + "par exemple « point de suture » ou « à la ligne de base ».", 14, MUTED, false));

    LinearLayout units = group("Unités et abréviations");
    entry(units, "mg", "milligrammes");
    entry(units, "µg", "microgrammes");
    entry(units, "g", "grammes");
    entry(units, "mL", "millilitres");
    entry(units, "l/min", "litres par minute");
    entry(units, "UI", "unités internationales");
    entry(units, "cp", "comprimés");
    entry(units, "bpm", "battements par minute");
    entry(units, "%", "pour cent");
    entry(units, "mg/kg/j", "milligrammes par kilo par jour");

    LinearLayout freq = group("Fréquences");
    entry(freq, "2/j", "2 fois par jour");
    entry(freq, "2/sem", "2 fois par semaine");
    entry(freq, "2/h", "2 fois par heure");
    entry(freq, "2/mois", "2 fois par mois");
    entry(freq, "2/an", "2 fois par an");
    entry(freq, "matin/midi/soir", "matin midi et soir");

    LinearLayout readings = group("Mesures");
    entry(readings, "TA : 122/78", "tension 122 78");
    entry(readings, "SpO2 97%", "saturation 97");
    entry(readings, "FC 72 bpm", "pouls 72", "fréquence cardiaque 72");
    entry(readings, "T° 37,4", "température 37 4");
    space(list, 10);
    list.addView(label(this, "Les nombres de ces exemples sont fictifs. Pour les mesures et les fréquences, "
        + "le moteur doit déjà avoir écrit les nombres en chiffres. Aucune commande ne supprime le contenu du champ.",
        14, MUTED, false));
    space(list, 18);
    list.addView(label(this, "Référence des commandes françaises adaptée de Parakeet Web · Olicorne",
        13, MUTED, false));
    space(list, 12);
    Button done = btn(this, "Terminer", true, v -> finish());
    done.setMinHeight(dp(this, 48));
    list.addView(done, MATCH_PARENT, WRAP_CONTENT);
  }

  private void heading(String text, int sp) {
    space(list, 18);
    TextView title = label(this, text, sp, INK, true);
    title.setAccessibilityHeading(true);
    list.addView(title);
    space(list, 8);
  }

  private void option(String setting, String title, String hint) {
    SharedPreferences prefs = getSharedPreferences(STORE, MODE_PRIVATE);
    LinearLayout card = col(this);
    card.setBackground(bg(this, WHITE, 16));
    pad(card, 14, 8);
    Switch control = new Switch(this);
    control.setText(title);
    control.setTextSize(16);
    control.setTypeface(Typeface.DEFAULT_BOLD);
    control.setTextColor(INK);
    control.setSwitchPadding(dp(this, 12));
    control.setMinHeight(dp(this, 48));
    control.setChecked(prefs.getBoolean(setting, EDITS.equals(setting)||SPELLING.equals(setting)||NATURAL.equals(setting)||LEARN.equals(setting)));
    control.setOnCheckedChangeListener((button, checked) ->
        prefs.edit().putBoolean(setting, checked).apply());
    card.addView(control, MATCH_PARENT, WRAP_CONTENT);
    card.addView(label(this, hint, 14, MUTED, false));
    space(card, 6);
    list.addView(card, MATCH_PARENT, WRAP_CONTENT);
  }

  private LinearLayout group(String text) {
    heading(text, 20);
    LinearLayout card = col(this);
    card.setBackground(bg(this, WHITE, 16));
    pad(card, 14, 6);
    LinearLayout header = row(this);
    pad(header, 0, 7);
    flex(header, label(this, "Résultat", 13, MUTED, true), WRAP_CONTENT, 40);
    flex(header, label(this, "À dire", 13, MUTED, true), WRAP_CONTENT, 60);
    card.addView(header, MATCH_PARENT, WRAP_CONTENT);
    list.addView(card, MATCH_PARENT, WRAP_CONTENT);
    return card;
  }

  private void entry(LinearLayout card, String output, String... variants) {
    View separator = new View(this);
    separator.setBackgroundColor(PALE);
    card.addView(separator, MATCH_PARENT, dp(this, 1));
    LinearLayout line = row(this);
    line.setGravity(Gravity.TOP);
    pad(line, 0, 11);
    TextView result = label(this, output, output.length()==1 ? 20 : 15, JADE, true);
    result.setPadding(0, 0, dp(this, 8), 0);
    TextView say = label(this, "", 15, INK, false);
    SpannableString words = new SpannableString(String.join("\n", variants));
    words.setSpan(new StyleSpan(Typeface.BOLD), 0, variants[0].length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    say.setText(words);
    flex(line, result, WRAP_CONTENT, 40);
    flex(line, say, WRAP_CONTENT, 60);
    card.addView(line, MATCH_PARENT, WRAP_CONTENT);
  }
}
