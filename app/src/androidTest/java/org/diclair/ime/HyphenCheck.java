package org.diclair.ime;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;

/** Fixed trajectories in canonical coordinates. No messages, real gestures or editor history. */
final class HyphenCheck {
  private static final String[] SETS={
    "là-bas rendez-vous peut-être après-midi tout-petit week-end grand-mère grand-père est-ce qu'est-ce avant-hier après-demain là-haut bien-être celui-ci celle-ci arc-en-ciel porte-monnaie c'est-à-dire vis-à-vis",
    "anti-inflammatoire sous-cutané sous-cutanée intra-articulaire contre-indication gastro-entérite post-opératoire cardio-vasculaire mal-être aide-soignant aide-soignante compte-rendu non-fumeur demi-vie bêta-bloquant"
  };
  static float[] path(String word,int variant){
    String folded=SwipeMotion.fold(word);
    int n=folded.length(),size=(n-1)*10+1;
    float[] trace=new float[size*3];
    Random random=new Random(94831L*word.hashCode()+variant);
    for(int k=0;k<size;k++){
      int i=Math.min(n-2,k/10);
      int a=folded.charAt(i)-97,b=folded.charAt(i+1)-97;
      double f=(k-10*i)*.1;
      trace[3*k]=(float)(108*((1-f)*SwipeMotion.X[a]+f*SwipeMotion.X[b]));
      trace[3*k+1]=(float)(108*((1-f)*SwipeMotion.Y[a]+f*SwipeMotion.Y[b]));
      trace[3*k+2]=k*9;
    }
    if(variant>0){
      float[] original=trace.clone();
      for(int k=0;k<size;k++){
        for(int dim=0;dim<2;dim++){
          double sum=0;int count=0;
          for(int j=Math.max(0,k-variant);j<=Math.min(size-1,k+variant);j++){sum+=original[3*j+dim];count++;}
          trace[3*k+dim]=(float)(sum/count+random.nextGaussian()*variant*1.6+ (dim==1?10:4));
        }
      }
    }
    return trace;
  }

  static void run(Instrumentation test,Bundle out)throws Exception{
    Context app=test.getTargetContext();
    if(!app.getPackageName().endsWith(".verification"))throw new AssertionError();
    for(String part:new String[]{"la","bas","parla","email","plateforme","cardiovasculaire"}){
      SwipeModel.Pool p=Glide.pool(app,path(part,0),Glide.profile(true));
      out.putString("hyphen_part_"+part,String.join(" / ",Glide.rank(p,null).words));
    }
    for(int s=0;s<SETS.length;s++){
      int top=0,three=0,n=0;
      for(String word:SETS[s].split(" ")){
        for(int v=0;v<3;v++){
          SwipeModel.Pool p=Glide.pool(app,path(word,v),Glide.profile(true));
          String[] choices=Glide.rank(p,null).words;
          int index=Arrays.asList(choices).indexOf(word);
          if(index==0)top++;
          if(index>=0)three++;
          if(v==0||index!=0||word.equals("là-bas"))
            out.putString("hyphen_"+s+"_"+n,word+" "+index+" "+String.join(" / ",choices));
          n++;
        }
      }
      out.putString("hyphen_total_"+s,top+" "+three+" "+n);
    }
  }
}
