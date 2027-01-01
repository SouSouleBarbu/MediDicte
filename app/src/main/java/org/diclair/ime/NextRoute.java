package org.diclair.ime;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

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

  // Exact identifiers only. No package-name fragments, labels, or inferred history.
  static final Set<String> MEDICAL=Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
      "com.mobicrea.vidal","com.jle.urgdegarde2023_2024","com.jle.urgdegarde_2526",
      "com.nhcps.medicode","com.esccardio.escpocketguidelines","fr.asipsante.esante.wallet.prod",
      "fr.doctolib.pro","fr.doctolib.www","fr.assurancemaladie.monespacesante",
      "com.uptodate.android","org.prescrire.application","com.msd.professionalFrench",
      "com.mdaware.mdcalc","com.medscape.android","com.pososapp","com.brommko.android.antibiogilar")));

  static boolean messaging(String owner){
    if(owner==null)return false;
    return switch(owner){
      case "com.whatsapp","com.whatsapp.w4b","com.google.android.apps.messaging",
           "com.samsung.android.messaging","com.android.mms" -> true;
      default -> false;
    };
  }
  static NextMode choose(NextMode setting,String owner,String smsPackage,String browser) {
    return choose(setting,owner,smsPackage,browser,MEDICAL);
  }
  static NextMode choose(NextMode setting,String owner,String smsPackage,String browser,Set<String> medical){
    if(setting==null)return NextMode.PRUDENT;
    if(setting!=NextMode.ADAPTIVE||owner==null||owner.isEmpty())return setting;
    if(messaging(owner)||owner.equals(smsPackage))return NextMode.PRIORITY;
    if(owner.equals(browser)&&BROWSERS.containsKey(owner))return NextMode.PRUDENT;
    return medical.contains(owner)?NextMode.PRUDENT:NextMode.ADAPTIVE;
  }
}
