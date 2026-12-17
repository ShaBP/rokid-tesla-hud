package dev.shabp.teslahud;

final class BatteryPercent {
 private BatteryPercent(){}
 static int fromLevel(int level,int scale){
  if(scale<=0||level<0||level>scale)return -1;
  return (int)Math.round(100.0*level/scale);
 }
}
