package org.diclair.ime;

import org.junit.Test;
import static org.junit.Assert.*;

public class SpaceCursorTest {
  private final SpaceCursor cursor=new SpaceCursor();
  private int at(float x,float y){return cursor.move(x,y,1,1);}

  @Test public void stableContact(){
    cursor.start(570,817);
    assertEquals(0,at(575,809));
    assertEquals(0,at(548,836));
    assertFalse(cursor.started());
  }
  @Test public void quickMotionRetainsRemainder(){
    assertEquals(3,at(116,4));
    assertEquals(1,at(128,8));
    assertEquals(-4,at(0,0));
    assertFalse(cursor.vertical());
  }
  @Test public void batchingDoesNotChangeDistance(){
    for(int dir:new int[]{1,-1})for(int stride:new int[]{1,8,19,32,48,64,96,301}){
      cursor.start(0,0);
      int steps=0;
      for(int x=stride;x<301;x+=stride)steps+=at(dir*x,0);
      steps+=at(dir*301,0);
      assertEquals(dir*9,steps);
    }
  }
  @Test public void smallDownwardStrokeFitsBeforeNavigation(){
    cursor.start(590,817.5f);
    assertEquals(1,at(594,869));
    assertTrue(cursor.vertical());
    assertEquals(-3,at(590,720));
  }
  @Test public void gradualDriftDoesNotChangeRow(){
    for(int i=1;i<=9;i++){
      assertEquals(1,at(32*i,8*i));
      assertFalse(cursor.vertical());
    }
  }
  @Test public void explicitDirectionChange(){
    assertEquals(2,at(70,0));
    assertEquals(-2,at(70,-99));
    assertTrue(cursor.vertical());
    assertEquals(-1,at(35,-99));
    assertFalse(cursor.vertical());
  }
  @Test public void verticalDominatesDiagonalNoise(){
    assertEquals(0,at(33,-40));
    assertEquals(-1,at(34,-51));
    assertTrue(cursor.vertical());
  }
  @Test public void landscapeUsesPhysicalDistance(){
    assertEquals(1,cursor.move(38,-59,2,.6f));
    assertFalse(cursor.vertical());
    cursor.start(0,0);
    assertEquals(-2,cursor.move(8,-98,2,.6f));
    assertTrue(cursor.vertical());
  }
  @Test public void newContactStartsFresh(){
    assertEquals(2,at(0,109));
    cursor.start(300,820);
    assertFalse(cursor.started());
    assertFalse(cursor.vertical());
    assertEquals(0,at(300,820));
    assertEquals(1,at(333,820));
  }
}
