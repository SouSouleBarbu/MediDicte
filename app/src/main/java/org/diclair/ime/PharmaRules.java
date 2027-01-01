package org.diclair.ime;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Read-only, compact exact-match index of variants. No third-party regex is evaluated. */
final class PharmaRules {
  static final class Entry {
    final String text;
    final boolean drug,group,usual;
    Entry(String text,int flags){this.text=text;drug=(flags&1)!=0;group=(flags&2)!=0;usual=(flags&4)!=0;}
  }
  private final int size,base;
  private final byte[] data;
  PharmaRules(InputStream stream)throws IOException{
    DataInputStream in=new DataInputStream(stream);
    if(in.readInt()!=0x50485231)throw new IOException("Format lexical inconnu");
    size=in.readInt();
    int n=in.readInt();
    if(size<1||size>600000||n<=0||n>24000000)throw new IOException("Taille lexicale invalide");
    base=4*size;
    data=new byte[base+n];
    in.readFully(data);
    if(in.read()!=-1)throw new IOException("Fin de lexique invalide");
  }
  private int offset(int index){
    int i=index*4;
    return base+((data[i]&255)<<24)+((data[i+1]&255)<<16)+((data[i+2]&255)<<8)+(data[i+3]&255);
  }
  private int compare(int at,String s){
    for(int i=0;i<s.length();i++){
      int diff=(data[at+i]&255)-s.charAt(i);
      if(diff!=0)return diff;
    }
    return data[at+s.length()]&255;
  }
  List<Entry> get(String key){
    if(key.length()<4||key.length()>55)return Collections.emptyList();
    int a=0,b=size;
    while(a<b){
      int p=(a+b)>>>1,at=offset(p);
      int diff=compare(at,key);
      if(diff<0)a=p+1;
      else if(diff>0)b=p;
      else{
        at+=key.length()+1;
        int n=data[at++]&255;
        List<Entry> r=new ArrayList<>(n);
        for(int i=0;i<n;i++){
          int flags=data[at++]&255,len=data[at++]&255;
          r.add(new Entry(new String(data,at,len,StandardCharsets.UTF_8),flags));at+=len;
        }
        return r;
      }
    }
    return Collections.emptyList();
  }
}
