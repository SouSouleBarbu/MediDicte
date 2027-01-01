package org.diclair.ime;

import java.util.*;

/** Initial order for first use. No messages or frequency data are stored here. */
final class EmojiPalette {
  private EmojiPalette(){}
  private static final String[][] ROWS={
    {"😘","❤️","👍","👎","❌","😁","😉","😂","🤣","😥"},
    {"😣","😭","😋","💪","😢","😃","🥳","😛","😍","😫"},
    {"😟","👌","😅","😔","🤮","🥰","🤩"}
  };
  private static final Set<String> KEYS=new HashSet<>();
  static {for(String[] row:ROWS)Collections.addAll(KEYS,row);}
  static int rows(){return ROWS.length;}
  static int columns(int row){return ROWS[row].length;}
  static String key(int row,int column){return ROWS[row][column];}
  static boolean contains(String text){return KEYS.contains(text);}

  private static final Set<String> ALWAYS=Collections.unmodifiableSet(
      new HashSet<>(Arrays.asList("😘","❤️","👎","❌")));
  static String[] initial(){
    return recent("",null);
  }
  // Oldest non-favorites leave first. A stored token can never become an IME command.
  static String[] recent(String stored,String newest){
    LinkedHashSet<String> order=new LinkedHashSet<>();
    if(newest!=null&&EmojiCatalog.contains(newest))order.add(newest);
    if(stored!=null&&stored.length()<=4096){
      for(String s:stored.split(" ")){
        if(EmojiCatalog.contains(s))order.add(s);
        if(order.size()>=28)break;
      }
    }
    for(String[] row:ROWS)Collections.addAll(order,row);
    List<String> result=new ArrayList<>(order);
    for(int i=result.size()-1;result.size()>KEYS.size();i--){
      if(!ALWAYS.contains(result.get(i)))result.remove(i);
    }
    return result.toArray(new String[0]);
  }
}
