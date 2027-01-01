package org.diclair.ime;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.*;
import java.util.stream.Stream;

/**
 * JVM-only. Args: lex.tsv, manifest.json, SMS export directory, work directory.
 * The bank is sensitive. It contains only held-out author texts plus prompts.
 * Numeric stdout: accepted, distinct, train, learned, heldOut, withContext,
 * generalPrompts, medicalPrompts, smsPositions, generalPositions, medicalPositions.
 */
public final class Prepare {
  private static final int MAGIC=0x4e583136;
  private static final Pattern SPACES=Pattern.compile("[\\s\\p{Z}]+");

  private static void require(boolean valid){
    if(!valid)throw new IllegalArgumentException();
  }
  private static UUID signature(String text){
    // Suppress case, whitespace and apostrophe variants across the split.
    String canon=SPACES.matcher(NextPositions.key(text)).replaceAll(" ").trim();
    return UUID.nameUUIDFromBytes(canon.getBytes(StandardCharsets.UTF_8));
  }
  private static boolean export(Path p){
    String name=p.getFileName().toString().toLowerCase(Locale.ROOT);
    return Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)
        &&(name.endsWith(".xml")||name.endsWith(".zip"));
  }
  private static List<Path> sources(Path path)throws IOException{
    if(!Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS)){
      require(export(path));return List.of(path);
    }
    try(Stream<Path> list=Files.list(path)){
      List<Path> inputs=list.filter(Prepare::export).sorted().toList();
      require(!inputs.isEmpty());return inputs;
    }
  }
  private static long parse(List<Path> inputs,Consumer<String> sink)throws IOException{
    long accepted=0;
    for(Path p:inputs)try(InputStream in=Files.newInputStream(p)){
      accepted+=HistoryImport.read(in,2,Collections.emptySet(),sink).accepted;
    }
    return accepted;
  }

  // Read only the two relevant fields of the multi-line voix04 manifest.
  private static final Pattern FIELD=Pattern.compile(
      "^\\s*\"(domain|ref)\"\\s*:\\s*\"((?:[^\"\\\\]++|\\\\.)*)\"\\s*,?\\s*$");
  private static String decode(String encoded){
    StringBuilder out=new StringBuilder();
    for(int i=0;i<encoded.length();i++){
      char c=encoded.charAt(i);
      if(c!='\\'){out.append(c);continue;}
      c=encoded.charAt(++i);
      if(c=='u'){
        out.append((char)Integer.parseInt(encoded.substring(i+1,i+5),16));
        i+=4;
      }else{
        int k="\"\\/bfnrt".indexOf(c);
        require(k>=0);
        out.append("\"\\/\b\f\n\r\t".charAt(k));
      }
    }
    return out.toString();
  }
  private static Map<String,Integer> references(Path manifest)throws IOException{
    Map<String,Integer> refs=new LinkedHashMap<>();
    int domain=-1,rows=0;
    try(BufferedReader in=Files.newBufferedReader(manifest,StandardCharsets.UTF_8)){
      for(String line;(line=in.readLine())!=null;){
        Matcher field=FIELD.matcher(line);
        if(!field.matches())continue;
        String value=decode(field.group(2));
        if(field.group(1).equals("domain")){
          require(domain==-1);
          domain=List.of("courant","medical").indexOf(value);
          require(domain!=-1);
        }else{
          require(domain!=-1&&!value.isBlank());
          Integer previous=refs.putIfAbsent(value,domain);
          require(previous==null||previous==domain);
          rows++;
          domain=-1;
        }
      }
    }
    require(domain==-1&&rows==37&&refs.size()==18&&Collections.frequency(refs.values(),0)==7);
    return refs;
  }

  private final List<UUID> order;
  private final Set<UUID> seen=new HashSet<>();
  private final HistoryProfile.Builder builder;
  private final int cut;
  private final ByteArrayOutputStream bytes=new ByteArrayOutputStream();
  private final DataOutputStream bank=new DataOutputStream(bytes);
  private final long[] points=new long[3];
  private final int[] texts=new int[3];
  private int withContext;

  private Prepare(Set<String> vocab,List<UUID> order,int promptCount)throws IOException{
    this.order=order;
    cut=order.size()*4/5;
    require(cut>0&&cut<=250000&&cut<order.size());
    builder=new HistoryProfile.Builder(vocab);
    bank.writeInt(MAGIC);
    bank.writeInt(order.size()-cut+promptCount);
  }

  private void append(int domain,String text){
    try{
      bank.writeByte(domain);
      // DataOutputStream enforces the 65535-byte modified UTF-8 limit, even
      // for NULs and surrogate pairs. Never truncate or publish a partial bank.
      bank.writeUTF(text);
    }catch(IOException ex){
      throw new UncheckedIOException(ex);
    }
    texts[domain]++;
    long before=points[domain];
    NextPositions.each(text,(left,target)->points[domain]++);
    if(domain==0&&before!=points[domain])withContext++;
  }

  private void accept(String text){
    UUID id=signature(text);
    if(!seen.add(id))return;
    int index=seen.size()-1;
    require(order.get(index).equals(id));
    if(index<cut)builder.accept(text);
    else append(0,text); // Keep every test SMS, including those without context.
  }

  private void finish(Map<String,Integer> refs,Path out,long accepted)throws IOException{
    require(order.size()==seen.size()&&texts[0]==order.size()-cut);
    refs.forEach((text,domain)->append(domain+1,text));
    bank.flush();
    HistoryProfile sms=builder.finish();
    ByteArrayOutputStream train=new ByteArrayOutputStream();
    sms.write(train);
    Files.createDirectories(out);
    save(out.resolve("SMS-Train.hist"),train);
    seal(out,bytes.toByteArray());
    System.out.printf(Locale.ROOT,"%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d%n",
        accepted,order.size(),cut,sms.messages,texts[0],withContext,texts[1],texts[2],
        points[0],points[1],points[2]);
  }

  private static void seal(Path out,byte[] buffer)throws IOException {
    try {
      javax.crypto.KeyGenerator gen=javax.crypto.KeyGenerator.getInstance("AES");
      gen.init(256);
      javax.crypto.SecretKey key=gen.generateKey();
      javax.crypto.Cipher gcm=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
      gcm.init(javax.crypto.Cipher.ENCRYPT_MODE,key);
      require(gcm.getIV().length==12);
      ByteArrayOutputStream data=new ByteArrayOutputStream();
      data.write(gcm.getIV());
      data.write(gcm.doFinal(buffer));
      save(out.resolve("bank.gcm"),data);
      Files.writeString(out.resolve("session.key"),Base64.getEncoder().encodeToString(key.getEncoded()),StandardOpenOption.CREATE_NEW);
    } catch(java.security.GeneralSecurityException ex){throw new IOException(ex);}
  }
  private static void save(Path path,ByteArrayOutputStream data)throws IOException{
    try(OutputStream output=Files.newOutputStream(path,StandardOpenOption.CREATE,
        StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS)){
      data.writeTo(output);
    }
  }

  public static void main(String[] args){
    try{
      require(args.length==4);
      Set<String> vocab=HistoryProfile.vocabulary(Files.newInputStream(Path.of(args[0])));
      Map<String,Integer> refs=references(Path.of(args[1]));
      List<Path> inputs=sources(Path.of(args[2]));
      LinkedHashSet<UUID> distinct=new LinkedHashSet<>();
      long accepted=parse(inputs,text->distinct.add(signature(text)));
      Prepare run=new Prepare(vocab,new ArrayList<>(distinct),refs.size());
      distinct.clear();
      require(parse(inputs,run::accept)==accepted);
      run.finish(refs,Path.of(args[3]),accepted);
    }catch(Exception|LinkageError|OutOfMemoryError error){
      System.err.println("-1");
      System.exit(1);
    }
  }
}
