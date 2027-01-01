package org.diclair.ime;

import static org.junit.Assert.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import org.junit.Test;

/** Invented examples, not drawn from an export or a device. */
public final class HistoryImportTest {
  private final List<String> messages=new ArrayList<>();
  private static final String MAIL="auteur@example.org";
  private static final String FROM="From synthetic Thu Jan  1 08:15:00 2026\r\n";
  private static final String HEAD=FROM+"From: Exemple <Auteur@example.org>\r\n";
  private static final String SENT=HEAD+"X-Gmail-Labels: Sent,Important\r\n";
  private static final String WA="01/01/2026, 12:05 - Éloïse: ";
  private static final String OTHER="01/01/2026, 12:06 - Éloïse Dupont: ";
  private static byte[] utf(String s){return s.getBytes(StandardCharsets.UTF_8);}
  private HistoryImport.Stats read(byte[] b,boolean gmail)throws Exception{
    return HistoryImport.read(new ByteArrayInputStream(b),gmail,
       Collections.singleton(gmail?MAIL:"e\u0301loïse"),messages::add);
  }
  private static byte[] zip(String... parts)throws Exception{
    ByteArrayOutputStream data=new ByteArrayOutputStream();
    try(ZipOutputStream zip=new ZipOutputStream(data)){
      for(int i=0;i<parts.length;i+=2){
        zip.putNextEntry(new ZipEntry(parts[i]));
        zip.write(utf(parts[i+1]));
        zip.closeEntry();
      }
    }
    return data.toByteArray();
  }
  @Test public void exactSenderAndSentLabels() throws Exception {
    HistoryImport.Stats stats=read(utf(SENT+"\r\nUne phrase.\r\n"+
       HEAD+"X-Gmail-Labels: Brouillons,Sent\n\nbrouillon\n"+
       HEAD+"X-Gmail-Labels: Inbox\n\nréception\n"+
       FROM+"From: auteur@example.org <other@example.org>\nX-Gmail-Labels: Sent\n\nambigu\n"+
       HEAD+"X-Gmail-Labels: Messages envoyés\n\nAutre phrase.\n"+
       FROM+"From: autre@example.org\nX-Gmail-Labels: Sent\n\nreçu\n"+
       HEAD+"Delivered-To: autre@example.org\n\nreçu aussi\n"+
       HEAD+"From: autre@example.org\n\nambigu\n"+
       HEAD+"\nExport dédié.\n"),true);
    assertEquals(9,stats.seen);assertEquals(3,stats.accepted);
    assertEquals(Arrays.asList("Une phrase.","Autre phrase.","Export dédié."),messages);
  }
  @Test public void encodedMultipartMessageAndAttachments()throws Exception{
    String alt="Content-Type: multipart/alternative; boundary=alt\n\n"+
        "--alt\nContent-Type: text/plain; charset=UTF-8\nContent-Transfer-Encoding: quoted-printable\n\n"+
        "J=E2=80=99arrive tr=C3=A8s v=\nite.\nLe lundi, X a =C3=A9crit :\nCitation\n"+
        "--alt\nContent-Type: text/html\n\n<p>Ignorer</p>\n--alt--\n";
    String m=HEAD+"X-Gmail-Labels: =?UTF-8?Q?Envoy=C3=A9s?=\nContent-Type: multipart/mixed;\n boundary=\"mix\"\n\n"+
        "--mix\n"+alt+"--mix\nContent-Type: text/plain\nContent-Disposition: attachment\n\nPièce jointe\n--mix--\n";
    String base64=Base64.getEncoder().encodeToString(utf("Bien reçu.\n-- \nNom\n"));
    String second=SENT+"Content-Transfer-Encoding: base64\n\n"+base64+"\n";
    read(zip("Takeout/Mail/Sent.mbox",m+second,"index.html",m,"ignore.txt",m),true);
    assertEquals(Arrays.asList("J’arrive très vite.","Bien reçu."),messages);
  }
  @Test public void skipForwardsBadEncodingsAndHiddenParts()throws Exception{
    read(utf(SENT+"Subject: Tr: Courrier\n\nTransfert\n"+
        SENT+"Subject: =?UTF-8?Q?Fwd=3A_Fichier?=\n\nTransfert\n"+
        SENT+"Content-Type: text/html\n\n<p>Courrier</p>\n"+
        SENT+"Content-Type: text/plain; name=piece.txt\n\nFichier\n"+
        SENT+"Content-Type: text/plain; name*0* =utf-8''piece.txt\n\nFichier\n"+
        SENT+"Content-Type: text/plain; name = pièce.txt\n\nFichier\n"+
        SENT+"Content-Disposition: attachment\n\nFichier\n"+
        SENT+"Content-Transfer-Encoding: base64\n\n////\n"+
        SENT+"Content-Type: multipart/mixed; boundary=no\n\nFichier\n"+
        SENT+"Content-Type: text/plain; charset=unknown\n\nFichier\n"+
        SENT+"\nBonjour.\n> Réponse\nAncienne réponse\n"),true);
    assertEquals(Collections.singletonList("Bonjour."),messages);
  }
  @Test public void androidIosAndMultiline()throws Exception{
    String body="\ufeff"+WA+"Bonjour !\nJe passe demain.\n"+OTHER+"Tu vas bien ?\n"+
        "[1/1/26, 12:07:01] \u200eÉLOÏSE: Oui !\r\n[01/01/2026 12:07:44] +33 0: reçu\n"+
        "01/01/2026, 12:08 - Changement du groupe\nSuite\n"+
        "1/1/26, 12:09\u202fPM - Éloïse: Au revoir.\n";
    HistoryImport.Stats stats=read(utf(body),false);
    assertEquals(6,stats.seen);assertEquals(3,stats.accepted);
    assertEquals(Arrays.asList("Bonjour !\nJe passe demain.","Oui !","Au revoir."),messages);
  }
  @Test public void chatArchivesResetStateAtFileBoundaries()throws Exception{
    read(zip("chat1.txt",WA+"Tout va bien.","photo.jpg",WA+"pièce",
        "chat2/_chat.txt","texte étranger\n"+OTHER+"Non.\n"+WA+"D’accord."),false);
    assertEquals(Arrays.asList("Tout va bien.","D’accord."),messages);
  }
  @Test public void sensitiveAndAutomatedContent()throws Exception{
    StringBuilder body=new StringBuilder();
    for(String content:new String[]{"<Médias omis>","Ce message a été supprimé.","Code de sécurité temporaire",
        "au 06 00 01 02 03","22 rue du Parc","a@example.org","https://example.org",
        "exemple.fr","123456","Mon identifiant est confidentiel","Transféré\nAutre personne","Mot de passe secret",
        "BEGIN:VCARD\nFN:Nom de famille\nEND:VCARD"})
      body.append(WA).append(content).append('\n');
    body.append(WA).append("Bien sûr\nCordialement,\nNom de famille\n");
    read(utf(body.toString()),false);
    assertEquals(Collections.singletonList("Bien sûr"),messages);
  }
  @Test public void ignoreOversizedMessagesAndRecover() throws Exception {
    char[] letters=new char[136000];Arrays.fill(letters,'a');
    read(utf(WA+"À ignorer\n"+new String(letters)+"\n"+WA+"Je reviens.\n"),false);
    assertEquals(Collections.singletonList("Je reviens."),messages);
  }
  @Test public void requireIdentityAndExpectedArchiveFormat()throws Exception{
    assertThrows(IOException.class,()->HistoryImport.read(new ByteArrayInputStream(utf(WA+"x")),false,Collections.emptySet(),messages::add));
    assertThrows(IOException.class,()->HistoryImport.read(new ByteArrayInputStream(utf(SENT+"x")),true,Collections.singleton("Nom"),messages::add));
    assertThrows(IOException.class,()->read(zip("mail.mbox",SENT+"\nUne phrase."),false));
    assertTrue(messages.isEmpty());
  }
}
