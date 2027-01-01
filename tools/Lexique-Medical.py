"""Build the offline French name index. No network, no input from a user journal.
Run from work with python -X utf8 lex069.py [--private].
Inputs and data licences are listed in pharma069.md. The optional pack is private.
"""
from pathlib import Path
import sys, csv, re, json, struct, unicodedata, hashlib, collections
BASE=Path(__file__).resolve().parent.parent.parent
APP=Path(__file__).resolve().parent.parent/'app/src'
PUB=APP/'main/assets/pharma'
OPT=APP/'privateMedical/assets/pharma'
SOURCE=BASE/'upstream069'
PLUMED=SOURCE/'plumed/src-tauri/medical-data'
BDPM=SOURCE/'bdpm'
PUB.mkdir(parents=True,exist_ok=True)
def digest(p,sha):
    if hashlib.sha256(p.read_bytes()).hexdigest()!=sha:
        raise ValueError(f"{p} version inattendue, vérifier la provenance et la date avant de reconstruire")
def write(p,txt):
    p.write_text(txt, encoding='utf-8', newline='\n')
def rows(name):
    with (BDPM/name).open(encoding='cp1252') as f:
        yield from csv.reader(f,delimiter='\t',quoting=csv.QUOTE_NONE)
def key(s):
    s=unicodedata.normalize("NFD",s.lower().replace("œ","oe").replace("æ","ae"))
    s=''.join(c for c in s if not unicodedata.combining(c))
    return ' '.join(re.findall('[a-z]+',s))
def one(s):
    return 4<=len(s)<=30 and s.isalpha() and key(s) not in common
digest(BDPM/'CIS_bdpm.txt','2e520bd856ff7bc849028ef8f6248b1fc9414d01cd97efced58f659a234b9904')
digest(BDPM/'CIS_COMPO_bdpm.txt','0a8552de090d38f989d2858f263b2b45e0c364c7502021dce1ee171781fa064e')
common=set("""acide alcool actif active adenine air aliments allergenes anhydre argent blanc boire calcium carbone chlore chlorure citrate creme cuivre eau extrait fer fleur fleurs glucose huile huiles gel granules hydrater hydroxyde insuline lait liquide magnesie magnesium manganese melange mousse multivitamines naturel normale nutrition oxygene oxyde pain plante poudre potassique potassium proteine rouge sel serum simple sodium solution soufre special spray suspension sulfate sucre systeme the traitement vert verte vitamine vitamines zinc bleu bleue jaune couleur creme rouge rose bleues grand blanc blanche point une jour demain semaine prendre soir matin jour soir docteur soin ligne controle test juste forte plus forte fruit blanc premiere nouvelle partie sans dose base med adulte enfant femme hommes homme femmes enfant enfants deux trois quatre cinq six sept huit neuf dix cent mille generale normal standard nature libre pharmacie secours ultra union express soleil centrale europe france sucre sucre matin injection prime alliance ville nom nomme pris """.split())
# Discard homoeopathic dilutions and inactive authorisations. We retain only lexical evidence,
# no ingredient associations, strength, pack size, availability claim or clinical advice.
spec={r[0]:r[1] for r in rows("CIS_bdpm.txt") if r[4]=='Autorisation active'
      and r[6]=='Commercialisée' and 'HOMÉO' not in r[5].upper() and 'DILUTION' not in r[1]}
subs={}
for r in rows("CIS_COMPO_bdpm.txt"):
    if r[0] not in spec or r[6] not in ('SA','FT'):continue
    v=r[3].strip().lower()
    if 'homéopath' in v or 'extrait ' in v or 'pour ' in v:continue
    if one(v):subs[key(v)]=v
    elif 10<=len(v)<=40 and 2<=len(v.split())<=3 and all(w.isalpha() for w in v.split()) and v.startswith(('acide ','insuline ')):
        subs[key(v)]=v
for v in (APP/'main/assets/glide/substances.txt').read_text(encoding="utf-8").splitlines():
    if one(v):subs.setdefault(key(v),v)
brands={}
for title in spec.values():
    v=title.split(',')[0].split()[0].strip().lower()
    if one(v) and key(v) not in subs:brands.setdefault(key(v),v.capitalize())
names={**brands,**subs}
write(PUB/'terms.tsv',''.join((('S' if k in subs else 'B')+'\t'+word+'\n') for k,word in sorted(names.items())))
write(PUB/'NOTICE.txt',"""MédiDicte · Index lexical des médicaments
Base de données publique des médicaments, France, ministère chargé de la Santé et ANSM.
https://base-donnees-publique.medicaments.gouv.fr/telechargement
Fichiers CIS_bdpm.txt et CIS_COMPO_bdpm.txt, mise à jour des deux fichiers le 30 novembre 2026.
Licence Ouverte / Etalab 2.0
https://www.data.gouv.fr/pages/legal/licences/etalab-2-0
Sélection de chaînes pour la reconnaissance vocale, dédoublonnage des graphies et adaptation de la casse.
Les initiales S et B distinguent les extraits de substances et de dénominations. Il ne s’agit pas
d’un répertoire validé des DCI ou des marques. Aucune équivalence ni posologie n’est fournie.
Les sources publiques ne cautionnent pas ce produit. Contrôler chaque transcription.
""")
print('BDPM',len(subs),'substances et fractions',len(brands),'amorces de noms',len(names),'total')
if '--private' not in sys.argv:sys.exit(0)
OPT.mkdir(parents=True,exist_ok=True)
for path in ('regex-fixes','phrase-boosting'):
    p=PLUMED/path
    for line in (p/'PROVENANCE').read_text().splitlines():
        if line.startswith('#') or not line.strip():continue
        fname,sha,revision=line.split()
        digest(p/fname,sha)
phrases={}
dn=set(names)
for row in (PLUMED/'phrase-boosting/french_medical.txt').read_text().splitlines():
    if row.startswith('*:'):
        weight=float(row.split(':')[1])
    else:
        phrase=row.split(':')[0]
        if phrase and '\t' not in phrase:
            phrases[phrase]=weight
            if weight>1 and not re.search(r'\d',phrase):dn.add(key(phrase))
assert len(phrases)==77173
# Also guard Plumed DCI/brand entries not represented by the standalone file.
# Never infer or substitute a DCI from a brand.
extra=set()
for f in ['dci.txt','brands.tsv']:
    for line in (PLUMED/'drug-names'/f).read_text().splitlines():
        item=line.split('\t')[0].lower()
        if item and key(item) not in dn and not re.search(r'\d',item):
            extra.add(item);dn.add(key(item))
write(OPT/'private.tsv',''.join(('D' if w>1 else 'T')+'\t'+word+'\n' for word,w in phrases.items())+
      ''.join('G\t'+s+'\n' for s in sorted(extra)))
print('Plumed',len(phrases),collections.Counter(phrases.values()),'suppléments garde-fou',len(extra))
# Index only literal confusions and measured input variants. Never compile arbitrary regexes.
# Numeric expressions, sides and negations cannot be changed here.
protected=set("pas non plus aucun aucune jamais ni sans avec ne negatif negative positif positive gauche droit droite bilaterale bilateral zero un une deux trois quatre cinq six sept huit neuf dix onze douze treize quatorze quinze seize vingt trente quarante cinquante soixante cent mille million mg ml g kg ui".split())
idx=collections.defaultdict(dict)
allowed=re.compile(r"^[A-Za-zÀ-ÖØ-öø-ÿĀ-ɏ '’\-]+$")
usual=set()
def add(a,b,drug=False,group=False,priority=0):
    if not isinstance(a,str) or not isinstance(b,str):return False
    if not allowed.fullmatch(a) or not allowed.fullmatch(b):return False
    k=key(a);v=key(b)
    if not 4<=len(k)<=55 or not (3<=len(v)<=55) or len(k.split())>5 or len(v.split())>5 or k==v:return False
    if protected.intersection(k.split()+v.split()):return False
    if max(len(k),len(v))>min(len(k),len(v))*2:return False
    if k in common and not group:return False
    drug=drug or v in dn
    flags=int(drug) | (2 if group else 0) | (4 if k in usual else 0)
    current=idx[k].get(b,(0,0))
    idx[k][b]=(current[0]|flags,max(current[1],int(priority or 0)))
    return True
n=ng=0
for row in (PLUMED/'regex-fixes/confusion_groups.jsonl').read_text().splitlines():
    g=json.loads(row);n+=1
    if g.get('heard_correct_count',0)>=5:usual.add(key(g['heard']))
    ng+=int(any([add(g['heard'],q['text'],g['kind']=='drug',True,q.get('count',0)) for q in g['candidates']]))
print('Confusions',n,ng,'admissibles')
total=kept=variants=0
for kind in ['drug','dictionary','parhaf','parrot','acronyms','manual','plumed']:
    rules=PLUMED/('plumed-rules' if kind=='plumed' else 'regex-fixes')/(kind+'_fix_rules.jsonl')
    nr=nk=0
    for line in rules.read_text().splitlines():
        row=json.loads(line)
        r=row.get('variants',[row.get('variant')]);variants+=len(r)
        nr+=1
        if any([add(x,row['replacement'],kind=='drug',False,row.get('count',1)) for x in r]):nk+=1
    total+=nr;kept+=nk
    print(kind,nr,nk)
# Compact dictionary. Bounds: at most 5 tokens per key and value, 4 proposals per key.
# Offset table and entry bytes are immutable. Lookup is an exact binary search, no hashing.
data=bytearray();offsets=[]
for k,vs in sorted(idx.items()):
    offsets.append(len(data));data.extend(k.encode('ascii'));data.append(0)
    choices=sorted(vs.items(), key=lambda e:(-e[1][0],-e[1][1],e[0]))[:4]
    data.append(len(choices))
    for label,(flags,_) in choices:
        val=label.encode('utf-8')
        data.extend((flags,len(val)));data.extend(val)
with (OPT/'rules.bin').open('wb') as f:
    f.write(struct.pack('>III',0x50485231,len(offsets),len(data)))
    f.write(struct.pack('>'+str(len(offsets))+'I',*offsets))
    f.write(data)
print('Index',total,'règles',kept,'admissibles',variants,'variantes',len(idx),'clés',len(data),'octets')
write(OPT/'LICENSE.txt',(SOURCE/'plumed/LICENSE').read_text(encoding='utf-8'))
write(OPT/'NOTICE-private.txt',"""MédiDicte · Pack optionnel de reconnaissance médicale · Usage privé
Plumed (PlumedOrg), Parakeet Web (thiswillbeyourgithub), UltiMed-Org.
Le pack regroupe une adaptation des données suivantes. Aucune phrase personnelle.
Plumed, révision 8f689b773180182b803bd1ae6b3fc5a4263d63ff
https://github.com/PlumedOrg/Plumed/tree/8f689b773180182b803bd1ae6b3fc5a4263d63ff/src-tauri/medical-data
Parakeet Web, liste française de termes médicaux, révision 744e709937d4d14f6de3bc3e70c68de173b1d3ea
https://github.com/thiswillbeyourgithub/parakeet_web/blob/744e709937d4d14f6de3bc3e70c68de173b1d3ea/phrase_boosting/french_medical.txt
UltiMed-ASR-FR-v2-regex-fixes, version 2026.12.13
https://github.com/UltiMed-Org/UltiMed-ASR-FR-v2-regex-fixes
Licence GNU AGPL version 3 pour le pack, version 3 ou ultérieure pour les règles UltiMed.
Voir LICENSE.txt. Respecter les obligations de fourniture du code source avant toute redistribution.
Adaptation du 1er janvier 2027 pour MédiDicte. Conversion TSV des termes avec poids 0,5 et 1,5,
rétention de noms supplémentaires pour le contrôle des substitutions, index binaire des confusions et variantes,
filtrage des nombres, latéralités et négations. Voir lex069.py pour reconstruire les données.
Les noms bactériens dérivés de LPSN restent sous CC BY-SA 4.0, y compris leurs adaptations.
https://creativecommons.org/licenses/by-sa/4.0/
https://lpsn.dsmz.de/
Parte, A.C., Sardà Carbasse, J., Meier-Kolthoff, J.P., Reimer, L.C. & Göker, M. (2020).
List of Prokaryotic names with Standing in Nomenclature (LPSN) moves to the DSMZ.
International Journal of Systematic and Evolutionary Microbiology 70, 5607–5612.
https://doi.org/10.1099/ijsem.0.004332
Les noms de médicaments dérivent entre autres de la BDPM, d’OPEN_MEDIC et de RETROCEDAM,
données ouvertes françaises, Licence Ouverte / Etalab 2.0. Le fichier NOTICE.txt accompagne ce pack.
Les listes ne constituent ni un référentiel médical exhaustif ni une recommandation de traitement.
""")
