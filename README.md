# StatusOS

<img src="./assets/statusos-hero.svg" alt="StatusOS — status bar, launcher, and settings for OriginOS 7" width="100%">

<p>
  <a href="https://github.com/lyfofashu05/StatusOS/releases"><img alt="Latest beta" src="https://img.shields.io/badge/Latest-2.3.2--beta.1-7c3aed?style=for-the-badge"></a>
  <a href="https://github.com/lyfofashu05/StatusOS/issues"><img alt="Report an issue" src="https://img.shields.io/badge/Feedback-Open%20an%20issue-2563eb?style=for-the-badge"></a>
  <a href="LICENSE"><img alt="GPL 3.0 only" src="https://img.shields.io/badge/License-GPL--3.0--only-334155?style=for-the-badge"></a>
</p>

**StatusOS** is an Xposed module for vivo China-ROM devices running OriginOS 7. It aligns rounded corners across the status bar, Quick Settings, volume panel, launcher, settings, and notifications—and can preserve a manual video brightness adjustment after the player exits.

> **Compatibility baseline:** core behavior is based on testing on the vivo X200 Ultra with China-ROM OriginOS 7 and Android 17. The public build uses an independent package name and signature, and the beta may not yet have been installed and validated on the same device configuration under that new package name. Other devices, ROM builds, and framework versions may differ.

## Features

| Feature | Default | Experience |
| --- | --- | --- |
| iOS-style status bar | Enabled | Left-aligned clock, dual-SIM signals, capsule battery, and synchronized lock-screen layout. The Atomic Island adjusts clock and network space as it expands. |
| iOS-style Quick Settings | Disabled | Independent tile, combined card, and slider presentation. With screen-rounded corners enabled, media artwork and empty-media surfaces stay concentric with card borders. |
| iOS-style volume panel | Enabled | A compact capsule appears for the first key press and narrows during continued adjustment. Drag to set volume or tap the overflow control for the system multi-channel panel. |
| Screen-rounded corners | Enabled | Reads the display's four inner-screen corners. Large surfaces follow the screen radius, inner surfaces subtract spacing, and launcher icons, folders, and widgets align to the grid. |
| Video brightness continuation | Disabled | Temporarily retains a gesture-adjusted brightness after a video player releases window brightness. Locks, system-brightness changes, or brightness-mode changes end continuation. |

## Installation

1. Download `StatusOS-2.3.2-beta.1.apk` from the [GitHub releases](https://github.com/lyfofashu05/StatusOS/releases) page, verify the checksum, and install it. The public package name is `io.github.lyfofashu05.statusos`.
2. Enable the module in [Vector](https://github.com/JingMatrix/Vector) or a compatible LSPosed framework. Select scopes for the primary user using the table below.
3. Open StatusOS and enable the features you need.

> “Apply appearance and restart UI” requires root. It closes Settings, restarts the launcher and system UI, and may lock the phone. It reloads UI processes only.

| Scope | Features |
| --- | --- |
| System UI — `com.android.systemui` | Status bar, lock screen, notifications, Quick Settings, volume panel, Wi-Fi Calling tile |
| Launcher — `com.bbk.launcher2` | Dock, icons, folders, widgets, and recent tasks |
| Settings — `com.android.settings` | Rounded grouped cards and dialogs that follow system appearance |
| System framework — `android` *(optional)* | Video-brightness continuation only; reload the framework after first enabling it |

Quick Settings and recent-task plugins load with their host apps. No player scopes or separate plugin scopes are required. A temporary-root device may lose root after a full reboot, so confirm your recovery method before changing this state.

## Usage notes

- **Quick Settings**: Top status information follows the status-bar setting; the panel itself is controlled by iOS-style Quick Settings. The module preserves native tile names, editing, media, and privacy prompts. Notification icons in the status bar are hidden by default and can be adjusted in Status Bar Details.
- **Rounded corners**: Different visual layers may use different radii. For example, X200 Ultra surfaces use 32 dp at the outer edge and 24 dp for cards inset 8 dp. Folders and multi-cell icons align to visible edges. Transparent clocks, app-drawn content, and navigation gesture areas remain unchanged.
- **Brightness**: Enable it in Display & brightness. StatusOS recognizes foreground-window changes, video decoding, and continuously changing brightness during a gesture, then keeps the adjustment only in memory. In automatic mode, ambient light beyond the original firmware adjustment range returns control to the system. Overlay-based players, players that set brightness only on release, or players that the framework does not recognize as video may not trigger it. StatusOS does not change the automatic curve, thermal policy, or maximum brightness.
- **Wi-Fi Calling**: Add the tile from the system tile editor. When enabled, StatusOS temporarily changes the selected SIM's call preference to Wi-Fi-only and requests registration. Disabling the tile restores the original preference. A long press opens calling settings. Device and carrier support are required; disable the tile before switching or uninstalling the module.

## Upgrade and recovery

The public build and earlier private builds use different package names and certificates, so they cannot replace each other. Disable the old module before installation and avoid enabling both versions for the same UI surface. When updating, use a package signed with the same certificate.

If a UI issue appears, disable StatusOS or remove the affected scope in the framework, then reload the relevant process. The brightness feature in the system framework requires a separate framework reload to be fully removed. System updates may change internal classes or layouts.

When reporting an issue, include the device model, system build, enabled switches, and reproduction steps. Remove personal information before sharing logs or screenshots.

## Build and verify

Use JDK 17, Android SDK 35, and Build Tools 35.0.1. Run both variants and static checks from the repository root:

```sh
./gradlew testDebugUnitTest testReleaseUnitTest lintDebug lintRelease
./gradlew assembleDebug assembleRelease assembleDebugAndroidTest
```

The release build uses R8 and produces `app/build/outputs/apk/release/app-release-unsigned.apk`. Sign it with your own keystore before distribution; this repository does not contain release keys.

Verify a downloaded public build with:

```sh
apksigner verify --print-certs StatusOS-2.3.2-beta.1.apk
```

Public certificate SHA-256:

```text
1e2f61cfa70b686c0607e8f9da442f30fd35e8b6ba6428b80b8e2f3255edb37e
```

## Source and license

StatusOS continues the status-bar and Wi-Fi Calling work from OriginIOSBar. The project is released under [GNU GPL 3.0-only](LICENSE). Third-party notices are included in [app/src/main/assets/licenses/NOTICE.txt](app/src/main/assets/licenses/NOTICE.txt).

This community project is independent of Apple, vivo, and framework maintainers.
