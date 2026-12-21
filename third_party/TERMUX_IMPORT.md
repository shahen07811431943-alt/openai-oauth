# Termux upstream source pin

This directory is a Git submodule pointing to the official Termux app source.

- Upstream: https://github.com/termux/termux-app
- Pinned release: v0.118.3
- Pinned commit: 5b657c6adf4304e5198951ce815fe0205dcac29c

The submodule contains the upstream Android app, terminal UI, shared Android utilities,
installer/service code, manifests, resources and build configuration.

IMPORTANT:
This is a source import step, not yet a completed in-process integration.
The upstream app currently uses the `com.termux` application identity and its own
bootstrap/runtime paths. The host app must not simply copy the upstream Java files
or add the upstream app module as-is. A following integration stage must adapt the
package identity, runtime data paths, manifest components, native build and bootstrap
installation for the single ChatGPT APK while preserving upstream licensing notices.

To fetch the pinned source locally:
`git submodule update --init --recursive third_party/termux-app`
