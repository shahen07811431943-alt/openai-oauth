# Termux upstream source import

The official Termux v0.118.3 source is vendored directly into this repository.

- Upstream: https://github.com/termux/termux-app
- Pinned commit: 5b657c6adf4304e5198951ce815fe0205dcac29c
- Source location: `third_party/termux-app/`

The Termux application is the single APK host and launcher. The existing ChatGPT
native client source is compiled into that same Android application and opened from
Termux's own context menu. Its OAuth login, encrypted session storage, model
discovery, Codex Responses API transport and existing tool-call flow are retained.

The ChatGPT source is compiled from `app/src/main/java` and `app/src/main/res`;
it is not shipped as a second application or a second APK.

This is an integration test build. The Termux upstream modules, native terminal
engine, installer and bootstrap/runtime remain included in the unified app build.
