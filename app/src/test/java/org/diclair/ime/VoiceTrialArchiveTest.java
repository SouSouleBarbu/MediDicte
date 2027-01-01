package org.diclair.ime;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.zip.ZipFile;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class VoiceTrialArchiveTest {
  @Rule public TemporaryFolder tmp=new TemporaryFolder();
  private final String session=UUID.randomUUID().toString();

  @Test public void replayExactSamplesAndScoresWithoutOverwriting() throws Exception {
    File root=new File(tmp.getRoot(),"VoiceTrials/pending");
    short[] pcm=new short[16000];
    for(int i=0;i<pcm.length;i++)pcm[i]=(short)(i*1037-32768);
    int n=pcm.length-23;
    String prompt="À gauche.";
    String baseline="A gauche";
    String balanced="À \"gauche\".\n\\";
    File first=VoiceTrialArchive.save(root,session,2,prompt,baseline,balanced,true,pcm,n);
    File next=VoiceTrialArchive.save(root,session,2,prompt,baseline,baseline,false,pcm,1);
    assertNotEquals(first,next);
    assertEquals(2,root.list().length);
    String id=UUID.fromString(first.getName().replace(".zip","")).toString();
    try(ZipFile zip=new ZipFile(first)){
      assertEquals(2,zip.size());
      byte[] raw=zip.getInputStream(zip.getEntry("take.wav")).readAllBytes();
      assertEquals(44+n*2,raw.length);
      ByteBuffer wave=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
      assertEquals("RIFF",new String(raw,0,4,StandardCharsets.US_ASCII));
      assertEquals(raw.length-8,wave.getInt(4));
      assertEquals("WAVEfmt ",new String(raw,8,8,StandardCharsets.US_ASCII));
      assertEquals(16,wave.getInt(16));
      assertEquals(1,wave.getShort(20));assertEquals(1,wave.getShort(22));
      assertEquals(16000,wave.getInt(24));assertEquals(32000,wave.getInt(28));
      assertEquals(2,wave.getShort(32));assertEquals(16,wave.getShort(34));
      assertEquals("data",new String(raw,36,4,StandardCharsets.US_ASCII));
      assertEquals(n*2,wave.getInt(40));
      for(int i=0;i<n;i++)assertEquals(pcm[i],wave.getShort(44+2*i));
      String json=new String(zip.getInputStream(zip.getEntry("take.json")).readAllBytes(),StandardCharsets.UTF_8);
      assertTrue(json.startsWith("{\"schema\":1,\"id\":\""+id+"\",\"session\":\""+session+
          "\",\"index\":2,\"domain\":\"medical\",\"prompt\":\"À gauche.\",\"baseline\":\"A gauche\","+
          "\"balanced\":\"À \\\"gauche\\\".\\u000a\\\\\",\"review\":true,\"samples\":"+n+",\"rate\":16000,\"created\":"));
      assertTrue(json.endsWith(",\"version\":\""+BuildConfig.VERSION_NAME+"\",\"words\":2,\"chars\":8,\"wer0\":1,\"cer0\":1,\"wer1\":0,\"cer1\":0}"));
    }
  }

  @Test public void noArchiveOnInvalidSampleCount() throws Exception {
    File root=tmp.newFolder();
    try{
      VoiceTrialArchive.save(root,session,1,"Message","Message","Message",false,new short[5],6);
      fail("Débordement accepté");
    }catch(IOException expected){assertEquals(0,root.list().length);}
  }
}
