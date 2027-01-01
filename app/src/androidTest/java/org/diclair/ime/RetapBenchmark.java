package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.os.Looper;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Synthetic, fixed, equally weighted cases. Each row is left|observed|intended|right.
 * The intended token is never passed to the generator. No editor, journal, contacts,
 * personal ranking or saved swipe candidates. Exact match includes case and accents. */
final class RetapBenchmark {
  private RetapBenchmark(){}
  private static final String[] GROUPS={"accent","frappe","accord","homophone","orthographe"};
  private static final int EACH=20;
  private static final String[] NONE={};
  private static final String[][] COMMON={
    {
      "Le |cafe|café| est encore chaud.",
      "Nous rentrons |apres|après| le repas.",
      "Ferme la |fenetre|fenêtre| du salon.",
      "Le |dejeuner|déjeuner| est servi.",
      "Le bureau est |ferme|fermé| le lundi.",
      "Quel |age|âge| a ce chat ?",
      "Le |velo|vélo| est dans la cour.",
      "Elle a |deja|déjà| répondu.",
      "La |reunion|réunion| se termine tôt.",
      "La route est |bloquee|bloquée|.",
      "Un |eleve|élève| a oublié son sac.",
      "On se voit |bientot|bientôt| ?",
      "Tu es |sur|sûr| de venir ?",
      "La |foret|forêt| est toute proche.",
      "Je te rappelle |des|dès| que possible.",
      "Quel |drole|drôle| de bruit !",
      "Voici le |numero|numéro| de réservation.",
      "Il manque une |piece|pièce| au dossier.",
      "Nous partirons |tot|tôt| demain.",
      "Un |gateau|gâteau| aux pommes, merci."
    },{
      "Je rentre à la |maiosn|maison| ce soir.",
      "Rejoins la |grae|gare| à pied.",
      "Tu as reçu mon |messgae|message| ?",
      "Il faut prendre le |trani|train| de nuit.",
      "Cette |smeaine|semaine| a été longue.",
      "Je suis en |retad|retard|.",
      "On se voit au |restaurnt|restaurant| ce soir.",
      "Tu veux du |fromge|fromage| ?",
      "Je suis devant le |magain|magasin|.",
      "Je te rejoins au |burau|bureau|.",
      "Merci |beaucoupp|beaucoup| pour le cadeau.",
      "Je termine ma |journnée|journée| à six heures.",
      "Ta |voiiture|voiture| est prête.",
      "Il reste une |placce|place| libre.",
      "Une |seconnde|seconde| question.",
      "On arrive |denain|demain| à midi.",
      "Un billet de |cinéna|cinéma| pour ce soir.",
      "Apporte une |bouteikle|bouteille| vide.",
      "Il fait beau dans le |jardib|jardin|.",
      "On reprend la |rouye|route| demain."
    },{
      "Les |enfant|enfants| jouent dehors.",
      "Ces |photo|photos| sont récentes.",
      "Mes |ami|amis| sont partis.",
      "Deux |billet|billets| pour Lyon.",
      "Des |projet|projets| ambitieux.",
      "Une |petit|petite| maison.",
      "Cette veste est |bleu|bleue|.",
      "Dans une rue |étroit|étroite|.",
      "Il reste une chaise |vert|verte|.",
      "Une histoire |amusant|amusante|.",
      "Les portes sont |ouvert|ouvertes|.",
      "Elles sont |content|contentes| du résultat.",
      "Les tables sont |blanc|blanches|.",
      "Ces chaussures sont |neuf|neuves|.",
      "De belles journées |ensoleillée|ensoleillées|.",
      "Tu |parle|parles| trop vite.",
      "Nous |arrive|arrivons| à midi.",
      "Vous |aime|aimez| la musique ?",
      "Ils |mange|mangent| ensemble.",
      "Je |sait|sais| où il habite."
    },{
      "Elle |à|a| perdu sa clé.",
      "Ils |son|sont| dans le salon.",
      "Tu veux du thé |où|ou| du café ?",
      "Je cherche |la|là| où il est tombé.",
      "Je te montre |se|ce| dessin.",
      "Les voisins |on|ont| un chien.",
      "Il |mais|met| son manteau.",
      "Les fleurs poussent |dent|dans| le jardin.",
      "Elle boit un |vert|verre| de lait.",
      "Un bateau en pleine |mère|mer|.",
      "Une tranche de |pin|pain| complet.",
      "On part |verre|vers| midi.",
      "La |fin|faim| me réveille.",
      "Il prend la |pause|pose| pour la photo.",
      "Quel est le |pris|prix| du billet ?",
      "Un |paire|père| et sa fille.",
      "Je suis passé par la |voix|voie| rapide.",
      "Un spectacle de |balai|ballet| classique.",
      "Elle pratique le |seau|saut| en hauteur.",
      "Un |ver|vert| très foncé."
    },{
      "Un grand |merçi|merci| pour ton aide.",
      "Il faut |apeller|appeler| le garage.",
      "Mon |addresse|adresse| a changé.",
      "Quel |domage|dommage| pour le match !",
      "Un |exersice|exercice| de français.",
      "Une |ocasion|occasion| à saisir.",
      "Nous sommes |enssemble|ensemble| ce soir.",
      "C’est |imposible|impossible| demain.",
      "Je cherche un |apartemen|appartement| à louer.",
      "Un |ansien|ancien| collègue.",
      "La |confience|confiance| est revenue.",
      "Une |fotografie|photographie| de famille.",
      "Le |téléfone|téléphone| a sonné.",
      "Quel |bizar|bizarre| hasard !",
      "Je viens |toujour|toujours| à pied.",
      "La |boulangeri|boulangerie| du village.",
      "Ta |réponce|réponse| est claire.",
      "Une autre |solussion|solution| existe.",
      "Le |batô|bateau| est parti.",
      "Tu peux |ésayer|essayer| demain."
    }
  };
  private static final String[][] MEDICAL={
    {
      "La |fievre|fièvre| a débuté hier.",
      "Un |œdeme|œdème| de la cheville.",
      "Un |medecin|médecin| de garde.",
      "Une |cephalee|céphalée| inhabituelle.",
      "Le |diabete|diabète| est connu.",
      "La |glycemie|glycémie| est notée.",
      "Une |anemie|anémie| ancienne.",
      "Une |dyspnee|dyspnée| au repos.",
      "La |creatinine|créatinine| du jour.",
      "Une |lesion|lésion| isolée.",
      "Un |hematome|hématome| récent.",
      "La |temperature|température| est stable.",
      "Une |echographie|échographie| prévue.",
      "Un |prelevement|prélèvement| sanguin.",
      "Le |resultat|résultat| est disponible.",
      "Le service de |pediatrie|pédiatrie|.",
      "Une |gene|gêne| au bras.",
      "La pression |arterielle|artérielle| au repos.",
      "Un |antecedent|antécédent| chirurgical.",
      "Le suivi |medical|médical| habituel."
    },{
      "Le |pateint|patient| décrit une douleur.",
      "Une |ordonnacne|ordonnance| de sortie.",
      "Un |exmaen|examen| clinique.",
      "Le |taritement|traitement| en cours.",
      "Une |consutlation|consultation| prévue mardi.",
      "Une |douler|douleur| du flanc.",
      "Le |dignostic|diagnostic| initial.",
      "Une |infecion|infection| ancienne.",
      "Une |frature|fracture| du poignet.",
      "Un |bila|bilan| sanguin.",
      "Une |pneummonie|pneumonie| récente.",
      "La |tenssion|tension| au repos.",
      "Une |thrombbose|thrombose| veineuse.",
      "Le |dossieer|dossier| de soins.",
      "Une |injeection|injection| hier.",
      "Le |poumin|poumon| droit.",
      "Une |entoese|entorse| de la cheville.",
      "La |mesute|mesure| de la pression.",
      "Une |bronchire|bronchite| récente.",
      "Une |pergusion|perfusion| en cours."
    },{
      "Les |douleur|douleurs| persistent.",
      "Des |nausée|nausées| au réveil.",
      "Deux |comprimé|comprimés| dans la boîte.",
      "Plusieurs |plaie|plaies| superficielles.",
      "Ces |symptôme|symptômes| sont récents.",
      "Une douleur |dorsal|dorsale|.",
      "Une douleur |abdominal|abdominale|.",
      "La fonction |rénal|rénale| est stable.",
      "Une atteinte |cérébral|cérébrale|.",
      "La patiente est |conscient|consciente|.",
      "Les jambes sont |lourd|lourdes|.",
      "Deux lésions |cutané|cutanées|.",
      "Des douleurs |articulaire|articulaires|.",
      "Les constantes sont |stable|stables|.",
      "Des antécédents |médical|médicaux|.",
      "Les patients |attend|attendent| en salle.",
      "Elle |décrivent|décrit| une gêne.",
      "Les symptômes |persiste|persistent|.",
      "Nous |observe|observons| un tremblement.",
      "Vous |prend|prenez| un traitement ?"
    },{
      "Le patient |à|a| mal au dos.",
      "Il se plaint de |mots|maux| de tête.",
      "Une |tous|toux| sèche.",
      "Un prélèvement de |sans|sang|.",
      "Le |foi|foie| est décrit dans le bilan.",
      "La |voie|voix| est enrouée.",
      "Le médecin prend le |pou|pouls|.",
      "Il souffre du |coup|cou| depuis hier.",
      "Une douleur dans le |sain|sein| gauche.",
      "Une douleur à la |dans|dent| de sagesse.",
      "La |pot|peau| du visage est sèche.",
      "Les analyses |son|sont| disponibles.",
      "Les symptômes |on|ont| débuté hier.",
      "Le patient |ce|se| plaint de fatigue.",
      "Le bilan est |sens|sans| anomalie.",
      "Un |mâle|mal| de gorge.",
      "Une dose par |voix|voie| orale.",
      "La douleur remonte |dent|dans| le bras.",
      "Une mesure du |poix|poids| corporel.",
      "Il a perdu le |court|cours| de sa pensée."
    },{
      "Une |alergie|allergie| connue.",
      "Une |inflamation|inflammation| locale.",
      "Un |asme|asthme| ancien.",
      "Une |diarhée|diarrhée| récente.",
      "Une |hémoragie|hémorragie| digestive.",
      "Un |infarctusse|infarctus| ancien.",
      "Une |tacicardie|tachycardie| au repos.",
      "La |radiografie|radiographie| du genou.",
      "La |farmacie|pharmacie| de garde.",
      "La fréquence |cardiak|cardiaque| est notée.",
      "Une douleur |gastrik|gastrique|.",
      "Un examen |neurologik|neurologique|.",
      "Le |kinézithérapeute|kinésithérapeute| est présent.",
      "Une |siatik|sciatique| ancienne.",
      "Une |otitte|otite| récente.",
      "Le suivi en |ortopédie|orthopédie|.",
      "Une |flebite|phlébite| récente.",
      "Une |insufisance|insuffisance| veineuse.",
      "Un |épancheman|épanchement| du genou.",
      "Un bilan |biologik|biologique| récent."
    }
  };
  // Second set frozen separately, with disjoint touched and intended words.
  // Keep the original runs first so these rows cannot affect their measurements.
  private static final String[][] NEW_COMMON={
    {
      "Le |musee|musée| ouvre à dix heures.",
      "Nous avons passé un bel |ete|été|.",
      "Mon |ecran|écran| reste noir.",
      "Il reste un |probleme|problème| à régler.",
      "Nous préparons le |depart|départ|.",
      "Un |collegue|collègue| vient de partir.",
      "Je fais le |menage|ménage| samedi.",
      "Attends de ce |cote|côté| du pont.",
      "Tu es |invite|invité| au mariage.",
      "Le |the|thé| est prêt."
    },{
      "On va à la |plgae|plage| cet après-midi.",
      "Le concert aura lieu |vendrdei|vendredi| soir.",
      "Ma |chausure|chaussure| est trouée.",
      "Les touches du |clavir|clavier| sont propres.",
      "Éteins la |lumièree|lumière| du couloir.",
      "Elle habite à la |campaggne|campagne|.",
      "Bon |voyafe|voyage| à tous !",
      "Je prépare ma |valuse|valise| pour demain.",
      "Tu as reçu le |courrierr|courrier| ?",
      "Le |motuer|moteur| refuse de démarrer."
    },{
      "Les |chien|chiens| courent dans le parc.",
      "Mes |clé|clés| sont dans le sac.",
      "Trois |cousin|cousins| viendront dimanche.",
      "Une table |rond|ronde| pour la cuisine.",
      "La chambre est |prêt|prête|.",
      "Les rues sont |désert|désertes| ce matin.",
      "Ces chaises sont |cassé|cassées|.",
      "Tu |cherche|cherches| tes lunettes ?",
      "Nous |veut|voulons| louer une chambre.",
      "Les oiseaux |chante|chantent| dans le jardin."
    },{
      "Je vais |voire|voir| un film.",
      "Le solde de mon |conte|compte| bancaire.",
      "Un grand |chant|champ| de blé.",
      "Le navire quitte le |porc|port|.",
      "Un bol de |laid|lait| chaud.",
      "Une |cane|canne| à pêche.",
      "Il me serre la |maint|main|.",
      "Un |dessein|dessin| au crayon.",
      "La |sale|salle| de spectacle est pleine.",
      "Il dort dans son |lis|lit|."
    },{
      "On devrait |reçevoir|recevoir| le colis lundi.",
      "Fais |atention|attention| au virage.",
      "Une tablette de |chocola|chocolat| noir.",
      "J’écoute de la |muzique|musique| en voiture.",
      "Il y a une autre |fasson|façon| de faire.",
      "Nous partons en |vacanses|vacances|.",
      "La prochaine sortie sur cette |otoroute|autoroute|.",
      "Un livre de la |bibliotèque|bibliothèque| municipale.",
      "Une |prommenade|promenade| en montagne.",
      "Un instant de |silance|silence|."
    }
  };
  private static final String[][] NEW_MEDICAL={
    {
      "Une séance de |reeducation|rééducation| prévue.",
      "Le compte rendu décrit la |vesicule|vésicule| biliaire.",
      "Le |regime|régime| alimentaire habituel.",
      "Une maladie |hereditaire|héréditaire| est mentionnée.",
      "Le test de |depistage|dépistage| est daté.",
      "Un rendez-vous de |controle|contrôle| est fixé.",
      "Une lésion du |menisque|ménisque| interne.",
      "Le compte rendu de cette |operation|opération|.",
      "Une consultation de |specialite|spécialité| à prévoir.",
      "Son |etat|état| général reste inchangé."
    },{
      "Un |veritge|vertige| au lever.",
      "Une |asthéine|asthénie| récente.",
      "Aucune gêne au |reps|repos|.",
      "La |respiraion|respiration| est régulière.",
      "Le |pannsement|pansement| est propre.",
      "Une |ausculttation|auscultation| de contrôle.",
      "Un |chirurgieb|chirurgien| de garde.",
      "La |saturatipn|saturation| est renseignée.",
      "Un |allergènee|allergène| identifié.",
      "Le service de |réanimtaion|réanimation|."
    },{
      "Des |crampe|crampes| nocturnes.",
      "Quelques |vomissement|vomissements| ce matin.",
      "Les |pupille|pupilles| sont symétriques.",
      "Une paroi |épais|épaisse| à gauche.",
      "Une masse |suspect|suspecte| est décrite.",
      "Des lésions |bilatéral|bilatérales|.",
      "Les mains sont |froid|froides|.",
      "Elle |ressentent|ressent| une douleur au repos.",
      "Les examens |confirme|confirment| ce diagnostic.",
      "Vous |dort|dormez| bien la nuit ?"
    },{
      "Une douleur au |do|dos| après la chute.",
      "Un saignement de |né|nez| ce matin.",
      "La patiente a perdu la |vu|vue|.",
      "Le |tant|temps| de saignement est noté.",
      "Deux |poings|points| de suture.",
      "Une toux |grâce|grasse| le matin.",
      "Le bilan |et|est| rassurant.",
      "La patiente |peu|peut| se lever seule.",
      "La |datte|date| du dernier examen.",
      "Une plaie du |palet|palais| est décrite."
    },{
      "Une |arytmie|arythmie| connue.",
      "Une |apendicite|appendicite| ancienne.",
      "Une |artrose|arthrose| du genou.",
      "Un épisode de |sistite|cystite|.",
      "Une |rinofaryngite|rhinopharyngite| récente.",
      "Une |tandinite|tendinite| du poignet.",
      "Le taux de |ferritinne|ferritine| est indiqué.",
      "Une crise de |migrène|migraine| hier.",
      "Aucune |sécelle|séquelle| décrite.",
      "Le nom du traitement |antibiotik|antibiotique|."
    }
  };
  private static final class Score {
    int total,first,withinThree,empty;
    void add(int rank){
      total++;
      if(rank==1)first++;
      if(rank>0)withinThree++;
      if(rank<0)empty++;
    }
    String summary(){
      return "n="+total+",top1="+first+",top3="+withinThree+",absent="+(total-withinThree)+",empty="+empty;
    }
  }
  private static String nfc(String s){
    return Normalizer.normalize(s,Normalizer.Form.NFC);
  }
  // -1 means no suggestion, 0 a list without the target, 1..3 the target's rank.
  private static int rank(String[] choices,String raw,String target,WordRules rules){
    if(choices==null||choices.length>3)throw new AssertionError("Taille du bandeau sur "+raw);
    if(choices.length==0)return -1;
    int match=0;
    Set<String> seen=new HashSet<>();
    seen.add(nfc(raw));
    for(int i=0;i<choices.length;i++){
      String shown=choices[i];
      if(shown==null||shown.trim().isEmpty()||!seen.add(nfc(shown))||rules.blocked(shown))
        throw new AssertionError("Choix invalide sur "+raw+" "+Arrays.toString(choices));
      if(nfc(shown).equals(target))match=i+1;
    }
    return match;
  }
  private static void domain(Context c,WordRules rules,Bundle out,String name,String[][] rows,int each){
    String key="retap_"+name;
    int n=GROUPS.length*each;
    long[] samples=new long[n];
    long sum=0;
    Score all=new Score(),baseline=new Score();
    Set<String> seen=new HashSet<>();
    StringBuilder errors=new StringBuilder();
    for(int i=0;i<GROUPS.length;i++){
      if(rows[i].length!=each)throw new AssertionError(key+" "+GROUPS[i]);
      Score category=new Score();
      StringBuilder misses=new StringBuilder();
      for(String row:rows[i]){
        String[] parts=row.split("\\|",-1);
        if(parts.length!=4)throw new AssertionError(row);
        String left=parts[0],raw=parts[1],target=parts[2],right=parts[3];
        if(!left.endsWith(" ")||right.isEmpty()||!raw.matches("\\p{L}+")||!target.matches("\\p{L}+")||
            raw.equals(target)||!seen.add(target))throw new AssertionError("Exemple invalide "+row);
        long start=System.nanoTime();
        String[] list=RetapCandidates.suggest(c,left,raw,right,NONE,"",rules,true,true);
        long ns=System.nanoTime()-start;
        samples[all.total]=ns;sum+=ns;
        int found=rank(list,raw,target,rules);
        all.add(found);category.add(found);
        if(found!=1){
          String item=raw+"→"+target+" ("+(list.length==0?"∅":String.join("/",list))+")";
          // Keep the first miss per category in a short log line; emit the full
          // list of missed targets separately so failures can be audited.
          if(category.total-category.first==1&&errors.length()+item.length()<500)
            errors.append(errors.length()>0?" · ":"").append(item);
          if(found<=0)misses.append(misses.length()>0?" ":"").append(raw).append('→').append(target);
        }
        String[] none=RetapCandidates.suggest(c,"",raw,"",NONE,"",rules,true,true);
        baseline.add(rank(none,raw,target,rules));
      }
      out.putString(key+"_"+GROUPS[i],category.summary());
      out.putString(key+"_"+GROUPS[i]+"_absents",misses.toString());
    }
    Arrays.sort(samples);
    out.putString(key,all.summary());
    out.putString(key+"_sans",baseline.summary());
    out.putString(key+"_ms",String.format(Locale.ROOT,"p50=%.3f,p95=%.3f,max=%.3f,avg=%.3f",
        samples[n/2-1]/1e6,samples[(n*95+99)/100-1]/1e6,samples[n-1]/1e6,sum/(1e6*n)));
    out.putString(key+"_erreurs",errors.toString());
  }
  static void run(Instrumentation test,Bundle out)throws Exception{
    Context c=test.getTargetContext();
    if(!"org.diclair.ime.verification".equals(c.getPackageName()))return;
    if(Looper.myLooper()==Looper.getMainLooper())throw new AssertionError("Évaluation sur le thread UI");
    WordRules rules=WordRules.get(c);
    // Exclude one-time model initialisation from warmed candidate generation times.
    RetapCandidates.suggest(c,"Je dis ","bonjor"," à tous.",NONE,"",rules,true,true);
    RetapCandidates.suggest(c,"Un ","hopital"," public.",NONE,"",rules,true,true);
    domain(c,rules,out,"courant",COMMON,EACH);
    domain(c,rules,out,"medical",MEDICAL,EACH);
    domain(c,rules,out,"courant_neuf",NEW_COMMON,10);
    domain(c,rules,out,"medical_neuf",NEW_MEDICAL,10);
    out.putString("retap_bench","PASS");
  }
}
