# AwayTeamKit

An unofficial, free fan app for Android and macOS, created by RPGtMate: the hand scanner of *Enterprise*, the tricorders of *Strange New Worlds* and *The Original Series*, the TR-560 (VI), TR-580 (VII) and TR-590 (X), science and medical, and a PADD with LCARS panels or a console with keys and knobs, for the table of Star Trek Adventures and for fun.

**Install:** load the newest APK from the branch [`apk`](https://github.com/RPGtMate/AwayTeamKit/tree/apk) or from [Releases](https://github.com/RPGtMate/AwayTeamKit/releases/latest), Android 5.1.1 or newer (the offline character creator needs Android System WebView 93 or newer, from the app store). The app looks there for updates at its start and asks before it loads one.

**Mac:** `AwayTeamKit-X.Y.Z.dmg` from [Releases](https://github.com/RPGtMate/AwayTeamKit/releases/latest), macOS 12 or newer on Apple silicon. It is not signed with an Apple account: open it once, then allow it in System Settings, Privacy & Security, Open Anyway.

Not endorsed by, sponsored by, or affiliated with CBS Studios Inc., Paramount Pictures Corporation or Modiphius Entertainment Ltd. STAR TREK and related marks are trademarks of CBS Studios Inc. Not a medical device.

- **Tricorder:** hold SCAN. *LIVE* are the sensors of the phone. *SIM* and *SIMULATION* are invented for play. *HEALTH DATA* and *OWNER* are the owner's own values from Health Connect, with their age, or a Bluetooth heart rate sensor (service 180D). Only read, only on the phone. What nobody measured is "--".
- **Lid:** swipe down or press it to open; swipe up, or press the head, the hinge, the lower rim or PWR to close.
- **Keys:** they carry the prints of the props. ID shows what each does here, in the chosen language. ALPHA to DELTA choose the sensor or program, GEO / MET / BIO the field, INPUT records, FWD / RVS leaf through the records, INTRSHP and EMRG hand one or all records to another app. A real tricorder has no scan key: SCAN is below the device.
- **Older devices:** ENT 2151 slides open upwards, SNW 2259 folds its panel down, TOS 2266 turns its hood up. The props carry no prints, so small tags name the keys; KEYS hides them.
- **Language:** SETUP, MAIN LANGUAGE; texts in `app/src/main/assets/lang`, keyed by the English text. The creator follows it unless CREW, LANGUAGE says otherwise. Prints on the devices stay English.
- **PADD:** WEB (bookmarks, pages kept offline), READER (Markdown and text, files or a folder, `[[links]]`), NOTES, CREW (STA character creator), DICE (2d20), SCANS, SETUP (era: colours and sounds). In the eras ENT, SNW and TOS it is a console: jewels, lit keys and rockers, a knob PAGE and a knob LIGHT for the brightness of its monitor. ALERTS explains each alert.
- **Alerts:** yellow, red, blue, grey and intruder alert, each only where a show has it. The colour of the panel pulses until STAND DOWN. A sound comes with it only where one was heard: a yellow alert has one in the original series and in *The Wrath of Khan*, in the later shows it is silent, so there only the colour changes (`Alerts.kt`). Heard and measured in three collections on YouTube: [1](https://youtu.be/FcJDRgMW2V0), [2](https://youtu.be/nRL5lvD8K-k), [3](https://youtu.be/5H0UTPkUk-U).
- **Sounds:** the app has its own computed sounds, with sets of their own for ENT, SNW and TOS. SETUP, LOAD SOUNDS gets recordings of the series straight from two fan sites, [TrekCore](https://trekcore.com/audio/) and [Star Trek Dimension](https://www.stdimension.org/int/index.htm), and from the [Internet Archive](https://archive.org/details/SSE_Library_SCIFI), or takes your own files, one by one or as a ZIP. When a new version has another list, it asks once at its start whether to load them again. No recording is in this project; only the addresses are (`CommunityList.kt`). If a site no longer has a sound, the next one is asked; after each update the app checks the addresses once and says what is gone. A sound borrowed from a neighbouring era is marked. The crew of Enterprise has one alert, the tactical alert.
- **CREW:** [BC Holmes' creator](https://github.com/bcholmes/StarTrek2d20) runs from the app without a network, or from its site; both get the same list. The site keeps five entries, the app keeps all. KEEP adds the sheet on the screen. The language goes into the creator's own `settings.language`, for both. Only these two addresses can talk to the app (`Web.kt`); pages in WEB cannot.

- **Translator mode:** if the STA Translation Workbench is on the same device, CREW has a key 文A. It marks each text of the creator that is an entry of the translation; the mark opens that entry there. The other way, `awayteamkit://creator?at=/&key=Page.title.home&lang=ru` opens the creator at a page and shows the entry. `tools/sta_keys.py` makes the index.

## PADDLauncher
A second app in this project (`launcher`): a Home screen in the look of a PADD, for Android 5.1.1 or newer, thought for old tablets. APK: `paddlauncher-X.Y.Z.apk` on the branch [`apk`](https://github.com/RPGtMate/AwayTeamKit/tree/apk) or in the [releases](https://github.com/RPGtMate/AwayTeamKit/releases) named PADDLauncher.
- Favourites, folders (also suggested by the kind of app), search, icons if wanted, wall mode (full screen, the screen stays on), a copy of the arrangement as a file. Hold an app for its menu. SYSTEMS, SETUP, HOME SCREEN, HOME APP leads back to the old Home screen.
- **Seven eras:** four of LCARS, and Enterprise, Strange New Worlds and The Original Series as consoles with knobs and switches. View for phone or tablet, size and language can be chosen; the number of keys and lines follows the screen.
- **Keys at the left** can be a page, a folder, an app or a switch: hold one to change, move or remove it. What does not fit is on the next page of keys; sections of the setup use the same column.
- **Places** (quarters, headquarters, academy, starbase, holodeck, away mission), each with a switch: another era, other favourites, sound, wall mode or first page, found by the name of the Wi-Fi or the position. Only while the panel is open; both stay on the device and are not in the saved copy.
- **One with AwayTeamKit**, if wanted: both apps follow the same era, sound switch, language and brightness, and their pages open from one another without a visible change (`shared/kotlin/tricorder/Joint.kt`; only an app with the same signature can read or write these settings).
- Own top row, if wanted: time, network and battery in the look of the era, at both sides of the camera. AwayTeamKit shows the same row while both work as one.
- After three crashes in a row it starts as a plain list.
- **Agenda, tasks, contacts:** from the calendars and contacts that Android itself syncs (Google and others); directly from a Nextcloud over CalDAV and CardDAV, also on tablets for which no sync app exists any more; tasks also from Tasks.org (which can sync Google Tasks; Android 8 or newer) and OpenTasks. In the cloud it only ticks and adds tasks. It signs in through the browser or with name and password; a normal password is changed at once into an app password, which is kept closed with a key of the device from Android 6 on, before that in the private storage of the app.
- **Sounds** are those of AwayTeamKit (`shared`). Both apps have the same signature and lend each other the community sounds they have loaded (`Share.kt`), so nothing is loaded twice.
- Build: `./gradlew :launcher:assembleRelease -Plver=X.Y.Z -Plcode=N -Plupdates=<address of launcher.json>`.

## Mac
The folder `mac` builds the same source for macOS 12 or newer on Apple silicon; `src/shim` stands in for the little that the app uses of Android. Not there: the sensors, Health Connect and vibration, so the tricorder shows SIM. Escape goes back, a sent record goes to the clipboard. The creator is given to the web view by a server on 127.0.0.1 that answers only this app's pages.
`JAVA_HOME=<jdk 21 or newer, not Homebrew's> mac/package.sh` makes `mac/dist/AwayTeamKit-X.Y.Z.dmg`. `tools/publish-mac.sh` puts it on the release. `mac/gradlew test` draws the screens, `mac/gradlew checkWeb` tries the creator in the real web view.

## What the devices are drawn after
Photographs of screen-used props, not the concept plates of the first plan: [TR-560](https://www.startrekpropcollector.com) and [TR-580](https://tng-picard.com/collection/mark-vii-science-tricorder), the light-up TR-560 at [Propstore](https://propstore.com), a TR-590 hero prop. ENT, SNW and TOS after screen pictures on Memory Alpha ([scanner](https://memory-alpha.fandom.com/wiki/Scanner), [Starfleet tricorder](https://memory-alpha.fandom.com/wiki/Starfleet_tricorder)) and, for SNW, the published [prop designs](https://raygun-mfg-startrek.myportfolio.com/star-trek-strange-new-worlds); their readings and what each key does are free. All three eras had a kind of PADD too; the console is a choice of this app. The three TR share one layout of keys and prints. Sure: layout, prints, colours, lights, screens' frames. Free: what the keys do in this app, the readings on the screen, the order in which the lights run, the hand scanner's small lights. Uncertain: the blue ID light of the medical TR-590 (a fan wiki; auction photographs show red).

## Build
`JAVA_HOME=<jdk 21> ./gradlew testDebugUnitTest assembleRelease`. `keystore.properties` with the signing key is not in git; without it the release stays unsigned.
- `tools/sounds.py` makes the sounds of the app.
- `tools/sta.sh <build folder of the creator>` packs the creator, `tools/sta_licences.py` collects the licences of its libraries.
- `-Pupdates=<address>` switches the update check on: the address of `latest.json` on the branch `apk` (`https://raw.githubusercontent.com/<owner>/<project>/apk/latest.json`), which has the form of a GitHub release; `https://api.github.com/repos/<owner>/<project>/releases/latest` works too, but allows only 60 questions an hour from one address. The app asks at the start, compares the tag, loads the APK only after UPDATE, checks its size and SHA-256 and hands it to Android, which accepts only the same signature. Without the address there is no check and no UPDATES section.
- `-Pinspect` lets tests look into the web pages. Never for the phone. `src/debug` has `FillActivity`, which writes test values into Health Connect of an emulator.

## Credits
STA character creator: BC Holmes and Christoffer Lundberg, ISC (`docs/sta-bcholmes-LICENSE.txt`). Fonts Antonio and, for Cyrillic, Roboto Flex changed by `tools/cyrillic_font.py`, both SIL OFL. All notices and licence texts are in `app/src/main/assets/legal` and in the app under SETUP, ABOUT, LICENCES. The licence of the creator does not cover the game's rules, character sheets and two of the fonts inside it: see `2 STA character creator.txt` there.

## Credits
- STA character creator: [BC Holmes](https://bcholmes.org) and Christoffer Lundberg, [source](https://github.com/bcholmes/StarTrek2d20), [online](https://sta.bcholmes.org)
- Community sounds, loaded only on request: [TrekCore](https://trekcore.com/audio/), [Star Trek Dimension](https://www.stdimension.org/int/index.htm), [Internet Archive](https://archive.org/details/SSE_Library_SCIFI)
- Knowledge of the devices: [Memory Alpha](https://memory-alpha.fandom.com)
- Fonts: [Antonio](https://github.com/googlefonts/antonioFont) and [Roboto Flex](https://github.com/TypeNetwork/Roboto-Flex), SIL Open Font License
- Star Trek Adventures, the game: [Modiphius](https://modiphius.net). Star Trek: [CBS Studios](https://www.startrek.com). Neither is connected with this app.

## Licence
The code and texts of this project: MIT (`LICENSE`). Not covered: Star Trek itself, the packed character creator (`app/src/main/assets/sta.tar.xz`), the fonts and the libraries, which have their own owners and terms.
