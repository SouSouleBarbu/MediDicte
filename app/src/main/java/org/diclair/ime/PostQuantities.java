package org.diclair.ime;

import java.time.*;
import java.util.*;
import java.util.regex.*;
import static org.diclair.ime.PostProcess.*;

/** Parse whole, unambiguous French quantities. Never infer a dose, unit,
 * decimal, date, abbreviation, frequency, or age that was not spoken. */
final class PostQuantities {
  private PostQuantities(){}
  private static final String[] SMALL={"zéro","un","deux","trois","quatre","cinq","six","sept","huit",
      "neuf","dix","onze","douze","treize","quatorze","quinze","seize"};
  private static final String[] TEN={"","","vingt","trente","quarante","cinquante","soixante"};
  private static final String[] MONTHS={"janvier","février","mars","avril","mai","juin","juillet",
      "août","septembre","octobre","novembre","décembre"};
  private static final Map<String,Integer> SMALL_VALUES=new HashMap<>();
  private static String cardinal(int n){
    if(n<=16)return SMALL[n];
    if(n<20)return "dix "+SMALL[n-10];
    if(n>=80)return n==80?"quatre vingt":"quatre vingt "+cardinal(n-80);
    int base=Math.min(n/10,6),rest=n-10*base;
    return TEN[base]+(rest==0?"":(rest==1||rest==11?" et ":" ")+cardinal(rest));
  }
  static {
    for(int i=0;i<100;i++){
      String word=cardinal(i);SMALL_VALUES.put(word,i);
      if(word.endsWith("un"))SMALL_VALUES.put(word+"e",i);
    }
    SMALL_VALUES.put("quatre vingts",80);
  }
  private static final String START="(?<![\\p{L}\\p{M}\\p{N}_\\-])",END="(?![\\p{L}\\p{M}\\p{N}_\\-])";
  private static final String WORD="(?:zéro|une?|deux|trois|quatre|cinq|six|sept|huit|neuf|dix|onze|douze|"
      +"treize|quatorze|quinze|seize|vingts?|trente|quarante|cinquante|soixante|cents?|mille)(?![\\p{L}\\p{M}])";
  private static final String JOIN="[ \\u00a0\\u202f\\-]";
  // Restrict runs to avoid pathological cost. Possessive repetition refuses
  // a partial match when the next component makes the quantity invalid.
  private static final String SPEECH=WORD+"(?:"+JOIN+"(?:et"+JOIN+")?"+WORD+"){0,14}+";
  private static final String ANY="(?:\\d{1,7}|"+SPEECH+")";
  private static final String UNIT_NAMES=
      "milligrammes?[ ]+par[ ]+kilos?(?:grammes?)?[ ]+par[ ]+jour|millimoles?[ ]+par[ ]+litre|"
      +"millimètres?[ ]+de[ ]+mercure|millilitres?[ ]+par[ ]+minute|litres?[ ]+par[ ]+minute|"
      +"unités?[ ]+internationales?|battements?[ ]+par[ ]+minute|degrés?[ ]+celsius|"
      +"microgrammes?|milligrammes?|kilogrammes?|grammes?|millilitres?|litres?|kilomètres?|"
      +"millimètres?|centimètres?|mètres?|millimoles?|micromoles?|degrés?|comprimés?|pour[ ]?cent";
  private static final Pattern UNIT=re("(?<![\\p{L}\\p{N}_])(\\d+(?:[.,]\\d+)?)[ \\u00a0\\u202f]*("+UNIT_NAMES+")"+END);
  private static final Pattern SINGLE_UNIT=re(" +(?:"+UNIT_NAMES+"|mg|g|kg|ml|l|cm|mm|mg/dl|ui|bpm|"
      +"ml/min|mmhg|mmol/l|cp|gélules?|gouttes?|sachets?|bouffées?|flacons?|ampoules?)\\b");
  private static final Pattern DATE=re(START+"(premier|1er|"+ANY+") +("+String.join("|",MONTHS)+") +("+ANY+")"+END);
  private static final Pattern TIME=re(START+"("+ANY+") *(?:heures?|h)(?: *("+ANY+")(?: +minutes?)?)?"+END);
  private static final Pattern HALF=re(" +(?:et +(?:demie?|quart)|moins|et +le +quart)\\b");
  private static final Pattern DECIMAL=re("(?<![\\p{L}\\p{N}_.])(\\d+)\\.(\\d{1,6})"+END);
  private static final Pattern CLOCK_CONTEXT=re("\\b(?:à|vers|dès|avant|après|entre|et|de|jusqu’à|pour) +$");
  private static final Pattern QUANTITY=re(START+"("+ANY+")(?: +virgule +("+ANY+"))?"+END);
  private static final Pattern FOLLOW=re(" +(?:"+UNIT_NAMES+"|mg|g|kg|ml|l|cm|mm|mg/dl|ui|bpm|"
      +"ml/min|mmhg|mmol/l|cp|fois +par|gélules?|gouttes?|sachets?|injections?|bouffées?|"
      +"ans?|jours?|semaines?|mois|minutes?|secondes?|heures?|kilomètres?|euros?|"
      +"patients?|patientes?|doses?|prises?|flacons?|ampoules?|examens?|séances?)\\b");
  private static final Pattern DO_NOT_START=re("(?:\\b(?:pour|virgule|point|numéro|code|lot|référence|chapitre|"
      +"version|identifiant|article|sur|millions?|milliards?)|\\d)[ \\u00a0\\u202f]+$");
  private static final Pattern DO_NOT_END=re(" +(?:virgule|point(?:s)?|petits? +points?|tiers|quarts?|demi(?:e)?s?|"
      +"et +demi(?:e)?|millions?|milliards?|"+String.join("|",MONTHS)+"|"+WORD+"|\\d)\\b");
  private static final Pattern SEPARATORS=Pattern.compile("[\\-\\u00a0\\u202f]");
  private static String key(String s){
    return SEPARATORS.matcher(s.toLowerCase(Locale.FRANCE)).replaceAll(" ");
  }
  private static int small(String s){
    Integer found=SMALL_VALUES.get(s);if(found!=null)return found;
    if(s.equals("cent"))return 100;
    String[] t=s.split(" ",-1);
    int i=0,n=1;
    if(t.length>1&&SMALL_VALUES.containsKey(t[0])){
      n=SMALL_VALUES.get(t[0]);i=1;
      if(n<2||n>9)return -1;
    }
    if(!t[i].equals("cent")&&!t[i].equals("cents"))return -1;
    if(t[i].equals("cents")&&(n==1||i+1<t.length))return -1;
    if(i+1==t.length)return n*100;
    int tail=SMALL_VALUES.getOrDefault(String.join(" ",Arrays.copyOfRange(t,i+1,t.length)),-1);
    return tail<=0?-1:n*100+tail;
  }
  private static int number(String raw){
    if(raw.charAt(0)>='0'&&raw.charAt(0)<='9'){
      try{return Integer.parseInt(raw);}catch(NumberFormatException e){return -1;}
    }
    String s=key(raw);int i=s.indexOf("mille");
    if(i<0)return small(s);
    int a=i==0?1:small(s.substring(0,i-1));
    int b=i+5==s.length()?0:small(s.substring(i+6));
    if(a<=0||b<0||b==0&&i+5<s.length())return -1;
    return a*1000+b;
  }
  private static String fraction(String raw){
    if(Character.isDigit(raw.charAt(0)))return raw;
    String s=key(raw);StringBuilder zeros=new StringBuilder();
    while(s.startsWith("zéro ")){zeros.append("0");s=s.substring(5);}
    int n=small(s);
    return n<0?null:zeros.toString()+n;
  }
  private static String pad(int n){return (n<10?"0":"")+n;}
  private static String date(Matcher m){
    int day=(m.group(1).equalsIgnoreCase("premier")||m.group(1).equalsIgnoreCase("1er"))?1:number(m.group(1));
    int month=Arrays.asList(MONTHS).indexOf(key(m.group(2)))+1,year=number(m.group(3));
    if(year<1800||year>2199||day<1||month<1)return null;
    try{LocalDate.of(year,month,day);}catch(DateTimeException e){return null;}
    return pad(day)+"/"+pad(month)+"/"+year;
  }
  private static String compact(String raw){
    String u=key(raw);
    if(u.contains("par kilo"))return "mg/kg/j";
    if(u.startsWith("millimole")&&u.contains("par litre"))return "mmol/L";
    if(u.contains("mercure"))return "mmHg";
    if(u.endsWith("par minute")){
      if(u.startsWith("battement"))return "bpm";
      return u.startsWith("milli")?"mL/min":"L/min";
    }
    if(u.startsWith("pour"))return "%";
    if(u.startsWith("unité"))return "UI";
    if(u.startsWith("degré"))return u.endsWith("celsius")?"°C":"°";
    if(u.endsWith("s"))u=u.substring(0,u.length()-1);
    return switch(u){
      case "kilogramme"->"kg";case "gramme"->"g";case "milligramme"->"mg";case "microgramme"->"µg";
      case "litre"->"L";case "millilitre"->"mL";case "millimole"->"mmol";case "micromole"->"µmol";
      case "mètre"->"m";case "kilomètre"->"km";case "centimètre"->"cm";case "millimètre"->"mm";
      case "comprimé"->"cp";default->raw;
    };
  }
  private static String formatDates(String raw){
    String s=change(raw,DATE,PostQuantities::date);
    return change(s,TIME,m->{
      if(m.start()>0&&!CLOCK_CONTEXT.matcher(s).region(Math.max(0,m.start()-18),m.start()).find())return null;
      if(m.start()==0&&m.group(2)==null)return null;
      if(HALF.matcher(s).region(m.end(),s.length()).lookingAt())return null;
      int h=number(m.group(1)),minute=m.group(2)==null?0:number(m.group(2));
      if(h<0||h>=24||minute<0||minute>=60)return null;
      return pad(h)+" h"+(m.group(2)==null?"":" "+pad(minute));
    });
  }
  private static String quantities(String s){
    return change(s,QUANTITY,m->{
      String first=m.group(1),decimal=m.group(2);
      boolean digits=Character.isDigit(first.charAt(0));
      if(digits&&decimal==null)return null;
      if(DO_NOT_START.matcher(s).region(Math.max(m.start()-20,0),m.start()).find()||
          DO_NOT_END.matcher(s).region(m.end(),s.length()).lookingAt())return null;
      boolean unit=FOLLOW.matcher(s).region(m.end(),s.length()).lookingAt();
      int n=number(first);
      if(n<0)return null;
      if(decimal!=null){
        String tail=fraction(decimal);
        if(tail==null||tail.length()>6)return null;
        return (digits?first:String.valueOf(n))+","+tail;
      }
      // Standalone articles are not quantities. Keep natural prose unchanged
      // unless there is a measured noun or a compound cardinal.
      if(!unit&&(n<17||first.indexOf(' ')<0&&first.indexOf('-')<0))return null;
      if(n==1&&!SINGLE_UNIT.matcher(s).region(m.end(),s.length()).lookingAt())return null;
      return String.valueOf(n);
    });
  }
  static String format(String input,int mask){
    String s=(mask&DATES)==0?input:formatDates(input);
    if((mask&NUMBERS)!=0){
      String converted=quantities(s);
      s=change(converted,DECIMAL,m->SINGLE_UNIT.matcher(converted).region(m.end(),converted.length()).lookingAt()?
          m.group(1)+","+m.group(2):null);
    }
    if((mask&UNITS)!=0)s=change(s,UNIT,m->m.group(1)+" "+compact(m.group(2)));
    return s;
  }
}
