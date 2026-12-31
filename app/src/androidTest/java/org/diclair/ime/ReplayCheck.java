package org.diclair.ime;

import android.app.Instrumentation;
import android.content.res.AssetManager;
import android.os.Bundle;
import java.io.*;
import java.util.*;

/** Private series D. Not shipped with the keyboard. Omitted from public source archives. */
final class ReplayCheck {
  private static BufferedReader read(AssetManager assets,String file) throws IOException {
    return new BufferedReader(new InputStreamReader(assets.open("essaiD/"+file),"UTF-8"),65536);
  }
  static void run(Instrumentation test,Bundle out) throws Exception {
    AssetManager assets=test.getContext().getAssets();
    String[] available=assets.list("essaiD");
    if (available==null || available.length==0) {
      out.putString("swipe_replay","Série D privée absente de ce paquet de test");
      return;
    }
    // Read the expected words only after the last gesture has been decoded.
    Map<String,String[]> predictions=new HashMap<>();
    WordRules rules=WordRules.get(test.getTargetContext());
    int retained=0;
    Map<String,Integer> groups=new HashMap<>();
    try(BufferedReader br=read(assets,"gestures.dat")) {
      for (String line;(line=br.readLine())!=null;) {
        StringTokenizer st=new StringTokenizer(line);
        String id=st.nextToken();
        int group=Integer.parseInt(st.nextToken()), n=Integer.parseInt(st.nextToken());
        if (group<0 || group>=4 || n<2 || n>5000 || groups.put(id,group)!=null)
          throw new IOException("Entrée de test invalide");
        float[] p=new float[n*3];
        try {
          for (int j=0;j<p.length;j++) p[j]=Float.parseFloat(st.nextToken());
          if(st.hasMoreTokens())throw new IOException("Points en trop");
          String[] base=Glide.replay(test.getTargetContext(),p,group>=2);
          String source=ContactGlide.ruleSource(p,rules.swipeWords,base);
          String[] applied=rules.suggestions(base,source);
          if(base.length>0&&applied.length>0&&base[0].equals(applied[0]))retained++;
          predictions.put(id,applied);
        } finally {Arrays.fill(p,0);}
      }
    }
    int[] count=new int[4], correct=new int[4], top3=new int[4];
    int matching=0;
    StringJoiner mismatches=new StringJoiner(",");
    try (BufferedReader br=read(assets,"results.txt")) {
      for (String line;(line=br.readLine())!=null;) {
        String[] parts=line.split(" ");
        String[] words=predictions.remove(parts[0]);
        int group=groups.get(parts[0]);
        count[group]++;
        if (words.length>0 && words[0].equals(parts[2])) matching++;
        else mismatches.add(parts[0]);
        if (words.length>0 && words[0].equals(parts[1])) correct[group]++;
        if (Arrays.asList(words).contains(parts[1])) top3[group]++;
      }
    }
    out.putString("swipe_D_Samsung","premiers "+correct[0]+"/100, retenus "+correct[1]+"/100");
    out.putString("swipe_D_Pixel","premiers "+correct[2]+"/100, retenus "+correct[3]+"/100");
    out.putString("swipe_D_top3",Arrays.toString(top3));
    out.putString("swipe_D_parity",matching+"/400");
    out.putString("rules_swipe_retained",retained+"/400");
    if (!predictions.isEmpty() || !Arrays.equals(count,new int[]{100,100,100,100})
        || !Arrays.equals(correct,new int[]{79,87,85,91}) || matching!=400)
      throw new AssertionError("Rejeu D "+Arrays.toString(correct)+" parité "+matching+"/400 : "+mismatches);
  }
}
