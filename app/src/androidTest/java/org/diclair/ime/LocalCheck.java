package org.diclair.ime;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.inputmethod.*;
import java.io.*;
import java.nio.*;
import java.util.*;

/** Isolated test APK. External exercise archives are read only in explicit voiceReplay mode. */
public final class LocalCheck extends Instrumentation {
  private boolean contexts, speechOnly, ruleForm, selectionOnly;
  private boolean retapOnly,touchOnly;
  private boolean voiceEditOnly;
  private boolean adaptationOnly,syntheticOnly;
  private boolean advancedOnly,benchmarkOnly,shortOnly,voiceReplay,voiceVariants,voicePrepare,ablation,decode04,eval04,autoUi05,bench05,extra05,restart05,refusals05,longRun;
  private boolean pauseSpellOnly;
  private boolean spellingOnly;
  private boolean voiceStepsOnly;
  private boolean guideOnly,openingOnly,liveOpening;
  private String history, adaptive;
  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    adaptive=b==null?null:b.getString("adaptive");
    contexts=b!=null&&"1".equals(b.getString("contexte"));
    speechOnly=b!=null&&"1".equals(b.getString("rulesVoice"));
    ruleForm=b!=null&&"1".equals(b.getString("rulesForm"));
    selectionOnly=b!=null&&"1".equals(b.getString("selectionOnly"));
    retapOnly=b!=null&&"1".equals(b.getString("retapOnly"));
    touchOnly=b!=null&&"1".equals(b.getString("touchOnly"));
    voiceEditOnly=b!=null&&"1".equals(b.getString("voiceEditOnly"));
    adaptationOnly=b!=null&&"1".equals(b.getString("adaptationOnly"));
    shortOnly=b!=null&&"1".equals(b.getString("shortOnly"));
    voiceVariants=b!=null&&"2".equals(b.getString("voiceReplay"));
    voicePrepare=b!=null&&"prepare".equals(b.getString("voiceReplay"));
    ablation=b!=null&&"ablation".equals(b.getString("voiceReplay"));
    decode04=b!=null&&"audio04".equals(b.getString("voiceReplay"));
    eval04=b!=null&&"phon04".equals(b.getString("voiceReplay"));
    longRun=b!=null&&"observations03".equals(b.getString("voiceReplay"));
    autoUi05=b!=null&&"ui05".equals(b.getString("voiceReplay"));
    bench05=b!=null&&"bench05".equals(b.getString("voiceReplay"));
    extra05=b!=null&&"extra05".equals(b.getString("voiceReplay"));
    restart05=b!=null&&"restart05".equals(b.getString("voiceReplay"));
    refusals05=b!=null&&"refusals05".equals(b.getString("voiceReplay"));
    history=b==null?null:b.getString("history");
    voiceReplay=history!=null||refusals05||extra05||restart05||autoUi05||bench05||eval04||decode04||longRun||ablation||voicePrepare||voiceVariants||(b!=null&&"1".equals(b.getString("voiceReplay")));
    advancedOnly=b!=null&&"1".equals(b.getString("advancedOnly"));
    benchmarkOnly=b!=null&&"1".equals(b.getString("benchmarkOnly"));
    syntheticOnly=b!=null&&"1".equals(b.getString("syntheticOnly"));
    pauseSpellOnly=b!=null&&"1".equals(b.getString("pauseSpellOnly"));
    spellingOnly=b!=null&&"1".equals(b.getString("spellingOnly"));
    voiceStepsOnly=b!=null&&"1".equals(b.getString("voiceStepsOnly"));

    liveOpening=b!=null&&"1".equals(b.getString("liveOpening"));
    openingOnly=b!=null&&"1".equals(b.getString("openingOnly"));
    guideOnly=b!=null&&"1".equals(b.getString("guideOnly"));
    start();
  }

  private void checkBrand(Context c, Bundle result) throws Exception {
    android.content.pm.PackageManager pm = c.getPackageManager();
    String name = "MédiDicte";
    if (!name.contentEquals(pm.getApplicationLabel(c.getApplicationInfo())))
      throw new AssertionError("Application label");
    android.content.pm.ServiceInfo ime =
        pm.getServiceInfo(new ComponentName(c, DictationService.class), 0);
    if (!name.contentEquals(ime.loadLabel(pm)) || ime.getIconResource() != R.mipmap.ic_launcher)
      throw new AssertionError("Input method branding");
    Drawable icon = c.getDrawable(R.mipmap.ic_launcher);
    if (!(icon instanceof AdaptiveIconDrawable)) throw new AssertionError("Launcher icon");
    Bitmap bm = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888);
    icon.setBounds(0, 0, bm.getWidth(), bm.getHeight());
    icon.draw(new Canvas(bm));
    int green = 0, white = 0;
    for (int y = 0; y < bm.getHeight(); y++) {
      for (int x = 0; x < bm.getWidth(); x++) {
        int pixel = bm.getPixel(x, y);
        if (pixel == 0xff56f99b) green++;
        if (pixel == Color.WHITE) white++;
      }
    }
    if (green < 2000 || white < 2000) throw new AssertionError("Missing G4 symbol");
    try (ByteArrayOutputStream data = new ByteArrayOutputStream()) {
      bm.compress(Bitmap.CompressFormat.PNG, 100, data);
      Bundle image = new Bundle();
      image.putString(
          "launcher",
          android.util.Base64.encodeToString(data.toByteArray(), android.util.Base64.NO_WRAP));
      sendStatus(1, image);
    }
    bm.recycle();
    result.putString("branding", "PASS");
  }

  @Override
  public void onStart() {
    Bundle out = new Bundle();
    try {
      Context c = getTargetContext();
      if(adaptive!=null){
        try {
          if("hyphen".equals(adaptive)) {
            HyphenCheck.run(this,out);
          } else if("compound".equals(adaptive)) {
            try{CompoundEditorCheck.run(this,out);}
            catch(Exception|AssertionError e){
              String detail=e.getMessage();
              out.putString("phase",detail!=null&&detail.matches("compound_[a-z0-9_]+")?detail:e.getClass().getSimpleName());
              throw e;
            }
          } else if("emoji".equals(adaptive)) {
            try {EmojiCheck.run(this,out);}
            catch(Exception|AssertionError e){
              Throwable cause=e.getCause()==null?e:e.getCause();
              out.putString("phase",cause.getMessage()!=null && cause.getMessage().matches("emoji_[a-z0-9_]+")?cause.getMessage():cause.getClass().getSimpleName());
              throw e;
            }
          } else if("messaging".equals(adaptive)) {
            try {NextWordCheck.messagingEditor(this,out);}
            catch(AssertionError e){
              if(e.getMessage()!=null && e.getMessage().matches("(adaptive|messaging)_[a-z0-9_]+"))out.putString("phase",e.getMessage());
              throw e;
            }
          } else if("editor".equals(adaptive)) {
            try {NextWordCheck.adaptiveEditor(this,out);}
            catch(AssertionError e){
              if(e.getMessage()!=null && e.getMessage().matches("adaptive_[a-z0-9_]+"))out.putString("phase",e.getMessage());
              throw e;
            }
          } else AdaptiveCheck.run(this,out,adaptive);
          out.putString("result","PASS");
          finish(Activity.RESULT_OK,out);
        } catch(Exception|LinkageError|OutOfMemoryError|AssertionError ignored) {
          out.putString("result","FAIL");
          finish(Activity.RESULT_CANCELED,out);
        }
        return;
      }
      if(liveOpening){
        LiveOpeningCheck.run(this,out);
        out.putString("result","PASS");
        finish(Activity.RESULT_OK,out);return;
      }
      if(openingOnly){
        OpeningCheck.run(this,out);
        out.putString("result","PASS");
        finish(Activity.RESULT_OK,out);return;
      }
      if(voiceReplay){
        try{
          if(history!=null)HistoryCheck.run(this,out,history);else if(refusals05)AutoSpeechUiCheck.refusals(this,out);else if(extra05||restart05)AutoSpeechUiCheck.extra(this,out,restart05);else if(autoUi05)AutoSpeechUiCheck.run(this,out);else if(bench05)AutoSpeechUiCheck.bench(this,out);else if(decode04)AudioOnly04.run(this,out);else if(eval04)PhoneticTest04.run(this,out);else if(longRun)LongReplay03.run(this,out);else if(ablation)VoiceAblationCheck.run(this,out);else if(voicePrepare)TrialReplay.prepare(this,out);else TrialReplay.run(this,out,voiceVariants);
          out.putString("result","PASS");
          finish(Activity.RESULT_OK,out);
        }catch(Exception|LinkageError|OutOfMemoryError|AssertionError ignored){
          // Even malformed archives must never expose file names, audio or JSON in diagnostics.
          Bundle failure=new Bundle();
          failure.putString("result","FAIL");
          for(StackTraceElement frame:ignored.getStackTrace())if(frame.getClassName().startsWith("org.diclair.ime.")){
            failure.putString("stage",ignored.getClass().getSimpleName()+" "+frame.getClassName()+":"+frame.getLineNumber());
            if(!frame.getMethodName().equals("check"))break;
          }
          finish(Activity.RESULT_CANCELED,failure);
        }
        return;
      }
      if(guideOnly){
        GuideScreenCheck.run(this,out);
        VoiceEditorCheck.run(this,out);
        out.putString("result","PASS");
        finish(Activity.RESULT_OK,out);return;
      }
      if(voiceStepsOnly){
        if(!"org.diclair.ime.verification".equals(c.getPackageName())||!Models.ready(c))
          throw new AssertionError("Lancer après la suite complète sur la copie isolée.");
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        for(int i=1;i<=3;i++){
          try(InputStream in=getContext().getAssets().open("voiceEdits/step"+i+".pcm")){
            byte[] b=new byte[16384];
            for(int n;(n=in.read(b))!=-1;)data.write(b,0,n);
            data.write(new byte[2*Engine.RATE]);
          }
        }
        short[] pcm=new short[data.size()/2];
        ByteBuffer.wrap(data.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
        KeyboardCheck.verifyVoiceStop(this,pcm,out);
        out.putString("result","PASS");
        finish(Activity.RESULT_OK,out);return;
      }
      if(touchOnly){
        SelectionCheck.touchWord(this,out);
        finish(Activity.RESULT_OK,out);return;
      }
      if(ruleForm){
        WordRulesCheck.form(this,out);
        finish(Activity.RESULT_OK,out);return;
      }
      if(contexts){
        ContextCheck.run(this,out);
        finish(Activity.RESULT_OK,out);
        return;
      }
      checkBrand(c, out);
      if (!Models.ready(c)) {
        try(InputStream input=c.getAssets().open(Models.BUNDLE)) {Models.install(c,input);}
        if(!Models.ready(c))throw new IOException("Incomplete import");
      }
      if(spellingOnly){
        try(Engine e=new Engine(Models.dir(c))){VoiceSpellingCheck.run(this,out,e);}
        out.putString("result","PASS");
        finish(Activity.RESULT_OK,out);return;
      }
      if(shortOnly){
        try(Engine e=new Engine(Models.dir(c))){
          AdvancedLatencyCheck.run(this,out,e);
          AdvancedCheck.shortWords(this,out,e);
        }
        out.putString("result","PASS");
        finish(Activity.RESULT_OK,out);return;
      }
      if(advancedOnly||benchmarkOnly){
        try(Engine e=new Engine(Models.dir(c))){
          if(advancedOnly)AdvancedCheck.checks(this,out,e);
          if(benchmarkOnly){
            AdvancedCheck.run(this,out,e);
            AdvancedLatencyCheck.run(this,out,e);
          }
        }
        if(advancedOnly){
          AdvancedUiCheck.run(this,out);
          VoiceEditorCheck.run(this,out);
        }
        out.putString("result","PASS");
        finish(Activity.RESULT_OK,out);return;
      }
      if(syntheticOnly){
        try(Engine e=new Engine(Models.dir(c))){NaturalCheck.audio(this,out,e);CalibrationSpeechCheck.run(this,out,e);}
        out.putString("result","PASS");
        finish(Activity.RESULT_OK,out);return;
      }
      if(adaptationOnly){
        try(Engine e=new Engine(Models.dir(c))){NaturalCheck.audio(this,out,e);CalibrationSpeechCheck.run(this,out,e);}
        VoiceEditorCheck.run(this,out);
        adaptation(out);
        out.putString("result","PASS");
        finish(Activity.RESULT_OK,out);return;
      }
      if(pauseSpellOnly){
        try(Engine e=new Engine(Models.dir(c))){VoiceSpellingCheck.run(this,out,e);}
        pauseAndGuide(out);
        VoiceEditorCheck.run(this,out);
        out.putString("result","PASS");
        finish(Activity.RESULT_OK,out);return;
      }
      if(voiceEditOnly){
        try(Engine e=new Engine(Models.dir(c))){VoiceEditBenchmark.run(this,out,e);}
        voiceEdits(out);
        out.putString("result","PASS");
        finish(Activity.RESULT_OK,out);return;
      }
      if(retapOnly){
        retap(out);
        out.putString("result","PASS");
        finish(Activity.RESULT_OK,out);return;
      }
      if(selectionOnly){
        SelectionCheck.run(this,out);
        SelectionActionsCheck.run(this,out);
        selectionSpeech(out);
        out.putString("result","PASS");
        finish(Activity.RESULT_OK,out);return;
      }
      if(speechOnly){
        try(Engine engine=new Engine(Models.dir(c))){WordRulesCheck.speech(this,out,engine);}
        finish(Activity.RESULT_OK,out);return;
      }
      OpeningCheck.run(this,out);
      KeyboardCheck.checkBoard(this,out);
      SentenceCaseCheck.run(this,out);
      ClipStoreCheck.run(this,out);
      ClipPanelCheck.run(this,out);
      AzertyExtrasCheck.run(this,out);
      TypeSuggestionsCheck.run(this,out);
      EditHistoryCheck.run(this,out);
      CursorCheck.run(this,out);
      SelectionCheck.run(this,out);
      SelectionActionsCheck.run(this,out);
      WordRulesCheck.run(this,out);
      TypingExtrasCheck.run(this,out);
      FrenchSpacingCheck.run(this,out);
      NextWordCheck.run(this,out);
      TypoBenchmark.run(this,out);
      TypoHoldout.run(this,out);
      TypoFinal.run(this,out);
      TypoAudit.run(this,out);
      TypoEditorCheck.run(this,out);
      GrammarBenchmark.run(this,out);
      GrammarAudit.run(this,out);
      GrammarEditorCheck.run(this,out);
      ContactNamesCheck.run(this,out);
      FieldModesCheck.run(this,out);
      ReplayCheck.run(this,out);
      PersonalReplay.run(this,out);
      JournalCheck.run(this,out);
      JournalSummaryCheck.run(this,out);
      PersonalCheck.run(this,out);
      NextPreferencesCheck.run(this,out);
      ForgetCheck.run(this,out);
      retap(out);
      boolean enabled = false;
      for (InputMethodInfo i :
          c.getSystemService(InputMethodManager.class).getEnabledInputMethodList())
        if (i.getPackageName().equals(c.getPackageName())) enabled = true;
      out.putBoolean("imeEnabled", enabled);
      out.putBoolean(
          "micGranted", c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == 0);
      out.putBoolean(
          "internetDenied", c.checkSelfPermission(android.Manifest.permission.INTERNET) != 0);
      try (InputStream in = getContext().getAssets().open("medidicte-test.pcm");
          ByteArrayOutputStream data = new ByteArrayOutputStream()) {
        byte[] b = new byte[16384];
        for (int n; (n = in.read(b)) != -1; ) data.write(b, 0, n);
        short[] pcm = new short[data.size() / 2];
        ByteBuffer.wrap(data.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
        long t = SystemClock.elapsedRealtime();
        try (Engine e = new Engine(Models.dir(c))) {
          out.putLong("load_ms", SystemClock.elapsedRealtime() - t);
          WordRulesCheck.speech(this,out,e);
          VoiceEditBenchmark.run(this,out,e);
          AdvancedCheck.checks(this,out,e);
          NaturalCheck.audio(this,out,e);
          CalibrationSpeechCheck.run(this,out,e);
          VoiceSpellingCheck.run(this,out,e);
          t = SystemClock.elapsedRealtime();
          String s = e.transcribe(pcm, pcm.length);
          out.putLong("decode_ms", SystemClock.elapsedRealtime() - t);
          out.putString("synthetic", s);
          String lower = s.toLowerCase(Locale.FRENCH);
          for (String term :
              new String[] {
                "apixaban", "thrombose", "dyspnée", "créatininémie", "125", "millimoles"
              }) if (!lower.contains(term)) throw new AssertionError(term);
          if (!e.transcribe(new short[16000], 16000).isEmpty()) throw new AssertionError("silence");
          KeyboardCheck.verify(this);
          out.putString("cancelPasswordSelectionLockAndCursor", "PASS");
        }
      }
      if (Arrays.asList(getContext().getAssets().list("")).contains("observation.pcm")) {
        try (InputStream in = getContext().getAssets().open("observation.pcm");
            ByteArrayOutputStream data = new ByteArrayOutputStream()) {
          byte[] b = new byte[16384];
          for (int n; (n = in.read(b)) != -1; ) data.write(b, 0, n);
          short[] pcm = new short[data.size() / 2];
          ByteBuffer.wrap(data.toByteArray())
              .order(ByteOrder.LITTLE_ENDIAN)
              .asShortBuffer()
              .get(pcm);
          out.putLong("sample_ms", pcm.length * 1000L / Engine.RATE);
          KeyboardCheck.verifyContinuous(this, pcm, out);
        }
      }
      selectionSpeech(out);
      pauseAndGuide(out);
      voiceEdits(out);
      adaptation(out);
      AdvancedUiCheck.run(this,out);
      out.putString("result", "PASS");
      finish(Activity.RESULT_OK, out);
    } catch (Throwable e) {
      out.putString("error", android.util.Log.getStackTraceString(e));
      finish(Activity.RESULT_CANCELED, out);
    }
  }
  private void adaptation(Bundle out)throws Exception{
    NaturalCheck.run(this,out);
    VoiceLearningCheck.run(this,out);
    VoiceCalibrationCheck.run(this,out);
    TouchAdaptCheck.run(this,out);
  }
  private void pauseAndGuide(Bundle out)throws Exception{
    KeyboardCheck.verifyPause(this,VoiceSpellingCheck.read(this,"step1"),VoiceSpellingCheck.read(this,"step2"),out);
    KeyboardCheck.verifySpelling(this,VoiceSpellingCheck.read(this,"letters33"),out);
    GuideScreenCheck.run(this,out);
  }
  private void voiceEdits(Bundle out)throws Exception{
    VoiceLogCheck.run(this,out);
    VoiceEditorCheck.run(this,out);
    try(InputStream in=getContext().getAssets().open("voiceEdits/common01.pcm");
        ByteArrayOutputStream data=new ByteArrayOutputStream()){
      byte[] b=new byte[16384];
      for(int n;(n=in.read(b))!=-1;)data.write(b,0,n);
      short[] pcm=new short[data.size()/2+Engine.RATE];
      ByteBuffer.wrap(data.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm,0,data.size()/2);
      KeyboardCheck.verifyLiveEdit(this,pcm,out);
    }
  }
  private void retap(Bundle out)throws Exception{
    RetapBenchmark.run(this,out);
    RetapMemoryCheck.run(this,out);
    RetapEditorCheck.run(this,out);
  }
  private void selectionSpeech(Bundle out)throws Exception{
    try(InputStream in=getContext().getAssets().open("ruleSpeech/phrase1.pcm");
        ByteArrayOutputStream data=new ByteArrayOutputStream()){
      byte[] b=new byte[16384];
      for(int n;(n=in.read(b))!=-1;)data.write(b,0,n);
      short[] pcm=new short[data.size()/2];
      ByteBuffer.wrap(data.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
      KeyboardCheck.verifySelectionSpeech(this,pcm,out);
    }
  }
}
