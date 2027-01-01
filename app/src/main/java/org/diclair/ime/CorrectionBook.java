package org.diclair.ime;

import java.util.*;
import java.util.regex.*;

/** Session-local ranges for tokens inserted by this IME. No surrounding editor text. */
final class CorrectionBook {
  interface FinalWord {void accept(int offset,String original,String after);}
  interface Sink {void outcome(String id,boolean voice,String original,String after,String status);}
  private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{M}]+(?:[-’'][\\p{L}\\p{M}]+)*");
  static boolean allowed(int type,int flags){
    if(EditorRules.protectedField(type)||(flags&0x01000000)!=0)return false; // IME_FLAG_NO_PERSONALIZED_LEARNING
    int v=type&0xff0;
    return v==0||v==0x40||v==0x50||v==0xa0||v==0xb0;
  }
  private static class Token{
    String id,original,text,status="no_correction_observed";
    int start,offset;
    FinalWord listener;
    boolean voice,dirty,reported;
    Token(String i,int a,String s,boolean v){id=i;start=a;original=text=s;voice=v;}
    int end(){return start+text.length();}
  }
  private final List<Token> tokens=new ArrayList<>();
  private final Sink out;
  CorrectionBook(Sink sink){out=sink;}
  private void add(Token t){
    if(tokens.size()>=1536)flush(tokens.remove(0));
    tokens.add(t);
  }
  void gesture(String id,int start,String word){
    if(start<0||word.length()>60){out.outcome(id,false,"","","unknown");return;}
    add(new Token(id,start,word,false));
  }
  boolean watching(){for(Token t:tokens)if(t.listener!=null)return true;return false;}
  void voice(String session,int at,String inserted){voice(session,at,inserted,null);}
  void voice(String session,int at,String inserted,FinalWord listener){
    if(at<0)return;
    Matcher m=WORD.matcher(inserted);
    while(m.find())if(m.end()-m.start()<=60){
      if((m.start()>0&&Character.isDigit(inserted.charAt(m.start()-1)))||
        (m.end()<inserted.length()&&Character.isDigit(inserted.charAt(m.end()))))continue;
      Token token=new Token(session+"-"+m.start(),at+m.start(),m.group(),true);
      token.listener=listener;token.offset=m.start();add(token);
    }
  }
  private void flush(Token t){
    if((!t.voice&&!t.reported)||t.dirty){
      out.outcome(t.id,t.voice,t.original,t.text,t.status);
      t.reported=true;t.dirty=false;
    }
  }
  void checkpoint(){for(Token t:tokens)flush(t);}
  void finish(){
    checkpoint();
    for(Token t:tokens)if(t.listener!=null&&("suggestion".equals(t.status)||"manual".equals(t.status)))
      t.listener.accept(t.offset,t.original,t.text);
    tokens.clear();
  }
  void invalidate(){
    for(Token t:tokens){
      if(!t.voice&&!t.reported&&!t.dirty)t.status="unknown";
      flush(t);
    }
    tokens.clear();
  }
  static boolean piece(String s){return s.length()<=60&&s.matches("[\\p{L}\\p{M}’'\\-]*");}
  private static void set(Token t,String next,String method){
    t.text=next;t.dirty=true;
    t.status=next.isEmpty()?"deleted":next.equals(t.original)?
        ("suggestion".equals(method)?"confirmed":"restored"):method;
  }
  void confirm(String id){
    for(Token t:tokens)if(t.id.equals(id)){set(t,t.text,"suggestion");flush(t);return;}
  }
  // [left,right) is the committed replacement range before the edit.
  void edit(int left,int right,String value,String method){
    if(left<0||right<left){invalidate();return;}
    int change=value.length()-(right-left);
    for(Iterator<Token> it=tokens.iterator();it.hasNext();){
      Token t=it.next();
      int a=t.start,b=t.end();
      if(right<a||right==a&&left<a){t.start+=change;continue;}
      if(left>b)continue;
      // Replacing a trailing separator never changes the word to its left.
      if(left==b&&right>left&&a!=b){flush(t);continue;}
      if(left==right&&left==b&&a!=b&&(!piece(value)||method.equals("glide"))){flush(t);continue;}
      if(left==right&&left==a&&a!=b&&!piece(value)){t.start+=change;continue;}
      if(a==b&&left==a&&right==a&&!piece(value)){
        if(method.equals("glide")&&FrenchSpacing.padded(value)&&piece(value.substring(1))){
          t.start++;set(t,value.substring(1),method);continue;
        }
        flush(t);it.remove();continue;
      }
      if(left>=a&&right<=b&&piece(value)){
        String next=t.text.substring(0,left-a)+value+t.text.substring(right-a);
        if(next.length()<=60){set(t,next,method);continue;}
      }
      if(left<=a&&right>=b&&a-left<=1&&b==right&&piece(FrenchSpacing.bare(value))){
        String next=FrenchSpacing.bare(value);t.start=left+value.indexOf(next);
        set(t,next,method);continue;
      }
      if(!t.voice){t.status="ambiguous";t.dirty=true;}
      flush(t);it.remove();
    }
  }
}
