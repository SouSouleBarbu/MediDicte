package org.diclair.ime;

/** Distances inside the input-method window. Never add two overlapping system areas. */
final class ImeEdges {
  static int remaining(int area,int alreadyOutside) {
    return Math.max(0,area-Math.max(0,alreadyOutside));
  }
  static int bottom(int navigation,int mandatory,int cutout) {
    return Math.max(navigation,Math.max(mandatory,cutout));
  }

  // This is the interactive board only. The system controls have a separate area.
  static int boardHeight(float scale,float density,int screenHeight,int reserved) {
    int normal=Math.round(Math.max(914*scale,1065*scale-(reserved>0?reserved:24*density)));
    return Math.min(normal,Math.round(screenHeight*.49f));
  }
}
