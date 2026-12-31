package org.diclair.ime;

import java.io.*;
import java.util.*;
import static java.lang.Math.*;
import static org.diclair.ime.SwipeMotion.*;

/**
 * Second opinion for ambiguous swipes. Keep the compact letter trajectories in
 * memory and expand only the 1200 shortlisted forms into 24-point templates.
 */
final class SwipeRescue {
  private static final int J=24, B=5, LIMIT=1200, SIZE=147950;
  private final String[] words = new String[SIZE];
  private final int[] offsets = new int[SIZE+1];
  private final byte[] keys;
  private final float[] length = new float[SIZE], prior = new float[SIZE];
  private final int maxKeys;

  SwipeRescue(File file) throws IOException {
    keys = new byte[(int) file.length()];
    int size=0, pos=0, longest=0;
    String[] chars = new String[65536];
    try (BufferedReader lex = new BufferedReader(new InputStreamReader(new FileInputStream(file),"UTF-8"),65536)) {
      for (String line; (line=lex.readLine())!=null;) {
        if (size>=SIZE) throw new IOException("Lexique incompatible");
        int sep=line.indexOf('\t');
        if (sep<1) throw new IOException("Lexique incomplet");
        String word=line.substring(0,sep);
        int start=pos;
        for (int j=0; j<sep; j++) {
          char ch=word.charAt(j);
          if(chars[ch]==null) chars[ch]=fold(String.valueOf(ch));
          String letters=chars[ch];
          for (int k=0; k<letters.length(); k++) {
            byte key=(byte)(letters.charAt(k)-'a');
            if (pos>start && keys[pos-1]==key) continue;
            if (pos==keys.length) throw new IOException("Taille du lexique");
            keys[pos++]=key;
          }
        }
        if (pos-start<2) throw new IOException("Forme trop courte");
        float sum=0;
        for (int i=start+1; i<pos; i++) {
          int a=keys[i-1], b=keys[i];
          sum+=(float)dist(X[a]-X[b], Y[a]-Y[b]);
        }
        length[size]=sum;
        prior[size]=.0017f*(min(185,Integer.parseInt(line.substring(sep+1)))-65);
        words[size]=word;
        offsets[++size]=pos;
        longest=max(longest,pos-start);
      }
    }
    if (size!=SIZE) throw new IOException("Lexique tronqué");
    maxKeys=longest;
  }

  private static final class Pair {
    int index;
    float cost;
    Pair(int index,float cost){this.index=index;this.cost=cost;}
  }
  private static float sqr(float x) {return x*x;}

  // No scratch space containing the swipe is retained across calls.
  private final class Ink {
    final float[] st=new float[26],ed=new float[26],miss=new float[26],x=new float[J],y=new float[J];
    final float[] dp=new float[(J+1)*(J+1)],tx=new float[J],ty=new float[J],arc=new float[maxKeys];
    final float len;
    Ink(SwipeMotion p) {
      Arrays.fill(dp,1e8f);
      dp[0]=0;
      len=(float)p.len;
      for(int a=0;a<26;a++){
        double u=X[a],v=Y[a],cost=1e5;
        for(int i=0;i<p.n;i++)cost=min(cost,sq(p.x[i]-u)+sq(p.y[i]-v));
        miss[a]=(float)min(4,cost);
        st[a]=(float)min(6,sq(p.x[0]-u)+sq(p.y[0]-v));
        ed[a]=(float)min(6,sq(p.x[p.n-1]-u)+sq(p.y[p.n-1]-v));
      }
      for(int j=0;j<J;j++){
        float q=(float)j*(p.n-1)/(J-1);
        int i=min((int)q,p.n-2);
        float f=q-i;
        x[j]=(float)(p.x[i]+(p.x[i+1]-p.x[i])*f);
        y[j]=(float)(p.y[i]+(p.y[i+1]-p.y[i])*f);
      }
    }

    float coarse(int id) {
      int a=offsets[id], b=offsets[id+1];
      float loss=0;
      for(int i=a;i<b;i++) loss+=miss[keys[i]];
      return .4f*st[keys[a]]+.21f*ed[keys[b-1]]+.16f*loss+.45f*sqr(length[id]-len*1.12f)/(len+2)-prior[id];
    }

    float fine(int id) {
      int a=offsets[id], n=offsets[id+1]-a;
      float loss=miss[keys[a]];
      for(int i=1;i<n;i++) {
        int p=keys[a+i-1],k=keys[a+i];
        arc[i]=arc[i-1]+(float)dist(X[k]-X[p],Y[k]-Y[p]);
        loss+=miss[k];
      }
      int h=1;
      for(int j=0;j<J;j++){
        float r=length[id]*j/(J-1);
        while(h<n-1 && arc[h]<r)h++;
        float f=(r-arc[h-1])/max(.001f,arc[h]-arc[h-1]);
        int k=keys[a+h],p=keys[a+h-1];
        tx[j]=(float)(X[p]+(X[k]-X[p])*f);
        ty[j]=(float)(Y[p]+(Y[k]-Y[p])*f);
      }
      // Banded dynamic time warping. Entries outside the band stay infinite.
      for(int i=1;i<=J;i++){
        int high=min(J,i+B);
        for(int j=max(1,i-B);j<=high;j++){
          int at=i*(J+1)+j;
          float c=sqr(x[i-1]-tx[j-1])+sqr(y[i-1]-ty[j-1]);
          dp[at]=min(dp[at-J-2],min(dp[at-1],dp[at-J-1])+.026f)+min(6,c);
        }
      }
      return dp[dp.length-1]/J+.026f*loss+.012f*sqr(length[id]-1.11f*len)/(len+2)
          +.052f*st[keys[a]]+.018f*ed[keys[a+n-1]]-prior[id];
    }
  }

  /** A tie, including two competing spellings of a drug, does not justify a swap. */
  String confidentWord(SwipeMotion motion) {
    Ink ink=new Ink(motion);
    PriorityQueue<Pair> heap=new PriorityQueue<>(LIMIT+1,(x,y)->Float.compare(y.cost,x.cost));
    for (int i=0;i<words.length;i++) {
      float cost=ink.coarse(i);
      if (heap.size()<LIMIT) heap.add(new Pair(i,cost));
      else if(cost<heap.peek().cost){
        Pair p=heap.remove();
        p.index=i;
        p.cost=cost;
        heap.add(p);
      }
    }
    float first=Float.POSITIVE_INFINITY,second=first;
    int best=-1;
    for(Pair p:heap) {
      float cost=ink.fine(p.index);
      if(cost<first){second=first;first=cost;best=p.index;}
      else if(cost<second)second=cost;
    }
    return best>=0 && second-first>=.05 ? words[best] : null;
  }
}
