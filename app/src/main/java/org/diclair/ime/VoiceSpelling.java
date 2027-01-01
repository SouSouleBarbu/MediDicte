package org.diclair.ime;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Recompute from the unmodified transcript on every update. Never drop an unknown letter. */
final class VoiceSpelling {
  private VoiceSpelling() {}
  static final class Result {
    final String text, last;
    final List<String> words;
    final int count;
    final boolean uncertain;
    private Result(String text,List<String> items,boolean uncertain){
      this.text=text;
      this.words=Collections.unmodifiableList(new ArrayList<>(items));
      this.count=words.size();
      this.last=count==0?"":words.get(count-1);
      this.uncertain=uncertain;
    }
  }
  private static Pattern regex(String pattern){
    return Pattern.compile(pattern,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
  }
  private static final String IMPERATIVE="[ée]pp?[eè]l(?:l?e|ez|er)?";
  private static final String SPLIT="[ée]t?[ \\p{Zs}]+p[eè]l(?:le)?";
  private static final String RADIO="(?:code|alphabet)[ \\p{Zs}]+radio";
  private static final String COMMAND="(?:"+IMPERATIVE+"|"+SPLIT+"|[ée]belle|j['’][ée]p[eè]ll?e|"+RADIO+")";
  // The recognizer sometimes attaches the first radio word to the trigger ("épelgolf").
  // Such prefixes are accepted only before complete radio codes, never a partial word.
  private static final Pattern START=regex("\\b(?:"+COMMAND+"\\b|(?:"+IMPERATIVE+"|"+SPLIT+")(?!\\b))");
  private static final Pattern RADIO_ONLY=regex("(?:"+SPLIT+"|[ée]belle)");
  private static final Pattern RADIO_COMMAND=regex(RADIO);
  private static final Pattern FINISH=regex("fin\\s+(?:de\\s+)?(?:l['’])?[ée]pell?ation\\b");
  private static final Pattern CORRECTION=regex("\\b(?:je\\s+corrige|par)$");
  private static final Pattern NEXT=regex("(?:"+COMMAND+"|je\\s+corrige|remplacez?|"
      +"supprimez?\\s+la\\s+derni[èe]re\\s+phrase|annulez?\\s+(?:la|le)|"
      +"clavier[, ]+termine\\s+la\\s+dict[ée]e|point|virgule|retour\\s+[aà]\\s+la\\s+ligne|"
      +"[aà]\\s+la\\s+ligne|paragraphe\\s+suivant)\\b");
  private static final Pattern TOKEN=regex("(?:fox[ \\p{Zs}‐‑-]+trot|x[ \\p{Zs}‐‑-]+ray|[\\p{L}\\p{M}]+)\\b");
  private static final Pattern UPPER=Pattern.compile("[A-Z]{2,16}");
  private static final Pattern MARKS=Pattern.compile("[\\p{M}\\p{Zs}‐‑-]+");
  private static final Map<String,String> LETTERS=letters();

  private static Map<String,String> letters(){
    String[] codes={"alpha alfa","bravo","charlie charly","delta","echo","foxtrot france francois",
        "golf","hotel","india","juliett juliet juliette","kilo","lima","mike maik michel",
        "november novembre nicolas","oscar","papa","quebec","romeo","sierra siera sophie","tango",
        "uniform uniforme ursule","victor","whiskey whisky","xray","yankee yanki","zulu zoulou"};
    Map<String,String> map=new HashMap<>();
    for(int i=0;i<codes.length;i++){
      String letter=String.valueOf((char)('A'+i));
      for(String name:codes[i].split(" "))map.put(name,letter);
    }
    return Collections.unmodifiableMap(map);
  }
  private static String radio(String token){
    if(token.length()<2||token.length()>32*8)return null;
    String key=Normalizer.normalize(token.toLowerCase(Locale.ROOT),Normalizer.Form.NFD);
    key=MARKS.matcher(key).replaceAll("");
    String direct=LETTERS.get(key);
    if(direct!=null||key.length()<8)return direct;
    // Each prefix must be entirely covered. A shorter spelling can be needed even
    // when a longer one matches, for example "JulietTango" also starts with "Juliett".
    String[] prefixes=new String[key.length()+1];
    prefixes[0]="";
    for(int i=0;i<key.length();i++){
      if(prefixes[i]==null)continue;
      for(int j=i+4;j<=Math.min(key.length(),i+8);j++){
        String code=LETTERS.get(key.substring(i,j));
        if(code==null)continue;
        String spelling=prefixes[i]+code;
        if(prefixes[j]!=null&&!prefixes[j].equals(spelling))return null;
        prefixes[j]=spelling;
      }
    }
    return prefixes[key.length()];
  }
  private static String letter(String token,boolean radioOnly){
    if(!radioOnly&&token.length()==1){
      char c=Character.toUpperCase(token.charAt(0));
      return c>='A'&&c<='Z'?String.valueOf(c):null;
    }
    return radio(token);
  }
  // UltiMed hears the English vowel in Foxtrot differently across voices.
  // Only accept one recognizer variant inside a series of known code words.
  private static String phoneticCode(String token){
    switch(token.toLowerCase(Locale.ROOT)){
      case "faxstrat":case "fakstrat":case "fagstrat":case "factstrat":
      case "fstrat":case "phagstrat":case "factra":return "F";
      case "youneform":return "U";
      default:return null;
    }
  }
  private static boolean blank(char c){
    return c!='\n'&&c!='\r'&&(Character.isWhitespace(c)||Character.isSpaceChar(c));
  }
  private static int spaces(String s,int i){
    while(i<s.length()&&blank(s.charAt(i)))i++;
    return i;
  }
  private static boolean detached(String s,int i){
    while(i>0&&blank(s.charAt(i-1)))i--;
    return i==0||".?!…,:;—\n\r".indexOf(s.charAt(i-1))>=0
        ||CORRECTION.matcher(s).region(Math.max(0,i-24),i).find();
  }
  private static boolean isolated(String s,int i){
    return i<s.length()&&s.charAt(i)>='A'&&s.charAt(i)<='Z'
        &&(i+1==s.length()||!Character.isLetterOrDigit(s.charAt(i+1)));
  }
  // Return the position immediately after the final letter or explicit closing phrase.
  // A non-letter inside the sequence invalidates the entire command, including its prefix.
  private static int read(String s,int from,StringBuilder value,boolean radioOnly){
    int[] confidence=new int[2];
    int end=readTokens(s,from,value,radioOnly,confidence);
    if(confidence[1]>0&&(confidence[0]<2||confidence[1]>1))return -1;
    return end;
  }
  private static int readTokens(String s,int from,StringBuilder value,boolean radioOnly,int[] confidence){
    int n=s.length(),at=spaces(s,from);
    if(at<n&&",:".indexOf(s.charAt(at))>=0)at=spaces(s,at+1);
    Matcher token=TOKEN.matcher(s),finish=FINISH.matcher(s),next=NEXT.matcher(s);
    boolean acronym=false;
    while(at<n){
      if(acronym||!token.region(at,n).lookingAt())return -1;
      String word=token.group(),part=letter(word,radioOnly);
      if(part!=null&&word.length()>1)confidence[0]+=part.length();
      if(part==null&&(part=phoneticCode(word))!=null)confidence[1]++;
      if(part==null){
        // A whole acronym is allowed by itself. Never join arbitrary uppercase words to letters.
        if(radioOnly||value.length()!=0||!UPPER.matcher(word).matches())return -1;
        part=word;acronym=true;
      }
      value.append(part);
      if(value.length()>32)return -1;
      int end=token.end();
      at=spaces(s,end);
      if(at==n)return end;
      char ch=s.charAt(at);
      if(ch=='.'&&word.length()==1&&isolated(s,spaces(s,at+1))){
        at=spaces(s,at+1);
        continue;
      }
      if(".!?…;\n\r".indexOf(ch)>=0)return end;
      boolean comma=ch==',';
      boolean hyphen="-‐‑".indexOf(ch)>=0;
      if(comma||hyphen)at=spaces(s,at+1);
      else if(at==end)return -1;
      if(at==n)return comma?end:-1;
      if(!hyphen&&finish.region(at,n).lookingAt())return finish.end();
      if(!hyphen&&next.region(at,n).lookingAt())return end;
    }
    return -1;
  }
  static Result parse(String raw){
    if(raw==null||raw.isEmpty())return new Result("",Collections.emptyList(),false);
    Matcher start=START.matcher(raw);
    int copied=0,checked=0;
    boolean uncertain=false;
    char closeQuote=0;
    List<String> words=new ArrayList<>();
    StringBuilder out=new StringBuilder();
    while(start.find()){
      if(start.start()<copied)continue;
      while(checked<start.start()){
        char ch=raw.charAt(checked++);
        if(ch==closeQuote)closeQuote=0;
        else if(closeQuote==0)switch(ch){
          case '"': closeQuote='"';break;
          case '«': closeQuote='»';break;
          case '“': closeQuote='”';break;
          case '‘': closeQuote='’';break;
        }
      }
      boolean followsCommand=copied>0&&spaces(raw,copied)==start.start();
      if(closeQuote!=0||!followsCommand&&!detached(raw,start.start()))continue;
      boolean glued=start.end()<raw.length()&&Character.isLetter(raw.charAt(start.end()));
      boolean radioOnly=glued||RADIO_ONLY.matcher(start.group()).matches();
      StringBuilder value=new StringBuilder();
      int end=read(raw,start.end(),value,radioOnly);
      if(end<0||value.length()<2){
        // "Épellation", "j’épelle mon nom" and "code radio du véhicule" are ordinary prose.
        if(value.length()>0||!glued&&!radioOnly&&!RADIO_COMMAND.matcher(start.group()).matches()
            &&!start.group().toLowerCase(Locale.ROOT).startsWith("j"))
          uncertain=true;
        continue;
      }
      words.add(value.toString());
      out.append(raw,copied,start.start()).append(value);
      copied=end;
    }
    return new Result(words.isEmpty()?raw:out.append(raw,copied,raw.length()).toString(),words,uncertain);
  }
}
