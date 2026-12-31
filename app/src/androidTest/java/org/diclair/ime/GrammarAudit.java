package org.diclair.ime;

import android.app.Instrumentation;
import android.os.Bundle;

/** Independent second form of the paired grammar evaluation. */
final class GrammarAudit {
  private GrammarAudit(){}
  static void run(Instrumentation test,Bundle out){
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))return;
    AuditGrammarFixtures.run(GrammarCorrector::correct,out::putString);
  }
}
