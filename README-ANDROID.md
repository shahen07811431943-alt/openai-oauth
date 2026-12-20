# ChatGPT Native Android (experimental)

This branch adds a native Android client to the existing `openai-oauth` repository. It is based on the OAuth and Codex transport constants/flow in `packages/core/src/runtime.ts` and model discovery in `packages/core/src/models.ts`.

## What is implemented
- Sign in using the same OpenAI OAuth client ID, issuer, scope, PKCE S256, state validation, and accepted loopback callback used by the main project.
- Exchange and refresh tokens at `https://auth.openai.com/oauth/token`.
- Encrypt the saved token bundle with an AES-GCM key held by Android Keystore.
- Derive the ChatGPT account ID from token claims.
- Discover account-visible Codex models from `/models?client_version=...`; resolve the published Codex package version with a fallback matching the core package.
- Send a Responses API request to `https://chatgpt.com/backend-api/codex/responses`, parse SSE events, and display the model reply.
- Retry a request once after HTTP 401 using refresh token.
- GitHub Actions builds and uploads a debug APK.

## Important compatibility note
The OAuth provider may change client eligibility, callback acceptance, scopes, or Codex transport requirements. The implementation deliberately uses the main branch's registered client ID and `http://localhost:1455/auth/callback` rather than inventing a different redirect URI. Real account sign-in and a live model reply must still be verified on a device with the user's own account. A successful CI build alone is not proof of live OAuth compatibility.

## Build
```bash
gradle assembleDebug testDebugUnitTest
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

No API key, password, or OAuth token should be committed to this repository or pasted into chat.


CI note: The workflow installs current Android SDK platform/build-tools packages directly instead of requesting the retired SDK `tools` package.
