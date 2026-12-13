# Mux

> **On-device file server (WebDAV / SFTP / HTTP / NFS / rsync), tunnel manager, and webhook forwarder for Android.**

A modern, self-hosted alternative to **KDE Connect** and **Link to Windows** — view your Android notifications in a web dashboard, mount storage on your PC, and automate workflows via webhooks.

Pairs with **[mux-backend](https://github.com/sanicDogg/mux-backend)** for a batteries-included server, or point it at **your own endpoint**, n8n, or Home Assistant.

## Screenshots

| File Server & Tunnel | Device Telemetry | Endpoint Settings |
| :---: | :---: | :---: |
| <img src="docs/dashboard.png" width="240" alt="Dashboard"> | <img src="docs/device-state.png" width="240" alt="Device State"> | <img src="docs/settings.png" width="240" alt="Settings"> |

## Use Cases

* **Desktop notification mirroring:** Pair Mux with **[mux-backend](https://github.com/sanicDogg/mux-backend)** and **[mux-frontend](https://github.com/sanicDogg/mux-frontend)** to view live Android notifications and device status in a desktop browser on **Linux**, **macOS**, or **Windows** — no vendor lock-in, no cloud account.
* **Automated expense tracking:** Forward **banking**, **SMS**, or **messenger** notifications to **n8n** or a custom webhook, then parse the payload to log transactions or drive a bot.
* **Phone as a network drive:** Mount device storage over **WebDAV**, **SFTP**, or **NFS** on a PC — on the same Wi-Fi, or remotely through **Tuna Tunnel** — with no cable and no third-party cloud. NFS is the only one the OS mounts natively (`mount -t nfs`), so it shows up as a real drive in Linux and macOS.
* **Home Assistant automations:** Fire on telemetry triggers — charging state, Wi-Fi connectivity, or a connected Bluetooth headset — to switch scenes, pause media, or notify.
* **Automated backups:** Sync photos, logs, or backups to a home server with **rsync**, driven by the copy-paste connection details and credentials the app generates.

## Features

* **File Server & Sync (`rclone` / `rsync`):** Serve storage over **WebDAV**, **SFTP**, **HTTP**, **NFS**, or sync via **rsync**.
* **Tunneling:** Expose the running server through **Tuna Tunnel** — `http` for WebDAV/HTTP, `tcp` for SFTP, with the forwarded port always matching the server (`8080` / `2022`).
* **Notification Webhook:** Forward incoming notifications via HTTP POST with delivery logs (`Success` / `Failed`) and manual retry.
* **Device State Telemetry:** Push JSON snapshots (battery, network, operator, Bluetooth audio, volume, optional clipboard) on trigger.
* **Custom Backend Support:** Independent endpoint URLs for pushes and telemetry.

## Webhook Payloads

Both channels POST `application/json`. Unset optional fields are `null`.

<details>
<summary><b>Notification Webhook Payload</b></summary>

```json
{
  "id": "0|com.whatsapp|1234|null|10234",
  "packageName": "com.whatsapp",
  "appName": "WhatsApp",
  "title": "John Doe",
  "text": "Are we still on for 8pm?",
  "subText": null,
  "bigText": "Are we still on for 8pm?",
  "postTime": 1756288800000,
  "timestampIso": "2025-08-27T12:00:00Z",
  "channelId": "messages",
  "notificationKey": "0|com.whatsapp|1234|null|10234",
  "type": "NOTIFICATION",
  "isOngoing": false,
  "deviceState": null
}
```

`deviceState` optionally carries the full telemetry snapshot below, captured when the notification arrived.

</details>

<details>
<summary><b>Device State Telemetry Payload</b></summary>

```json
{
  "batteryLevel": 82,
  "isCharging": true,
  "isWifiConnected": true,
  "isCellularConnected": true,
  "signalStrength": "high",
  "cellularOperator": "T-Mobile",
  "cellularOperators": ["T-Mobile"],
  "cellularTechnology": "5G",
  "isAirplaneModeOn": false,
  "isBluetoothOn": true,
  "bluetoothName": "WH-1000XM5",
  "isVpnActive": false,
  "isMediaPlaying": true,
  "isHeadphonesConnected": true,
  "volumeLevel": 9,
  "volumeMax": 15,
  "volumePercent": 60,
  "clipboardText": null,
  "clipboardCapturedAt": null,
  "timestamp": 1756288800000,
  "timestampIso": "2025-08-27T12:00:00Z",
  "trigger": "BATTERY",
  "type": "DEVICE_STATE"
}
```

`trigger` reports why the snapshot was taken (`STARTUP`, `MANUAL`, `BATTERY`, `CONNECTIVITY`, `BLUETOOTH`, `VOLUME`, …).

</details>

## Stack

Kotlin · Jetpack Compose · Material 3 · Navigation 3 · Ktor · DataStore · Coroutines & Flow · Android SDK 37 (min 24)

## Permissions

| Permission | Why |
| :--- | :--- |
| Notification access | Intercept notifications for forwarding *(required)* |
| All files access | Serve shared storage; falls back to app-private storage when denied |
| Local network (Android 16+) | Required to open LAN sockets |
| Phone state / Nearby devices | Optional cellular technology and Bluetooth audio capture |
| Foreground service (data sync) | Keep the servers and tunnel alive while backgrounded |

## Ecosystem

* **[Mux](https://github.com/sanicDogg/Mux)** — Android app
* **[mux-backend](https://github.com/sanicDogg/mux-backend)** — Reference Hono API server *(optional)*
* **[mux-frontend](https://github.com/sanicDogg/mux-frontend)** — Svelte 5 web dashboard *(optional)*

## Testing

`./gradlew test` runs the JVM unit tests — notification/device-state payloads, the Ktor forwarder, collectors and repositories.

## Releases

[`release.yml`](.github/workflows/release.yml) builds and signs the release APK on manual dispatch and publishes it as a GitHub release.


## Build

1. Clone the repo and open in **Android Studio** (JDK 21, SDK 37).
2. Run `./gradlew assembleDebug`, or press ▶ to install on a device — use an **arm64-v8a** device, the emulator ships a stub `rclone`.
3. Grant **Notification access** and set your endpoints in **Settings**.
