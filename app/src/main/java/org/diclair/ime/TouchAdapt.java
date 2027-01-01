package org.diclair.ime;

/**
 * Translation in fractions of a letter pitch. The model stores only five
 * aggregate moments, never key identities or an ordered list of observations.
 */
final class TouchAdapt {
  static final float TAP_LIMIT=.12f, GLIDE_LIMIT=.06f;
  static final int MIN_SAMPLES=16;
  private static final int WINDOW=80;
  private int count;
  private double x,y,xx,yy;

  int size(){return count;}

  // Capped effective sample size lets the model gradually follow a different grip.
  private boolean observe(double dx,double dy,double radius){
    if(!(Math.abs(dx)<=radius&&Math.abs(dy)<=radius))return false;
    count=Math.min(WINDOW,count+1);
    x+=(dx-x)/count;y+=(dy-y)/count;
    xx+=(dx*dx-xx)/count;yy+=(dy*dy-yy)/count;
    return true;
  }
  boolean tap(double dx,double dy){return observe(dx,dy,.31);}

  private float shift(double mean,double second,float limit){
    if(count<MIN_SAMPLES)return 0;
    double uncertainty=2*Math.sqrt(Math.max(0,second-mean*mean)/(count-1));
    double drift=Math.abs(mean)-Math.max(.035,uncertainty);
    if(drift<=0)return 0;
    double ramp=Math.min(1,(count-MIN_SAMPLES+1)/24.);
    return (float)Math.copySign(Math.min(limit,drift*ramp),mean);
  }
  float dx(float limit){return shift(x,xx,limit);}
  float dy(float limit){return shift(y,yy,limit);}

  /**
   * Endpoints before any adaptive shift, in the coordinates of the existing
   * device profile. A full path is neither needed nor retained for feedback.
   */
  static final class Ends {
    private final double x0,y0,x1,y1;
    Ends(float[] raw,SwipeModel.Profile profile){
      int last=raw.length-3;
      double[] p=profile.path(new float[]{raw[0],raw[1],raw[2],raw[last],raw[last+1],raw[last+2]},false);
      x0=p[0];y0=p[1];x1=p[3];y1=p[4];
    }
  }
  boolean confirm(Ends ends,String selected){
    String folded=SwipeMotion.fold(selected);
    if(folded.length()<2)return false;
    int a=folded.charAt(0)-'a',b=folded.charAt(folded.length()-1)-'a';
    double ax=ends.x0/108-SwipeMotion.X[a],bx=ends.x1/108-SwipeMotion.X[b];
    double ay=(ends.y0-108*SwipeMotion.Y[a])/161,by=(ends.y1-108*SwipeMotion.Y[b])/161;
    // Outliers and endpoint mismatches must not shift the entire keyboard.
    if(Math.max(Math.abs(ax),Math.abs(bx))>.48||Math.max(Math.abs(ay),Math.abs(by))>.48)return false;
    return observe((ax+bx)/2,(ay+by)/2,.36);
  }

  // This is the disposable decoder buffer, after journal and ranker snapshots.
  boolean adjust(float[] decoder){
    float tx=108*dx(GLIDE_LIMIT),ty=161*dy(GLIDE_LIMIT);
    if(tx==0&&ty==0)return false;
    for(int i=0;i<decoder.length;i+=3){decoder[i]-=tx;decoder[i+1]-=ty;}
    return true;
  }

  String encode(){return count+","+x+","+y+","+xx+","+yy;}
  static TouchAdapt decode(String data){
    TouchAdapt m=new TouchAdapt();
    if(data==null)return m;
    String[] cells=data.split(",");
    if(cells.length!=5)return m;
    try{
      int count=Integer.parseInt(cells[0]);
      if(count<1||count>WINDOW)return m;
      double x=Double.parseDouble(cells[1]),y=Double.parseDouble(cells[2]);
      double xx=Double.parseDouble(cells[3]),yy=Double.parseDouble(cells[4]);
      if(!(Math.abs(x)<=.36&&Math.abs(y)<=.36&&xx>=x*x-1e-8&&yy>=y*y-1e-8&&xx<=.13&&yy<=.13))return m;
      m.count=count;m.x=x;m.y=y;m.xx=xx;m.yy=yy;
    }catch(NumberFormatException ignored){}
    return m;
  }
}
