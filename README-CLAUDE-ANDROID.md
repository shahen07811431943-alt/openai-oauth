# Claude Android Model Test Lab

Native Android test client for the official Anthropic Claude API.

## Important authentication distinction

This project does **not** reuse Claude.ai / Claude Code subscription cookies, OAuth tokens, or private endpoints to send model requests. Anthropic's current policy says third-party developers must not route requests through Free/Pro/Max/Ultra subscription credentials. Claude Code OAuth is intended for unmodified Claude Code and native Anthropic applications.

A "Sign in with Claude" OAuth ID token only proves a user's identity; it is not a Claude API credential and does not grant access to subscription usage. The supported way for this standalone model tester to discover models and receive replies is an API key from Claude Console, billed under that Console organization.

Anthropic also offers Linked Billing through Claude Platform OAuth. That requires a registered confidential OAuth app and a backend with client authentication; it is not a mobile-only public-client flow. It can be added later if the user has an eligible Claude Console organization and completes Anthropic's app setup.

Official references:
- https://code.claude.com/docs/en/legal-and-compliance
- https://platform.claude.com/docs/en/manage-claude/oauth-apps/overview
- https://platform.claude.com/docs/en/api/models-list
- https://platform.claude.com/docs/en/api/messages

## Implemented
- Arabic Android interface.
- Secure local storage of the user's API key using AES-GCM and Android Keystore.
- Discover model IDs from GET /v1/models, following pagination.
- Send a test prompt to POST /v1/messages.
- Display HTTP status, model ID, answer text, and input/output token usage.
- GitHub Actions builds a debug APK and uploads it as an artifact.

## Build
gradle assembleDebug testDebugUnitTest

The API key is entered on the device only. Never commit it to GitHub or paste it into chat.
