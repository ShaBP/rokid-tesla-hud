# Tesla HUD for Rokid AI Glasses

A standalone, read-only speed and battery display for Rokid AI Glasses (with display). It talks directly to the Tesla over Bluetooth LE. No Android phone, Tesla cloud account, Internet permission, or vehicle controls. This unofficial test app is not affiliated with Tesla or Rokid. The car's display remains primary. Test while parked; a passenger should operate the prototype in any moving test.

## Install and use

- Install the signed APK through Hi Rokid Toolbox. Version 0.1.4 can replace earlier builds in place, preserving the saved VIN and existing vehicle key.
- The HUD auto-connects when opened with a saved VIN and key. Tap **Menu**, slide the temple forward/back one item at a time, and tap to select. **Back** or **Close Menu** closes the panel without disconnecting; **Stop HUD** ends the connection. **Start HUD** retries manually.
- First setup: choose **Scan VIN QR**. On iPhone, the local shortcut **Text** (17-character VIN) → **Generate QR Code** → **Quick Look** makes a scannable QR. Or use **Enter VIN** with a Bluetooth keyboard.
- In an awake, parked car, choose **Pair read-only key**, then tap the authorized key card at the console and approve when prompted. The app requests Tesla's **Vehicle Monitor** role, not Driver or Owner. Choose **Start HUD** after first-time pairing.
- Allow Nearby Devices and Precise Location while using the app if Android requests them for Bluetooth discovery. It never calls location APIs to read coordinates. BLE-0 means no scan results; BLE-1 means scans were seen without names; BLE-2 means names were detected but the VIN-derived Tesla beacon wasn't found.
- Speed clears after 2.8 seconds without a reading. A large active-navigation reply can exceed the car's Bluetooth response limit on some firmware; compare parked operation with the route canceled.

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
