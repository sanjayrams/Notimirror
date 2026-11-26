# NotiMirror User Manual

## What you need

- Two Android phones running Android 8.0 or later.
- Bluetooth enabled on both phones and the phones paired in Android Bluetooth Settings.
- The watch and helmet headset paired to the **primary phone**.
- Headunit Reloaded (HUR) installed on the **mounted phone** if you want Android Auto projection on that phone.
- Android Auto configured on the primary phone. HUR and Android Auto setup is separate from NotiMirror.

## Install NotiMirror

The installable debug APK is named `notimirror.apk` and is in the Windows Downloads folder:

```text
C:\Users\sanja\Downloads\notimirror.apk
```

Copy the same APK to both phones and install it on both. Android may ask you to allow installation from the app used to open the APK. This is a debug build for direct installation; it is not a Play Store release.

## Pair the phones

1. On each phone, open **Settings → Bluetooth** (the menu name can vary by phone maker).
2. Make the phones visible/discoverable as needed, then pair them with each other.
3. Keep the watch and helmet headset paired to the primary phone. Do not move them to the mounted phone for the intended setup.
4. Leave Bluetooth on for both phones.

NotiMirror connects to an already-paired phone. It does not perform Bluetooth discovery or pairing itself.

## Configure the primary phone (Sender)

1. Open NotiMirror and choose **Main Pocket Phone**.
2. Continue to the Sender screen. The service starts listening for the mounted phone.
3. In the notification-access card, tap **Grant Notification Access** and enable NotiMirror in Android Settings. Return to NotiMirror afterward.
4. Select the app chips you want mirrored. Incoming call alerts are forwarded even when the calling app is not selected.
5. Leave the foreground service running. Its persistent notification shows the bridge status.

Notification Access lets NotiMirror read notification content so it can forward the alert. The app sends alert fields over the paired Bluetooth link; it does not need cellular data for this transfer.

## Configure the mounted phone (Receiver)

1. Open NotiMirror and choose **Bike Cockpit Display**.
2. If asked, grant Bluetooth access and turn on Bluetooth.
3. Under **PAIR WITH POCKET PHONE**, select the primary phone from the paired-device list.
4. Tap **CONTINUE TO COCKPIT HUD**.
5. Wait for the status to show the primary phone as connected. The prompt can open HUR or take you to its store listing if it is not installed.

The Receiver connects as a Bluetooth client and retries after a dropped connection. The Sender remains listening for it.

## Configure Android Auto through HUR

1. Install HUR on the mounted phone separately from NotiMirror.
2. Tap **AA AUTO** in the cockpit, or accept the prompt shown when the NotiMirror Bluetooth link connects.
3. Follow HUR's instructions to connect Android Auto from the primary phone. HUR may use USB or its supported wireless setup, depending on devices and configuration.
4. Confirm navigation and the Android Auto call/notification experience on the mounted display.

NotiMirror Bluetooth carries notification and telemetry packets only. It does not create or carry Android Auto projection. When HUR is foregrounded, Android Auto fills the mounted phone's display. Use Android's app switcher to return to NotiMirror's custom cockpit HUD.

## Daily use

### Primary phone

- Keep the watch and headset connected to the primary phone.
- Keep NotiMirror's Sender service active.
- Notification access and selected app chips determine which ordinary notifications are forwarded.
- Android Auto call controls and call audio route are managed by Android Auto/Android, not by NotiMirror's call card.

### Mounted phone

- The connection status appears in the top bar.
- Incoming alerts appear as a large card and are added to recent alerts.
- The card auto-dismisses after a short period; call alerts stay longer. Tap the card or close control to dismiss it.
- The battery indicator shows primary-phone battery telemetry when available.
- The speaker toggle controls TTS generated on the mounted phone. TTS is off by default. Its sound will not automatically come through a headset paired only to the primary phone.
- The **AA AUTO** button opens HUR or its store listing.

## Open native apps while parked

1. Return from Android Auto/HUR to the NotiMirror cockpit using the app switcher.
2. Tap **APPS • PARKED**.
3. Confirm you are fully stopped.
4. Select an installed app such as YouTube from the app list.
5. Use Android's app switcher to return to NotiMirror or HUR.

The selected app runs on the mounted phone outside Android Auto. NotiMirror cannot detect whether the motorcycle is moving. Use the flow only when parked.

## Troubleshooting

### The paired phone list is empty

- Pair the two phones from Android Bluetooth Settings first.
- Grant NotiMirror Bluetooth access on Android 12 and later.
- Confirm Bluetooth is on, then use the refresh icon in the pairing panel.

### Receiver stays connecting or sender stays listening

- Confirm the Receiver selected the correct primary-phone entry.
- Confirm the Sender role is selected on the primary and Receiver role on the mounted phone.
- Keep both phones nearby, Bluetooth enabled, and NotiMirror's foreground service active.
- Reopen NotiMirror on both phones if the OS or a phone-maker battery manager stopped the service.

### No notifications appear on the mounted phone

- On the primary phone, enable NotiMirror under Notification Access in Android Settings.
- Confirm the app is selected in the Sender whitelist.
- Confirm the Sender shows the Bluetooth link as connected.
- Some apps hide message contents in notifications; NotiMirror can forward only the fields Android exposes.

### No Android Auto screen appears

- Install HUR on the mounted phone.
- Launch HUR and complete its setup; NotiMirror only opens HUR.
- Connect Android Auto from the primary phone using HUR's connection instructions.
- The NotiMirror Bluetooth connection by itself does not start Android Auto projection.

### Call audio does not use the helmet headset

- Confirm the headset remains connected to the primary phone.
- Check the active call's audio route on the primary/Android Auto UI.
- NotiMirror's call card is an alert only; use Android Auto or the primary phone for call controls.

### An app is missing from the parked-app list

- The app must be installed on the mounted phone and expose a launcher activity.
- HUR, Android Auto, and NotiMirror are intentionally omitted from the list.

## Safety and scope

The cockpit and Android Auto interfaces are designed for the mounted display. Set up devices and choose apps while stationary. The parked-app picker launches native apps outside Android Auto and relies on the user's confirmation; it does not detect motorcycle motion. Video playback is not added to Android Auto by NotiMirror.
