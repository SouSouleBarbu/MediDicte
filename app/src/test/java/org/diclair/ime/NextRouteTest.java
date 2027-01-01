package org.diclair.ime;

import org.junit.Test;
import static org.junit.Assert.*;
import static org.diclair.ime.NextMode.*;

public class NextRouteTest {
  @Test public void messengersAlwaysPrioritizeInAdaptive() {
    for(String p:new String[]{"com.whatsapp","com.whatsapp.w4b","com.google.android.apps.messaging",
        "com.samsung.android.messaging","com.android.mms","org.example.sms"}){
      NextMode resolved=NextRoute.choose(ADAPTIVE,p,"org.example.sms","org.mozilla.firefox");
      assertEquals(PRIORITY,resolved);
      assertTrue(resolved.prioritize("Patiente avec HTA et "));
    }
  }
  @Test public void noHeuristicsOrCrossAppState() {
    for(String p:new String[]{"com.whatsapp.fake","org.fake.com.whatsapp","com.google.android.apps.messaging.ui",
        "com.example.sms","com.whatsapp ","","COM.WHATSAPP",null})
      assertEquals(ADAPTIVE,NextRoute.choose(ADAPTIVE,p,"",""));
    assertEquals(ADAPTIVE,NextRoute.choose(ADAPTIVE,"com.android.chrome",null,null));
    assertEquals(PRIORITY,NextRoute.choose(ADAPTIVE,"org.a","org.a",""));
    assertEquals(ADAPTIVE,NextRoute.choose(ADAPTIVE,"org.a","org.b",""));
  }
  @Test public void onlyChosenBrowser() {
    String ff="org.mozilla.firefox";
    assertEquals(PRUDENT, NextRoute.choose(ADAPTIVE,ff,null,ff));
    assertEquals(ADAPTIVE,NextRoute.choose(ADAPTIVE,ff,null,""));
    assertEquals(ADAPTIVE,NextRoute.choose(ADAPTIVE,"com.android.chrome",null,ff));
    assertEquals(ADAPTIVE,NextRoute.choose(ADAPTIVE,"fake",null,"fake"));
    assertFalse(NextRoute.choose(ADAPTIVE,ff,null,ff).prioritize("Je suis "));
    assertTrue(NextRoute.choose(ADAPTIVE,"com.android.chrome",null,ff).prioritize("Je suis "));
  }
  @Test public void medicalAppsAreExactAndRemovable(){
    for(String id:NextRoute.MEDICAL) {
      assertEquals(PRUDENT, NextRoute.choose(ADAPTIVE,id,"",""));
      assertEquals(ADAPTIVE, NextRoute.choose(ADAPTIVE,id+".fake","",""));
      assertEquals(ADAPTIVE, NextRoute.choose(ADAPTIVE,id,"","",java.util.Collections.emptySet()));
      assertEquals(PRIORITY, NextRoute.choose(PRIORITY,id,"",""));
    }
  }
  @Test public void customMedicalAppAndMessages(){
    java.util.Set<String> ids=new java.util.HashSet<>(java.util.Arrays.asList("org.example.clinic","com.whatsapp","org.test.sms"));
    assertEquals(PRUDENT,NextRoute.choose(ADAPTIVE,"org.example.clinic","","",ids));
    assertEquals(ADAPTIVE,NextRoute.choose(ADAPTIVE,"org.example.clinic","",""));
    assertEquals(PRIORITY,NextRoute.choose(ADAPTIVE,"org.test.sms","org.test.sms","",ids));
    assertEquals(PRIORITY,NextRoute.choose(ADAPTIVE,"com.whatsapp","","",ids));
  }
  @Test public void manualModesStayFixed(){
    for(NextMode setting:new NextMode[]{PRUDENT,PRIORITY})
      for(String p:new String[]{"com.whatsapp","org.mozilla.firefox","org.example.notes"})
        assertEquals(setting, NextRoute.choose(setting,p,null,"org.mozilla.firefox"));
  }
}
