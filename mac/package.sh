#!/bin/zsh
# Makes dist/AwayTeamKit-X.Y.Z.dmg. JAVA_HOME must be a JDK 21 or newer that is not Homebrew's: its libraries go into the app.
# jpackage does not take a version that begins with 0, so the real one is written afterwards and the app is signed again (ad hoc, without an Apple account).
set -e
cd "${0:A:h}"
ver=$(sed -nE 's/.*"ver"\) \?: "([^"]+)".*/\1/p' ../app/build.gradle.kts)
./gradlew -q createDistributable "-Pupdates=${UPDATES-https://raw.githubusercontent.com/RPGtMate/AwayTeamKit/apk/latest.json}" </dev/null
app=$(find build/compose/binaries -maxdepth 4 -name AwayTeamKit.app | head -1)
for k in CFBundleShortVersionString CFBundleVersion; do /usr/libexec/PlistBuddy -c "Set :$k $ver" "$app/Contents/Info.plist"; done
codesign --force --deep -s - "$app"; codesign --verify --deep --strict "$app"
rm -rf build/image; mkdir -p build/image dist; cp -R "$app" build/image/; ln -s /Applications build/image/Applications
hdiutil create -quiet -ov -volname "AwayTeamKit $ver" -srcfolder build/image -format UDZO "dist/AwayTeamKit-$ver.dmg"
ls -l "dist/AwayTeamKit-$ver.dmg"
