# Releasing

Nothing is published by a script. A tag builds the signed app, and a person
uploads it.

## 1. Try it on a real watch

Nothing goes to Google Play before this. On the watch: Settings, About, Versions
(on some, Software information), then tap Build number seven times. In Developer
options, turn on ADB debugging and Wireless debugging. With the watch and the
computer on the same Wi-Fi, tap Pair new device, then:

```bash
adb pair <address:port on the Pair screen>      # asks for the code shown there
adb connect <address:port on the screen before>
./gradlew :app:assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

This one links to dugoutrelief.com, so use a team you don't mind testing with.

| Try | It passes if |
| --- | --- |
| 40 pitches without looking, called out by someone else | 38 or more land on the right corner. If not, change to three bands. |
| Each vibration, eyes shut: Ball, Strike, Foul, In play | You can name each one, and tell the limit from all of them |
| Set a time limit in Dugout Relief, then let the screen dim before a warning is due | It buzzes within a minute of the time, and you can tell it from the arm-care ones |
| Read the count in full sun, at arm's length | Half a second is enough |
| Wet fingers, then a batting glove | Pitches count, and none count twice |
| A sleeve and a crossed arm for 10 minutes | No pitch counts |
| Swipe right on the menu, just after opening the app | The menu closes the first time |
| The Back button, if there is one | It closes the menu first, then the app |
| Phone in the bag, watch on Wi-Fi or its own signal | Pitches reach Dugout Relief |
| Count 5 pitches with no signal, close the app, then get signal back | They reach Dugout Relief within a few minutes, without opening the app |
| Walk out of range for an inning, then back | Every pitch arrives |
| Wait for the screen to dim, then tap a corner | The pitch counts. If it only wakes the watch, note how often that happens in a game. |
| 20 pitches as fast as you can | The screen keeps up, and every one counts |
| Double pinch a few times while holding a bat, a ball, and a clipboard | Nothing to pass: note if the watch takes a grip for a pinch. It decides whether a pinch may ever press `Take the field`. |
| A 2-hour game | Note the battery before and after. Over 30 points is too much: shorten the minute the screen stays on. |

## 2. Once: the account and the key

1. Open a [Google Play developer account](https://play.google.com/console/signup)
   ($25, one time). A new personal account needs a closed test with 12 testers,
   opted in for 14 days in a row, before it can publish to everyone.
2. Make the upload key. Keep the file and its password somewhere safe, never in
   this repo:

   ```bash
   keytool -genkeypair -keystore upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
   ```

3. In this repo's settings, under Environments, make one named `play`:
   - Required reviewers: you. Each release then waits for your approval before it
     gets the key.
   - Deployment branches and tags: only tags matching `v*`.
   - Environment secrets: `UPLOAD_KEYSTORE_BASE64` (the file as base64, on one
     line) and `UPLOAD_KEYSTORE_PASSWORD`. Never add them as repository secrets,
     which any workflow here could read.
4. In Play Console, create the app, and accept Play App Signing. Google then
   holds the key coaches' watches check, and a lost upload key can be replaced.
5. Fill in the listing and forms from [`store/LISTING.md`](store/LISTING.md).

## 3. Each release

1. In `app/build.gradle.kts`, set `versionName` and add 1 to `versionCode`. Play
   refuses a code it has seen.
2. Merge that, then tag it: `git tag v0.1.0`, and push the tag.
3. Approve the Release workflow. It leaves `app-release` on its run page. Unzip it and
   upload `app-release.aab` in Play Console: internal testing, then closed, then
   production.
4. For the first closed release, turn on Wear OS under Test and release,
   Advanced settings, Form factors, and agree to its review.

The release build is shrunk, so try it as well as the debug one. `just check`
doesn't cover that.
