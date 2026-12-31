package org.diclair.ime;

import java.util.*;

/** Closed inflection tables. Do not generate words by guessing the ending of user input. */
final class GrammarLexicon {
  private GrammarLexicon(){}
  record Noun(boolean feminine,boolean plural,String singular,String many){}
  record Adj(String ms,String fs,String mp,String fp){
    String form(boolean feminine,boolean plural){return feminine?(plural?fp:fs):(plural?mp:ms);}
    boolean exclusivelyFeminine(String word){return !word.equals(ms)&&!word.equals(mp);}
  }
  static final Map<String,Noun> nouns=new HashMap<>();
  static final Map<String,Adj> adjectives=new HashMap<>();
  static final Map<String,List<String[]>> verbs=new HashMap<>();
  static final Set<String> infinitives=new HashSet<>();
  private static String plural(String s){
    return s.endsWith("s")||s.endsWith("x")||s.endsWith("z")?s:
      s.endsWith("eau")||s.endsWith("eu")&&!s.equals("bleu")&&!s.equals("pneu")?s+"x":s+"s";
  }
  private static void noun(boolean f,String list){
    for(String token:list.trim().split("\\s+")){
      String[] parts=token.split("/");
      String s=parts[0],p=parts.length==2?parts[1]:plural(s);
      nouns.put(s,new Noun(f,false,s,p));
      if(!p.equals(s))nouns.put(p,new Noun(f,true,s,p));
    }
  }
  private static void adj(String list){
    for(String token:list.trim().split("\\s+")){
      String[] t=token.split("/");
      String m=t[0],f=t.length>1?t[1]:m.endsWith("e")?m:m+"e";
      String mp=t.length>2?t[2]:m.endsWith("al")&&!m.equals("banal")&&!m.equals("fatal")?m.substring(0,m.length()-2)+"aux":plural(m);
      Adj a=new Adj(m,f,mp,plural(f));
      for(String w:new String[]{m,f,mp,a.fp})adjectives.put(w,a);
    }
  }
  // 1s, 2s, 3s, 1p, 2p, 3p. Homographs may belong to more than one tense.
  private static void forms(String... row){
    for(String s:new HashSet<>(Arrays.asList(row)))verbs.computeIfAbsent(s,k->new ArrayList<>()).add(row);
  }
  private static void tenses(String base,String future){
    forms(base+"ais",base+"ais",base+"ait",base+"ions",base+"iez",base+"aient");
    forms(future+"ai",future+"as",future+"a",future+"ons",future+"ez",future+"ont");
    forms(future+"ais",future+"ais",future+"ait",future+"ions",future+"iez",future+"aient");
  }
  private static void regular(String list){
    for(String inf:list.trim().split("\\s+")){
      infinitives.add(inf);
      String r=inf.substring(0,inf.length()-2);
      if(inf.endsWith("ir")){
        forms(r+"is",r+"is",r+"it",r+"issons",r+"issez",r+"issent");
        tenses(r+"iss",inf);
        adj(r+"i");
      }else{
        String o=r.endsWith("g")?r+"e":r.endsWith("c")?r.substring(0,r.length()-1)+"ç":r;
        forms(r+"e",r+"es",r+"e",o+"ons",r+"ez",r+"ent");
        if(o.equals(r))tenses(r,inf);
        else forms(o+"ais",o+"ais",o+"ait",r+"ions",r+"iez",o+"aient");
        adj(r+"é");
      }
    }
  }
  private static void irregular(String list){
    for(String line:list.trim().split("\\R")){
      String[] t=line.trim().split(" ");
      if(t.length!=10)throw new IllegalArgumentException(line);
      infinitives.add(t[0]);
      forms(Arrays.copyOfRange(t,1,7));
      tenses(t[7],t[8]);
      if(!t[9].equals("-")){adj(t[9]);}
    }
  }
  static {
    noun(false,"""
        genou/genoux caillou/cailloux chou/choux bijou/bijoux trou mois délai mètre masque quart cœur village
        week-end paquet verre panier morceau cahier stylo rendez-vous lit arbre mur mot livre sac départ parent
        voisin garçon patient malade homme enfant bébé nourrisson adolescent adulte sujet résident usager père frère
        fils mari cousin oncle grand-père monsieur/messieurs médecin docteur chirurgien interne infirmier soignant
        praticien spécialiste kinésithérapeute pharmacien dentiste vétérinaire pédiatre cardiologue radiologue
        urgentiste professionnel personnel collègue ami copain professeur enseignant élève étudiant client visiteur
        invité participant directeur chef responsable employé membre jour an matin midi soir lundi mardi mercredi
        jeudi vendredi samedi dimanche moment temps instant début été hiver printemps automne message mail courriel
        document dossier fichier appel téléphone numéro courrier texte papier journal/journaux article rapport
        compte rendu projet travail/travaux bureau programme plan problème outil détail résultat exemple exercice
        test contrôle examen contrat produit tarif prix achat cadeau colis objet billet ticket voyage trajet retour
        retard arrêt train avion vélo bateau véhicule bus camion métro taxi chemin quartier jardin parc marché
        magasin bâtiment appartement logement étage escalier salon meuble tableau toit balcon restaurant repas
        déjeuner dîner gâteau fruit légume plat café animal/animaux chien chat oiseau cheval/chevaux jouet jeu film
        spectacle concert sport ballon match cours écran appareil ordinateur portable changement choix moyen droit
        service centre lieu endroit pays groupe monde événement effort objectif contact besoin conseil souhait
        renseignement avis échange formulaire accès lot échantillon stock aliment liquide paiement site abonné lien
        réseau logiciel code clavier signal/signaux œil/yeux oeil/yeux bras doigt pied coude poignet muscle nerf
        tendon os poumon rein coeur foie estomac intestin organe tissu vaisseau sang rythme pouls souffle bruit
        signe symptôme trouble antécédent médicament traitement soin comprimé dispositif vaccin effet bilan
        paramètre syndrome diagnostic risque facteur taux seuil score cas épisode malaise accident choc traumatisme
        saignement vomissement vertige déficit décès prélèvement scanner cliché enregistrement tracé dépistage
        dosage suivi entretien certificat pansement drain cathéter implant protocole geste acte massage mouvement
        séjour transport transfert hôpital/hôpitaux abcès œdème oedème ulcère calcul kyste polype nodule ganglion
        virus germe microbe antibiotique allergène marqueur cancer infarctus diabète sommeil appétit poids pic
        volume stade type caractère critère œsophage sein pouce crâne ventre cou dos nez côté talon segment lobe
        poil ongle antalgique anticoagulant antihypertenseur complément cardiogramme remède canal/canaux bouton
        réflexe tube gant accord artisan associé atelier auteur bac bagage bain cabinet candidat commerce conseiller
        contenant coup coût crédit déplacement développement éclair emploi équipement festival feu fond
        fonctionnement habitant horaire immeuble incident jugement kilomètre laboratoire lac lecteur loisir métier
        modèle niveau nombre nom ordre partenaire point portrait poste rôle siège système terrain utilisateur
        voyageur échec degré épuisement compte-rendu rayon globule porteur blessé relief orteil cil mal/maux
        """);
    noun(true,"""
        patiente femme personne fille adolescente résidente mère sœur soeur épouse voisine cousine tante grand-mère
        dame amie invitée étudiante employée cliente participante équipe infirmière soignante praticienne
        spécialiste pharmacienne chirurgienne enseignante famille population foule classe direction société
        entreprise association école chose idée solution question réponse erreur faute phrase lettre adresse
        information nouvelle histoire raison occasion chance surprise demande règle possibilité réunion heure minute
        seconde année journée matinée soirée nuit semaine saison fois date période place pause fin fête sortie
        visite arrivée entrée absence présence maison ville rue route voiture gare station salle cuisine chambre
        pièce table chaise fenêtre porte photo image couleur fleur robe chaussure affaire clé clef boîte valise
        commande course pomme banane bouteille eau boisson tasse assiette portion carte facture vidéo musique
        chanson activité randonnée promenade plage montagne difficulté cause condition conséquence situation
        décision intervention étape tentative liste note page proposition modification application donnée version
        recherche conversation aide tâche ordonnance procédure mesure durée valeur dépense démarche consultation
        analyse discussion observation urgence habitude douleur gêne fatigue fièvre toux plaie cicatrice fracture
        blessure lésion brûlure infection inflammation maladie pathologie affection allergie intolérance crise chute
        nausée céphalée migraine palpitation sensation perte anomalie complication réaction récidive aggravation
        amélioration évolution apparition disparition tension pression fréquence température saturation glycémie
        respiration fonction conscience mobilité vision audition déglutition marche force sensibilité faiblesse main
        jambe hanche épaule cheville cuisse tête peau artère veine dent oreille gorge articulation côte vertèbre
        racine cellule tumeur masse radiographie radio échographie échocardiographie imagerie prise prescription
        posologie dose gélule injection perfusion opération chirurgie hospitalisation séance admission surveillance
        évaluation médication scintigraphie biopsie exploration ponction auscultation constante indication
        contre-indication recommandation précaution métastase souche bactérie contamination dégradation forme
        séquelle insuffisance hypertension anémie dyspnée hémorragie diarrhée selle plaquette molécule substance
        vitamine unité pilule ampoule seringue compresse administration rééducation vaccination clinique structure
        crampe augmentation diminution symptomatologie convulsion tache invitation action annonce armoire attention
        baisse banque branche campagne catégorie communication compagnie conférence consigne construction différence
        distance écriture église étude expérience fillette formation impression installation ligne livraison machine
        offre organisation ouverture paire parole partie pratique préparation rencontre utilisation vacance voie
        zone atteinte biologie capacité culture démangeaison détection efficacité élévation éruption fixation
        grossesse latéralité naissance pneumonie réévaluation thérapie tolérance ventilation victime panique
        """);
    adj("""
        neuf/neuve constant continu discret/discrète doux/douce épais bref/brève roux/rousse net/nette cher/chère
        seul bas/basse normal profond postérieur infecté conservé fatigué prudent correct immédiat croissant facile
        récent grand bon/bonne sévère observé stabilisé satisfaisant urgent douloureux/douloureuse mobile compatible
        persistant rassurant musculaire chronique cardiaque récurrent modéré quotidien/quotidienne intense violent
        régulier/régulière important élevé anormal faible rapide aigu/aiguë localisé amélioré complet/complète
        déclaré réduit réalisé conseillé chaud froid petit nombreux/nombreuse joli heureux/heureuse mauvais
        surpris/surprise ravi ami sportif/sportive gentil/gentille principal simple difficile possible impossible
        nécessaire utile agréable lent vrai faux/fausse nouveau/nouvelle/nouveaux ancien/ancienne beau/belle/beaux
        vieux/vieille meilleur premier/première dernier/dernière prochain autre même différent excellent jeune fort
        léger/légère lourd haut long/longue court large plein vide prêt content triste sûr clair propre sale vert
        noir bleu rouge jaune blanc/blanche gris rose gros/grosse moyen/moyenne frais/fraîche ouvert fermé efficace
        fiable précis/précise courant présent absent disponible libre malade inquiet/inquiète occupé calme certain
        parfait intéressant pratique gratuit obligatoire professionnel/professionnelle personnel/personnelle
        positif/positive négatif/négative actif/active grave diffus/diffuse fréquent irrégulier/irrégulière stable
        instable augmenté superficiel/superficielle médical clinique biologique chirurgical abdominal thoracique
        pulmonaire rénal hépatique digestif/digestive neurologique respiratoire cutané articulaire osseux/osseuse
        urinaire infectieux/infectieuse inflammatoire allergique artériel/artérielle veineux/veineuse sanguin
        vasculaire droit gauche bilatéral unilatéral inférieur supérieur local général habituel/habituelle brutal
        soudain pathologique bénin/bénigne malin/maligne visible sensible symptomatique asymptomatique conscient
        inconscient orienté autonome confus anxieux/anxieuse complémentaire adapté incompatible favorable
        défavorable récidivant inquiétant gênant évolutif/évolutive évident indispensable précoce tardif/tardive
        suspect/suspecte sec/sèche intermittent isolé multiple inhabituel/inhabituelle prévisible indésirable
        indolore final postopératoire initial essentiel/essentielle ambulatoire oral intraveineux/intraveineuse
        percutané antérieur vital lombaire dorsal atteint perdu guéri arrêté venu sorti parti arrivé allé resté né
        décédé monté descendu passé rentré tombé revenu retourné entré apparu disparu devenu pris/prise mis/mise
        admis/admise transmis/transmise compris/comprise prescrit fait rendu prévu vu reçu lu découvert couvert
        impatient confortable ensoleillé fleuri spacieux/spacieuse fidèle silencieux/silencieuse sage brillant
        joyeux/joyeuse poli souriant tranquille dur attendu entier/entière brun sympathique délicieux/délicieuse
        public/publique célèbre immense proche généreux/généreuse patient inconnu exceptionnel/exceptionnelle
        intelligent déçu satisfait préparé fini désolé motivé amusant assis/assise couché habillé réservé mouillé
        sérieux/sérieuse égal spécial national familial international physique attentionné bactérien/bactérienne
        aérien/aérienne suppuré cérébral latéral classique critique marqué connu mobilisé temporaire périphérique
        réversible buccal facial cervical vertical horizontal diffusé gynécologique subit transféré hospitalisé
        examiné refermé confié administré détecté confirmé informé rétabli vacciné traité documenté aggravé modifié
        déshydraté endormi transporté
        """);
    regular("""
        fonctionner bouger pleurer constater aider remercier distribuer informer aimer arriver parler écouter
        regarder terminer chercher penser trouver travailler demander rester donner montrer porter jouer marcher
        voyager manger contacter consulter soigner présenter examiner habiter rouler entrer rentrer expliquer
        quitter fermer passer commencer préparer accompagner décider oublier retourner tomber apporter utiliser
        accepter continuer discuter rencontrer raconter remarquer viser partager retrouver compter changer gagner
        livrer inviter réserver débuter exister annoncer durer sembler ressembler coûter proposer placer chanter
        avancer garder laisser manquer monter cuisiner souhaiter tester surveiller tourner poser créer causer
        téléphoner étudier noter observer réaliser programmer confirmer ausculter souffler respirer tousser saigner
        hospitaliser orienter installer vacciner augmenter mesurer contrôler vérifier administrer traiter signaler
        évaluer indiquer rapporter recommander améliorer diminuer persister entraîner évoluer pratiquer supporter
        provoquer aggraver suspecter effectuer conseiller autoriser diagnostiquer refuser afficher analyser
        justifier détecter arrêter organiser soulager alerter stabiliser cicatriser rechercher baisser remplacer
        adresser réexaminer adapter rassurer signer exposer planifier retirer éviter infecter sevrer comparer
        apparenter préconiser conserver choisir finir réussir agir grandir remplir guérir vomir réfléchir réagir
        réunir nourrir grossir établir ralentir fournir définir rétablir répartir subir refermer imaginer sauter
        danser participer apprécier enregistrer visiter valider récidiver déterminer motiver estimer dispenser
        identifier appliquer évoquer injecter éliminer vieillir avertir obéir applaudir jaunir bâtir
        """);
    irregular("""
        révéler révèle révèles révèle révélons révélez révèlent révél révéler révélé
        plaire plais plais plaît plaisons plaisez plaisent plais plair plu
        sourire souris souris sourit sourions souriez sourient souri sourir souri
        vendre vends vends vend vendons vendez vendent vend vendr vendu
        descendre descends descends descend descendons descendez descendent descend descendr descendu
        servir sers sers sert servons servez servent serv servir servi
        plaindre plains plains plaint plaignons plaignez plaignent plaign plaindr plaint
        conduire conduis conduis conduit conduisons conduisez conduisent conduis conduir conduit
        produire produis produis produit produisons produisez produisent produis produir produit
        réduire réduis réduis réduit réduisons réduisez réduisent réduis réduir réduit
        craindre crains crains craint craignons craignez craignent craign craindr craint
        atteindre atteins atteins atteint atteignons atteignez atteignent atteign atteindr atteint
        permettre permets permets permet permettons permettez permettent permett permettr permis/permise
        obtenir obtiens obtiens obtient obtenons obtenez obtiennent obten obtiendr obtenu
        maintenir maintiens maintiens maintient maintenons maintenez maintiennent mainten maintiendr maintenu
        prévoir prévois prévois prévoit prévoyons prévoyez prévoient prévoy prévoir prévu
        convaincre convaincs convaincs convainc convainquons convainquez convainquent convainqu convaincr convaincu
        être suis es est sommes êtes sont ét ser -
        avoir ai as a avons avez ont av aur eu
        aller vais vas va allons allez vont all ir allé
        faire fais fais fait faisons faites font fais fer fait
        venir viens viens vient venons venez viennent ven viendr venu
        revenir reviens reviens revient revenons revenez reviennent reven reviendr revenu
        devenir deviens deviens devient devenons devenez deviennent deven deviendr devenu
        prendre prends prends prend prenons prenez prennent pren prendr pris/prise
        comprendre comprends comprends comprend comprenons comprenez comprennent compren comprendr compris/comprise
        apprendre apprends apprends apprend apprenons apprenez apprennent appren apprendr appris/apprise
        reprendre reprends reprends reprend reprenons reprenez reprennent repren reprendr repris/reprise
        voir vois vois voit voyons voyez voient voy verr vu
        savoir sais sais sait savons savez savent sav saur su
        pouvoir peux peux peut pouvons pouvez peuvent pouv pourr -
        devoir dois dois doit devons devez doivent dev devr dû/due/dus
        vouloir veux veux veut voulons voulez veulent voul voudr voulu
        dire dis dis dit disons dites disent dis dir dit
        écrire écris écris écrit écrivons écrivez écrivent écriv écrir écrit
        décrire décris décris décrit décrivons décrivez décrivent décriv décrir décrit
        prescrire prescris prescris prescrit prescrivons prescrivez prescrivent prescriv prescrir prescrit
        lire lis lis lit lisons lisez lisent lis lir lu
        mettre mets mets met mettons mettez mettent mett mettr mis/mise
        transmettre transmets transmets transmet transmettons transmettez transmettent transmett transmettr transmis/transmise
        tenir tiens tiens tient tenons tenez tiennent ten tiendr tenu
        contenir contiens contiens contient contenons contenez contiennent conten contiendr contenu
        attendre attends attends attend attendons attendez attendent attend attendr attendu
        rendre rends rends rend rendons rendez rendent rend rendr rendu
        entendre entends entends entend entendons entendez entendent entend entendr entendu
        répondre réponds réponds répond répondons répondez répondent répond répondr répondu
        perdre perds perds perd perdons perdez perdent perd perdr perdu
        partir pars pars part partons partez partent part partir parti
        sortir sors sors sort sortons sortez sortent sort sortir sorti
        dormir dors dors dort dormons dormez dorment dorm dormir dormi
        sentir sens sens sent sentons sentez sentent sent sentir senti
        ressentir ressens ressens ressent ressentons ressentez ressentent ressent ressentir ressenti
        vivre vis vis vit vivons vivez vivent viv vivr vécu
        boire bois bois boit buvons buvez boivent buv boir bu
        courir cours cours court courons courez courent cour courr couru
        recevoir reçois reçois reçoit recevons recevez reçoivent recev recevr reçu
        croire crois crois croit croyons croyez croient croy croir cru
        suivre suis suis suit suivons suivez suivent suiv suivr suivi
        souffrir souffre souffres souffre souffrons souffrez souffrent souffr souffrir souffert
        ouvrir ouvre ouvres ouvre ouvrons ouvrez ouvrent ouvr ouvrir ouvert
        prévenir préviens préviens prévient prévenons prévenez préviennent préven préviendr prévenu
        connaître connais connais connaît connaissons connaissez connaissent connaiss connaîtr connu
        apparaître apparais apparais apparaît apparaissons apparaissez apparaissent apparaiss apparaîtr apparu
        disparaître disparais disparais disparaît disparaissons disparaissez disparaissent disparaiss disparaîtr disparu
        appeler appelle appelles appelle appelons appelez appellent appel appeller appelé
        rappeler rappelle rappelles rappelle rappelons rappelez rappellent rappel rappeller rappelé
        envoyer envoie envoies envoie envoyons envoyez envoient envoy enverr envoyé
        acheter achète achètes achète achetons achetez achètent achet achèter acheté
        prélever prélève prélèves prélève prélevons prélevez prélèvent prélev prélèver prélevé
        renouveler renouvelle renouvelles renouvelle renouvelons renouvelez renouvellent renouvel renouveller renouvelé
        lever lève lèves lève levons levez lèvent lev lèver levé
        préférer préfère préfères préfère préférons préférez préfèrent préfér préférer préféré
        répéter répète répètes répète répétons répétez répètent répét répéter répété
        transférer transfère transfères transfère transférons transférez transfèrent transfér transférer transféré
        opérer opère opères opère opérons opérez opèrent opér opérer opéré
        nécessiter nécessite nécessites nécessite nécessitons nécessitez nécessitent nécessit nécessiter nécessité
        tolérer tolère tolères tolère tolérons tolérez tolèrent tolér tolérer toléré
        """);
  }
}
