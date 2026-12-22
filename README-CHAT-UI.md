# ChatGPT Conversation UI — Android

This branch starts from `feature/modern-arabic-ui` so the native Android OAuth and Codex connection remain based on the existing implementation.

## Preserved account and model connection

- Existing OpenAI OAuth authorization flow, client ID, PKCE, state validation and callback URI.
- Existing token exchange and refresh flow.
- AES-GCM encrypted session storage backed by Android Keystore.
- Existing account model discovery and Codex Responses transport/SSE parsing.
- Existing tool execution and user-approval flow.

The OAuth implementation and transport were intentionally not rewritten as part of the UI work.

## Conversation interface

- Arabic-first ChatGPT-style layout with a navigation drawer.
- New conversation and saved conversation history.
- Account status, sign-in and sign-out actions in the drawer and settings.
- Dark/light appearance setting retained.
- Voice dictation through Android speech recognition and text-to-speech for assistant replies.
- Multi-file picker for images, PDFs, text/code, office documents and supported audio formats.

## Attachment handling

The composer currently packages image inputs as `input_image`, documents as `input_file`, and supported audio as `input_audio` data URLs in the latest user message. Per-file size is capped at 8 MiB and total queued attachment payload at 18 MiB to avoid oversized mobile requests.

Supported audio MIME types in this initial implementation: MP3, MP4/M4A, WAV, WebM and OGG. Other audio codecs, video, archives and arbitrary binary files are not claimed as supported. Actual acceptance depends on the selected model and the ChatGPT Codex backend; verify with live account tests. A CI build does not prove that every model accepts every attachment type.

## Build and test

GitHub Actions runs unit tests, assembles the debug APK and uploads the artifact:

- Workflow: `.github/workflows/android-apk.yml`
- APK: `app/build/outputs/apk/debug/app-debug.apk`
- Artifact name: `chatgpt-native-debug-apk`

Manual device testing is still required for OAuth login, logout, model discovery, text chat, image/document/audio attachment acceptance, and token refresh.
