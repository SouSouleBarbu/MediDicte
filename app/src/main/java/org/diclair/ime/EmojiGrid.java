package org.diclair.ime;

import java.util.Arrays;

/** Shared coordinates for hit testing, scrolling, drawing and the section bar. */
final class EmojiGrid {
  static final int COLS=9, ROW=114, HEADING=72;
  final String[][] cells;
  final int[] top;
  final int heading;
  private int height,y;
  EmojiGrid(String[][] data,int height,boolean headings){
    cells=data;
    this.height=height;
    heading=headings?HEADING:0;
    top=new int[data.length+1];
    for(int s=0;s<data.length;s++){
      int rows=(data[s].length+COLS-1)/COLS;
      top[s+1]=top[s]+heading+rows*ROW;
    }
  }
  int offset(){return y;}
  int limit(){return Math.max(0,top[cells.length]-height);}
  void resize(int size){height=size;move(y);}
  void move(int next){y=Math.max(0,Math.min(limit(),next));}
  void section(int section){move(top[section]);}
  int sectionAt(int line){
    int i=Arrays.binarySearch(top,line);
    return Math.max(0,Math.min(i<0?-i-2:i,cells.length-1));
  }
  int cellTop(int section,int index){return top[section]+heading+index/COLS*ROW-y;}
  String get(int column,int dy){
    if(dy<0||dy>=height||column<0||column>=COLS)return "";
    int s=sectionAt(y+dy),within=y+dy-top[s]-heading;
    if(within<0)return "";
    int i=within/ROW*COLS+column;
    return i<cells[s].length?cells[s][i]:"";
  }
}
