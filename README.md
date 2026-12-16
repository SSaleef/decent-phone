# Decent Phone

A free Android app that helps families in Pakistan find the apps that fill a phone with pop-up ads.

**Status: early test version.** Part 2, the nudity blocker, is planned and not in this version.

## What it does

1. Checks every app the user installed for warning signs, such as drawing over other apps, a hidden icon, a fake name, or watching calls.
2. Marks each one as suspicious or worth checking, and says why in Urdu or English.
3. Opens Android's own uninstall screen. Android always asks the user to confirm.

## What it does not do

- It is not an antivirus. It looks at behaviour signs, so it can miss bad apps or flag good ones.
- It does not check apps that came with the phone.
- It has no internet permission, so it cannot send anything anywhere.

## Get the test app

Open the **Actions** tab, pick the latest green run, and download `decent-phone-test-app`.

## Where things are

- `RiskScorer.java`: the rules and points. Start here to improve detection.
- `Scanner.java`: reads the installed apps.
- `MainActivity.java`: the screen.
- `res/values` and `res/values-ur`: English and Urdu text.

Never commit signing keys to this repository.

## Licence and name

The code is under the [GNU GPL v3](LICENSE). If you share a changed version, you must share its source too.

The licence covers the code, not the name "Decent Phone" or its logo. Please give your version a different name and logo. Only builds published from this repository are official.
