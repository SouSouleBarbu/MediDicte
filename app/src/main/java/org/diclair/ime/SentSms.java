package org.diclair.ime;

import java.io.*;
import java.util.function.Consumer;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;
import java.nio.charset.StandardCharsets;

/** SMS Backup & Restore, only sent records and plain text parts. */
final class SentSms extends DefaultHandler {
  private final Consumer<String> sink;
  private final HistoryImport.Stats stats;
  private boolean sentMms;
  private final StringBuilder text=new StringBuilder();
  private int depth;
  private SentSms(HistoryImport.Stats stats,Consumer<String> sink){this.stats=stats;this.sink=sink;}
  /** Force UTF-8 before parsing and reject DTDs even on Android SAX implementations without feature flags. */
  private static final class SafeXml extends FilterReader {
    private static final String FORBIDDEN="<!DOCTYPE";
    int matched;
    SafeXml(InputStream in){super(new InputStreamReader(in,StandardCharsets.UTF_8));}
    private void check(int c)throws IOException{
      if(c==FORBIDDEN.charAt(matched)){
        if(++matched==FORBIDDEN.length())throw new IOException("DTD");
      }else matched=c=='<'?1:0;
    }
    @Override public int read(char[] dst,int off,int len)throws IOException{
      int count=super.read(dst,off,len);
      for(int i=off;i<off+count;i++)check(dst[i]);
      return count;
    }
    @Override public int read()throws IOException{int ch=super.read();check(ch);return ch;}
    @Override public void close(){} // ZIP stream belongs to the caller
  }
  static void parse(InputStream input,HistoryImport.Stats stats,Consumer<String> sink)throws IOException{
    try{
      XMLReader parser=SAXParserFactory.newInstance().newSAXParser().getXMLReader();
      SentSms handler=new SentSms(stats,sink);
      parser.setContentHandler(handler);parser.setErrorHandler(handler);
      parser.setEntityResolver((publicId,systemId)->{throw new SAXException();});
      parser.parse(new InputSource(new SafeXml(input)));
    }catch(SAXException|javax.xml.parsers.ParserConfigurationException ex){throw new IOException("Sauvegarde XML incorrecte");}
  }
  @Override public void startElement(String uri,String local,String name,Attributes a)throws SAXException{
    depth++;
    if(depth>10||depth==1&&!name.equals("smses"))throw new SAXException();
    if(depth==2&&("sms".equals(name)||"mms".equals(name))){
      if(++stats.seen>1000000)throw new SAXException();
      if("sms".equals(name)){
        if("2".equals(a.getValue("type")))send(a.getValue("body"));
      }else{
        sentMms="2".equals(a.getValue("msg_box"));text.setLength(0);
      }
    }else if(sentMms&&depth==4&&"part".equals(name)&&"text/plain".equalsIgnoreCase(a.getValue("ct"))){
      String s=a.getValue("text");
      if(s!=null&&!s.equals("null")&&!s.isEmpty()){
        if(text.length()+s.length()+1>65536){sentMms=false;return;}
        text.append(s).append('\n');
      }
    }
  }
  private void send(String s){
    if(s!=null&&!s.equals("null")&&!s.isEmpty()&&s.length()<=65536)sink.accept(s);
  }
  @Override public void endElement(String uri,String local,String name){
    if(depth==2&&"mms".equals(name)){
      if(sentMms)send(text.toString());
      sentMms=false;text.setLength(0);
    }
    depth--;
  }
}
