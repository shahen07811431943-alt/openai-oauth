# Real-device acceptance checklist

Run this checklist on the target Android phone after installing the exact APK produced by the final workflow.

## Install and account
- [ ] Install the APK and launch without a crash.
- [ ] Complete the existing OpenAI OAuth/PKCE browser callback.
- [ ] Confirm the saved session can reload after force-closing and reopening the app.
- [ ] Load available models and send a normal text message.

## Termux execution
- [ ] Run the Termux self-test and verify `CHATGPT_TERMUX_BRIDGE_OK` and `EXIT_CHECK=PASS`.
- [ ] Inspect environment and confirm the command runs as the normal Termux app user, not root.
- [ ] Run a harmless command in the selected workspace and inspect stdout, stderr and exit code.
- [ ] Start a background job that sleeps briefly and writes a marker file.
- [ ] Close the chat screen, reopen the app and verify the task is reconciled to completed with exit code zero.
- [ ] Verify the ongoing notification appears while work is active and disappears after all tasks finish.
- [ ] Repeat with battery optimization enabled and disabled; record manufacturer-specific behavior.

## Memory and artifacts
- [ ] Save and retrieve a non-secret project memory.
- [ ] Save and find a reusable skill.
- [ ] Register a text file and preview it.
- [ ] Register a PDF and an image, then open each through the Android file handler.
- [ ] Verify a deleted or moved file reports a clear failure rather than displaying stale contents.
- [ ] Verify sensitive paths are rejected.

## Approval and safety
- [ ] Confirm a destructive command requires approval.
- [ ] Confirm a denied command does not execute.
- [ ] Confirm publishing or outbound transfer requires approval.
- [ ] Confirm no root command is available through the app.
- [ ] Confirm OAuth credentials are never displayed in chat, logs or project memory.

Record device model, Android version, Termux build, test date and any failures. CI success is not a substitute for this checklist.
