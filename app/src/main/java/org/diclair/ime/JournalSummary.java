package org.diclair.ime;

import android.util.JsonReader;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Counts only, never words, coordinates, contact names or dictation text. Journal.IO only. */
final class JournalSummary {
  private static final int START=1, INSERTED=2, ABSENT=4, CANCEL=6, FAILED=8, RESULT=14,
      PERSONAL=16, CONFIRMED=32, UNCHANGED=64, SUGGESTION=96, EDIT=128, DELETED=160,
      UNKNOWN=192, OUTCOME=224, VOICE=256;
  // Random IDs are needed for corrections that arrive in a later export.
  // This index is never exported. Its optional local checkpoint is encrypted.
  private final Map<String,Integer> ids=new HashMap<>();
  long lastSeq,events;

  void accept(long seq,byte[] plain)throws IOException{
    if(seq<=lastSeq)return;
    String id="",kind="",status="";
    boolean personal=false;
    try(JsonReader in=new JsonReader(new InputStreamReader(new ByteArrayInputStream(plain),StandardCharsets.UTF_8))){
      in.beginObject();
      while(in.hasNext()){
        switch(in.nextName()){
          case "id":id=in.nextString();break;
          case "type":kind=in.nextString();break;
          case "status":status=in.nextString();break;
          case "personalized":personal=in.nextBoolean();break;
          default:in.skipValue();
        }
      }
      in.endObject();
    }
    lastSeq=seq;events++;
    if(id.isEmpty()||id.length()>80)return;
    int bits=ids.getOrDefault(id,0);
    switch(kind){
      case "gesture":bits|=START;break;
      case "gesture_result":
        bits&=~(RESULT|PERSONAL);
        bits|=switch(status){
          case "inserted" -> INSERTED|(personal?PERSONAL:0);
          case "no_match" -> ABSENT;
          case "cancelled" -> CANCEL;
          default -> FAILED;
        };
        break;
      case "gesture_outcome":
        bits&=~OUTCOME;
        bits|=switch(status){
          case "confirmed" -> CONFIRMED;
          case "no_correction_observed" -> UNCHANGED;
          case "suggestion" -> SUGGESTION;
          case "manual","glide","dictation" -> EDIT;
          case "deleted" -> DELETED;
          default -> UNKNOWN;
        };
        break;
      case "voice_edit":
        // Distinct edited tokens, not the number of characters modified.
        if(!"unknown".equals(status)&&!"ambiguous".equals(status)&&!status.isEmpty())bits|=VOICE;
        break;
      default:return;
    }
    ids.put(id,bits);
  }

  JSONObject totals()throws JSONException{
    int gestures=0,inserted=0,noMatch=0,cancelled=0,otherFailures=0,pending=0,voiceEdits=0;
    int confirmed=0,unchanged=0,suggestions=0,other=0,deleted=0,unknown=0;
    int personalized=0,pConfirmed=0,pSuggestions=0,pOther=0;
    for(int bits:ids.values()){
      if((bits&VOICE)!=0)voiceEdits++;
      if((bits&START)==0)continue;
      gestures++;
      switch(bits&RESULT){
        case INSERTED:inserted++;break;
        case ABSENT:noMatch++;continue;
        case CANCEL:cancelled++;continue;
        case FAILED:otherFailures++;continue;
        default:pending++;continue;
      }
      boolean p=(bits&PERSONAL)!=0;
      if(p)personalized++;
      switch(bits&OUTCOME){
        case CONFIRMED:confirmed++;if(p)pConfirmed++;break;
        case UNCHANGED:unchanged++;break;
        case SUGGESTION:suggestions++;if(p)pSuggestions++;break;
        case EDIT:other++;if(p)pOther++;break;
        case DELETED:deleted++;break;
        default:unknown++;
      }
    }
    return new JSONObject().put("v",1).put("lastSeq",lastSeq).put("events",events)
      .put("gestures",gestures).put("inserted",inserted).put("noMatch",noMatch)
      .put("cancelled",cancelled).put("otherFailures",otherFailures).put("pending",pending)
      .put("confirmed",confirmed).put("noCorrectionObserved",unchanged)
      .put("suggestionCorrections",suggestions).put("otherEdits",other)
      .put("deleted",deleted).put("unknown",unknown).put("voiceEdits",voiceEdits)
      .put("personalized",personalized).put("personalizedConfirmed",pConfirmed)
      .put("personalizedSuggestionCorrections",pSuggestions).put("personalizedOtherEdits",pOther);
  }

  byte[] checkpoint()throws IOException{
    ByteArrayOutputStream buf=new ByteArrayOutputStream();
    try(DataOutputStream out=new DataOutputStream(buf)){
      out.writeLong(lastSeq);out.writeLong(events);out.writeInt(ids.size());
      for(Map.Entry<String,Integer> e:ids.entrySet()){out.writeUTF(e.getKey());out.writeShort(e.getValue());}
    }
    return buf.toByteArray();
  }
  static JournalSummary restore(byte[] bytes)throws IOException{
    JournalSummary s=new JournalSummary();
    try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){
      s.lastSeq=in.readLong();s.events=in.readLong();int n=in.readInt();
      if(n<0||n>s.events||s.events>s.lastSeq)throw new IOException();
      for(int i=0;i<n;i++)s.ids.put(in.readUTF(),in.readUnsignedShort());
      if(in.read()!=-1)throw new IOException();
    }
    return s;
  }
}
