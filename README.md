<p align="center"><img src="assets/rexui-logo.png" alt="ReXUI" width="520"></p>

# ReXUI App

Android app for [ReXUI](https://github.com/chaliraza777/ReXUI) panels: keep all your VPS panels in one place and open any of them with one tap.

### New in 1.1
- **New purple ReXUI logo.**
- **Add / edit user:** device limit 2 by default (WireGuard 1), **speed limit** (Mbps) for SSH, OpenVPN, UDP and WireGuard users.
- **How to connect** on the user screen for every type (host, ports, login, OpenVPN, Hysteria2, UDP Custom, WireGuard, DNS, V2Ray ports), copy one or all, and the panel's **WebSocket payloads** for SSH users. WireGuard and UDP Custom in Config & QR.
- **Update dot** on the Settings tab when a new version is out.
- **Ban an IP from one user** (⛔ next to each connected device): 1 hour, 24 hours, 7 days or always. Only that account is closed for the IP, other users on the same IP still work. Banned IPs list with **Unban** on the user screen (needs panel 2.1.7).
- **New UUID** and **New subscription link** buttons on the user screen.
- **Online tab:** everyone connected on all servers, where from (flag, city, provider), V2Ray / SSH / OpenVPN / WireGuard, live speed, sharing warning, and **kick one device** (needs panel 2.1.6).
- **User screen:** action tiles, connected devices with country, city and provider, and ✕ to kick just that device.
- **Themes:** Dark, Light, Purple (◐ on the Servers tab, or Settings). New logo, rounded popups, Hide screen option.
- **New look** with bottom tabs: **Servers · Users · Alerts · Settings**, and a round **+** button.
- **Servers:** summary on top (servers online, users online, today's traffic, average ping) and new cards with CPU / RAM bars, live speed line, users online and today / month traffic.
- **Server screen** (tap a card): ping, uptime, CPU, RAM, disk, today's traffic by hour (vs yesterday), 24 h speed chart, protocols of the last 30 days, quick actions (open panel, Speedtest by Ookla, users, add user, restart Xray, **backup download**) and recent alerts.
- **Users:** grouped by server (tap a header to fold it), avatar, data bar with %, coloured days left and status. **⋮ quick menu** with Edit, +30 days, Disable and **UNDO**. **Select many** (☑) for +30 days, +10 GB or disable.
- **Config & QR** on the user screen: every link of the user (VLESS, VMess, Trojan, … and the subscription) with its QR, the raw text, Copy and Share.
- **Alerts tab:** problems of all servers in one list (offline, service stopped, high CPU / RAM / disk, users expiring or almost out of data) and the panel's activity log.
- **Settings tab:** alerts, expiry reminder, app lock, export / import, updates.

- Add a server with its **panel link, username and password**. The app checks the link and the login first.
- Flag, city and provider of each server are found by themselves.
- Server cards in the panel's dark style: online / offline, ping, **users, online now, CPU, RAM and today's traffic**. Pull down to refresh.
- **Users of all servers in one place:** search, filters (expiring, low data, online, disabled), **+30 days, +10 GB**, enable / disable, delete.
- **Add a user of any type** from the app: V2Ray, SSH, SSH + V2Ray, OpenVPN, UDP Custom, WireGuard, DNS + V2Ray. Pick the server, the inbounds and a template (30 days · 50 GB …).
- **User screen:** usage of the last 30 days as a chart, connected IPs, and every action: edit, +30 days, +10 GB, kick, reset data, enable / disable, delete.
- **Edit a user:** password, days (add / set from today / never), GB, devices, inbounds, note.
- **Trial** in one tap, the panel's own trial: 24 hours, 2 GB, deleted by itself at the end.
- **Share a user** in one tap: his page link + QR, password, SSH host and ports, WireGuard / OpenVPN file, straight to WhatsApp.
- **Daily expiry reminder** at 9:00: users that end in 3 days or are almost out of data.
- **Offline alerts:** a notification when a server stops answering, and again when it is back (checked about every 15 minutes).
- **Updates:** the app tells you when a new version is out.
- **Export / import** the server list in a password-protected file, to move to a new phone.
- Long press a server (or ⋮): open panel, edit, copy the panel link, open in browser, move up, remove.
- The panel opens inside the app and logs in by itself (2FA and captcha still work).
- Downloads (backups, configs, QR codes), share and copy work inside the app.
- Self-signed panel certificates are saved when you add the server. If the certificate changes later, the app asks first.
- Links, usernames and passwords are saved only on the phone, encrypted with the Android Keystore.
- Optional **App lock** with fingerprint or the phone's screen lock (Settings → App lock).
- English, فارسی, Русский, 中文, العربية (follows the phone's language).

Needs Android 8 or newer. Works with every ReXUI version, no change on the server.

## Download

Get the latest APK from **[Releases](https://github.com/chaliraza777/ReXUI-App/releases/latest)**, open it on the phone and install.

## 📄 License

ReXUI App is free software under the **GNU General Public License v3.0**, with **additional terms under section 7(b)** (see [NOTICE](NOTICE)): a copy or changed version must stay GPL-3.0 with its source public, keep the copyright **© 2026 Ali (chaliraza777)**, show "Based on ReXUI App by Ali (chaliraza777)" in the app, and not use the ReXUI App name or logo as its own.

Security problem? Please report it privately: see [SECURITY.md](SECURITY.md).

© 2026 Ali ([chaliraza777](https://github.com/chaliraza777))
