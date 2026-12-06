# ReXUI App

Android app for [ReXUI](https://github.com/chaliraza777/ReXUI) panels: keep all your VPS panels in one place and open any of them with one tap.

- Add a server with its **panel link, username and password**. The app checks the link and the login first.
- Flag, city and provider of each server are found by themselves.
- Online / offline and ping for every server.
- The panel opens inside the app and logs in by itself (2FA and captcha still work).
- Downloads (backups, configs, QR codes), share and copy work inside the app.
- Self-signed panel certificates are saved when you add the server. If the certificate changes later, the app asks first.
- Links, usernames and passwords are saved only on the phone, encrypted with the Android Keystore.
- Optional **App lock** with fingerprint or the phone's screen lock (menu → App lock).
- English, فارسی, Русский, 中文, العربية (follows the phone's language).

Needs Android 8 or newer. Works with every ReXUI version, no change on the server.

## Build (GitHub Actions, no PC needed)

Every push to `main` (or **Actions → Build APK → Run workflow**) builds the app. The APK is in **Releases**.

The first build makes a signing key: open that run, download **signing-key**, copy the text inside `SIGNING_KEY.txt`, and save it in **Settings → Secrets and variables → Actions → New repository secret** with the name `SIGNING_KEY`. Then delete that run and run **Build APK** again.

Keep the `SIGNING_KEY` secret: every update must be signed with the same key, or Android will not install it over the old app.
