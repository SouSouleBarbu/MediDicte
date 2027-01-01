package org.diclair.ime;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.UUID;
import java.util.zip.*;

/** One uninterrupted exercise recording. No connection to the IME or its journals. */
final class ObservationArchive {
  static final int RATE=16000, LIMIT=120;
  private ObservationArchive(){}

  static File save(File root,String session,int index,int attempt,String title,String domain,
                   String prompt,short[] pcm,int n)throws IOException{
    return save(root,session,index,attempt,title,domain,prompt,pcm,n,"finished");
  }

  static File save(File root,String session,int index,int attempt,String title,String domain,
                   String prompt,short[] pcm,int n,String reason)throws IOException{
    if(root==null||session==null||!session.matches("(?i)[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")||
        index<1||index>8||attempt<1||title==null||title.trim().isEmpty()||
        !("medical".equals(domain)||"courant".equals(domain))||prompt==null||prompt.trim().isEmpty()||
        pcm==null||n<=0||n>pcm.length||n>RATE*LIMIT||
        !("finished".equals(reason)||"limit".equals(reason)||"interrupted".equals(reason)))
      throw new IOException("Prise invalide");
    if(!root.isDirectory()&&!root.mkdirs()&&!root.isDirectory())throw new IOException("Stockage indisponible");
    String id=UUID.randomUUID().toString();
    File file=new File(root,id+".zip"),pending=new File(root,"."+id+".part");
    String json="{\"schema\":1,\"kind\":\"observation\",\"id\":"+quote(id)+
        ",\"session\":"+quote(session)+",\"index\":"+index+",\"attempt\":"+attempt+
        ",\"title\":"+quote(title)+",\"domain\":"+quote(domain)+",\"prompt\":"+quote(prompt)+
        ",\"samples\":"+n+",\"rate\":"+RATE+",\"created\":"+System.currentTimeMillis()+
        ",\"version\":"+quote(BuildConfig.VERSION_NAME)+",\"reason\":"+quote(reason)+
        ",\"complete\":"+"finished".equals(reason)+"}";
    if(!pending.createNewFile())throw new IOException("Prise déjà réservée");
    try{
      if(file.exists())throw new IOException("Prise déjà sauvegardée");
      try(FileOutputStream dst=new FileOutputStream(pending);
          ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(dst,65536))){
        zip.setLevel(1);
        zip.putNextEntry(new ZipEntry("take.wav"));
        ByteBuffer b=ByteBuffer.allocate(32768).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36+2*n);
        b.put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16);
        b.putShort((short)1).putShort((short)1).putInt(RATE).putInt(RATE*2);
        b.putShort((short)2).putShort((short)16);
        b.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(2*n);
        for(int i=0;i<n;i++){
          if(!b.hasRemaining()){zip.write(b.array());b.clear();}
          b.putShort(pcm[i]);
        }
        zip.write(b.array(),0,b.position());
        zip.closeEntry();
        zip.putNextEntry(new ZipEntry("take.json"));
        zip.write(json.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
        zip.finish();
        zip.flush();
        dst.getFD().sync();
      }
      Files.move(pending.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE);
      return file;
    }finally{
      if(pending.exists())pending.delete();
    }
  }

  private static String quote(String s){
    StringBuilder b=new StringBuilder("\"");
    for(int i=0;i<s.length();i++){
      char ch=s.charAt(i);
      if(ch=='"'||ch=='\\')b.append('\\').append(ch);
      else if(ch<32||Character.isSurrogate(ch))
        b.append("\\u").append(Integer.toHexString(0x10000+ch),1,5);
      else b.append(ch);
    }
    return b.append('"').toString();
  }
}
