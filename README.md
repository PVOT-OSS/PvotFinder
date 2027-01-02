<!--
SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
SPDX-License-Identifier: AGPL-3.0-or-later
-->

# Pvot Finder

Pvot Finder is an open source app that helps you find your own phones. Pair them once, and they
find, check and ring each other directly over Bluetooth, with no account and no server.

<a href="https://play.google.com/store/apps/details?id=org.prauga.finder"><img src="https://play.google.com/intl/en_us/badges/images/generic/en_badge_web_generic.png" alt="Get it on Google Play" height="80"></a>

<p>
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="Your phones, and whether this one can be found" width="230">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" alt="A paired phone, with where it was last seen" width="230">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" alt="Pairing with a code" width="230">
</p>

## Features

- Pair with a QR code and a 6-digit code you compare on both phones
- See which of your phones are nearby, and check that one is really there
- Play a loud sound on a paired phone, even on silent
- Last seen: where your phones last heard each other, kept on the phone
- Optional location reports over public Nostr boards you choose, locked so only your phones can
  read them
- A Bluetooth identifier that changes about every 17 minutes

Requires Android 13 or newer.

## Privacy

Keys stay in the phone's secure hardware. Location reports are off until you turn them on. See the
[privacy policy](PrivacyPolicy.md), the [threat model](docs/threat-model.md) and the
[protocol](docs/protocol.md).

## Limits

- **Without online reports, direct range only.** A phone is found only within Bluetooth range of one of
  your other phones. Relaying through other people's phones is designed but not built.
- Anyone scanning can see that *a* Pvot Finder phone is nearby, and can follow one identifier for up
  to a period. Notice boards see your IP address and when reports are sent. See
  [docs/threat-model.md](docs/threat-model.md) and [PrivacyPolicy.md](PrivacyPolicy.md).
- **Looking happens in the foreground**: listening stops when the app leaves the screen. Being findable
  and reporting continue in the background, but stop if the app is force-stopped or the phone is off,
  and do not restart after a reboot yet.
- Signal strength is a rough sign of closeness, not a distance.
- Whoever holds one of your unlocked phones can find your others; after losing a phone, use
  **Reset Pvot Finder** on the remaining ones and pair again.
- Needs Android 13 or newer and Bluetooth LE advertising support.
- Permissions: Nearby devices (`BLUETOOTH_SCAN`, `BLUETOOTH_ADVERTISE`,
  `BLUETOOTH_CONNECT`), Camera (scanning a pairing code only), Location (optional: last seen and online
  reports), Notifications (findable and ringing), Internet (online reports only, to boards you chose),
  and connected-device and location foreground services.

## Build

```sh
git clone https://github.com/PVOT-OSS/PvotFinder
cd PvotFinder
./gradlew assembleDebug
```

You need JDK 21 and the Android SDK.

## Chat

You can chat with the community on [Discord](https://discord.gg/mkYWaJhV6U).

## Reporting bugs

Open an [issue](https://github.com/PVOT-OSS/PvotFinder/issues) with:

- Steps to reproduce it
- What you did, and what happened
- Pvot Finder version
- Device / OS information

Leave out anything private.

## Contributing

Contributions welcome! Please see the [contributing guide](https://pvot-oss.github.io/contribute/guide/), and
sign off your commits (`git commit -s`). Before you open a pull request, run:

```sh
./gradlew spotlessCheck detekt dependencyGuard :quality:konsist:test lintDebug testDebugUnitTest
```

## Contact

Pvot Finder is developed and maintained by [Saalim Quadri](https://github.com/danascape).

## License

AGPL-3.0-or-later, see [LICENSES](LICENSES). Icons from [Tabler Icons](https://tabler.io/icons) (MIT); see
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

Google Play and the Google Play logo are trademarks of Google LLC.
