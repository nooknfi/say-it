# Say it

An Android app that says what you type out loud, and translates speech between languages.

**[Download the latest say-it.apk](https://github.com/nooknfi/say-it/releases/latest/download/say-it.apk)** (Android 8 or newer)

Open the file on your phone. Android will ask you to allow installs from your browser the first time.

<p><img src="docs/speak.png" width="240" alt="Typing text and picking a voice"> <img src="docs/translate.png" width="240" alt="Speech translated to English"> <img src="docs/languages.png" width="240" alt="Downloading languages"></p>

## What it does

- **Speak:** type something and tap *Say it*. Pick from at least 12 voices, half female and half male, and adjust speed and pitch. Switch languages and it can translate your words first.
- **Translate:** tap *Auto-detect* and let someone talk. The app works out the language and shows the translation as they speak, then reads it aloud. Tap your own language to reply in theirs.
- **Languages:** English is built in. Spanish, Chinese, Tagalog, Vietnamese, Arabic, French, Korean, Russian, Portuguese, Haitian Creole and Hindi are offered first, with 47 more to download.

## Good to know

- **Voices** come from your phone's text-to-speech. Android doesn't say whether a voice is male or female, so the app measures its pitch. If your phone has too few, it fills the list by changing the pitch of the ones it has, marked "tuned". Not every language has a voice on every phone.
- **Downloads:** each language is about 30 MB. Auto-detect is a one-time 161 MB.
- **Privacy:** translation and auto-detect run on your phone. If you pick a specific language to listen to instead, your phone's own speech recognition is used, which may send audio to its provider (usually Google).
- **Read aloud:** the microphone pauses while the app is speaking, so it doesn't translate itself.

## Building

Open the folder in Android Studio, or run `./gradlew assembleDebug` with JDK 17. Every push to `main` is built and tested on an emulator by GitHub Actions. To publish a version, raise `versionCode` and `versionName` in `app/build.gradle.kts` and push to `main`. Once the tests pass, GitHub publishes the release.

### Updates

Releases are signed with a temporary key made during each build, so Android asks you to uninstall the old version before installing a new one. Add a permanent signing key before sharing the app widely.

## Built with

[Google ML Kit](https://developers.google.com/ml-kit) (translation), [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Apache 2.0), [Whisper](https://github.com/openai/whisper) base (MIT) and [Silero VAD](https://github.com/snakers4/silero-vad) (MIT).
