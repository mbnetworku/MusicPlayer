<div align="center">

<img src="docs/icon.png" width="128" height="128" alt="Music Player icon">

# Music Player

**A small, fast music player for Android phones and car stereos.**<br>
Plays the songs on your phone or USB drive &nbsp;·&nbsp; folders, albums and a sleep timer &nbsp;·&nbsp; an equalizer &nbsp;·&nbsp; vibrates with the bass &nbsp;·&nbsp; no ads, no account

<br>

<a href="https://github.com/mbnetworku/MusicPlayer/releases/latest/download/MusicPlayer.apk"><img src="docs/download-button.svg" width="340" alt="Download the APK"></a>

<br>

<a href="https://github.com/mbnetworku/MusicPlayer/releases/latest"><img src="https://img.shields.io/github/v/release/mbnetworku/MusicPlayer?label=version&color=E5202B&style=for-the-badge" alt="Latest version"></a>
<img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0 and newer">
<img src="https://img.shields.io/badge/APK-293%20KB-555555?style=for-the-badge" alt="APK size 293 KB">
<a href="https://github.com/mbnetworku/MusicPlayer/actions/workflows/build.yml"><img src="https://github.com/mbnetworku/MusicPlayer/actions/workflows/build.yml/badge.svg" alt="Build status" height="28"></a>

<br><br>

<img src="docs/screenshots/overview.png" width="900" alt="Songs, Now playing, Now playing with the ambient background, and Settings on a phone">

</div>

## Download

| | |
|---|---|
| **Latest version** | **3.6.1**, 26 December 2026 · [what's new](#whats-new) |
| **Get it** | [**MusicPlayer.apk**](https://github.com/mbnetworku/MusicPlayer/releases/latest/download/MusicPlayer.apk) · 293 KB · Android 8.0 or newer |
| **All versions** | [the Releases page](https://github.com/mbnetworku/MusicPlayer/releases) · [version history](#versions) |

**Install it in three steps**

1. **Download** the APK on your phone with the button above. For a car head unit, download it on a computer and copy it to a USB stick.
2. **Open the file.** Android asks once to allow installing from your browser or file manager (*Install unknown apps*): allow it. This is normal for apps that do not come from the Play Store.
3. **Open Music Player** and allow access to your music. That is the only question Android asks at the start.

Good to know:

* **Updates install over the old app and keep your settings.** Every version from 1.7.1 is signed with the owner's own private key. The app also offers new versions itself, with a pop-up while you use it.
* **Versions before 1.7.1 used a different test key.** If you still have one, uninstall it once and install the latest version. After that, updates install over it.
* It is a young app, checked by 472 automated tests, but not yet tried on many real phones and car stereos. See [Status and limits](#status-and-limits).
* From a computer you can also use `adb install -r MusicPlayer.apk`.

## What's new

**3.6.1**: five new looks for the moving bars on the song's picture (Floating, Bubbles, Glow, Reflect and Line): tap the picture to choose. The song list goes along with the playing song and shows its number. On wide screens the equalizer and Settings buttons are in the player, and its button bar is slimmer. Everything moves softly. A USB drive that Android lost, for example after the car was off, is looked for again by the app.

**3.6.0**: text and buttons take their size from your device, so they are easy to read on a small car screen, and Settings has a **Text size** choice. There is a soft black like the YouTube app and a clean white theme. Round buttons and switches everywhere. The ambient glow is on from the start and fades into the black or white page. A TV remote can reach Play all and Shuffle. The line for resizing the player is gone.

**3.5.0**: the app now works with a TV remote and has a tile on the TV home screen. Buttons share one glass look and plain colour. On wide screens the lists and buttons are smaller, Play all and Shuffle sit beside the title, and you can drag the line between the player and the songs to make the player any width. The equalizer has nine more presets, and the app opens again where you left it.

**3.4.4**: on car screens the lists are more compact, so more fits on the screen: rows, folder pictures, the Play all and Shuffle buttons and the title are smaller. Two USB drives now show as "USB drive 1" and "USB drive 2", and the song count at the top of Folders matches the list.

**3.4.3**: the volume slider on the player now follows the car's own volume (the knob or the steering wheel buttons), and one drag is enough to move it. It is bigger, a touch just above or below the line works too, and a tap on the small speaker at either end turns the volume one step down or up.

**3.4.1**: on car screens the names under the bottom buttons (Songs, Folders, Albums, Favorites) are no longer cut off. The bar now grows to fit them.

**3.4.0**: the whole app is now written in Kotlin instead of Java. It looks and works the same as before, and installs over 3.3.1.

**3.3.1**: bug fixes. After a look is changed, the library comes back to the same tab, folder or search. A song that a USB drive lists twice now always finds the row that opens. The playing song is marked in Songs.

**3.3.0**: no blink when the look is changed (the screen fades), a smaller bottom bar in the car, and the list starts at the song that was playing.

**3.2.1**: a song that cannot be opened (an old row left by a USB drive) is played from its other row. This fixes "the file could not be opened" in Folders and Albums.

**3.2.0**: the **Songs** list shows each song once, the list no longer blinks, the player shows which song is playing (for example 12 / 1444), and search finds a song by its number.

**3.1.0**: the Material look is gone and the app looks as it did in 1.26.0 again (**Simple look** and **Glass look**). Every song in the list has its **number**, and the playing one is in blue. A song that was listed twice is shown once.

**1.26.0**: a **sleep timer**. The music stops by itself after 15, 30, 45 or 60 minutes, or at the end of the song that is playing. It gets quieter over the last few seconds, then pauses. On the playing screen, tap **⋯** next to the song title and choose **Sleep timer**. The menu shows how much time is left and can turn the timer off.

**1.25.4**: **songs on a USB drive in a car radio with Android 14.** The app now has a third way to open a song: it reads the file itself and gives the bytes to the player. The ways are tried in turn (the music library's address, the file path, reading the file) and the one that works is remembered. If nothing works, the app offers once to open Android's **All files access** page, which some car radios need. Settings → Library has a row for it too.

**1.25.3**: **fix for "Can't play this file" on a car USB drive.** A song that cannot be opened one way is now tried the other way (by its file path or by its address in the music library), and the way that worked goes first from then on. The message says why a song did not play, and Settings shows the last one. A device that cannot vibrate no longer reads song files for the bass buzz.

**1.25.2**: **safer under heavy use.** Covers no longer pile up in a very fast scroll, a song that does not start within 30 seconds is given up, a storage scan and an update download can no longer hang, Search waits for a pause in typing, and Settings shows a short note when something unusual happened. The checks are described in [QUEUE-BACKPRESSURE.md](QUEUE-BACKPRESSURE.md).

**1.25.1**: **the vibration follows the bass better.** A light bass gives a gentle buzz, a medium bass a firmer one, and a heavy bass the full buzz without gaps. The buzz also starts a little ahead of the sound, so it is felt with the beat.

**1.25.0**: **None** for the equalizer design (Settings → Equalizer design): no moving bars on the cover, in the mini player or in the lists. And a **redesigned Settings** screen in the New design: rounded groups with coloured icons and rounded segmented choices.

**1.24.0**: a second design, the **iOS Liquid Glass look**. Turn it on in **Settings → Design**: choose **Classic** (the look you know, still the default) or **New**. New has a slim glass tab bar and mini player (Songs, Folders, Albums, Favorites), rounded shapes, a blue accent, white or black icons, and the volume bar right under the buttons, in a car too. The **playing screen has its own choice**, so it can stay Classic while the rest is New. On a car screen the New design puts the player in a rounded glass panel on the left.

**1.23.0**: **Glass transparency** (Clear, Soft, Frosted). The glass is now see-through and not glossy.

**1.22.0**: a round glass search button next to the mini player.

**1.21.0**: round glass back buttons. Shuffle and repeat are white.

**1.20.0**: **the phone vibrates with the bass of the music**: strong for heavy music, nothing for quiet parts.

**1.19.0**: the ambient background drifts slowly, like Apple Music.

**1.18.0**: an **Ambient background** switch. Off is pure black or white.

**1.17.0**: pure black and white background by default.

**1.16.0**: the song list and the player controls sit directly on the background, like on an iPhone.

**1.15.0**: Play and Shuffle on top of the Songs list, and a big letter for each group.

**1.14.0**: **swipe the cover** left or right to change song, and **drag the player down** to close it.

Older changes are in the [version history](#versions) and the [changelog](CHANGELOG.md).

## Versions

Every row is a release you can download. Newest first.

| Version | Date | What changed |
|---|---|---|
| **[3.6.1](https://github.com/mbnetworku/MusicPlayer/releases/tag/v3.6.1)** (latest) | 2026-12-26 | Five new looks for the moving bars, a list that follows the playing song, soft movements, USB drives found again. |
| [3.6.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v3.6.0) | 2026-12-26 | Sizes that fit your device, a Text size choice, new black and white themes, round buttons everywhere. |
| [3.5.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v3.5.0) | 2026-12-26 | TV remote, matching glass buttons, a player you can drag to any width, more equalizer presets. |
| [3.4.4](https://github.com/mbnetworku/MusicPlayer/releases/tag/v3.4.4) | 2026-11-19 | A more compact car screen; two USB drives are numbered. |
| [3.4.3](https://github.com/mbnetworku/MusicPlayer/releases/tag/v3.4.3) | 2026-11-19 | The volume slider follows the car's volume and is easy to drag. |
| [3.4.1](https://github.com/mbnetworku/MusicPlayer/releases/tag/v3.4.1) | 2026-11-19 | The bottom buttons' names are no longer cut off on car screens. |
| [3.4.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v3.4.0) | 2026-11-19 | The app is now written in Kotlin. It works the same as before. |
| **[3.3.1](https://github.com/mbnetworku/MusicPlayer/releases/tag/v3.3.1)** | 2026-11-18 | Bug fixes: same tab after a look change, second rows of USB songs, playing song marked. |
| [3.3.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v3.3.0) | 2026-11-18 | Fade instead of blink, smaller car bar, list starts at the playing song. |
| [3.2.1](https://github.com/mbnetworku/MusicPlayer/releases/tag/v3.2.1) | 2026-11-18 | Songs that could not be opened play from their other row. |
| [3.2.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v3.2.0) | 2026-11-18 | Songs without repeats, no blinking, song place on the player, search by number. |
| [3.1.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v3.1.0) | 2026-11-18 | Back to the look of 1.26.0, song numbers, repeated songs shown once. |
| [1.26.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.26.0) | 2026-11-15 | A sleep timer: the music stops after a set time or at the end of the song. |
| [1.25.4](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.25.4) | 2026-11-14 | A third way to open songs, and an optional All files access step, for Android 14 car radios. |
| [1.25.3](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.25.3) | 2026-11-14 | Songs that fail to open are tried the other way. The message says why. |
| [1.25.2](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.25.2) | 2026-11-14 | Fixes from the queue and overload audit: limits, deadlines and a Background work note in Settings. |
| [1.25.1](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.25.1) | 2026-11-14 | The vibration follows the bass: gentle for light bass, full for heavy bass. |
| [1.25.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.25.0) | 2026-11-14 | None for the equalizer design. Redesigned Settings in the New design. |
| [1.24.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.24.0) | 2026-11-14 | The New (iOS Liquid Glass) design as an option next to Classic, with its own choice for the playing screen. |
| [1.23.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.23.0) | 2026-11-13 | Glass transparency setting. See-through glass. |
| [1.22.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.22.0) | 2026-11-13 | Round glass search button next to the mini player. |
| [1.21.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.21.0) | 2026-11-13 | Round glass back buttons. White shuffle and repeat. |
| [1.20.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.20.0) | 2026-11-13 | Vibrates with the bass of the music. |
| [1.19.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.19.0) | 2026-11-13 | The ambient background drifts slowly. |
| [1.18.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.18.0) | 2026-11-13 | Ambient background switch. Settings switches keep their own state. |
| [1.17.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.17.0) | 2026-11-13 | Pure black and white background by default. |
| [1.16.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.16.0) | 2026-11-13 | List and controls directly on the background. |
| [1.15.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.15.0) | 2026-11-13 | Play and Shuffle on top of Songs, letter headings. |
| [1.14.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.14.0) | 2026-11-13 | Swipe the cover to change song. Drag the player down to close it. |
| [1.13.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.13.0) | 2026-11-13 | Songs screen in the iPhone Music style. |
| [1.12.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.12.0) | 2026-11-13 | iPhone-style player icons and a volume slider. |
| [1.11.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.11.0) | 2026-11-13 | A fuller Liquid Glass look. |
| [1.10.0](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.10.0) | 2026-11-13 | Liquid Glass by default, redesigned Settings, update pop-up, automatic releases. |
| [1.7.1](https://github.com/mbnetworku/MusicPlayer/releases/tag/v1.7.1) | 2026-11-13 | The first version signed with the owner's own key. |

Versions 1.0.0 to 1.7.0 were test builds signed with a different key. They are only in the [`download` folder](https://github.com/mbnetworku/MusicPlayer/tree/main/download) and cannot be updated to 1.7.1 or newer without uninstalling first. Their notes are in the [changelog](CHANGELOG.md).

## Why you will like it

* **It looks like Apple Music.** Soft black or white pages, large titles, round glass buttons and a floating tab bar, with see-through Liquid Glass panels.
* **It plays every folder.** Songs, Folders, Albums, Artists and Favorites, including music on an SD card or a USB drive.
* **You control it with your fingers.** Swipe the cover to change song. Drag the player down to close it. Sort the list your way.
* **The equalizer moves.** Moving bars on the song that plays, in nine designs (or none at all), and the equalizer of your phone is one tap away.
* **Your phone vibrates with the bass.** An option, off until you turn it on.
* **It updates itself.** A pop-up tells you when a new version is out.
* **It is tiny.** Small, written in Kotlin, no outside libraries, no ads, no account.

## Screenshots

These are renders of the real screens with made-up songs and generated covers.

<table>
<tr>
<td align="center"><img src="docs/screenshots/songs-dark.png" width="260" alt="Songs"><br><b>Songs</b></td>
<td align="center"><img src="docs/screenshots/now-playing-dark.png" width="260" alt="Now playing"><br><b>Now playing</b></td>
<td align="center"><img src="docs/screenshots/now-playing-ambient.png" width="260" alt="Now playing with the ambient background"><br><b>Ambient background</b></td>
</tr>
<tr>
<td align="center"><img src="docs/screenshots/songs-light.png" width="260" alt="Songs in the light look"><br><b>Light look</b></td>
<td align="center"><img src="docs/screenshots/equalizer-dark.png" width="260" alt="Equalizer"><br><b>Equalizer</b></td>
<td align="center"><img src="docs/screenshots/folders-dark.png" width="260" alt="Folders"><br><b>Folders</b></td>
</tr>
<tr>
<td align="center"><img src="docs/screenshots/now-playing-light.png" width="260" alt="Now playing in the light look"><br><b>Now playing, light</b></td>
<td align="center"><img src="docs/screenshots/settings-dark.png" width="260" alt="Settings"><br><b>Settings</b></td>
<td align="center"><img src="docs/screenshots/widget.png" width="260" alt="Home-screen widget"><br><b>Widget</b></td>
</tr>
</table>

## Using it

| You want to | Do this |
|---|---|
| Play a song | Tap it. The list it came from (all songs, a folder, an album) becomes the queue. |
| Play a whole folder, album or artist | Open it and tap **Play** or **Shuffle**. |
| Change song | On the player, **swipe the cover** left for the next song and right for the previous one. |
| Close the player | **Drag it down**, or tap the round back button. |
| Change the volume | Use the slider at the bottom of the player (phones and tablets), or the volume buttons. |
| Add to the queue, delete, see details | Tap the **⋯** at the end of a song, album, artist or folder (or long-press it). |
| Sort the songs | Menu (⋯) → **Sort songs**: title, artist, album, recently added or longest first, and reverse. |
| See or edit the queue | Open the player, then the queue icon. Tap to jump, long-press to remove. |
| Stop the music after a while | On the player, tap **⋯** next to the song title → **Sleep timer**: 15 to 60 minutes, or the end of this song. |
| Search | Tap either magnifier. It searches title, artist, album and file name. |
| Use the equalizer | Tap the equalizer icon. Picking a preset or moving a slider turns it on. |
| Change the look, vibration or the ambient background, or check for updates | Menu (⋯) → **Settings**. |
| Find music that is not listed | Menu (⋯) → **Scan storage for music**. |

The app remembers your queue and position and carries on where you left off.

### On a car head unit

* Install the APK from a USB stick, then put your music on a USB drive or SD card. If it does not appear after plugging it in, use **Scan storage for music**.
* On screens at least 640 dp wide and 400 dp tall in landscape (most head units), the player sits on the left and the library on the right. The volume slider is hidden there, because a car has its own volume.
* Steering-wheel keys, Bluetooth and headset buttons send standard media keys, which the app handles (not yet verified on a real head unit).
* The equalizer uses the audio effects built into Android. Some head units process sound in their own DSP instead; the screen says so when Android's equalizer is not available.
* Updates need the head unit to be online and to let apps install packages. Where that is blocked, install new versions from a USB stick as before.

## Features in detail

<details>
<summary><b>Library, search and sorting</b></summary>

* **Five tabs:** Songs, Folders, Albums, Artists and Favorites. Folders shows every storage volume, including USB drives.
* **Songs** has **Play** and **Shuffle** on top and a big letter for each group (when sorted by title). The quick letter index on the right still works.
* **Sort songs** (menu): title, artist, album, recently added, longest first, and reverse. The choice is kept and used in Songs, search and folders.
* **Favorites:** tap the heart on the player, or use the menu of any song.
* **Delete songs for good** from the menu, with a question first. Android 11 and newer asks you to confirm each delete.

</details>

<details>
<summary><b>The player</b></summary>

* The cover colours the screen when the ambient background is on. Moving bars over the cover show the music in one of nine designs, or you can turn them off. Tap the cover to choose.
* **Swipe the cover** left or right to change song. The cover follows your finger and the next one slides in. You can turn this off in Settings.
* **Drag the player down** to close it. The sliders keep their own drag.
* A **volume slider** with speaker icons follows the phone's music volume.
* iPhone-style play, pause, previous and next icons. Shuffle and repeat are dim when off and bright when on.

</details>

<details>
<summary><b>Equalizer and the moving bars</b></summary>

* The **Equalizer** screen reads and controls the equalizer built into your phone (best effort: many devices do not let an app see it, and the screen then says so).
* The **moving bars** on the playing song and on the cover are an animation made to look like a spectrum. They are not measured from the sound, so the app needs no microphone permission.
* **Equalizer design**: **Bars**, **Floating**, **Bubbles**, **Dots**, **Glow**, **Mirror**, **Reflect**, **Wave**, **Line** or **None**. Tap the cover in the player to choose, or use Settings. It changes the bars everywhere. **None** turns the moving bars off on the cover, in the mini player and in the lists. The equalizer button is always there, and it stays as a still picture.

</details>

<details>
<summary><b>Looks, Liquid Glass and the ambient background</b></summary>

* **Theme:** Follow my device, Light or Dark. The pages are a soft black in dark mode, like the YouTube app, and white in light mode.
* **Text size:** **Automatic** (the default), **Normal**, **Large** or **Largest**. Automatic takes the size from the device: bigger on a small car screen, normal on a TV, and the phone's own text size on a phone.
* **Liquid glass:** see-through panels with a thin bright edge: the capsule at the top, the mini player, the round buttons and the tab bar. It is on by default.
* **Glass transparency:** **Clear** (the default), **Soft** or **Frosted**. Pop-ups stay solid so the text is easy to read.
* **Ambient background** (switch, on by default): the colours of the song that is playing glow at the top of the page and fade into black or white. They drift slowly, only while music plays and the screen is in use, and not at all if the phone's animations are off.
* **Background tiles:** white or black, the song's cover, your own picture, or your device wallpaper.
* Android cannot blur what is behind a panel, so the glass is see-through but not blurred like on an iPhone.

</details>

<details>
<summary><b>Vibration</b></summary>

* **Vibration** (on by default): a short buzz when you tap a song, a button or a tab. It also follows Android's own touch feedback setting.
* **Vibrate with the music** (off until you turn it on): the phone buzzes on the strong low notes of the song, the drums and the bass. A light bass gives a gentle buzz, a heavy bass gives the full buzz without gaps, and quiet parts give none. When a song starts, the app reads the song file once in the background and measures its bass. It does not use the microphone and records nothing. A song the phone cannot read gives no buzz.

</details>

<details>
<summary><b>Settings</b></summary>

| Group | Setting | What it does |
|---|---|---|
| Appearance | Follow my device, Light, Dark | The theme. |
| Appearance | Liquid glass | The glass look. |
| Appearance | Glass transparency | Clear, Soft or Frosted. |
| Appearance | Text size | Automatic, Normal, Large or Largest. |
| Appearance | Ambient background | Colours from the song fill the background. |
| Background | Tiles | White or black, the cover, your picture, or your wallpaper. |
| Equalizer design | Tiles | Bars, Floating, Bubbles, Dots, Glow, Mirror, Reflect, Wave, Line or None. |
| Playing | Vibration | A short buzz on taps. |
| Playing | Vibrate with the music | The phone buzzes with the bass. |
| Playing | Swipe the cover to change song | Swipe left for next, right for previous. |
| Library | Show all audio files | Include ringtones, voice notes and other short sounds. |
| Library | Scan storage for music | Index new files on internal storage, SD cards and USB drives. |
| Updates | Check for updates, Check automatically | Look for a newer version on GitHub. |
| More apps | YouTV Plus, File Manager Plus, Apple TV Home, AirPlay TV | Download, open, update or uninstall our other free apps. |

</details>

<details>
<summary><b>Widget and icon</b></summary>

* A home-screen widget with the song, the cover and play controls. Its style can be changed.
* An adaptive app icon, with a single-colour version for Android 13 themed icons.

</details>

<details>
<summary><b>Updates</b></summary>

* A **pop-up** tells you once for each new version, while you use the app. **Update now** downloads it and opens Settings to install. **Later** closes it.
* **Settings → Updates** also shows the notes of the new version and a **Check for updates** button.
* The app looks at GitHub's Releases page, downloads the APK, checks its checksum and hands it to Android's installer. Android asks you to confirm every install.
* **Updates are published automatically:** when a new version number is pushed to GitHub, GitHub builds, tests, signs and publishes it by itself.

</details>

## Permissions

| Permission | Why |
|---|---|
| `READ_MEDIA_AUDIO` (Android 13+), `READ_EXTERNAL_STORAGE` (Android 12 and older) | Read your music files. This is the only question Android asks at the start. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Keep playing with the screen off. |
| `POST_NOTIFICATIONS` | The playback controls in the notification area (Android 13+). The app does not ask for it at the start; turn it on in Android's settings for this app if you want it. |
| `WAKE_LOCK` | Stop the CPU sleeping in the middle of a song. |
| `MODIFY_AUDIO_SETTINGS` | Standard permission for apps that use audio effects. |
| `VIBRATE` | The vibration options. Android grants it without asking. |
| `MANAGE_EXTERNAL_STORAGE` (**optional**, Android 11+) | Only if you allow it on Android's own page: some car radios let an app open a USB drive only with it. Off until you turn it on. The app still only reads music. |
| `WRITE_EXTERNAL_STORAGE` (Android 10 and older only) | Delete songs. Android 11 and newer never grant it and ask per delete instead. |
| `INTERNET` | Only to look for updates on GitHub, and to download an update or one of our other apps when you choose it. |
| `REQUEST_INSTALL_PACKAGES` | Only so Android lets the app hand a downloaded update, or an app you chose under More apps, to the installer. |
| `REQUEST_DELETE_PACKAGES` | Only for **Uninstall** under More apps. Android asks you before it removes an app. |

**There is no microphone permission.** The app never listens to the microphone and records nothing.

## Status and limits

* **Checked:** 472 automated tests, Android lint, and a release build whose version, signature and permissions were inspected with `apksigner` and `aapt2`. The screens were rendered in every look.
* Version 3.6.1 was tried on one Android 12 TV box, in the Simple look in black. The Glass look and the white theme were last tried there with 3.6.0.
* The search for a lost USB drive was tried on that TV box by disconnecting a drive and connecting it again. It is not yet confirmed in a car.
* **Not yet run on many real phones or car stereos.** Actual sound output, the hardware equalizer, notifications, head-unit details, and how the new features feel on a real device have not been checked. This includes swiping the cover, dragging the player down, the volume slider, the ambient drift and the New design (which was checked by tests and by renders of the real screens, not on a real phone or car stereo).
* **Vibrating with the music** reads each song file once, which uses some battery. Its strength control depends on your phone: a phone that cannot vary the strength buzzes at one strength.
* The glass look is see-through but not blurred (see above).
* The device equalizer is best effort: many devices do not let an app see or change it. Controlling it affects every app and lasts only while Music Player runs.
* Reading the wallpaper *picture* is not possible on the newest Android versions; the wallpaper's colours are used instead.
* Gapless playback is not implemented; there is a short gap between songs.
* Android Auto and Android Automotive OS are not supported.
* Opening a single audio file from a file manager ("Open with") is not supported yet. Songs must be in MediaStore.

Ideas for later: playlists, gapless playback, Android Auto browsing, delta updates, a resizable widget with a progress bar.

## For developers

* [docs/DEVELOPING.md](docs/DEVELOPING.md): building from source, tests, signing and how the code is organized.
* [CHANGELOG.md](CHANGELOG.md): what changed in each version.
* **Releasing:** raise the version in `app/build.gradle`, add an entry to `CHANGELOG.md` and push to `main`. The workflow *Publish release* builds, tests, signs (with the key in the repository secrets) and publishes the release by itself.
* The `tools` folder has two Windows helpers: `Setup-Signing-Key.bat` makes a private signing key and adds it to GitHub, and `Publish-Signed-Update.bat` starts a release by hand.
* The app is written in Kotlin on Android framework APIs only (no outside libraries besides the Kotlin standard library), which is why it is so small.

## Credits

Icons are from [Material Icons](https://fonts.google.com/icons) (Apache License 2.0). Screenshots use generated cover art and fictional song names.
