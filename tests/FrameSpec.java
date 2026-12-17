package dev.shabp.teslahud;
import java.util.*;
public class FrameSpec{
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] x){
  FrameDecoder f=new FrameDecoder();
  check(f.accept(new byte[]{0},100).isEmpty());
  check(f.accept(new byte[]{3,10},110).isEmpty());
  List<byte[]> a=f.accept(new byte[]{20,30,0,1,40},200);
  check(a.size()==2&&Arrays.equals(a.get(0),new byte[]{10,20,30})&&a.get(1)[0]==40);
  check(f.accept(new byte[]{0,4,11},350).isEmpty());
  check(f.accept(new byte[]{0,1,13},1600).get(0)[0]==13);
  check(f.accept(new byte[]{125,0,5},1700).isEmpty());
  check(f.accept(new byte[]{0,1,14},1800).get(0)[0]==14);
  System.out.println("BLE framing checks passed");
 }
}
