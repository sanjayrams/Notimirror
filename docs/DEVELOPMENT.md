# Development Guide

## Requirements

- Android Studio or a compatible Android SDK installation.
- JDK 17.
- Android SDK Platform 36 and the Android Gradle Plugin dependencies.
- Windows users can use the repository's `gradlew.bat` wrapper; macOS/Linux can use `./gradlew`.

The project uses Kotlin 2.3.20, Android Gradle Plugin 9.0.1, Compose Material 3, Coroutines, and Kotlin Serialization. Version declarations are in `gradle/libs.versions.toml`.

## Build

Build a debug APK from the project root:

```powershell
.\gradlew.bat :app:assembleDebug
```

The Gradle output is:

```text
app/build/outputs/apk/debug/app-debug.apk
```

The final handoff copy in this workspace was named `notimirror.apk` in the user's Downloads folder. The APK is debug-signed and suitable for direct installation, not Play Store publishing.

Run local unit tests when intentionally validating a code change:

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

The current test source covers JSON round-trip serialization for notification, telemetry, and dismiss packets. It does not cover Android framework behavior, HUR, real Bluetooth, or two-phone operation.

## Source layout

```text
app/src/main/kotlin/com/example/notimirror/
  MainActivity.kt                 permission entry and role-based screen switch
  NotiMirrorApp.kt                notification channel setup
  audio/TTSManager.kt             local Android Text-to-Speech wrapper
  bluetooth/BluetoothConstants.kt RFCOMM service name, UUID, delimiter
  bluetooth/BluetoothController.kt secure RFCOMM sockets and JSON framing
  data/BridgeManager.kt           settings, flows, packet handling, whitelist
  model/                          packet, role, and connection data classes
  service/BluetoothBridgeService.kt foreground bridge and battery receiver
  service/NotiMirrorListenerService.kt primary-phone notification listener
  ui/setup/RoleSelectionScreen.kt role selection, permission readiness, pairing
  ui/sender/SenderView.kt         sender status, whitelist, sample transmissions
  ui/cockpit/CockpitHUDView.kt    HUD, HUR handoff, parked-app launcher
  ui/theme/                       Compose colors and typography
app/src/test/kotlin/              local JVM unit tests
```

## Permissions and package visibility

`AndroidManifest.xml` declares Bluetooth permissions for paired RFCOMM use, foreground-service permissions for the connected-device service, notification permission, and the notification-listener service. Android 12 and later require the runtime `BLUETOOTH_CONNECT` grant. The app requests notification permission on Android 13 and later.

Package visibility entries allow the app to detect the HUR packages and query launcher apps for the parked-app picker. The picker filters NotiMirror, HUR, HUR trial, and the Android Auto phone app.

## Connection lifecycle

- Sender calls `BluetoothController.startServer()` and accepts secure RFCOMM clients.
- Receiver calls `connectAsClient(address)` and retries failed connections at three-second intervals.
- Both roles run through `BluetoothBridgeService` as a foreground connected-device service.
- The user's role, target address, and bridge-enabled state are persisted. The service uses these values when Android restarts it with a null intent; `MainActivity` also restores an enabled bridge after Bluetooth permission is available.
- The service's persistent notification opens `MainActivity` when tapped.

## Packet protocol

Each packet is encoded as a single JSON object followed by `\n` (UTF-8). `AppPacket` uses Kotlin Serialization polymorphic serial names:

| Type tag | Payload | Direction/use |
| --- | --- | --- |
| `notif` | `NotificationPacket` | Sender to Receiver notification alert |
| `telemetry` | `TelemetryPacket` | Sender to Receiver battery state |
| `dismiss` | notification ID | Clear a matching active alert |
| `ping` | timestamp | Protocol event supported by the packet model |
| `pong` | timestamp | Response to an incoming ping |

`BluetoothController` uses a JSON decoder configured to ignore unknown keys, encode defaults, and accept lenient JSON. Keep the polymorphic names and field defaults compatible across both installed phones.

## Notification policy

- Sender notifications are read only after the user grants Android Notification Access.
- The Sender whitelist filters ordinary app notifications; an empty whitelist means no ordinary app is selected.
- Notifications marked as calls bypass the whitelist.
- Empty non-call notifications and generic ongoing notifications are ignored.
- The project forwards notification text made available by Android. It does not clone the source app's full notification UI or action buttons.
- NotiMirror does not answer or reject calls.

## Android Auto boundary

NotiMirror launches HUR or the HUR store listing. HUR is a separate application and establishes Android Auto projection. Do not treat Bluetooth RFCOMM connection status as Android Auto connection status. Do not add Android Auto overlays or unapproved video playback behavior to NotiMirror.

## Release checklist

Before producing a new user-installable handoff:

1. Review changes and update this documentation if behavior changed.
2. Run the requested code/build checks for that iteration.
3. Build the APK only at the agreed final packaging step.
4. Copy the artifact to the requested distribution location and name it clearly.
5. Provide two-phone setup steps and state whether physical-device validation was performed.

No physical Android Auto/HUR or two-phone Bluetooth validation is implied by a successful Gradle build.
