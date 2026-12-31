# Ham Contest Quicklog

Android 8.0+ app for quickly logging amateur radio contacts. Log with [40c3 TOTA Watch](https://40c3.totawatch.de/) or connect a Wavelog contest server.

[Download the APK from GitHub Releases](https://github.com/andretilde/ham-contest-quicklog/releases/latest).

1. Choose your toilet and sign in with CCC Hub or DARC SSO when prompted.
2. Enable **I am a trainee** if you are operating with a trainer’s registered training callsign and select that callsign.
3. Tap **Yes, log QSO** once you have a contact. Enter or select the station, tap or drag the RS meters, and add their trainee identifier or toilet if applicable. Callsign matching is case-insensitive.
4. Send the QSO. A confirmed save returns you to waiting at the same toilet. Use **Change** or **Leave toilet** when you move.

Reports start at 59 and the radio starts at 430200 kHz FM, or the website’s channel default if the signed-in account uses a channel list. Check the reports and radio settings before sending. If the save is unconfirmed, check your TOTA Watch profile before retrying.

## Custom contest server

Open **Contest server → Set server**. Enter your Wavelog HTTPS URL and API v2 bearer token, then select an existing contest session and log a contact. If a submission is interrupted, use **Check and finish logging**. See [server requirements and API details](CONTEST-API.md).

## Build and release

1. Install JDK 17 and Android Studio or the [Android command-line tools](https://developer.android.com/studio#command-line-tools-only).
2. In Android Studio’s SDK Manager install **Android SDK Platform 35**, **Android SDK Build-Tools 34.0.0**, and **Android SDK Platform-Tools**. With the command-line tools, run `sdkmanager --licenses`, then `sdkmanager 'platforms;android-35' 'build-tools;34.0.0' 'platform-tools'`.
3. Set `ANDROID_HOME` to your Android SDK folder or open the project in Android Studio so it creates `local.properties`. From the checkout run `./build-apk.sh` (Linux or macOS), or `gradlew.bat assembleDebug lintDebug` on Windows.
4. Install `app/build/outputs/apk/debug/ham-contest-quicklog-debug.apk` on your Android device. With a USB-debugging device connected, you can also run `./gradlew installDebug`.

Update the version in `app/build.gradle` and push a matching version tag such as `v1.0.0` to publish a release. GitHub Actions builds, checks, and attaches `ham-contest-quicklog-<tag>.apk` before publishing. Release APKs currently use each CI run’s debug signature, so upgrading across tags may require uninstalling the previous build.

## License

GNU General Public License, version 2. See [LICENSE](LICENSE).
