package org.diclair.ime;

import java.io.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class SwipeContextTest {
  private SwipeContext engine(String gram)throws Exception{
    ByteArrayOutputStream data=new ByteArrayOutputStream();
    DataOutputStream d=new DataOutputStream(data);
    d.writeInt(1);d.writeLong(SwipeContext.code(gram));d.writeByte(255);
    return new SwipeContext(new ByteArrayInputStream(data.toByteArray()),Set.of("asthme"),Set.of("aspirine"));
  }
  static SwipeContext.Hint h(String left,String spoken,int mask){
    return new SwipeContext.Hint(left,SwipeContext.spoken(spoken),mask);
  }
  private SwipeModel.Pool pool(){
    return new SwipeModel.Pool(new String[]{"astuce","astre","astreint","asthme","aspirine"},
        new double[]{1,.6,.5,.4,.3},false);
  }
  @Test public void noEvidence()throws Exception{
    SwipeContext ctx=engine("- de aspirine");
    for(int i=0;i<8;i++)assertArrayEquals(pool().firstThree().words,ctx.apply(pool(),h("","",i)).words);
    assertArrayEquals(pool().firstThree().words,ctx.apply(pool(),h("Traitement par ","asthme",0)).words);
  }
  @Test public void ngramsDoNotDoubleCount()throws Exception{
    SwipeContext ctx=engine("- un asthme");
    assertEquals(.44*.76*5,ctx.bonus(h("un","",1),"asthme"),.00001);
    assertEquals("asthme",engine("par un asthme").apply(pool(),h("par un ","",1)).words[0]);
    assertEquals("astuce",ctx.apply(pool(),h("un. ","",1)).words[0]);
  }
  @Test public void domain()throws Exception{
    SwipeContext ctx=engine("");
    assertEquals("asthme",ctx.apply(pool(),h("Le patient présente un ","",2)).words[0]);
    assertEquals("aspirine",ctx.apply(pool(),h("Traitement par ","",2)).words[0]);
    assertEquals("astuce",ctx.apply(pool(),h("Traitement par ","",1)).words[0]);
    assertEquals("astuce",ctx.apply(pool(),h("Traitement par.\nMon ","",2)).words[0]);
  }
  @Test public void voiceWholeWordsOnly()throws Exception{
    SwipeContext ctx=engine("");
    assertEquals("asthme",ctx.apply(pool(),h("","Antécédent d’ASTHME.",4)).words[0]);
    assertEquals("astuce",ctx.apply(pool(),h("","Asthmes",4)).words[0]);
    assertEquals("astuce",ctx.apply(pool(),h("","asthme",3)).words[0]);
    assertFalse(SwipeContext.spoken("Chat").contains("chat"));
  }
  @Test public void warningOnFlip()throws Exception{
    SwipeContext ctx=engine("");
    assertTrue(ctx.apply(pool(),h("Traitement par","",7)).warning);
  }
  @Test public void noNewCandidate()throws Exception{
    SwipeContext ctx=engine("");
    assertArrayEquals(pool().firstThree().words,ctx.apply(pool(),h("","inédit",4)).words);
  }
  @Test public void recognizesBundledTables()throws Exception{
    SwipeContext ctx=new SwipeContext(new File("src/main/assets/glide"));
    assertEquals(.44*.76*165/51,ctx.bonus(h("à ","",1),"jeun"),.0001);
    assertEquals(2.8,ctx.bonus(h("mis sous ","",2),"metformine"),.0001);
  }
}
