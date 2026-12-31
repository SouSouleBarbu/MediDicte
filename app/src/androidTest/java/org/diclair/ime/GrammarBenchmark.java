package org.diclair.ime;

import android.app.Instrumentation;
import android.os.Bundle;

/** Paired evaluation of the rule engine alone, independent of editor tests. */
final class GrammarBenchmark {
  private GrammarBenchmark(){}
  static void run(Instrumentation test,Bundle out){
    if(!"org.diclair.ime.verification".equals(test.getTargetContext().getPackageName()))return;
    CasesGrammarFixtures.run(GrammarCorrector::correct,out::putString);
  }
}
