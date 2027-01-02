package org.diclair.ime;

import android.content.*;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.*;
import java.util.*;
import org.json.*;

final class Typing implements Azerty.Host {
  private final DictationService service;
  final Azerty board;
  final EditHistory edits=new EditHistory();
  private long waiting,choiceRevision=-1;
  private boolean manualCase,deleteArmed;
  private String typedTail="";
  private boolean localDemo(EditorInfo f){
    return f!=null&&"org.diclair.ime.demo".equals(f.privateImeOptions)&&service.getPackageName().equals(f.packageName);
  }
  private boolean allowNames(){
    EditorInfo f=service.getCurrentInputEditorInfo();
    return f!=null&&!literal(f)&&SentenceCase.eligible(f.inputType)&&
        (localDemo(f)||(f.imeOptions&(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING))==0
        &&(f.inputType&android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)==0);
  }
  HistoryProfile history(){
    EditorInfo field=service.getCurrentInputEditorInfo();
    if(field==null||board.privateMode||board.layout.literal()||!allowNames()||localDemo(field)||
        service.pastedInField||!service.deviceReady()||!CorrectionBook.allowed(field.inputType,field.imeOptions))
      return HistoryProfile.empty();
    int v=field.inputType&android.text.InputType.TYPE_MASK_VARIATION;
    if(v==android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME||v==android.text.InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS)
      return HistoryProfile.empty();
    return HistoryStore.current();
  }
  private boolean nameCase(){
    return allowNames()&&board.prefs.getBoolean("nameCaps",true);
  }
  WordRules rules(){
    if(!allowNames()||board.layout.literal()||!service.deviceReady())return WordRules.NONE;
    EditorInfo field=service.getCurrentInputEditorInfo();
    int variation=field.inputType&android.text.InputType.TYPE_MASK_VARIATION;
    if(variation==android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME||
       variation==android.text.InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS)return WordRules.NONE;
    return WordRules.get(service);
  }
  @Override public void manage(String word){
    if(rules()==WordRules.NONE||service.typingConnection()==null)return;
    if(choiceRevision!=-1&&(choiceRevision!=ContactNames.revision()||!ContactNames.enabled(service))){clear();return;}
    if(WordRules.key(word).isEmpty()){board.notice("Maintiens un mot ou un sigle");return;}
    discardChoice();resetWord();clear();
    service.openWordRules(word);
  }
  private boolean confidential(String word){
    if(word==null||word.isEmpty())return false;
    return NameSuggestions.isName(word,ContactNames.current(service),ContactNames.given(service));
  }
  private void resetWord(){typedTail="";manualCase=false;}
  // Only the just-typed word can change case. Never rewrite a pasted or dictated passage.
  private void finishName(InputConnection ic){
    String word=typedTail;
    boolean skip=manualCase||word.length()<2||!nameCase()||rules().target(word);
    resetWord();
    if(skip||!TextUtils.isEmpty(ic.getSelectedText(0)))return;
    String left=before(ic),right=after(ic);
    if(!left.endsWith(word)||(!right.isEmpty()&&Character.isLetterOrDigit(right.codePointAt(0))))return;
    int start=left.length()-word.length();
    if(start>0&&(Character.isLetterOrDigit(left.charAt(start-1))||"@./".indexOf(left.charAt(start-1))>=0))return;
    String context=left.substring(0,start);
    String proper=NameSuggestions.capitalized(word,context,ContactNames.current(service),ContactNames.given(service));
    if(proper==null||word.equals(proper)||!word.equalsIgnoreCase(proper)||word.length()!=proper.length())return;
    int pos=service.cursor();
    EditHistory.Mark mark=edits.before(ic,pos,pos);
    writing=true;ic.beginBatchEdit();
    try{
      if(ic.deleteSurroundingText(word.length(),0)){
        if(!ic.commitText(proper,1))ic.commitText(word,1);
        else{changes.invalidate();service.pastedInField=true;}
      }
    }finally{ic.endBatchEdit();writing=false;edits.record(ic,mark);}
  }
  private void updateTail(String text){
    if(text.isEmpty()){
      if(!typedTail.isEmpty())typedTail=typedTail.substring(0,typedTail.offsetByCodePoints(typedTail.length(),-1));
      return;
    }
    if(!Character.isLetter(text.codePointBefore(text.length()))&&!"-‐‑’'".contains(text)){resetWord();return;}
    if(FrenchSpacing.padded(text))resetWord();
    if(board.casing.manual())manualCase=true;
    typedTail+=FrenchSpacing.bare(text);
    if(typedTail.length()>60){typedTail="";manualCase=true;}
  }
  private final ArrayList<String> following=new ArrayList<>();
  private String typed="",typedLeft="",typedRight="";
  private String gapLeft,gapRight;
  private InputConnection gapOwner;
  private final Runnable suggestLater=this::computeSuggestions;
  private long ticket,session;
  private String applied="",prefix="",suffix="",lastId="",pairPrevious="";
  private int expected=-1;
  private boolean writing;
  private InputConnection owner;
  private final Journal store;
  private final CorrectionBook changes;
  private PersonalMemory.Sample learning;
  private String[] learnable;
  private TouchStore.Gesture touchGesture;
  private Runnable learnLater;
  private void discardChoice(){
    if(learnLater!=null)Models.MAIN.removeCallbacks(learnLater);
    learnLater=null;
  }
  private void acceptChoice(){
    Runnable save=learnLater;
    discardChoice();
    if(save!=null)save.run();
  }
  private boolean canLearn(){
    EditorInfo field=service.getCurrentInputEditorInfo();
    return PersonalMemory.enabled(store.options)&&tracking()&&!service.pastedInField&&
        field!=null&&!literal(field)&&!localDemo(field)&&
        (field.inputType&android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)==0;
  }
  private boolean safeChoices(String[] words){
    for(String w:words)if(confidential(w))return false;
    return true;
  }
  private final Runnable checkpoint;
  private Set<String> spoken=Collections.emptySet();
  private final Runnable forgetVoice=()->spoken=Collections.emptySet();
  private void clearVoice(){
    Models.MAIN.removeCallbacks(forgetVoice);
    forgetVoice.run();
  }
  private int contextMask(){
    EditorInfo field=service.getCurrentInputEditorInfo();
    if(field==null||board.layout.literal()||EditorMode.detect(field).literal()||!service.deviceReady()
        ||!CorrectionBook.allowed(field.inputType,field.imeOptions)){
      clearVoice();
      return 0;
    }
    int options=0;
    for(int i=0;i<SwipeContext.KEYS.length;i++)
      if(board.prefs.getBoolean(SwipeContext.KEYS[i],SwipeContext.enabled(i)))options|=1<<i;
    if((options&SwipeContext.VOICE)==0)clearVoice();
    return options;
  }
  SwipeContext.Hint hint(String left){
    int options=contextMask();
    return new SwipeContext.Hint(left,spoken,options);
  }
  Typing(DictationService context){
    this(context,Journal.get(context));
  }
  Typing(DictationService context,Journal log){
    service=context;board=new Azerty(context,this);
    store=log;PersonalMemory.prepare(store.options);
    changes=new CorrectionBook((id,voice,original,after,status)->{
      if(id.startsWith("~")||!store.options.getBoolean("on",false)||confidential(original)||confidential(after))return;
      if(voice&&(!store.options.getBoolean("voice",false)||after.equals(original)))return;
      store.record(id,voice?"voice_edit":"gesture_outcome",o->{
        o.put("status",status);
        if(voice)o.put("before",Journal.cleanWord(original));
        if(!"ambiguous".equals(status)&&!"unknown".equals(status))
          o.put("after",Journal.cleanWord(after));
      });
    });
    checkpoint=changes::checkpoint;
  }
  boolean tracking(){
    EditorInfo field=service.getCurrentInputEditorInfo();
    return !board.layout.literal()&&field!=null&&!EditorMode.detect(field).literal()&&store.options.getBoolean("on",false)&&
        CorrectionBook.allowed(field.inputType,field.imeOptions)&&service.deviceReady();
  }
  boolean speechPermitted(){
    EditorInfo field=service.getCurrentInputEditorInfo();
    if(field==null||board.privateMode||board.layout.literal()||literal(field)||
        !CorrectionBook.allowed(field.inputType,field.imeOptions)||!service.deviceReady()||
        !SpeechFeedback.enabled(service)||(field.inputType&android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)!=0)return false;
    int variation=field.inputType&android.text.InputType.TYPE_MASK_VARIATION;
    return variation!=android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME&&
        variation!=android.text.InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS;
  }
  boolean speechMayLearn(AutoSpeech.Edit e){
    return voiceLearningAllowed()&&!ContactNames.loading()&&!speechName(e.from)&&!speechName(e.to);
  }
  private boolean speechName(String phrase){
    for(String w:phrase.split("[ ’'‐‑-]+"))if(confidential(w))return true;
    return false;
  }
  boolean speechProtected(AutoSpeech.Edit e){
    if(ContactNames.loading()||speechName(e.from)||speechName(e.to))return true;
    WordRules rules=rules();
    for(String w:e.from.split("[ ’'‐‑-]+")){
      if(rules.blocked(w)||rules.target(w)||!rules.replace(w).equals(w)||PersonalWords.protects(w))return true;
    }
    return rules.blocked(e.from)||rules.target(e.from)||rules.blocked(e.to)||PersonalWords.protects(e.from);
  }
  EditHistory.Mark reviseSpeech(InputConnection ic,EditHistory.Mark mark,int at,String old,String replacement,boolean undo){
    if(writing||ic==null||service.typingConnection()!=ic)return null;
    writing=true;EditHistory.Mark after;
    try{after=edits.reviseVoice(ic,mark,at,old,replacement);}
    finally{writing=false;}
    if(after==null||ic!=service.typingConnection())return null;
    resetWord();clear();clearVoice();
    changes.edit(at,at+old.length(),replacement,undo?"voice_undo":"suggestion");
    changes.checkpoint();queue();
    expected=after.end();refreshCase();return after;
  }
  boolean protectSpeech(String word){
    WordRules rules=rules();
    return confidential(word)||rules.blocked(word)||rules.target(word)||!rules.replace(word).equals(word)||PersonalWords.protects(word);
  }
  String adaptDictation(String raw){
    return voiceLearningAllowed()?VoiceLearning.adapt(service,raw,this::confidential):raw;
  }
  boolean voiceLearningAllowed(){
    EditorInfo field=service.getCurrentInputEditorInfo();
    return field!=null&&!localDemo(field)&&!service.pastedInField&&allowNames()&&!board.layout.literal()&&
        CorrectionBook.allowed(field.inputType,field.imeOptions)&&service.deviceReady()&&VoiceLearning.enabled(service);
  }
  private boolean observing(){return tracking()||changes.watching();}
  private EditHistory.Selection drag;
  private EditHistory.Selection pendingPanel;
  void forget(){
    service.dismissSpeechActions();
    retapVotes.clear();
    drag=null;pendingPanel=null;
    acceptChoice();session++;resetWord();
    editorRoute=new HistoryStore.EditorRoute();
    clearVoice();
    Models.MAIN.removeCallbacks(checkpoint);
    // A restarted editor may reuse the connection. Invalidate the previous selection before cancelTouch().
    changes.finish();deleteArmed=false;edits.reset();clear();board.cancelTouch();
  }
  void releaseSuggestions(){pendingPanel=null;resetWord();clear();board.cancelTouch();}
  void rememberDictation(int at,String inserted){
    rememberDictation(at,at,inserted);
  }
  void rememberDictation(int at,int oldEnd,String inserted){
    clearVoice();
    if((contextMask()&SwipeContext.VOICE)!=0){
      spoken=SwipeContext.spoken(inserted);
      Models.MAIN.postDelayed(forgetVoice,300000);
    }
    if(at<0){changes.invalidate();return;}
    boolean learn=voiceLearningAllowed(),log=tracking()&&store.options.getBoolean("voice",false);
    changes.edit(at,oldEnd,inserted,"dictation");
    if(log||learn){
      String id=log?Journal.uid():"~"+Journal.uid();
      if(log)store.record(id,"voice_insert",o->o.put("status","inserted"));
      changes.voice(id,at,inserted,learn?VoiceLearning.watch(service,inserted,this::confidential):null);
    }
    queue();
  }
  // Called once after a successful insertion. Never retain a command, a sentence
  // or the complete list in the journal queue. A deleted sentence gets one count.
  void rememberVoiceEdits(List<VoiceEdits.Change> edits){
    if(edits==null||edits.isEmpty()||!tracking()||!store.options.getBoolean("voice",false)
        ||service.typingConnection()==null||!allowNames()||localDemo(service.getCurrentInputEditorInfo()))return;
    for(VoiceEdits.Change edit:edits){
      String kind=edit.kind;
      if("delete".equals(kind)){
        store.record(Journal.uid(),"voice_edit",o->o.put("status","voice_delete"));
        continue;
      }
      if(!"correct".equals(kind)&&!"replace".equals(kind))continue;
      String from=edit.before,to=edit.after;
      if(from==null||to==null||from.isEmpty()||to.isEmpty()||from.equals(to))continue;
      String status="voice_"+kind;
      if(WordRules.key(from).isEmpty()||WordRules.key(to).isEmpty()){
        store.record(Journal.uid(),"voice_edit",o->o.put("status",status));
        continue;
      }
      if(ContactNames.loading()||voiceName(from)||voiceName(to))continue;
      String before=Journal.cleanWord(from),after=Journal.cleanWord(to);
      if(!before.isEmpty()&&!after.isEmpty())
        store.record(Journal.uid(),"voice_edit",o->o.put("status",status).put("before",before).put("after",after));
    }
  }
  private boolean voiceName(String word){
    if(confidential(word))return true;
    if(word.indexOf('-')<0&&word.indexOf('’')<0&&word.indexOf('\'')<0)return false;
    for(String part:word.split("[-’']"))if(confidential(part))return true;
    return false;
  }
  private void queue(){
    Models.MAIN.removeCallbacks(checkpoint);
    Models.MAIN.postDelayed(checkpoint,1800);
  }
  void clear(){
    Models.MAIN.removeCallbacks(retapLater);
    retap=null;retapOwner=null;
    Models.MAIN.removeCallbacks(suggestLater);
    Models.MAIN.removeCallbacks(predictLater);
    predicting=false;nextContext="";predictionPackage="";nextOwner=null;accent=null;spelling=null;
    learning=null;learnable=null;touchGesture=null;
    choiceRevision=-1;waiting=0;following.clear();typed=typedLeft=typedRight="";gapLeft=gapRight=null;gapOwner=null;
    ticket++;lastId=applied=prefix=suffix=pairPrevious="";expected=-1;owner=null;board.setChoices(new String[0],false);
  }
  void moved(int start,int end,boolean changed,boolean composing){
    if(writing||board.layout.literal())return;
    boolean own=edits.internalMove(start);
    if(retap!=null&&(start!=retap.cursor||start!=end||composing))clear();
    if(pendingPanel!=null&&start!=end)showSelection(pendingPanel);
    if(start!=end||(expected!=-1&&start!=expected)){resetWord();clear();}
    else if((predicting||!typed.isEmpty())&&!typedLeft.equals(beforeOrEmpty())){resetWord();clear();}
    else if(accent!=null&&!accent.left.equals(beforeOrEmpty()))accent=null;
    else if(spelling!=null&&!spelling.left.equals(beforeOrEmpty()))spelling=null;
    else if(!typedTail.isEmpty()&&!beforeOrEmpty().endsWith(typedTail))resetWord();
    refreshCase();
    if(changed&&!own&&!composing&&start==end&&start>=0&&expected!=start&&drag==null&&!edits.swiping())
      requestRetap();
  }
  private final Runnable retapLater=this::computeRetap;
  private RetapWord retap;
  private InputConnection retapOwner;
  private WordRules retapRules;
  private final WeakHashMap<Object,RetapVote> retapVotes=new WeakHashMap<>();
  private static final class RetapVote {
    final String left,right,raw,choice;
    final int epoch;
    RetapVote(RetapWord w,String value,boolean context,int version){
      left=context?w.left:"";right=context?w.right:"";raw=w.raw;choice=value;epoch=version;
    }
    void submit(SharedPreferences prefs,boolean add){
      PersonalMemory.IO.execute(()->{
        if(!PersonalMemory.enabled(prefs)||epoch!=NextPreferences.epoch(prefs))return;
        if(add)RetapMemory.learn(prefs,left,raw,right,choice);
        else RetapMemory.unlearn(prefs,left,raw,right,choice);
      });
    }
  }
  private boolean retapAllowed(){
    return !board.privateMode&&board.getVisibility()==View.VISIBLE&&board.mode==0&&
        board.prefs.getBoolean("retapWords",true)&&rules()!=WordRules.NONE;
  }
  void requestRetap(){
    if(!retapAllowed()||service.typingConnection()==null||service.cursor()<0)return;
    Models.MAIN.removeCallbacks(retapLater);
    Models.MAIN.postDelayed(retapLater,55);
  }
  private boolean memoryContext(RetapWord word){
    if(!contextual()||!store.contextEnabled())return false;
    for(String s:(word.left+" "+word.right).split("[^\\p{L}\\p{M}]+"))
      if(confidential(s))return false;
    return true;
  }
  private void computeRetap(){
    InputConnection ic=service.typingConnection();
    if(ic==null||!retapAllowed()||drag!=null||edits.swiping()||waiting!=0||service.cursor()<0||
        predicting||!typed.isEmpty()||!applied.isEmpty())return;
    RetapWord w=EditHistory.wordAt(ic,service.cursor());
    if(w==null||ic!=service.typingConnection()||confidential(w.raw))return;
    String[] remembered=edits.recall(ic,w);
    WordRules rules=rules();
    int epoch=NextPreferences.epoch(store.options);
    boolean personal=canLearn(),withContext=personal&&memoryContext(w);
    boolean context=contextual(),medical=board.prefs.getBoolean("ctxMedical",true);
    long id=ticket;
    Context app=service.getApplicationContext();
    PersonalWords.WORKER.execute(()->{
      String[] choices;
      try{
        String favorite=personal?RetapMemory.lookup(store.options,withContext?w.left:"",w.raw,withContext?w.right:""):"";
        choices=RetapCandidates.suggest(app,context?w.left:"",w.raw,context?w.right:"",
            remembered,favorite,rules,context,medical);
      }catch(RuntimeException unavailable){return;}
      if(choices.length==0)return;
      Models.MAIN.post(()->{
        if(id!=ticket||ic!=service.typingConnection()||!retapAllowed()||rules!=rules()||
            service.cursor()!=w.cursor||drag!=null||edits.swiping()||board.pressed!=null||
            context!=contextual()||medical!=board.prefs.getBoolean("ctxMedical",true)||
            personal&&(!canLearn()||epoch!=NextPreferences.epoch(store.options))||
            !w.same(EditHistory.wordAt(ic,w.cursor)))return;
        retap=w;retapOwner=ic;retapRules=rules;
        board.setChoices(choices,false);
      });
    });
  }
  private boolean chooseRetap(InputConnection ic,String choice){
    RetapWord w=retap;
    if(w==null||ic!=retapOwner||!retapAllowed()||service.cursor()!=w.cursor||rules()!=retapRules||
        retapRules.blocked(choice)||WordRules.key(choice).isEmpty())return false;
    resetWord();acceptChoice();clear();
    writing=true;
    try{
      if(!edits.correctWord(ic,w,choice)||ic!=service.typingConnection())return false;
      if(confidential(w.raw)||confidential(choice)){service.pastedInField=true;changes.invalidate();}
      else if(observing()){
        changes.edit(w.start,w.end,choice,"suggestion");changes.checkpoint();queue();
        if(canLearn()&&edits.lastChange()!=null){
          RetapVote vote=new RetapVote(w,choice,memoryContext(w),NextPreferences.epoch(store.options));
          retapVotes.put(edits.lastChange(),vote);
          vote.submit(store.options,true);
        }
      }
      return true;
    }finally{writing=false;refreshCase();}
  }
  private boolean frenchSpacing(){
    EditorInfo field=service.getCurrentInputEditorInfo();
    return !board.layout.literal()&&field!=null&&SentenceCase.eligible(field.inputType)
        &&!literal(field)&&board.prefs.getBoolean(FrenchSpacing.SETTING,true);
  }
  private boolean autoCaps(){
    EditorInfo info=service.getCurrentInputEditorInfo();
    return info!=null&&SentenceCase.eligible(info.inputType)&&!literal(info)&&board.prefs.getBoolean("autoCaps",true);
  }
  void refreshCase(){
    if(board.layout.literal())return;
    InputConnection ic=service.typingConnection();
    if(ic==null||!autoCaps()){board.updateCase(false);return;}
    CharSequence left=ic.getTextBeforeCursor(SentenceCase.WINDOW,0);
    boolean uppercase=left==null
        ? (ic.getCursorCapsMode(android.text.TextUtils.CAP_MODE_SENTENCES)&android.text.TextUtils.CAP_MODE_SENTENCES)!=0
        : SentenceCase.begins(left,frenchSpacing()&&FrenchSpacing.endsSentence(left));
    board.updateCase(uppercase);
  }
  private String before(InputConnection ic){
    CharSequence v=ic.getTextBeforeCursor(140,0);return v==null?"":v.toString();
  }
  private String after(InputConnection ic){
    CharSequence v=ic.getTextAfterCursor(24,0);return v==null?"":v.toString();
  }
  private String begin(float[] points,int shift,boolean calibrated,int mask){
    if(!tracking())return "";
    String id=Journal.uid();float[] trace=points.clone();
    float edge=board.edge;int width=board.getWidth(),height=board.getHeight();
    String profile=Glide.profile(calibrated).name().toLowerCase(Locale.ROOT);
    store.record(id,"gesture",o->{
      try{
        JSONArray pts=new JSONArray();
        for(int j=0;j+2<trace.length;j+=3)
          pts.put(new JSONArray().put(Math.round(trace[j])).put(Math.round(trace[j+1])).put(Math.round(trace[j+2])));
        o.put("points",pts).put("layout","azerty-1068x460-ms").put("profile",profile)
          .put("calibrated",calibrated).put("width",width).put("height",height).put("edge",edge)
          .put("shift",shift).put("model","generic-ctx").put("contextOptions",mask).put("status","pending");
      }finally{Arrays.fill(trace,0);}
    });
    return id;
  }
  private void answer(String id,String status,String[] suggestions,boolean warn,TraceContext snapshot,String[] matches){
    answer(id,status,suggestions,warn,snapshot,matches,false);
  }
  private void answer(String id,String status,String[] suggestions,boolean warn,TraceContext snapshot,String[] matches,boolean personalized){
    if(id.isEmpty())return;
    Journal journal=store;
    TraceContext allowed=snapshot!=null&&snapshot.session==session&&tracking()&&journal.contextEnabled()?snapshot:null;
    // Keep the gesture and its status even if a candidate or its context contains a name.
    boolean protect=false,skipContext=false;
    for(String word:suggestions)if(confidential(word)){protect=true;break;}
    if(allowed!=null&&!protect){
      for(String word:allowed.previous)if(confidential(word)){skipContext=true;break;}
      for(String word:matches)if(confidential(word)){skipContext=true;break;}
    }
    String[] safe=protect?new String[0]:suggestions;
    boolean include=allowed!=null&&!protect&&!skipContext;
    journal.record(id,"gesture_result",o->{
      o.put("status",status).put("choices",new JSONArray(Arrays.asList(safe))).put("uncertain",warn);
      if(personalized)o.put("personalized",true);
      if(include)journal.addContext(o,allowed,matches);
    });
  }
  @Override public void glide(float[] coords,int shift){
    service.dismissSpeechActions();
    if(board.layout.literal())return;
    InputConnection ic=service.typingConnection();
    String last=prefix+applied;
    String previous=ic!=null&&ic==owner&&!applied.isEmpty()&&pairPrevious.isEmpty()&&
        expected>=0&&expected==service.cursor()&&!board.casing.manual()&&allowNames()&&
        board.prefs.getBoolean("autoCorrect",true)&&
        before(ic).equals(last.substring(Math.max(0,last.length()-140)))&&after(ic).equals(suffix)
        ?FrenchSpacing.bare(applied):"";
    clear();
    if(ic==null)return;
    finishName(ic);
    boolean calibrated=false;
    int mask=contextMask();
    boolean capture=!service.pastedInField&&tracking()&&store.contextEnabled();
    int consent=store.contextConsent();
    long activeSession=session;
    boolean selection=!TextUtils.isEmpty(ic.getSelectedText(0)),ready=Glide.ready();
    CharSequence prior=capture||(!selection&&ready)?ic.getTextBeforeCursor(140,0):null;
    String left=prior==null?"":prior.toString();
    boolean automatic=!board.casing.manual()&&autoCaps();
    // Gliding adds its own inter-word space, even immediately after a full stop.
    int mode=automatic&&prior!=null?(SentenceCase.begins(left,true)?1:0):shift;
    String id=begin(coords,mode,calibrated,mask);
    SwipeContext.Hint used=new SwipeContext.Hint(left,spoken,mask);
    TraceContext snapshot=TraceContext.capture(capture,left,used,consent,activeSession);
    if(selection){answer(id,"selection",new String[0],false,snapshot,new String[0]);return;}
    if(!ready){answer(id,"not_ready",new String[0],false,snapshot,new String[0]);board.notice("Chargement du glissement…");return;}
    acceptChoice();
    boolean learn=canLearn();
    if(learn)PersonalMemory.prepare(store.options);
    PersonalMemory.Sample sample=learn?new PersonalMemory.Sample(coords,used.kind,store.options):null;
    String right=after(ic);
    int pos=service.cursor();
    long now=++ticket;waiting=now;
    boolean contacts=allowNames()&&ContactNames.enabled(service);
    long revision=ContactNames.revision();
    boolean implicitName=!board.casing.manual()&&nameCase();
    WordRules initial=rules();
    float[] decoded=coords.clone();
    TouchStore.Gesture touch=board.adaptSwipe(decoded,calibrated);
    Glide.run(service,decoded,calibrated,used,snapshot!=null&&snapshot.voiceAvailable,contacts,initial,(result,risk,matches,contact,source)->{
      if(now==waiting)waiting=0;
      if(now!=ticket||service.typingConnection()!=ic||pos!=service.cursor()||
          !left.equals(before(ic))||!right.equals(after(ic))||!TextUtils.isEmpty(ic.getSelectedText(0))){
        if(now==ticket)following.clear();
        answer(id,"cancelled",result,risk,snapshot,matches);return;
      }
      WordRules policy=rules();
      if(policy!=initial)source="";
      if(result.length==0&&source.isEmpty()){answer(id,"no_match",result,risk,snapshot,matches);board.notice("Geste non reconnu");flushFollowing();return;}
      boolean personal=false;
      boolean eligible=source.isEmpty()&&sample!=null&&canLearn()&&safeChoices(result);
      if(eligible){
        String[] sorted=sample.order(store.options,result);
        personal=sorted!=result;
        result=sorted;
      }
      if(!personal&&source.isEmpty()&&safeChoices(result)){
        HistoryProfile profile=history();
        String[] sorted=profile.rerank(result,contextual()?left:"");
        personal=sorted!=result;
        result=sorted;
      }
      for(int i=0;i<result.length;i++){
        result[i]=SentenceCase.word(result[i],mode,automatic);
        if(implicitName)result[i]=NameSuggestions.capitalized(result[i],left,ContactNames.current(service),ContactNames.given(service));
      }
      String[] filtered=policy.suggestions(result,source);
      if(filtered!=result)eligible=false;
      result=filtered;
      if(result.length==0){
        answer(id,"no_match",result,risk,snapshot,matches);
        board.notice("Suggestions masquées");flushFollowing();return;
      }
      String pad=FrenchSpacing.glidePrefix(left,frenchSpacing());
      String pair="";
      if(!previous.isEmpty()&&pad.equals(" ")&&left.endsWith(previous)&&source.isEmpty()&&
          !WordRules.joined(left.substring(0,left.length()-previous.length()),right)&&
          !policy.target(previous)&&!policy.target(result[0])&&!confidential(previous)&&!confidential(result[0])){
        String candidate=FrenchCompounds.pair(previous,result[0],board.prefs.getBoolean("autoAccents",true));
        if(!candidate.isEmpty()&&candidate.indexOf('-')==previous.length()&&!policy.blocked(candidate)&&policy.replace(candidate).equals(candidate)
            &&!confidential(candidate)&&!PersonalWords.protects(previous))pair=candidate;
      }
      boolean joined=!pair.isEmpty();
      int remove=joined?previous.length():0;
      String insertion=joined?pair:pad+result[0];
      EditHistory.Mark mark=edits.before(ic,pos,pos);
      boolean success;
      if(joined)success=writeKey(ic,left,remove,insertion);
      else {
        writing=true;
        try{success=ic.commitText(insertion,1);}finally{writing=false;}
      }
      if(success&&now==ticket&&service.typingConnection()==ic){
        edits.record(ic,mark);
        board.consumeCase();
        prefix=left.substring(0,left.length()-remove);suffix=right;applied=insertion;
        owner=ic;expected=pos<0?-1:pos-remove+insertion.length();
        String[] displayed=result;
        if(joined){
          // A pair is not a training example for a single gesture.
          pairPrevious=previous;eligible=false;
          displayed=new String[]{pair,previous+" "+result[0]};
        }else if(!contact.isEmpty()&&revision==ContactNames.revision()&&contacts&&ContactNames.enabled(service)&&result.length>=2){
          String name=policy.replace(contact);
          if(!policy.blocked(contact)&&!policy.blocked(name)&&!name.equalsIgnoreCase(result[0])&&!name.equalsIgnoreCase(result[1])){
            displayed=Arrays.copyOf(result,3);
            displayed[2]=name;choiceRevision=revision;
          }
        }
        board.setChoices(displayed,risk||personal);
        if(!joined&&mark!=null&&allowNames()&&safeChoices(result))edits.rememberChoices(ic,result[0],result);
        if(eligible&&safeChoices(result)){
          learning=sample;touchGesture=touch;
          learnable=displayed==result?result.clone():Arrays.copyOf(result,2);
        }
        rememberGap(ic,prefix+insertion,right);
        String appended=insertion;
        if(joined){
          int split=pair.indexOf('-');
          String priorWord=pair.substring(0,split);
          if(!priorWord.equals(previous)&&observing())changes.edit(pos-remove,pos,priorWord,"grammar");
          appended=pair.substring(split);
        }
        if(!id.isEmpty()&&tracking()){
          lastId=id;answer(id,"inserted",result,risk,snapshot,matches,personal);
          changes.edit(pos,pos,appended,"glide");
          if(confidential(result[0]))service.pastedInField=true;
          else changes.gesture(id,pos<0?-1:pos+pad.length(),result[0]);
          queue();
        }else if(changes.watching()){
          if(confidential(result[0]))changes.invalidate();
          else changes.edit(pos,pos,appended,"glide");
        }
      }else answer(id,success?"unknown":"rejected",result,risk,snapshot,matches);
      if(now==ticket&&service.typingConnection()==ic)flushFollowing();
    });
  }
  private boolean replace(InputConnection ic,String word){
    if(applied.isEmpty()||owner!=ic||!TextUtils.isEmpty(ic.getSelectedText(0)))return false;
    String last=prefix+applied;
    if(!before(ic).equals(last.substring(Math.max(0,last.length()-140)))||!after(ic).equals(suffix))return false;
    int position=service.cursor();
    if(expected>=0&&position!=expected)return false;
    String value=word.isEmpty()?pairPrevious:(FrenchSpacing.padded(applied)?applied.substring(0,1):"")+word;
    String newLeft=prefix+value,newRight=suffix;
    TouchStore.Gesture touch=touchGesture;
    if(value.equals(applied)){
      if(tracking())changes.confirm(lastId);
      if(touch!=null&&learnable!=null&&canLearn()&&safeChoices(learnable)&&Arrays.asList(learnable).contains(word))
        board.confirmSwipe(touch,word);
      clear();
      afterChoice(ic,newLeft,newRight);return true;
    }
    String prior=applied;
    boolean pair=!pairPrevious.isEmpty();
    String[] originals=board.suggestions.clone();
    PersonalMemory.Sample example=learning;
    String[] choices=learnable;
    EditHistory.Mark mark=edits.before(ic,position,position);
    clear();writing=true;ic.beginBatchEdit();
    try{
      if(!ic.deleteSurroundingText(prior.length(),0))return false;
      if(!value.isEmpty()&&!ic.commitText(value,1)){ic.commitText(prior,1);return false;}
      if(confidential(word)){service.pastedInField=true;changes.invalidate();}
      else if(observing()){
        changes.edit(position-prior.length(),position,value,"suggestion");
        changes.checkpoint();queue();
        if(example!=null&&choices!=null&&!word.isEmpty()&&canLearn()&&safeChoices(choices)
            &&ic==service.typingConnection()&&before(ic).endsWith(value)&&after(ic).equals(newRight)){
          // A quick undo or backspace retracts a mistaken tap. Never train from silence.
          discardChoice();
          learnLater=()->{
            learnLater=null;example.choose(store.options,choices,word);
            if(touch!=null&&canLearn()&&Arrays.asList(choices).contains(word))board.confirmSwipe(touch,word);
          };
          Models.MAIN.postDelayed(learnLater,1500);
        }
      }
      if(!value.isEmpty())afterChoice(ic,newLeft,newRight);
      return true;
    }finally{
      ic.endBatchEdit();writing=false;edits.record(ic,mark);refreshCase();
      if(!pair&&mark!=null&&!word.isEmpty()&&allowNames()&&safeChoices(originals))
        edits.rememberChoices(ic,word,originals);
    }
  }
  // Next-word choices append, whereas completions and swipe alternatives replace a word.
  private final Runnable predictLater=this::computeNext;
  private boolean predicting;
  private InputConnection nextOwner;
  private String nextContext="";
  private int nextEpoch,nextModeEpoch;
  private String predictionPackage="";
  private HistoryStore.EditorRoute editorRoute=new HistoryStore.EditorRoute();
  private String editorPackage(){
    EditorInfo info=service.getCurrentInputEditorInfo();
    return info==null||info.packageName==null?"":info.packageName;
  }
  private Accent accent;
  private static final class Accent {
    final InputConnection owner;
    final String left,right,plain,shown;
    final int replacementLength;
    Accent(InputConnection ic,String before,String after,String raw,String corrected){
      this(ic,before,after,raw,corrected,corrected.length());
    }
    Accent(InputConnection ic,String before,String after,String raw,String corrected,int letters){
      owner=ic;left=before;right=after;plain=raw;shown=corrected;replacementLength=letters;
    }
    boolean matches(InputConnection ic,String prefix,String suffix){
      return ic==owner&&left.equals(prefix)&&right.equals(suffix)&&left.endsWith(shown);
    }
  }
  private boolean contextual(){
    EditorInfo field=service.getCurrentInputEditorInfo();
    return field!=null&&!board.layout.literal()&&!literal(field)&&SentenceCase.eligible(field.inputType)
        &&(field.inputType&android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)==0
        &&(localDemo(field)||(field.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)==0)
        &&board.prefs.getBoolean("ctxPhrase",true)&&service.deviceReady();
  }
  private boolean nextOn(){return board.prefs.getBoolean("nextWords",true)&&contextual();}
  private boolean preferChoices(String context){
    if(context.isEmpty()||!canLearn()||!store.contextEnabled())return false;
    for(String w:context.split(" "))if(confidential(w))return false;
    return true;
  }
  private static boolean filledRight(String s){
    return !s.isEmpty()&&(Character.isLetterOrDigit(s.codePointAt(0))||"@_".indexOf(s.charAt(0))>=0);
  }
  private void requestNext(){
    if(!nextOn())return;
    Models.MAIN.removeCallbacks(predictLater);
    Models.MAIN.postDelayed(predictLater,25);
  }
  private void afterChoice(InputConnection ic,String left,String right){
    rememberGap(ic,left,right);
    requestNext();
  }
  private void computeNext(){
    InputConnection ic=service.typingConnection();
    if(ic==null||!nextOn()||board.getVisibility()!=View.VISIBLE||!TextUtils.isEmpty(ic.getSelectedText(0)))return;
    String left=before(ic),right=after(ic);
    if(filledRight(right)||left.isEmpty())return;
    String context=NextWords.context(left);
    if(context.isEmpty())return;
    long now=ticket;
    int epoch=NextPreferences.epoch(store.options);
    boolean personal=preferChoices(context);
    HistoryProfile history=history();
    int modeEpoch=HistoryStore.modeEpoch();
    HistoryStore.EditorRoute route=editorRoute;
    String owner=editorPackage();
    Context app=service.getApplicationContext();
    PersonalWords.WORKER.execute(()->{
      String[] words;
      try{
        Predictions.prepare(app);
        List<String> favorites=personal?NextPreferences.favorites(store.options,context):Collections.emptyList();
        NextMode mode=history.size()==0?NextMode.PRUDENT:route.resolve(app,owner);
        words=history.next(Predictions.model(),left,favorites,mode);
      }catch(RuntimeException ignored){return;}
      if(words.length==0&&modeEpoch==HistoryStore.modeEpoch())return;
      Models.MAIN.post(()->{
        if(history!=history()||now!=ticket||ic!=service.typingConnection()||!nextOn()||board.getVisibility()!=View.VISIBLE||
           !left.equals(before(ic))||!right.equals(after(ic))||!TextUtils.isEmpty(ic.getSelectedText(0))||
           personal&&epoch!=NextPreferences.epoch(store.options))return;
        if(route!=editorRoute||!owner.equals(editorPackage()))return;
        if(modeEpoch!=HistoryStore.modeEpoch()){requestNext();return;}
        String[] displayed=rules().suggestions(words);
        if(displayed.length==0)return;
        predicting=true;nextOwner=ic;nextContext=personal?context:"";nextEpoch=epoch;
        predictionPackage=owner;nextModeEpoch=modeEpoch;
        typedLeft=left;typedRight=right;
        board.setPredictions(displayed);
      });
    });
  }
  private boolean chooseNext(InputConnection ic,String word){
    if(!predicting||!nextOn()||nextOwner!=ic||nextModeEpoch!=HistoryStore.modeEpoch()||
       !predictionPackage.equals(editorPackage())||word.isEmpty()||!TextUtils.isEmpty(ic.getSelectedText(0))||
       !typedLeft.equals(before(ic))||!typedRight.equals(after(ic)))return false;
    String left=typedLeft,right=typedRight,context=nextContext;
    int epoch=nextEpoch;
    String value=FrenchSpacing.glidePrefix(left,frenchSpacing())+word;
    int at=service.cursor();
    EditHistory.Mark mark=edits.before(ic,at,at);
    if(mark!=null){
      if(mark.start()!=mark.end()||!left.equals(mark.preceding(140)))return false;
      at=mark.start();
    }
    clear();resetWord();writing=true;
    boolean ok;
    try{ok=ic.commitText(value,1);}finally{writing=false;}
    if(!ok||ic!=service.typingConnection())return false;
    edits.record(ic,mark);
    String newLeft=left+value;
    if(!before(ic).equals(newLeft.substring(Math.max(0,newLeft.length()-140)))||!after(ic).equals(right)){
      changes.invalidate();return true;
    }
    if(observing()){
      changes.edit(at,at,value,"prediction");changes.checkpoint();queue();
    }
    if(preferChoices(context)&&!confidential(word)&&epoch==NextPreferences.epoch(store.options)){
      acceptChoice();
      learnLater=()->{learnLater=null;NextPreferences.choose(store.options,epoch,context,word);};
      Models.MAIN.postDelayed(learnLater,1500);
    }
    board.consumeCase();refreshCase();afterChoice(ic,newLeft,right);
    return true;
  }
  // Agree only the last word owned by this session. Explicit choices clear the swipe state.
  private Accent spelling;
  private static boolean boundary(String text){
    return text.length()==1&&" .,;:!?…»".contains(text);
  }
  private String pendingGlide(InputConnection ic,String value){
    if(applied.isEmpty()||!boundary(value)||owner!=ic||!board.prefs.getBoolean("autoGrammar",true)
        ||!contextual()||expected>=0&&expected!=service.cursor()||
        !TextUtils.isEmpty(ic.getSelectedText(0)))return "";
    String last=prefix+applied;
    if(!before(ic).equals(last.substring(Math.max(0,last.length()-140)))||!after(ic).equals(suffix))return "";
    return FrenchSpacing.bare(applied);
  }
  private boolean finishWord(InputConnection ic,String separator,String raw,boolean glide){
    if(raw.isEmpty()||raw.length()>60||board.layout.literal()||!service.deviceReady()||!allowNames())return false;
    WordRules policy=rules();
    String explicit=policy.replace(raw);
    boolean custom=!raw.equals(explicit);
    if(!custom&&(manualCase||raw.length()>34||policy.target(raw)||policy.blocked(raw)||separator.isEmpty()))return false;
    boolean grammar=!custom&&board.prefs.getBoolean("autoGrammar",true)&&contextual();
    boolean typo=!custom&&!glide&&raw.length()>=4&&raw.length()<=28&&board.prefs.getBoolean("autoCorrect",true);
    if(!custom&&!grammar&&!typo)return false;
    EditorInfo field=service.getCurrentInputEditorInfo();
    int variation=field.inputType&android.text.InputType.TYPE_MASK_VARIATION;
    if(variation==android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME||
        variation==android.text.InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS||
        (field.inputType&android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)!=0)return false;
    TypoCorrector engine=TypoCorrector.current();
    if(!TextUtils.isEmpty(ic.getSelectedText(0)))return false;
    int pos=service.cursor();
    EditHistory.Mark mark=edits.before(ic,pos,pos);
    if(mark==null||mark.start()!=mark.end())return false;
    pos=mark.start();
    String left=mark.preceding(140);
    if(!left.endsWith(raw))return false;
    String context=left.substring(0,left.length()-raw.length());
    String word=grammar?GrammarCorrector.correct(context,raw):explicit;
    // Accent choices are independent. In particular do not reinstate an explicitly rejected "à".
    if(!custom&&!raw.equals(word)&&!board.prefs.getBoolean("autoAccents",true)&&GrammarCorrector.accentOnly(raw,word))word=raw;
    boolean agreement=!custom&&!raw.equals(word);
    if(!agreement&&typo){
      String corrected=FrenchCompounds.correct(raw,board.prefs.getBoolean("autoAccents",true));
      if(!raw.equals(corrected)){
        if(WordRules.joined(context,""))return false;
        word=corrected;
      }else if(FrenchCompounds.dashed(raw))return false;
    }
    if(!agreement&&typo&&engine!=null&&word.equals(raw)){
      word=engine.correct(context,raw,board.prefs.getBoolean("ctxPhrase",true));
      if(grammar&&!raw.equals(word))word=GrammarCorrector.correct(context,word);
    }
    if(!custom){
      word=policy.replace(word);
      if(raw.equals(word)||policy.blocked(word)||PersonalWords.protects(raw)||confidential(raw)||confidential(word))return false;
      String name=NameSuggestions.capitalized(raw,context,ContactNames.current(service),ContactNames.given(service));
      if(!raw.equals(name))return false;
    }
    CharSequence suffix=ic.getTextAfterCursor(24,0);
    if(suffix==null)return false;
    String right=suffix.toString();
    if(custom&&WordRules.joined(context,right))return false;
    if(!right.isEmpty()&&!Character.isWhitespace(right.charAt(0))&&!Character.isSpaceChar(right.charAt(0))
        &&",;:!?…»)]".indexOf(right.charAt(0))<0)return false;
    String insert=word+separator;
    if(!separator.isEmpty()&&frenchSpacing()){
      FrenchSpacing.Change change=FrenchSpacing.plan(context+word,separator);
      if(change.remove!=0)return false;
      insert=word+change.insert;
    }
    if(!writeKey(ic,left,raw.length(),insert))return false;
    edits.record(ic,mark);
    resetWord();
    String now=context+insert;
    spelling=new Accent(ic,now.substring(Math.max(0,now.length()-140)),right,raw,insert,word.length());
    board.consumeCase();refreshCase();
    if(separator.equals(" "))requestNext();
    if(observing()){
      int start=pos-raw.length(),end=start+word.length();
      changes.edit(start,pos,word,agreement?"grammar":"manual");
      if(insert.length()>word.length())changes.edit(end,end,insert.substring(word.length()),"manual");
      changes.checkpoint();queue();
    }
    return true;
  }
  private void commit(InputConnection ic,String text){commit(ic,text,null);}
  private void commit(InputConnection ic,String text,Accent prior){
    if(boundary(text)&&finishWord(ic,text,typedTail,false))return;
    if(!text.isEmpty()&&" \n.,;:!?…)»\"/·#%+&(".contains(text))finishName(ic);
    int a=service.rangeFrom(),b=service.rangeTo();
    EditHistory.Mark mark=edits.before(ic,a,b);
    if(mark!=null){a=mark.start();b=mark.end();}
    boolean single=a>=0&&a==b&&!text.isEmpty();
    String left=!single?"":mark!=null?mark.preceding(FrenchSpacing.WINDOW):
        TextUtils.isEmpty(ic.getSelectedText(0))?before(ic):"";
    int remove=0;
    if(single&&text.codePointCount(0,text.length())==1&&frenchSpacing()){
      FrenchSpacing.Change change=FrenchSpacing.plan(left,text);
      remove=change.remove;text=change.insert;
    }
    String raw=null,corrected=null,right=null;
    boolean revert=false;
    if(single&&remove==0&&board.prefs.getBoolean("autoAccents",true)&&contextual()){
      String key=FrenchSpacing.bare(text);
      boolean separated=FrenchSpacing.padded(text);
      boolean letter=key.length()==1&&Character.isLetter(key.charAt(0));
      if(prior!=null&&!separated&&(letter||Character.isDigit(text.charAt(0))||"@_".contains(text))){
        // Only undo an accent inserted by this input session, at the exact same cursor.
        if(prior.matches(ic,left,after(ic))){
          remove=prior.shown.length();
          text=prior.plain+text;
          revert=true;
        }
      }
      if(!revert&&letter&&!manualCase&&!board.casing.manual()&&Character.isLowerCase(key.charAt(0))){
        String tail=separated?"":typedTail;
        String candidate=tail+key;
        if(left.endsWith(tail)&&AutoAccents.possible(candidate)&&rules().replace(candidate).equals(candidate)&&TextUtils.isEmpty(ic.getSelectedText(0))){
          String context=separated?left+text.substring(0,1):left.substring(0,left.length()-tail.length());
          String proposal=AutoAccents.correct(context,candidate,Predictions.model());
          if(!proposal.equals(candidate)&&proposal.length()==candidate.length()&&!filledRight(right=after(ic))){
            raw=candidate;corrected=proposal;
            text=(separated?text.substring(0,1):"")+proposal;
            remove=tail.length();
          }
        }
      }
    }
    if(!writeKey(ic,left,remove,text))return;
    if(board.mode==3&&ic==service.typingConnection())board.emoji.committed(text);
    edits.record(ic,mark);
    if(remove>0){
      a-=remove;
      if(revert||corrected!=null)resetWord();
    }
    updateTail(text);
    if(corrected!=null){
      String now=left.substring(0,left.length()-remove)+text;
      accent=new Accent(ic,now.substring(Math.max(0,now.length()-140)),right,raw,corrected);
    }
    if(!text.isEmpty()&&(Character.isLetter(text.codePointBefore(text.length()))||FrenchCompounds.hyphen(text.charAt(text.length()-1))))scheduleSuggestions();
    else if(text.equals(" "))requestNext();
    board.consumeCase();
    if(text.isEmpty()||!Character.isLetterOrDigit(text.charAt(text.length()-1)))refreshCase();
    if(!observing())return;
    changes.edit(a,b,text,"manual");
    if(!CorrectionBook.piece(text))changes.checkpoint();
    queue();
  }
  private boolean writeKey(InputConnection ic,String left,int remove,String text){
    if(ic!=service.typingConnection())return false;
    if(remove==0)return ic.commitText(text,1);
    if(remove>left.length()||!TextUtils.isEmpty(ic.getSelectedText(0))||!before(ic).equals(left))return false;
    String original=left.substring(left.length()-remove);
    writing=true;ic.beginBatchEdit();
    try{
      if(!ic.deleteSurroundingText(remove,0))return false;
      if(ic.commitText(text,1))return true;
      ic.commitText(original,1);changes.invalidate();return false;
    }finally{ic.endBatchEdit();writing=false;}
  }
  private boolean unaccent(InputConnection ic,Accent prior){
    if(prior==null||!allowNames()||!TextUtils.isEmpty(ic.getSelectedText(0)))return false;
    int pos=service.cursor();
    EditHistory.Mark mark=edits.before(ic,pos,pos);
    if(mark!=null){if(mark.start()!=mark.end())return false;pos=mark.start();}
    String left=before(ic);
    if(!prior.matches(ic,left,after(ic)))return false;
    if(!writeKey(ic,left,prior.shown.length(),prior.plain))return false;
    edits.record(ic,mark);
    resetWord();typedTail=prior.plain;
    if(observing()){
      int start=pos-prior.shown.length(),end=start+prior.replacementLength;
      if(end<pos)changes.edit(end,pos,"","manual");
      changes.edit(start,end,prior.plain,"manual");queue();
    }
    refreshCase();scheduleSuggestions();return true;
  }
  boolean paste(InputConnection ic,String text){
    if(ic==null||board.layout.literal()||ic!=service.typingConnection())return false;
    resetWord();clear();clearVoice();changes.invalidate();
    // Neither the clipboard nor a subsequent snapshot of this field is a training label.
    EditHistory.Mark mark=edits.before(ic,service.rangeFrom(),service.rangeTo());
    boolean ok=text==null?ic.performContextMenuAction(android.R.id.paste):ic.commitText(text,1);
    if(ok){
      edits.record(ic,mark);
      service.pastedInField=true;
      board.consumeCase();
      refreshCase();
    }
    return ok;
  }
  private static boolean literal(EditorInfo info){
    return EditorMode.detect(info).literal()||"org.diclair.ime.literal".equals(info.privateImeOptions);
  }
  private String beforeOrEmpty(){
    InputConnection ic=service.typingConnection();
    return ic==null?"":before(ic);
  }
  private void rememberGap(InputConnection ic,String left,String right){
    if(left.isEmpty()||!Character.isLetterOrDigit(left.codePointBefore(left.length())))return;
    gapLeft=left.substring(Math.max(0,left.length()-140));gapRight=right;gapOwner=ic;
  }
  private boolean needsGap(InputConnection ic,String value){
    return gapOwner==ic&&!value.isEmpty()&&Character.isLetter(value.codePointAt(0))&&
        TextUtils.isEmpty(ic.getSelectedText(0))&&gapLeft.equals(before(ic))&&gapRight.equals(after(ic));
  }
  private void flushFollowing(){
    if(following.isEmpty())return;
    List<String> keys=new ArrayList<>(following);
    following.clear();
    for(String k:keys)action(k);
  }
  private static String lastWord(String s){return FrenchCompounds.tail(s);}
  private void scheduleSuggestions(){
    EditorInfo info=service.getCurrentInputEditorInfo();
    if(info==null||literal(info)||!SentenceCase.eligible(info.inputType)||
       (info.inputType&android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)!=0||
       !board.prefs.getBoolean("typedSuggestions",true))return;
    Models.MAIN.removeCallbacks(suggestLater);
    Models.MAIN.postDelayed(suggestLater,30);
  }
  private void computeSuggestions(){
    if(board.layout.literal())return;
    InputConnection ic=service.typingConnection();
    if(ic==null||board.getVisibility()!=View.VISIBLE||!TextUtils.isEmpty(ic.getSelectedText(0)))return;
    String left=before(ic),word=lastWord(left);
    if(word.isEmpty()||word.length()>60||!Character.isLetter(word.codePointAt(0)))return;
    String right=after(ic);
    if(!right.isEmpty()&&Character.isLetterOrDigit(right.codePointAt(0)))return;
    EditorInfo info=service.getCurrentInputEditorInfo();
    boolean privateField=info==null||!localDemo(info)&&(info.imeOptions&EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)!=0;
    boolean names=allowNames()&&(ContactNames.enabled(service)||nameCase());
    boolean contacts=names&&ContactNames.enabled(service);
    long revision=ContactNames.revision();
    String context=privateField||!board.prefs.getBoolean("ctxPhrase",true)?"":left.substring(0,left.length()-word.length());
    boolean withNext=nextOn()&&!context.isEmpty();
    String key=withNext?NextWords.context(context):"";
    boolean personal=withNext&&preferChoices(key);
    HistoryProfile history=history();
    Context app=service.getApplicationContext();
    long now=ticket;
    PersonalWords.WORKER.execute(()->{
      String[] base,choices;
      try{
        List<String> dictionary=privateField?Collections.emptyList():PersonalWords.words(app);
        base=TypeSuggestions.suggest(app,context,word,dictionary);
        if(withNext&&!key.isEmpty()){
          Predictions.prepare(app);
          List<String> favorites=personal?NextPreferences.favorites(store.options,key):Collections.emptyList();
          String[] likely=Predictions.model().predict(context,word,history.favorites(key,favorites));
          base=Predictions.merge(base,likely,word,dictionary);
        }
        if(names)base=NameSuggestions.merge(base,context,word,ContactNames.current(app),ContactNames.given(app));
        choices=WordRules.joined(left.substring(0,left.length()-word.length()),right)?
            base:FrenchCompounds.complete(word,base);
      }catch(RuntimeException ignored){return;}
      if(choices==null)return;
      Models.MAIN.post(()->{
        if(history!=history())return;
        if(now!=ticket||ic!=service.typingConnection()||board.getVisibility()!=View.VISIBLE||
           !left.equals(before(ic))||!right.equals(after(ic))||!TextUtils.isEmpty(ic.getSelectedText(0)))return;
        if(contacts&&(revision!=ContactNames.revision()||!ContactNames.enabled(app)))return;
        WordRules policy=rules();
        String exact=policy.replace(word);
        String[] shown=policy.suggestions(choices,exact.equals(word)?"":exact);
        if(shown.length==0)return;
        if(contacts)choiceRevision=revision;
        typedLeft=left;typed=word;typedRight=right;board.setChoices(shown,false);
      });
    });
  }
  private boolean chooseTyped(InputConnection ic,String word){
    if(typed.isEmpty()||!TextUtils.isEmpty(ic.getSelectedText(0))||
       !typedLeft.equals(before(ic))||!typedRight.equals(after(ic)))return false;
    resetWord();String prior=typed;
    if(word.equals(prior)){
      String current=typedLeft,right=typedRight;
      clear();afterChoice(ic,current,right);return true;
    }
    int position=service.cursor();
    EditHistory.Mark mark=edits.before(ic,position,position);
    clear();writing=true;ic.beginBatchEdit();
    try{
      if(!ic.deleteSurroundingText(prior.length(),0))return false;
      if(!ic.commitText(word,1)){ic.commitText(prior,1);return false;}
      if(confidential(word)){service.pastedInField=true;changes.invalidate();}
      else if(observing()){
        changes.edit(position-prior.length(),position,word,"suggestion");changes.checkpoint();queue();
      }
      afterChoice(ic,before(ic),after(ic));
      return true;
    }finally{ic.endBatchEdit();writing=false;edits.record(ic,mark);refreshCase();}
  }
  void addWord(){
    if(board.layout.literal())return;
    InputConnection ic=service.typingConnection();
    if(ic==null)return;
    CharSequence selected=ic.getSelectedText(0);
    String word=PersonalWords.clean(TextUtils.isEmpty(selected)?lastWord(before(ic).trim()):selected);
    if(word.isEmpty()){service.editStatus("Sélectionne un mot");return;}
    long activeSession=session;
    PersonalWords.change(service,word,-1,items->{
      if(activeSession==session&&service.tools!=null&&service.tools.getVisibility()==View.VISIBLE)
        service.editStatus(items==null?"Ajout impossible":"Mot ajouté");
    });
  }
  void edit(String key){
    service.dismissSpeechActions();
    if(board.layout.literal())return;
    InputConnection ic=service.typingConnection();
    if(ic==null)return;
    if(key.equals("dictateSelection")){service.dictateSelection();return;}
    boolean panel=service.tools!=null&&service.tools.selectingRange();
    if(panel)edits.startSelecting(ic);
    if(panel&&(key.equals("up")||key.equals("down"))){
      moveCursor(ic,true,key.equals("up")?-1:1,true);return;
    }
    boolean undo=key.equals("undo"),redo=key.equals("redo");
    boolean modifies=undo||redo||key.equals("cut")||key.equals("deleteSelection")
        ||key.equals("lower")||key.equals("initial")||key.equals("upper");
    if(modifies)discardChoice();
    String prior=applied;
    int pos=service.cursor();
    resetWord();clear();
    Object previous=undo?edits.lastChange():null;
    boolean ok=undo?edits.undo(ic):redo?edits.redo(ic):edits.action(ic,key,service.rangeFrom(),service.rangeTo());
    if(ok&&modifies){
      RetapVote vote=undo||redo?retapVotes.get(undo?previous:edits.lastChange()):null;
      if(vote!=null&&canLearn())vote.submit(store.options,redo);
      if(undo&&!prior.isEmpty()&&pos>=prior.length()&&tracking())
        changes.edit(pos-prior.length(),pos,"","suggestion");
      clearVoice();changes.invalidate();refreshCase();
    }
    if(!ok){service.editStatus(undo?"Rien à annuler":redo?"Rien à rétablir":"Sélection requise");return;}
    if(service.tools!=null&&service.tools.getVisibility()==View.VISIBLE)
      service.editStatus(switch(key){
        case "copy"->"Texte copié";case "cut"->"Texte coupé";case "undo"->"Annulé";
        case "deleteSelection"->"Texte supprimé";
        case "lower","initial","upper"->"Casse modifiée";
        case "redo"->"Rétabli";default->edits.selecting()?"Sélection active":"Édition";
      });
  }
  // This route deliberately skips edit snapshots, suggestions, gesture tracking and voice memory.
  // Never query text or selection contents in a password, PIN or verification-code editor.
  private void literalAction(InputConnection ic,String key){
    EditorMode mode=board.layout;
    switch(key){
      case "picker":service.showPicker();return;
      case "paste":
        if(!mode.sensitive()&&!ic.performContextMenuAction(android.R.id.paste))board.notice("Collage indisponible");
        return;
      case "left":case "right":
        service.sendDownUpKeyEvents(key.equals("left")?KeyEvent.KEYCODE_DPAD_LEFT:KeyEvent.KEYCODE_DPAD_RIGHT);
        return;
      case "return":case "\n":
        if(!service.sendDefaultEditorAction(true))service.sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        return;
      case "del":
        int a=service.rangeFrom(),b=service.rangeTo();
        boolean ok=a>=0&&b>a?ic.commitText("",1):ic.deleteSurroundingTextInCodePoints(1,0);
        if(!ok)service.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        return;
    }
    String value=key;
    if(FieldShortcut.supported(mode,key)){
      CharSequence prefix=ic.getTextBeforeCursor(256,0);
      if(ic!=service.typingConnection()||mode!=board.layout)return;
      value=FieldShortcut.suffix(mode,key,prefix);
    }else if(key.codePointCount(0,key.length())!=1&&!(mode==EditorMode.TIME&&key.equals("00")))return;
    if(value.isEmpty())return;
    if(ic.commitText(value,1)&&ic==service.typingConnection()&&board.layout==mode)board.consumeCase();
  }
  @Override public boolean beginSelection(){
    pendingPanel=null;
    InputConnection ic=service.typingConnection();
    EditorInfo field=service.getCurrentInputEditorInfo();
    if(ic==null||field==null||board.privateMode||literal(field))return false;
    EditHistory.Selection initial=EditHistory.selection(ic);
    if(initial==null||ic!=service.typingConnection())return false;
    resetWord();discardChoice();clear();edits.stopSelecting();
    drag=initial;return true;
  }
  private boolean showSelection(EditHistory.Selection original){
    InputConnection ic=service.typingConnection();
    if(ic==null||!original.finish(ic,false)||ic!=service.typingConnection())return false;
    pendingPanel=null;
    service.openSelection();return true;
  }
  @Override public void endSelection(boolean cancel){
    EditHistory.Selection original=drag;drag=null;
    if(original==null)return;
    if(cancel){original.finish(service.typingConnection(),true);return;}
    if(showSelection(original))return;
    // Key events for a visual line may be delivered after the last pointer goes up.
    pendingPanel=original;
    Models.MAIN.postDelayed(()->{if(pendingPanel==original)pendingPanel=null;},180);
  }
  @Override public void cursor(boolean vertical,int steps){
    moveCursor(service.typingConnection(),vertical,steps,drag!=null);
  }
  private void moveCursor(InputConnection ic,boolean vertical,int steps,boolean selecting){
    EditorInfo field=service.getCurrentInputEditorInfo();
    if(ic==null||steps==0||field==null)return;
    boolean special=board.layout.literal()||literal(field);
    if(vertical&&(special||(field.inputType&android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE)==0))return;
    if(selecting&&special)return;
    if(selecting&&!vertical){if(drag!=null)drag.extend(ic,steps);return;}
    if(!selecting){pendingPanel=null;resetWord();clear();edits.stopSelecting();}
    if(!vertical&&!special&&EditHistory.moveCharacters(ic,steps))return;

    // Let the editor use its own visual layout, including soft wraps, fonts and
    // remembered column. Protected fields receive horizontal arrows only.
    int key=vertical?(steps<0?KeyEvent.KEYCODE_DPAD_UP:KeyEvent.KEYCODE_DPAD_DOWN)
                    :(steps<0?KeyEvent.KEYCODE_DPAD_LEFT:KeyEvent.KEYCODE_DPAD_RIGHT);
    long current=session;
    // TextView's movement method also checks the span set by a real Shift
    // key press. The arrow's meta state alone does not extend its selection.
    KeyEvent shift=selecting?cursorKey(KeyEvent.KEYCODE_SHIFT_LEFT,0):null;
    if(shift!=null)ic.sendKeyEvent(shift);
    try{
      sendArrows(ic,key,steps,vertical,selecting,current);
    }finally{
      if(shift!=null){
        ic.sendKeyEvent(KeyEvent.changeAction(shift,KeyEvent.ACTION_UP));
        ic.clearMetaKeyStates(KeyEvent.META_SHIFT_ON|KeyEvent.META_SHIFT_LEFT_ON);
      }
    }
  }
  private static KeyEvent cursorKey(int key,int meta){
    long time=android.os.SystemClock.uptimeMillis();
    return new KeyEvent(time,time,KeyEvent.ACTION_DOWN,key,0,meta,
        KeyCharacterMap.VIRTUAL_KEYBOARD,0,KeyEvent.FLAG_SOFT_KEYBOARD|KeyEvent.FLAG_KEEP_TOUCH_MODE,
        InputDevice.SOURCE_KEYBOARD);
  }
  private void sendArrows(InputConnection ic,int key,int steps,boolean vertical,boolean selecting,long current){
    for(int i=0;i<Math.abs(steps);i++){
      if(current!=session||ic!=service.typingConnection())break;
      if(vertical&&!selecting&&service.rangeFrom()==service.rangeTo()){
        CharSequence edge=steps<0?ic.getTextBeforeCursor(1,0):ic.getTextAfterCursor(1,0);
        if(edge!=null&&edge.length()==0)break;
        if(current!=session||ic!=service.typingConnection())break;
      }
      int meta=selecting?KeyEvent.META_SHIFT_ON|KeyEvent.META_SHIFT_LEFT_ON:0;
      KeyEvent down=cursorKey(key,meta);
      ic.sendKeyEvent(down);
      ic.sendKeyEvent(KeyEvent.changeAction(down,KeyEvent.ACTION_UP));
    }
  }
  @Override public void action(String value){
    service.dismissSpeechActions();
    pendingPanel=null;
    InputConnection ic=service.typingConnection();if(ic==null)return;
    if(board.layout.literal()){literalAction(ic,value);return;}
    if(value.equals("del")||value.startsWith("deleteWords:"))discardChoice();
    if(value.startsWith("choice")){
      if(choiceRevision!=-1&&(choiceRevision!=ContactNames.revision()||!ContactNames.enabled(service))){clear();return;}
      int k=value.charAt(6)-'0';
      if(k<board.suggestions.length){
        String chosen=board.suggestions[k];
        boolean ok=retap!=null?chooseRetap(ic,chosen):predicting?chooseNext(ic,chosen):
            typed.isEmpty()?replace(ic,chosen):chooseTyped(ic,chosen);
        if(!ok){clear();board.notice("Curseur déplacé");}
      }
      return;
    }
    if(value.startsWith("deleteWords:")){
      clear();
      int words=Integer.parseInt(value.substring("deleteWords:".length()));
      deleteArmed=edits.preview(ic,service.rangeFrom(),service.rangeTo(),words)&&words>0;return;
    }
    if(value.equals("deleteCommit")||value.equals("deleteCancel")){
      boolean commit=value.equals("deleteCommit")&&deleteArmed;
      deleteArmed=false;
      if(edits.finishSwipe(ic,commit)&&commit){resetWord();changes.invalidate();clearVoice();}
      refreshCase();return;
    }
    if(value.equals("undo")||value.equals("redo")){edit(value);return;}
    if(value.equals("del")&&!applied.isEmpty()){
      boolean ok=replace(ic,"");clear();
      if(!ok)board.notice("Aucun geste à annuler");
      return;
    }
    // A very quick tap may precede the asynchronous glide result by a few ms.
    if(waiting!=0&&following.size()<20&&(value.codePointCount(0,value.length())==1||EmojiCatalog.contains(value))){
      following.add(board.shift==1&&!board.casing.manual()?value.toLowerCase(Locale.FRANCE):value);
      return;
    }
    String glided=pendingGlide(ic,value);
    Accent priorAccent=accent,priorSpelling=spelling;
    boolean gap=value.codePointCount(0,value.length())==1&&needsGap(ic,value);
    clear();
    if(!glided.isEmpty()&&finishWord(ic,value,glided,true))return;
    switch(value){
      case "grid":service.openTools();return;
      case "picker":service.showPicker();return;
      case "settings":service.openOptions();return;
      case "mic":service.toVoice();return;
      case "history":service.openHistory();return;
      case "paste":if(!paste(ic,null))board.notice("Collage indisponible");return;
      case "left":case "right":
        resetWord();service.sendDownUpKeyEvents(value.equals("left")?KeyEvent.KEYCODE_DPAD_LEFT:KeyEvent.KEYCODE_DPAD_RIGHT);return;
      case "return":
        if(!finishWord(ic,"",typedTail,false))finishName(ic);
        if(!service.sendDefaultEditorAction(true))commit(ic,"\n");else {clearVoice();changes.finish();}
        return;
      case "del":
        if(unaccent(ic,priorSpelling)){resetWord();return;}
        if(unaccent(ic,priorAccent)){resetWord();return;}
        if(!TextUtils.isEmpty(ic.getSelectedText(0))){commit(ic,"");return;}
        int pos=service.cursor();
        boolean track=observing();
        EditHistory.Mark mark=edits.before(ic,pos,pos);
        if(mark!=null)pos=mark.start();
        String left=mark!=null?mark.preceding(140):before(ic);
        int start=EditHistory.backspaceStart(left);
        // InputConnection counts code points, editor offsets and CorrectionBook count UTF-16 units.
        int points=left.codePointCount(start,left.length()),units=left.length()-start;
        if(ic!=service.typingConnection())return;
        if(!ic.deleteSurroundingTextInCodePoints(Math.max(1,points),0)){
          edits.reset();changes.invalidate();service.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        }else{
          edits.record(ic,mark);updateTail("");
          if(track&&units>0){
            changes.edit(pos-units,pos,"","manual");queue();
          }
        }
        refreshCase();scheduleSuggestions();
        return;
      default:commit(ic,gap?" "+value:value,priorAccent);
    }
  }
}
