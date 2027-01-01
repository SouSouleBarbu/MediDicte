package org.diclair.ime;

import android.icu.lang.UCharacter;
import android.icu.lang.UProperty;
import android.icu.text.BreakIterator;
import android.os.Build;
import android.text.Editable;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.SurroundingText;
import java.util.ArrayDeque;
import java.util.Locale;

/** Volatile, strictly local to a single input session. No editor or clipboard data goes to disk. */
final class EditHistory {
  private static final int LIMIT=65536, STEPS=48;
  private final ArrayDeque<Step> past=new ArrayDeque<>(),future=new ArrayDeque<>();
  private InputConnection owner;
  private int generation;
  private boolean extend;
  private int committedCursor=-1;
  private Frame swipe;
  private int swipeStart,swipeEnd;
  private boolean swipeArmed;

  static final class Mark {
    private final Frame state;
    private final int generation;
    private Mark(Frame state,int generation){this.state=state;this.generation=generation;}
    // Reuse the synchronous state instead of asking the host app for each character again.
    String preceding(int limit){
      return state.lo==state.hi?state.text.substring(Math.max(0,state.lo-limit),state.lo):"";
    }
    int start(){return state.lo;}
    int end(){return state.hi;}
  }
  private static final class Frame {
    final String text;
    final int anchor,head,lo,hi;
    Frame(String s,int a,int h){
      text=s;anchor=a;head=h;lo=Math.min(a,h);hi=Math.max(a,h);
    }
    boolean range(int a,int b){return lo==Math.min(a,b)&&hi==Math.max(a,b);}
  }
  // Kept only for the lifetime of a drag or explicitly requested voice replacement.
  static final class Selection {
    private final InputConnection owner;
    private final Frame original;
    private Selection(InputConnection ic,Frame f){owner=ic;original=f;}
    boolean range(int a,int b){return original.lo!=original.hi&&original.range(a,b);}
    boolean matches(InputConnection ic){
      Frame f=unchanged(ic);
      return f!=null&&range(f.anchor,f.head);
    }
    private Frame unchanged(InputConnection ic){
      Frame f=owner==ic?read(ic):null;
      return f!=null&&original.text.equals(f.text)?f:null;
    }
    boolean finish(InputConnection ic,boolean cancel){
      Frame f=unchanged(ic);
      if(f==null)return false;
      if(!cancel)return f.lo!=f.hi;
      if(f.anchor!=original.anchor||f.head!=original.head){
        try{ic.setSelection(original.anchor,original.head);}catch(RuntimeException ignored){}
      }
      return false;
    }
    void extend(InputConnection ic,int steps){
      Frame f=unchanged(ic);
      if(f==null||f.anchor!=original.anchor&&f.head!=original.anchor)return;
      int at=f.anchor==original.anchor?f.head:f.anchor;
      BreakIterator chars=characters(f.text);
      for(int n=0;n<Math.abs(steps);n++){
        int next=steps>0?chars.following(at):chars.preceding(at);
        if(next==BreakIterator.DONE)break;
        at=next;
      }
      try{ic.setSelection(original.anchor,at);}catch(RuntimeException ignored){}
    }
    String replacementText(String spoken){
      String text=original.text;
      int lo=original.lo,hi=original.hi;
      while(lo<hi&&space(text.codePointAt(lo)))lo++;
      while(hi>lo&&space(text.codePointBefore(hi)))hi--;
      if(lo==hi)return spoken;
      if(hi<text.length()&&".!?…".indexOf(text.charAt(hi))>=0&&spoken.endsWith("."))
        spoken=spoken.substring(0,spoken.length()-1);
      return spoken.trim().isEmpty()?"":text.substring(original.lo,lo)+spoken+text.substring(hi,original.hi);
    }
  }
  static Selection selection(InputConnection ic){
    Frame f=read(ic);
    return f==null?null:new Selection(ic,f);
  }
  private static final class Step {
    final Frame before,after;
    final int start,tail;
    int proposedAt=-1;
    String[] proposals;
    Step(Frame before,Frame after,int start,int tail){
      this.before=before;this.after=after;this.start=start;this.tail=tail;
    }
  }

  void reset(){
    committedCursor=-1;
    generation++;past.clear();future.clear();owner=null;swipe=null;extend=false;swipeArmed=false;
  }
  private void bind(InputConnection ic){
    if(owner!=ic){reset();owner=ic;}
  }
  boolean canUndo(){return !past.isEmpty();}
  boolean canRedo(){return !future.isEmpty();}
  boolean selecting(){return extend;}
  boolean swiping(){return swipe!=null;}
  void stopSelecting(){extend=false;}
  void startSelecting(InputConnection ic){bind(ic);extend=true;}

  private static boolean boundary(String s,int i){
    return i>=0&&i<=s.length()&&(i==0||i==s.length()
        ||!Character.isLowSurrogate(s.charAt(i))||!Character.isHighSurrogate(s.charAt(i-1)));
  }
  private static Frame frame(CharSequence value,int a,int b){
    if(value==null||value.length()>LIMIT)return null;
    String s=value.toString();
    return boundary(s,a)&&boundary(s,b)?new Frame(s,a,b):null;
  }
  // Selection updates from InputMethodService can lag a commit. Prefer one synchronous
  // snapshot with absolute positions; never infer offsets from a truncated prefix.
  private static Frame read(InputConnection ic){
    if(ic==null)return null;
    try{
      ExtractedTextRequest req=new ExtractedTextRequest();
      req.hintMaxChars=LIMIT+1;
      ExtractedText e=ic.getExtractedText(req,0);
      if(e!=null&&e.text!=null&&e.startOffset==0&&e.partialStartOffset<=0&&e.partialEndOffset<=0)
        return frame(e.text,e.selectionStart,e.selectionEnd);
      if(ic instanceof BaseInputConnection){
        Editable ed=((BaseInputConnection)ic).getEditable();
        if(ed!=null)return frame(ed,android.text.Selection.getSelectionStart(ed),android.text.Selection.getSelectionEnd(ed));
      }
      if(Build.VERSION.SDK_INT>=31){
        SurroundingText s=ic.getSurroundingText(LIMIT+1,LIMIT+1,0);
        if(s!=null&&s.getOffset()==0)
          return frame(s.getText(),s.getSelectionStart(),s.getSelectionEnd());
      }
    }catch(RuntimeException ignored){/* Editor already disconnected. */}
    return null;
  }

  Mark before(InputConnection ic,int from,int to){
    bind(ic);swipe=null;extend=false;
    Frame state=read(ic);
    if(state==null){reset();return null;}
    return new Mark(state,generation);
  }
  // An editor may refuse absolute selections or apply its own formatting.
  // Never reuse a previous dictation's offsets without verifying the field.
  boolean canInsertVoice(InputConnection ic,Mark baseline,int at,int to,int length){
    if(baseline==null||owner!=ic||baseline.generation!=generation||!baseline.state.range(at,to)
        ||baseline.state.text.length()-(to-at)+length>LIMIT)return false;
    Frame before=read(ic);
    return before!=null&&before.range(at,to)&&before.text.equals(baseline.state.text);
  }
  Mark voiceAnchor(InputConnection ic,int at,String inserted){
    if(ic==null||owner!=ic||at<0)return null;
    Frame f=read(ic);
    return f!=null&&f.range(at+inserted.length(),at+inserted.length())&&
        f.text.startsWith(inserted,at)?new Mark(f,generation):null;
  }
  Mark reviseVoice(InputConnection ic,Mark mark,int at,String from,String to){
    if(mark==null||owner!=ic||mark.generation!=generation||from.isEmpty()||to.isEmpty())return null;
    Frame now=read(ic);int end=at+from.length();
    if(now==null||now.lo!=now.hi||!now.range(mark.start(),mark.end())||!now.text.equals(mark.state.text)||
        end>now.lo||!boundary(now.text,at)||!boundary(now.text,end)||!now.text.startsWith(from,at))return null;
    String expected=now.text.substring(0,at)+to+now.text.substring(end);
    int caret=now.lo+to.length()-from.length();
    if(expected.length()>LIMIT||!apply(ic,now,at,end,to,caret,caret,expected))return null;
    Frame after=read(ic);
    if(owner!=ic||generation!=mark.generation||after==null||!after.text.equals(expected))return null;
    if(!past.isEmpty()&&!past.peekLast().after.text.equals(now.text))past.clear();
    future.clear();
    if(past.size()==STEPS)past.removeFirst();
    past.addLast(new Step(now,after,at,now.text.length()-end));
    committedCursor=caret;extend=false;
    return new Mark(after,generation);
  }

  void record(InputConnection ic,Mark mark){
    if(mark!=null)record(ic,mark,mark.state.hi);
  }
  private void record(InputConnection ic,Mark mark,int changedEnd){
    if(mark==null||mark.generation!=generation||owner!=ic)return;
    Frame a=mark.state,b=read(ic);
    if(b==null){reset();return;}
    if(a.text.equals(b.text))return;
    committedCursor=b.lo==b.hi?b.hi:-1;
    // A word selected from the toolbar can extend beyond the original caret.
    // Refuse to memorize arbitrary editor-side replacements elsewhere in the field.
    int tail=a.text.length()-changedEnd;
    int end=b.text.length()-tail;
    if(!boundary(b.text,end)||!a.text.regionMatches(changedEnd,b.text,end,tail)){
      reset();return;
    }
    int p=0,limit=Math.min(a.lo,end);
    while(p<limit&&a.text.charAt(p)==b.text.charAt(p))p++;
    while(p>0&&(!boundary(a.text,p)||!boundary(b.text,p)))p--;
    if(!past.isEmpty()&&!past.peekLast().after.text.equals(a.text))past.clear();
    future.clear();
    if(past.size()==STEPS)past.removeFirst();
    past.addLast(new Step(a,b,p,tail));
    extend=false;
  }

  boolean internalMove(int cursor){
    boolean result=cursor>=0&&cursor==committedCursor;
    committedCursor=-1;return result;
  }
  Object lastChange(){return past.peekLast();}
  static RetapWord wordAt(InputConnection ic,int pos){
    Frame f=read(ic);
    return f==null||!f.range(pos,pos)?null:RetapWord.at(f.text,pos);
  }
  boolean correctWord(InputConnection ic,RetapWord word,String replacement){
    if(ic==null||swipe!=null||word==null||replacement.isEmpty()||replacement.equals(word.raw))return false;
    bind(ic);
    Frame f=read(ic);
    if(f==null||!f.range(word.cursor,word.cursor)||!word.same(RetapWord.at(f.text,f.head)))return false;
    String expected=f.text.substring(0,word.start)+replacement+f.text.substring(word.end);
    if(expected.length()>LIMIT)return false;
    int cursor=word.start+replacement.length();
    Mark m=new Mark(f,generation);
    if(!apply(ic,f,word.start,word.end,replacement,cursor,cursor,expected))return false;
    record(ic,m,word.end);
    return true;
  }
  // Keep the original alternatives only as long as their undo step is alive.
  void rememberChoices(InputConnection ic,String word,String[] choices){
    Step step=past.peekLast();
    if(step==null||owner!=ic||choices==null||choices.length==0)return;
    Frame f=step.after;
    int start=f.head-word.length();
    if(start<0||f.head!=f.anchor||f.head!=f.text.length()-step.tail||
        !f.text.regionMatches(start,word,0,word.length()))return;
    step.proposedAt=start;step.proposals=choices.clone();
  }
  String[] recall(InputConnection ic,RetapWord word){
    if(ic!=owner||past.isEmpty())return new String[0];
    int start=word.start,end=word.end;
    for(java.util.Iterator<Step> it=past.descendingIterator();it.hasNext();){
      Step op=it.next();
      if(end>op.after.text.length()||!op.after.text.regionMatches(start,word.raw,0,end-start))break;
      if(op.proposals!=null&&op.proposedAt==start&&op.after.head==end)return op.proposals.clone();
      if(op.start>=end)continue;
      if(op.after.text.length()-op.tail>start)break;
      int delta=op.before.text.length()-op.after.text.length();
      start+=delta;end+=delta;
    }
    return new String[0];
  }
  boolean undo(InputConnection ic){return replay(ic,false);}
  boolean redo(InputConnection ic){return replay(ic,true);}
  private boolean replay(InputConnection ic,boolean redo){
    if(ic==null||ic!=owner||swipe!=null)return false;
    ArrayDeque<Step> source=redo?future:past,target=redo?past:future;
    Step op=source.peekLast();
    if(op==null)return false;
    Frame expected=redo?op.before:op.after,dest=redo?op.after:op.before;
    Frame current=read(ic);
    if(current==null||!current.text.equals(expected.text)){reset();return false;}
    int stop=expected.text.length()-op.tail;
    String replacement=dest.text.substring(op.start,dest.text.length()-op.tail);
    int serial=generation;
    boolean success=apply(ic,current,op.start,stop,replacement,dest.anchor,dest.head,dest.text);
    if(serial!=generation||owner!=ic)return false;
    if(!success){reset();return false;}
    source.removeLast();target.addLast(op);extend=false;
    committedCursor=dest.lo==dest.hi?dest.hi:-1;
    return true;
  }

  // Never send a replacement without observing the exact selection and original text.
  // Edit only the changed range to preserve spans and editor metadata elsewhere.
  private boolean apply(InputConnection ic,Frame current,int from,int to,String replacement,
      int finalAnchor,int finalHead,String expected){
    int serial=generation;
    try{
      ic.beginBatchEdit();
      try{
        ic.finishComposingText();
        if(owner!=ic||generation!=serial||!ic.setSelection(from,to))return false;
        Frame selected=read(ic);
        if(selected==null||owner!=ic||generation!=serial||!selected.range(from,to)
            ||!selected.text.equals(current.text))return false;
        if(!ic.commitText(replacement,1)){
          if(owner==ic&&serial==generation)ic.setSelection(current.anchor,current.head);
          return false;
        }
        if(owner!=ic||serial!=generation)return false;
        if(finalAnchor!=from+replacement.length()||finalHead!=finalAnchor)
          ic.setSelection(finalAnchor,finalHead);
      }finally{ic.endBatchEdit();}
      Frame check=read(ic);
      return owner==ic&&serial==generation&&check!=null&&check.text.equals(expected);
    }catch(RuntimeException ignored){return false;}
  }

  private static BreakIterator characters(String text){
    BreakIterator b=BreakIterator.getCharacterInstance(Locale.FRANCE);b.setText(text);return b;
  }
  // The caller supplies only the short prefix immediately before the cursor.
  // Preserve ordinary backspace semantics outside emoji sequences.
  static int backspaceStart(String left){
    int end=left.length();
    if(end==0)return 0;
    int last=left.codePointBefore(end),single=end-Character.charCount(last);
    if(single==0||last<128)return single;
    int start=characters(left).preceding(end);
    return start>=0&&start<single&&UCharacter.hasBinaryProperty(left.codePointAt(start),UProperty.EMOJI)
        ?start:single;
  }
  // Each drag batch moves once. Use ICU boundaries so combining accents and emoji
  // stay whole, without storing the surrounding text in the edit history.
  static boolean moveCharacters(InputConnection ic,int steps){
    if(steps==0)return true;
    Frame f=null;
    int offset=0;
    try{
      if(Build.VERSION.SDK_INT>=31){
        SurroundingText s=ic.getSurroundingText(512,512,0);
        if(s!=null&&s.getOffset()>=0){
          f=frame(s.getText(),s.getSelectionStart(),s.getSelectionEnd());
          if(f!=null)offset=s.getOffset();
        }
      }
      if(f==null)f=read(ic);
      if(f==null)return false;
      boolean right=steps>0;
      int at=right?f.hi:f.lo;
      int count=Math.abs(steps)-(f.lo==f.hi?0:1);
      BreakIterator chars=characters(f.text);
      for(int i=0;i<count;i++){
        int next=right?chars.following(at):chars.preceding(at);
        if(next==BreakIterator.DONE)break;
        at=next;
      }
      if(at==f.head&&f.lo==f.hi)return true;
      int dest=offset+at;
      return dest>=0&&ic.setSelection(dest,dest);
    }catch(RuntimeException unavailable){return false;}
  }
  private static int vertical(String text,int at,boolean down){
    int start=text.lastIndexOf('\n',at-1)+1;
    int next=text.indexOf('\n',at);
    if(down&&next<0)return text.length();
    if(!down&&start==0)return 0;
    int dest=down?next+1:text.lastIndexOf('\n',start-2)+1;
    int stop=down?text.indexOf('\n',dest):start-1;
    if(stop<0)stop=text.length();
    if(stop>dest&&text.charAt(stop-1)=='\r')stop--;
    BreakIterator b=characters(text);
    for(int p=start;p<at&&dest<stop;){
      p=b.following(p);
      dest=Math.min(stop,b.following(dest));
      if(p==BreakIterator.DONE||dest==BreakIterator.DONE)return stop;
    }
    return dest;
  }
  private static String initial(String value){
    String s=value.toLowerCase(Locale.FRANCE);
    for(int p=0;p<s.length();){
      int cp=s.codePointAt(p),q=p+Character.charCount(cp);
      if(Character.isLetter(cp))return s.substring(0,p)+s.substring(p,q).toUpperCase(Locale.FRANCE)+s.substring(q);
      p=q;
    }
    return s;
  }
  private boolean transform(InputConnection ic,Frame f,String key){
    if(f.lo==f.hi)return false;
    String selected=f.text.substring(f.lo,f.hi);
    String value=switch(key){
      case "deleteSelection"->"";
      case "lower"->selected.toLowerCase(Locale.FRANCE);
      case "upper"->selected.toUpperCase(Locale.FRANCE);
      case "initial"->initial(selected);
      default->throw new IllegalArgumentException(key);
    };
    if(value.equals(selected))return true;
    String expected=f.text.substring(0,f.lo)+value+f.text.substring(f.hi);
    if(expected.length()>LIMIT)return false;
    int right=f.lo+value.length();
    Mark m=new Mark(f,generation);
    if(!apply(ic,f,f.lo,f.hi,value,f.anchor==f.lo?f.lo:right,f.head==f.lo?f.lo:right,expected))return false;
    record(ic,m);return true;
  }
  boolean action(InputConnection ic,String key,int from,int to){
    if(ic==null)return false;
    bind(ic);
    if(swipe!=null)return false;
    Frame f=read(ic);
    if(f==null)return false;
    try{
      int next=f.head;
      switch(key){
        case "select":extend=!extend;return true;
        case "all":extend=false;return ic.setSelection(0,f.text.length());
        case "deleteSelection":case "lower":case "upper":case "initial":
          return transform(ic,f,key);
        case "copy":
          return f.lo!=f.hi&&ic.performContextMenuAction(android.R.id.copy);
        case "cut":
          if(f.lo==f.hi)return false;
          Mark mark=new Mark(f,generation);
          if(!ic.performContextMenuAction(android.R.id.cut))return false;
          record(ic,mark);extend=false;return true;
        case "home":next=0;break;
        case "end":next=f.text.length();break;
        case "left":
          if(!extend&&f.lo!=f.hi)next=f.lo;
          else if(f.head>0)next=characters(f.text).preceding(f.head);
          break;
        case "right":
          if(!extend&&f.lo!=f.hi)next=f.hi;
          else if(f.head<f.text.length())next=characters(f.text).following(f.head);
          break;
        case "up":next=vertical(f.text,f.head,false);break;
        case "down":next=vertical(f.text,f.head,true);break;
        default:return false;
      }
      return next>=0&&ic.setSelection(extend?f.anchor:next,next);
    }catch(RuntimeException ignored){return false;}
  }

  private static boolean space(int cp){return Character.isWhitespace(cp)||Character.isSpaceChar(cp);}
  private static boolean word(int cp){return Character.isLetterOrDigit(cp)||cp=='_';}
  private static int previous(String s,int end,BreakIterator b){
    int i=end;
    while(i>0){
      int p=b.preceding(i),cp=s.codePointAt(p);
      if(cp=='\r'||cp=='\n')return i==end?p:i;
      if(!space(cp))break;
      i=p;
    }
    if(i==0)return 0;
    int p=b.preceding(i);
    while(p>=0&&".,;:!?…»)]}".indexOf(s.codePointAt(p))>=0){
      i=p;p=i>0?b.preceding(i):-1;
    }
    if(p<0)return 0;
    if(!word(s.codePointAt(p)))return i==end||!space(s.codePointAt(p))?p:i;
    i=p;
    while(i>0){
      p=b.preceding(i);
      int cp=s.codePointAt(p);
      if(word(cp)){i=p;continue;}
      if(p>0&&"’'-".indexOf(cp)>=0){
        int left=b.preceding(p);
        if(word(s.codePointAt(left))){i=left;continue;}
      }
      break;
    }
    return i;
  }
  boolean preview(InputConnection ic,int from,int to,int words){
    if(ic==null)return false;
    bind(ic);
    Frame f=read(ic);
    if(f==null){swipe=null;return false;}
    if(swipe==null){
      swipe=f;swipeStart=f.lo;swipeEnd=f.hi;extend=false;
    }else if(!f.text.equals(swipe.text)||!f.range(swipeStart,swipeEnd)){
      swipe=null;return false;
    }
    int p=swipe.lo;
    int count=words-(swipe.lo==swipe.hi?0:1);
    BreakIterator b=characters(swipe.text);
    for(int j=0;j<count&&p>0;j++)p=previous(swipe.text,p,b);
    int start=words>0?p:swipe.anchor,end=words>0?swipe.hi:swipe.head;
    try{
      if(!ic.setSelection(start,end)){swipe=null;return false;}
      swipeStart=start;swipeEnd=end;swipeArmed=words>0;
      return true;
    }catch(RuntimeException ignored){swipe=null;return false;}
  }
  boolean finishSwipe(InputConnection ic,boolean commit){
    Frame original=swipe;
    swipe=null;
    if(original==null||ic==null||owner!=ic)return false;
    Frame f=read(ic);
    if(f==null||!f.text.equals(original.text)||!f.range(swipeStart,swipeEnd))return false;
    if(!commit||!swipeArmed||f.lo==f.hi){
      try{return ic.setSelection(original.anchor,original.head);}
      catch(RuntimeException ignored){return false;}
    }
    Mark mark=new Mark(original,generation);
    String expected=f.text.substring(0,f.lo)+f.text.substring(f.hi);
    if(!apply(ic,f,f.lo,f.hi,"",f.lo,f.lo,expected))return false;
    record(ic,mark);
    return true;
  }
}
