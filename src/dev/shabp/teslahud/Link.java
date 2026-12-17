package dev.shabp.teslahud;

import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Context;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

final class Link {
  interface Sink { void data(Link source,String line); }
  static UUID SERVICE=uuid("211"), WRITE=uuid("212"), READ=uuid("213");
  static UUID CCC=UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
  static UUID uuid(String s){return UUID.fromString("00000"+s+"-b2d1-43f0-9b88-960cebf8b91e");}
  final Context ctx;
  final String vin, mode;
  final Sink sink;
  final Handler main=new Handler(Looper.getMainLooper());
  final BlockingQueue<Boolean> writeResult=new ArrayBlockingQueue<>(1);
  final FrameDecoder decoder=new FrameDecoder();
  volatile boolean stopped, ready;
  volatile BluetoothGatt gatt;
  volatile BluetoothGattCharacteristic tx;
  volatile int mtu=23;
  volatile Process process;
  BufferedWriter input;
  ScanCallback scanCb;
  BluetoothLeScanner scanner;
  final byte[] secret;
  int scanResults, namedResults;
  final Runnable scanTimeout=this::reportScanTimeout;
  void reportScanTimeout(){
    boolean locationOff=false;
    try{
      LocationManager lm=ctx.getSystemService(LocationManager.class);
      if(Build.VERSION.SDK_INT>=28&&lm!=null)locationOff=!lm.isLocationEnabled();
    }catch(RuntimeException ignored){}
    if(scanResults==0)fail(locationOff?"BLE-0: No signals. Turn on Location on the glasses and retry.":"BLE-0: No Bluetooth LE signals received.");
    else if(namedResults==0)fail("BLE-1: Signals seen, but no names received.");
    else fail("BLE-2: Bluetooth names seen, but your Tesla beacon was not found.");
  }
  final Runnable setupTimeout=()->fail("Bluetooth setup timed out. Retry while parked.");
  Link(Context c,String v,String m,byte[] s,Sink k){ctx=c;vin=v;mode=m;secret=s; sink=k;}
  void show(String s){if(!stopped)sink.data(this,s);}
  void fail(String s){if(stopped)return;show("FAIL "+s);stop();}
  static String beacon(String vin) throws Exception{
    byte[] hash=MessageDigest.getInstance("SHA-1").digest(vin.getBytes(StandardCharsets.US_ASCII));
    return "S"+hex(Arrays.copyOf(hash,8))+"C";
  }
  static String hex(byte[] v){char[] a="0123456789abcdef".toCharArray(), o=new char[v.length*2];for(int i=0;i<v.length;i++){o[2*i]=a[(v[i]&255)>>4];o[2*i+1]=a[v[i]&15];}return new String(o);}
  static byte[] unhex(String s){if(s.length()==0||s.length()%2!=0||s.length()>4096)throw new IllegalArgumentException();byte[] v=new byte[s.length()/2];for(int i=0;i<v.length;i++){int a=Character.digit(s.charAt(i*2),16),b=Character.digit(s.charAt(i*2+1),16);if(a<0||b<0)throw new IllegalArgumentException();v[i]=(byte)(16*a+b);}return v;}
  void start(){
    try{
      BluetoothManager bm=(BluetoothManager)ctx.getSystemService(Context.BLUETOOTH_SERVICE);
      BluetoothAdapter a=bm==null?null:bm.getAdapter();
      if(a==null||!a.isEnabled()){fail("Enable Bluetooth on the glasses.");return;}
      scanner=a.getBluetoothLeScanner();if(scanner==null){fail("BLE scanner unavailable.");return;}
      String name=beacon(vin);
      scanCb=new ScanCallback(){
        @Override public void onScanResult(int type,ScanResult r){
          main.post(()->{if(stopped||scanCb!=this||gatt!=null)return;
            scanResults++;
            ScanRecord rec=r.getScanRecord();
            if(rec==null)return;
            String advertised=rec.getDeviceName();
            byte[] raw=rec.getBytes();
            if(BeaconRecord.hasName(advertised,raw))namedResults++;
            if(!r.isConnectable()||!BeaconRecord.matches(name,advertised,raw))return;
            stopScan();
            try{
              show("TEXT Tesla found. Connecting…");
              gatt=r.getDevice().connectGatt(ctx,false,callback,BluetoothDevice.TRANSPORT_LE);
              if(gatt==null){fail("Could not open Tesla Bluetooth.");return;}
              main.postDelayed(setupTimeout,15000);
            }catch(RuntimeException e){fail("Bluetooth connection unavailable.");}
          });
        }
        @Override public void onScanFailed(int code){main.post(()->fail("BLE scan failed ("+code+")."));}
      };
      show("TEXT Looking for Tesla (up to 45 sec)…");
      scanner.startScan(Collections.emptyList(),new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),scanCb);
      main.postDelayed(scanTimeout,45000);
    }catch(Exception e){fail("Bluetooth unavailable. Check permissions.");}
  }
  void stopScan(){
    main.removeCallbacks(scanTimeout);
    ScanCallback cb=scanCb;scanCb=null;
    try{if(scanner!=null&&cb!=null)scanner.stopScan(cb);}catch(RuntimeException ignored){}
  }
  void stop(){
    if(stopped)return;stopped=true;ready=false;stopScan();main.removeCallbacks(setupTimeout);
    writeResult.offer(false);
    BluetoothGatt g=gatt;gatt=null;
    if(g!=null){try{g.disconnect();}catch(RuntimeException ignored){}finally{g.close();}}
    Process p=process; if(p!=null)p.destroy();
  }
  final BluetoothGattCallback callback=new BluetoothGattCallback(){
    @Override public void onConnectionStateChange(BluetoothGatt g,int status,int state){main.post(()->{
      if(stopped)return;
      if(status!=BluetoothGatt.GATT_SUCCESS||state==BluetoothProfile.STATE_DISCONNECTED){fail("Tesla Bluetooth disconnected ("+status+").");return;}
      if(state==BluetoothProfile.STATE_CONNECTED){
        try{if(!g.requestMtu(247))discover(g);}
        catch(RuntimeException e){fail("Could not start BLE discovery.");}
      }
    });}
    @Override public void onMtuChanged(BluetoothGatt g,int value,int status){main.post(()->{if(!stopped){if(status==0)mtu=value;discover(g);}});}
    @Override public void onServicesDiscovered(BluetoothGatt g,int status){main.post(()->{
      if(stopped)return;
      BluetoothGattService s=g.getService(SERVICE);
      tx=s==null?null:s.getCharacteristic(WRITE);
      BluetoothGattCharacteristic rx=s==null?null:s.getCharacteristic(READ);
      BluetoothGattDescriptor desc=rx==null?null:rx.getDescriptor(CCC);
      if(status!=0||tx==null||rx==null||desc==null){fail("Tesla data service not available.");return;}
      try{
        if(!g.setCharacteristicNotification(rx,true)){fail("Cannot receive Tesla telemetry.");return;}
        byte[] value=(rx.getProperties()&BluetoothGattCharacteristic.PROPERTY_NOTIFY)!=0?BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE:BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
        desc.setValue(value); if(!g.writeDescriptor(desc))fail("Cannot subscribe to Tesla telemetry.");
      }catch(RuntimeException e){fail("BLE subscription failed.");}
    });}
    @Override public void onDescriptorWrite(BluetoothGatt g,BluetoothGattDescriptor desc,int status){main.post(()->{
      if(stopped||ready||!CCC.equals(desc.getUuid()))return;
      if(status!=0){fail("Tesla telemetry subscription rejected.");return;}
      main.removeCallbacks(setupTimeout); ready=true;
      new Thread(Link.this::engine,"Tesla protocol").start();
    });}
    @Override public void onCharacteristicWrite(BluetoothGatt g,BluetoothGattCharacteristic c,int status){
      if(!stopped&&WRITE.equals(c.getUuid()))writeResult.offer(status==0);
    }
    @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c){if(READ.equals(c.getUuid())&&c.getValue()!=null)ingest(c.getValue().clone());}
    @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] value){if(READ.equals(c.getUuid()))ingest(value.clone());}
  };
  void discover(BluetoothGatt g){try{if(!g.discoverServices())fail("Could not find Tesla BLE services.");}catch(RuntimeException e){fail("BLE service discovery failed.");}}
  void ingest(byte[] data){
    if(!ready||stopped)return;
    // Keep the binder callback lightweight and preserve notification order.
    main.post(()->{
      if(stopped)return;
      for(byte[] d:decoder.accept(data,SystemClock.elapsedRealtime())) {
        try{toCore("RX "+hex(d));}catch(IOException e){fail("Telemetry connection closed.");return;}
      }
    });
  }
  synchronized void toCore(String line)throws IOException{if(input!=null){input.write(line);input.newLine();input.flush();}}
  boolean send(byte[] msg) throws InterruptedException {
    byte[] framed=new byte[msg.length+2];framed[0]=(byte)(msg.length>>>8);framed[1]=(byte)msg.length;System.arraycopy(msg,0,framed,2,msg.length);
    int part=Math.max(20,Math.min(244,mtu-3));
    for(int k=0;k<framed.length;k+=part){
      if(stopped||gatt==null||tx==null)return false;
      BluetoothGatt g=gatt;writeResult.clear();
      byte[] block=Arrays.copyOfRange(framed,k,Math.min(framed.length,k+part));
      try{
        tx.setValue(block);tx.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
        if(!g.writeCharacteristic(tx))return false;
      }catch(RuntimeException e){return false;}
      if(!Boolean.TRUE.equals(writeResult.poll(1500,TimeUnit.MILLISECONDS)))return false;
    }
    return true;
  }
  void engine(){
    boolean lastWasStatus=false;
    try{
      File exe=new File(ctx.getApplicationInfo().nativeLibraryDir,"libteslahud.so");
      Process p=new ProcessBuilder(exe.getAbsolutePath(),mode).start();
      process=p;if(stopped){p.destroy();return;}
      new Thread(()->{try(InputStream s=p.getErrorStream()){byte[] b=new byte[512];while(s.read(b)>=0){}}catch(IOException ignored){}},"Tesla core stderr").start();
      synchronized(this){input=new BufferedWriter(new OutputStreamWriter(p.getOutputStream(),StandardCharsets.US_ASCII));toCore(vin);toCore(hex(secret));}
      try(BufferedReader r=new BufferedReader(new InputStreamReader(p.getInputStream(),StandardCharsets.US_ASCII))){
        String line;
        while(!stopped&&(line=r.readLine())!=null){
          if(line.startsWith("TX ")){boolean ok=send(unhex(line.substring(3)));toCore(ok?"OK":"FAIL");if(!ok){main.post(()->fail("Bluetooth write failed. Reconnect while parked."));return;}}
          else{lastWasStatus=line.startsWith("STATE ");show(line);}
        }
      }
      final boolean known=lastWasStatus;
      main.post(()->{if(!stopped){if(!known&&!"pair".equals(mode))fail("Read-only telemetry session ended.");else stop();}});
    }catch(Exception e){main.post(()->fail("Could not start or communicate with telemetry engine."));}
    finally{Arrays.fill(secret,(byte)0);}
  }
}
