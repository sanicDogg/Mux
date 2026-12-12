# Mux

> **On-device file server (WebDAV / SFTP / HTTP / rsync), tunnel manager, and webhook forwarder for Android.**

Turn your phone into a local file server with instant tunneling, and forward notifications + device telemetry to any HTTP endpoint.

Pairs with **[mux-backend](https://github.com/sanicDogg/mux-backend)** for a batteries-included server, or point it at **your own endpoint**, n8n, or Home Assistant.

## Screenshots

| File Server & Tunnel | Device Telemetry | Endpoint Settings |
| :---: | :---: | :---: |
| <img src="docs/dashboard.png" width="240" alt="Dashboard"> | <img src="docs/device-state.png" width="240" alt="Device State"> | <img src="docs/settings.png" width="240" alt="Settings"> |

## Features

* **File Server & Sync (`rclone` / `rsync`):** Serve storage over **WebDAV**, **SFTP**, **HTTP**, or sync via **rsync**.
* **Tunneling:** Expose the running server through **Tuna Tunnel** — `http` for WebDAV/HTTP, `tcp` for SFTP, with the forwarded port always matching the server (`8080` / `2022`).
* **Notification Webhook:** Forward incoming notifications via HTTP POST with delivery logs (`Success` / `Failed`) and manual retry.
* **Device State Telemetry:** Push JSON snapshots (battery, network, operator, Bluetooth audio, volume, optional clipboard) on trigger.
* **Custom Backend Support:** Independent endpoint URLs for pushes and telemetry.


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
