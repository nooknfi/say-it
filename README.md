# Say it

An Android app that says what you type out loud, and translates speech between languages.

**[Download the latest say-it.apk](https://github.com/nooknfi/say-it/releases/latest/download/say-it.apk)** (Android 8 or newer)

Open the file on your phone. Android will ask you to allow installs from your browser the first time.

<p><img src="docs/speak.png" width="240" alt="Typing text and picking a voice"> <img src="docs/translate.png" width="240" alt="Speech translated to English"> <img src="docs/languages.png" width="240" alt="Downloading languages"></p>

## What it does

- **Speak:** type something and tap *Say it*. Pick from at least 12 voices, half female and half male, and adjust speed and pitch. Misspelled words are underlined, with fixes to tap. Switch languages and it can translate your words first.
- **Translate:** tap *Auto-detect* and let someone talk. The app works out the language and shows the translation as they speak, then reads it aloud. Several people can talk: each voice gets its own "Person" label and color, and *Join in* gives you a turn, plays it in their language, then goes back to listening.
- **Languages:** English is built in. Spanish, Chinese, Tagalog, Vietnamese, Arabic, French, Korean, Russian, Portuguese, Haitian Creole and Hindi are offered first, with 47 more to download.

## Good to know

- **Voices** come from your phone's text-to-speech. Android doesn't say whether a voice is male or female, so the app measures its pitch. If your phone has too few, it fills the list by changing the pitch of the ones it has, marked "tuned". Not every language has a voice on every phone.
- **Spelling** is built in for English, Spanish, French, German, Italian and Russian, and works offline. Other languages use your phone's spell checker, if it has one.
- **Downloads:** each language is about 30 MB. Auto-detect is a one-time 190 MB.
- **Privacy:** translation and auto-detect run on your phone. If you pick a specific language to listen to instead, your phone's own speech recognition is used, which may send audio to its provider (usually Google).
- **Groups:** labels are good guesses from the sound of each voice. Very short phrases may go unlabeled, and people talking over each other can't be separated.
- **Read aloud:** the microphone pauses while the app is speaking, so it doesn't translate itself.

## Building

Open the folder in Android Studio, or run `./gradlew assembleDebug` with JDK 17. Every push to `main` is built and tested on an emulator by GitHub Actions. To publish a version, raise `versionCode` and `versionName` in `app/build.gradle.kts` and push to `main`. Once the tests pass, GitHub publishes the release.

### Signing

Android only installs an update signed with the same key as the version already on the phone. The key is kept out of this repo, in two GitHub Actions secrets: `KEYSTORE_BASE64` (the keystore file as base64, key alias `sayit`) and `KEYSTORE_PASSWORD`. Without them the app still builds, but isn't published. Keep your own backup: a lost key can't be replaced.

Version 1.0.0 used a temporary key, so uninstall it once before installing a newer version.

## Built with

[Google ML Kit](https://developers.google.com/ml-kit) (translation), [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Apache 2.0), [Whisper](https://github.com/openai/whisper) base (MIT), [Silero VAD](https://github.com/snakers4/silero-vad) (MIT), [SymSpell](https://github.com/wolfgarbe/SymSpell) word lists (MIT, based on Google Books Ngram data, CC BY 3.0) and [3D-Speaker](https://github.com/modelscope/3D-Speaker) (Apache 2.0).
