module teslahud

go 1.24

require (
	github.com/teslamotors/vehicle-command v0.0.0
	google.golang.org/protobuf v1.34.2
)

require (
	github.com/cronokirby/saferith v0.33.0 // indirect
	github.com/golang-jwt/jwt/v5 v5.2.2 // indirect
)

replace github.com/teslamotors/vehicle-command => ../deps/vehicle-command
