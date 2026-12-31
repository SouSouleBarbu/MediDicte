package org.diclair.ime;

import android.content.*;
import android.database.*;
import android.database.sqlite.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.security.keystore.*;
import android.util.Base64;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.json.*;

/** One private encrypted payload per gesture or observed correction. No audio or editor dumps. */
final class Journal extends SQLiteOpenHelper {
  static final ExecutorService IO=Executors.newSingleThreadExecutor();
  static final String USB="usb", ALIAS="org.diclair.ime.journal.1";
  static final byte[] HEADER="MDLOG1".getBytes(StandardCharsets.US_ASCII);
  private static final byte[] LOCAL="MDPRIVATE1".getBytes(StandardCharsets.US_ASCII);
  static final String METRICS="metrics";
  static final String PLAIN="plainUsb";
  private static final byte[] SUMMARY="MDSUMMARY1".getBytes(StandardCharsets.US_ASCII);
  private static Journal store;
  static synchronized Journal get(Context c){
    if(store==null)store=new Journal(c.getApplicationContext(),"apprentissage.db",ALIAS);
    return store;
  }
  static SharedPreferences prefs(Context c){return c.getSharedPreferences("journal_v1",0);}
  static final String CONTEXT="contextLog";
  boolean contextEnabled(){
    return options.getBoolean("on",false)&&options.getBoolean(CONTEXT,false);
  }
  int contextConsent(){return options.getInt("contextEpoch",0);}
  SharedPreferences.Editor disableContext(SharedPreferences.Editor editor){
    return editor.remove(CONTEXT).putInt("contextEpoch",contextConsent()+1);
  }
  // Called on the encrypted journal queue. A revoke/re-enable cycle also invalidates old snapshots.
  void addContext(JSONObject event,TraceContext snapshot,String[] matches)throws JSONException{
    if(snapshot==null||!contextEnabled()||snapshot.consent!=contextConsent())return;
    event.put("context",new JSONObject()
        .put("previous",new JSONArray(Arrays.asList(snapshot.previous)))
        .put("domain",snapshot.domain)
        .put("voiceAvailable",snapshot.voiceAvailable)
        .put("spokenMatches",snapshot.voiceAvailable?new JSONArray(Arrays.asList(matches)):new JSONArray()));
  }
  final Context ctx;
  final SharedPreferences options;
  final String alias;
  private SecretKey device;
  Journal(Context c,String name,String key){
    super(c,name,null,1);ctx=c;alias=key;
    options=key.equals(ALIAS)?prefs(c):c.getSharedPreferences(key,0);
  }
  @Override public void onCreate(SQLiteDatabase db){
    db.execSQL("CREATE TABLE entries(n INTEGER PRIMARY KEY AUTOINCREMENT, data BLOB NOT NULL)");
  }
  @Override public void onUpgrade(SQLiteDatabase db,int before,int after){throw new IllegalStateException();}
  static String uid(){return UUID.randomUUID().toString().replace("-","");}
  private SecretKey key() throws Exception{
    if(device!=null)return device;
    KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
    if(ks.containsAlias(alias))device=(SecretKey)ks.getKey(alias,null);
    else{
      if(options.contains("wrapped")||count()!=0)throw new GeneralSecurityException();
      KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
      g.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
          .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
          .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
      device=g.generateKey();
    }
    return device;
  }
  static byte[] encrypt(SecretKey secret,byte[] plain,byte[] aad)throws Exception{
    Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.ENCRYPT_MODE,secret);c.updateAAD(aad);
    byte[] iv=c.getIV();if(iv.length!=12)throw new GeneralSecurityException();
    byte[] sealed=new byte[12+c.getOutputSize(plain.length)];
    System.arraycopy(iv,0,sealed,0,12);
    if(c.doFinal(plain,0,plain.length,sealed,12)!=sealed.length-12)throw new GeneralSecurityException();
    return sealed;
  }
  private byte[] open(byte[] sealed,byte[] aad)throws Exception{
    Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,sealed,0,12));
    c.updateAAD(aad);return c.doFinal(sealed,12,sealed.length-12);
  }
  private byte[] exportKey()throws Exception{
    String saved=options.getString("wrapped",null);
    if(saved!=null)return open(Base64.decode(saved,Base64.NO_WRAP),HEADER);
    byte[] value=new byte[32];new SecureRandom().nextBytes(value);
    String encoded=Base64.encodeToString(encrypt(key(),value,HEADER),Base64.NO_WRAP);
    if(!options.edit().putString("wrapped",encoded).putString("source",uid().substring(0,12)).commit())
      throw new IOException();
    return value;
  }
  String readerKey()throws Exception{
    byte[] raw=exportKey();
    try{return Base64.encodeToString(raw,Base64.NO_WRAP);}finally{Arrays.fill(raw,(byte)0);}
  }
  static String cleanWord(String w){
    return w!=null && w.matches("[\\p{L}\\p{M}’'\\-]{1,60}")?w:"";
  }
  interface Fill {void fill(JSONObject data)throws Exception;}
  void record(String id,String kind,Fill fill){
    if(!options.getBoolean("on",false))return;
    long now=System.currentTimeMillis();
    int generation=options.getInt("generation",0);
    IO.execute(()->{
      if(generation!=options.getInt("generation",0))return;
      try{
        JSONObject event=new JSONObject().put("v",1).put("id",id).put("type",kind)
            .put("time",now).put("build",BuildConfig.VERSION_NAME);
        fill.fill(event);insert(event);
      }catch(Exception e){options.edit().putBoolean("write_error",true).apply();}
    });
  }
  void insert(JSONObject event)throws Exception{
    byte[] plain=event.toString().getBytes(StandardCharsets.UTF_8);
    ContentValues row=new ContentValues();
    try{row.put("data",encrypt(key(),plain,LOCAL));}finally{Arrays.fill(plain,(byte)0);}
    getWritableDatabase().insertOrThrow("entries",null,row);
  }
  long count(){return DatabaseUtils.queryNumEntries(getReadableDatabase(),"entries");}
  long pending(){return DatabaseUtils.queryNumEntries(getReadableDatabase(),"entries","n>?",new String[]{""+options.getLong("last",0)});}
  void erase()throws Exception{
    disableContext(options.edit()).remove(PLAIN).remove(METRICS).remove("metricsLast").commit();
    summaryFile().delete();
    getWritableDatabase().delete("entries",null,null);
    options.edit().remove("last").remove("write_error").remove("sent").remove("export_error").commit();
    // The device-specific export key must remain available for independent copies.
  }
  static final int LIMIT=8*1024*1024;
  static class Batch {
    byte[] file; long last; String name; int count; boolean clearText;
  }
  Batch pack(long after,int limit)throws Exception{
    return pack(after,limit,null,false);
  }
  private boolean plainUsb(String dest){
    return USB.equals(dest)&&USB.equals(options.getString("dest",USB))&&options.getBoolean(PLAIN,false);
  }
  private void checkPlain(String dest,boolean scheduled)throws IOException{
    if(!plainUsb(dest)||(scheduled&&!options.getBoolean("daily",false))||
        Thread.currentThread().isInterrupted())throw new IOException("Export lisible interrompu");
  }
  Batch pack(long after,int limit,JournalSummary summary,boolean clearText)throws Exception{
    if(clearText)checkPlain(USB,false);
    ByteArrayOutputStream buf=new ByteArrayOutputStream();
    Batch b=new Batch();b.clearText=clearText;
    byte[] raw=exportKey();
    String src=options.getString("source",null);
    try(Cursor rs=getReadableDatabase().rawQuery("SELECT n,data FROM entries WHERE n>? ORDER BY n",new String[]{""+after})){
      if(src==null||!src.matches("[a-f0-9]{12}"))throw new GeneralSecurityException();
      while(rs.moveToNext()){
        byte[] ciphertext=rs.getBlob(1);
        if(buf.size()+ciphertext.length+90>limit&&b.count>0)break;
        byte[] plain=open(ciphertext,LOCAL);
        try{
          if(plain.length==0||plain[0]!='{')throw new GeneralSecurityException();
          b.last=rs.getLong(0);b.count++;
          if(summary!=null)summary.accept(b.last,plain);
          buf.write(("{\"seq\":"+b.last+",\"source\":\""+src+"\",").getBytes(StandardCharsets.UTF_8));
          buf.write(plain,1,plain.length-1);buf.write('\n');
        }finally{Arrays.fill(plain,(byte)0);}
      }
      if(b.count==0)return null;
      if(clearText)checkPlain(USB,false);
      byte[] content=buf.toByteArray();
      if(clearText)b.file=content;
      else try{
        byte[] crypt=encrypt(new SecretKeySpec(raw,"AES"),content,HEADER);
        b.file=new byte[HEADER.length+crypt.length];
        System.arraycopy(HEADER,0,b.file,0,HEADER.length);
        System.arraycopy(crypt,0,b.file,HEADER.length,crypt.length);
      }finally{Arrays.fill(content,(byte)0);}
      b.name="MediDicte-"+src+"-"+new java.text.SimpleDateFormat("yyyyMMdd",Locale.ROOT).format(new Date())
          +"-"+uid().substring(0,12)+(clearText?".jsonl":".mdlog");
      return b;
    }finally{Arrays.fill(raw,(byte)0);}
  }
  private void send(Uri uri,byte[] body,boolean verify)throws Exception{
    ContentResolver r=ctx.getContentResolver();
    try(OutputStream s=r.openOutputStream(uri,"w")){
      if(s==null)throw new IOException();s.write(body);
    }
    if(!verify)return;
    try(InputStream s=r.openInputStream(uri)){
      if(s==null)throw new IOException();
      byte[] part=new byte[32768];int total=0;
      for(int n;(n=s.read(part))!=-1;){
        if(total+n>body.length)throw new IOException();
        for(int i=0;i<n;i++)if(part[i]!=body[total+i])throw new IOException();
        total+=n;
      }
      if(total!=body.length)throw new IOException();
    }
  }
  int writeSingle(Uri uri)throws Exception{
    Batch b=pack(0,24*1024*1024);
    if(b==null)return 0;
    if(count()!=b.count)throw new IOException("lot");
    send(uri,b.file,false);return b.count;
  }
  Uri publish(String dest,Batch b)throws Exception{
    return publish(dest,b,false);
  }
  Uri publish(String dest,Batch b,boolean scheduled)throws Exception{
    if(b.clearText)checkPlain(dest,scheduled);
    ContentResolver r=ctx.getContentResolver();boolean usb=USB.equals(dest);
    Uri uri;
    if(usb){
      ContentValues row=new ContentValues();
      row.put(MediaStore.MediaColumns.DISPLAY_NAME,b.name);
      row.put(MediaStore.MediaColumns.RELATIVE_PATH,"Documents/MediDicte");
      row.put(MediaStore.MediaColumns.MIME_TYPE,b.name.endsWith(".json")?"application/json":"application/octet-stream");
      row.put(MediaStore.MediaColumns.IS_PENDING,1);
      uri=r.insert(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),row);
    }else{
      Uri tree=Uri.parse(dest);
      Uri parent=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
      uri=DocumentsContract.createDocument(r,parent,"application/octet-stream",b.name);
    }
    if(uri==null)throw new IOException();
    try{
      if(b.clearText)checkPlain(dest,scheduled);
      send(uri,b.file,true);
      if(usb){
        if(b.clearText)checkPlain(dest,scheduled);
        ContentValues ready=new ContentValues();ready.put(MediaStore.MediaColumns.IS_PENDING,0);
        if(r.update(uri,ready,null,null)!=1)throw new IOException();
      }
    }catch(Exception failure){
      try{if(usb)r.delete(uri,null,null);else DocumentsContract.deleteDocument(r,uri);}catch(Exception ignored){}
      throw failure;
    }
    return uri;
  }
  private AtomicFile summaryFile(){
    return new AtomicFile(new File(ctx.getNoBackupFilesDir(),alias+".summary"));
  }
  private boolean metricsAllowed(String dest,boolean scheduled){
    return USB.equals(dest)&&USB.equals(options.getString("dest",USB))&&options.getBoolean(METRICS,false)
        &&(!scheduled||options.getBoolean("daily",false))&&!Thread.currentThread().isInterrupted();
  }
  private void saveSummary(JournalSummary summary){
    // Replaceable encrypted index, never a second copy of gestures or words.
    AtomicFile file=summaryFile();
    FileOutputStream out=null;byte[] plain=null;
    try{
      plain=summary.checkpoint();
      byte[] sealed=encrypt(key(),plain,SUMMARY);
      out=file.startWrite();out.write(sealed);file.finishWrite(out);
    }catch(Exception e){if(out!=null)file.failWrite(out);}
    finally{if(plain!=null)Arrays.fill(plain,(byte)0);}
  }
  JournalSummary loadSummary(long after,boolean scheduled)throws Exception{
    AtomicFile file=summaryFile();
    JournalSummary s=new JournalSummary();
    if(file.getBaseFile().isFile()){
      try{
        byte[] plain=open(file.readFully(),SUMMARY);
        try{s=JournalSummary.restore(plain);}finally{Arrays.fill(plain,(byte)0);}
      }catch(Exception e){file.delete();}
    }
    // Migrate old exports only once. New rows are counted during pack() with no extra decrypt.
    if(s.lastSeq<after){
      try(Cursor rs=getReadableDatabase().rawQuery(
          "SELECT n,data FROM entries WHERE n>? AND n<=? ORDER BY n",new String[]{""+s.lastSeq,""+after})){
        while(rs.moveToNext()){
          if(!metricsAllowed(USB,scheduled))return null;
          byte[] plain=open(rs.getBlob(1),LOCAL);
          try{s.accept(rs.getLong(0),plain);}finally{Arrays.fill(plain,(byte)0);}
        }
      }
    }
    return s;
  }
  Uri publishSummary(String dest,JournalSummary summary,boolean scheduled)throws Exception{
    if(summary==null||!metricsAllowed(dest,scheduled)||summary.events==0||
       summary.lastSeq!=options.getLong("last",0)||summary.lastSeq<=options.getLong("metricsLast",0))return null;
    String src=options.getString("source","");
    if(!src.matches("[a-f0-9]{12}"))throw new IOException();
    Batch b=new Batch();
    b.name="MediDicte-Bilan-"+src+"-"+new java.text.SimpleDateFormat("yyyyMMdd",Locale.ROOT)
        .format(new Date())+"-"+summary.lastSeq+".json";
    b.file=summary.totals().toString().getBytes(StandardCharsets.UTF_8);
    if(!metricsAllowed(dest,scheduled))return null;
    Uri uri=publish(USB,b);
    saveSummary(summary);
    if(!options.edit().putLong("metricsLast",summary.lastSeq).remove("export_error").commit())throw new IOException();
    return uri;
  }
  int export(String dest,boolean all,boolean scheduled)throws Exception{
    boolean clearText=plainUsb(dest);
    long cursor=all?0:options.getLong("last",0);int num=0;
    JournalSummary summary=metricsAllowed(dest,scheduled)&&
      (cursor>options.getLong("metricsLast",0)||all||pending()>0)?loadSummary(cursor,scheduled):null;
    while(true){
      if(scheduled && (!options.getBoolean("daily",false)||!dest.equals(options.getString("dest",USB))||
        Thread.currentThread().isInterrupted()))break;
      if(clearText!=plainUsb(dest))break;
      Batch b=pack(cursor,LIMIT,summary,clearText);if(b==null)break;
      try{
        if(clearText!=plainUsb(dest))break;
        publish(dest,b,scheduled);
      }finally{if(clearText)Arrays.fill(b.file,(byte)0);}
      if(clearText!=plainUsb(dest))break;
      cursor=b.last;num+=b.count;
      if(dest.equals(options.getString("dest",USB))){
        if(!options.edit().putLong("last",Math.max(cursor,options.getLong("last",0)))
          .putLong("sent",System.currentTimeMillis()).remove("export_error").commit())throw new IOException();
      }
    }
    publishSummary(dest,summary,scheduled);
    return num;
  }
}
