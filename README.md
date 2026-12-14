# Caption Studio

An Android app that turns what people say in a video into captions, translates them, and burns them into a tall 9:16 video for Shorts and Reels.

It is built around one popular Shorts look: the video sits in the middle of a black 9:16 frame, the running transcript builds up above it, and one to three spoken words pop up on the video as they are said. Words you tap are drawn bigger in a red handwritten font.

Everything runs on the phone. Speech recognition uses [whisper.cpp](https://github.com/ggml-org/whisper.cpp) and translation uses Google ML Kit's on-device translator, so your videos are never uploaded.

<p>
<img src="docs/screenshots/04-transcript.png" width="200" alt="Transcript with tapped words highlighted">
<img src="docs/screenshots/05-edit-line.png" width="200" alt="Editing a line">
<img src="docs/screenshots/06-style-dark.png" width="200" alt="Live caption preview in dark theme">
<img src="docs/screenshots/08-export-done.png" width="200" alt="Export finished">
</p>

## What it does
- **Transcribes speech** with word-level timing. It detects the language by itself, or you can pick Hindi, English, Tamil, Telugu, Malayalam or Kannada. Mixed Hindi and English speech is fine.
- **Writes captions in several languages at once:**
  - as spoken (for example Hindi in Devanagari)
  - the same words in English letters (Hinglish or Tanglish)
  - translations into English, Hindi, Tamil and more
- **Lets you edit the transcript:**
  - fix any line in any language
  - translate a line again after editing it
  - nudge a line's start or end by 0.1 s
  - join a line with the next one, or delete it
  - add or remove languages later
- **Highlights words you tap:** they pop on the video in red script or yellow.
- **Four looks:** top transcript + word pop, big words, karaoke line, and plain subtitles. You choose the language for each caption layer, how many words show at a time, the text size, and where the video sits.
- **Exports** a 1080p or 720p 9:16 video with the captions burned in, plus one `.srt` subtitle file per language.
- **Light and dark themes.**

## Screenshots
| Home | New video | Transcribing |
|---|---|---|
| <img src="docs/screenshots/01-home.png" width="220"> | <img src="docs/screenshots/02-new-video.png" width="220"> | <img src="docs/screenshots/03-transcribing.png" width="220"> |

| Transcript | Edit a line | Style preview |
|---|---|---|
| <img src="docs/screenshots/04-transcript.png" width="220"> | <img src="docs/screenshots/05-edit-line.png" width="220"> | <img src="docs/screenshots/06-style-dark.png" width="220"> |

| Style options | Export |
|---|---|
| <img src="docs/screenshots/07-style-options.png" width="220"> | <img src="docs/screenshots/08-export-done.png" width="220"> |

Frames from an exported video, with the Hindi transcript on top and the tapped words "X" and "999" in red script:

<img src="docs/screenshots/09-exported-frames.png" width="660" alt="Frames from an exported video">

## Install
1. Download `CaptionStudio-<version>.apk` from the [Releases](../../releases) page on your phone.
2. Open it. If Android asks, allow your browser or file manager to install unknown apps.
3. Open Caption Studio, tap **New video** and pick a clip.

You need Android 10 or newer on a 64-bit ARM phone (nearly every phone from the last few years).

**First run:** the speech model downloads the first time you transcribe. You can choose the model in Settings:

| Model | Download | Notes |
|---|---|---|
| Best (large-v3-turbo) | 547 MB | Most accurate. This is the default. |
| Balanced (small) | 181 MB | |
| Fast (base) | 57 MB | |

Each translation language also downloads a pack of about 30 MB the first time it is used. After that, everything works offline.

## Build from source
```bash
git clone --recursive https://github.com/easter478/caption-studio-android.git
cd caption-studio-android
./gradlew assembleRelease
```
You need:
- JDK 21
- Android SDK platform 37
- NDK `29.0.14206865`
- CMake `3.31.6`

The SDK manager can install all three Android parts.

Without a signing key, builds are signed with the standard debug key. To sign with your own key:
1. Put it at `signing/captionstudio.keystore`, with the alias `captionstudio`.
2. Set `CS_STORE_PASSWORD` and `CS_KEY_PASSWORD`, or set `captionstudio.passwordCommand` in `~/.gradle/gradle.properties` to a command that prints the password. The account name (`storePassword` or `keyPassword`) is added to the end of that command.

## How it works
| Step | Code | Technology |
|---|---|---|
| Pull out the sound | `engine/AudioDecoder.kt` | MediaExtractor + MediaCodec → 16 kHz mono |
| Speech to text | `engine/WhisperLib.kt`, `src/main/cpp/jni.cpp` | whisper.cpp through JNI (submodule in `third_party/whisper.cpp`), word timestamps, language detection |
| Caption lines | `engine/Pipeline.kt` | Splits words into lines at sentence ends, pauses and a length limit |
| English letters | `engine/Romanize.kt` | Devanagari → Hinglish romanizer with schwa deletion; ICU transliteration for other scripts |
| Translation | `engine/Translate.kt` | ML Kit on-device translation |
| Projects | `data/` | One JSON file per project; each line keeps a word list with times for every language |
| Captions | `render/CaptionRenderer.kt` | One Canvas renderer for both the live preview and the export |
| Preview | `ui/EditorScreen.kt` | Media3 ExoPlayer with a caption overlay |
| Export | `render/Exporter.kt` | Media3 Transformer: 9:16 letterbox + per-frame caption overlay; `.srt` writer |

The UI uses Kotlin and Jetpack Compose.

**Fonts:** [Archivo](https://fonts.google.com/specimen/Archivo), [Hind](https://fonts.google.com/specimen/Hind), [Hind Madurai](https://fonts.google.com/specimen/Hind+Madurai) and [Kalam](https://fonts.google.com/specimen/Kalam), all under the SIL Open Font License.

## Known limits
- English words spoken in a Hindi sentence come out roughly in Hinglish ("norva" for "Nova"). Fix these with the line editor.
- Transcribing takes longer for longer videos, especially with the Best model. For a quick first pass, pick Fast in Settings.
