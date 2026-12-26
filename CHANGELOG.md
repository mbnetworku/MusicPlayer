# Changelog

The newest version is first. The release workflow publishes a version's entry as that
release's notes, and the app shows those notes under Settings > Updates. Keep each entry
short and in plain sentences: the app shows it as plain text.

## [3.7.0] - 2026-12-26

- New in Settings: More apps. It lists our other free apps: YouTV Plus, File Manager Plus, Apple TV Home and AirPlay TV. Tap one to download it. If you have it already, you can open, update or uninstall it there.
- Each download comes from the app's own page on GitHub and is checked first. Android asks you before anything is installed.

## [3.6.1] - 2026-12-26

- The song list goes along with the music: the playing song is always on the screen, also when the next song starts. While you look through the list yourself, it waits a few seconds first.
- The player and the list show the same number for a song, also with Shuffle on.
- When a folder ends and the music goes on in the next one, the list opens that folder.
- The folder, album or artist of the playing song is marked in the list.
- Five new looks for the moving bars on the song's picture: Floating, Bubbles, Glow, Reflect and Line. Tap the picture to choose one; you see each of them moving, and the picture changes at once.
- On wide screens the equalizer has one button, in the player. It opens the looks of the moving bars, the full equalizer and the presets.
- On wide screens the Settings button is at the left in the player.
- Everything moves softly: lists, menus, screens, covers and texts. The play button springs when you press it, and its triangle flows into the pause bars.
- The button bar of the player is slimmer. The round play button in the middle stays big.
- A new song starts without holding up the screen, also from a slow USB drive.
- USB drives in the car: the app now looks for the drive by itself when you open it, when the screen goes on and when a drive is connected, and goes on looking for a minute. If Android does not list the songs, the app asks it to read the drive again, and lists the files itself if that does not help.
- When a drive is taken out or the car goes off, the song pauses at its place. When the drive is back, the same song and folder are there again.
- Scan also wakes up a drive that Android lost. Settings > About shows which drives the app sees and how many songs they have.

## [3.6.0] - 2026-12-26

- New black: the dark theme uses the same soft black as the YouTube app. Switches, menus and cards match it.
- New white: the light theme is a clean white with clear button edges.
- The ambient glow is on from the start: the colours of the song shine at the top and fade into black or white. It moves only while music plays. You can switch it off in Settings.
- The size now fits your device by itself: bigger text and buttons on a small car screen, normal on a TV, and your phone's own text size on a phone. Or choose Normal, Large or Largest under Settings > Text size.
- Round buttons and round switches everywhere: Settings, equalizer, menus, lists and the player, also with Liquid glass off.
- Removed: the line you could drag to resize the player.
- With a TV remote you can now go up to Play all and Shuffle, and up again to Search.
- Long-press a song in Up next: the remove question now has the same look as the other menus.
- Fixed: on a small car screen the player's buttons were tiny and the round play button was cut at its sides.
- Fixed: on a small car screen the last name in the bottom bar was cut off.
- Fixed: Arabic titles started at the wrong side of the list.
- Fixed: the sleep timer's text was cut off in the menu.

## [3.5.0] - 2026-12-26

- Better with a TV remote: the chosen song or button lights up, and the app has a tile on the TV home screen.
- A liquid-glass bottom bar on wide screens (car and TV); the songs shine through it.
- Smaller rows, buttons and menus on wide screens, so more songs fit. The top menu now drops from its button.
- Buttons, tabs and folder icons are one plain colour with the same glass edge; the playing song stays red.
- With "Allow access to all files" on, a tiny cover is replaced by the larger picture in the song's folder.
- On wide screens, Play all and Shuffle are normal round buttons beside the title.
- Drag the line between the player and the songs to make the player any width.
- The equalizer fits on one screen, has nine more presets, and has a quick preset button beside the player.
- The app opens again in the folder, album or artist you were in.
- Fixed: in long lists, tapping a song's "..." did nothing.
- Fixed: a newly chosen list could resume at the old song's position.

## [3.4.4] - 2026-11-19

- Changed: on car screens the lists are more compact. Rows, folder pictures, the Play all and Shuffle buttons and the title are smaller, so more fits on the screen.
- Fixed: two USB drives both showed as "USB drive". They are now "USB drive 1" and "USB drive 2".
- Fixed: on the Folders tab the number of songs at the top now matches the list. It counts every file, also a song saved in two places.

## [3.4.3] - 2026-11-19

- Fixed: the volume slider on the player did not always follow the car's own volume (the knob or the steering wheel buttons). It now moves by itself when the volume changes anywhere.
- Fixed: the volume slider often needed several tries before it moved. It is bigger and easier to grab, a touch just above or below the line works too, and it no longer jumps back while you drag it.
- New: tap the small speaker at either end of the volume slider to turn the volume one step down or up.

## [3.4.1] - 2026-11-19

- Fixed: on car screens the names under the bottom buttons (Songs, Folders, Albums, Favorites) were cut off. The bar now grows to fit the icon and the whole name, also with larger text.

## [3.4.0] - 2026-11-18

- Changed: the whole app is now written in Kotlin instead of Java. It looks and works the same as before.
- Changed: all the app's checks (tests) are written in Kotlin too.

## [3.3.1] - 2026-11-18

- Fixed: after a look was changed in Settings, the library went back to the first tab and lost the open folder, album or search. It now comes back where you were.
- Fixed: a song that the radio lists twice after a USB drive is plugged in again could still say "the file could not be opened". The app now also learns about a second row that appears later, and finds it again after the app is closed.
- Fixed: the playing song was sometimes not marked in the Songs list (when it was played from another folder that has the same song), and the list did not start at it.
- Fixed: turning the screen no longer jumps the list back to the playing song.
- Faster: searching in a big library.

## [3.3.0] - 2026-11-18

- Fixed: the blink when a look is changed in Settings. The screen now fades to the new look and stays where you were scrolled.
- Changed: in the car (wide landscape screen) the bottom bar with Songs, Folders, Albums and Favorites is smaller.
- New: when the app is opened, the list starts at the song that was playing, not at the top.

## [3.2.1] - 2026-11-18

- Fixed: songs in Folders and Albums that said "the file could not be opened". After a USB drive is plugged in again the radio's music library can list a song twice, and only one of the two can be opened. If a song cannot be opened, the app now tries the other row of the same song before it gives up.

## [3.2.0] - 2026-11-18

- Fixed: the Songs list shows a song once, even when the same song is in several folders. Folders and Albums still show every file.
- Fixed: the list no longer redraws (and blinks) when the radio announces a change that did not change any song.
- New: the playing screen shows which song is playing, for example "12 / 1444", before the artist.
- New: search finds a song by its number. Type 25 and the song with number 25 comes first.

## [3.1.0] - 2026-11-18

- Changed: the Material look is removed. The app looks as it did in version 1.26.0: the Classic and New looks, with the Design choice in Settings. The icons are the same as before.
- Changed: the two looks are now called "Simple look" and "Glass look" in Settings.
- New: every song in the list has its number (1, 2, 3 ...). The song that is playing has its number in the blue colour.
- Fixed: the same song shown twice. A file that the radio lists under two USB paths is now shown once.
- Kept: the sleep timer from 1.26.0.

## [1.26.0] - 2026-11-15

- New: a sleep timer. The music stops by itself after 15, 30, 45 or 60 minutes, or at the end of the song that is playing. It gets quieter over the last few seconds, then pauses. Good for falling asleep with music.
- Where: on the playing screen, tap the "..." button next to the song title and choose "Sleep timer". The "..." menu at the top of the library has it too while a song is loaded.
- The menu shows how much time is left, and "Turn the timer off" stops the timer. Press play again at any time: the timer does not come back by itself.

## [1.25.4] - 2026-11-14

- Fixed: songs on a USB drive in a car radio with Android 14 that said "Can't play this file". The app now has a third way to open a song: it reads the file itself and gives the bytes to the player. The ways are tried in turn: the music library's address, the file path, then reading the file. The way that works is remembered, also after the app is closed.
- New: if no way works, the app offers once to open Android's "All files access" page, which some car radios need before an app may read a USB drive. Settings, under Library, has a row for it too. It is optional, and the app still only reads music.
- Changed: a song that cannot be played in any way is given up at once when it is the only song in the queue, and the note in Settings says how many ways were tried.

## [1.25.3] - 2026-11-14

- Fixed: "Can't play this file" on a USB drive in a car stereo. A song that cannot be opened one way is now tried the other way, by its file path or by its address in the music library. When one way works, the app uses it first for the next songs.
- New: the message now says why, for example "Can't play this file: the file could not be read". Settings, under About, shows the last song that did not play and the reason.
- Fixed: a device that cannot vibrate, such as most car stereos, no longer reads every song file for "Vibrate with the music". That also takes load off a slow USB drive.

## [1.25.2] - 2026-11-14

- Fixed: the cover pictures no longer pile up when you scroll very fast through a long list. Only the newest requests wait, and the cover of the song that is playing is never held up.
- Fixed: a song that does not start within 30 seconds, for example from a USB drive that was removed, is now given up, and the player moves on.
- Fixed: a scan of the storage no longer stays busy for ever if the system never answers. It ends after two minutes.
- Fixed: an update download now stops if it brings more data than announced or takes more than 30 minutes.
- Fixed: Search waits until you pause typing, so a long list is not searched for every letter.
- Fixed: changes to the play queue are saved once, a moment after the last change, and always when the player stops.
- Fixed: the home-screen widget is not redrawn when nothing changed.
- Fixed: the list of songs is reloaded at least every 10 seconds while the storage keeps changing.
- Fixed: the bass buzz skips songs longer than 40 minutes and no longer opens the file of a song you already skipped.
- New: Settings, under About, shows a short "Background work" note when something unusual happened, such as a song that took too long to start.
- Note: the file QUEUE-BACKPRESSURE.md explains these checks.

## [1.25.1] - 2026-11-14

- Fixed: "Vibrate with the music" now follows the bass much better. A light bass gives a gentle buzz, a medium bass a firmer one, and a heavy bass gives the full buzz without gaps. Before, a light bass was mostly ignored and a heavy bass never reached full strength.
- Changed: the buzz starts a little ahead of the sound, so it is felt together with the beat and not after it.
- Changed: the bass is now measured with a sharper filter, so voices and guitars count less and the drums and the bass line count more.

## [1.25.0] - 2026-11-14

- New: "None" for the equalizer design. In Settings, under Equalizer design, choose None to turn the moving bars off everywhere: on the cover, in the mini player and in the song lists. The Equalizer button stays, as a still picture, so you can still open the equalizer.
- New: Settings has a new look in the New design. The choices are in rounded groups with coloured icons, and the segmented choices are rounded pills. The Design choices come first, and the equalizer bars have their own group. Classic keeps its Settings screen.
- Changed: in the New design the main glass buttons, such as "Check for updates", are blue like the rest of the New design.

## [1.24.0] - 2026-11-14

- New: a second design, the iOS Liquid Glass look. Turn it on in Settings under Design: choose Classic or New. Classic is the look you know and stays the default.
- The New design has a slim glass tab bar and a slim glass mini player, rounded shapes everywhere, a blue accent and white or black icons. The folder icon has two layers and is white on black and black on white. The tabs are Songs, Folders, Albums and Favorites.
- The playing screen has its own choice, so it can stay Classic while the rest of the app is New, or the other way round. The New playing screen has a rounder cover, glass heart and menu buttons, and the volume bar right under the buttons. It also shows the volume in a car, where Classic hides it.
- On a car screen the New design puts the player in a rounded glass panel on the left, with the library on the right.

## [1.23.0] - 2026-11-13

- New: a "Glass transparency" setting with three levels: Clear, Soft and Frosted. It is in Settings under Appearance. The glass panels, the capsule at the top, the mini player and the tab bar change together.
- Changed: the default is Clear. The panels are see-through with a thin bright edge, and much less glossy than before. Pop-ups stay solid so the text is easy to read.

## [1.22.0] - 2026-11-13

- New: a round glass search button next to the mini player at the bottom, like in Apple Music. It opens the same search as the search button at the top.

## [1.21.0] - 2026-11-13

- Changed: closer to the iPhone Music look. The back button on the player, the queue, Settings and the equalizer is a round glass button. Shuffle and repeat are white instead of red, dim when off and bright when on.

## [1.20.0] - 2026-11-13

- Changed: "Vibrate with the music" now follows the music itself. The phone buzzes on the strong low notes of the song, the drums and the bass. Heavy music gives a strong buzz, and quiet parts give none. The steady pulse is gone.
- How it works: when a song starts, the app reads the song file once in the background and measures its bass. It does not use the microphone and records nothing. A song the phone cannot read gives no buzz. The option is off until you turn it on in Settings.

## [1.19.0] - 2026-11-13

- New: the ambient background is alive. When "Ambient background" is on, the colours from the song drift slowly, like in Apple Music. They only move while the screen is in use, and not at all if the phone's animations are switched off.

## [1.18.0] - 2026-11-13

- New: an "Ambient background" switch in Settings. When it is on, the colours of the song that is playing fill the background, like in Apple Music. When it is off, the background is pure black or pure white. It is off by default.
- Fixed: after the Settings screen was rebuilt, for example after you turned the screen, one switch could copy the position of another and flip a setting such as Liquid Glass by itself. Each switch now keeps its own setting.

## [1.17.0] - 2026-11-13

- Changed: the background is pure black in dark mode and pure white in light mode, with no colour. The colourful background from the song cover is no longer the default. You can still choose it, a picture or your wallpaper in Settings.

## [1.16.0] - 2026-11-13

- Changed: closer to the iPhone Music look. The song list and the Now Playing controls no longer sit inside big glass boxes. The rows and the controls are now directly on the colour background, like on an iPhone.

## [1.15.0] - 2026-11-13

- Changed: the Songs list follows the iPhone Music look. Play and Shuffle sit at the top, and a big letter (A, B, C…) starts each group of songs when the list is sorted by title. The quick letter index on the right still works.

## [1.14.0] - 2026-11-13

- New: swipe the cover left or right to change song, like on an iPhone. The cover follows your finger and the next one slides in. Tapping the cover no longer skips songs. You can turn swiping off in Settings under "Swipe the cover to change song".
- New: drag the Now Playing screen down to close it, like on an iPhone. The sliders keep their own drag.
- Changed: the volume slider only shows on screens at least 600dp tall, so the cover never gets squeezed on small phones.

## [1.13.0] - 2026-11-13

- Changed: the Songs screen follows the iPhone Music look. Search, the equalizer and the menu now sit together in one glass capsule at the top, the menu dots are horizontal, and the song pictures are a little larger. Nothing was removed and the equalizer button is still there.

## [1.12.0] - 2026-11-13

- New: a volume slider on the Now Playing screen, with small speaker icons. It follows the phone's music volume, also when you press the volume buttons. It is hidden on car screens, which have their own volume.
- Changed: new play, pause, previous and next icons in the iPhone style. The layout stays the same, and the equalizer button is still there.
- Changed: the glass panels are clearer, so more of the colour behind them shows through.

## [1.11.0] - 2026-11-13

- Changed: a more complete Liquid Glass look. Panels are clearer glass with bright edges at two opposite corners and a soft glow just inside, like a thick pane of glass.
- Changed: the background now takes its colours from the song's cover by default, and shows a soft coloured glow when nothing is playing. You can still choose white or black, a picture or your wallpaper in Settings.

## [1.10.0] - 2026-11-13

- Changed: the look is now Liquid Glass by default, like the newest iPhone look. You can still switch it off in Settings.
- Changed: switches are green like on an iPhone, and the descriptions in Settings are shorter.
- Fixed: on some screens the moving bars were wider than the cover on the Now Playing screen. They now match the cover exactly.
- New: updates are published automatically. When the version changes on GitHub, GitHub builds, signs and publishes it by itself.

## [1.9.0] - 2026-11-13

- Changed: Settings is fully redesigned. Small coloured icons, a slim switch for Device, Light or Dark, small picture tiles for the background and the equalizer design, and a new "Playing" group for vibration and tap-the-cover. Everything is tighter and smoother.
- New: an update pop-up. When a new version is out, a small pop-up appears while you use the app, once for each version. "Update now" downloads it and opens Settings to install. "Later" closes it, and the Update banner stays.

## [1.8.0] - 2026-11-13

- Changed: the Settings screen has a tidier design. Each option has a small coloured icon, the rows are tighter and the text is a little smaller, so more fits on the screen.

## [1.7.2] - 2026-11-13

- Changed: the app no longer shows its own pop-up before Android asks for permission to read your music. Android's own question still appears once, because Android requires it.
- Changed: the app no longer asks for the notification permission at the start.
- Changed: pop-ups are smaller and tidier, with a small icon, a shorter message and shorter buttons.

## [1.7.1] - 2026-11-13

- This is the first version signed with your own private key, built by GitHub. Nothing in the app changed. Because the key is new, Android will not install it over an older version: uninstall the old app once, then install this one. From now on every update installs over it.

## [1.7.0] - 2026-11-13

- Removed: the microphone permission. The app no longer asks for it and no longer has "Bars follow the music". The moving bars are an animation. The app reads no audio.
- New: Vibration. In Settings, "Vibration" gives a short buzz when you tap a song, a button or a tab. It is on by default and follows Android's own touch feedback setting.
- New: "Vibrate while music plays" gives a soft pulse about twice a second while a song plays. It is off until you turn it on. It is a steady pulse, not matched to the beat of the song.

## [1.6.0] - 2026-11-12

- New: tap the cover to skip. Turn it on in Settings under "Tap the cover to skip". On the Now Playing picture, tap the left side for the previous song, the right side for the next song, and the middle to play or pause. It is off until you turn it on.

## [1.5.0] - 2026-11-12

- New: you can sort your songs. Tap the menu (three dots) and choose "Sort songs". You can order by title, artist, album, recently added or longest first, and reverse the order. The choice is kept, and it is used in Songs, in search and inside folders.

## [1.4.0] - 2026-11-12

- New: you can choose how the moving equalizer looks. Open Settings and pick Bars, Dots, Mirror or Wave under "Equalizer design". It changes the bars on the player, the lists and the equalizer screen.
- Checked again: tapping a song, a folder, a Play all button and every tab works in portrait, landscape and on a wide car screen.

## [1.3.1] - 2026-11-12

- Fixed: tapping a song, a folder, an album or an artist did nothing on Android 8 and newer, so no song could be started by touch. This began in version 1.2.0. Taps now work on the whole row, in portrait, in landscape and on the car screen. If you installed 1.2.0 or 1.3.0, please update.
- Fixed: a song stayed silent when Android refused the sound to the app, as some car stereos do. It now plays. If a phone call has the sound, the song waits and starts when the call ends.

## [1.3.0] - 2026-11-12

- Favorites. Tap the heart on the Now Playing screen, or choose Add to Favorites in the more (...) menu of a song. For an album, an artist or a folder the same menu adds all its songs at once. The new Favorites tab lists them, newest first, with Play and Shuffle, and a small heart marks a favorite song in every list. A song you delete is taken off the list.
- Moving equalizer bars. Big, thin bars rise over the cover on the Now Playing screen, tall for the bass and short for the treble. Small ones show on the song that is playing in every list, in the mini player, and as the Equalizer button at the top, which opens the equalizer. On the Equalizer screen a row of bars follows your sliders.
- The bars can follow the real sound. The first time music plays on the Now Playing screen, a glass pop-up asks if they may. Android calls this the microphone permission, but the app only reads the sound of its own music and never uses the microphone. If you say Not allowed, the bars still move on their own. Settings has a switch: Bars follow the music.
- The bars stand still if you turned animations off in Android, and they stop whenever the screen is not showing, so they do not use battery in the background.
- Good to know: this version adds the microphone permission, only for the bars and asked once. Many head units do not let apps read the sound; there the bars keep their own motion. Favorites are remembered by file, so they stay even if the library is scanned again.

## [1.2.0] - 2026-11-12

- A new look, like Apple Music: white pages (black in dark mode), a red accent, large titles, a tab bar at the bottom, round artwork and a clean Now Playing screen. Every earlier feature is still there.
- Liquid glass is now neutral by default. You choose what is behind the glass: a plain white or black page, the cover art, your own picture, or your device wallpaper. Where Android does not let apps read the wallpaper picture, its colours are used.
- Every permission question now starts with a liquid-glass pop-up that says why it is needed, with Allow and Not allowed.
- Delete songs for good: from a song's more button, or for a whole album, artist or folder. You confirm first, and the files are gone at once. On Android 11 and newer Android shows its own confirmation as well.
- The equalizer screen shows what the device's own equalizer says (on or off, preset). You can copy those settings into the player, or let the player control the whole device's equalizer where Android allows it.
- A home-screen widget with the cover, the song and previous, play and next. Choose Follow my device, Light or Dark for each widget.
- A new app icon.
- Good to know: Android 10 and older ask for permission to delete files once. Android 13 and newer do not let apps read the wallpaper picture, so the wallpaper's colours are used.

## [1.1.0] - 2026-11-11

- Light and dark themes. "Follow device" is the default: the app uses whatever your phone or head unit is set to, and changes by itself when that changes. You can also force Light or Dark.
- Liquid glass style. The background becomes a blurred, colourful copy of the cover art that is playing, and the panels become frosted glass. It works in light and dark, and stays readable with any cover.
- A Settings screen (menu, then Settings) with Appearance, Library and Updates.
- Updates from inside the app. Settings > Updates checks GitHub for a newer release, downloads it, checks its SHA-256 and signature, and hands it to Android to install. The app also looks once a day and shows a banner when a new version is out; you can turn that off.
- Good to know: the app now has the internet permission. It is used only to look for updates and to download them. Your music never uses the network.
- Good to know: Android only installs an update over an app signed with the same key. Version 1.0.0 was signed with a throw-away test key, so uninstall it once before installing 1.1.0. From 1.1.0 on, updates install over the top and keep your settings.

## [1.0.0] - 2026-11-11

- First version: every folder and song, the Songs, Folders, Albums and Artists tabs, search, the queue, an equalizer with presets, bass boost, surround and volume boost, and a landscape layout for car head units.
