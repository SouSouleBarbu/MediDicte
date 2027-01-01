package org.diclair.ime;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** One complete exercise take per archive. Never used by the keyboard recorder. */
final class VoiceTrialArchive {
  private static final int RATE=16000;
  private VoiceTrialArchive(){}

  static File save(File root,String session,int index,String prompt,String baseline,
                   String balanced,boolean review,short[] pcm,int n) throws IOException {
    if(root==null || index<1 || index>10 || pcm==null || n<=0 || n>pcm.length || n>RATE*12 ||
        session==null || !session.matches("(?i)[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}") ||
        prompt==null || baseline==null || balanced==null)throw new IOException("Prise invalide");
    if(!root.isDirectory() && !root.mkdirs() && !root.isDirectory())throw new IOException("Dossier inaccessible");
    String id=UUID.randomUUID().toString();
    File target=new File(root,id+".zip");
    SpeechScore a=new SpeechScore(prompt,baseline),b=new SpeechScore(prompt,balanced);
    String json="{\"schema\":1,\"id\":"+quote(id)+",\"session\":"+quote(session)+
        ",\"index\":"+index+",\"domain\":"+quote(index%2==1?"courant":"medical")+
        ",\"prompt\":"+quote(prompt)+",\"baseline\":"+quote(baseline)+",\"balanced\":"+quote(balanced)+
        ",\"review\":"+review+",\"samples\":"+n+",\"rate\":"+RATE+",\"created\":"+System.currentTimeMillis()+
        ",\"version\":\""+BuildConfig.VERSION_NAME+"\",\"words\":"+a.words+",\"chars\":"+a.chars+
        ",\"wer0\":"+a.we+",\"cer0\":"+a.ce+",\"wer1\":"+b.we+",\"cer1\":"+b.ce+"}";
    // Reserve this UUID exclusively before checking the final name. Only a
    // finished, synced ZIP is ever visible to a reader enumerating *.zip.
    File tmp=new File(root,"."+id+".part");
    if(!tmp.createNewFile())throw new IOException("Prise déjà réservée");
    try {
      if(target.exists())throw new IOException("Prise déjà archivée");
      try(FileOutputStream file=new FileOutputStream(tmp);
          ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(file))){
        zip.setLevel(1);
        zip.putNextEntry(new ZipEntry("take.wav"));
        ByteBuffer buf=ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN);
        buf.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36+2*n);
        buf.put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16);
        buf.putShort((short)1).putShort((short)1).putInt(RATE).putInt(RATE*2);
        buf.putShort((short)2).putShort((short)16);
        buf.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(2*n);
        for(int i=0;i<n;i++){
          if(!buf.hasRemaining()){zip.write(buf.array());buf.clear();}
          buf.putShort(pcm[i]);
        }
        zip.write(buf.array(),0,buf.position());
        zip.closeEntry();
        zip.putNextEntry(new ZipEntry("take.json"));
        zip.write(json.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
        zip.finish();
        zip.flush();
        file.getFD().sync();
      }
      Files.move(tmp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE);
      return target;
    } finally {
      Files.deleteIfExists(tmp.toPath());
    }
  }

  private static String quote(String text){
    StringBuilder out=new StringBuilder("\"");
    for(int i=0;i<text.length();i++){
      char ch=text.charAt(i);
      if(ch=='"' || ch=='\\')out.append('\\').append(ch);
      else if(ch<32 || Character.isSurrogate(ch))
        out.append("\\u").append(Integer.toHexString(0x10000+ch),1,5);
      else out.append(ch);
    }
    return out.append('"').toString();
  }
}
