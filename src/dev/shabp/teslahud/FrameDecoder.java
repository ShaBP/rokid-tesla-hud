package dev.shabp.teslahud;
import java.util.*;
final class FrameDecoder {
 private byte[] pending=new byte[0];private long last;
 List<byte[]> accept(byte[] p,long tick){
  if(tick-last>1000||pending.length+p.length>4096)pending=new byte[0];
  last=tick;
  if(p.length>4096)return Collections.emptyList();
  byte[] a=Arrays.copyOf(pending,pending.length+p.length);System.arraycopy(p,0,a,pending.length,p.length);
  List<byte[]> out=new ArrayList<>();int pos=0;
  while(a.length-pos>=2){
    int n=((a[pos]&255)<<8)|(a[pos+1]&255);
    if(n==0||n>2048){pending=new byte[0];return out;}
    if(a.length-pos<n+2)break;
    out.add(Arrays.copyOfRange(a,pos+2,pos+2+n));pos+=n+2;
  }
  pending=Arrays.copyOfRange(a,pos,a.length);return out;
 }
}
