package dev.shabp.teslahud;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

public final class BeaconSpec {
  public static void main(String[] args){
    String name="S1234567890abcdefC";
    byte[] raw=new byte[name.length()+8];
    raw[0]=4;raw[1]=8;raw[2]='B';raw[3]='L';raw[4]='E';
    raw[5]=(byte)(name.length()+1);raw[6]=9;
    System.arraycopy(name.getBytes(StandardCharsets.US_ASCII),0,raw,7,name.length());
    check(BeaconRecord.matches(name,"BLE",raw));
    check(BeaconRecord.matches(name,name.toUpperCase(Locale.ROOT),null));
    check(!BeaconRecord.matches(name,name+"X",new byte[]{20,9,'S'}));
    check(!BeaconRecord.matches(name,"S0000000000000000C",null));
    check(!BeaconRecord.matches(name,"S1234567890abcdefD",null));
    raw[6]=(byte)255;
    check(!BeaconRecord.matches(name,null,raw));
    check(BeaconRecord.hasName(null,raw));
    check(!BeaconRecord.hasName(null,new byte[]{3,1,1}));
    System.out.println("Tesla beacon matching checks passed");
  }
  private static void check(boolean ok){if(!ok)throw new AssertionError();}
}
