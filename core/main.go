package main

import (
 "bufio"
 "context"
 "crypto/ecdh"
 "encoding/hex"
 "errors"
 "fmt"
 "math"
 "os"
 "regexp"
 "strings"
 "sync"
 "time"

 "github.com/teslamotors/vehicle-command/pkg/connector"
 "github.com/teslamotors/vehicle-command/pkg/protocol"
 "github.com/teslamotors/vehicle-command/pkg/protocol/protobuf/keys"
 u "github.com/teslamotors/vehicle-command/pkg/protocol/protobuf/universalmessage"
 "github.com/teslamotors/vehicle-command/pkg/protocol/protobuf/vcsec"
 "github.com/teslamotors/vehicle-command/pkg/protocol/protobuf/carserver"
 "github.com/teslamotors/vehicle-command/pkg/vehicle"
)
type pipe struct{
 vin string
 rx chan []byte
 ack chan bool
 mu sync.Mutex
}
var outMu sync.Mutex
func output(f string,a ...any){outMu.Lock();defer outMu.Unlock();fmt.Printf(f+"\n",a...)}
func (c *pipe) VIN() string{return c.vin}
func (c *pipe) Receive() <-chan []byte{return c.rx}
func (c *pipe) Close(){}
func (c *pipe) PreferredAuthMethod() connector.AuthMethod{return connector.AuthMethodGCM}
func (c *pipe) RetryInterval()time.Duration{return time.Second}
func (c *pipe) AllowedLatency()time.Duration{return 4*time.Second}
func (c *pipe) Send(ctx context.Context,p []byte)error{
 c.mu.Lock();defer c.mu.Unlock()
 if ctx.Err()!=nil{return ctx.Err()}
 output("TX %x",p)
 // Always drain this write acknowledgment before allowing another write. A
 // failed pipe is terminal: do not let a late acknowledgment affect a later write.
 select{
 case ok:=<-c.ack: if ok{return ctx.Err()};return errors.New("BLE write failed")
 case <-time.After(8*time.Second): os.Exit(5);return errors.New("BLE transport stalled")
 }
}
func speed(v *carserver.DriveState)(float64,bool){
 if v==nil{return 0,false}
 m:=float64(v.GetSpeedFloat())
 if v.OptionalSpeedFloat==nil { if v.OptionalSpeed==nil{return 0,false};m=float64(v.GetSpeed()) }
 return m*1.609344,!math.IsNaN(m)&&!math.IsInf(m,0)&&m>=0&&m<300
}
func battery(v *carserver.ChargeState)(int32,bool){
 if v==nil{return 0,false}
 var pct int32
 if v.OptionalBatteryLevel!=nil {pct=v.GetBatteryLevel()} else if v.OptionalUsableBatteryLevel!=nil {pct=v.GetUsableBatteryLevel()} else {return 0,false}
 return pct,pct>=0&&pct<=100
}
func status(e error)string {
 s:=strings.ToLower(e.Error())
 switch {case strings.Contains(s,"mtu"):return "DRIVE_RESPONSE_TOO_LARGE"
 case strings.Contains(s,"not on whitelist")||strings.Contains(s,"not paired")||strings.Contains(s,"unknown key")||strings.Contains(s,"not_whitelisted"):return "KEY_NOT_PAIRED"
 case strings.Contains(s,"deadline"):return "VEHICLE_TIMEOUT"
 case strings.Contains(s,"ble write"):return "BLE_WRITE_FAILED"
 case strings.Contains(s,"permission")||strings.Contains(s,"privilege"):return "READ_NOT_PERMITTED"
 default:return "VEHICLE_RESPONSE_ERROR"}
}
func main(){
 if len(os.Args)==2&&os.Args[1]=="selftest"{output("TESLA_ROKID_CORE_OK");return}
 if len(os.Args)!=2||(os.Args[1]!="poll"&&os.Args[1]!="pair"){return}
 scan:=bufio.NewScanner(os.Stdin);scan.Buffer(make([]byte,4096),131072)
 if !scan.Scan(){return};vin:=scan.Text()
 if !regexp.MustCompile("^[A-HJ-NPR-Z0-9]{17}$").MatchString(vin)||!scan.Scan(){output("STATE INVALID_SETUP");return}
 b,e:=hex.DecodeString(scan.Text());if e!=nil {output("STATE INVALID_SETUP");return}
 p,e:=ecdh.P256().NewPrivateKey(b);if e!=nil {output("STATE INVALID_SETUP");return}
 k:=protocol.UnmarshalECDHPrivateKey(b);for i:=range b {b[i]=0};if k==nil{return}
 c:=&pipe{vin:vin,rx:make(chan []byte,8),ack:make(chan bool,1)}
 go func(){for scan.Scan(){s:=scan.Text();switch {
 case s=="OK":select{case c.ack<-true:default:}
 case s=="FAIL":select{case c.ack<-false:default:}
 case strings.HasPrefix(s,"RX "):if r,e:=hex.DecodeString(s[3:]);e==nil&&len(r)>0{select{case c.rx<-r:default:}}
 }};os.Exit(0)}()
 v,e:=vehicle.NewVehicle(c,k,nil);if e!=nil{output("STATE CORE_SETUP_FAILED");return}
 if os.Args[1]=="pair"{
  ctx,cancel:=context.WithTimeout(context.Background(),9*time.Second)
  e=v.SendAddKeyRequestWithRole(ctx,p.PublicKey(),keys.Role_ROLE_VEHICLE_MONITOR,vcsec.KeyFormFactor_KEY_FORM_FACTOR_ANDROID_DEVICE);cancel()
  if e!=nil{output("STATE %s",status(e))}else{output("STATE PAIR_REQUEST_SENT")};return
 }
 if e=v.Connect(context.Background());e!=nil{output("STATE %s",status(e));return};defer v.Disconnect()
 output("STATE HANDSHAKE")
 ctx,cancel:=context.WithTimeout(context.Background(),14*time.Second)
 e=v.StartSession(ctx,[]u.Domain{u.Domain_DOMAIN_INFOTAINMENT});cancel()
 if e!=nil{output("STATE SESSION_%s",status(e));return}
 output("STATE LINK_READY")
 nextBattery:=time.Time{}
 for {
  if time.Now().After(nextBattery){
   ctx,cancel=context.WithTimeout(context.Background(),2300*time.Millisecond)
   d,e:=v.GetState(ctx,vehicle.StateCategoryCharge);cancel()
   if e==nil&&d!=nil{if x,ok:=battery(d.GetChargeState());ok{output("BATTERY %d",x);nextBattery=time.Now().Add(18*time.Second)}}
   if nextBattery.Before(time.Now()){nextBattery=time.Now().Add(8*time.Second);if e!=nil{output("CHARGEERR %s",status(e))}}
  }
  ctx,cancel=context.WithTimeout(context.Background(),2200*time.Millisecond)
  d,e:=v.GetState(ctx,vehicle.StateCategoryDrive);cancel()
  if e!=nil {output("DRIVEERR %s",status(e))} else if d!=nil {if x,ok:=speed(d.GetDriveState());ok{output("SPEED %.2f",x)}else{output("DRIVEERR SPEED_NOT_PRESENT")}}
  time.Sleep(450*time.Millisecond)
 }
}
