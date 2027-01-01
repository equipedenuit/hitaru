# Notes for developers

- **Build** with JDK 17 or later and the Android SDK (platform 36, build tools 36.0.0), without Gradle: `./build.sh`, and `./build.sh eink` for the version with E-ink mode on. The APK is in `build/`.
- **Keep the signing key.** It is made on the first build, in `~/.local/share/hitaru-build`, outside the repository. Without it, an update cannot be installed over the app.
- **Personal builds.** `PERSONAL=1 ./build.sh` puts your own addresses (`server-url`, `hub-addresses`) and sync code in the app. Never share that APK. The settings are kept when a public build replaces it.
- **How it counts.** `Store.scan` reads the usage events of Android, which are kept for about ten days, so `SyncJob` counts every six hours. `Store.countPast` runs once per app and takes what the longer totals of Android hold beyond the counted days.
- **Mimizuku.** `/api/stats` gives the exact time of the last 14 days. For older days, the share of YouTube is only known per week.
- **The hub.** `hub/hub.py` listens on port 8797 on all networks of the computer, and keeps the time of each device in `~/.local/share/hitaru`. The larger value of a day wins, so a reinstalled app gets its history back. It announces itself as `_hitaru._tcp` with `avahi-publish` (package `avahi-utils`).
- **Start the hub with the computer:** put the repository in `~/hitaru`, copy `hub/hitaru-hub.service` to `~/.config/systemd/user/`, and then run `systemctl --user enable --now hitaru-hub`.
- **E-ink pages.** `MainActivity.paginate` puts whole blocks on pages. A new block should be shorter than a screen.
- **New version:** increase `VERSION_CODE` and `VERSION_NAME` in `build.sh`.
