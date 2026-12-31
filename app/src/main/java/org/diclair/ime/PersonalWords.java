package org.diclair.ime;

import android.content.Context;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Only explicitly added words. Separate database and keys from the clipboard and journal. */
final class PersonalWords {
  static final ExecutorService WORKER=Executors.newSingleThreadExecutor();
  private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{M}][\\p{L}\\p{M}\\p{N}’'\\-]{0,59}");
  private static volatile List<String> cached;
  // Fail closed until the personal dictionary has been loaded on the worker.
  static boolean protects(String raw){
    List<String> words=cached;
    if(words==null)return true;
    for(String w:words)if(raw.equalsIgnoreCase(w))return true;
    return false;
  }
  private static boolean warmed;
  static String clean(CharSequence input){
    if(input==null)return "";
    String s=Normalizer.normalize(input.toString().trim(),Normalizer.Form.NFC);
    return WORD.matcher(s).matches()?s:"";
  }
  static void prepare(Context c){
    Context app=c.getApplicationContext();
    if(warmed)return;
    warmed=true;
    WORKER.execute(()->{
      GrammarCorrector.prepare();
      try{Predictions.prepare(app);words(app);}catch(Exception ignored){}
      try{TypoCorrector.load(app.getAssets());}catch(Exception ignored){}
      try{TypeSuggestions.prepare(app);NameSuggestions.loadLexicon(app);}catch(Exception ignored){}
    });
  }
  static List<String> words(Context c){
    if(cached==null){
      try(ClipStore db=new ClipStore(c,true)){
        ArrayList<String> values=new ArrayList<>();
        for(ClipStore.Item entry:db.list(0,Integer.MAX_VALUE))values.add(entry.text);
        cached=Collections.unmodifiableList(values);
      }catch(Exception e){return Collections.emptyList();}
    }
    return cached;
  }
  static void change(Context context,String add,long delete,Consumer<List<ClipStore.Item>> callback){
    Context app=context.getApplicationContext();
    WORKER.execute(()->{
      List<ClipStore.Item> result=null;
      try(ClipStore db=new ClipStore(app,true)){
        if(add!=null||delete>0)cached=null;
        if(add!=null&&!clean(add).isEmpty())db.add(clean(add));
        if(delete>0)db.remove(delete);
        result=db.list(0,Integer.MAX_VALUE);
        List<String> next=new ArrayList<>();
        for(ClipStore.Item row:result)next.add(row.text);
        cached=Collections.unmodifiableList(next);
      }catch(Exception ignored){}
      List<ClipStore.Item> done=result;
      Models.MAIN.post(()->callback.accept(done));
    });
  }
}
