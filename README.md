# Hitaru

Hitaru (浸る, “to be immersed”) is an Android app that adds up the time spent in Japanese: today, per week, per month, and on a calendar.

- **Apps.** Android records how long each app is on the screen. Hitaru reads it for the tracked apps. Terebi and Chimahon are tracked from the start, and any other app can be added in the settings. Time in Fukidashi counts for the app under it.
- **Mimizuku.** The listening time comes from the statistics of the Mimizuku server, so it includes every device and the time with the screen off.
- **E-ink mode.** Black on white, patterns instead of colors, and pages instead of scrolling. Page and volume buttons turn the pages.

Everything stays on the device. It needs Android 8 or later, and the usage access permission.

## Build

`./build.sh` makes the phone version, and `./build.sh eink` the same app with E-ink mode on. Put the address of a Mimizuku server in `server-url` to have it filled in. Keep the signing key in `~/.local/share/hitaru-build`.

## Credits

Icon: [温泉に入るカピバラ](https://www.irasutoya.com/2016/05/blog-post_31.html) by いらすとや (Irasutoya), used under [its terms of use](https://www.irasutoya.com/p/terms.html); its copyright stays with the author. Font: Instrument Sans (SIL Open Font License).
