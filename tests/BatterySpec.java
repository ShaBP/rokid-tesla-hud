package dev.shabp.teslahud;

public final class BatterySpec {
 public static void main(String[] args){
  expect(0,100,0);
  expect(100,100,100);
  expect(95,100,95);
  expect(1,3,33);
  expect(2,3,67);
  expect(-1,100,-1);
  expect(1,0,-1);
  expect(80,60,-1);
  System.out.println("Rokid battery percentage checks passed");
 }
 static void expect(int level,int scale,int expected){
  if(BatteryPercent.fromLevel(level,scale)!=expected)throw new AssertionError(level+"/"+scale);
 }
}
