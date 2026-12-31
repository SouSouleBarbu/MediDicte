package org.diclair.ime;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class WordRulesTest {
  private final WordRules rules=new WordRules(Map.of("AQFA","ACFA","mauvais","", "prévu","fixé"));
  @Test public void matchesAllCases(){
    for(String form:new String[]{"aqfa","Aqfa","aQfa","AQFA"})assertEquals("ACFA",rules.replace(form));
  }
  @Test public void accentsStayDistinct(){
    assertEquals("prevu",rules.replace("prevu"));
    assertEquals("fixé",rules.replace("pre\u0301vu"));
  }
  @Test public void punctuationAndElision(){
    assertEquals("L’ACFA, d'ACFA et ACFA.\nACFA !",rules.dictation("L’aqfa, d'AQFA et aqfa.\nAQFA !"));
  }
  @Test public void noPartialMatch(){
    String input="XAQFA AAQFA AQFAX AQFA2 AQFA-12 _AQFA AQFA_2 x@aqfa.fr aqfa.org https://x.fr/aqfa";
    assertEquals(input,rules.dictation(input));
  }
  @Test public void hideIsNotReplacement(){
    assertEquals("mauvais",rules.replace("mauvais"));
    assertEquals("Mauvais.",rules.dictation("Mauvais."));
    assertArrayEquals(new String[]{"correct"},rules.suggestions(new String[]{"Mauvais","correct","mauvais"}));
  }
  @Test public void duplicateSuggestionsCollapse(){
    assertArrayEquals(new String[]{"ACFA","autre"},rules.suggestions(new String[]{"AQFA","ACFA","autre"}));
  }
  @Test public void onlyWholeWordsInPreferences(){
    for(String key:new String[]{"", "à bientôt","...","123","/url","a---b","a@x.fr","aaaa\nbbb"})assertEquals("",WordRules.key(key));
    assertEquals("aujourd'hui",WordRules.key("Aujourd’hui"));
  }
  @Test public void isolatedSpeechOnly(){
    assertEquals("ACFA.",rules.dictation("À QFA."));
    assertEquals(" ACFA !",rules.dictation(" A Q F A !"));
    assertEquals("ACFA.",rules.dictation("A.Q.F.A."));
    assertEquals("Transmettre à QFA.",rules.dictation("Transmettre à QFA."));
    assertEquals("À QFA la semaine prochaine",rules.dictation("À QFA la semaine prochaine"));
    assertEquals("À QFA.",WordRules.NONE.dictation("À QFA."));
    assertEquals("À QFA.",rules.replace("À QFA."));
  }
  @Test public void noRulesLeavesSuggestionsAlone(){
    String[] input={"AQFA","acfa","test"};
    assertSame(input,WordRules.NONE.suggestions(input));
    assertEquals("AQFA",WordRules.NONE.dictation("AQFA"));
  }
}
