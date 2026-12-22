<h1 align="center">Ghostly</h1>

<p align="center">
  A simple, offline music player for Android.<br>
  It plays the audio files on your phone. The only online part is optional Last.fm scrobbling.
</p>

<p align="center">
  <a href="https://github.com/ghostmikz/ghostly/releases/latest"><img src="https://img.shields.io/github/v/release/ghostmikz/ghostly?style=flat-square&label=release&color=c0392b" alt="Latest release"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3ddc84?style=flat-square" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7f52ff?style=flat-square" alt="Kotlin, Jetpack Compose">
  <a href="LICENSE"><img src="https://img.shields.io/github/license/ghostmikz/ghostly?style=flat-square&color=555" alt="License"></a>
</p>

<p align="center">
  <a href="https://github.com/ghostmikz/ghostly/releases/latest"><img src="docs/readme/get-it-on-github.png" height="72" alt="Get it on GitHub"></a>
</p>

<p align="center">
  <img src="docs/readme/hero.png" width="900" alt="Listen Now, the player and the Library">
</p>

<p align="center">
  <img src="docs/readme/gallery.png" width="900" alt="Album, Queue and Replay">
</p>

<p align="center">
  <img src="docs/readme/landscape.png" width="760" alt="The player in landscape">
</p>

<p align="center"><sub>Music in the screenshots is Creative Commons, from the Internet Archive netlabels collection:
ProleteR, Boogie Belgique, Candlegravity, Poodleplay Arkestra and The Underscore Orkestra.</sub></p>

## Install

1. Download the latest `ghostly-vX.Y.Z.apk` from [Releases](https://github.com/ghostmikz/ghostly/releases/latest) on your phone.
2. Open it. Android asks once to allow installing apps from your browser or file manager.
3. Allow Ghostly to read your music when it asks.

New versions install over the old one and keep your playlists, history, likes and settings.
Needs Android 8.0 or newer.

### Get updates automatically

[Obtainium](https://github.com/ImranR98/Obtainium) installs Ghostly from this page and updates it whenever a new version comes out. With Obtainium on your phone, tap the button below, or add `https://github.com/ghostmikz/ghostly` in Obtainium yourself.

[<img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="54">](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/ghostmikz/ghostly)

## Features

**Playing music**
- Shuffle, repeat, queue with drag to reorder, "Play next", swipe the player or mini player to change songs
- Crossfade between songs (0 to 12 seconds), a soft fade on play, pause and skip, skip silence, sleep timer (after this song, presets or a custom time)
- Synced lyrics, from tags inside the file or `.lrc` files in a folder you pick
- Hold a lyric line to pick lines and share them as a picture
- Audio visualizer behind the player buttons: Bars, Wave or Glow, with an optional blur
- Opens the phone's built-in equalizer
- Keep playing: when the queue ends, the next album starts (off by default)

**Your library**
- Songs, artists, albums, playlists and folders, with search that matches any words in any order, ignores accents and finds untagged songs by file name
- A–Z strip on long lists to jump to a letter
- Long-press to select songs, then play them next, add them to a playlist, like or hide them
- Sort by title or by date added or changed
- Playlists, with Liked always first; reorder, rename and delete
- Import playlists from a computer or another player (.m3u, .m3u8, .pls, .xspf, .wpl, .cue), and export any playlist as .m3u8
- Edit a song's tags (title, artist, album, album artist, track, disc, year, genre) in MP3 and FLAC files (Android 11+)
- Find duplicate songs, and hide songs you never want to see
- Choose which folders are in your library (leave out WhatsApp audio, voice notes and the like)

**Look and feel**
- Floating tab bar and mini player, and a player that takes its colours from the album cover
- Three player looks: the cover, a spinning record with an arm you drag to seek (16 record finishes), or a big poster with the sung line under it and the seek bar along its curved edge
- Album and artist pages take their colours from the cover
- Light and dark themes, optional Liquid Glass tab bar (Android 12+), landscape layout
- Keep the screen on while the player is open, or always
- Listen Now: shelves built from your own listening (recently played, most played, recently added)
- Replay: your top songs, artists, albums and genres, with story cards and a picture you can share

**Around the phone**
- Home screen widgets: 2x2, 4x2 and a 4x1 capsule with Like and Shuffle
- Quick Settings tile to play and pause
- Voice search ("play ... on Ghostly") and Android Auto (not yet tried in a real car)
- Last.fm: scrobbling and "now playing"; scrobbles made offline are sent when the internet is back

**For audio fans** (experimental, not yet tested on real hardware)
- 16-bit or 32-bit float output, and a setting to prefer a USB DAC
- Bit-perfect output to a DAC: Android 14's USB mode, AAudio exclusive for built-in DACs,
  or Ghostly's own USB driver with the DAC's volume

**Your data**
- Export and import settings, history, playlists and Replay as one JSON file
- Moving to a new phone: history, likes and playlists find your songs again by title, artist and length

## Privacy

Ghostly has no ads, no accounts and no tracking. Everything (history, playlists, Replay)
stays on your phone. The only thing that goes online is Last.fm, and only if you sign in.
Your Last.fm sign-in is never included in Android's cloud backup.

## Build

Needs JDK 17+ and the Android SDK, with NDK 27.0.12077973 and CMake 3.22.1 for the
bit-perfect drivers. Put this in `local.properties`:

```
sdk.dir=/path/to/Android/Sdk
LASTFM_API_KEY=...
LASTFM_SECRET=...
```

Get the Last.fm key at https://www.last.fm/api/account/create (leave them empty to build without Last.fm).

```
./gradlew assembleRelease   # app/build/outputs/apk/release/app-release.apk
```

### Code style

The Kotlin code follows the Android Studio style, set in `.editorconfig` and checked by
[ktlint](https://github.com/ktlint/ktlint) on every push. Comments only say what the code can't.

```
./gradlew ktlintCheck    # check
./gradlew ktlintFormat   # fix what can be fixed automatically
```

## License

GPLv3. The design, icons, Replay, widgets, sleep timer, playlists and Last.fm client are
adapted from [BitChord](https://github.com/kushagrasinghx/BitChord) (GPLv3).
Lyric share cards, the cover colours on album and artist pages, the Vinyl and Poster player
looks, the Quick Settings tile, playlist file import and export, and the tag editor come from [ReChord](https://github.com/dabestakoh/ReChord) (GPLv3), a BitChord fork; ReChord
credits [Mochy Music](https://github.com/realidkroo/Mochy-Music) (GPLv3) for the Vinyl and Poster ideas.
Liquid Glass uses [Kyant0/backdrop](https://github.com/Kyant0/backdrop) (Apache License 2.0),
included in `app/src/main/java/com/ghostmikz/ghostly/ui/backdrop`.
The artist names that are never split, and the way albums kept in several folders are joined, follow
[Shift](https://github.com/isaiahscape/shift) (GPLv3).
Font: [Inter](https://rsms.me/inter/) (SIL Open Font License).
The bit-perfect output in `playback/bitperfect` and `app/src/main/cpp/bitperfect` comes from BitChord,
which adapted it from [Mornye](https://github.com/mornyeapp/Mornye) (LGPL-3.0). It is built with
[Oboe](https://github.com/google/oboe) (Apache License 2.0) and [libusb](https://libusb.info) (LGPL-2.1),
which CMake downloads at build time.
