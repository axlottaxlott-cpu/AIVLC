# AI VLC

An Android app combining an AI assistant with an embedded VLC player.
Ask it to play a channel by text or voice, or browse 50 countries of live TV.

## Option A - Build the APK in the cloud (no Android Studio)

1. Create a free GitHub account and a new repository.
2. Upload this whole folder to the repository.
3. Open the **Actions** tab and wait for "Build APK" to finish (about 3-5 minutes).
4. Open the finished run, scroll to **Artifacts**, and download `AI-VLC-debug-apk`.
5. Unzip it to get `app-debug.apk`, send it to your phone, and tap it to install.
   You may need to allow "Install unknown apps" for your file manager.

## Option B - Build locally

1. Install Android Studio Ladybug or newer.
2. Open this folder as a project.
3. Get a free key from https://aistudio.google.com/apikey
4. No code edit needed: open the app, tap **AI Chat**, and paste the key when asked.
5. Press Run to install on a connected phone, or
   **Build > Generate Signed App Bundle / APK** for a release APK.

## Features

- AI chat control (Gemini 2.5 Flash) and voice commands
- Embedded LibVLC playback with HLS, M3U, RTSP support
- 50-country channel browser, search, favourites, Prev/Next surfing
- Full-screen mode, hide-chat viewing, picture-in-picture
- Volume, audio tracks, audio-only mode, subtitles, aspect ratios
- Sleep timer, auto-reconnect, debug overlay, playback settings

## Notes

- The AI key is only needed for chat and voice. Browsing works without it.
- Only stream content that is legal to watch in your region.
