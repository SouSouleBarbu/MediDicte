package org.diclair.ime;

import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import java.util.*;

final class Azerty extends View {
  interface Host {
    void action(String value);
    void glide(float[] coords,int shift);
    default void manage(String word){}
    default boolean beginSelection(){return false;}
    default void endSelection(boolean cancel){}
    default void cursor(boolean vertical,int steps){
      String direction=vertical?(steps<0?"up":"down"):(steps<0?"left":"right");
      for(int i=0;i<Math.abs(steps);i++)action(direction);
    }
  }
  static final int HOLD_MS=200;
  static final int DELETE_HOLD_MS=400;
  private static final float WIDE_EDGE=77;
  private static final float CHOICE_LEFT=120,CHOICE_RIGHT=936;
  static final String[] ABC={"azertyuiop","qsdfghjklm","wxcvbn'"};
  static final String[] ALT={"%\\|=[]<>{}","@#€_&-+()/","*\"':;!?"};
  final Host host;
  final EmojiPanel emoji;
  final SharedPreferences prefs;
  private final TouchStore touch;
  private boolean adaptField;
  final int paper,key,ink,muted,extra,accent,deep,line,glow;
  final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  final Paint letters=new Paint(Paint.ANTI_ALIAS_FLAG);
  final ArrayList<Key> keys=new ArrayList<>();
  final Path path=new Path();
  final float[] points=new float[12000];
  String[] suggestions={};
  String note="";
  boolean learning,warn,dragging,held,repeat,sliding,privateMode;
  int mode,shift,count,action,popupIndex,popupDefault;
  EditorMode layout=EditorMode.TEXT;
  private boolean signedNumber,decimalNumber,textCode,codeLetters;
  private static final int SHORTCUT=4,TOOL=5;
  private static final String[] WEB_KEYS={"https://",".fr",".com"};
  private static final String[] MAIL_KEYS={"domain:gmail.com","domain:orange.fr","domain:outlook.fr"};
  private int deleteWords=-1;
  final SentenceCase casing=new SentenceCase();
  final int pasteSlop;
  long downAt;
  float sx,sy,glyphRatio=1,downX,downY,edge,pitch;
  private final SpaceCursor cursor=new SpaceCursor();
  private int selectionPointer=-1;
  private boolean releasing;
  private boolean multiline;
  int navigationHeight;
  Key pressed;
  String popup="";
  float popX,popY,popW,popH;
  private static final String PUNCTUATION="&%+·\"_"+";/-:'@"+"()#!,?";
  private static final int COLS=6,ROWS=3;
  private boolean punctuation;
  static final class Key {
    final String title,hint;
    final RectF rect;
    final int kind;
    Key(String t,String h,float x,float y,float w,float height,int k){
      title=t;hint=h;rect=new RectF(x,y,x+w,y+height);kind=k;
    }
  }
  Azerty(Context c,Host h) {
    super(c);host=h;prefs=c.getSharedPreferences("azerty",0);
    touch=new TouchStore(c);
    pasteSlop=ViewConfiguration.get(c).getScaledTouchSlop();
    boolean dark=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
    paper=dark?0xff11212b:0xffe1edf4;key=dark?0xff293e4a:Color.WHITE;
    ink=dark?0xfff0f8ff:0xff162f43;muted=dark?0xffacc7d7:0xff46677b;
    extra=dark?0xff304f5a:0xffc0dce5;accent=dark?0xff83e5d6:0xff006b65;
    deep=dark?0xff094b48:0xff004d4c;line=dark?0xff1a2e3b:0xffcbdce5;glow=dark?0xff3d6c73:0xffa4ded9;
    emoji=new EmojiPanel(this);
    setBackgroundColor(paper);
    letters.setTextAlign(Paint.Align.CENTER);setClickable(true);
    setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
    setContentDescription("Clavier français AZERTY, glissement et dictée");
    Glide.prepare(c,()->{if(isAttachedToWindow())invalidate();});
  }
  void start(EditorInfo f,boolean restricted){
    cancelTouch();touch.flush();
    layout=f==null?EditorMode.TEXT:EditorMode.detect(f);
    multiline=layout==EditorMode.TEXT&&f!=null&&(f.inputType&InputType.TYPE_TEXT_FLAG_MULTI_LINE)!=0;
    textCode=layout==EditorMode.OTP&&(f.inputType&InputType.TYPE_MASK_CLASS)==InputType.TYPE_CLASS_TEXT;
    codeLetters=false;
    signedNumber=layout==EditorMode.NUMBER&&layout.signed(f);
    decimalNumber=layout==EditorMode.NUMBER&&layout.decimal(f);
    privateMode=restricted||layout!=EditorMode.TEXT;
    adaptField=!privateMode&&TouchStore.allowed(f);
    learning=!privateMode&&f!=null&&CorrectionBook.allowed(f.inputType,f.imeOptions)&&Journal.prefs(getContext()).getBoolean("on",false);
    emoji.start(!privateMode&&f!=null&&CorrectionBook.allowed(f.inputType,f.imeOptions)&&
        (f.inputType&InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)==0&&!"org.diclair.ime.literal".equals(f.privateImeOptions));
    mode=0;casing.reset();shift=0;
    setContentDescription(switch(layout){
      case TEXT->"Clavier français AZERTY, glissement et dictée";
      case URL->"Clavier pour adresses web";
      case EMAIL->"Clavier pour adresses e-mail";
      default->"Clavier · "+header();
    });
    action=f==null||(f.imeOptions&EditorInfo.IME_FLAG_NO_ENTER_ACTION)!=0?EditorInfo.IME_ACTION_NONE:f.imeOptions&EditorInfo.IME_MASK_ACTION;
    setChoices(new String[0],false);build();
  }
  private boolean predicting;
  void setPredictions(String[] words){
    setChoices(words,false);predicting=true;invalidate();
  }
  void setChoices(String[] words,boolean uncertain){
    predicting=false;
    if(layout!=EditorMode.TEXT&&words.length!=0)words=new String[0];
    // A delayed prediction must not change the word under a finger that's already down.
    if(pressed!=null&&pressed.title.startsWith("choice")&&!Arrays.equals(suggestions,words))cancelTouch();
    suggestions=words;warn=uncertain;note="";invalidate();
  }
  void notice(String s){note=s;invalidate();removeCallbacks(clear);postDelayed(clear,2000);}
  final Runnable clear=()->{note="";invalidate();};
  void updateCase(boolean automatic){
    casing.update(automatic&&layout==EditorMode.TEXT);
    if(shift!=casing.mode()){shift=casing.mode();build();}
  }
  void consumeCase(){casing.consumed();updateCase(false);}
  @Override protected void onMeasure(int ws,int hs){
    int w=MeasureSpec.getSize(ws);float density=getResources().getDisplayMetrics().density;
    float scale=Math.min(w/1080f,density/2.625f);
    int h=ImeEdges.boardHeight(scale,density,getResources().getDisplayMetrics().heightPixels,navigationHeight);
    setMeasuredDimension(w,resolveSize(h,hs));
  }
  @Override protected void onSizeChanged(int w,int h,int ow,int oh){
    sx=w/1080f;
    float scale=Math.min(sx,getResources().getDisplayMetrics().density/2.625f);
    sy=Math.min(scale,h/914f);
    // Let the hit grid span the screen, but keep glyphs and icons undistorted.
    glyphRatio=sx>0?sy/sx:1;
    int y0=Math.max(0,(int)(268*sy)),y1=Math.min(h,(int)Math.ceil(746*sy));
    int strip=Math.min(w/2,Math.round(52*getResources().getDisplayMetrics().density));
    setSystemGestureExclusionRects(Arrays.asList(new Rect(0,y0,strip,y1),new Rect(w-strip,y0,w,y1)));
    build();
  }
  float pos(float col){return edge+col*pitch+7;}
  void add(String k,String hint,float col,float units,float y,float h,int type){
    keys.add(new Key(k,hint,pos(col),y,pitch*units-14,h,type));
  }
  String part(String s,int i){return s.substring(i,i+1);}
  void row(String data,String hints,int start,float y,float h){
    int i=0;
    for(int cp:data.codePoints().toArray()){
      String k=new String(Character.toChars(cp));
      if(mode==0&&shift>0)k=k.toUpperCase(Locale.FRANCE);
      add(k,i<hints.length()?part(hints,i):"",start==0?i:i+1.5f,1,y,h,0);i++;
    }
  }
  private String header(){
    return switch(layout){
      case PHONE->"Téléphone";
      case NUMBER->decimalNumber?"Nombre décimal":"Nombre entier";
      case DATE->"Date";
      case TIME->"Heure";
      case DATETIME->"Date et heure";
      case PIN->"Code PIN";
      case PASSWORD->"Mot de passe";
      case OTP->"Code de vérification";
      default->"";
    };
  }
  private boolean showingPad(){return layout.keypad()&&!codeLetters;}
  private void shortcuts(){
    // Same geometry drives both rendering and hit-testing, including the toolbar.
    add("picker","",0,1.1f,12,108,TOOL);
    if(textCode)add(codeLetters?"123":"ABC","",8.65f,1.35f,12,108,SHORTCUT);
    else if(!layout.sensitive())add("paste","",8.9f,1.1f,12,108,TOOL);
    if(layout==EditorMode.EMAIL||layout==EditorMode.URL){
      String[] choices=layout==EditorMode.EMAIL?MAIL_KEYS:WEB_KEYS;
      for(int i=0;i<choices.length;i++)add(choices[i],"",1.1f+2.6f*i,2.6f,12,108,SHORTCUT);
    }
  }
  private void keypadKey(String label,float col,float units,int row,int rows,int kind){
    add(label,"",col,units,148+189.5f*row,189.5f*rows-20,kind);
  }
  private void keypad(){
    // The bottom of every keypad lines up with the AZERTY return key (y=886).
    boolean compact=layout==EditorMode.OTP||layout==EditorMode.PIN||
        layout==EditorMode.NUMBER&&!signedNumber&&!decimalNumber;
    float w=compact?10/3f:2.6f;
    for(int i=0;i<9;i++)keypadKey(Integer.toString(i+1),(i%3)*w,w,i/3,1,0);
    keypadKey("0",w,w,3,1,0);
    if(compact){
      keypadKey("del",0,w,3,1,1);
      keypadKey("return",2*w,w,3,1,3);
      return;
    }
    String left,right,upper=null,lower=null;
    switch(layout){
      case PHONE->{left="*";right="#";upper="+";}
      case DATE->{left="/";right="-";}
      case TIME->{left=":";right="00";}
      case DATETIME->{left="/";right=":";upper="-";lower="space";}
      default->{
        left=decimalNumber?",":"-";right=decimalNumber?".":"+";
        if(decimalNumber&&signedNumber){upper="-";lower="+";}
      }
    }
    keypadKey(left,0,w,3,1,1);keypadKey(right,2*w,w,3,1,1);
    float side=3*w,span=10-side;
    keypadKey("del",side,span,0,upper==null?2:1,1);
    if(upper!=null)keypadKey(upper,side,span,1,1,1);
    if(lower!=null)keypadKey(lower,side,span,2,1,1);
    keypadKey("return",side,span,lower==null?2:3,lower==null?2:1,3);
  }
  void build(){
    keys.clear();
    float inset=sx>0?Math.min(24,Math.round(3*getResources().getDisplayMetrics().density)/sx):0;
    edge=prefs.getBoolean("wide",false)?WIDE_EDGE:5+inset; pitch=(1080-2*edge)/10;
    if(mode==3){emoji.arrange();invalidate();return;}
    if(layout!=EditorMode.TEXT)shortcuts();
    if(showingPad()){keypad();invalidate();return;}
    if(mode==0){
      row("1234567890","",0,148,122);
      row(ABC[0],ALT[0],0,291,129);
      row(ABC[1],ALT[1],0,443,130);
      row(ABC[2],ALT[2],1,596,130);
      add("shift","",0,1.5f,596,130,1);
    }else{
      String[] lines=mode==1?new String[]{"1234567890",ALT[1],ALT[2]}:
        mode==2?new String[]{ALT[0],"~^\u0060±×÷°µ§©","…«»≤≥→‰"}:
        new String[]{"1234567890","+-×÷=%,.:/","(-)°µ²³"};
      row(lines[0],"",0,148,150);row(lines[1],"",0,348,150);row(lines[2],"",1,548,151);
      add(mode==1?"=\\<":"?123","",0,1.5f,548,151,1);
    }
    add("del","",8.5f,1.5f,mode==0?596:548,mode==0?130:151,1);
    add(mode==0?"?123":"ABC","",0,1.5f,749,137,2);
    if(layout==EditorMode.EMAIL||layout==EditorMode.URL){
      add(layout==EditorMode.EMAIL?"@":"/","",1.5f,1,749,137,1);
      add("_","",2.5f,1,749,137,0);
      add("space","",3.5f,3,749,137,0);
      add("-","",6.5f,1,749,137,0);
    }else{
      add(",","",1.5f,1,749,137,1);
      add(layout.sensitive()?"_":mode==0?"smile":"pad","",2.5f,1,749,137,0);
      add("space","",3.5f,4,749,137,0);
    }
    add(".","",7.5f,1,749,137,1);
    add("return","",8.5f,1.5f,749,137,3);invalidate();
  }
  void text(Canvas c,String s,float x,float y,float size,int color,float width,boolean bold){
    letters.setColor(color);letters.setTypeface(bold?Typeface.create("sans-serif-medium",0):Typeface.DEFAULT);
    letters.setTextSize(size);float real=letters.measureText(s);
    if(real*glyphRatio>width)letters.setTextSize(size*width/(real*glyphRatio));
    if(glyphRatio!=1){c.save();c.scale(glyphRatio,1,x,y);}
    c.drawText(s,x,y-(letters.ascent()+letters.descent())*.5f,letters);
    if(glyphRatio!=1)c.restore();
  }
  void fill(Canvas c,RectF rect,float radius,int color){
    p.setColor(color);p.setStyle(Paint.Style.FILL);c.drawRoundRect(rect,radius,radius,p);
  }
  void stroke(int color,float width){
    p.setStrokeWidth(width);p.setColor(color);p.setStyle(Paint.Style.STROKE);
    p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
  }
  void lines(Canvas c,float... xy){Path a=new Path();a.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)a.lineTo(xy[i],xy[i+1]);c.drawPath(a,p);}
  void icon(Canvas c,String k,float x,float y,int color){
    if(k.equals("pad")){
      text(c,"1 2",x,y-14,31,color,64,true);text(c,"3 4",x,y+15,31,color,64,true);return;
    }
    c.save();c.translate(x,y);c.scale(glyphRatio,1);stroke(color,5.4f);
    switch(k){
      case "shift":lines(c,0,-26,27,3,13,3,13,23,-13,23,-13,3,-27,3,0,-26);if(shift>0){p.setStyle(Paint.Style.FILL);c.drawRect(-10,1,10,21,p);if(shift==2)c.drawRect(-15,30,15,35,p);}break;
      case "del":lines(c,-32,0,-15,-24,29,-24,29,24,-15,24,-32,0);lines(c,-4,-9,14,9);lines(c,-4,9,14,-9);break;
      case "smile":c.drawCircle(0,0,24,p);p.setStrokeWidth(7);c.drawPoint(-8,-6,p);c.drawPoint(8,-6,p);p.setStrokeWidth(4);c.drawArc(-12,-7,12,12,18,144,false,p);break;
      case "return":
        if(action==EditorInfo.IME_ACTION_SEARCH){c.drawCircle(-5,-5,18,p);lines(c,9,9,25,25);}
        else if(action==EditorInfo.IME_ACTION_DONE)lines(c,-22,1,-7,16,24,-16);
        else if(action==EditorInfo.IME_ACTION_GO||action==EditorInfo.IME_ACTION_SEND||action==EditorInfo.IME_ACTION_NEXT){lines(c,-24,0,24,0);lines(c,5,-18,24,0,5,18);}
        else {lines(c,24,-16,24,8,-23,8);lines(c,-9,-6,-23,8,-9,22);}break;
      case "mic":fill(c,new RectF(-8,-24,8,7),8,color);stroke(color,4.5f);c.drawArc(-17,-18,17,16,0,180,false,p);lines(c,0,16,0,24);break;
      case "picker":
        c.drawCircle(0,0,26,p);c.drawOval(-12,-26,12,26,p);lines(c,-26,0,26,0);break;
      case "lock":
        c.drawRoundRect(-19,-4,19,25,6,6,p);c.drawArc(-12,-25,12,0,180,180,false,p);
        lines(c,-12,-12,-12,-4);lines(c,12,-12,12,-4);lines(c,0,8,0,13);break;
      case "grid":for(int i=-1;i<=1;i+=2)for(int j=-1;j<=1;j+=2)fill(c,new RectF(i*13-10,j*13-10,i*13+10,j*13+10),5,color);break;
      case "left":lines(c,8,-17,-9,0,8,17);break;
      case "right":lines(c,-8,-17,9,0,-8,17);break;
      case "paste":c.drawRoundRect(-17,-18,17,22,4,4,p);fill(c,new RectF(-9,-25,9,-12),4,color);stroke(color,3);lines(c,-8,0,8,0);lines(c,-8,9,3,9);break;
      case "settings":for(int i=0;i<3;i++){float yy=i*15-15,xx=i==1?9:-9;stroke(color,4);lines(c,-19,yy,19,yy);p.setStyle(Paint.Style.FILL);c.drawCircle(xx,yy,6,p);}break;
      case "undo":lines(c,-7,-17,-21,-4,-7,9);lines(c,-21,-4,9,-4);c.drawArc(-3,-4,21,20,270,180,false,p);lines(c,9,20,-7,20);break;
    }c.restore();
  }
  static final String[] TOOLS={"grid","undo","left","right","paste","settings","mic"};
  private String toolbarAction(float x){
    if(suggestions.length==0)return TOOLS[Math.min(TOOLS.length-1,Math.max(0,Math.round((x-59)/160)))];
    if(x<CHOICE_LEFT)return "grid";
    if(x>=CHOICE_RIGHT)return "undo";
    int item=(int)((x-CHOICE_LEFT)*suggestions.length/(CHOICE_RIGHT-CHOICE_LEFT));
    return "choice"+Math.min(suggestions.length-1,item);
  }
  private void drawShortcut(Canvas c,Key k,boolean highlighted){
    RectF r=k.rect;
    float x=r.centerX(),y=r.centerY();
    if(k.kind==TOOL){
      if(highlighted){p.setColor(glow);p.setStyle(Paint.Style.FILL);c.drawOval(x-48*glyphRatio,y-48,x+48*glyphRatio,y+48,p);}
      icon(c,k.title,x,y,ink);
      return;
    }
    boolean primary=layout==EditorMode.URL&&k.title.equals("https://");
    p.setColor(highlighted?glow:primary?extra:key);p.setStyle(Paint.Style.FILL);
    c.drawRoundRect(r,54*glyphRatio,54,p);
    String label=k.title.startsWith("domain:")?k.title.substring("domain:".length()):k.title;
    text(c,label,x,y,layout==EditorMode.EMAIL?39:45,primary?accent:ink,r.width()-26*glyphRatio,primary);
  }
  @Override protected void onDraw(Canvas c){
    super.onDraw(c);if(sx<=0||sy<=0)return;c.save();c.scale(sx,sy);
    if(mode==3){emoji.draw(c);c.restore();return;}
    if(!note.isEmpty())text(c,note,540,65,41,ink,985,true);
    else if(layout!=EditorMode.TEXT){
      if(!header().isEmpty())text(c,header(),540,65,43,ink,730,true);
      if(layout.sensitive()&&!textCode)icon(c,"lock",pos(8.9f)+.55f*pitch-7,66,muted);
    }else if(suggestions.length!=0){
      icon(c,"grid",59,63,ink);
      float span=(CHOICE_RIGHT-CHOICE_LEFT)/suggestions.length;
      for(int n=0;n<suggestions.length;n++){
        if(predicting){
          if(n>0){float x=CHOICE_LEFT+n*span;fill(c,new RectF(x-1,36,x+1,92),1,extra);}
        }else if(n==0)fill(c,new RectF(CHOICE_LEFT+4,13,CHOICE_LEFT+span-4,115),44,extra);
        text(c,suggestions[n],CHOICE_LEFT+span*(n+.5f),64,44,!predicting&&n==0?accent:ink,span-33,!predicting&&n==0);
      }
      if(warn){p.setColor(accent);p.setStyle(Paint.Style.FILL);c.drawCircle(CHOICE_LEFT+29,33,7,p);}
      icon(c,"undo",1008,64,accent);
    }else{
      for(int i=0;i<7;i++){
        float x=59+i*160;
        if(i==6){
          c.save();c.scale(glyphRatio,1,x,63);fill(c,new RectF(x-45,18,x+45,108),45,accent);c.restore();
        }
        icon(c,TOOLS[i],x,63,i==6?paper:i==1?muted:ink);
      }
    }
    for(Key k:keys){
      RectF r=k.rect;float x=r.centerX(),y=r.centerY(),radius=k.kind>1?72:18;
      boolean highlighted=pressed==k&&!dragging||sliding&&k.title.equals("space")
          ||selectionPointer>=0&&k.title.equals("shift");
      if(k.kind==SHORTCUT||k.kind==TOOL){
        if(note.isEmpty())drawShortcut(c,k,highlighted);
        continue;
      }
      if(showingPad())radius=k.kind==3?62:32;
      int bg=k.kind==3?accent:k.kind!=0?extra:key, fg=k.kind==3?paper:k.kind!=0?accent:ink;
      p.setStyle(Paint.Style.FILL);p.setColor(line);
      c.save();c.translate(0,2);c.drawRoundRect(r,radius*glyphRatio,radius,p);c.restore();
      p.setColor(highlighted?glow:bg);c.drawRoundRect(r,radius*glyphRatio,radius,p);if(highlighted)fg=ink;
      if(showingPad()&&k.title.equals("space"))text(c,"Espace",x,y,43,fg,r.width()-20,false);
      else if(showingPad()&&(k.title.length()==1||k.title.equals("00"))){
        text(c,k.title,x,y-2,82,fg,r.width()-18,false);
      }else if(k.title.equals("space")&&sliding){
        String label=cursor.vertical()?(multiline?(selectionPointer>=0?"↑   Sélection   ↓":"↑   Ligne   ↓"):"Une seule ligne")
            :(selectionPointer>=0?"←   Sélection   →":"←   Curseur   →");
        text(c,label,x,y+1,32,accent,r.width()-20,true);
      }else if(k.title.equals("space"))text(c,learning?"Français · Journal actif":"Français",x,y+1,learning?26:30,learning?accent:muted,r.width()-20,false);
      else if(k.title.length()==1 || k.title.equals("ABC") || k.title.startsWith("?") || k.title.startsWith("=")||k.title.codePointAt(0)>65535){
        text(c,k.title,x,y-1,k.title.length()>2?45:70,fg,r.width()-13,false);
      }else icon(c,k.title,x,y,fg);
      if(!k.hint.isEmpty())text(c,k.hint,r.right-16,r.top+22,27,muted,28,true);
    }
    if(dragging){stroke(0xaa00988b,15);c.drawPath(path,p);}
    if(held&&punctuation)drawPunctuation(c);
    else if(held&&!popup.isEmpty()){
      fill(c,new RectF(popX-5,popY-5,popX+popW*popup.length()+5,popY+119),22,deep);
      for(int i=0;i<popup.length();i++){
        if(i==popupIndex)fill(c,new RectF(popX+i*popW,popY,popX+(i+1)*popW,popY+114),18,glow);
        text(c,part(popup,i),popX+popW*(i+.5f),popY+57,55,i==popupIndex?ink:Color.WHITE,popW-8,false);
      }
    }
    c.restore();
  }
  private void drawPunctuation(Canvas c){
    // Keep circles circular on landscape keyboards, whose touch grid is wider than its glyphs.
    float unit=popW/popH;
    float left=popX-27*unit,top=popY-27,right=popX+COLS*popW+27*unit,bottom=popY+ROWS*popH+27;
    c.drawColor((Color.red(paper)>128)?0x72ffffff:0x66000000);
    p.setStyle(Paint.Style.FILL);
    p.setColor(0x16000000);c.drawRoundRect(left-2*unit,top+3,right+2*unit,bottom+7,80*unit,80,p);
    p.setColor(key);c.drawRoundRect(left,top,right,bottom,78*unit,78,p);
    for(int i=0;i<popup.length();i++){
      float x=popX+(i%COLS+.5f)*popW,y=popY+(i/COLS+.5f)*popH;
      if(i==popupIndex){
        p.setColor(accent);c.drawOval(x-51*glyphRatio,y-51,x+51*glyphRatio,y+51,p);
      }
      text(c,part(popup,i),x,y,54,i==popupIndex?paper:ink,popW-8*glyphRatio,i==popupIndex);
    }
  }
  private void openPunctuation(){
    punctuation=held=true;popup=PUNCTUATION;
    popupDefault=popupIndex=popup.indexOf(',');
    popH=105;popW=popH*Math.max(.52f,glyphRatio);
    // The comma sits directly above the period even with wider side margins.
    popX=Math.max(36,Math.min(1044-COLS*popW,pressed.rect.centerX()-(popupIndex%COLS+.5f)*popW));
    popY=pressed.rect.top-38-ROWS*popH;
    feedback();invalidate();
  }
  private int punctuationIndex(float x,float y){
    if(y>=pressed.rect.top-10&&Math.abs(x-downX)<popW*.45f)return popupDefault;
    int col=Math.min(COLS-1,Math.max(0,(int)((x-popX)/popW)));
    int row=Math.min(ROWS-1,Math.max(0,(int)((y-popY)/popH)));
    return row*COLS+col;
  }
  Key hit(float x,float y){
    for(Key k:keys)if(x>=k.rect.left-7&&x<=k.rect.right+7&&y>=k.rect.top-12&&y<=k.rect.bottom+12)return k;
    return null;
  }
  private boolean adapting(){
    if(!adaptField||privateMode||layout!=EditorMode.TEXT||mode!=0||!prefs.getBoolean("touchAdapt",true))return false;
    if(getContext() instanceof DictationService service&&(!service.deviceReady()||service.pastedInField))return false;
    touch.select(getContext(),edge==WIDE_EDGE);
    return true;
  }
  // Decide only on key-up. Long presses, swipe samples and the drawn keys stay untouched.
  Key tapTarget(Key original,float x,float y,boolean stableTap){
    if(!isLetter(original)||!adapting())return original;
    float column=(x-edge)/pitch,dx=touch.offsetX(column),dy=touch.offsetY(column);
    if(dx!=0||dy!=0){
      Key candidate=hit(x-dx*pitch,y-dy*152.5f);
      if(candidate!=original&&isLetter(candidate))return candidate; // Never train on a predicted correction.
    }
    if(stableTap)touch.tap(column<5,(x-original.rect.centerX())/pitch,(y-original.rect.centerY())/152.5f);
    return original;
  }
  private String tapTitle(float x,float y){
    boolean stable=Math.abs(x-downX)<.18f*pitch&&Math.abs(y-downY)<.18f*152.5f;
    return tapTarget(pressed,downX,downY,stable).title;
  }
  TouchStore.Gesture adaptSwipe(float[] coords,boolean calibrated){
    return adapting()?touch.adapt(coords,Glide.profile(calibrated)):null;
  }
  void confirmSwipe(TouchStore.Gesture gesture,String word){
    if(gesture!=null&&adapting())touch.confirm(gesture,word);
  }
  private static boolean isLetter(Key k){return k!=null&&k.title.length()==1&&Character.isLetter(k.title.charAt(0));}
  boolean letter(){return !privateMode&&mode==0&&isLetter(pressed);}
  void feedback(){performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);}
  final Runnable holding=this::hold;
  void hold(){
    if(pressed==null||dragging||sliding||held||deleteWords>=0)return;
    String k=pressed.title.toLowerCase(Locale.FRANCE);
    if(pressed.kind==TOOL||pressed.kind==SHORTCUT)return;
    if(k.startsWith("choice")){
      int i=k.charAt(6)-'0';
      held=true;
      if(i>=0&&i<suggestions.length&&!privateMode){
        feedback();host.manage(suggestions[i]);
      }
      return;
    }
    if(k.equals("paste")){held=true;feedback();host.action("paste");return;}
    if(k.equals("del")){repeat=true;host.action("del");if(repeat)postDelayed(holding,62);return;}
    if(showingPad()||(layout!=EditorMode.TEXT&&k.equals("return")))return;
    if(k.equals("space")){held=true;feedback();host.action("picker");return;}
    if(k.equals("return")){held=true;feedback();host.action("\n");return;}
    if(k.equals(".")){openPunctuation();return;}
    String accents=switch(k){
      case "a"->"àâäæ";case "e"->"éèêë";case "i"->"îï";case "o"->"ôœö";
      case "u"->"ùûü";case "c"->"ç";case "y"->"ÿ";case ","->"«»";
      case "0"->"°";case "2"->"²";case "3"->"³";case "m"->"µ";default->"";
    };
    // French accents take priority. On M the alternate µ is a unit, not an accent.
    popup=k.equals("m")?pressed.hint+accents:
        (shift>0?accents.toUpperCase(Locale.FRANCE):accents)+pressed.hint;
    if(popup.isEmpty())return;
    if(pressed.rect.centerX()>540)popup=new StringBuilder(popup).reverse().toString();
    popW=105;popupDefault=popupIndex=pressed.rect.centerX()>540?popup.length()-1:0;
    popX=Math.max(9,Math.min(1071-popW*popup.length(),pressed.rect.centerX()-popW*(popupIndex+.5f)));
    popY=pressed.rect.top-132;held=true;feedback();invalidate();
  }
  void cancelTouch(){
    emoji.cancel();
    boolean selecting=selectionPointer>=0;
    selectionPointer=-1;releasing=false;
    boolean preview=deleteWords>=0;
    deleteWords=-1;
    cursor.start(0,0);
    removeCallbacks(holding);pressed=null;repeat=false;sliding=false;held=false;dragging=false;path.reset();
    Arrays.fill(points,0,count,0);count=0;popup="";punctuation=false;invalidate();
    if(preview)host.action("deleteCancel");
    if(selecting)host.endSelection(true);
  }
  private void spaceTouch(MotionEvent event,int pointer,float x,float y){
    // Android may coalesce rapid direction changes into a single MOVE or UP.
    // Group consecutive steps to avoid fetching the editor for every sample.
    int pending=0,n=event.getHistorySize();
    boolean axis=false;
    for(int i=0;i<=n;i++){
      float px=i==n?x:event.getHistoricalX(pointer,i)/sx,py=i==n?y:event.getHistoricalY(pointer,i)/sy;
      if(!sliding&&Math.hypot((px-downX)*sx,(py-downY)*sy)>pasteSlop){
        removeCallbacks(holding);sliding=true;
      }
      int steps=cursor.move(px,py,sx,sy);
      if(steps==0)continue;
      if(!sliding){removeCallbacks(holding);sliding=true;}
      boolean vertical=cursor.vertical();
      if(pending!=0&&(axis!=vertical||(steps<0)!=(pending<0))){
        host.cursor(axis,pending);pending=0;
        if(pressed==null)return;
      }
      axis=vertical;
      pending=Math.max(-40,Math.min(40,pending+steps));
    }
    if(pending!=0)host.cursor(axis,pending);
    if(pressed==null)return;
    if(event.getActionMasked()==MotionEvent.ACTION_UP){
      if(!sliding&&event.getEventTime()-downAt>=HOLD_MS)hold();
      boolean tap=pressed!=null&&!held&&!cursor.started();
      cancelTouch();
      if(tap){feedback();tap("space");}
    }
    invalidate();
  }
  private void deleteTouch(float x,float y,boolean up){
    if(privateMode){
      // A protected editor can only receive ordinary deletes, never selection previews.
      if(!pressed.rect.contains(x,y)&&Math.hypot((x-downX)*sx,(y-downY)*sy)>pasteSlop){
        cancelTouch();return;
      }
      if(up){
        boolean single=!repeat;
        cancelTouch();
        if(single)host.action("del");
      }
      return;
    }
    if(!repeat){
      float distance=(downX-x)/pitch;
      if(deleteWords<0&&(distance<-.65f||Math.abs(y-downY)>pressed.rect.height())){
        cancelTouch();return;
      }
      if(deleteWords>=0||distance>=.5f){
        removeCallbacks(holding);
        int words=Math.max(0,Math.round(distance));
        if(words!=deleteWords){
          deleteWords=words;
          host.action("deleteWords:"+words);
          if(pressed==null)return;
        }
      }
    }
    if(up){
      boolean commit=deleteWords>=0,tap=!repeat&&!commit;
      deleteWords=-1;
      cancelTouch();
      if(commit)host.action("deleteCommit");
      else if(tap)host.action("del");
    }
  }
  @Override public void computeScroll(){if(mode==3)emoji.advance();}
  @Override protected void onDetachedFromWindow(){cancelTouch();touch.flush();removeCallbacks(clear);super.onDetachedFromWindow();}
  void point(float x,float y,long t){
    if(count+3>points.length)return;
    if(count==0)path.moveTo(x,y);else path.lineTo(x,y);
    points[count++]=Math.round(48f+108f*((x-edge)/pitch-.5f));
    points[count++]=Math.round(69f+161f*(y-355.5f)/152.5f);
    points[count++]=t-downAt;
  }
  void tap(String k){
    switch(k){
      case "shift":
        casing.toggle(SystemClock.uptimeMillis());shift=casing.mode();build();break;
      case "paste":
        if(!layout.sensitive())host.action(layout==EditorMode.TEXT?"history":"paste");
        break;
      case "?123":mode=1;build();break;
      case "ABC":
        if(textCode)codeLetters=true;
        mode=0;build();break;
      case "123":
        if(textCode){codeLetters=false;mode=0;casing.reset();shift=0;build();}
        break;
      case "=\\<":mode=2;build();break;
      case "smile":
        if(layout==EditorMode.TEXT){mode=3;emoji.open();build();}
        break;
      case "pad":mode=mode==4?1:4;build();break;
      case "space":host.action(" ");if(mode!=0){mode=0;build();}break;
      default:host.action(k);
    }
  }
  private void selectionTouch(MotionEvent event,int action){
    if(selectionPointer<0){
      if(action!=MotionEvent.ACTION_POINTER_DOWN||event.getPointerCount()!=2||privateMode||
          mode!=0||layout!=EditorMode.TEXT||pressed==null||!pressed.title.equals("shift")){
        cancelTouch();return;
      }
      int p=event.getActionIndex();
      float x=event.getX(p)/sx,y=event.getY(p)/sy;
      Key space=hit(x,y);
      if(space==null||!space.title.equals("space")||!host.beginSelection()){cancelTouch();return;}
      removeCallbacks(holding);
      selectionPointer=event.getPointerId(p);
      pressed=space;sliding=true;downX=x;downY=y;cursor.start(x,y);
      feedback();invalidate();return;
    }
    // Freeze the range as soon as either finger lifts. Keep the board under the
    // remaining finger until UP, so it cannot activate a newly displayed button.
    if(releasing&&event.getPointerCount()==1){
      if(action==MotionEvent.ACTION_UP){
        boolean moved=cursor.started();
        selectionPointer=-1;cancelTouch();host.endSelection(!moved);
      }else if(action!=MotionEvent.ACTION_MOVE)cancelTouch();
      return;
    }
    int p=event.findPointerIndex(selectionPointer);
    if(p<0||releasing||event.getPointerCount()!=2||
        (action!=MotionEvent.ACTION_MOVE&&action!=MotionEvent.ACTION_POINTER_UP)){
      cancelTouch();return;
    }
    spaceTouch(event,p,event.getX(p)/sx,event.getY(p)/sy);
    if(action==MotionEvent.ACTION_POINTER_UP&&selectionPointer>=0)releasing=true;
  }
  @Override public boolean onTouchEvent(MotionEvent event){
    if(sx<=0||sy<=0)return false;float x=event.getX()/sx,y=event.getY()/sy;int a=event.getActionMasked();
    if(a==MotionEvent.ACTION_CANCEL){cancelTouch();return true;}
    if(mode==3)return emoji.touch(event,x,y);
    if(a!=MotionEvent.ACTION_DOWN&&(selectionPointer>=0||event.getPointerCount()!=1)){
      selectionTouch(event,a);return true;
    }
    if(a==MotionEvent.ACTION_DOWN){
      cancelTouch();downX=x;downY=y;downAt=event.getEventTime();
      if(y<135&&!note.isEmpty()){note="";invalidate();return true;}
      if(y<135&&layout==EditorMode.TEXT){
        String code=toolbarAction(x);
        pressed=new Key(code,"",0,0,1080,135,0);
        if(code.equals("paste")||code.startsWith("choice"))postDelayed(holding,HOLD_MS);
        return true;
      }
      pressed=hit(x,y);if(pressed==null)return true;
      if(pressed.title.equals("space"))cursor.start(x,y);
      if(pressed.kind==TOOL||pressed.kind==SHORTCUT){invalidate();return true;}
      if(letter())point(x,y,downAt);
      if(pressed.title.equals("del")){feedback();postDelayed(holding,DELETE_HOLD_MS);}
      else postDelayed(holding,HOLD_MS);
      invalidate();return true;
    }
    if(pressed==null)return true;
    if(pressed.title.startsWith("choice")){
      if(y<0||y>=135||!toolbarAction(x).equals(pressed.title)||
          Math.hypot((x-downX)*sx,(y-downY)*sy)>pasteSlop){cancelTouch();return true;}
      if(a==MotionEvent.ACTION_UP){
        if(!held&&event.getEventTime()-downAt>=HOLD_MS)hold();
        if(pressed==null)return true;
        String title=pressed.title;boolean choose=!held;
        cancelTouch();
        if(choose){feedback();host.action(title);}
      }
      return true;
    }
    if(pressed.kind==TOOL||pressed.kind==SHORTCUT){
      if(hit(x,y)!=pressed||pressed.title.equals("paste")&&Math.hypot((x-downX)*sx,(y-downY)*sy)>pasteSlop){
        cancelTouch();return true;
      }
      if(a==MotionEvent.ACTION_UP){
        String title=pressed.title;cancelTouch();feedback();tap(title);
      }
      return true;
    }
    if(pressed.title.equals("del")){
      deleteTouch(x,y,a==MotionEvent.ACTION_UP);return true;
    }
    if(!held&&pressed.title.equals("space")&&!showingPad()){
      spaceTouch(event,0,x,y);return true;
    }
    if(pressed.title.equals("paste")){
      if(x<619||x>=779||y<0||y>=135||Math.hypot((x-downX)*sx,(y-downY)*sy)>pasteSlop){
        cancelTouch();return true;
      }
      if(a==MotionEvent.ACTION_UP&&!held&&event.getEventTime()-downAt>=HOLD_MS)hold();
      if(pressed==null)return true;
    }
    if(privateMode&&!held&&!pressed.title.equals("space")&&hit(x,y)!=pressed&&
        Math.hypot((x-downX)*sx,(y-downY)*sy)>pasteSlop){
      cancelTouch();return true;
    }
    // A congested main thread can deliver UP before the delayed callback.
    if(a==MotionEvent.ACTION_UP&&pressed.rect.top>0&&!held&&!dragging&&!sliding&&
        event.getEventTime()-downAt>=HOLD_MS&&Math.hypot((x-downX)*sx,(y-downY)*sy)<=pasteSlop){
      hold();if(pressed==null)return true;
    }
    if(held&&!popup.isEmpty()){
      if(punctuation)popupIndex=punctuationIndex(x,y);
      else if(Math.abs(x-downX)>38||y<pressed.rect.top-10)
        popupIndex=Math.min(popup.length()-1,Math.max(0,(int)((x-popX)/popW)));
      else popupIndex=popupDefault;
    }else if(!held){
      if(letter()){
        if(Math.hypot((x-downX)*108/pitch,y-downY)>53){dragging=true;removeCallbacks(holding);}
        for(int i=0;i<event.getHistorySize();i++)point(event.getHistoricalX(i)/sx,event.getHistoricalY(i)/sy,event.getHistoricalEventTime(i));
        point(x,y,event.getEventTime());
      }
    }
    if(a==MotionEvent.ACTION_UP){
      removeCallbacks(holding);
      if(held){if(!popup.isEmpty())host.action(part(popup,popupIndex));}
      else if(dragging&&count>=9){feedback();host.glide(Arrays.copyOf(points,count),shift);}
      else if(!sliding&&(pressed.rect.top>0||y<135)){feedback();tap(tapTitle(x,y));}
      cancelTouch();
    }
    invalidate();return true;
  }
}
