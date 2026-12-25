<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/plasma-logo-horizontal-white.svg">
    <img src="docs/images/plasma-logo-horizontal-graphite.svg" alt="Plasma" height="64">
  </picture>
</p>

<p align="center">
  <b>An IPTV player for Android TV that is also the TV's home screen.</b><br>
  Press Home and your last channel keeps playing behind your favorites, the guide, movies, series, recordings and your apps.
</p>

<p align="center">
  <a href="https://github.com/gureetk/plasma/actions/workflows/build.yml"><img src="https://github.com/gureetk/plasma/actions/workflows/build.yml/badge.svg?branch=main" alt="Build status"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0--or--later-0B0B0D" alt="License: GPL-3.0-or-later"></a>
  <img src="https://img.shields.io/badge/Android%20TV-8.0%2B-0B0B0D?logo=android" alt="Android TV 8.0 and later">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-0B0B0D?logo=kotlin" alt="Kotlin and Jetpack Compose">
  <a href="https://github.com/gureetk/plasma/releases/latest"><img src="https://img.shields.io/github/v/release/gureetk/plasma?label=download&color=0B0B0D" alt="Download the latest release"></a>
</p>

<p align="center">
  <img src="docs/images/home.jpg" alt="Plasma's Home: a match plays behind the menu, with Live TV, TV Guide, Movies, Series, Catch-up and Recordings, and favorite channels along the bottom" width="100%">
</p>

> [!IMPORTANT]
> **Plasma comes with no channels, playlists or subscriptions.** It plays a service you already have: an Xtream Codes login, a Stalker (MAG) portal, or an M3U playlist with an XMLTV guide. Issues and pull requests that add, ask for or link to streams, playlists or providers will be closed.

## Features

**Live TV**
- A channel list with a live preview, channel numbers you can type, and favorites in your own order
- The TV Guide by day, with reminders, and search across your guide, movies and series
- Catch-up and Start Over from your provider's archive, pausing and rewinding any channel, and local catch-up for channels without an archive
- Multiview: up to four channels at once, as many as your TV can decode
- One channel from several sources, which fails over to the next source when one drops

**Movies and series**
- Your provider's catalog by category, with each title's page, My List and Mark as Watched
- Carry on where you stopped, with the next episode up next and Continue Watching on Home
- Dolby Vision and HDR10+ movies through Android's own player

**Recordings**
- Record a program or a whole series, on time even with the TV off
- Save them on the TV, a USB drive or a network folder, named so Jellyfin picks them up with their details and artwork

**Your TV's home screen**
- The Home button opens Plasma, through an Accessibility override or by replacing Google TV Home, which Plasma does from the TV itself and can undo
- Your apps and inputs, a screensaver, and picture-in-picture when you open another app, on TVs that have it
- Continue Watching from other apps and from your Jellyfin server

**Playback**
- mpv first, with libVLC and Android's own player as fallbacks, switching on the same connection when a stream won't play
- Frame-rate matching, sound passed through to your receiver, a volume level per channel, and sound and subtitle tracks chosen by your language
- Picture Size, a sleep timer, and the stream's details in Player Options

**For everyone at home**
- Up to six profiles, each with its own favorites, history and resume points, including kids and guest profiles
- Parental controls with a PIN: locked channels and groups, adult groups, and an age limit from your guide's ratings
- Your phone as a remote and keyboard: the TV serves the page, so there's nothing to install. You can add a source from your phone too.
- Favorites, categories, hidden channels and locks organized from a computer's or a phone's browser, with Edit in a Browser

No ads, no analytics, and no account to create.

## Screenshots

<table>
  <tr>
    <td width="50%"><img src="docs/images/live-tv.jpg" alt="Live TV: groups, the channels with what's on, and a live preview with the channel's schedule"><p align="center">Live TV</p></td>
    <td width="50%"><img src="docs/images/guide.jpg" alt="The TV Guide: a grid of channels and programs by day, with a live preview of the program on now"><p align="center">TV Guide</p></td>
  </tr>
  <tr>
    <td><img src="docs/images/player.jpg" alt="The player: a match full screen, with the program, a timeline and the controls"><p align="center">Player</p></td>
    <td><img src="docs/images/multiview.jpg" alt="Multiview: four channels playing at once"><p align="center">Multiview</p></td>
  </tr>
  <tr>
    <td><img src="docs/images/continue-watching.jpg" alt="Home's rows: Continue Watching, New in Movies and Apps"><p align="center">Continue Watching</p></td>
    <td><img src="docs/images/movie.jpg" alt="A movie's page, with its title art, plot, badges and Resume"><p align="center">Movies</p></td>
  </tr>
</table>

The screens come from the app's own screenshot tests, on its made-up sample channels and titles.

## Download

Plasma isn't on Google Play. Download it from the [latest release](https://github.com/gureetk/plasma/releases/latest), which has three APKs:

- **Many TVs and streamers**, including the Chromecast with Google TV, which run 32-bit Android even on a 64-bit chip: `app-armeabi-v7a-release.apk`
- **64-bit Android TV**, such as the Android TV emulator on an Apple-silicon Mac: `app-arm64-v8a-release.apk`
- **Not sure?** `app-universal-release.apk` works on both, and is bigger.

Plasma needs Android 8.0 or later. Each release's `SHA256SUMS` lists the APKs' SHA-256.

**With Downloader, on the TV:**

1. Install **Downloader by AFTVnews** from Google Play on the TV, or from the Amazon Appstore on a Fire TV.
2. Turn on Developer options: open **Settings › System › About** and press OK on **Android TV OS build** seven times.
3. Let Downloader install apps: in **Settings › Apps › Security & restrictions › Unknown sources**, turn on Downloader. Some TVs ask the first time Downloader installs something instead. On a Fire TV, it's **Install unknown apps** in **Settings › My Fire TV › Developer Options**.
4. Open Downloader, type `plasma.gureet.ca/tv` and choose **Go**.
5. Choose your file, then **Install**.

**From a computer on the same network:**

1. On the TV, turn on Developer options and Network debugging (or Wireless debugging).
2. Then:

   ```sh
   adb connect <tv-ip>:5555
   adb install -r app-armeabi-v7a-release.apk
   ```

Once installed, Plasma updates itself from **Settings › About › Plasma Update**, after asking.

**Test builds:** Plasma Dev, built from each change, is on the [Releases page](https://github.com/gureetk/plasma/releases) as pre-releases, with APKs named `-dev`. Plasma Dev (`ca.gureet.plasma.dev`) and Plasma (`ca.gureet.plasma`) are signed with different keys and install side by side.

**Fire TV:** Plasma runs as an app on Fire TV devices with Fire OS 7 or later, such as the Fire TV Stick 4K Max, the Fire TV Cube and Fire TV televisions. Install it the same way, with **ADB debugging** turned on in **Settings › My Fire TV › Developer Options** (if Developer Options isn't there, select the device's name in **Settings › My Fire TV › About** seven times). Fire OS keeps Amazon's home screen, so Plasma opens from your apps there, and its Home Screen settings don't apply. Fire TV devices with Vega OS, such as the Fire TV Stick 4K Select, can't install Android apps. Plasma hasn't been tested on a Fire TV yet.

## Getting started

1. Open Plasma. Until you add a source it shows made-up sample channels, so you can look around.
2. Add your service in **Settings › Portals & Playlists › Add Portal or Playlist**: an Xtream Codes login, a Stalker portal (Plasma makes a MAC address for the TV, or you can type the one your provider registered), or an M3U playlist with its XMLTV guide. It's quickest from your phone: scan the code on that screen and type there.
3. Make Plasma your home screen in **Settings › Launcher & Home › Home Screen** (not on a Fire TV).
4. To use your phone as a remote, open **Settings › Remote & Buttons › Phone Remote**.

## Status

Plasma 1.1.0 is the latest release: [what's new](docs/releases/1.1.0.md). The milestones come from the [design brief](docs/DESIGN.md):

| | Milestone | Status |
|---|---|---|
| M0 | Foundations: the design system, and every screen on sample data | Done |
| M1 | Live TV on VLC, with its guide | Done |
| M2 | The Guide by day, catch-up and Start Over, reminders and search | Done |
| M3 | Stalker portals, several sources with failover, mpv, channel numbers | Done |
| M4 | Movies and series, resume and Continue Watching, Dolby Vision | Done |
| M5 | The launcher: the Home button, apps and inputs, the screensaver, updates | Done |
| M6 | Recording, the rewind buffer and local catch-up | Done |
| M7 | Profiles, parental controls, Multiview and the phone remote | Done |
| M8 | Hardening and the first release | Done |
| M9 | Plasma Remote apps for Android and iPhone | Planned |

What to check on a TV is in [docs/testing.md](docs/testing.md).

## Building from source

You need JDK 21 and the Android SDK (platform 37).

```sh
./gradlew :app:assembleDebug                              # debug build: ca.gureet.plasma.debug
./gradlew :app:assembleDev                                # test build:  ca.gureet.plasma.dev ("Plasma Dev")
./gradlew testDebugUnitTest -Proborazzi.test.verify=true  # unit tests, and screens compared with their reference images
./gradlew recordRoborazziDebug                            # update the reference images after a deliberate UI change
```

Every screen has a reference image at 1920 × 1080 in its module's `src/test/screenshots`, named after its design board (`feature/home/src/test/screenshots/01-home.png`). CI fails a pull request whose screens no longer match them. `tools/gen_readme_images.py` makes this README's screenshots from them.

<details>
<summary>How the code is laid out</summary>

<br>

The modules follow section 6.2 of the brief.

| Module | What it holds |
|---|---|
| `app` | The TV app: navigation, and everything wired together |
| `core/design` | The design system: colors, type, focus and components |
| `core/model`, `core/database`, `core/data`, `core/network` | Settings and models, the Room database, the repositories, and HTTP with redacted logs |
| `core/fixtures`, `core/testing` | The made-up sample world the screens run on, and the screenshot tests' base |
| `source/xtream`, `source/stalker`, `source/m3u`, `epg` | A client for each kind of source, and the XMLTV guide |
| `channels`, `stream` | Merging and numbering channels; the stream hub, which opens live streams for the players and keeps the rewind buffer |
| `player/core`, `player/vlc`, `player/mpv`, `player/media3` | The player and its three engines |
| `feature/*` | The screens |
| `launcher`, `adb`, `update` | The Home button, apps and inputs; Plasma's own ADB client, for replacing Google TV Home; updates |
| `recording` | Recordings, local catch-up and network folders |
| `pairing`, `remote`, `remote-protocol`, `editor` | The pages the TV serves to phones and computers: adding a source, the phone remote with its protocol, and Edit in a Browser |
| `integrations/jellyfin`, `integrations/watchnext` | Jellyfin, and Android's Play Next row |

</details>

<details>
<summary>Publishing a release</summary>

<br>

Plasma reads `update.json`, which lists each APK with its SHA-256, and the baseline profile Android's installer compiles the update with, for each range of Android versions: Plasma Dev from the `dev` pre-release, which CI points at each new build on `main` or started by hand, and Plasma from the newest release.

A release is built and signed by the Release workflow, with the release key, which only version tags can use. Set the version in `app/build.gradle.kts` (`plasmaVersion`; the versionCode comes from it), write its notes in `docs/releases/<version>.md`, merge both, and push the tag:

```sh
git tag v1.1.0 && git push origin v1.1.0
```

The workflow builds the APKs, checks they're signed with the release key and ready for 16 KB memory pages (`tools/check_16kb.py`), and puts them on a draft release with `update.json`, the profiles, `SHA256SUMS` and R8's mapping. The release is public once the draft is published on GitHub. To make a draft again, delete it and the tag, and push the tag again.

`plasma.updates.release` and `plasma.updates.dev` point a build at an update file somewhere else.

</details>

## Documentation

- [docs/DESIGN.md](docs/DESIGN.md): the design and build brief
- [docs/decisions.md](docs/decisions.md): what's been decided since the brief
- [docs/testing.md](docs/testing.md): what to check on a TV, milestone by milestone
- [docs/design/screens](docs/design/screens): the approved design boards

## Contributing

Bug reports and ideas are welcome: use the issue forms. Before opening a pull request, read [CONTRIBUTING.md](CONTRIBUTING.md), and follow the [code of conduct](CODE_OF_CONDUCT.md). If you've found a security problem, please report it privately, as [SECURITY.md](SECURITY.md) explains.

## License

Plasma is free software, released under the [GNU General Public License v3.0 or later](LICENSE). The phone remote protocol and the phone apps, when they arrive, will be under the Apache License 2.0, as noted in their folders. The bundled fonts are under the SIL Open Font License 1.1. The SPAKE2 code in `adb/src/main/java` is Flyfish233's spake2-java, under the GNU General Public License v3.0, and the curve libraries it uses are under the MIT License. The sample art in `docs/design` and in the test fixtures is made up and isn't real channel or film branding.

## Acknowledgements

Plasma is built on [libVLC](https://www.videolan.org/vlc/libvlc.html), [mpv](https://mpv.io) (through [Plasma's own build](https://github.com/gureetk/plasma-libmpv) of Findroid's [libmpv-android](https://github.com/jarnedemeulemeester/libmpv-android)), [AndroidX Media3](https://developer.android.com/media/media3), the [Jellyfin Kotlin SDK](https://github.com/jellyfin/jellyfin-sdk-kotlin), [smbj](https://github.com/hierynomus/smbj), [OkHttp](https://square.github.io/okhttp/), [Coil](https://coil-kt.github.io/coil/), [ZXing](https://github.com/zxing/zxing), [spake2-java](https://github.com/Flyfish233/spake2-java) and [curve25519-elisabeth](https://github.com/cryptography-cafe/curve25519-elisabeth), and tested with [Robolectric](https://robolectric.org) and [Roborazzi](https://github.com/takahirom/roborazzi). Its type is set in Instrument Sans, Cormorant Garamond, Unbounded and Space Mono.
