package org.diclair.ime;

import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;

public class CorrectionBookTest {
  List<String> log=new ArrayList<>();
  CorrectionBook book=new CorrectionBook((id,voice,before,after,status)->log.add(id+" "+before+">"+after+" "+status));
  @Test public void privateFields(){
    for(int t:new int[]{0,2,3,4,0x81,0x91,0xe1,0x21,0x11,0xd1,0x71})assertFalse(CorrectionBook.allowed(t,0));
    assertFalse(CorrectionBook.allowed(1,0x1000000));
    assertTrue(CorrectionBook.allowed(1|0x20000,0));
  }
  @Test public void swipeThenSecondChoiceWithSpace(){
    book.gesture("a",8,"tox");book.edit(7,11," toux","suggestion");book.finish();
    assertEquals(Arrays.asList("a tox>toux suggestion"),log);
  }
  @Test public void dictateOneWordCorrection(){
    book.voice("d",2,"Une aqfa connue.");
    book.edit(7,8,"c","manual");book.finish();
    assertEquals(Arrays.asList("d-4 aqfa>acfa manual"),log);
  }
  @Test public void deleteAndTypeOver(){
    book.gesture("x",3,"vile");book.edit(2,7,"","suggestion");book.checkpoint();
    int i=2;for(String c:Arrays.asList("v","i","l","l","e")){book.edit(i,i,c,"manual");i++;}
    book.edit(i,i," ","manual");book.finish();
    assertEquals(Arrays.asList("x vile> deleted","x vile>ville manual"),log);
  }
  @Test public void secondSwipeAfterRemoval(){
    book.gesture("x",4,"article");book.edit(3,11,"","suggestion");book.checkpoint();
    book.edit(3,3," artiste","glide");book.finish();
    assertEquals(Arrays.asList("x article> deleted","x article>artiste glide"),log);
  }
  @Test public void noCorrectionNeverMeansConfirmed(){
    book.gesture("i",0,"rein");book.edit(4,4," ","manual");book.edit(5,5,"x","manual");book.finish();
    assertEquals(Arrays.asList("i rein>rein no_correction_observed"),log);
  }
  @Test public void selectedChoiceUpdatesOtherWords(){
    book.voice("zz",0,"test défaut");
    book.edit(0,4,"geste","manual");book.edit(6,12,"début","manual");book.finish();
    assertEquals(Arrays.asList("zz-0 test>geste manual","zz-5 défaut>début manual"),log);
  }
  @Test public void multipleGestureAndIndependentTypedWord(){
    book.gesture("a",0,"pomme");book.edit(5,5," loin","glide");book.gesture("b",6,"loin");
    book.edit(6,10,"soin","manual");book.finish();
    assertEquals(Arrays.asList("a pomme>pomme no_correction_observed","b loin>soin manual"),log);
  }
  @Test public void invalidRangeDoesNotLogOtherFields(){
    book.gesture("a",4,"mot");book.edit(-1,-1,"étranger","manual");book.finish();
    assertEquals(Arrays.asList("a mot>mot unknown"),log);
  }
}
