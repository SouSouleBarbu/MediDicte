package org.diclair.ime;

import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.*;

public class SentSmsTest {
  private static List<String> parse(String xml)throws Exception{
    List<String> result=new ArrayList<>();
    HistoryImport.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)),2,Collections.emptySet(),result::add);
    return result;
  }
  @Test public void onlyOwn(){
    try{
      assertEquals(Arrays.asList("Bonsoir","Le concert"),parse("<smses><sms type='1' body='autre'/><sms type='2' body='Bonsoir'/><sms type='3' body='brouillon'/><mms msg_box='1'><parts><part ct='text/plain' text='reçu'/></parts></mms><mms msg_box='2'><parts><part ct='image/jpeg' data='AAA'/><part ct='text/plain' text='Le concert'/></parts></mms></smses>"));
    }catch(Exception e){throw new AssertionError(e);}
  }
  @Test public void noDtd(){assertThrows(IOException.class,()->parse("<!DOCTYPE smses><smses/>"));}
  @Test public void invalidArchive(){assertThrows(IOException.class,()->parse("<messages/>"));}
  @Test public void filter()throws Exception{
    assertEquals(Collections.emptyList(),parse("<smses><sms type='2' body='mot de passe secret'/><sms type='2' body='048512'/></smses>"));
  }
}
