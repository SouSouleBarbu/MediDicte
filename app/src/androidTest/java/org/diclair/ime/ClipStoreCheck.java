package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.database.Cursor;
import android.os.Bundle;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/** Synthetic clips only, without even querying the device clipboard. */
final class ClipStoreCheck {
  private static void require(boolean valid,String message){
    if(!valid)throw new AssertionError(message);
  }
  private static byte[] payload(ClipStore store,long id){
    try(Cursor row=store.getReadableDatabase().rawQuery(
        "SELECT fingerprint,payload FROM clips WHERE id=?",new String[]{Long.toString(id)})){
      require(row.moveToFirst()&&row.getBlob(0).length==32,"Index privé");
      return row.getBlob(1);
    }
  }
  static void run(Instrumentation test,Bundle result)throws Exception{
    Context ctx=test.getTargetContext();
    if(!"org.diclair.ime.verification".equals(ctx.getPackageName()))return;
    String a="  Texte-fictif-unique-clip     Écho\n  🌳  ";
    String b="Seconde copie de test";
    char[] block=new char[74000];
    Arrays.fill(block,'é');
    String large=new String(block)+" Fin de copie ✔\n";
    long newest,other,first;
    try(ClipStore store=new ClipStore(ctx)){
      require(store.list(0,1).isEmpty(),"Historique de test non vierge");
      require(new File(store.getDatabaseName()).getParentFile().equals(ctx.getNoBackupFilesDir()),
          "Dossier de stockage");
      store.add("");
      store.add(null);
      store.add(a);
      List<ClipStore.Item> page=store.list(0,3);
      require(page.size()==1&&a.equals(page.get(0).text)&&page.get(0).time>0,"Première copie");
      first=page.get(0).id;
      byte[] old=payload(store,first);
      require(!new String(old,StandardCharsets.ISO_8859_1).contains("Texte-fictif-unique-clip"),
          "Copie en clair");
      store.add(b);
      other=store.list(0,1).get(0).id;
      store.add(a);
      page=store.list(0,4);
      require(page.size()==2&&a.equals(page.get(0).text)&&page.get(1).id==other,"Déduplication");
      newest=page.get(0).id;
      byte[] fresh=payload(store,newest);
      require(newest>other&&store.get(first)==null,"Identifiants périmés");
      require(!Arrays.equals(Arrays.copyOf(old,12),Arrays.copyOf(fresh,12)),"Nonce réutilisé");
      store.add(large);
      require(store.list(0,0).isEmpty()&&store.list(3,1).isEmpty(),"Pagination vide");
    }
    try(ClipStore store=new ClipStore(ctx)){
      List<ClipStore.Item> page=store.list(0,2);
      require(page.size()==2&&large.equals(page.get(0).text)&&a.equals(page.get(1).text),
          "Réouverture et grande copie");
      require(b.equals(store.list(2,1).get(0).text)&&b.equals(store.get(other).text),"Pagination");
      store.remove(newest);
      require(store.get(newest)==null&&store.list(0,3).size()==2,"Effacement unitaire");
      store.clear();
    }
    try(ClipStore store=new ClipStore(ctx)){
      require(store.list(0,2).isEmpty()&&store.get(other)==null,"Effacement après réouverture");
      store.add(a);
      require(store.list(0,1).get(0).id>newest,"Identifiant réutilisé");
      store.clear();
    }
    result.putString("clipboard_store","PASS");
  }
}
