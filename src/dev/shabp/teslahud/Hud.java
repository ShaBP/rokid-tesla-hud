package dev.shabp.teslahud;

import android.Manifest;
import android.app.*;
import android.content.pm.PackageManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.*;
import android.hardware.Camera;
import android.os.*;
import android.security.keystore.*;
import android.util.Base64;
import android.view.*;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.text.InputType;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.security.*;
import java.util.*;

public class Hud extends Activity {
 static final String VIN_RE="[A-HJ-NPR-Z0-9]{17}";
 final Handler h=new Handler(Looper.getMainLooper());
 SharedPreferences prefs;
 Screen screen; Link link; String vin="",msg="Scan the VIN first.";
 final MenuNav menu=new MenuNav();
 int pending;
 int rokidBattery=-1;
 boolean watchingBattery;
 final BroadcastReceiver batteryReceiver=new BroadcastReceiver(){
  @Override public void onReceive(Context context,Intent intent){updateRokidBattery(intent);}
 };
 void updateRokidBattery(Intent intent){
  if(intent==null||!Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction()))return;
  rokidBattery=BatteryPercent.fromLevel(intent.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),intent.getIntExtra(BatteryManager.EXTRA_SCALE,-1));
  if(screen!=null)screen.invalidate();
 }
 void startBatteryWatcher(){
  IntentFilter filter=new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
  try{
   Intent current=Build.VERSION.SDK_INT>=33?registerReceiver(batteryReceiver,filter,Context.RECEIVER_NOT_EXPORTED):registerReceiver(batteryReceiver,filter);
   watchingBattery=true;updateRokidBattery(current);
  }catch(SecurityException ignored){rokidBattery=-1;}
 }
 void stopBatteryWatcher(){
  if(watchingBattery){watchingBattery=false;unregisterReceiver(batteryReceiver);}
 }
 boolean touchStarted,touchMoved;
 final Runnable autoStart=()->{if(!isFinishing()&&!this.scanPage&&!menu.open&&link==null&&vin.matches(VIN_RE)&&prefs.contains("key_blob"))begin(2);};
 float speed=Float.NaN, battery=Float.NaN, x0,y0;
 long lastSpeed,lastBattery;
 boolean scanPage, cameraBusy;
 Camera camera;
 final java.util.concurrent.ExecutorService decodeWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
 final Runnable refresh=new Runnable(){public void run(){if(screen!=null)screen.invalidate();h.postDelayed(this,250);}};
 @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);prefs=getSharedPreferences("local",0);vin=prefs.getString("vin","");msg=vin.isEmpty()?"Open Menu to set up your Tesla.":prefs.contains("key_blob")?"Connecting…":"Open Menu to pair a read-only key.";openHud();h.post(refresh);}
 @Override protected void onStart(){super.onStart();startBatteryWatcher();h.postDelayed(autoStart,350);}
 void openHud(){scanPage=false;screen=new Screen();setContentView(screen);screen.requestFocus();}
 void status(String s){msg=s;if(screen!=null)screen.invalidate();}
 void begin(int index){
  if(index==0){if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CAMERA},31);return;}scanVin();return;}
  h.removeCallbacks(autoStart);
  if(index==5){menu.hide();screen.invalidate();return;}
  if(index==3){endLink();menu.hide();status("HUD stopped.");return;}
  if(index==4){manualVin();return;}
  if(!vin.matches(VIN_RE)){status("Scan or enter the VIN first.");menu.show(0);return;}
  pending=index;
  String[] permissions=Build.VERSION.SDK_INT>=31?new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION}:new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
  for(String p:permissions)if(checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED){requestPermissions(permissions,32);return;}
  startLink(index);
 }
 @Override public void onRequestPermissionsResult(int request,String[] p,int[] g){super.onRequestPermissionsResult(request,p,g);if(g.length==0)return;if(request==31){if(g[0]==PackageManager.PERMISSION_GRANTED)scanVin();else status("Camera permission denied.");return;}if(request==32){for(int i=0;i<g.length;i++)if(g[i]!=PackageManager.PERMISSION_GRANTED&&!Manifest.permission.ACCESS_COARSE_LOCATION.equals(p[i])){status(Manifest.permission.ACCESS_FINE_LOCATION.equals(p[i])?"Allow Precise Location for BLE scanning.":"Allow Nearby Devices for BLE scanning.");return;}startLink(pending);}}
 void endLink(){if(link!=null)link.stop();link=null;lastSpeed=lastBattery=0;speed=battery=Float.NaN;}
 void startLink(int i){
  endLink();menu.hide();
  try{link=new Link(this,vin,i==1?"pair":"poll",localKey(),this::receive);link.start();}
  catch(Exception e){status("Secure key setup failed. No key was sent.");}
 }
 void receive(Link source,String line){h.post(()->{
  if(source!=link)return;
  try{
   if(line.startsWith("SPEED ")){speed=Float.parseFloat(line.substring(6));lastSpeed=SystemClock.elapsedRealtime();status("Live • read only");}
   else if(line.startsWith("BATTERY ")){battery=Float.parseFloat(line.substring(8));lastBattery=SystemClock.elapsedRealtime();}
   else if(line.startsWith("TEXT "))status(line.substring(5));
   else if(line.startsWith("FAIL ")){lastSpeed=lastBattery=0;status(line.substring(5));}
   else if(line.equals("STATE PAIR_REQUEST_SENT")){status("Tap Tesla key card at console and confirm. Then Start HUD.");}
   else if(line.equals("STATE HANDSHAKE"))status("Authenticating read-only session…");
   else if(line.equals("STATE LINK_READY"))status("Connected. Reading Tesla data…");
   else if(line.startsWith("STATE SESSION_"))status("No session. Pair read-only key first; keep car awake.");
   else if(line.equals("DRIVEERR DRIVE_RESPONSE_TOO_LARGE")){lastSpeed=0;status("Drive reply too large. Test parked without navigation.");}
   else if(line.startsWith("DRIVEERR ")){if(SystemClock.elapsedRealtime()-lastSpeed>2600)status("No fresh speed: "+line.substring(9).replace('_',' ').toLowerCase(Locale.ROOT));}
   else if(line.startsWith("STATE "))status(line.substring(6).replace('_',' ').toLowerCase(Locale.ROOT));
  }catch(RuntimeException ignored){}
  if(screen!=null)screen.invalidate();
 });}
 byte[] localKey()throws Exception{
  KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
  String alias="teslahud_local_aes";
  String saved=prefs.getString("key_blob","");
  if(!store.containsAlias(alias)){
   if(!saved.isEmpty())throw new GeneralSecurityException("Lost keystore key");
   KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
   generator.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setKeySize(256)
     .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
   generator.generateKey();
  }
  java.security.Key aes=store.getKey(alias,null);
  Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
  if(!saved.isEmpty()){
   byte[] all=Base64.decode(saved,Base64.NO_WRAP);
   if(all.length!=60)throw new GeneralSecurityException("Bad ciphertext");
   cipher.init(Cipher.DECRYPT_MODE,aes,new GCMParameterSpec(128,all,0,12));return cipher.doFinal(all,12,all.length-12);
  }
  byte[] raw=new byte[32];SecureRandom rng=new SecureRandom();rng.nextBytes(raw);
  // Restrict to a nonzero positive scalar below the P-256 order.
  raw[0]=(byte)((raw[0]&63)|64);
  cipher.init(Cipher.ENCRYPT_MODE,aes);
  byte[] iv=cipher.getIV(), encrypted=cipher.doFinal(raw);byte[] all=new byte[iv.length+encrypted.length];
  System.arraycopy(iv,0,all,0,iv.length);System.arraycopy(encrypted,0,all,iv.length,encrypted.length);
  if(!prefs.edit().putString("key_blob",Base64.encodeToString(all,Base64.NO_WRAP)).commit())throw new GeneralSecurityException("Key storage failed");
  return raw;
 }
 void saveVin(String v){
  if(!v.matches(VIN_RE)){status("Not a 17-character Tesla VIN.");return;}
  endLink();vin=v;prefs.edit().putString("vin",vin).apply();menu.show(1);status("VIN saved. Select Pair read-only key.");
 }
 void manualVin(){
  EditText field=new EditText(this);field.setSingleLine();field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);field.setText(vin);
  new AlertDialog.Builder(this).setTitle("Enter VIN (Bluetooth keyboard)").setView(field).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->saveVin(field.getText().toString().trim().toUpperCase(Locale.ROOT))).show();
 }
 void scanVin(){
  endLink();scanPage=true;cameraBusy=false;
  SurfaceView sv=new SurfaceView(this);
  FrameLayout box=new FrameLayout(this);box.addView(sv,new FrameLayout.LayoutParams(-1,-1));
  android.widget.TextView label=new android.widget.TextView(this);label.setText("VIN QR / barcode • Back to cancel");label.setTextColor(Color.GREEN);label.setTextSize(15);label.setGravity(Gravity.CENTER);label.setBackgroundColor(0xdd000000);
  FrameLayout.LayoutParams labelLp=new FrameLayout.LayoutParams(-1,55,Gravity.BOTTOM);box.addView(label,labelLp);
  sv.getHolder().addCallback(new SurfaceHolder.Callback(){
   public void surfaceCreated(SurfaceHolder holder){if(!scanPage)return;try{
     camera=Camera.open();Camera.Parameters par=camera.getParameters();
     Camera.Size best=null;long bestScore=Long.MAX_VALUE;
     for(Camera.Size s:par.getSupportedPreviewSizes()){long score=Math.abs((long)s.width*s.height-640*480);if(score<bestScore){best=s;bestScore=score;}}
     if(best!=null)par.setPreviewSize(best.width,best.height);
     par.setPreviewFormat(android.graphics.ImageFormat.NV21);
     if(par.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))par.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
     camera.setParameters(par);camera.setDisplayOrientation(90);camera.setPreviewDisplay(holder);
     Camera.Size size=camera.getParameters().getPreviewSize();long[] next={0};camera.setPreviewCallback((bytes,cam)->{
      long now=SystemClock.elapsedRealtime();if(!scanPage||cameraBusy||now<next[0])return;next[0]=now+450;
      if(bytes==null||bytes.length<size.width*size.height)return;
      cameraBusy=true;byte[] y=Arrays.copyOf(bytes,size.width*size.height);
      decodeWorker.submit(()->{String found=decode(y,size.width,size.height);h.post(()->{cameraBusy=false;if(scanPage&&found!=null){closeCam();openHud();saveVin(found);}});});
     });camera.startPreview();
    }catch(Exception e){closeCam();openHud();status("Camera unavailable. Try Enter VIN.");}}
   public void surfaceChanged(SurfaceHolder d,int f,int w,int h){}
   public void surfaceDestroyed(SurfaceHolder d){closeCam();}
  });
  setContentView(box);
 }
 static String decode(byte[] y,int w,int h){
  Map<DecodeHintType,Object> hints=new EnumMap<>(DecodeHintType.class);hints.put(DecodeHintType.POSSIBLE_FORMATS,Arrays.asList(BarcodeFormat.QR_CODE,BarcodeFormat.CODE_39,BarcodeFormat.CODE_128,BarcodeFormat.DATA_MATRIX));hints.put(DecodeHintType.TRY_HARDER,Boolean.TRUE);
  for(int pass=0;pass<2;pass++){
   try{
    String v=new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(new PlanarYUVLuminanceSource(y,w,h,0,0,w,h,false))),hints).getText().trim().toUpperCase(Locale.ROOT);
    if(v.matches(VIN_RE))return v;if(v.matches("VIN[: ]+[A-HJ-NPR-Z0-9]{17}"))return v.substring(v.length()-17);
   }catch(ReaderException|RuntimeException ignored){}
   if(pass==0){byte[] a=new byte[y.length];for(int j=0;j<h;j++)for(int i=0;i<w;i++)a[i*h+(h-1-j)]=y[j*w+i];y=a;int t=w;w=h;h=t;}
  }
  return null;
 }
 void closeCam(){if(camera!=null){try{camera.setPreviewCallback(null);camera.stopPreview();}catch(RuntimeException ignored){}camera.release();camera=null;}}
 @Override protected void onStop(){super.onStop();stopBatteryWatcher();h.removeCallbacks(autoStart);endLink();if(scanPage){closeCam();openHud();}status("Paused. Select Start HUD to reconnect.");}
 @Override protected void onDestroy(){h.removeCallbacks(autoStart);h.removeCallbacks(refresh);decodeWorker.shutdownNow();endLink();closeCam();super.onDestroy();}
 @Override public void onBackPressed(){if(scanPage){closeCam();openHud();return;}if(menu.open){menu.hide();screen.invalidate();return;}super.onBackPressed();}
 void move(int delta){if(menu.move(delta,SystemClock.elapsedRealtime())&&screen!=null)screen.invalidate();}
 static int direction(int k){
  switch(k){case KeyEvent.KEYCODE_DPAD_UP:case KeyEvent.KEYCODE_DPAD_LEFT:case KeyEvent.KEYCODE_PAGE_UP:case KeyEvent.KEYCODE_VOLUME_UP:return -1;
   case KeyEvent.KEYCODE_DPAD_DOWN:case KeyEvent.KEYCODE_DPAD_RIGHT:case KeyEvent.KEYCODE_PAGE_DOWN:case KeyEvent.KEYCODE_VOLUME_DOWN:return 1;default:return 0;}
 }
 @Override public boolean dispatchKeyEvent(KeyEvent e){
  if(scanPage)return super.dispatchKeyEvent(e);
  int k=e.getKeyCode(),d=direction(k);
  if(d!=0){if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0)move(d);return true;}
  if(k==KeyEvent.KEYCODE_DPAD_CENTER||k==KeyEvent.KEYCODE_ENTER||k==KeyEvent.KEYCODE_BUTTON_A||k==KeyEvent.KEYCODE_SPACE){if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0)tap();return true;}
  return super.dispatchKeyEvent(e);
 }
 void tap(){
  if(!menu.tap(SystemClock.elapsedRealtime()))return;
  if(menu.open){begin(menu.selected);return;}
  menu.show(vin.isEmpty()?0:(prefs.contains("key_blob")?2:1));screen.invalidate();
 }
 final class Screen extends View {
  final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  final int green=Color.rgb(97,255,129);
  final String[] entries={"Scan VIN QR","Pair read-only key","Start HUD","Stop HUD","Enter VIN","Close Menu"};
  Screen(){super(Hud.this);setFocusableInTouchMode(true);setBackgroundColor(Color.BLACK);}
  @Override protected void onDraw(Canvas root){
   super.onDraw(root);Canvas c=root;float scale=Math.min(getWidth()/480f,getHeight()/640f);c.save();c.translate((getWidth()-480*scale)/2,(getHeight()-640*scale)/2);c.scale(scale,scale);
   c.translate(0,-15f); // Shift the whole HUD in the 480 × 640 design space.
   long now=SystemClock.elapsedRealtime();boolean live=lastSpeed>0&&now-lastSpeed<2800&&!Float.isNaN(speed);
   boolean batt=lastBattery>0&&now-lastBattery<55000&&!Float.isNaN(battery);
   String s=msg;
   List<String> statusLines=new ArrayList<>(3);
   while(s.length()>35&&statusLines.size()<2){int j=s.lastIndexOf(' ',35);if(j<6)j=35;statusLines.add(s.substring(0,j));s=s.substring(j).trim();}
   if(!s.isEmpty())statusLines.add(s.length()>38?s.substring(0,35)+"…":s);
   // Keep the collapsed Menu fixed. Wrap longer diagnostics upward without overlap.
   float statusY=menu.open?273:527-19*Math.max(0,statusLines.size()-1);
   float readoutShift=menu.open?0:statusY-266;
   txt(c,live?Integer.toString(Math.round(speed)):"—",179,200+readoutShift,72,green,true);
   txt(c,"km/h",179,227+readoutShift,17,green,false);
   txt(c,batt?Math.round(battery)+"%":"—",325,190+readoutShift,35,green,true);
   txt(c,"BATTERY",325,218+readoutShift,15,green,false);
   drawRokidBattery(c,readoutShift);
   for(String line:statusLines){txt(c,line,240,statusY,15,green,false);statusY+=19;}
   if(menu.open){
    for(int j=0;j<entries.length;j++){
     float y=345+j*29;if(j==menu.selected){p.setColor(green);c.drawRoundRect(116,y-20,364,y+6,7,7,p);}
     txt(c,entries[j],240,y,17,j==menu.selected?Color.BLACK:green,j==menu.selected);
    }
    txt(c,vin.isEmpty()?"NO VIN":"VIN •••• "+vin.substring(vin.length()-4),240,519,14,green,false);
   }else{
    p.setColor(green);p.setStrokeWidth(2);p.setStyle(Paint.Style.STROKE);
    c.drawRoundRect(181,537,299,567.4f,7,7,p);
    p.setStyle(Paint.Style.FILL);
    txt(c,"Menu",240,558,18,green,false);
   }
   c.restore();
  }
  void drawRokidBattery(Canvas c,float shift){
   float y=178+shift;
   p.setColor(green);p.setStrokeWidth(1.5f);p.setStyle(Paint.Style.STROKE);
   c.drawRoundRect(380,y,399,y+11,2,2,p);
   p.setStyle(Paint.Style.FILL);
   c.drawRect(400,y+3.5f,402,y+7.5f,p);
   if(rokidBattery>0)c.drawRect(382,y+2,382+15*rokidBattery/100f,y+9,p);
   txt(c,rokidBattery<0?"—":rokidBattery+"%",423,189+shift,15,green,true);
   txt(c,"Rokid",409,218+shift,13,green,false);
  }
  void txt(Canvas c,String s,int x,float y,int size,int color,boolean bold){p.setColor(color);p.setTypeface(bold?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(size);c.drawText(s,x,y,p);}
  @Override public boolean onTouchEvent(MotionEvent e){
   float dx=e.getX()-x0,dy=e.getY()-y0;
   float slop=24*Math.min(getWidth()/480f,getHeight()/640f);
   switch(e.getActionMasked()){
    case MotionEvent.ACTION_DOWN:x0=e.getX();y0=e.getY();touchStarted=true;touchMoved=false;return true;
    case MotionEvent.ACTION_MOVE:touchMoved|=Math.max(Math.abs(dx),Math.abs(dy))>slop;return true;
    case MotionEvent.ACTION_POINTER_DOWN:
    case MotionEvent.ACTION_CANCEL:touchStarted=false;return true;
    case MotionEvent.ACTION_UP:
     if(!touchStarted)return true;
     touchStarted=false;
     if(Math.max(Math.abs(dx),Math.abs(dy))>slop)move((Math.abs(dx)>Math.abs(dy)?dx:dy)>0?-1:1);
     else if(!touchMoved)tap();
     return true;
    default:return true;
   }
  }
  @Override public boolean onGenericMotionEvent(MotionEvent e){
   if(e.getActionMasked()!=MotionEvent.ACTION_SCROLL)return super.onGenericMotionEvent(e);
   float vertical=e.getAxisValue(MotionEvent.AXIS_VSCROLL),horizontal=e.getAxisValue(MotionEvent.AXIS_HSCROLL);
   if(Math.abs(horizontal)>Math.abs(vertical))move(horizontal>0?1:-1);
   else if(vertical!=0)move(vertical<0?1:-1);
   else{float rotary=e.getAxisValue(MotionEvent.AXIS_SCROLL);if(rotary!=0)move(rotary<0?1:-1);}
   return true;
  }
 }
}
