# Tesla HUD for Rokid AI Glasses

A standalone, read-only speed and battery display for Rokid AI Glasses (with display). It talks directly to the Tesla over Bluetooth LE. No Android phone, Tesla cloud account, Internet permission, or vehicle controls. This unofficial test app is not affiliated with Tesla or Rokid. The car's display remains primary. Test while parked; a passenger should operate the prototype in any moving test.

**Free download:** [Latest signed APK for Rokid AI Glasses](https://github.com/ShaBP/rokid-tesla-hud/releases/latest) · [All releases](https://github.com/ShaBP/rokid-tesla-hud/releases)

<img src="docs/tesla-hud-rokid.jpg" width="360" alt="Tesla HUD in use: 34 km/h, 96% battery, Live read only status, and the outlined Menu button">

*Live speed and battery on the glasses over Bluetooth.*

## First-time setup

You need display-equipped **Rokid AI Glasses**, your Tesla's 17-character VIN, and an authorized physical Tesla key card. The VIN is on the Tesla touchscreen under **Controls → Software**. Keep the VIN QR private.

1. Download the APK above and sideload it through **Hi Rokid Toolbox**. On the glasses, open **Tesla HUD** using the Tesla **T** icon. An Android phone isn't required.
2. Tap **Menu → Scan VIN QR**. To make the QR on an iPhone, create a local shortcut with **Text** (paste the 17-character VIN only) → **Generate QR Code** → **Quick Look**. Run it and hold the QR in front of the glasses camera. Alternatively, use **Menu → Enter VIN** with a Bluetooth keyboard.
3. Sit inside the **parked, awake** Tesla. Enable Bluetooth on the glasses. If Android asks, grant **Nearby Devices** and **Precise Location** while using the app so it can discover the car; the app never reads your coordinates. If scanning sees nothing, check that Location is enabled on the glasses.
4. Select **Pair read-only key** inside Tesla HUD, not in the car's ordinary Bluetooth audio menu. When the glasses ask, tap the authorized Tesla key card on the car's NFC reader and approve the key on the Tesla touchscreen. The requested role is **Vehicle Monitor**: it can read vehicle data but cannot control the car.
5. Tap **Start HUD**. While parked, expect 0 km/h and a battery percentage matching the Tesla. On later launches the glasses try to reconnect automatically; no need to pair again. When updating the APK, install over the old version to retain your settings and pairing.

Slide the temple to highlight a menu item and tap to activate it. **Back** closes the menu without disconnecting; **Stop HUD** ends the session. Speed blanks after 2.8 seconds without fresh data. Do not rely on the HUD as your speedometer or operate it while driving. To remove the app's key, use the Tesla's Locks screen; leave your regular keys in place.

**Troubleshooting:** BLE-0 means the glasses received no scan results; BLE-1 means scans were seen without names; BLE-2 means Bluetooth names were detected but no matching Tesla beacon was found. Check that the car is awake and the VIN was entered correctly. If navigation triggers an oversized DriveState reply, test with the route canceled while parked. Tested on one Model 3; support varies with vehicle and firmware.

## Architecture and privacy

- Java Android HUD, VIN QR scanner, Android Keystore, and BLE GATT transport in `src/`; host tests in `tests/`.
- Go arm64 process in `core/` uses Tesla's [Vehicle Command SDK](https://github.com/teslamotors/vehicle-command) at commit `c5bdbc35ed54bd62d68b0db997c189b6fdffbf2f`. Process transport is local to the app. It only enrolls the explicit read-only role and fetches Drive/Charge state. APK packages the PIE executable under `lib/arm64-v8a` so Android extracts it.
- VIN is app-private, with only its last four characters shown in the expanded menu. The vehicle enrollment key is generated on the glasses and stored encrypted by Android Keystore. No camera images, trip history, or navigation fields are retained. Signing material and binaries are deliberately excluded from this repo.
- Tesla's [BLE protocol and key roles](https://github.com/teslamotors/vehicle-command/blob/main/pkg/protocol/protocol.md) and [vehicle data schema](https://github.com/teslamotors/vehicle-command/blob/main/pkg/protocol/protobuf/vehicle.proto) describe additional categories. They are not implemented here; confirm fields per vehicle/firmware before adding them.

## Build and test

Use Linux, JDK 21, Go 1.24.11, Android API 35 and Android Build Tools 35.x, Eclipse ECJ, and the ZXing Core 3.5.3 JAR. Arrange dependencies as follows:

- `deps/go/bin/go`: Go toolchain; `deps/zxing.jar`: ZXing Core JAR.
- `deps/vehicle-command`: checkout Tesla's SDK at the pinned commit above, for the local replacement in `core/go.mod`.
- Set `TESLA_HUD_TOOLROOT` to a directory holding `sdk/android-35/android.jar`, executable Build Tools (`aapt`, `aapt2`, `d8`, `zipalign`, `apksigner`) in `sdk/android-15/`, and Eclipse `deps/ecj.jar`. Copy or link the complete Build Tools directory so companion JARs are present. The default points to the adjacent development toolchain.
- Run `bash build-apk.sh`. The script checks Go protocol logic, BLE framing, exact Tesla beacon matching, gesture/focus behavior, APK alignment and signatures. It creates a new test key only when no signing key exists. For an in-place upgrade, use the original `private/key.p12` and `private/pass` locally; never commit them. A new key cannot update an installed copy.
- On-device regression: install over 0.1.1; launch while parked; check automatic speed/battery; verify the menu starts collapsed, both slide directions move one item, tap selects once, and Back closes the menu without disconnecting.

Physical 0.1.1 test confirmed pairing, speed, and battery. Host checks cover 0.1.2; the updated menu, icon and auto-connect still need a glasses test.

In 0.1.3 the collapsed overlay sits lower, with a 20% shorter outlined Menu button and the status immediately above it. Expanded menu layout and Bluetooth behavior are unchanged.

In 0.1.4 all HUD elements move 15 pixels upward in the 480 × 640 design space; dimensions and relative spacing are unchanged.

In the 0.1.5 test build, the small “Rokid” battery icon and percentage at the far right show the glasses’ own charge independently of the Tesla. A dash means the glasses did not report a battery level.
