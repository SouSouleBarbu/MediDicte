package org.diclair.ime;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.util.*;

public final class HistoryProfileTest {
  private HistoryProfile profile(boolean mail){
    Set<String> words=new HashSet<>(Arrays.asList("notre prochaine réunion au bureau futur voyage village est".split(" ")));
    HistoryProfile.Builder b=new HistoryProfile.Builder(words);
    for(int i=0;i<12;i++){
      String text=(mail?"Notre prochaine réunion au bureau ":"Notre futur voyage ")+i;
      b.accept(text);b.accept(text);
    }
    return b.finish();
  }
  @Test public void sources(){
    HistoryProfile a=profile(true),b=profile(false),c=HistoryProfile.combine(a,b);
    assertEquals(12,a.messages);assertEquals(24,c.messages);
    assertTrue(a.favorites("notre prochaine",Collections.emptyList()).contains("réunion"));
    assertTrue(b.favorites("notre prochaine",Collections.emptyList()).isEmpty());
    assertTrue(c.favorites("notre futur",Collections.emptyList()).contains("voyage"));
    assertEquals("choix",c.favorites("notre futur",Collections.singletonList("choix")).get(0));
    assertEquals("réunion",c.accent("reunion","Notre prochaine "));
    assertEquals("",b.accent("reunion","Notre prochaine "));
    assertEquals("",c.accent("reunion",""));
  }
  @Test public void nextOnlyFillsFreeSlots()throws Exception{
    HistoryProfile p=profile(false);
    String left="Notre futur ";
    for(String row:Arrays.asList("","notre futur\tprojet\n","notre futur\tprojet commun\n","notre futur\tprojet commun est\n")){
      NextWords m=new NextWords(new ByteArrayInputStream(row.getBytes("UTF-8")));
      List<String> none=Collections.emptyList();
      String[] base=m.predict(left,"",none);
      String[] safe=p.next(m,left,none,false);
      assertArrayEquals(base,Arrays.copyOf(safe,base.length));
      assertTrue(safe.length<=3);
      if(base.length<3)assertEquals("voyage",safe[base.length]);
      assertEquals("voyage",p.next(m,left,none,true)[0]);
      for(boolean first:new boolean[]{false,true}){
        assertEquals("choix",p.next(m,left,Collections.singletonList("choix"),first)[0]);
        assertArrayEquals(base,HistoryProfile.empty().next(m,left,none,first));
      }
    }
  }
  @Test public void ranking(){
    String[] words={"village","voyage","volage"};
    assertSame(words,profile(true).rerank(words,""));
    assertArrayEquals(new String[]{"voyage","village","volage"},profile(false).rerank(words,"notre futur "));
    assertSame(words,profile(false).rerank(words,""));
    assertSame(words,profile(false).rerank(words,"dans ce "));
    assertEquals("village",words[0]);
    assertSame(words,HistoryProfile.empty().rerank(words,""));
    String[] guarded={"droite","voyage"};
    assertSame(guarded,profile(false).rerank(guarded,""));
  }
  @Test public void minimumAndNames(){
    HistoryProfile.Builder b=new HistoryProfile.Builder(new HashSet<>(Arrays.asList("notre","paris","réunion")));
    b.accept("notre réunion");b.accept("notre réunion.");b.accept("notre réunion");
    b.accept("notre Paris au nord");b.accept("notre Paris au sud");b.accept("notre Paris au centre");
    HistoryProfile p=b.finish();assertEquals(1,p.size());assertEquals(0,p.count("paris"));
    assertEquals(0,p.count("réunion"));assertEquals(5,p.count("notre"));
  }
  @Test public void roundTrip()throws Exception{
    HistoryProfile p=profile(true);
    ByteArrayOutputStream out=new ByteArrayOutputStream();p.write(out);
    HistoryProfile r=HistoryProfile.read(new ByteArrayInputStream(out.toByteArray()));
    assertEquals(p.size(),r.size());assertEquals(p.messages,r.messages);
    assertEquals(p.count("notre prochaine réunion"),r.count("notre prochaine réunion"));
    assertThrows(IOException.class,()->HistoryProfile.read(new ByteArrayInputStream(new byte[8])));
  }
}
