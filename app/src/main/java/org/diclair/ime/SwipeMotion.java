package org.diclair.ime;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import static java.lang.Math.*;

/** Match the swipe's bends and slowdowns to each word's ordered keys. */
final class SwipeMotion {
  static final double[] X = new double[26], Y = new double[26];
  private static final Pattern OTHER = Pattern.compile("[^a-z]"), DOUBLE = Pattern.compile("(.)\\1+");
  // The held-out French ranker uses the first 20 features. No end-of-swipe features.
  private static final double[] WEIGHTS = {
    2.2400120610446117,
    1.3524479292149265,
    0.8796376553879073,
    -0.2396096689741114,
    0.3372458452414475,
    1.3067514348164921,
    0.22153864362996886,
    -0.015562635915193804,
    -2.271887425073166,
    1.364810945580665,
    3.809220539994369,
    0.4659432444044206,
    0.11642755160955996,
    0.5472408722986427,
    2.307198495471112,
    -0.6010698401415151,
    -0.12211741933490955,
    1.2379268099262795,
    0.6825756293352255,
    1.9715103600380006
  };
  static {
    String[] rows = {"azertyuiop", "qsdfghjklm", "wxcvbn"};
    for (int r = 0; r < rows.length; r++) {
      for (int c = 0; c < rows[r].length(); c++) {
        int letter = rows[r].charAt(c)-'a';
        X[letter] = (48 + 108*c + (r==2 ? 162 : 0))/108.;
        Y[letter] = (69 + 161*r)/108.;
      }
    }
  }
  static String fold(String w){
    String decomposed = Normalizer.normalize(w.replace("œ","oe").replace("æ","ae").toLowerCase(Locale.ROOT),Normalizer.Form.NFD);
    return DOUBLE.matcher(OTHER.matcher(decomposed).replaceAll("")).replaceAll("$1");
  }
  static double sq(double x){return x*x;}
  static double dist(double x,double y){return sqrt(x*x+y*y);}
  static double norm(double x,double y){return max(.0001,dist(x,y));}

  /** Ranks candidates in original order on tied scores. Accent aliases must be present in the list. */
  LinkedHashMap<String,Double> rank(String candidates, Map<String,String> aliases) {
    StringTokenizer st = new StringTokenizer(candidates);
    int nn = Integer.parseInt(st.nextToken()), geo = Integer.parseInt(st.nextToken());
    Map<String,double[]> inputs = new LinkedHashMap<>();
    for (int i = 0; i < nn + geo; i++){
      String word = st.nextToken();
      double score = Double.parseDouble(st.nextToken());
      double[] a = inputs.computeIfAbsent(word, w -> new double[WEIGHTS.length]);
      if(i<nn){
        a[0]=1; a[1]=max(-8,score/4); a[2]=1./(1+i); a[3]=i==0 ? 1:0;
      } else {
        a[4]=1; a[5]=max(-4,score*12); a[6]=1./(1+i-nn); a[7]=i==nn ? 1:0;
      }
    }
    Map<String,Double> scores = new LinkedHashMap<>();
    for (Map.Entry<String,double[]> entry : inputs.entrySet()) {
      double score = 0;
      double[] a = entry.getValue();
      add(a,fold(entry.getKey()));
      for (int j=0; j<WEIGHTS.length; j++) score+=a[j]*WEIGHTS[j];
      scores.put(entry.getKey(),score);
    }
    List<String> words = new ArrayList<>(scores.keySet());
    words.sort((l,r) -> Double.compare(scores.get(r),scores.get(l)));
    LinkedHashMap<String,Double> ranked = new LinkedHashMap<>();
    for (String word : words) {
      String accented = aliases.get(word);
      String key = accented != null && inputs.containsKey(accented) ? accented : word;
      ranked.putIfAbsent(key,scores.get(word));
      // Keep every distinct plausible word for optional contextual ranking.
    }
    return ranked;
  }

  final int n;
  final double len;
  double[] x,y,t,slow,bend,ux,uy,vx,vy;
  SwipeMotion(double[] points){
    int N=points.length/3;
    double[] X=new double[N],Y=new double[N],T=new double[N],s=new double[N];
    for(int i=0;i<N;i++){
      X[i]=points[3*i]/108.;Y[i]=points[3*i+1]/108.;T[i]=points[3*i+2];
      if(i>0)s[i]=s[i-1]+dist(X[i]-X[i-1],Y[i]-Y[i-1]);
    }
    len=s[N-1];n=min(104,max(18,1+(int)round(len/.23)));
    x=new double[n];y=new double[n];t=new double[n];slow=new double[n];bend=new double[n];
    ux=new double[n];uy=new double[n];vx=new double[n];vy=new double[n];
    int p=1;
    for(int j=0;j<n;j++){
      double d=j*len/(n-1);
      while(p<N-1 && s[p]<d)p++;
      double f=(d-s[p-1])/max(1e-8,s[p]-s[p-1]);
      x[j]=X[p-1]+f*(X[p]-X[p-1]);y[j]=Y[p-1]+f*(Y[p]-Y[p-1]);t[j]=T[p-1]+f*(T[p]-T[p-1]);
    }
    t[n-1]=T[N-1];
    int win=max(1,min(n/5,(int)round(.62*(n-1)/max(.1,len))));
    double avg=max(1,t[n-1]-t[0])/(n-1);
    for(int j=0;j<n;j++){
      int a=max(0,j-win),c=min(n-1,j+win);
      double h=norm(x[j]-x[a],y[j]-y[a]),g=norm(x[c]-x[j],y[c]-y[j]);
      ux[j]=(x[j]-x[a])/h;uy[j]=(y[j]-y[a])/h;vx[j]=(x[c]-x[j])/g;vy[j]=(y[c]-y[j])/g;
      if(j>0&&j<n-1){
        bend[j]=.5*(1-ux[j]*vx[j]-uy[j]*vy[j]);
        int m=min(min(j,n-1-j),max(1,(win+1)/2));
        slow[j]=max(0,min(1.7,log(max(.01,(t[j+m]-t[j-m])/(2*m*avg)))+.14));
      }
    }
  }
  void add(double[] a,String w){
    int l=w.length();if(l<1)return;
    int h=w.charAt(0)-97;
    double path=0;
    for(int j=1;j<l;j++){int b=w.charAt(j)-97,c=w.charAt(j-1)-97;path+=dist(X[b]-X[c],Y[b]-Y[c]);}
    a[8]=min(3,dist(X[h]-x[0],Y[h]-y[0]));
    a[9]=min(3,abs(path-len)/sqrt(1+len));a[10]=min(2,l/9.);
    if(l<=2)return;
    // Minimum monotone cost, then inspect curvature and local tempo at the matched letters.
    int[] route=new int[(l-2)*n];
    double[] dp=new double[n];int last=0;
    for(int k=1;k<l-1;k++){
      int b=w.charAt(k)-97;double best=1e12;int from=0;
      for(int i=0;i<n;i++){
        double old=dp[i];
        if(old<best){best=old;from=i;}
        route[(k-1)*n+i]=from;
        double r=sq(X[b]-x[i])+sq(Y[b]-y[i]);
        dp[i]=best+min(6,r);
      }
    }
    for(int i=1;i<n;i++)if(dp[i]<dp[last])last=i;
    double turnMass=0,tempoMass=0,turnHit=0,tempoHit=0;
    int lastHit=-100;
    for(int k=l-2;k>0;k--){
      int b=w.charAt(k)-97,c=w.charAt(k-1)-97,d=w.charAt(k+1)-97;
      double ix=X[b]-X[c],iy=Y[b]-Y[c],ox=X[d]-X[b],oy=Y[d]-Y[b];
      double il=norm(ix,iy),ol=norm(ox,oy);ix/=il;iy/=il;ox/=ol;oy/=ol;
      double change=.5*(1-ix*ox-iy*oy);
      double ms=0,mt=0,hit=0;
      for(int j=max(1,last-2);j<=min(n-2,last+2);j++){
        double rr=sq(X[b]-x[j])+sq(Y[b]-y[j]);
        double proximity=1/(1+rr*2.0);
        ms=max(ms,slow[j]*proximity);
        mt=max(mt,bend[j]*proximity);
        double cos=.5*(ix*ux[j]+iy*uy[j]+ox*vx[j]+oy*vy[j]);
        hit=max(hit,proximity*max(0,cos));
      }
      a[11]+=ms;a[12]+=ms*change;a[13]+=min(.65,ms);
      a[15]+=mt;a[16]+=mt*change;a[17]+=hit;a[18]+=hit*change;
      if(abs(last-lastHit)>2){turnHit+=mt;tempoHit+=ms;lastHit=last;}
      last=route[(k-1)*n+last];
    }
    for(int j=0;j<n;j++){turnMass+=bend[j];tempoMass+=slow[j];}
    for(int f:new int[]{11,12,13,15,16,17,18})a[f]/=max(1,l-2);
    a[14]=min(2,tempoHit/sqrt(1+tempoMass));a[19]=min(2,turnHit/sqrt(1+turnMass));
  }
}
