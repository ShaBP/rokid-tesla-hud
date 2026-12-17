package main
import (
 "testing"
 "math"
 "context"
 "crypto/ecdh"
 "crypto/rand"
 "time"
 "github.com/teslamotors/vehicle-command/pkg/connector"
 "github.com/teslamotors/vehicle-command/pkg/protocol"
 "github.com/teslamotors/vehicle-command/pkg/protocol/protobuf/carserver"
 "github.com/teslamotors/vehicle-command/pkg/protocol/protobuf/keys"
 "github.com/teslamotors/vehicle-command/pkg/protocol/protobuf/vcsec"
 "github.com/teslamotors/vehicle-command/pkg/vehicle"
 "google.golang.org/protobuf/proto"
)
func TestTelemetry(t *testing.T){
 if _,ok:=speed(&carserver.DriveState{});ok{t.Fatal("missing speed displayed")}
 if n,ok:=speed(&carserver.DriveState{OptionalSpeed:&carserver.DriveState_Speed{Speed:0}});!ok||n!=0{t.Fatalf("valid stationary speed lost %v",n)}
 if n,ok:=speed(&carserver.DriveState{OptionalSpeedFloat:&carserver.DriveState_SpeedFloat{SpeedFloat:62.1371}});!ok||math.Abs(n-100)>.001{t.Fatalf("conversion %v",n)}
 if _,ok:=battery(nil);ok{t.Fatal("missing battery displayed")}
 if n,ok:=battery(&carserver.ChargeState{OptionalBatteryLevel:&carserver.ChargeState_BatteryLevel{BatteryLevel:61}});!ok||n!=61{t.Fatal("battery parse")}
}
type stub struct{ p []byte }
func (s *stub) VIN()string{return "5YJ3E1EA7KF000001"}
func(s *stub) Receive()<-chan []byte{return nil}
func(s *stub) Send(_ context.Context,b []byte)error{s.p=b;return nil}
func(s *stub) Close(){}
func(s *stub) PreferredAuthMethod()connector.AuthMethod{return connector.AuthMethodGCM}
func(s *stub) RetryInterval()time.Duration{return time.Second}
func(s *stub) AllowedLatency()time.Duration{return time.Second}
func TestEnrollmentIsReadOnly(t *testing.T){
 s:=&stub{};k,e:=ecdh.P256().GenerateKey(rand.Reader);if e!=nil{t.Fatal(e)}
 v,e:=vehicle.NewVehicle(s,protocol.UnmarshalECDHPrivateKey(k.Bytes()),nil);if e!=nil{t.Fatal(e)}
 e=v.SendAddKeyRequestWithRole(context.Background(),k.PublicKey(),keys.Role_ROLE_VEHICLE_MONITOR,vcsec.KeyFormFactor_KEY_FORM_FACTOR_ANDROID_DEVICE);if e!=nil{t.Fatal(e)}
 var outer vcsec.ToVCSECMessage;if e=proto.Unmarshal(s.p,&outer);e!=nil{t.Fatal(e)}
 sig:=outer.GetSignedMessage()
 if sig.GetSignatureType()!=vcsec.SignatureType_SIGNATURE_TYPE_PRESENT_KEY{t.Fatal("physical authorization missing")}
 var u vcsec.UnsignedMessage;if e=proto.Unmarshal(sig.GetProtobufMessageAsBytes(),&u);e!=nil{t.Fatal(e)}
 if u.GetWhitelistOperation().GetAddKeyToWhitelistAndAddPermissions().GetKeyRole()!=keys.Role_ROLE_VEHICLE_MONITOR{t.Fatal("not read-only")}
}
