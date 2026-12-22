# ChatGPT + Termux Agent: completion and validation contract

## User-visible capabilities
- Existing OpenAI OAuth/PKCE session and Codex Responses transport are retained.
- Codex can call the local Android and Termux tools exposed by `CodexToolRuntime`.
- Termux jobs are started separately from the chat request and are recorded in SQLite before launch.
- Task and event metadata, project memories, reusable workflow instructions, and artifact metadata are stored in separate local SQLite databases.
- Text artifacts can be previewed with a bounded read. Registered non-text artifacts can be handed to Termux's `termux-open` integration after an explicit approval.
- The task screen can request reconciliation of the persistent task journal with Termux job state.

## Safety boundaries
- Commands run as the normal Termux app user; no root escalation is provided by this integration.
- Path normalization and command approval checks are guardrails, not an OS sandbox. Never execute untrusted downloaded scripts automatically.
- Opening a registered artifact may expose it to another installed Android application; require user approval.
- Artifact registration stores metadata and a path, not a copy or backup of file contents.
- Never save access tokens, passwords, private keys, or raw sensitive files in project memory or artifact previews.
- Publishing, pushing, deleting, privilege escalation, and outbound data transfer require explicit user approval.

## Required verification
1. Run `:app:testDebugUnitTest` and `:app:assembleDebug` in one Gradle invocation.
2. Verify the expected APK exists and is non-empty; publish its SHA-256 and upload it as a workflow artifact.
3. On a real device, sign in using the existing OAuth flow, run the Termux self-test, launch and poll a harmless background job, close/reopen the app and reconcile its status.
4. Register and open a harmless text file and a sample PDF/image using installed Android handlers.
5. Verify Android notification permission, foreground-service notification behavior, battery restrictions, and recovery after process death on the target device.

A successful CI build proves compilation and the automated unit tests only. It does not prove OEM-specific background execution, installed Termux compatibility, external file handlers, or real-device OAuth behavior.
