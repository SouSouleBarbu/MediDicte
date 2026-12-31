package org.diclair.ime;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Forward prefix-free completions. No Android dependency, no editor access or retained user input. */
final class NextWords {
  private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{M}]+(?:[-'][\\p{L}\\p{M}]+)*");
  private static final Pattern MARKS=Pattern.compile("\\p{M}+");
  private static final String[] NONE=new String[0];
  private final String table;
  private final int[] rows;
  NextWords(){table="";rows=new int[0];}

  // Sorted by the context, before the tab. One immutable String plus packed row offsets.
  NextWords(InputStream in)throws IOException{
    ByteArrayOutputStream data=new ByteArrayOutputStream(600000);
    byte[] buf=new byte[16384];
    for(int n;(n=in.read(buf))>=0;){
      if(data.size()+n>1500000)throw new IOException("Table trop volumineuse");
      data.write(buf,0,n);
    }
    table=data.toString(StandardCharsets.UTF_8.name());
    int[] offsets=new int[8192];
    int count=0;
    for(int pos=0;pos<table.length();){
      int end=table.indexOf('\n',pos),tab=table.indexOf('\t',pos);
      if(end<0)end=table.length();
      if(tab<=pos||tab+1>=end||tab-pos>128||end-pos>600)throw new IOException("Ligne invalide");
      if(count>0&&compare(offsets[count-1],table.substring(pos,tab))>=0)
        throw new IOException("Table non triée");
      if(count==offsets.length)offsets=Arrays.copyOf(offsets,2*count);
      offsets[count++]=pos;
      pos=end+1;
    }
    rows=Arrays.copyOf(offsets,count);
  }
  private int compare(int start,String key){
    int i=0;
    while(i<key.length()){
      char c=table.charAt(start+i);
      if(c=='\t')return -1;
      int diff=c-key.charAt(i++);
      if(diff!=0)return diff;
    }
    return table.charAt(start+i)=='\t'?0:1;
  }
  private String lookup(String key){
    int lo=0,hi=rows.length-1;
    while(lo<=hi){
      int i=(lo+hi)>>>1,p=rows[i],c=compare(p,key);
      if(c<0)lo=i+1;
      else if(c>0)hi=i-1;
      else {
        int end=table.indexOf('\n',p);
        return table.substring(p+key.length()+1,end<0?table.length():end).trim();
      }
    }
    return null;
  }

  private static String lower(String s){
    return Normalizer.normalize(s.toLowerCase(Locale.FRENCH).replace('’','\''),Normalizer.Form.NFC);
  }
  private static boolean valid(String word){
    return !word.isEmpty()&&word.length()<=60&&Character.isLetter(word.codePointAt(0))&&WORD.matcher(word).matches();
  }
  private static String fold(String s){
    String n=lower(s).replace("œ","oe").replace("æ","ae");
    return MARKS.matcher(Normalizer.normalize(n,Normalizer.Form.NFD)).replaceAll("");
  }
  private static boolean blank(char c){return c=='\t'||Character.isSpaceChar(c)&&c!='\u2028'&&c!='\u2029';}
  private static boolean separator(char c){return blank(c)||c=='\n'||c=='\r'||c=='\u2028'||c=='\u2029';}
  /** Last one or two consecutive words. Don't derive tokens from addresses, codes or other fields. */
  static String context(String left){
    if(left==null||left.isEmpty())return "";
    int end=left.length();
    String key="";
    int lower=Math.max(0,end-140);
    for(int count=0;count<2;count++){
      while(end>lower&&blank(left.charAt(end-1)))end--;
      int pos=end;
      while(pos>lower&&!separator(left.charAt(pos-1)))pos--;
      if(end==pos||pos==lower&&lower>0||end-pos>62)break;
      int start=pos;
      while(start<end&&"«“\"([".indexOf(left.charAt(start))>=0)start++;
      String word=lower(left.substring(start,end));
      if(!valid(word))break;
      key=key.isEmpty()?word:word+" "+key;
      if(start>pos)break;
      end=pos;
    }
    return key;
  }

  String[] predict(String left){return predict(left,"",Collections.emptyList());}
  String[] predict(String left,String prefix,List<String> favorites){
    String key=context(left);
    if(key.isEmpty()||prefix==null||prefix.length()>60||!prefix.isEmpty()&&!valid(lower(prefix)))return NONE;
    String filter=fold(prefix);
    Set<String> selected=new LinkedHashSet<>(4);
    if(favorites!=null){
      int n=0;
      for(String word:favorites){
        if(++n>32||selected.size()==3)break;
        if(word!=null&&word.length()<=60)add(selected,filter,lower(word));
      }
    }
    String last=key.substring(key.indexOf(' ')+1);
    // Handwritten conversational patterns take priority over medical exam language.
    if(!key.equals(last)){
      addRow(selected,filter,COMMON.get(key));
      if(selected.size()<3)addRow(selected,filter,lookup(key));
    }
    addRow(selected,filter,COMMON.get(last));
    if(selected.size()<3)addRow(selected,filter,lookup(last));
    int apostrophe=last.indexOf('\'');
    if(apostrophe>=0&&selected.size()<3){
      String stem=last.substring(apostrophe+1);
      addRow(selected,filter,COMMON.get(stem));
      if(selected.size()<3)addRow(selected,filter,lookup(stem));
    }
    return selected.toArray(new String[0]);
  }
  private static void addRow(Set<String> out,String prefix,String words){
    if(words==null||out.size()>=3)return;
    for(String word:words.split(" ")){
      add(out,prefix,word);
      if(out.size()==3)break;
    }
  }
  private static void add(Set<String> out,String prefix,String word){
    if(valid(word)&&(prefix.isEmpty()||fold(word).startsWith(prefix)))out.add(word.replace('\'','’'));
  }
  private static Map<String,String> phrases(String source){
    Map<String,String> out=new HashMap<>();
    for(String line:source.split("\n")){
      int i=line.indexOf(':');
      if(i<1||out.put(line.substring(0,i),line.substring(i+1))!=null)
        throw new IllegalStateException("Règle de prédiction invalide");
    }
    return out;
  }

  // Original short continuations, including one-letter words absent from the swipe lexicon.
  private static final Map<String,String> COMMON=phrases("""
je:vais suis peux te vous veux ne pense me dois serai reviens viens reste voudrais souhaite pars
je suis:en à désolé là déjà avec disponible bien très arrivé allé au absent actuellement heureux malade fatigué fatiguée intéressé rentré
je serai:là disponible à en chez de au avec
je serais:disponible ravi à là en
je vais:à te vous bien en le faire voir au chez aller essayer passer bientôt être déjà après
je peux:te vous le venir passer faire aussi être
je ne:sais peux suis vais veux pourrai
je te:remercie tiens laisse dis rappelle confirme propose souhaite fais réponds répondrai
je vous:remercie prie confirme souhaite adresse propose envoie contacte
je me:demande suis permets sens souviens
je dois:aller partir faire être prendre
je veux:bien dire juste te vous
je pense:que à avoir pouvoir
je viens:de à pour chez
je reste:à disponible chez en
je rentre:à chez demain vers
je pars:à en demain dans pour
je reviens:vers à dans demain
je passe:te chez à demain
je travaille:à en demain sur
je voudrais:un une savoir vous
je souhaitais:vous savoir te préciser
j'ai:bien déjà été un une fait reçu besoin pris eu aussi prévu répondu arrêté commencé
j'ai bien:reçu compris noté vu
j'ai une:question réunion idée
j'ai un:rendez-vous problème peu
j'étais:à en chez déjà très fatigué fatiguée
j'en:ai suis parle
j'espère:que avoir pouvoir
j'aimerais:savoir vous te bien
j'attends:ton votre de le
j'arrive:à dans bientôt chez vers
tu:es as peux veux vas me sais viens seras
tu es:où à en là déjà bien disponible fatigué désolé arrivé allé très
tu as:bien reçu une un déjà été eu vu
tu veux:que bien venir le
tu peux:me venir passer le être
tu vas:bien à où faire
tu me:dis tiens manques
tu sais:si où que quand
tu seras:là à disponible
il:a est faut y se ne va s'agit existe
elle:a est va se ne sera peut
on:a se peut est va fait y
il a:été un une déjà bien eu fait pris présenté évolué décidé
elle a:été une un déjà bien eu fait pris présenté évolué décidé
on a:bien un une été déjà prévu reçu commencé
il y:a avait aura aurait
y a:un une des aussi plus peu
il est:en à très déjà possible temps là fatigué intéressé désolé traité opéré prévu
elle est:en à très déjà bien là fatiguée intéressée désolée traitée opérée prévue
on est:à en bien déjà là très
il faut:que faire le une un prévoir
il s'agit:de d'un d'une
il se:passe plaint trouve
elle se:plaint trouve sent
il va:bien à être
elle va:bien à être
on se:voit retrouve tient rappelle parle
on peut:se faire aussi en voir
on va:se faire voir à en être
nous:avons sommes vous allons pouvons nous
nous sommes:à en bien déjà très disponibles arrivés désolés
nous avons:bien reçu un une été déjà
nous vous:remercions proposons confirmons souhaitons
vous:avez êtes pouvez souhaitez voulez me
vous avez:été bien reçu un une besoin déjà
vous êtes:à en bien disponible déjà
vous pouvez:me nous également prendre
vous souhaite:une un de
vous remercie:pour de par
ils:sont ont se vont peuvent
elles:sont ont se vont peuvent
ils ont:été un une déjà fait
elles ont:été une un déjà fait
suis:à en là très déjà désolé
es:à en où là
est:à en un une très déjà bien aussi disponible
sont:en à des très déjà
a:été un une déjà bien fait eu
as:bien été un une déjà reçu
avez:bien été un une déjà reçu
avons:bien été un une déjà
ont:été un une déjà bien
ai:bien été un une déjà
été:fait faite pris réalisée hospitalisé envoyé
va:bien être à se
vais:à en te vous
peux:tu me te vous
peut:être se aussi
pouvez:vous me nous
ne:sais pas peux suis
pas:de à le encore très pour plus du un une
pas de:problème souci nouvelles
pas encore:eu reçu fait
sais:pas si que où comment
sais pas:si encore où quoi
peut être:que un une en prévu traitée traité
c'est:une un très bien pour le déjà ça la à bon prévu même bientôt après
c'est le:même cas moment
c'est la:même première dernière
c'est très:bien gentil important
ce:soir matin que sera sont week-end jour midi
ça:va marche me fait sera
ça va:bien merci mieux aller
ca:va marche me
cela:me fait permet a
il me:semble faut reste
me:dire faire donner tenir rappeler
te:dire faire voir remercie laisse
te souhaite:une un de
te remercie:pour de beaucoup
te tiens:au informé informée
au courant:de dès pour
est ce:que possible bien
est-ce:que possible vraiment
qu'est-ce:que qui qu'il
que:je tu le la vous nous ça ce
que je:suis peux vais vous dois
que tu:as es peux vas
que vous:avez êtes pouvez souhaitez
que le:patient médecin rendez-vous
que la:patiente personne situation
qui:a est se ne
qui a:été un une déjà
qui est:en à le la très
où:est tu il vous
ou:un une le la à
quand:tu vous je on
quand tu:veux peux arrives
quand vous:voulez pouvez serez
comment:ça vas allez faire
comment ça:va se marche
comment vas:tu vous
comment allez:vous tu nous
pourquoi:pas ne tu
quel:est jour type
quelle:est heure date
quelle heure:tu on est
à quelle:heure date adresse
à quel:moment endroit âge
à:la bientôt demain mon toi vous plus côté partir nouveau présent cet votre être
à la:maison fin suite place prochaine réunion demande première deuxième tête même
à bientôt:pour et à
à demain:matin pour à après-midi
à ce:soir sujet moment
à tout:à de le
tout à:fait l'heure coup
à partir:de du des
à côté:de du des
à propos:de du des
à mon:avis retour domicile
à votre:disposition demande convenance
à ta:disposition demande place
aussi:à pour de bien bientôt très
de:la mon ce vous me son même le fièvre température durée résultat réponses résultats problème médecin
de la:part journée semaine même maison date fièvre température soirée première deuxième tête
de mon:côté retour travail
de ma:part famille journée
de votre:part réponse retour aide
de ton:côté aide retour
de plus:en près tard
de temps:en pour à
du:coup jour mois même matin médecin début côté deuxième
du coup:je on tu
au:revoir même plus travail début moment deuxième
au même:moment endroit titre
au plus:vite tard tôt
aux:personnes urgences mêmes
dans:le la les un une quelques
dans le:cadre même cas temps
dans la:journée semaine soirée même première deuxième
dans les:jours prochains deux
dans un:premier instant délai
dans une:heure semaine dizaine
dans quelques:minutes jours heures
en:fait cours attendant même cas ce plus
en ce:moment qui sens
en même:temps lieu date
en cas:de d'urgence d'absence
en cours:de du depuis
en attendant:de votre la
en plus:de du des
en train:de d'arriver d'attendre
pour:le la un une votre ton ce moi demain être répondre
pour le:moment retour patient
pour la:suite semaine première journée deuxième même
pour ce:soir matin jour
pour votre:réponse retour aide message disponibilité
pour ton:message aide retour invitation
pour moi:ça aussi c'est
pour demain:matin à soir
avec:le la un une vous toi des nausées fièvre
avec plaisir:pour et à
sans:problème doute aucun fièvre nausées
sur:le la les mon une
sur le:site plan même
chez:le moi nous toi vous
par:la le mail téléphone exemple
par la:suite même poste
par le:médecin biais même
par rapport:à au aux
si:tu vous je on c'est
si tu:veux peux as es
si vous:avez souhaitez êtes pouvez
si besoin:de vous je
mais:je il c'est on tu
et:je à le la les vous puis ça même déjà
ou bien:à le la
donc:je on il une
qu'il:a est faut y
qu'elle:a est soit va
comme:ça prévu convenu
comme prévu:je on nous
comme convenu:je voici nous
plus:tard de en tôt
plus de:temps détails renseignements
trop:bien tard de
très:bien bonne bon vite fatigué fatiguée intéressé bientôt
même:chose temps jour
bien:reçu sûr merci à vous été compris noté
bien reçu:merci votre le
bien sûr:que je avec
merci:beaucoup pour de bien encore à d'avance infiniment
merci beaucoup:pour à de encore
merci pour:votre ton la le ce vos
merci de:me votre nous bien l'avoir
merci à:vous toi tous bientôt
merci encore:pour à de
un grand:merci plaisir nombre
bonjour:à je tout vous
bonjour à:tous toutes vous
bonsoir:à je tout
bon:jour week-end courage retour appétit après-midi début
bonne:journée soirée nuit continuation année réception réponse rentrée récupération
bonne journée:à et pour
bonne soirée:à et pour
bonne nuit:à et mon
belle:journée soirée semaine
bonne fin:de du d'année
salut:ça tu je
salut ça:va marche fait
ça marche:pour merci je
oui:je c'est bien merci
non:je merci c'est
d'accord:pour avec je merci
ok:pour merci je
désolé:pour de je
désolée:pour de je
désolé pour:le la ce
désolée pour:le la ce
avec un:peu grand nouveau
avec une:petite grande nouvelle
s'il:te vous y
s'il te:plaît reste faut
s'il vous:plaît merci va
s'il y:a avait en
demain:matin soir à midi
demain matin:à vers pour
demain soir:à vers pour
ce matin:à je pour
ce soir:à je on
ce midi:à je pour
ce week-end:à je pour
cette:semaine fois année journée première deuxième soirée même
cette semaine:à pour ou
la semaine:prochaine dernière suivante
la prochaine:fois semaine étape
aujourd'hui:à pour je au avec après
hier:soir matin à
tout:le à est va d'abord
tout le:monde temps reste
tous les:jours deux mois
toutes les:semaines deux personnes
première:fois partie semaine
dernière:fois semaine minute
dernière fois:que à où
un peu:de plus tard
un autre:jour moment rendez-vous
le:même premier temps plus rendez-vous matin médecin début problème résultat côté deuxième traitement
la:même première suite semaine maison température fièvre réponse tête durée journée soirée deuxième
un:peu rendez-vous autre grand bon même médecin résultat début problème hôpital arrêt deuxième traitement
une:fois bonne nouvelle autre question réponse journée soirée fièvre température durée nécessité altération deuxième première
les:plus deux mêmes enfants résultats problèmes antécédents nausées
des:nouvelles personnes informations nausées antécédents résultats problèmes réponses
mon:premier rendez-vous retour médecin
ma:première dernière mère tête réponse journée soirée température
mes:parents enfants amis résultats problèmes
ton:message retour avis médecin hôpital problème
ta:réponse journée famille soirée tête
votre:message retour réponse aide demande médecin problème journée
vos:nouvelles questions disponibilités
notre:prochain rendez-vous dernière
son:père médecin travail problème hôpital
sa:mère famille journée
leur:demande avis retour
ses:parents enfants amis antécédents résultats problèmes
ces:derniers deux jours
le même:jour moment problème
la même:chose journée semaine
la maison:à pour et
le temps:de que est
le travail:à de et
le matin:à et pour
le soir:à et pour
des nouvelles:de du pour
avoir:un une des été
être:à en un une traité traitée opéré opérée fatigué fatiguée
faire:un une le la
faire un:point bilan tour
faire une:prise demande pause
aller:à au voir
venir:à le demain
voir:si le la
prendre:un le une rendez-vous
besoin:de d'aide d'un
besoin de:toi vous temps
envie:de d'aller d'un
possibilité:de d'avoir d'un
rendez-vous:à le pour avec demain prévu médical
le rendez-vous:est de à
un rendez-vous:pour avec à
prochain:rendez-vous samedi lundi
maison:à de pour
nouvelles:de du pour
suite:à de du
question:de sur pour
problème:de avec pour
moment:je de où
voir si:je tu vous
suis à:la côté votre
une très:bonne belle grande
tout va:bien mieux très
à très:bientôt vite court
patient:présente est a de âgé se sous évolue traité opéré fatigué
patiente:présente est a de âgée se sous évolue traitée opérée fatiguée
le patient:présente est a se consulte rapporte ne souffre évolue
la patiente:présente est a se consulte rapporte ne souffre évolue
un patient:de âgé présentant qui avec
une patiente:de âgée présentant qui avec
du patient:est à et
patient de:sexe type nationalité
patient a:été présenté eu
patiente a:été présenté eu
patient est:en hospitalisé sous suivi traité opéré fatigué
patiente est:en hospitalisée sous suivie traitée opérée fatiguée
patient présente:une un des
patiente présente:une un des
présente:une un des depuis
présentant:une un des
signale:une un des
rapporte:une un des
souffre:de d'une d'un
une douleur:thoracique abdominale aiguë
des douleurs:abdominales thoraciques articulaires
douleur:thoracique abdominale aiguë évolue
douleurs:abdominales thoraciques articulaires
douleur thoracique:à depuis avec
douleur abdominale:à depuis avec
mal:à de au
mal à:la gauche droite
mal de:tête dos gorge
une fièvre:à avec depuis
fièvre:à depuis et
une toux:sèche persistante productive
prise:en de du
la prise:en de du
prise en:charge compte soins
prise de:sang poids rendez-vous
en charge:du de par
charge du:patient traitement dossier
prise quotidienne:de du des
traitement:par de antibiotique médical en à habituel prévu
le traitement:par est de antibiotique
un traitement:par de antibiotique médical
traitement par:voie un une
traitement de:fond la première
traitement en:cours place fonction
traitement habituel:du de par
sous traitement:par depuis pour
voie:orale intraveineuse sous-cutanée
par voie:orale intraveineuse sous-cutanée
effets:secondaires indésirables de
effets secondaires:du de et
examen:clinique du de complémentaire
examen clinique:est du de
l'examen:clinique du de
examens:complémentaires de biologiques
examen de:contrôle référence la
un examen:clinique complémentaire de
bilan:biologique sanguin de complémentaire
le bilan:biologique est de
un bilan:biologique sanguin de
bilan de:contrôle santé suivi
résultats:du de des
les résultats:du de des
diagnostic:de différentiel est
le diagnostic:de est différentiel
diagnostic de:la cette ce
suspicion:de d'une d'un
surveillance:clinique de du
contrôle:de du à
consultation:pour de avec médicale prévue
en consultation:pour ce de
consultation de:suivi contrôle ce
consulte:pour une à
consulte pour:une un des
suivi:de du par
suivie:par pour à
suivi par:le son un
suivi de:la ce son
une consultation:de pour avec
médecin:traitant généraliste du
le médecin:traitant est a
médecin traitant:du de pour
à l'hôpital:de pour en
aux urgences:pour de avec
hospitalisé:pour en dans
hospitalisée:pour en dans
admis:aux en pour
admission:aux en pour
sortie:de du à
compte:rendu de tenu
compte rendu:de du d'hospitalisation
compte tenu:de du des
pression:artérielle de du
tension:artérielle à de
fréquence:cardiaque respiratoire de
pression artérielle:à de est
température:à de est
saturation:en à de
saturation en:oxygène air
taux:de du des
taux de:sucre cholestérol glucose
état:général de clinique
un état:général de stable
état général:est conservé altéré
état de:santé la son
absence:de d'une d'un
en absence:de du des
absence de:signes douleur fièvre
présence:de d'une d'un
présence de:signes douleurs troubles
pas d'antécédent:de médical particulier
antécédents:médicaux de familiaux
antécédent:de médical familial
antécédents de:diabète maladie chirurgie
risque:de élevé du
facteurs:de associés favorisants
facteurs de:risque la cette
signes:de cliniques associés
signes de:gravité détresse décompensation
une infection:urinaire bactérienne virale
infection:urinaire de à
une insuffisance:cardiaque rénale respiratoire
insuffisance:cardiaque rénale respiratoire
insuffisance rénale:chronique aiguë sévère
diabète:de traité sous
diabète de:type la l'enfant
hypertension:artérielle pulmonaire et
troubles:de du digestifs
troubles de:la l'équilibre conscience
un syndrome:de inflammatoire infectieux
une perte:de totale progressive
perte de:poids connaissance la
poids:de à stable
une fracture:du de des
fracture:du de des
une radiographie:du de des
radio:du de des
scanner:du de thoracique
demande:de du une
la demande:du de des
en faveur:de du des
à un:rendez-vous moment autre hôpital médecin
à une:autre prochaine nouvelle réunion consultation
a été:prévu traité réalisée opéré traitée opérée présentée
certificat:médical de pour
avis:médical de du
visite:médicale de à
équipe:médicale de du
malgré:la le les
je sais:que pas où
après:la le un
ce sera:un une à bientôt très
la consultation:médicale est de
pour être:sûr certain à
a déjà:été fait eu
déjà:été fait vu
avait:été un une
était:en à déjà très
très bien:merci pour et
merci et:à bonne bon
très bonne:journée soirée nouvelle
bientôt:à pour de
ce n'est:pas plus que
c'est déjà:fait un ça
merci d'avance:pour et à
douleurs et:de la des nausées
nausées et:vomissements douleurs diarrhée
deuxième:fois étape jour
juste:après avant pour
pense:à que avoir
arrive:à dans bientôt
habite:à en chez
une bonne:journée soirée nouvelle
il était:une à en déjà très
il avait:été un une
de même:que à pour
toujours:en à très déjà
parce que:je le la
avant:de la le
puis:je on il
ensuite:le la une
reviens:vers à dans
mon médecin:traitant a est
symptômes:depuis de associés
aucun:signe problème antécédent
à sa:demande place disposition
près:de du des
sur la:même première deuxième
pendant:la le une
toute:la ma votre
le jour:de du même
depuis:le la un
j'ai été:très à en traité opéré traitée opérée
au début:de du des
de début:de du des
encore:une un de très
vraiment:très bien désolé
j'ai mal:à au de
mal au:dos ventre genou
j'ai besoin:de d'un d'une
enfin:à la le
d'une:part autre durée
d'un:autre côté problème
ça a:été bien l'air
la première:fois partie semaine
pour une:consultation durée prise
durée:de du des
suis en:route train retard
je n'ai:pas plus jamais
tu n'as:pas plus jamais
il n'a:pas plus jamais
elle n'a:pas plus jamais
il n'y:a avait aura
n'y:a avait aura
on n'a:pas encore plus
j'ai déjà:été fait vu
je n'en:ai sais veux
il s'est:présenté rendu fait
elle s'est:présentée rendue fait
votre patient:présente est a
même jour:que de à
est un:peu des problème
a une:douleur fièvre question nouvelle autre température
a un:problème rendez-vous traitement médecin
où est:le la mon
c'était:très une un déjà prévu
j'ai eu:un une des déjà
de prendre:un le rendez-vous
ce qui:est a me
à plus:tard et pour
""");
}
