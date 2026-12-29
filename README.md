# Ham Contest Quicklog

Android 8.0+ app for quickly logging amateur radio contacts. The current backend is [40c3 TOTA Watch](https://40c3.totawatch.de/).

[Download the APK from GitHub Releases](https://github.com/andretilde/ham-contest-quicklog/releases/latest).

1. Choose your toilet and sign in with CCC Hub or DARC SSO when prompted.
2. Enable **I am a trainee** if you are operating with a trainer’s registered training callsign and select that callsign.
3. Tap **Yes, log QSO** once you have a contact. Enter or select the station, tap or drag the RS meters, and add their trainee identifier or toilet if applicable. Callsign matching is case-insensitive.
4. Send the QSO. A confirmed save returns you to waiting at the same toilet. Use **Change** or **Leave toilet** when you move.

Reports start at 59 and the radio starts at 430200 kHz FM, or the website’s channel default if the signed-in account uses a channel list. Check the reports and radio settings before sending. If the save is unconfirmed, check your TOTA Watch profile before retrying.

## Build and release

Build with JDK 17 and Android SDK 35 using `./gradlew assembleDebug`. Install `app/build/outputs/apk/debug/ham-contest-quicklog-debug.apk` on your Android device, or use `./gradlew installDebug` with a connected device.

Update the version in `app/build.gradle` and push a matching version tag such as `v1.0.0` to publish a release. GitHub Actions builds, checks, and attaches `ham-contest-quicklog-<tag>.apk` before publishing. Release APKs currently use each CI run’s debug signature, so upgrading across tags may require uninstalling the previous build.

## License

GNU General Public License, version 2. See [LICENSE](LICENSE).
