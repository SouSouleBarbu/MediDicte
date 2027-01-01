package org.diclair.ime;

import org.junit.Test;
import static org.junit.Assert.*;

public class TouchAdaptTest {
  private static float[] path(){
    // AZERTY "az" with a known +12/-18 offset on both endpoints.
    return new float[]{60,51,0,114,52,30,168,51,60};
  }

  @Test public void needsConsistentEvidence(){
    TouchAdapt m=new TouchAdapt();
    assertFalse(m.tap(.32,0));assertFalse(m.tap(0,-.32));
    assertFalse(m.tap(Double.NaN,0));assertFalse(m.tap(0,Double.NEGATIVE_INFINITY));
    for(int i=1;i<TouchAdapt.MIN_SAMPLES;i++)assertTrue(m.tap(.2,-.18));
    assertEquals(0,m.dx(.12f),0);assertEquals(0,m.dy(.12f),0);
    float[] input=path();assertFalse(m.adjust(input));assertArrayEquals(path(),input,0);
    m.tap(.2,-.18);
    float first=m.dx(.12f);assertTrue(first>0&&first<.01);
    for(int i=0;i<50;i++)m.tap(.2,-.18);
    assertEquals(.12f,m.dx(.12f),0);assertEquals(-.12f,m.dy(.12f),0);
    for(int i=0;i<300;i++)m.tap(-.17,.17);
    assertTrue(m.dx(.12f)<-.11&&m.dy(.12f)>.11);
  }

  @Test public void noDriftDoesNotMoveTheGrid(){
    TouchAdapt m=new TouchAdapt();
    for(int i=0;i<80;i++)m.tap(i%2==0?.25:-.23,.03);
    assertEquals(0,m.dx(.12f),0);assertEquals(0,m.dy(.12f),0);
    m=new TouchAdapt();
    for(int i=0;i<32;i++)m.tap(i%2==0?.30:-.18,0);
    assertEquals(0,m.dx(.12f),0);
  }

  @Test public void learnsOnlyFromPlausibleEndpoints(){
    TouchAdapt m=new TouchAdapt();
    TouchAdapt.Ends e=new TouchAdapt.Ends(path(),SwipeModel.Profile.NONE);
    assertFalse(m.confirm(e,"a"));assertFalse(m.confirm(e,"?!"));
    assertFalse(m.confirm(e,"ax"));assertFalse(m.confirm(e,"pz"));
    assertEquals(0,m.size());
    for(int i=0;i<55;i++)assertTrue(m.confirm(e,"Àz"));
    float[] decoder=path();assertTrue(m.adjust(decoder));
    for(int i=0;i<decoder.length;i+=3){
      assertEquals(path()[i]-108*.06,decoder[i],1e-4);
      assertEquals(path()[i+1]+161*.06,decoder[i+1],1e-4);
      assertEquals(path()[i+2],decoder[i+2],0);
    }
  }

  @Test public void aggregateRoundTripAndInvalidData(){
    TouchAdapt m=new TouchAdapt();
    for(int i=0;i<68;i++)m.tap(.12,-.11);
    assertEquals(m.encode(),TouchAdapt.decode(m.encode()).encode());
    for(String invalid:new String[]{null,"","999,.1,0,.01,0","20,.2,0,.01,0","40,NaN,0,0,0","20,0,0,42,0","20,0,0,-1,0"})
      assertEquals(0,TouchAdapt.decode(invalid).size());
  }
}
