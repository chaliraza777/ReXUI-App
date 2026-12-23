<p align="center"><img src="assets/banner.png" alt="ReXUI App" width="100%"></p>

<p align="center"><b>All your <a href="https://github.com/chaliraza777/ReXUI">ReXUI</a> panels in one Android app.</b><br>
Servers, users, inbounds, online devices and alerts, one tap away.</p>

<p align="center">
<a href="https://github.com/chaliraza777/ReXUI-App/releases/latest"><img src="https://img.shields.io/github/v/release/chaliraza777/ReXUI-App?style=for-the-badge&label=version&color=6d3df0" alt="Latest version"></a>
<a href="https://github.com/chaliraza777/ReXUI-App/releases"><img src="https://img.shields.io/github/downloads/chaliraza777/ReXUI-App/total?style=for-the-badge&color=16a34a&label=downloads" alt="Downloads"></a>
<a href="#-license"><img src="https://img.shields.io/badge/license-GPL--3.0-7c3aed?style=for-the-badge" alt="License GPL-3.0"></a>
<img src="https://img.shields.io/badge/Android-8%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8+">
</p>

<p align="center">
<a href="#-download"><b>⬇️ Download</b></a> &nbsp;·&nbsp; <a href="#-features"><b>✨ Features</b></a> &nbsp;·&nbsp; <a href="#-user-types"><b>👤 User types</b></a> &nbsp;·&nbsp; <a href="#-privacy--security"><b>🔒 Security</b></a> &nbsp;·&nbsp; <a href="#-whats-new"><b>🆕 What's new</b></a> &nbsp;·&nbsp; <a href="#-rex-family"><b>🧩 ReX family</b></a>
</p>

<p align="center"><b>🌐 English · فارسی · Русский · 中文 · العربية</b></p>

<p align="center">
<img src="assets/servers.png" alt="Servers with CPU, RAM, disk and live speed" width="19%"> <img src="assets/users.png" alt="Users of all servers" width="19%"> <img src="assets/user.png" alt="One user: usage, actions, connected devices" width="19%"> <img src="assets/inbounds.png" alt="Inbounds of a server" width="19%"> <img src="assets/settings.png" alt="Settings" width="19%">
</p>
<p align="center"><sub>Sample data</sub></p>

<p align="center">
<a href="https://github.com/chaliraza777/ReXUI"><img src="https://img.shields.io/badge/ReXUI%20Panel-server%20panel-16a34a?style=for-the-badge&logo=linux&logoColor=white" alt="ReXUI Panel"></a>
<a href="https://github.com/chaliraza777/ReXUI-App"><img src="https://img.shields.io/badge/ReXUI%20App-manage%20panels-6d3df0?style=for-the-badge&logo=android&logoColor=white" alt="ReXUI App"></a>
</p>

---

## ⬇️ Download

1. Get the latest APK from **[Releases](https://github.com/chaliraza777/ReXUI-App/releases/latest)**.
2. Open it on the phone and install.
3. Tap **+**, enter your **panel link, username and password**. The app checks the link and the login first.

Needs **Android 8 or newer**. Works with every ReXUI version, no change on the server.

## ✨ Features

### 🖥️ Servers
- One card on top for everything: today's traffic, live speed, servers and users online, ping
- Each server: flag, provider, **CPU, RAM and disk gauges**, live download and upload lines, data today and this month
- Server screen: updates, uptime of the last 7 days, services, 24 h speed, traffic by hour, protocols of the last 30 days
- Quick actions: open panel, **speed test with a live speedometer**, inbounds, restart Xray, **backup download**, copy the user list
- The panel opens inside the app and logs in by itself (2FA and captcha still work)

### 🔗 Inbounds
- List with on / off, add, edit, clone, order and delete, with the **same options as the panel** (Basics, Stream, Security, Sniffing, Advanced)
- A free port is picked for you, and Reality targets can be checked and found
- From Reality to TLS: the app shows what to change for port 443, one button does it

### 👥 Users
- **Users of all servers in one place**: search, filters (expiring, low data, online, fastest now), grouped by server
- **+30 days, +10 GB**, enable / disable, delete, also for many users at once, with **UNDO**
- User screen: 30-day usage chart, connected devices (country, city, provider), **kick one device**, **ban an IP**
- **Config & QR** for every link of the user, and **share** in one tap (page link, QR, login, files)
- **Trial** in a few taps (24 h, 2 GB, deletes itself): pick the type and the inbounds it gets

### 🟢 Online & alerts
- Everyone connected on all servers: where from, protocol, live speed, sharing warning
- **Offline notification** when a server stops answering, checked twice before it is said, and again when it is back
- Stopped services, high CPU / RAM / disk, users expiring or almost out of data
- **Daily expiry reminder** and a **daily report** with data, new users and the busiest users

### 🎨 App
- Themes: **Auto · Dark · Light · Purple**, and every icon in its own colour
- Bottom tabs **Servers · Users · Online · Alerts · Settings**
- Updates inside the app, and **Test updates** for those who want new versions early
- **Export / import** the server list in a password-protected file, to move to a new phone

## 👤 User types

<p align="center">
<img src="https://img.shields.io/badge/V2Ray-1677ff?style=for-the-badge" alt="V2Ray"> <img src="https://img.shields.io/badge/SSH-111827?style=for-the-badge&logo=gnubash&logoColor=white" alt="SSH"> <img src="https://img.shields.io/badge/OpenVPN-EA7E20?style=for-the-badge&logo=openvpn&logoColor=white" alt="OpenVPN"> <img src="https://img.shields.io/badge/WireGuard-88171A?style=for-the-badge&logo=wireguard&logoColor=white" alt="WireGuard"> <img src="https://img.shields.io/badge/UDP%20Custom-0891b2?style=for-the-badge" alt="UDP Custom"> <img src="https://img.shields.io/badge/DNS%20%2B%20V2Ray-7c3aed?style=for-the-badge" alt="DNS + V2Ray">
</p>

Pick the server, the inbounds and a template (30 days · 50 GB …). Device limit and speed limit (Mbps) per user. **How to connect** card with every detail for SSH, UDP, DNS and other non-V2Ray users.

## 🔒 Privacy & security

- Links, usernames and passwords stay **only on your phone**, encrypted with the Android Keystore
- Optional **App lock** with fingerprint or the phone's screen lock
- Self-signed panel certificates are saved when you add a server; if one changes later, the app asks first
- To show a server's flag, city and provider, its IP address is looked up once at ipwho.is
- No ads, no analytics, no account

## 🆕 What's new

- **Inbounds in the app**, with the same options as the panel
- **New look and new logo**: Dark is real black, Light is clean white, and every icon has its own colour
- **New server cards** with round gauges and live download / upload lines
- **Trial asks which inbounds to give**
- **Speedometer** in the speed test, for one server or all of them
- **Daily report** and steadier offline alerts

All details: **[Releases](https://github.com/chaliraza777/ReXUI-App/releases/latest)**

## 🧩 ReX family

<p align="center">
<a href="https://github.com/chaliraza777/ReXUI"><img src="https://img.shields.io/badge/ReXUI%20Panel-server%20panel-16a34a?style=for-the-badge&logo=linux&logoColor=white" alt="ReXUI Panel"></a>
<a href="https://github.com/chaliraza777/ReXUI-App"><img src="https://img.shields.io/badge/ReXUI%20App-manage%20panels-6d3df0?style=for-the-badge&logo=android&logoColor=white" alt="ReXUI App"></a>
</p>

<p align="center"><b>ReXUI Panel</b>: one-file VPS panel for SSH, V2Ray, OpenVPN, UDP, WireGuard and DNS tunnels.<br><b>ReXUI App</b>: all your ReXUI servers in one Android app (users, online, alerts, backups).</p>

## 📄 License

ReXUI App is free software under the **GNU General Public License v3.0**, with **additional terms under section 7(b)** (see [NOTICE](NOTICE)): a copy or changed version must stay GPL-3.0 with its source public, keep the copyright **© 2026 Ali (chaliraza777)**, show "Based on ReXUI App by Ali (chaliraza777)" in the app, and not use the ReXUI App name or logo as its own.

Security problem? Please report it privately: see [SECURITY.md](SECURITY.md).

<p align="center">Made with 💜 by <a href="https://github.com/chaliraza777">Ali (chaliraza777)</a> · Part of the <a href="https://github.com/chaliraza777/ReXUI">ReXUI</a> family</p>
