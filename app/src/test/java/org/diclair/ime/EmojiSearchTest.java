package org.diclair.ime;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public class EmojiSearchTest {
  private static void first(String glyph,String... queries){
    for(String query:queries){
      String[] found=EmojiSearch.find(query);
      assertTrue(query,found.length>0);
      assertEquals(query,glyph,found[0]);
    }
  }

  @Test public void frenchFavoritesAndPrefixes(){
    first("😘","bisou","biso","bisous","bise","embrasser");
    first("❤️","coeur","cœur","CŒUR","CŒ","coeu","cœur rouge","amour");
    first("👍","pouce","pouce levé","pouce HAUT","pouce vers le haut");
    first("👎","pouce bas","pouce ba","pouce en bas","bas pouce","pouce vers le bas");
    first("❌","croix","croix rouge","croi");
    first("😂","rire","rires","rire aux larmes","MDR");
    first("😉","clin d’œil","clin d'oeil","clin  oeil");
    first("🎂","anniversaire","gâteau");
  }

  @Test public void multipleWordsAndDerivedNames(){
    first("💙","CŒUR bleu","coeur bl");
    first("🇫🇷","france","drapeau français","Drapeau : France","france drapeau","le drapeau de France");
    first("🇨🇦","drapeau cana","Canada","drapeau du canada");
    first("🏥","hôpital","HOPITAL","ho\u0302pital");
    first("🩺","stethoscope","STÉTHOSCOPE","consultation");
    first("🫀","cœur anatomique","cardiologie");
    first("🚑","ambulance","samu");
    first("🧑‍⚕️","Médecin","docteur");
    first("👩‍⚕️","médecin femme","infirmière");
    first("🪊","trombone à coulisse");
    assertTrue(Arrays.asList(EmojiSearch.find("chien tete")).contains("🐶"));
    assertEquals(0,EmojiSearch.find("pouce hélicoptère").length);
  }

  @Test public void onlyUniqueCatalogueEntries(){
    Set<String> result=new HashSet<>();
    for(char c='a';c<='z';c++){
      String[] found=EmojiSearch.find(String.valueOf(c));
      assertEquals(found.length,new HashSet<>(Arrays.asList(found)).size());
      for(String glyph:found){
        assertTrue(glyph,EmojiCatalog.contains(glyph));
        result.add(glyph);
      }
    }
    for(int i=0;i<EmojiCatalog.size();i++)
      for(String glyph:EmojiCatalog.entries(i))assertTrue(glyph,result.contains(glyph));
  }

  @Test public void boundedAndStateless(){
    for(String input:new String[]{null,"","  ","...","zzzzz","a".repeat(5000)})
      assertEquals(0,EmojiSearch.find(input).length);
    first("❤️","❤️");
    first("👍🏿","👍🏿");
    String[] choices=EmojiSearch.find("bisou");
    choices[0]="ABC";
    first("😘","bisou");
  }
}
