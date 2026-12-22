# StuntiTroll

An Android soundboard, ported from [trollboard](https://github.com/) (a Windows
desktop app) to a phone you can carry into a voice call or a game. It keeps a
rolling buffer of "what you hear", turns a few seconds of it into a clip with
one tap, and plays clips back on cue through a floating panel that sits on top
of any other app.

## Why this isn't a 1:1 port

The Windows original uses things a normal Android phone, without root, simply
does not expose to apps: a system-wide virtual microphone (GoXLR/VB-CABLE)
that swaps out another app's mic input, and global hotkeys that fire inside
any other app including games. Those aren't missing features here by choice -
they're Windows-only building blocks with no public Android equivalent. So
this app is a redesign around what Android *does* allow, not a recompile:

| trollboard (Windows) | StuntiTroll (Android) |
| --- | --- |
| WASAPI loopback capture of what you hear | [Audio Playback Capture](https://developer.android.com/guide/topics/media/playback-capture) (API 29+) - same idea, Android's public API for it |
| Clip played into a virtual mic, so friends hear it | Clip played out loud through the speaker/earpiece - on speakerphone, your own mic picks it back up, same way a Bluetooth speaker would |
| Global OS hotkeys (`Ctrl+Alt+1-9`, work in games) | A small floating bubble (like a chat-head), draggable, that expands into numbered clip buttons over any app |
| GoXLR / VB-CABLE virtual audio device | Not applicable - no virtual mic on stock Android |
| Per-app audio capture routed to your mic | Not included - without a virtual mic there's nowhere to route it to |

One Android limit worth knowing up front: **Audio Playback Capture cannot
capture audio tagged as a voice call** (`USAGE_VOICE_COMMUNICATION`). That's a
deliberate anti-eavesdropping restriction Android enforces at the OS level,
not something this app (or Discord) can opt into or out of. Whether a given
app's voice-chat audio is capturable depends on how that app tags its audio
stream - music, game sound effects and plenty of other playback work fine;
a call leg specifically may not.

## Consent

Only clip people who are happy to be clipped. Recording someone without their
consent is illegal in some places. The app shows this notice before it will
request the audio-capture permission, and you can re-read it any time from
Settings.

## Features

- **Clip now**: grabs the last 2-30 seconds of capturable audio, trims the
  silence off the ends, and evens out the volume automatically.
- **Floating panel**: a draggable bubble that expands into up to 9 numbered
  clip buttons, plus Clip Now / Random / Stop - usable on top of any app.
- **Waveform previews**, rename, delete, reorder, and dragging in your own
  `.wav` files.
- **Vary**: each playback gets a small random change in speed/pitch/volume so
  a replayed clip doesn't sound identical every time.
- Clips are plain mono 16-bit `.wav` files under
  `Android/data/com.stuntitroll.app/files/clips` on your phone's storage - the
  rough equivalent of the original's `%USERPROFILE%\Music\trollboard`.

## Permissions it asks for, and why

- **Microphone (`RECORD_AUDIO`)**: required by Android to use `AudioRecord`,
  even in playback-capture mode.
- **Display over other apps**: for the floating panel.
- **Notifications**: the capture/overlay service shows an ongoing low-priority
  notification with Clip Now / Random / Stop actions, as Android requires for
  any foreground service.

No internet permission is requested or used - everything happens on-device.

## Building

Open the project in Android Studio (Koala or newer) and let it sync, or from
a command line with Gradle installed:

```sh
gradle assembleDebug
```

The repo doesn't check in the Gradle wrapper jar (it's a binary, awkward to
hand-maintain outside an IDE). Opening the project in Android Studio will
offer to add it for you, or run `gradle wrapper` once if you have Gradle
installed locally, and use `./gradlew` after that.

### CI

`.github/workflows/android.yml` builds a debug APK on every push/PR (see the
Actions tab for the artifact), and additionally builds and attaches a release
APK to the GitHub Release when you push a tag like `v1.0.0`. The release APK
is **unsigned** - add a signing config and keystore secrets before shipping it
anywhere that needs an installable, verifiable build.

## License

[MIT](LICENSE)
