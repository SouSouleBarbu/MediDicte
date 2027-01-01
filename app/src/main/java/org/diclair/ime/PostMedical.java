package org.diclair.ime;

import java.util.*;
import java.util.regex.*;
import static org.diclair.ime.PostProcess.*;

/** Original, deliberately small spelling rules. No edit distance and no
 * inferred drug, diagnosis, polarity, unit, value or side. */
final class PostMedical {
  private PostMedical(){}
  private static final String B="(?<![\\p{L}\\p{M}\\p{N}\\-_])",E="(?![\\p{L}\\p{M}\\p{N}\\-_])";
  private static final class Table {
    final int option;
    final Map<String,String> values=new HashMap<>();
    final Pattern matcher;
    Table(int option,String... rows){
      this.option=option;
      List<String> all=new ArrayList<>();
      for(String row:rows){
        String[] parts=row.split("\\|");
        for(int i=1;i<parts.length;i++){
          values.put(parts[i].toLowerCase(Locale.FRANCE),parts[0]);
          all.add(Pattern.quote(parts[i]));
        }
      }
      all.sort(Comparator.comparingInt(String::length).reversed());
      matcher=re(B+"(?:"+String.join("|",all)+")"+E);
    }
    String apply(String s){
      return change(s,matcher,m->{
        String raw=m.group();
        String target=values.get(raw.toLowerCase(Locale.FRANCE));
        if(target==null)return null;
        if(option==ACRONYMS||option==MICROBIOLOGY)return target;
        if(raw.equals(raw.toUpperCase(Locale.FRANCE)))return null;
        return Character.isUpperCase(raw.charAt(0))?
            Character.toUpperCase(target.charAt(0))+target.substring(1):target;
      });
    }
  }
  private static final Table[] TABLES={
    new Table(MEDICAL,
      "auscultation|auscultasion|auscultatione",
      "dyspnée|dispnée|dyspnee|dyspné","dyspnées|dispnées|dyspnees",
      "dysphonie|disphonie","dysphagie|disphagie","hémoptysie|hémoptisie|hemoptysie",
      "épanchement|epanchement","épanchements|epanchements","céphalée|cephalee","céphalées|cephalees",
      "œdème|oedeme|oedème","œdèmes|oedemes|oedèmes","œdémateux|oedémateux|oedemateux",
      "hémoglobine|hemoglobine","hématocrite|hematocrite","hémogramme|hemogramme",
      "créatinine|creatinine|créatinne","créatininémie|creatininemie|créatininemie",
      "ionogramme|ionograme","échographie|echographie","échocardiographie|echocardiographie",
      "électrocardiogramme|electrocardiogramme|électro cardiogramme",
      "électroencéphalogramme|electroencephalogramme","oxymétrie|oxymetrie",
      "sibilants|sibillants","sibilant|sibillant","diurèse|diurese","glycémie|glycemie",
      "hémoculture|hemoculture","hémocultures|hemocultures","anamnèse|anamnese",
      "antécédents|antecedents","antécédent|antecedent","tachycardie|tachicardie",
      "bradycardie|bradicardie","bradypnée|bradipnée","tachypnée|tachipnée",
      "extracorporelle|extra corporelle","intraveineuse|intra veineuse","intramusculaire|intra musculaire",
      "postopératoire|post opératoire","préopératoire|pré opératoire"),
    new Table(ANATOMY,
      "œsophage|oesophage","œsophagien|oesophagien","œsophagienne|oesophagienne",
      "cœur|coeur","cœurs|coeurs","aorte|aortte","artère|artere","artères|arteres",
      "œil|oeil","orbitaire|orbittaire","fémur|femur","fémoral|femoral","fémorale|femorale",
      "épaule|epaule","épineuse|epineuse","clavicule|claviculle","vertèbre|vertebre",
      "vertèbres|vertebres","vertébral|vertebral","vertébrale|vertebrale",
      "trachée|trachee","bronchiole|bronquiolle","thyroïde|thyroide","thyroïdien|thyroidien",
      "péritoine|peritoine","mésentère|mesentere","pancréas|pancreas","iléon|ileon",
      "intestin grêle|intestin grele","caecum|caécum","côlon sigmoïde|colon sigmoïde|colon sigmoide",
      "moelle épinière|moelle epiniere","canal carpien|canal carpient",
      "nerf sciatique|nerf siatique","rachis lombaire|rachis lombère",
      "sacro-iliaque|sacro iliaque","tibio-fémoral|tibio fémoral"),
    new Table(PATHOLOGY,
      "œsophagite|oesophagite","insuffisance rénale|insuffisance renale","bronchiolite|bronquiolite",
      "pneumopathie|pneumopatie","pneumonie|pneumonnie","asthme|asthmme",
      "fibrillation auriculaire|fibrilation auriculaire","fibrillation atriale|fibrilation atriale",
      "athérosclérose|atherosclerose","infarctus|infarctusse","thrombophlébite|thrombophlebite",
      "phlébite|phlebite","anémie|anemie","diabète|diabete","diabétique|diabetique",
      "cholécystite|cholecystite","cholélithiase|cholelithiase","hépatite|hepatite",
      "pyélonéphrite|pyelonephrite","néphropathie|nephropathie","péritonite|peritonite",
      "méningite|meningite","épilepsie|epilepsie","sclérose|sclerose","migraineux|migréneux",
      "ostéoporose|osteoporose","ostéomyélite|osteomyelite","spondylarthrite|spondylartrite",
      "polyarthrite|polyartrite","lombosciatique|lombo sciatique","céphalalgie|cephalalgie"),
    new Table(MICROBIOLOGY,
      "Escherichia coli|escherichia coli|escherichia colli",
      "Staphylococcus aureus|staphylococcus aureus|staphylococus aureus",
      "Streptococcus pneumoniae|streptococcus pneumoniae|streptococus pneumoniae",
      "Pseudomonas aeruginosa|pseudomonas aeruginosa|pseudomonas aéruginosa",
      "Klebsiella pneumoniae|klebsiella pneumoniae|klebsiella pneumoniæ",
      "Clostridioides difficile|clostridioides difficile",
      "Clostridium difficile|clostridium difficile","Helicobacter pylori|helicobacter pylori",
      "Candida albicans|candida albicans","Haemophilus influenzae|haemophilus influenzae",
      "Mycobacterium tuberculosis|mycobacterium tuberculosis","Enterococcus faecalis|enterococcus faecalis",
      "Streptococcus pyogenes|streptococcus pyogenes","Legionella pneumophila|legionella pneumophila"),
    new Table(ACRONYMS,
      "ACFA|acfa|a c f a","ECG|ecg|e c g","EEG|eeg|e e g","IRM|irm|i r m","BPCO|bpco|b p c o",
      "TDM|tdm|t d m","ECBU|ecbu|e c b u","CRP|crp|c r p","NFS|nfs|n f s","AVC|avc|a v c",
      "DMLA|dmla|d m l a","HTA|hta|h t a","IMC|imc|i m c","DFG|dfg|d f g","VGM|vgm|v g m",
      "PCR|pcr|p c r","VIH|vih|v i h","VHB|vhb|v h b","VHC|vhc|v h c","HbA1c|hba1c|hb a1c",
      "SpO2|spo2|sp o2","PaO2|pao2","PaCO2|paco2","TROD|trod","SAS|s a s")
  };
  private static final Pattern COUGH=re(B+"toux (?:est |reste |très |encore )?(grâce)"+E+"(?! +[aà]\\b)");
  private static final Pattern AUSCULTATION=re(B+"[àa] l['’](oscultation)"+E);
  private static final Pattern LIVER=re(B+"(?:échographie|palpation|lésion|taille|volume) du (foi|fois)"+E);
  private static final Pattern ROUTE=re(B+"(?:par |en )?(voix) (?:orale|veineuse|intraveineuse|sous-cutanée|intramusculaire)"+E);
  private static String term(String s,Pattern regex,String replacement){
    return change(s,regex,m->{
      if(!m.group(1).equals(m.group(1).toLowerCase(Locale.FRANCE)))return null;
      return m.group().substring(0,m.start(1)-m.start())+replacement+m.group().substring(m.end(1)-m.start());
    });
  }
  static String apply(String input,int mask){
    String s=input;
    for(Table table:TABLES)if((mask&table.option)!=0)s=table.apply(s);
    if((mask&HOMOPHONES)!=0){
      s=term(s,COUGH,"grasse");
      s=term(s,AUSCULTATION,"auscultation");
      s=term(s,LIVER,"foie");
      s=term(s,ROUTE,"voie");
    }
    return s;
  }
}
