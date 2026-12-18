# Decent Phone

A free Android app for families in Pakistan. It finds the apps that fill a phone with pop-up ads, and blocks nudity. The screens are in Urdu and English.

**Status: early test version.**

## What it does

**Clean my phone.** Checks every app the user installed for warning signs, such as drawing over other apps, a hidden icon, a fake name, or watching calls. It explains each one and opens Android's uninstall screen. "Did a pop-up just appear?" lists the apps that opened in the last 15 minutes, including ones that came with the phone.

**Block nudity.**

- *Bad websites:* adult, dating and scam sites do not open in any app. Google and YouTube stay in their safer modes.
- *Reels, videos and pictures:* in video apps and browsers, the screen is covered and muted when uncovered private parts or phrases such as "click here to meet" appear. Picture checks need Android 11 or newer.
- Bad words are matched in English, Roman Urdu / Hindi, Urdu and Hindi, including tricks such as "s3x". Swear words can be allowed.
- *Lock whole apps* such as TikTok, for small children.
- *Keep protection on:* guides the user through each phone brand's battery settings, and warns if blocking stops.
- *Uninstall protection:* the phone's own screens for removing or switching off Decent Phone are covered. The PIN opens them for 5 minutes.
- *Time limits:* minutes a day for video apps, and a night lock from 10 pm to 6 am.
- *New apps* are checked when installed. Suspicious ones are locked until a parent decides. A full scan also runs every week.
- *This week:* how many videos, pictures and websites were blocked. Nothing is saved except the counts.
- *Optional:* cover cleavage and revealing clothes too. This also covers bikinis and some tight clothes.
- A PIN is needed to turn protection off inside the app.

## What it cannot do

- It makes mistakes. Some nudity can show for a moment or be missed, and some normal content can be covered.
- It is not an antivirus, and the scan skips apps that came with the phone.
- It reads words on screen, not spoken words or text drawn inside a video.
- Someone with the phone's own settings can still turn it off or uninstall it.
- A phone with its own "Private DNS" address, or another VPN, bypasses the website filter.

## Privacy

- Pictures, screen text and the app list stay on the phone. Nothing is saved or uploaded.
- Only the apps listed in `res/xml/screen_guard.xml` are looked at. WhatsApp, messages and bank apps are not on the list.
- With website blocking on, website names (not pages or messages) go to Cloudflare's family DNS, 1.1.1.3.

## Updates and the website list

Twice a day the app asks GitHub whether a newer version exists and downloads `blocklist.txt` from this repository. Add a website to that file and every phone blocks it within a day.

Raising `versionName` in `app/build.gradle` on `main` publishes a new release automatically.

## Permanent signing key

Add two repository secrets (Settings > Secrets and variables > Actions): `KEYSTORE_BASE64` (the `.jks` file, base64) and `KEYSTORE_PASSWORD`. Releases are then signed with that key, so updates install over the old version. Keep a backup of the key; without it, no update can replace the installed app.

## Get the test app

Open the **Actions** tab, pick the latest green run on `main`, and download `decent-phone-test-app`.

No Android phone? Install Android Studio, start a virtual phone, and drag the `.apk` from `decent-phone-for-laptop-emulator` onto it. On a Mac with an Apple chip, use `decent-phone-test-app` instead.

## Where things are

- `RiskScorer.java`: scanner rules and points.
- `Words.java`, `Domains.java`: blocked phrases and websites.
- `FilterVpn.java`, `Dns.java`: website filter.
- `ScreenGuard.java`, `NudityDetector.java`: screen check, picture model and cover.
- `MainActivity.java`: the screen. Text is in `res/values` and `res/values-ur`.
- `app/src/androidTest`: tests that run on a virtual phone for every change.

Never commit signing keys to this repository.

## Other people's work

- Picture model: `320n.onnx` from [NudeNet](https://github.com/notAI-tech/NudeNet) 3.4.2, based on Ultralytics YOLOv8n. The Python package is labelled MIT; Ultralytics publishes YOLOv8 under AGPL-3.0. Check both before using the model in a closed-source product.
- [ONNX Runtime](https://onnxruntime.ai), MIT.
- Test photo of astronaut Eileen Collins: NASA, public domain.

## Licence and name

The code is under the [GNU GPL v3](LICENSE). If you share a changed version, you must share its source too.

The licence covers the code, not the name "Decent Phone" or its logo. Please give your version a different name and logo. Only builds published from this repository are official.
