package dev.shabp.teslahud;

import java.nio.charset.StandardCharsets;

final class BeaconRecord {
  private BeaconRecord() {}
  static boolean hasName(String parsed,byte[] payload){
    return (parsed!=null&&!parsed.isEmpty())||walk(null,payload);
  }
  static boolean matches(String expected,String parsed,byte[] payload){
    return expected.equalsIgnoreCase(parsed)||walk(expected,payload);
  }
  // Android's parsed name may expose only one of the name fields in the scan record.
  private static boolean walk(String expected,byte[] payload){
    if(payload==null)return false;
    for(int i=0;i<payload.length;){
      int length=payload[i++]&255;
      if(length==0||length>payload.length-i)break;
      int type=payload[i]&255;
      if((type==8||type==9)&&length>1){
        if(expected==null)return true;
        if(length-1==expected.length()&&expected.equalsIgnoreCase(new String(payload,i+1,length-1,StandardCharsets.US_ASCII)))return true;
      }
      i+=length;
    }
    return false;
  }
}
