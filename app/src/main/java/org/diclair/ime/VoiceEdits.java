package org.diclair.ime;

import java.util.*;
import java.util.regex.*;

/** Pure, replayable edits to the uncommitted utterance. No InputConnection or stored transcript. */
final class VoiceEdits {
  static final class Change {
    final String kind,before,after;
    Change(String kind,String before,String after){
      this.kind=kind;this.before=before;this.after=after;
    }
  }
  static final class Result {
    final String text,notice;
    final boolean pending,finish,naturalPending;
    final int applied;
    final List<String> options;
    final List<Change> changes;
    final List<Integer> resolved;
    private final List<Integer> anchored;
    private final int anchorStart,anchorEnd;
    private Result(VoiceEdits e,boolean pending){
      this.pending=pending;
      naturalPending=pending&&e.naturalPending;
      text=e.draft.toString().trim();notice=e.notice;
      applied=e.applied;finish=e.finish;
      options=e.options;changes=e.changes;resolved=e.resolved;
      anchored=e.anchored;anchorStart=e.anchorStart;anchorEnd=e.anchorEnd;
    }
    // Keep the command and operand boundaries with every response. Appending
    // speech can invalidate a previously complete number at a segment boundary.
    List<Integer> answers(int answer){
      List<Integer> copy=new ArrayList<>(anchored);
      copy.add(anchorStart);copy.add(anchorEnd);copy.add(answer);
      return copy;
    }
  }
  private static final class Undo {
    final int at,end;
    final String old;
    final Change change;
    Undo(int at,int end,String old,Change change){
      this.at=at;this.end=end;this.old=old;this.change=change;
    }
  }
  private static Pattern regex(String s){return Pattern.compile(s,Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);}
  private static final String WORD="(?:[\\p{L}\\p{M}]+(?:[-’'][\\p{L}\\p{M}]+)*|[0-9]+(?:[.,][0-9]+)*)";
  private static final String SEP="[\\s\\p{Zs}]+";
  private static final String BREAK="[\\s\\p{Zs},:;.!?…–—]+";
  private static final String EDGE="[\\p{L}\\p{M}\\p{N}_]";
  private static final Pattern COMMAND=regex("(?<!"+EDGE+")(je\\s+corrige|remplacez?|supprimez?\\s+la\\s+derni[èe]re\\s+phrase|"
      +"annulez?\\s+(?:la\\s+(?:derni[èe]re\\s+)?(?:correction|suppression|modification)|le\\s+(?:dernier\\s+)?remplacement)|"
      +"clavier[, ]+termine\\s+la\\s+dict[ée]e)(?!"+EDGE+")");
  private static final Pattern WITH_REPAIRS=regex(COMMAND.pattern()+"|(?<!"+EDGE+")(?:"+NaturalRevision.MARKER+")(?!"+EDGE+")");
  private static final Pattern LAST=regex("("+WORD+")[\\s\\p{Zs}.,;:!?…]*$");
  private static final Pattern NEW=regex(BREAK+"("+WORD+")(?!"+EDGE+")");
  private static final Pattern OLD=regex(BREAK+"("+WORD+"(?:"+SEP+WORD+"){0,5}?)[\\s\\p{Zs}.,:;]+par\\b");
  private static final Pattern MORE=regex(SEP+"("+WORD+")(?!"+EDGE+")");
  private static final Pattern CHOOSE=regex(BREAK+"(?:(?:la |l[’']occurrence |numéro )?(première|premiere|seconde|deuxième|deuxieme|troisième|troisieme|quatrième|quatrieme|dernière|derniere|[1-9][0-9]?)(?: occurrence)?|"
      +"(ignore la commande|ignore la correction|annule la correction|garde le texte))(?!"+EDGE+")");
  private static final Pattern NATURAL=regex("\\b(?:je|j[’']ai|tu|il|elle|on|qui|nous|vous|ils|elles|ce|ça|ne|et|ou|quand|si|que|puis|car|demain|souvent|parfois|maintenant|alors)\\s*$");
  private static final Pattern OBJECT=regex("(?:la|le|les|une?|des|du|mon|ma|mes|son|sa|ses|ce|ces|cette|votre|vos|notre|nos|leur|leurs|toutes?|toujours|souvent|chaque|pas|moi|aussi|bien|en|sur|dans|avec|de)");
  private static final Pattern ABBREV=regex("(?:^|\\s)(?:dr|pr|mme|m|mlle|p|ex|env|cf|av|bd|tél|ord|antéc)\\.$");
  private final String raw;
  private final boolean natural;
  private final List<Integer> decisions;
  private final List<Integer> resolved=new ArrayList<>();
  private static final int ANCHORED=Integer.MIN_VALUE;
  private final List<Integer> anchored=new ArrayList<>(Collections.singletonList(ANCHORED));
  private int anchorStart,anchorEnd;
  private final List<Change> changes=new ArrayList<>();
  private final List<String> options=new ArrayList<>();
  private final Deque<Undo> history=new ArrayDeque<>();
  private final StringBuilder draft=new StringBuilder();
  private int applied;
  private String notice="";
  private boolean finish,naturalPending;
  private VoiceEdits(String raw,List<Integer> choices,boolean natural){
    this.raw=raw;decisions=choices;this.natural=natural;
  }
  static Result parse(String raw,List<Integer> choices){
    return parse(raw,choices,false);
  }
  static Result parse(String raw,List<Integer> choices,boolean natural){
    return new VoiceEdits(raw,choices,natural).run();
  }
  private int answerAt(int start,int end){
    anchorStart=start;anchorEnd=end;
    int i=resolved.size();
    if(decisions.isEmpty()||decisions.get(0)!=ANCHORED)
      return i<decisions.size()?decisions.get(i):-1;
    int p=1+3*i;
    return p+2<decisions.size()&&decisions.get(p)==start&&decisions.get(p+1)==end?decisions.get(p+2):-1;
  }
  private void record(int pick){
    resolved.add(pick);
    anchored.add(anchorStart);anchored.add(anchorEnd);anchored.add(pick);
  }
  private static boolean punct(char c){return ",:;.!?…".indexOf(c)>=0;}
  private static boolean blank(char c){return Character.isWhitespace(c)||Character.isSpaceChar(c);}
  private int previous(int at){while(at>0&&blank(raw.charAt(at-1)))at--;return at;}
  private int throughMark(int at){
    while(at<raw.length()&&punct(raw.charAt(at)))at++;
    return at;
  }
  private void append(int from,int to){
    if(from>=to)return;
    if(draft.length()==0)while(from<to&&blank(raw.charAt(from)))from++;
    draft.append(raw,from,to);
  }
  private void trimBoundary(){
    int n=draft.length();
    while(n>0&&blank(draft.charAt(n-1)))n--;
    if(n>0&&",;:".indexOf(draft.charAt(n-1))>=0)n--;
    while(n>0&&blank(draft.charAt(n-1)))n--;
    draft.setLength(n);
  }
  private int sentenceStart(){
    int p=draft.length();
    while(p>0&&(blank(draft.charAt(p-1))||punct(draft.charAt(p-1))))p--;
    for(int i=p-1;i>=0;i--){
      char c=draft.charAt(i);
      if(".!?…\n".indexOf(c)<0)continue;
      if(c=='.'){
        if(i>0&&i+1<p&&Character.isDigit(draft.charAt(i-1))&&Character.isDigit(draft.charAt(i+1)))continue;
        if(ABBREV.matcher(draft.substring(Math.max(0,i-12),i+1)).find())continue;
      }
      return i+1;
    }
    return 0;
  }
  private void edit(int a,int b,String to,String kind){
    String before=draft.substring(a,b);
    Change change=kind.equals("delete")?new Change(kind,"",""):new Change(kind,before,to);
    history.push(new Undo(a,a+to.length(),before,change));
    changes.add(change);draft.replace(a,b,to);applied++;
    notice=kind.equals("delete")?"Dernière phrase supprimée":before+" → "+to;
  }
  private boolean undo(String request){
    Undo u=history.peek();
    if(u==null||u.end>draft.length()||request.contains("suppression")&&!u.change.kind.equals("delete")||
        request.contains("remplacement")&&!u.change.kind.equals("replace"))return false;
    history.pop();changes.remove(changes.size()-1);
    draft.replace(u.at,u.end,u.old);applied++;
    notice=u.change.kind.equals("delete")?"Phrase restaurée":"Correction annulée";return true;
  }
  private static String cased(String old,String value){
    if(!Character.isLetter(old.codePointAt(0))||!Character.isLetter(value.codePointAt(0)))return value;
    if(Character.isUpperCase(old.codePointAt(0)))
      return value.substring(0,1).toUpperCase(Locale.FRANCE)+value.substring(1);
    return value;
  }
  private List<int[]> occurrences(String source){
    String[] tokens=source.split(SEP);
    StringJoiner expr=new StringJoiner(SEP);
    for(String token:tokens)expr.add(Pattern.quote(token.replace('’','\'')));
    Pattern exact=regex("(?<!"+EDGE+")"+expr+"(?!"+EDGE+")");
    Matcher m=exact.matcher(draft.toString().replace('’','\''));
    List<int[]> matches=new ArrayList<>();
    while(m.find()){
      if(m.start()>1&&Character.isDigit(draft.charAt(m.start()))&&
          ",.".indexOf(draft.charAt(m.start()-1))>=0&&Character.isDigit(draft.charAt(m.start()-2)))continue;
      if(m.end()+1<draft.length()&&Character.isDigit(draft.charAt(m.end()-1))&&
          ",.".indexOf(draft.charAt(m.end()))>=0&&Character.isDigit(draft.charAt(m.end()+1)))continue;
      matches.add(new int[]{m.start(),m.end()});
    }
    return matches;
  }
  private String snippet(int[] at){
    int a=at[0],b=at[1];
    while(a>0&&blank(draft.charAt(a-1)))a--;
    if(a>0&&!punct(draft.charAt(a-1)))while(a>0&&!blank(draft.charAt(a-1))&&at[0]-a<13)a--;
    while(b<draft.length()&&blank(draft.charAt(b)))b++;
    while(b<draft.length()&&!blank(draft.charAt(b))&&!punct(draft.charAt(b))&&b-at[1]<12)b++;
    return (draft.substring(a,at[0])+"[ "+draft.substring(at[0],at[1])+" ]"+draft.substring(at[1],b)).trim();
  }
  private void carryPunctuation(int stop){
    if(stop<raw.length()&&".?!…".indexOf(raw.charAt(stop))>=0&&draft.length()>0&&
        !punct(draft.charAt(draft.length()-1)))draft.append(raw.charAt(stop));
  }
  private static int spoken(String value,int count){
    if(value==null)return 0;
    String key=value.toLowerCase(Locale.FRANCE);
    if(key.startsWith("prem"))return 1;
    if(key.startsWith("sec")||key.startsWith("deux"))return 2;
    if(key.startsWith("trois"))return 3;
    if(key.startsWith("quatr"))return 4;
    if(key.startsWith("dern"))return count;
    return Integer.parseInt(value);
  }
  // An ambiguous edit has no default target. Replaying a transcript with one
  // more answer also handles subsequent dictation received while the user chose.
  private Result run(){
    int last=0,scan=0;
    Pattern orders=natural?WITH_REPAIRS:COMMAND;
    Matcher cmd=orders.matcher(raw);
    int quotedUntil=0;
    char quote=0;
    while(scan<raw.length()&&cmd.find(scan)){
      int start=cmd.start(),stop=cmd.end(),p=previous(start);
      scan=stop;
      String command=cmd.group().toLowerCase(Locale.FRANCE);
      if(natural&&!COMMAND.matcher(command).matches()){
        while(quotedUntil<start){
          char c=raw.charAt(quotedUntil++);
          if(c==quote)quote=0;
          else if(quote==0){
            if(c=='«')quote='»';
            else if(c=='“')quote='”';
            else if(c=='"')quote='"';
            else if(c=='‘')quote='’';
          }
        }
        if(quote!=0)continue;
        int originalLength=draft.length();
        append(last,start);
        NaturalRevision revision=NaturalRevision.find(draft,raw,start,stop);
        if(revision==null){draft.setLength(originalLength);continue;}
        String old=draft.substring(revision.from,revision.to);
        String replacement=cased(old,revision.value);
        if(revision.confirm){
          // A spoken number, occurrence or other token must never authorize this choice.
          int pick=answerAt(start,revision.end);
          if(pick!=1&&pick!=0&&pick!=-2){
            naturalPending=true;
            notice="Remplacer « "+old+" » par « "+replacement+" » ?";
            options.add("Utiliser « "+replacement+" »");
            draft.setLength(revision.to);
            carryPunctuation(revision.end);
            return new Result(this,true);
          }
          record(pick);
          if(pick==-2){
            append(start,revision.end);
            notice="Paroles conservées";
            last=scan=revision.end;
            continue;
          }
          if(pick==0){
            draft.setLength(revision.to);
            notice="Correction ignorée";
            last=scan=revision.end;
            continue;
          }
        }
        draft.setLength(revision.to);
        edit(revision.from,revision.to,replacement,"natural");
        last=scan=revision.end;
        continue;
      }
      boolean correct=command.startsWith("je"),replace=command.startsWith("remplace"),
          delete=command.startsWith("supprime"),cancel=command.startsWith("annule"),
          terminate=command.startsWith("clavier");
      boolean detached=p==0||punct(raw.charAt(p-1))||raw.substring(p,start).contains("\n");
      if(p>0&&"«“\"".indexOf(raw.charAt(p-1))>=0)continue;
      if(!detached&&(!correct&&!replace||
          NATURAL.matcher(raw.substring(Math.max(0,p-22),p)).find()))continue;
      if(terminate&&throughMark(stop)!=previous(raw.length()))continue;
      String source="",value="";
      if(replace||correct){
        Matcher old=OLD.matcher(raw).region(stop,raw.length());
        if(replace){
          if(!old.lookingAt())continue;
          source=old.group(1);stop=old.end();
        }
        Matcher next=NEW.matcher(raw).region(stop,raw.length());
        if(!next.lookingAt())continue;
        value=next.group(1);stop=next.end();
        if(correct&&(p==0||OBJECT.matcher(value).matches()))continue;
        if(replace){
          for(int i=1;i<6;i++){
            Matcher part=MORE.matcher(raw).region(stop,raw.length());
            if(!part.lookingAt()||orders.matcher(raw).region(part.start(1),raw.length()).lookingAt())break;
            if(part.group(1).equalsIgnoreCase("par"))break;
            stop=part.end();value=raw.substring(next.start(1),stop);
          }
          if(!detached&&!raw.substring(0,p).toLowerCase(Locale.FRANCE).contains(source.toLowerCase(Locale.FRANCE)))continue;
        }
      }else if(stop<raw.length()&&!punct(raw.charAt(stop))&&
          !raw.substring(stop).trim().isEmpty()&&!raw.substring(stop).startsWith("\n"))continue;
      int end=throughMark(stop);
      append(last,start);trimBoundary();
      int a=-1,b=-1;
      List<int[]> hits=Collections.emptyList();
      String problem="";
      if(terminate){finish=true;}
      else if(cancel){
        if(!undo(command))problem="Aucune modification correspondante à annuler";
      }else if(delete){
        if(draft.length()==0)problem="Aucune phrase à supprimer";
        else edit(sentenceStart(),draft.length(),"","delete");
      }else if(correct){
        Matcher m=LAST.matcher(draft);
        if(m.find()){a=m.start(1);b=m.end(1);}
        else problem="Aucun mot à corriger";
      }else{
        hits=occurrences(source);
        if(hits.size()==1){a=hits.get(0)[0];b=hits.get(0)[1];}
        else if(hits.isEmpty())problem="« "+source+" » introuvable";
        else problem="Quel « "+source+" » remplacer par « "+value+" » ?";
      }
      if(!problem.isEmpty()){
        int pick=answerAt(start,stop);
        Matcher choice=CHOOSE.matcher(raw).region(stop,raw.length());
        if(choice.lookingAt()){
          if(pick==-1&&(choice.group(1)==null||!hits.isEmpty()))pick=spoken(choice.group(1),hits.size());
          end=throughMark(choice.end());
        }
        if(pick<0&&pick!=-2||pick>hits.size()){
          notice=problem;
          if(replace||correct)carryPunctuation(stop);
          for(int i=0;i<Math.min(20,hits.size());i++)options.add((i+1)+" · "+snippet(hits.get(i)));
          return new Result(this,true);
        }
        record(pick);
        if(pick==-2){
          draft.append(draft.length()==0?"":" ").append(raw,start,throughMark(stop));
          notice="Paroles conservées";
        }else if(pick==0){
          if(replace||correct)carryPunctuation(stop);
          notice="Commande ignorée";
        }
        else {a=hits.get(pick-1)[0];b=hits.get(pick-1)[1];}
      }
      if(a>=0){
        edit(a,b,cased(draft.substring(a,b),value),correct?"correct":"replace");
        carryPunctuation(stop);
      }
      last=scan=end;
    }
    append(last,raw.length());
    return new Result(this,false);
  }
}
