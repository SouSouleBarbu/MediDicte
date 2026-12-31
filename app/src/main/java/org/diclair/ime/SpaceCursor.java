package org.diclair.ime;

/** Quantize one finger path, retaining sub-step travel and ignoring off-axis drift. */
final class SpaceCursor {
  static final float CHARACTER=32f, LINE=48f;
  private float originX,originY;
  private boolean vertical,started;

  void start(float x,float y){
    originX=x;originY=y;started=false;vertical=false;
  }
  boolean vertical(){return vertical;}
  boolean started(){return started;}

  // Coordinates use the keyboard's own grid. The first direction is determined by
  // physical distance. Keep it through diagonal jitter, but allow a deliberate turn.
  int move(float x,float y,float sx,float sy){
    float dx=x-originX,dy=y-originY;
    float ax=Math.abs(dx),ay=Math.abs(dy);
    if(ax<CHARACTER&&ay<LINE)return 0;
    float px=ax*sx,py=ay*sy;
    boolean next=started?(vertical?px<py*1.35f:py>px*1.35f):py>px;
    int steps=(int)(next?dy/LINE:dx/CHARACTER);
    if(steps==0)return 0;
    started=true;vertical=next;
    if(vertical){
      originY+=steps*LINE;originX=x;
    }else{
      originX+=steps*CHARACTER;originY=y;
    }
    return Math.max(-40,Math.min(40,steps));
  }
}
