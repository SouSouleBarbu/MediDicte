package org.diclair.ime;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.text.Normalizer;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.*;
import java.util.zip.*;

/**
 * Stream a user-selected export, never a mailbox. Only the author's own plain
 * text reaches the consumer. Stage the resulting model until read() succeeds.
 * Label-free mbox files must be dedicated sent-mail exports. HTML-only mail,
 * malformed headers, oversized messages and unsupported encodings are skipped.
 * No disk extraction, nested archives, HTML rendering, logging or network.
 */
final class HistoryImport {
  static final class Stats { int seen, accepted; }
  private static final int MAX_MESSAGE=512*1024, MAX_CHAT=64*1024, MAX_LINE=128*1024;
  private static final long MAX_BYTES=1024L*1024*1024;
  private static final Pattern MARKS=Pattern.compile("[\\u200e\\u200f\\u202a-\\u202e\\u2066-\\u2069\\ufeff]");
  private static final Pattern MAILBOX=Pattern.compile("[^\\s<>,;@\"]{1,128}@[^\\s<>,;@\"]{1,255}");
  private static final Pattern TIMESTAMP=Pattern.compile(
      "^\\[?\\d{1,4}[./-]\\d{1,2}[./-]\\d{1,4},? +\\d{1,2}[:.]\\d{2}(?:[:.]\\d{2})?"+
      "(?: *[ap]\\.? *m\\.?)?(?:\\] *(?:[-–] +)?| +[-–] +)",Pattern.CASE_INSENSITIVE);
  private static final Pattern NEW_ENTRY=Pattern.compile("^\\[?\\d{1,4}[./-]\\d{1,2}[./-]\\d{1,4}\\b");
  private static final Pattern FORWARD=Pattern.compile("^(?:(?:re|rép) *: *)*(?:fw|fwd|tr|transfert) *:");
  private static final Pattern STOP=Pattern.compile(
      "^(?:>|\\||--|_{3}|begin:(?:vcard|vcalendar)|(?:de|from|à|to|cc|envoyé|sent|objet|subject|date|répondre à) *:"+
      "|(?:le|on) .{1,400}(?:a écrit|wrote) *:|.*(?:a écrit|wrote) *:$"+
      "|(?:début du message transféré|message transféré|forwarded message|begin forwarded|original message|transféré|forwarded)\\b"+
      "|(?:envoyé (?:depuis|de|à partir)|sent from|get outlook|télécharger outlook|cordialement|bien cordialement|bien à (?:vous|toi)|(?:best|kind) regards|sincèrement|respectueusement)\\b)");
  private static final Pattern OMIT=Pattern.compile(
      "(?:<[^>]{0,80}(?:omis|omitted|fichier|attached|joined|pièce jointe)[^>]{0,40}>|"+
      "\\b(?:media omitted|médias? omis|message (?:a été )?supprimé|message was deleted|image absente|vidéo absente|"+
      "contact card omitted|carte de contact omise|appel (?:vocal|vidéo)|voice call|video call|(?:image|photo|audio|vidéo|sticker|gif|document) (?:omis|omise|manquant|manquante))\\b)");
  private static final Pattern PRIVATE=Pattern.compile(
      "(?:@|https?\\s*:|www\\.|\\b[\\p{L}\\p{Nd}-]{1,63}\\.(?:fr|com|net|be|org|io|eu|co|me|ch|info|dev)\\b"+
      "|\\p{Nd}{4}|(?:\\p{Nd}[ .+()/\\-]*){6}|\\b[a-z]{2}\\d{2} *[a-z0-9]{2}"+
      "|\\b\\d{1,4} *(?:bis |ter )?(?:rue|route|chemin|avenue|boulevard|impasse|allée|place|quai|av\\.|bd\\.)"+
      "|\\b(?:mot de passe|password|passcode|code|pin|otp|identifiant|iban|bic|rib|sécurité sociale|n° de dossier|numéro de dossier|date de naissance|adresse postale|carte bancaire|clé secrète|secret key|token)\\b)");
  private static final Pattern ENCODED_LABEL=Pattern.compile("=\\?([^?]{1,48})\\?([bBqQ])\\?([^?]{1,256})\\?=");
  private static final Pattern FILE_NAME=Pattern.compile("(?i);\\s*(?:file)?name(?:\\*\\d*)?\\*?\\s*=");
  private static final Pattern BOUNDARY=parameter("boundary"), CHARSET=parameter("charset");
  private static Pattern parameter(String key){
    return Pattern.compile("(?i)(?:^|;)\\s*"+key+"\\s*=\\s*(?:\"([^\"]{1,128})\"|([^\\s;\"\\r\\n]{1,128}))");
  }
  private static String value(String header,Pattern key,String otherwise){
    Matcher m=key.matcher(header);
    return m.find()?(m.group(1)!=null?m.group(1):m.group(2)):otherwise;
  }
  private static String normalize(String s) {
    return Normalizer.normalize(MARKS.matcher(s).replaceAll(""),Normalizer.Form.NFC)
        .replace('\u00a0',' ').replace('\u202f',' ').trim();
  }
  private static String lower(String s){return normalize(s).toLowerCase(Locale.ROOT);}
  private final Set<String> own=new HashSet<>();
  private final Stats stats=new Stats();
  private final Consumer<String> sink;
  private HistoryImport(Set<String> identities,boolean gmail,Consumer<String> sink)throws IOException {
    this.sink=Objects.requireNonNull(sink);
    if(identities!=null)for(String input:identities){
      if(input==null)continue;
      String id=lower(input);
      if(id.isEmpty())continue;
      if(id.length()>384||id.contains("\n")||id.contains("\r")||
          (gmail?!MAILBOX.matcher(id).matches():id.contains(":")))
        throw new IOException("Identité invalide");
      own.add(id);
    }
    if(own.isEmpty())throw new IOException("Identité requise");
  }

  static Stats read(InputStream source,boolean gmail,Set<String> identities,Consumer<String> sink)throws IOException{
    return read(source,gmail?0:1,identities,sink);
  }
  static Stats read(InputStream source,int type,Set<String> identities,Consumer<String> sink)throws IOException{
    if(type<0||type>2)throw new IOException();
    boolean gmail=type==0, sms=type==2;
    if(sms)identities=Collections.singleton("sent");
    HistoryImport parser=new HistoryImport(identities,gmail,sink);
    BufferedInputStream input=new BufferedInputStream(new Limited(source,new long[]{MAX_BYTES}),32768);
    input.mark(4);
    boolean zip=input.read()=='P'&&input.read()=='K'&&input.read()==3&&input.read()==4;
    input.reset();
    if(zip){
      long[] budget={MAX_BYTES};int entries=0,files=0;
      // The caller owns source. Close the inflater without closing its stream.
      try(ZipInputStream in=new ZipInputStream(new FilterInputStream(input){@Override public void close(){}})){
        ZipEntry e;byte[] buffer=new byte[32768];
        while((e=in.getNextEntry())!=null){
          if(++entries>4096)throw new IOException("Trop de fichiers");
          InputStream one=new Limited(in,budget);
          String name=e.getName().toLowerCase(Locale.ROOT);
          if(!e.isDirectory()&&!name.startsWith("__macosx/")&&name.endsWith(sms?".xml":gmail?".mbox":".txt")){
            if(++files>512)throw new IOException("Trop de conversations");
            if(sms)SentSms.parse(one,parser.stats,parser::publish);else parser.parse(one,gmail);
          }
          // Count unselected files too. closeEntry alone could inflate without a limit.
          while(one.read(buffer)!=-1){}
          in.closeEntry();
        }
      }
      if(files==0)throw new IOException("Aucun export compatible dans le ZIP");
    }else if(sms)SentSms.parse(input,parser.stats,parser::publish);else parser.parse(input,gmail);
    return parser.stats;
  }
  private static final class Limited extends FilterInputStream {
    final long[] budget;
    Limited(InputStream source,long[] budget){super(source);this.budget=budget;}
    void count(int n)throws IOException{
      if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
      if(n>0&&(budget[0]-=n)<0)throw new IOException("Export trop volumineux");
    }
    @Override public int read(byte[] b,int off,int len)throws IOException{
      int n=super.read(b,off,len);count(n);return n;
    }
    @Override public int read()throws IOException{int n=super.read();count(n<0?0:1);return n;}
  }
  private void parse(InputStream input,boolean gmail)throws IOException{
    // Preserve all original mail octets until MIME transfer and charset decoding.
    Reader r=new InputStreamReader(input,gmail?StandardCharsets.ISO_8859_1:StandardCharsets.UTF_8);
    char[] buffer=new char[16384];
    StringBuilder line=new StringBuilder();
    FileState file=new FileState(gmail);
    int n;
    while((n=r.read(buffer))!=-1)for(int i=0;i<n;i++){
      char c=buffer[i];
      if(c=='\n'){
        file.line(line);line.setLength(0);
      }else if(c!='\r'&&line.length()<=MAX_LINE)line.append(c);
    }
    if(line.length()>0)file.line(line);
    file.finish();
  }
  private final class FileState {
    final boolean gmail;
    final StringBuilder current=new StringBuilder();
    boolean tracking,first=true;
    FileState(boolean gmail){this.gmail=gmail;}
    void finish(){
      if(tracking&&current.length()>0){
        String text=gmail?mail(current.toString()):current.toString();
        if(text!=null)publish(text);
      }
      current.setLength(0);tracking=false;
    }
    void next()throws IOException {
      finish();
      if(++stats.seen>1000000)throw new IOException("Trop de messages");
    }
    void line(StringBuilder chunk)throws IOException{
      if(chunk.length()>MAX_LINE){tracking=false;return;}
      String line=chunk.toString();
      if(gmail){
        if(first&&line.startsWith("\u00ef\u00bb\u00bf"))line=line.substring(3);
        first=false;
        if(line.startsWith("From ")){next();tracking=true;return;}
      }else{
        line=normalize(line);
        Matcher m=TIMESTAMP.matcher(line);
        if(m.find()){
          next();String payload=line.substring(m.end());
          int colon=payload.indexOf(':');
          if(colon<=0||colon>384||colon+1<payload.length()&&payload.charAt(colon+1)!=' '||
              !own.contains(lower(payload.substring(0,colon))))return;
          tracking=true;line=payload.substring(colon+1).trim();
        }else if(NEW_ENTRY.matcher(line).find()){finish();return;}
      }
      if(!tracking)return;
      if(current.length()+line.length()+1>(gmail?MAX_MESSAGE:MAX_CHAT)){tracking=false;return;}
      current.append(line).append('\n');
    }
  }
  private void publish(String body){
    if(body.indexOf('\ufffd')>=0||body.indexOf('\0')>=0)return;
    StringBuilder text=new StringBuilder();
    for(String line:body.split("\n")){
      String s=normalize(line);
      if(s.isEmpty())continue;
      if(s.length()>4096)break;
      String test=s.toLowerCase(Locale.ROOT);
      if(STOP.matcher(test).find())break;
      if(OMIT.matcher(test).find()||PRIVATE.matcher(test).find())continue;
      if(text.length()>0)text.append('\n');
      text.append(s);
      if(text.length()>MAX_CHAT)return;
    }
    if(text.length()>0){sink.accept(text.toString());stats.accepted++;}
  }

  private static Map<String,String> headers(String block) {
    Map<String,String> map=new HashMap<>();
    for(String line:block.replaceAll("\n[ \\t]+"," ").split("\n")){
      int colon=line.indexOf(':');
      if(colon<1)return null;
      String key=line.substring(0,colon).trim().toLowerCase(Locale.ROOT);
      if(!key.equals("from")&&!key.equals("subject")&&!key.equals("x-gmail-labels")&&
         !key.equals("content-type")&&!key.equals("content-disposition")&&
         !key.equals("content-transfer-encoding")&&!key.equals("delivered-to")&&
         !key.equals("return-path")&&!key.equals("resent-from"))continue;
      if(map.put(key,line.substring(colon+1).trim())!=null)return null;
    }
    return map;
  }

  private static String headerText(String s){
    // Gmail exports may contain UTF-8 bytes directly or RFC 2047 encoded words.
    String raw=new String(s.getBytes(StandardCharsets.ISO_8859_1),StandardCharsets.UTF_8);
    Matcher m=ENCODED_LABEL.matcher(raw);
    StringBuffer result=new StringBuffer();
    while(m.find()){
      boolean b=m.group(2).equalsIgnoreCase("b");
      String value=decode(b?m.group(3):m.group(3).replace('_',' '),m.group(1),b?"base64":"quoted-printable");
      if(value==null)return null;
      m.appendReplacement(result,Matcher.quoteReplacement(value));
    }
    return lower(m.appendTail(result).toString());
  }
  private String mail(String message) {
    int pos=message.indexOf("\n\n");
    if(pos<1||pos>65536)return null;
    Map<String,String> h=headers(message.substring(0,pos));
    if(h==null||h.containsKey("resent-from"))return null;
    String sender=headerText(h.getOrDefault("from",""));
    if(sender==null||sender.indexOf('@')!=sender.lastIndexOf('@'))return null;
    int start=sender.indexOf('<');
    if(start>=0){
      if(!sender.endsWith(">")||start!=sender.lastIndexOf('<')||
          sender.indexOf('>')!=sender.length()-1)return null;
      sender=sender.substring(start+1,sender.length()-1).trim();
    }
    if(!own.contains(sender))return null;
    if(h.containsKey("x-gmail-labels")){
      String labels=headerText(h.get("x-gmail-labels"));
      if(labels==null)return null;
      boolean sent=false;
      for(String field:labels.split(",")){
        String label=field.trim().replace("\"","");
        switch(label){
          case "sent":case "sent mail":case "sent items":case "envoyés":case "envoyé":
          case "messages envoyés":case "éléments envoyés":sent=true;break;
          case "inbox":case "draft":case "drafts":case "brouillon":case "brouillons":
          case "spam":case "trash":case "corbeille":case "boîte de réception":
          case "scheduled":case "planifié":case "planifiés":return null;
        }
      }
      if(!sent)return null;
    }else if(h.containsKey("delivered-to")||h.containsKey("return-path"))return null;
    String subject=headerText(h.getOrDefault("subject",""));
    if(subject==null||FORWARD.matcher(subject).find())return null;
    return content(h,message.substring(pos+2),0);
  }
  private static String part(String raw,int depth){
    int pos=raw.indexOf("\n\n");
    if(pos<1||pos>65536)return null;
    Map<String,String> h=headers(raw.substring(0,pos));
    return h==null?null:content(h,raw.substring(pos+2),depth);
  }
  private static String content(Map<String,String> h,String body,int depth) {
    if(depth>6)return null;
    String type=h.getOrDefault("content-type","text/plain");
    String kind=type.split(";",2)[0].trim().toLowerCase(Locale.ROOT);
    String disposition=h.getOrDefault("content-disposition","").toLowerCase(Locale.ROOT);
    if((!disposition.isEmpty()&&!disposition.equals("inline"))||FILE_NAME.matcher(type).find())return null;
    if(kind.equals("multipart/alternative")||kind.equals("multipart/mixed")||
        kind.equals("multipart/related")||kind.equals("multipart/signed")){
      String boundary=value(type,BOUNDARY,null);
      if(boundary==null)return null;
      Matcher m=Pattern.compile("(?m)^--"+Pattern.quote(boundary)+"(--)?[ \\t]*(?:\\n|$)").matcher(body);
      if(!m.find()||m.group(1)!=null)return null;
      int start=m.end();
      // The first body part is the message. Do not treat subsequent
      // attachments as a fallback if the first one cannot be read.
      if(m.find())return part(body.substring(start,m.start()),depth+1);
      return null;
    }
    if(!kind.equals("text/plain"))return null;
    return decode(body,value(type,CHARSET,"utf-8"),h.getOrDefault("content-transfer-encoding","8bit").toLowerCase(Locale.ROOT));
  }
  private static String decode(String body,String encoding,String transfer) {
    try{
      Charset charset;
      switch(encoding.toLowerCase(Locale.ROOT)){
        case "utf-8": case "utf8":charset=StandardCharsets.UTF_8;break;
        case "us-ascii": case "ascii":charset=StandardCharsets.US_ASCII;break;
        case "iso-8859-1": case "latin1":charset=StandardCharsets.ISO_8859_1;break;
        case "windows-1252":charset=Charset.forName("windows-1252");break;
        default:return null;
      }
      byte[] decoded;
      switch(transfer){
        case "base64":decoded=Base64.getDecoder().decode(body.replaceAll("[\\n\\t ]+",""));break;
        case "quoted-printable":
          ByteArrayOutputStream data=new ByteArrayOutputStream();
          for(int i=0;i<body.length();i++){
            char ch=body.charAt(i);
            if(ch!='='){data.write(ch);continue;}
            if(i+1<body.length()&&body.charAt(i+1)=='\n'){i++;continue;}
            if(i+2>=body.length())return null;
            int a=Character.digit(body.charAt(++i),16),b=Character.digit(body.charAt(++i),16);
            if(a<0||b<0)return null;
            data.write(a*16+b);
          }
          decoded=data.toByteArray();break;
        case "8bit":case "7bit":decoded=body.getBytes(StandardCharsets.ISO_8859_1);break;
        default:return null;
      }
      return charset.newDecoder().decode(ByteBuffer.wrap(decoded)).toString().replace('\r','\n');
    }catch(IllegalArgumentException|CharacterCodingException ex){return null;}
  }
}
