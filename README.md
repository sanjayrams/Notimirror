# NotiMirror & Motorcycle Cockpit

A two-phone Android cockpit prototype. NotiMirror forwards selected notification alerts from a primary phone to a mounted phone over Bluetooth RFCOMM. The mounted phone can separately run an Android Auto head-unit receiver such as Headunit Reloaded (HUR).

## Features
- **High-Contrast Cockpit HUD (Jetpack Compose)**: Sunlight-readable OLED pure black with neon racing accents.
- **Snappy 120fps Animations**: Spring-based alert card transitions, pulsating call strobe alerts, and auto-dismiss countdown.
- **Bluetooth RFCOMM alert link**: Direct connection between already-paired phones with automatic reconnect.
- **Phone Telemetry**: Displays pocket phone battery percentage and charging state live on handlebars.
- **Separate Android Auto handoff**: Opens HUR on the mounted phone; Android Auto projection must be connected separately from the primary phone.
- **Parked app launcher**: Opens apps installed on the mounted phone after an explicit parked-use confirmation. This leaves the Android Auto display.
- **Optional local TTS**: Voice alerts play from the mounted phone and are off by default. Pair the mounted phone to an audio device separately if you want its TTS there.

## Two-phone setup

1. Pair the primary and mounted phones in Android Bluetooth Settings. Keep the watch and helmet headset paired to the primary phone.
2. Open NotiMirror on the primary phone, choose **Main Pocket Phone**, and continue. Grant Notification Access from the Sender screen and select the apps to mirror. Incoming-call alerts are forwarded even if their app is not selected in the whitelist.
3. Open NotiMirror on the mounted phone, choose **Bike Cockpit Display**, select the paired primary phone, and continue. Allow Bluetooth access and turn Bluetooth on if Android asks.
4. When the NotiMirror link connects, choose **Open Android Auto** to open HUR. Connect Android Auto from the primary phone using HUR's own wired or wireless setup. The NotiMirror Bluetooth link transports alerts; it does not carry Android Auto projection.
5. Android Auto fills the mounted phone's display while HUR is active. NotiMirror's foreground service keeps the alert link running. Return to NotiMirror to see its custom HUD.
6. Use the apps button on the cockpit HUD to launch an app installed on the mounted phone. Confirm only when fully stopped; this leaves Android Auto. Use Android's app switcher to return.

## Device test checklist

- Confirm the primary phone keeps its watch and helmet headset connected while NotiMirror and Android Auto are connected to the mounted phone.
- Confirm selected notifications and an incoming-call alert reach the mounted phone over NotiMirror.
- Confirm Android Auto shows navigation, supported notifications, and call controls through HUR.
- Confirm call audio routes to the headset connected to the primary phone.
- Put HUR in the foreground and verify NotiMirror's Bluetooth service stays connected; return to NotiMirror and verify the HUD is still usable.
- Confirm the parked-app picker opens an installed app and that returning through the app switcher works.

Android Auto's display, notification, and call behavior depends on Android Auto, HUR, and the two phone models. The parked app launcher opens native apps outside Android Auto; it does not add video apps to Android Auto.

## Documentation

- [User manual](docs/USER_MANUAL.md): installation, two-phone setup, daily operation, and troubleshooting.
- [Project overview](docs/PROJECT_OVERVIEW.md): architecture, components, data flow, and current limitations.
- [Development guide](docs/DEVELOPMENT.md): project layout, build commands, protocol notes, and maintenance guidance.

## Project Structure
- `com.example.notimirror.MainActivity`: Entry point with role-based animated screen switcher.
- `com.example.notimirror.ui.cockpit.CockpitHUDView`: Motorcycle dashboard HUD.
- `com.example.notimirror.ui.sender.SenderView`: Pocket transmitter controls & app whitelist selector.
- `com.example.notimirror.ui.setup.RoleSelectionScreen`: Initial phone role selector and Bluetooth pairing manager.
- `com.example.notimirror.service.NotiMirrorListenerService`: Intercepts system notifications.
- `com.example.notimirror.service.BluetoothBridgeService`: Foreground persistent Bluetooth bridge.
- `com.example.notimirror.audio.TTSManager`: Local Android text-to-speech for the mounted phone.
- `com.example.notimirror.bluetooth.BluetoothController`: Secure RFCOMM connection and newline-delimited JSON packet framing.

