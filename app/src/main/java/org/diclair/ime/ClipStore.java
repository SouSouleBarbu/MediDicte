package org.diclair.ime;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteDatabaseCorruptException;
import android.database.sqlite.SQLiteOpenHelper;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Private clipboard only. Calls, including close(), are serialized by the caller. */
final class ClipStore extends SQLiteOpenHelper {
  private static final String PROVIDER="AndroidKeyStore";
  private static final String ALIAS="org.diclair.ime.clipboard.v1";
  private static final int IV=12, TAG=16;
  // Keep even very large copies below the per-row CursorWindow limit.
  private static final int CHUNK=128*1024;
  private static final String[] COLUMNS={"id","length(payload)","substr(payload,1,"+CHUNK+")"};
  private SecretKey encryption, index;

  static final class Item {
    final long id,time;
    final String text;
    private Item(long id,long time,String text){this.id=id;this.time=time;this.text=text;}
  }

  private final String base;
  ClipStore(Context context){this(context,false);}
  ClipStore(Context context,boolean dictionary){
    super(context.getApplicationContext(),
        new File(context.getNoBackupFilesDir(),dictionary?"personal-words-v1.db":"clipboard-v1.db").getAbsolutePath(),
        null,1,db->{throw new SQLiteDatabaseCorruptException("Stockage illisible");});
    base=dictionary?"org.diclair.ime.words.v1":ALIAS;
  }

  @Override public void onConfigure(SQLiteDatabase db){
    DatabaseUtils.longForQuery(db,"PRAGMA secure_delete=ON",null);
  }
  @Override public void onCreate(SQLiteDatabase db){
    db.execSQL("CREATE TABLE clips(id INTEGER PRIMARY KEY AUTOINCREMENT,"+
        " fingerprint BLOB NOT NULL UNIQUE, payload BLOB NOT NULL)");
  }
  @Override public void onUpgrade(SQLiteDatabase db,int before,int after){
    throw new IllegalStateException("Format de presse-papiers inconnu");
  }

  private SecretKey key(boolean forIndex)throws Exception{
    SecretKey saved=forIndex?index:encryption;
    if(saved!=null)return saved;
    String alias=base+(forIndex?".index":".content");
    KeyStore store=KeyStore.getInstance(PROVIDER);
    store.load(null);
    SecretKey result=(SecretKey)store.getKey(alias,null);
    if(result==null){
      // Never replace a missing key under an existing history.
      if(DatabaseUtils.queryNumEntries(getReadableDatabase(),"clips")!=0)
        throw new GeneralSecurityException("Clé indisponible");
      int purposes=forIndex?KeyProperties.PURPOSE_SIGN:
          (KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT);
      KeyGenParameterSpec.Builder spec=new KeyGenParameterSpec.Builder(alias,purposes).setKeySize(256);
      if(forIndex)spec.setDigests(KeyProperties.DIGEST_SHA256);
      else spec.setBlockModes(KeyProperties.BLOCK_MODE_GCM)
          .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE);
      KeyGenerator generator=KeyGenerator.getInstance(forIndex?
          KeyProperties.KEY_ALGORITHM_HMAC_SHA256:KeyProperties.KEY_ALGORITHM_AES,PROVIDER);
      generator.init(spec.build());
      result=generator.generateKey();
    }
    if(forIndex)index=result;else encryption=result;
    return result;
  }

  void add(String text)throws Exception{
    if(text==null||text.isEmpty())return;
    SQLiteDatabase db=getWritableDatabase();
    byte[] bytes=text.getBytes(StandardCharsets.UTF_8);
    byte[] plain=new byte[8+bytes.length];
    try{
      // A keyed index avoids storing a guessable hash of short or common texts.
      Mac mac=Mac.getInstance("HmacSHA256");
      mac.init(key(true));
      ContentValues row=new ContentValues();
      row.put("fingerprint",mac.doFinal(bytes));
      ByteBuffer.wrap(plain).putLong(System.currentTimeMillis()).put(bytes);
      Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE,key(false));
      byte[] nonce=cipher.getIV();
      if(nonce==null||nonce.length!=IV)throw new GeneralSecurityException();
      // A repeated copy gets a fresh id. Roll back the previous row on any failure.
      db.beginTransaction();
      try{
        row.put("payload",nonce);
        long id=db.insertWithOnConflict("clips",null,row,SQLiteDatabase.CONFLICT_REPLACE);
        if(id<=0)throw new IllegalStateException("Insertion impossible");
        cipher.updateAAD(ByteBuffer.allocate(8).putLong(id).array());
        byte[] sealed=Arrays.copyOf(nonce,IV+TAG+plain.length);
        if(cipher.doFinal(plain,0,plain.length,sealed,IV)!=plain.length+TAG)
          throw new GeneralSecurityException();
        row.clear();
        row.put("payload",sealed);
        if(db.update("clips",row,"id=?",new String[]{Long.toString(id)})!=1)
          throw new IllegalStateException("Écriture impossible");
        db.setTransactionSuccessful();
      }finally{db.endTransaction();}
    }finally{
      Arrays.fill(bytes,(byte)0);
      Arrays.fill(plain,(byte)0);
    }
  }

  List<Item> list(int offset,int limit)throws Exception{
    if(offset<0||limit<0)throw new IllegalArgumentException();
    List<Item> page=new ArrayList<>();
    SQLiteDatabase db=getReadableDatabase();
    try(Cursor rows=db.query("clips",COLUMNS,null,null,null,null,"id DESC",offset+","+limit)){
      while(rows.moveToNext())page.add(read(db,rows));
    }
    return page;
  }

  Item get(long id)throws Exception{
    SQLiteDatabase db=getReadableDatabase();
    try(Cursor rows=db.query("clips",COLUMNS,"id=?",new String[]{Long.toString(id)},null,null,null)){
      return rows.moveToFirst()?read(db,rows):null;
    }
  }

  private Item read(SQLiteDatabase db,Cursor row)throws Exception{
    long id=row.getLong(0);
    int size=row.getInt(1);
    if(size<IV+TAG+8)throw new GeneralSecurityException("Copie incomplète");
    byte[] sealed=row.getBlob(2);
    if(size>sealed.length){
      sealed=Arrays.copyOf(sealed,size);
      for(int start=CHUNK;start<size;start+=CHUNK){
        try(Cursor part=db.rawQuery("SELECT substr(payload,?,"+CHUNK+") FROM clips WHERE id=?",
            new String[]{Integer.toString(start+1),Long.toString(id)})){
          if(!part.moveToFirst())throw new GeneralSecurityException("Copie absente");
          byte[] piece=part.getBlob(0);
          System.arraycopy(piece,0,sealed,start,piece.length);
        }
      }
    }
    Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(TAG*8,sealed,0,IV));
    cipher.updateAAD(ByteBuffer.allocate(8).putLong(id).array());
    byte[] plain=cipher.doFinal(sealed,IV,size-IV);
    try{
      return new Item(id,ByteBuffer.wrap(plain).getLong(),
          new String(plain,8,plain.length-8,StandardCharsets.UTF_8));
    }finally{Arrays.fill(plain,(byte)0);}
  }

  void remove(long id){getWritableDatabase().delete("clips","id=?",new String[]{Long.toString(id)});}
  void clear(){getWritableDatabase().delete("clips",null,null);}
}
