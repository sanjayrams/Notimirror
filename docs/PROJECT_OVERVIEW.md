# NotiMirror Project Overview

## Purpose

NotiMirror is an Android two-phone motorcycle cockpit prototype. The primary phone stays with the rider and remains paired to the rider's watch and helmet headset. The mounted phone receives selected notification alerts from the primary over a Bluetooth RFCOMM link and can separately run an Android Auto head-unit receiver such as Headunit Reloaded (HUR).

The target arrangement is:

```mermaid
flowchart LR
    P[Primary phone]
    M[Mounted phone]
    W[Watch]
    H[Helmet headset]
    AA[Android Auto on primary]
    HUR[HUR on mounted phone]

    P -->|Bluetooth RFCOMM: alerts and telemetry| M
    P --- W
    P --- H
    AA -->|USB or wireless projection| HUR
```

The RFCOMM link and Android Auto projection are independent connections. NotiMirror does not implement the Android Auto receiver protocol.

## Runtime components

| Component | Responsibility |
| --- | --- |
| `MainActivity` | Requests runtime permissions, restores a saved bridge when allowed, and switches between role setup, sender, and cockpit screens. |
| `RoleSelectionScreen` | Selects Sender or Receiver, requests Bluetooth readiness, and selects an already-paired primary phone on the mounted phone. |
| `SenderView` | Shows the primary phone's bridge state, notification access, app whitelist, and sample transmission controls. |
| `CockpitHUDView` | Shows received alerts, battery telemetry, recent alerts, local TTS controls, Android Auto/HUR handoff, and the parked-app picker. |
| `NotiMirrorListenerService` | Reads posted notifications on the primary phone when Notification Access is granted and the app is in Sender mode. |
| `BluetoothBridgeService` | Runs as a connected-device foreground service, owns sender/receiver startup, posts persistent status, and samples battery state on the primary. |
| `BluetoothController` | Opens secure RFCOMM server/client sockets, reads and writes newline-delimited JSON packets, and reconnects after link loss. |
| `BridgeManager` | Stores user settings, applies the notification whitelist, exposes app state as Kotlin Flows, and handles packet events. |
| `TTSManager` | Reads alert text using Android Text-to-Speech on the mounted phone when the user enables local voice alerts. |

## Data flow

1. The primary phone's notification listener reads title, text, source app, timestamp, and call classification from Android notifications.
2. `BridgeManager` filters ordinary notifications by the app whitelist. Incoming call alerts bypass the whitelist.
3. The sender serializes an `AppPacket` as UTF-8 JSON and terminates it with a newline.
4. The mounted phone decodes the event, updates its active alert/recent-alert state, and updates battery state when telemetry arrives.
5. Dismiss events clear the matching active alert. The cockpit UI may also dismiss the local alert when its timer expires.

The transport uses an Android secure RFCOMM service with service name `NotiMirrorBikeBridge` and UUID `e0cbf06c-cd8b-4647-bb8a-263b43f0f974`. The protocol uses JSON polymorphic tags `notif`, `telemetry`, `dismiss`, `ping`, and `pong`, with a newline delimiter.

## Persisted settings

`BridgeManager` uses the `notimirror_prefs` SharedPreferences file to persist:

- selected device role;
- mounted-phone target Bluetooth address;
- whether the foreground bridge should be restored;
- notification whitelist;
- local TTS preference.

## Android Auto and call behavior

- The cockpit's Android Auto control opens HUR (full or trial) if installed, otherwise its Play Store listing.
- The primary phone still has to connect to HUR using HUR's own USB or wireless setup.
- Android Auto occupies the mounted display while active. NotiMirror stays in its foreground service; its custom HUD is available after returning to NotiMirror.
- Android Auto or the primary phone handles call controls. NotiMirror shows a call alert only; it does not answer or decline calls.
- Call audio routing is managed by Android Auto/Android and the primary phone's connected audio devices. It must be checked on the target phones and headset.

## Parked-app launcher

The cockpit's **APPS • PARKED** control asks the user to confirm they are fully stopped, then lists launchable apps installed on the mounted phone. Selecting one opens it as a native phone app, outside Android Auto. Android does not provide this app with reliable motorcycle motion state, so the confirmation is user-driven. The launcher does not bypass Android Auto video or app policies.

## Current limitations

- The RFCOMM alert link and Android Auto/HUR projection are separate and require separate setup.
- NotiMirror cannot keep its custom HUD over HUR's Android Auto screen.
- Call alerts are informational; call answer/decline controls are not implemented in NotiMirror.
- Local TTS plays from the mounted phone's selected audio route. It is off by default and does not automatically route to a headset paired to the primary phone.
- Whether HUR, Android Auto, a phone's Bluetooth stack, and a headset can all remain connected together depends on the devices and must be tested on hardware.
- The available unit test source covers packet serialization. No two-phone hardware validation is included in this project yet.

## Android configuration

- Application ID / namespace: `com.example.notimirror`
- Minimum SDK: 26
- Target SDK: 36
- Compile SDK: 36
- JVM toolchain: 17
- UI: Jetpack Compose with Material 3
- Serialization: Kotlin Serialization JSON
