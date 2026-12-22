# Agent Foundation Audit — Stage 1

## Scope and invariants

This audit is for the `fix/termux-tools-model-routing` branch. The existing OpenAI OAuth and Codex connection is the compatibility baseline and must not be replaced while the agent runtime is extended.

The following authentication behavior is intentionally preserved:
- OAuth authorization-code flow with PKCE S256.
- Existing localhost callback at `http://localhost:1455/auth/callback`.
- Existing OpenAI client ID, scopes, state validation, token exchange and refresh flow.
- AES-GCM session storage backed by Android Keystore.
- Existing ChatGPT account ID header and Codex Responses transport.

Do not change these values or flows as part of unrelated agent work. Any future authentication change requires a separate, explicit compatibility review and a real-device sign-in test.

## Existing foundation confirmed

- Native Android chat client and model selection.
- Local Termux/device function tools exposed to the Codex Responses request.
- Embedded Termux source tree in the same repository.
- Termux command/result bridge using the Termux service execution contract.
- Basic long-running process files under the agent's Termux home.
- Conversation and task records stored locally.
- Approval dialog for selected destructive, sensitive, privilege and outbound operations.

## Gaps that must be addressed in later stages

1. **Execution isolation:** the current shell bridge executes commands as the normal Termux app user. The path checks are guardrails, not an OS sandbox. Shell scripts can change directories, access other readable paths, invoke interpreters, or follow links. Never describe this as a secure filesystem sandbox.
2. **Durable job lifecycle:** the current result callback queue is in-process. A process death can lose the immediate callback even if Termux continues the command. The job files help recovery but need a durable state machine, ownership checks, timestamps, cancellation and restart reconciliation.
3. **Approval coverage:** command-pattern checks are heuristic and cannot reliably identify every destructive or outbound action. Replace them with explicit capability classes and a central approval policy; retain the OS app UID boundary and do not add root.
4. **Dynamic capabilities:** tool definitions are currently compiled into a static list. A registry, discovery/import pipeline, compatibility checks and reusable skill store are still required.
5. **Context and memory:** conversation history is currently sent as a growing full transcript. Add project/task memory, compact capability summaries, retrieval and context budgeting.
6. **Artifact delivery:** chat output is primarily text. Add a typed artifact catalog and safe previewers for documents, images, media, web previews and project outputs.
7. **Background execution:** verify Android foreground-service behavior, notifications, process survival, battery restrictions and recovery on real devices and supported Android versions.
8. **Credential hygiene:** audit the full vendored tree and CI configuration for committed signing material or credentials. Do not print secrets in logs. If an actual private key or credential is confirmed exposed, remove it and rotate it.

## Stage 1 acceptance criteria

- Baseline unit tests cover workspace path normalization, sensitive-path classification, approval heuristics and job identifier validation.
- OAuth/login and Codex transport source remains unchanged.
- No APK is delivered as a user-facing milestone.
- Later stages must add tests before changing the corresponding runtime subsystem.
