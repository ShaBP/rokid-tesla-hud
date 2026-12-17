package dev.shabp.teslahud;

/** One focus movement per temple swipe, regardless of Android input representation. */
final class MenuNav {
  static final int SIZE=6;
  boolean open;
  int selected;
  private long moved=-10000,tapped=-10000;
  void show(int initial){selected=initial;open=true;}
  void hide(){open=false;}
  boolean move(int direction,long now){
    if(now-moved<400)return false;
    moved=now;
    if(!open)return false;
    selected=Math.max(0,Math.min(SIZE-1,selected+direction));
    return true;
  }
  boolean tap(long now){
    if(now-moved<180||now-tapped<250)return false;
    tapped=now;return true;
  }
}
