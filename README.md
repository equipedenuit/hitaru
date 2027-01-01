<p align="center"><img src="docs/icon.png" width="96" alt="" style="border-radius:22px"></p>

<h1 align="center">Hitaru</h1>

<p align="center"><b>See how much time you spend in Japanese.</b></p>

Hitaru is a small Android app that adds up your immersion time. It counts the apps you read, watch, and listen in, without a timer to start or stop, and shows the time per week, month, and year.

It is named after 浸る (*hitaru*), to soak or to be immersed. It works with any app. [Mimizuku](https://github.com/equipedenuit/mimizuku), [Terebi](https://github.com/equipedenuit/terebi), and Chimahon are recognized from the start.

## Features

### Follow the time

<p align="center">
  <img src="docs/screenshots/today.jpg" alt="Time of the day, and statistics of the week" width="300">
  <img src="docs/screenshots/calendar.jpg" alt="One month and the calendar" width="300">
</p>

- **Nothing to start.** Android already records how long each app is on the screen. Hitaru reads it for the apps you choose.
- **Weeks, months, and years.** Go back to any period, and touch a column to see the time of each app. The calendar shows which days had some Japanese.
- **Time from before the app.** Hitaru also takes the older weekly, monthly, and yearly totals that Android kept.
- **Lookups count.** Time in [Fukidashi](https://github.com/equipedenuit/fukidashi) goes to the app you are reading in.

### Read on an e-reader

<p align="center">
  <img src="docs/screenshots/eink.jpg" alt="Hitaru in E-ink mode, black on white" width="420">
</p>

- **E-ink mode.** Black on white, patterns instead of colors, and pages instead of scrolling. Page and volume buttons turn the pages.

### Add up several devices

- **One total.** A small program on your computer adds up the phone, the e-reader, and the time in Terebi on the computer. This is optional.

## Requirements

- A phone, a tablet, or an e-reader with **Android 8** or later
- To add up several devices: a **Linux** computer with Python 3 (and `avahi-utils`, to be found on the Wi-Fi without an address)

## Installation

### 1. Install the app

1. On the device, open the [latest release](https://github.com/equipedenuit/hitaru/releases/latest), and download an `.apk` file: **Hitaru-E-ink** for an e-reader, or **Hitaru** for any other device. They are the same app, and E-ink mode can be changed in the settings.
2. Open the file. If Android asks, allow the browser to install apps.

### 2. Allow usage access

1. Open **Hitaru**, and press **Open Usage Access**.
2. Choose **Hitaru** in the list, and allow access.
3. If Android blocks the setting, go back to Hitaru, press **Open App Information**, and then choose **⋮ → Allow restricted settings**. Then try again.

### 3. Choose the apps

1. Open the settings with the gear button, and turn on the apps to count under **Tracked Apps**. The time of an app that is turned off leaves the totals, and comes back when the app is turned on again.
2. If you use Mimizuku, enter the address of its server. Its own statistics are then used, which also include listening with the screen off.

### 4. Add up several devices (optional)

1. On the computer, download this repository, and open a terminal in its folder.
2. Run `python3 hub/hub.py --code`. It shows your sync code.
3. Run `python3 hub/hub.py`, and leave it open. To start it with the computer instead, see [Notes for developers](docs/DEVELOPMENT.md).
4. On each device, connect to the same Wi-Fi, open the settings of Hitaru, and type the sync code under **Other Devices**.

Away from home, a device can reach the computer through [Tailscale](https://tailscale.com). Enter the Tailscale address of the computer and the port, such as `100.64.0.1:8797`.

## Privacy and risks

Hitaru has no account and no analytics. The time stays on your devices.

| Feature | Service | What it receives |
|---|---|---|
| Mimizuku time | Your Mimizuku server | A request for its statistics |
| Several devices | Your computer | The name of the device, the tracked apps, and their time |

Keep in mind:

- **The app on the screen counts, even when idle.** Menus and pauses are included.
- **The sync is signed, not encrypted.** Nobody can change the figures without the code, but someone on the same Wi-Fi could read them.
- **Older totals have no days.** They appear in the weeks, the months, and the total, and not in the calendar.

## Troubleshooting

| Problem | Solution |
|---|---|
| The time stays at 0 | Check that usage access is allowed, and that the app is turned on in the settings. |
| Mimizuku is not reachable | Check the address in the settings, and the connection to the server. |
| Another device is missing | Open Hitaru on that device first, and then on this one. Check that both use the same sync code. |
| The computer is not found | Enter its address and the port in the settings, such as `192.168.1.20:8797`. |

To build the app or change it, see [Notes for developers](docs/DEVELOPMENT.md).

## Credits and license

Hitaru is licensed under **GPL-3.0**. The idea of an immersion tracker comes from [Mikan](https://chromewebstore.google.com/detail/kmjcmgkhjajkhgphmjgocgfdgnooojfc), a browser extension for YouTube; Hitaru shares none of its code or artwork. The app icon is the [温泉に入るカピバラ illustration](https://www.irasutoya.com/2016/05/blog-post_31.html) by いらすとや (Irasutoya), used under [its terms of use](https://www.irasutoya.com/p/terms.html); its copyright stays with the author. The design follows [Obi](https://github.com/equipedenuit/obi), shared with Mimizuku, Terebi, and Fukidashi. The fonts are [Instrument Sans](https://github.com/Instrument/instrument-sans) and [Shippori Mincho](https://github.com/fontdasu/ShipporiMincho), both under the SIL Open Font License.
