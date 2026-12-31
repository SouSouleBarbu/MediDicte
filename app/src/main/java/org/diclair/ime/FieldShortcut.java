package org.diclair.ime;

import java.util.Locale;

/** One-tap completions. Only URL and email keyboards request a short prefix. */
final class FieldShortcut {
  private FieldShortcut(){}
  static boolean supported(EditorMode mode,String key){
    if(mode==EditorMode.URL)return key.equals("https://")||key.equals(".fr")||key.equals(".com");
    if(mode!=EditorMode.EMAIL)return false;
    return switch(key){
      case "domain:gmail.com","domain:orange.fr","domain:outlook.fr","@" -> true;
      default -> false;
    };
  }
  static String suffix(EditorMode mode,String key,CharSequence before){
    if(!supported(mode,key))return "";
    String left=before==null?"":before.toString();
    int split=left.length();
    while(split>0){
      char c=left.charAt(split-1);
      if(Character.isWhitespace(c)||",;<>".indexOf(c)>=0)break;
      split--;
    }
    String token=left.substring(split).toLowerCase(Locale.ROOT);
    if(mode==EditorMode.EMAIL){
      int at=token.lastIndexOf('@');
      if(key.equals("@"))return at<0?"@":"";
      String domain=key.substring("domain:".length());
      if(at<0)return "@"+domain;
      String typed=token.substring(at+1);
      return domain.startsWith(typed)?domain.substring(typed.length()):"";
    }
    if(key.equals("https://")){
      if(token.contains("://"))return "";
      return key.startsWith(token)?key.substring(token.length()):key;
    }
    if(token.endsWith(key))return "";
    int dot=token.lastIndexOf('.');
    if(dot>=0&&key.startsWith(token.substring(dot)))return key.substring(token.length()-dot);
    return key;
  }
}
