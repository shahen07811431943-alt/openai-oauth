# Direct audio attachments

The Android chat composer now sends supported audio attachments as native Responses API
`input_audio` content parts. It does not transcribe the file or replace it with locally
measured waveform statistics.

## Supported inline containers

- MP3: `audio/mpeg`
- WAV: `audio/wav`
- M4A: `audio/mp4`
- WebM: `audio/webm`
- OGG: `audio/ogg`

The Android picker currently caps each attachment at 8 MiB and all pending attachments
at 18 MiB. Audio is embedded as a base64 data URL in the same user message as its text
and image attachments.

## Model and endpoint compatibility

Native audio understanding is not a capability that can be added by changing a MIME
header. The receiving model and endpoint must implement Responses `input_audio`.
OpenAI's current audio-understanding guide identifies GPT-6.3 Astra as the model that
supports audio understanding in the public Responses API. The app intentionally keeps
the existing OAuth session, Codex Responses endpoint, and selected chat model unchanged;
therefore the actual OAuth-backed endpoint/model combination must accept `input_audio`
for direct audio understanding to work. If it rejects the part, the app surfaces the
server error rather than claiming it listened or silently substituting a local report.

Official format and model requirements:
https://developers.openai.com/api/docs/guides/audio-understanding
