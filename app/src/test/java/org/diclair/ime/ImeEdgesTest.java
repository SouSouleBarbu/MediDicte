package org.diclair.ime;

import org.junit.Test;
import static org.junit.Assert.*;

public class ImeEdgesTest {
  @Test public void pixelControlsAreTallerThanThePill(){
    assertEquals(126,ImeEdges.bottom(63,126,0));
    int content=ImeEdges.boardHeight(1,2.625f,2424,126);
    assertEquals(939,content);
    assertEquals(1065,content+126);
    assertTrue(content>=898);
  }
  @Test public void frameworkReservationsAreNotDoubled(){
    assertEquals(0,ImeEdges.remaining(126,126));
    assertEquals(0,ImeEdges.remaining(126,200));
    assertEquals(63,ImeEdges.remaining(126,63));
    assertEquals(126,ImeEdges.remaining(126,0));
    assertEquals(0,ImeEdges.remaining(0,0));
  }
  @Test public void landscapePreservesTheTouchableArea(){
    int content=ImeEdges.boardHeight(1,2.625f,1080,126);
    assertEquals(529,content);
    assertTrue(Math.ceil(898*content/914f)<content);
  }
  @Test public void bottomCutoutAndButtonsDoNotStack(){
    assertEquals(148,ImeEdges.bottom(148,52,73));
    assertEquals(165,ImeEdges.bottom(98,126,165));
    assertEquals(0,ImeEdges.bottom(0,0,0));
  }
  @Test public void tallNavigationBarDoesNotCompressPortraitKeys(){
    assertEquals(914,ImeEdges.boardHeight(1,2.625f,2424,200));
    assertEquals(1002,ImeEdges.boardHeight(1,2.625f,2424,0));
  }
}
