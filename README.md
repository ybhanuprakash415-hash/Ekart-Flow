# Ekart Flow

![Ekart Flow for Android — illustrated preview of a demo shipment in transit](docs/ekart-flow.png)

An independent Android shipment tracker for Ekart. This project is unaffiliated with Ekart or Flipkart.

[Download the latest APK](https://github.com/ybhanuprakash415-hash/Ekart-Flow/releases/latest) · [Report a problem](https://github.com/ybhanuprakash415-hash/Ekart-Flow/issues/new)

## Installation

Android 8 or newer is required. Open the APK from Releases and confirm installation in Android. When upgrading, install over your existing copy to keep saved parcels. If Android reports a signing conflict, stop and check the source instead of uninstalling.

Starting with 1.2 the app checks for new versions while open, every five minutes. Android can run background checks at most every 15 minutes and may defer work. Only newer stable releases with notes and a matching APK are offered. Choose Later to snooze for a day. The app checks the package name, version and signing certificate before handing installation to Android.

## Track and manage parcels

Paste one or more IDs into Track, separated by spaces, commas, semicolons or line breaks. Tap a card to see the original timeline, pause monitoring or remove that shipment. Home → Clear delivered shipments keeps active deliveries. Activity → Clear history removes notification records only.

## Privacy and support

Ekart receives tracking IDs to retrieve events. GitHub receives release checks and downloads. These services see ordinary connection information such as your IP address. Parcels and activity stay on the device. The app does not upload diagnostic logs automatically.

Under Settings → Diagnostics & logs, select Report a problem on GitHub to preview a limited summary. Opening a draft sends this summary to GitHub. Posting makes your GitHub name, issue and any added details public. Never include tracking IDs, names, addresses, cookies, tokens or full logs in public issues. Use the summary and describe how to reproduce the error.

## Build from source

Use JDK 17, Android SDK 35 and Build Tools 35.0.0. Run `./gradlew testDebugUnitTest assembleRelease`. The network test runs only when EKART_TEST_ID is set. Do not include a real ID in public test logs.

This build uses the local Android debug signing configuration to preserve compatibility with the original APK. A build on another computer has a different certificate and cannot replace the distributed app. Keep keystores out of version control. The release variant disables debugging. For a separate deployment, configure a dedicated release key and your own GitHub repository before the first installation.

The release client reads GitHub's latest stable release. Use a numeric tag such as `v1.3`, a nonempty description, and an asset named `Ekart-Flow-1.3.apk`. Increase Android versionCode and keep the same signing identity. The app never installs silently.
