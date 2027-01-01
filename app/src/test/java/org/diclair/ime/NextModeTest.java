package org.diclair.ime;

import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.*;

public class NextModeTest {
  @Test public void fixedModes(){
    for(String left:new String[]{null,"","salut ","patient avec dyspnée "}){
      assertTrue(NextMode.PRIORITY.prioritize(left));
      assertFalse(NextMode.PRUDENT.prioritize(left));
    }
  }
  @Test public void clinical(){
    for(String s:new String[]{"Patient de 68 ans ","NFS, CRP et ","HTA sous ","PA 160/90 et ",
        "une ACFA stable. La ","amoxicilline ","prise de 5mg le ","SpO2 à ","je prends un comprimé ",
        "La douleur persiste. Il a besoin de ","hypoglycémie ","ce matin l’échographie a ",
        "J'ai des vertiges depuis ","ordonnance à refaire ","je viens pour une consultation ",
        "Coucou, ma patiente a besoin de "}) assertFalse(s,NextMode.ADAPTIVE.prioritize(s));
  }
  @Test public void ordinary(){
    for(String s:new String[]{"coucou ","on se rejoint après le ","je suis en ","je patiente ",
        "je dois scanner un document ","le bilan de la semaine ","un examen de maths ",
        "un traitement de texte ","un dîner avec les "}) assertTrue(s,NextMode.ADAPTIVE.prioritize(s));
  }
  @Test public void switching(){
    assertFalse(NextMode.ADAPTIVE.prioritize("je te rappelle. Patient avec "));
    assertTrue(NextMode.ADAPTIVE.prioritize("NFS en attente. Tu viens avec "));
    assertFalse(NextMode.ADAPTIVE.prioritize("NFS en attente. Tu viens avec le patient "));
    assertTrue(NextMode.ADAPTIVE.prioritize("ACFA "+"je vais à la gare ".repeat(9)));
    assertFalse(NextMode.ADAPTIVE.prioritize("La "));
    assertFalse(NextMode.ADAPTIVE.prioritize("Il a "));
    assertFalse(NextMode.ADAPTIVE.prioritize("Elle est en "));
    assertFalse(NextMode.ADAPTIVE.prioritize("Bonjour docteur, je "));
    assertTrue(NextMode.ADAPTIVE.prioritize("Je suis "));
    assertTrue(NextMode.ADAPTIVE.prioritize("Le train arrive à "));
    assertFalse(NextMode.ADAPTIVE.prioritize(null));
  }
  @Test public void realRanking()throws Exception{
    NextWords model=new NextWords(new ByteArrayInputStream(
        "le prochain\tmois jour train\n".getBytes(StandardCharsets.UTF_8)));
    HistoryProfile.Builder b=new HistoryProfile.Builder(new HashSet<>(Arrays.asList("le","prochain","voyage")));
    for(String w:new String[]{"demain","en bus","à vélo","en train"})b.accept("le prochain voyage "+w);
    HistoryProfile profile=b.finish();
    String a="je réserve le prochain ", m="Patient hospitalisé pour le prochain ";
    List<String> none=Collections.emptyList();
    assertEquals("mois",profile.next(model,"le prochain ",none,NextMode.ADAPTIVE)[0]);
    assertEquals("voyage",profile.next(model,a,none,NextMode.ADAPTIVE)[0]);
    assertArrayEquals(profile.next(model,m,none,false),profile.next(model,m,none,NextMode.ADAPTIVE));
    assertArrayEquals(model.predict(a),HistoryProfile.empty().next(model,a,none,NextMode.ADAPTIVE));
    for(String ctx:new String[]{a,m})assertEquals("weekend",
        profile.next(model,ctx,Collections.singletonList("weekend"),NextMode.ADAPTIVE)[0]);
  }
}
