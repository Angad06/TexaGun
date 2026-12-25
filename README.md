<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png" width="112" alt="HexaGun">
</p>

<h1 align="center">HexaGun</h1>

<p align="center">
  An unofficial Android music client for Spotify Premium and YouTube Music,
  built in Liquid Glass.
</p>

<p align="center">
  <a href="https://github.com/lullakhau/HexaGun/actions/workflows/build.yml"><img src="https://img.shields.io/github/actions/workflow/status/lullakhau/HexaGun/build.yml?branch=master&label=build" alt="Build status"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84" alt="Android 8.0 or later">
  <a href="LICENSE"><img src="https://img.shields.io/github/license/lullakhau/HexaGun" alt="Licence"></a>
</p>

<p align="center">
  <a href="#download"><b>Download</b></a> ·
  <a href="#features"><b>Features</b></a> ·
  <a href="#first-launch"><b>First launch</b></a> ·
  <a href="#faq"><b>FAQ</b></a> ·
  <a href="docs/DEVELOPMENT.md"><b>Building</b></a>
</p>

## Features

### Two sources, one app

- **Spotify or YouTube Music**, chosen at first launch and switchable in the
  settings. Home, search, the library and the player work the same on both.
- **Spotify**: your own account, with its playlists, library and Connect
  devices. Needs Premium.
- **YouTube Music**: the whole catalogue and the music videos, with no account
  needed. Sign in with Google to bring in your playlists, albums and followed
  artists.

### Two Spotify players

- **librespot**, the open player, on every phone.
- **Soloist**, Spotify's own official player (experimental, 64-bit phones):
  lossless FLAC, mixed playlists with automix transitions, Spotify's DJ with
  its voice, Jams with friends, smart shuffle and volume normalisation. Pick it
  in Settings → Playback → Audio → Player; a short guide sets it up.
- Downloaded songs and local files always play on librespot, and HexaGun passes
  from one player to the other with a crossfade. If Soloist stops working,
  HexaGun goes back to librespot by itself.

### Player

- The cover or the song's looping canvas video behind the controls.
- Music videos: switch from the song to its video in place, without losing the
  queue or the position, and keep watching in picture-in-picture.
- Radio from any song, and autoplay of similar songs when the queue ends.
- Crossfade between songs, with an option to skip trailing silence.
- A quality badge (FLAC, OGG, AAC...) with a menu to pick the quality. It shows
  when a song plays from its download, with the file's real format and bitrate.
- Sleep timer: after 5 to 60 minutes or at the end of the song, fading out
  before it stops.

### Audio effects

- Speed and pitch, each on its own, plus reverb.
- Presets, so "slowed + reverb" is one tap on any song.
- Karaoke: turn the voice down.
- Streaming quality that follows the connection, or a fixed one.
- Volume normalisation, from quiet to louder.

### Lyrics & share cards

- Synced lyrics, word by word where they exist and line by line otherwise.
- **Custom & dynamic lyrics colors**: keep classic white, pick any preset or
  custom hue, or let the lyrics ink and glow adapt dynamically to the current
  song's album art and background.
- Clean, unclipped lyrics glow without box borders on either side of lines.
- **Lyric share card studio**: long-press any lyric line to launch an animated
  word-by-word fly-in card creator with 8 watermark-free designs, peeking
  carousel, multi-line picker, live cover aura backdrop, and direct sharing.
- Translation into your language, under the original lines, and pronunciation
  in Latin letters for songs in other scripts (pinyin, romanised Korean, kana).
- Lyrics for your own music: a `.lrc` file beside the song (word by word with
  enhanced LRC) or lyrics stored in its tags.
- A lyrics delay, kept for each audio output, for Bluetooth headphones.

### Library and discovery

- Playlists, albums, artists and liked songs. Create, rename and delete
  playlists, add and remove songs, pin favourites, follow artists.
- A home page of shelves made for you, a **New** tab with releases and charts,
  and a **Radio** tab of stations, moods and genres.
- Search, with your recent searches kept (swipe one away to remove it).
- The music already on your phone, in a Local files shelf.
- Release dates on albums and in a song's menu.

### Offline

- Download playlists, albums and songs, from either source. A song kept by two
  playlists is downloaded once.
- Downloads over Wi-Fi only, and automatic downloads of your liked songs.
- Songs you listened to recently play offline too, from the cache (Spotify).
- Offline mode: play only what is on the phone.

### Spotify extras

- A **Connect** device, named after your phone: send playback to HexaGun from
  any other device, and control your other devices (queue, skips, volume keys)
  from it. Moving playback between two phones running HexaGun takes the song,
  the queue and the position along.
- No developer key needed: search, the library, likes, follows, the home feed
  and playlist editing go through Spotify's own services, as its apps use them.
- What your friends are listening to.
- Similar playlists at the end of each playlist.
- Song credits: performers, writers and producers.
- What you play is saved to your listening history, as it would be anywhere
  else you listen.

### Android Auto

- Browse playlists and recently played, search by voice, like a song or start a
  radio from the car.

### Look and language

- Every control, the tab bar, the player, the sheets and the menus are made of
  one refracting glass, with the iOS 27 material on Android 13 and later. Blur,
  refraction, tint and frost are adjustable, with a lighter mode for slower
  phones.
- Pure black pages for OLED screens.
- Thirteen languages: English, Italian, Spanish, French, German, Portuguese,
  Russian, Turkish, Hindi, Korean, Japanese, Vietnamese and Simplified Chinese,
  chosen independently of the phone's own.

## Download

Download the latest universal APK artifact (`HexaGun-universal.apk`) from the
[GitHub Actions workflow builds](https://github.com/lullakhau/HexaGun/actions/workflows/build.yml)
and install it. HexaGun needs Android 8.0 or later.

- Builds ship as a single **universal** APK covering both `arm64-v8a` and
  `armeabi-v7a` devices (including Soloist support on 64-bit phones).
- Every workflow build uses the same persistent signing key so new builds
  update directly over previous HexaGun installs without uninstalling.

<details>
<summary><b>The first minutes after installing are slower</b></summary>

Android takes a while to optimise a freshly installed app, and until it does
the interface is noticeably slower. To do it straight away, open the app once
and give it a few seconds, then run this with the phone connected:

```bash
adb shell cmd package compile -m speed-profile -f dev.lullakhau.hexagun
```

Run before the app has been opened, the command finds nothing to compile.

</details>

## First launch

HexaGun first asks where the music should come from. You can change it later in
the settings.

- **YouTube Music** plays straight away. Signing in with Google, from the
  settings, is optional.
- **Spotify** needs a Premium account, and signing in is all: HexaGun reads and
  changes everything through Spotify's own services. A free app of your own in
  Spotify's developer dashboard is optional, in the settings: HexaGun then also
  asks Spotify's Web API when one of those services fails.

## FAQ

**HexaGun does not appear in Android Auto.**
Android Auto only lists apps installed from the Play Store. Turn on "Unknown
sources" in Android Auto's developer settings and HexaGun shows up.

**Can I use a free Spotify account?**
No. A free account can sign in, but Spotify only streams to a client like this
one with Premium. YouTube Music works with no account at all.

**Soloist is not offered in the settings.**
Soloist runs only on 64-bit phones. The universal APK includes 64-bit support
for compatible devices.

**YouTube Music search works, but songs do not play.**
YouTube changes how its streams are served every so often. Update to the
latest workflow build, which is usually where the fix is.

## Disclaimer

HexaGun is not affiliated with, endorsed by or connected to Spotify or Google.
Both sources are used on terms they do not offer: it re-implements Spotify's
protocol, which Spotify's Terms of Service forbid, and reads YouTube Music
through the private endpoints its own web client uses. It cannot be published
on the Play Store, and you use it at your own risk. There is no warranty of any
kind; see the licence.

## Issues and feedback

- **Something broken**: [open an issue](https://github.com/lullakhau/HexaGun/issues/new/choose). If the app closed or froze, attach a report from Settings → About → Save a report.

## Building from source

Requirements, build steps, signing, the architecture and notes on the code are
in [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

## Licence

GPL-3.0-or-later. See [LICENSE](LICENSE).

The animated lyrics view,
[`LyricsView.kt`](app/src/main/java/dev/lelonio/square/ui/player/LyricsView.kt),
is ported from [Spicy Lyrics](https://github.com/Spikerko/spicy-lyrics) (AGPL-3.0),
and the lyric share card studio under
[`sharecard/`](app/src/main/java/dev/lelonio/square/ui/player/sharecard/) is
ported from [Spicy EX](https://github.com/amarinne/spicy-ex) (AGPL-3.0). Both
stay under AGPL-3.0, combined with the rest as section 13 of both licences
allows.
