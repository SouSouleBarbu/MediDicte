package org.diclair.ime;

import static org.diclair.ime.BeamDecoder.*;
import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;

/** Pure Java fixtures. Scores are constructed logits, not speech metrics. */
public class BeamDecoderTest {
  private static String[] tokens(){
    String[] t=new String[8193];
    t[0]="<unk>";t[1]="▁port";t[2]="▁pont";t[3]="▁rouge";t[4]="▁bleu";
    t[5]="▁";t[6]="p";t[7]="o";t[8]="n";t[9]="t";t[10]="▁p";t[11]="▁po";t[12]="▁pon";
    t[13]="▁fort";t[14]="▁forte";t[15]="▁dose";t[BLANK]="<blk>";
    return t;
  }
  private static Row row(int top,int second,float gap,int jump,int requested){
    float[] v=new float[BLANK+6];Arrays.fill(v,-80f);
    v[top]=1;v[second]=1-gap;v[DURATION+jump]=0;
    return new Row(v,new State(),requested);
  }
  private static String run(Joint j,int frames,Engine.Options o)throws Exception{
    String[] vocab=tokens();o.reset();
    return BeamDecoder.search(j,vocab,frames,0,Integer.MAX_VALUE,o,
        o.intensity==0?null:new BiasGlossary(o.phrases),new BeamSafety(o.medicines),
        o.confusions==null?null:new BeamRescore.Tokenizer(vocab));
  }
  private static Engine.Options options(int beam){
    return new Engine.Options(beam,0,null,null);
  }
  private static final Joint near=(t,p,s,id)->row(1,2,.19f,1,id);
  private static final Joint split=(t,p,s,id)->t==0?row(1,2,.15f,1,id):
      p==1?row(3,4,.02f,1,id):row(4,3,7,1,id);

  @Test public void beamCanRescueInitiallySecondPath()throws Exception{
    assertEquals("port rouge",run(split,2,options(1)));
    for(int width:new int[]{3,5,0}){
      Engine.Options o=options(width);
      assertEquals("pont bleu",run(split,2,o));
      assertEquals("port rouge",o.greedy);
      assertEquals(width==0?5:width,o.usedBeam);
      assertFalse(o.review);
      assertTrue(o.uncertain);
    }
  }

  @Test public void adaptiveDoesNotRerunClearAudio()throws Exception{
    Engine.Options a=options(0);
    assertEquals("port",run((t,p,s,id)->row(1,2,7,1,id),1,a));
    assertEquals(1,a.calls);assertEquals(1,a.usedBeam);
    assertFalse(a.uncertain);
    run(near,1,a);
    assertEquals(3,a.usedBeam);
    assertTrue(a.uncertain);
  }
  @Test public void strengthAndRelativeAcousticGate()throws Exception{
    Engine.Options strong=new Engine.Options(1,3,Map.of("pont",2f),null);
    assertEquals("pont",run(near,1,strong));assertTrue(strong.boosted>0);
    assertEquals("port",strong.greedy);
    assertEquals("port",run((t,p,s,id)->row(1,2,2.4f,1,id),1,strong));
    assertEquals(0,strong.boosted);
    assertEquals("port",run(near,1,new Engine.Options(1,0,Map.of("pont",2f),null)));
  }
  @Test public void noSilentSubstitutionWithOrWithoutBoosting()throws Exception{
    Engine.Options strong=new Engine.Options(1,3,Map.of("pont",2f),Set.of("Pônt"));
    assertEquals("port",run(near,1,strong));
    assertTrue(strong.review);assertEquals("pont",strong.alternatives[0]);
    Engine.Options beam=new Engine.Options(5,0,null,Set.of("pont bleu"));
    assertEquals("port rouge",run(split,2,beam));
    assertTrue(beam.review);assertEquals("pont bleu",beam.alternatives[0]);
  }
  @Test public void protectsMedicationUnitsNumbersNegationAndSide(){
    BeamSafety s=new BeamSafety(Set.of("doliprane","acide acétylsalicylique"));
    for(String clinical:Arrays.asList("sans douleur","gauche","douleur à droite","0,25 mg","10 µg",
        "Doliprane","l’acide acétylsalicylique","perfusion de trois grammes","la dose","arrêter")){
      assertTrue(clinical,s.review(clinical,"mot"));
      assertTrue(clinical,s.review("mot",clinical));
      assertFalse(s.review(clinical,clinical));
    }
  }
  @Test public void phraseWorksAcrossAlternativeBpeSplits(){
    BiasGlossary lex=new BiasGlossary(Map.of("pied droit",1.3f,"point",1f));
    String state=lex.advance("","▁pi",2,0).tail;
    state=lex.advance(state,"ed",2,0).tail;
    assertTrue(lex.advance(state,"▁droit",2,0).reward>.5f);
    assertEquals(0,lex.advance("","▁droit",2,0).reward,0);
    assertEquals(0,lex.advance(state,"▁droit",2,-3).reward,0);
    assertEquals(0,lex.advance(lex.advance("","▁rien",2,0).tail,"point",2,0).reward,0);
    assertTrue(lex.advance("","▁point",2,0).reward>0);
  }
  @Test public void blankKeepsPredictorAndRepeatedTokensAdvance()throws Exception{
    Engine.Options o=options(1);
    State[] initial={null};
    assertEquals("port",run((t,p,s,id)->{
      if(t==0)initial[0]=s;
      if(t==1){assertSame(initial[0],s);assertEquals(BLANK,p);}
      return t==0?row(BLANK,1,7,0,id):row(1,2,7,1,id);
    },2,o));
    assertEquals(2,o.calls);
    run((t,p,s,id)->row(1,2,7,0,id),1,o);
    assertEquals(10,o.calls);
  }
  @Test public void forcedAlternativesUseAcousticEvidenceAndRequireConfirmation()throws Exception{
    Engine.Options o=options(1);
    o.confusions=w->w.equals("port")?Arrays.asList("pont","漢字"):Collections.emptyList();
    assertEquals("port",run(near,1,o));
    assertEquals(1,o.rescored);assertTrue(o.review);
    assertArrayEquals(new String[]{"pont"},o.alternatives);
    assertEquals("port",run((t,p,s,id)->row(1,2,10,1,id),1,o));
    assertEquals(1,o.rescored);assertFalse(o.review);
    assertEquals(0,o.alternatives.length);
  }
  @Test public void forceSpanWithTwoRecognizedWords()throws Exception{
    Engine.Options o=options(1);
    o.confusions=w->w.equals("port rouge")?List.of("pont"):Collections.emptyList();
    Joint j=(t,p,s,id)->t==0?row(1,2,.2f,1,id):
        p==2?row(BLANK,1,7,1,id):row(3,4,5,1,id);
    assertEquals("port rouge",run(j,2,o));assertTrue(o.review);
    assertArrayEquals(new String[]{"pont"},o.alternatives);
  }
  @Test public void logProbabilitiesUseBothHeads(){
    Row r=row(1,BLANK,0,3,BLANK);
    assertEquals(-Math.log(2),r.logp[0],.0001);
    assertEquals(r.blank,r.forced,0);
    assertEquals(3,r.jump);assertEquals(0,r.duration[3],.0001);
  }
}
