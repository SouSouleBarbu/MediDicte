package org.diclair.ime;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Choice for one editor. Never infer the application from names in the text, an
 * address being typed, a field label or a loose match on the package name. */
final class NextRoute {
  private NextRoute() {}
  static final Map<String,String> BROWSERS;
  static {
    Map<String,String> available=new LinkedHashMap<>();
    available.put("org.mozilla.firefox","Firefox");
    available.put("com.android.chrome","Chrome");
    available.put("com.sec.android.app.sbrowser","Samsung Internet");
    available.put("com.microsoft.emmx","Microsoft Edge");
    available.put("com.brave.browser","Brave");
    BROWSERS=Collections.unmodifiableMap(available);
  }

  static NextMode choose(NextMode setting,String owner,String smsPackage,String browser) {
    if(setting==null)return NextMode.PRUDENT;
    if(setting!=NextMode.ADAPTIVE||owner==null||owner.isEmpty())return setting;
    if(owner.equals(browser)&&BROWSERS.containsKey(owner))return NextMode.PRUDENT;
    return switch(owner){
      case "com.whatsapp","com.whatsapp.w4b","com.google.android.apps.messaging",
           "com.samsung.android.messaging","com.android.mms" -> NextMode.PRIORITY;
      default -> owner.equals(smsPackage)?NextMode.PRIORITY:NextMode.ADAPTIVE;
    };
  }
}
