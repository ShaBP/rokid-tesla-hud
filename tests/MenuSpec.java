package dev.shabp.teslahud;
public final class MenuSpec {
 public static void main(String[] args){
  MenuNav m=new MenuNav();
  check(!m.open && !m.move(1,1000));
  check(!m.tap(1090)); // no activation from the same swipe
  check(m.tap(1200)); m.show(2);
  check(m.move(1,1450)&&m.selected==3);
  check(!m.move(1,1475)&&m.selected==3); // key + touch/scroll duplicate
  check(!m.tap(1550));
  check(m.tap(1650));
  check(m.move(-1,1900)&&m.selected==2);
  m.show(0);check(m.move(-1,2350)&&m.selected==0);
  m.show(MenuNav.SIZE-1);check(m.move(1,2800)&&m.selected==MenuNav.SIZE-1);
  m.hide();check(!m.open);
  System.out.println("Menu focus, debounce and swipe safety checks passed");
 }
 private static void check(boolean ok){if(!ok)throw new AssertionError();}
}
