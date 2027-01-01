package org.diclair.ime;

import java.util.Arrays;
import java.util.HashSet;
import org.junit.Test;
import static org.junit.Assert.*;

public class EmojiGridTest {
  @Test public void initialOrderAndPersistentFavorites(){
    String[] original=EmojiPalette.initial();
    assertEquals(27,original.length);
    assertEquals("😘",original[0]);
    String saved="";
    for(String glyph:EmojiCatalog.entries(0)){
      String[] list=EmojiPalette.recent(saved,glyph);
      assertEquals(27,new HashSet<>(Arrays.asList(list)).size());
      assertEquals(glyph,list[0]);
      for(String pinned:new String[]{"😘","❤️","👎","❌"})assertTrue(Arrays.asList(list).contains(pinned));
      saved=String.join(" ",list);
      assertArrayEquals(list,EmojiPalette.recent(saved,null));
    }
    assertArrayEquals(original,EmojiPalette.recent("del section:2 mic ABC xxx ️","bogus"));
    assertArrayEquals(original,EmojiPalette.initial());
  }

  @Test public void canReachEveryCellAndScrollBack(){
    String[][] list=new String[1+EmojiCatalog.size()][];
    list[0]=EmojiPalette.initial();
    for(int i=1;i<list.length;i++)list[i]=EmojiCatalog.entries(i-1);
    EmojiGrid grid=new EmojiGrid(list,674,true);
    for(int s=0;s<list.length;s++){
      grid.section(s);
      assertEquals(s,grid.sectionAt(grid.offset()));
      assertEquals("",grid.get(0,5));
      for(int i=0;i<list[s].length;i++){
        grid.move(grid.offset()+grid.cellTop(s,i)-40);
        assertEquals(list[s][i],grid.get(i%9,grid.cellTop(s,i)+56));
      }
    }
    grid.move(Integer.MAX_VALUE);
    assertEquals(grid.limit(),grid.offset());
    assertEquals("",grid.get(5,674));
    grid.move(-400);
    assertEquals(0,grid.offset());
    assertEquals("",grid.get(-1,180));
    assertEquals("",grid.get(9,180));
  }

  @Test public void multipleCodepointsAndSearch(){
    String[] group={"❤️","🇫🇷","👩🏼‍⚕️","👍🏾","👩‍👩‍👧‍👦"};
    EmojiGrid g=new EmojiGrid(new String[][]{group},275,false);
    for(int i=0;i<group.length;i++){
      assertEquals(group[i],g.get(i,0));
      assertEquals(group[i],EmojiPalette.recent("",group[i])[0]);
    }
    assertEquals("",g.get(5,20));
    g.move(900);
    assertEquals(0,g.offset());
    g.resize(40);
    g.move(100);
    assertEquals(74,g.offset());
    g.resize(274);
    assertEquals(0,g.offset());
    EmojiGrid empty=new EmojiGrid(new String[][]{new String[0]},200,false);
    assertEquals("",empty.get(0,0));
  }
}
