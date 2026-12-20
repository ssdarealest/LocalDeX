---
title: Introduction
description: Run Samsung DeX on your Galaxy’s own screen without a monitor, dock, computer or root access.
---

You’ll need a [DeX-capable Galaxy](./installation.md) running Android 11 or later and a Wi-Fi connection. Allow notifications so you can enter the pairing code while Android Settings stays open.

## Why LocalDeX?

Keep your notes open next to a file manager, scroll with two fingers or switch to direct touch. You can also use an S Pen, mouse, keyboard or gamepad. On a [Galaxy Z Fold](./foldables-and-quick-settings.md), the top half can show your work while the bottom half acts as a trackpad.

The desktop video and controls stay on your device. LocalDeX is written in Kotlin and released under GPL-3.0, with no ads, analytics or Google Play Services dependency.

## How a Session Works

1. **Loopback Pairing (One-Time):** In [Wireless debugging](./setup-pairing.md), request a pairing code. Enter the six digits in the LocalDeX notification to pair the app with Android on the same device.
2. **Self-Healing Reconnect:** Once granted, `WRITE_SECURE_SETTINGS` lets LocalDeX turn Wireless debugging back on when you reopen the app after a restart or Wi-Fi change.
3. **Virtual Display Launch:** Choose a [display profile](./display-profiles.md) and tap **Start DeX**. LocalDeX uses the bundled scrcpy server to create a virtual display that One UI can use for DeX.
4. **Fullscreen DeX Viewer:** LocalDeX decodes the desktop video on your Galaxy and sends your gestures back to the virtual display. Open the [floating toolbar](./viewer-and-controls.md) to switch between trackpad and touch.

## Documentation Map

- **[Requirements & Installation](./installation.md):** Check your device and install the APK.
- **[Setup & Wireless Pairing](./setup-pairing.md):** Pair your Galaxy and enable automatic reconnection.
- **[Display Profiles](./display-profiles.md):** Adjust resolution, text size, video and audio.
- **[Viewer & Controls](./viewer-and-controls.md):** Learn gestures, connect peripherals and resume a session.
- **[Foldables & Quick Settings](./foldables-and-quick-settings.md):** Use tabletop mode and the Quick Settings tile.
- **[Troubleshooting](./troubleshooting.md):** Recover from failed pairing, missing windows or audio issues.
- **[Technical Breakdown](../TECHNICAL.md):** Follow the local connection from Android to the viewer.
- **[Building from Source](./building-from-source.md):** Compile, test and sign a local build.
- **[Website Deployment](./deploy-website-cloudflare.md):** Deploy the Next.js and Fumadocs site to Cloudflare.
- **[Publishing the App](./publishing-fdroid-izzyondroid.md):** Prepare releases for IzzyOnDroid and F-Droid.
