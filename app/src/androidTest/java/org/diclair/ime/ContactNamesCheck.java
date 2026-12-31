package org.diclair.ime;

import android.app.Instrumentation;
import android.database.MatrixCursor;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import java.util.Arrays;
import java.util.Collections;

/** Fully synthetic rows. No provider, real contact, permissions, service or clipboard. */
final class ContactNamesCheck {
  private static void require(boolean valid,String message){
    if(!valid)throw new AssertionError(message);
  }
  private static MatrixCursor fixtures(){
    MatrixCursor rows=new MatrixCursor(new String[]{"given","family","display"});
    rows.addRow(new Object[]{"e\u0301lise-marie","LeGoff","Ignore"});
    rows.addRow(new Object[]{"Élise-Marie","LeGoff",null});
    rows.addRow(new Object[]{"  Jean\u00a0  luc ","de la TOUR",null});
    rows.addRow(new Object[]{"Noé","McDonald",null});
    rows.addRow(new Object[]{null,"O’NEILL",null});
    rows.addRow(new Object[]{null,"O'neill",null});
    rows.addRow(new Object[]{null,null,"Anouk Dupont"});
    rows.addRow(new Object[]{null,null,"NePasLire@example.invalid"});
    rows.addRow(new Object[]{null,null,"00 00 00 00 00"});
    rows.addRow(new Object[]{"42 rue Fictive",null,"Masqué"});
    rows.addRow(new Object[]{"Nom\nInterdit",null,null});
    return rows;
  }
  static void run(Instrumentation ignored,Bundle out){
    ContactNames.Snapshot data;
    try(MatrixCursor rows=fixtures()){
      data=ContactNames.read(rows,new CancellationSignal());
    }
    require(data.names.containsAll(Arrays.asList("Élise-Marie","Élise","Marie","LeGoff",
        "Élise-Marie LeGoff","Jean Luc de la Tour","Jean","Luc","Tour","McDonald",
        "Noé McDonald","O’Neill","Anouk Dupont")),"Prénoms et noms composés");
    require(data.first.containsAll(Arrays.asList("Élise-Marie","Élise","Marie","Jean Luc","Noé")),
        "Prénoms composés");
    require(!data.first.contains("LeGoff")&&!data.first.contains("Anouk")
        &&!data.first.contains("Noé McDonald"),"Noms séparés des prénoms");
    require(Collections.frequency(data.names,"Élise-Marie")==1&&!data.names.contains("O'Neill"),
        "Déduplication et accents");
    for(String name:data.names)
      require(!name.contains("@")&&!name.matches(".*\\d.*")&&!name.contains("Fictive")
          &&!name.contains("Interdit")&&!name.contains("Ignore")&&!name.contains("Masqué"),
          "Contenu non nominal");
    require(ContactNames.proper("JEAN-PAUL").equals("Jean-Paul")
        &&ContactNames.proper("mcdonald").equals("McDonald")
        &&ContactNames.proper("LeGall").equals("LeGall"),"Casse des noms");
    try{data.names.add("interdit");throw new AssertionError("Liste modifiable");}
    catch(UnsupportedOperationException expected){}
    try{data.first.clear();throw new AssertionError("Index modifiable");}
    catch(UnsupportedOperationException expected){}
    try(MatrixCursor rows=fixtures()){
      CancellationSignal cancel=new CancellationSignal();
      cancel.cancel();
      try{ContactNames.read(rows,cancel);throw new AssertionError("Lecture non annulée");}
      catch(OperationCanceledException expected){}
    }
    out.putString("contact_names_fixtures","PASS");
  }
}
