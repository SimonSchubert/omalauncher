# Third-party material

The MIT license in [LICENSE](LICENSE) covers Omalauncher's own code and artwork.
It does not cover the files below, which stay under their owners' terms.

## Coding agent logos

`art/icons/agent-*.svg`, and the PNGs rendered from them in
`app/src/main/assets/icons/agent-*.png` and `app/src/main/res/drawable-nodpi/agent_*.png`.

The marks are trademarks of their owners. They are used only to identify each
agent in the launcher, which is not affiliated with or endorsed by any of them.

| File | Mark | Owner | Source of the drawing |
|---|---|---|---|
| `agent-claude` | Claude | Anthropic | [simple-icons](https://github.com/simple-icons/simple-icons) (CC0-1.0) |
| `agent-codex` | OpenAI | OpenAI | simple-icons (CC0-1.0) |
| `agent-copilot` | GitHub Copilot | GitHub | simple-icons (CC0-1.0) |
| `agent-vibe` | Mistral Vibe | Mistral AI | drawn for Omalauncher, a V in Mistral's colors |
| `agent-cursor-agent` | Cursor | Anysphere | simple-icons (CC0-1.0) |
| `agent-agy` | Antigravity | Google | [@lobehub/icons](https://github.com/lobehub/lobe-icons) (MIT) |
| `agent-grok` | Grok | xAI | @lobehub/icons (MIT) |
| `agent-opencode` | opencode | opencode | @lobehub/icons (MIT) |
| `agent-pi` | Pi | pi.dev | drawn for Omalauncher, a π in the colors of Pi's mark |
| `agent-crush` | Crush | Charm | redrawn from Charm's logo |
| `agent-hermes` | Hermes | Nous Research | the Hermes Agent app icon (MIT) |
| `agent-omp` | Oh My Pi | can1357 | [oh-my-pi](https://github.com/can1357/oh-my-pi)'s icon (MIT) |
| `agent-ori` | OpenRouter | OpenRouter | @lobehub/icons (MIT) |
| `agent-muse` | Meta | Meta | @lobehub/icons (MIT) |
| `agent-kimi` | Kimi | Moonshot AI | @lobehub/icons (MIT) |

## Fonts

`app/src/main/res/font/nerd_symbols.ttf`: symbols from
[Nerd Fonts](https://www.nerdfonts.com) (MIT), [Weather Icons](https://erikflowers.github.io/weather-icons/)
(SIL OFL 1.1) and [Material Design Icons](https://pictogrammers.com/library/mdi/) (Apache-2.0).

`app/src/main/res/font/noto_symbols.ttf`: a subset of [Noto Sans Symbols 2](https://github.com/notofonts/symbols)
(SIL OFL 1.1), Copyright 2022 The Noto Project Authors.

## Omarchy themes

`app/src/main/assets/themes/*.toml` and `app/src/main/assets/theme-backgrounds.txt`
come from [Omarchy](https://github.com/omacom/omarchy), MIT, Copyright (c) David Heinemeier Hansson.
Omalauncher is not affiliated with Omarchy.

## Digital eye wallpaper

`app/src/main/assets/widgets/wallpaper-digital-eye.owl`: by daniil43ru, MIT, from their
[face of the same name](https://github.com/SimonSchubert/omarchy-widgets/tree/main/faces/daniil43ru/digital-eye)
in the widget store. Its digits are a picture rendered from [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono)
(SIL OFL 1.1), Copyright 2020 The JetBrains Mono Project Authors.

## Mesa

`mesa-zink.tar.xz`, on the
[mesa-zink-26.2.8 release](https://github.com/SimonSchubert/omalauncher/releases/tag/mesa-zink-26.2.8):
[Mesa](https://mesa3d.org) 26.2.8 with the patches in `scripts/mesa`, built by `scripts/mesa/build-aarch64.sh`.
Mesa is mostly MIT, with other files under the permissive licenses in its `licenses/` directory.
The archive also carries [wayland-protocols](https://gitlab.freedesktop.org/wayland/wayland-protocols) (MIT).
It isn't in the app: the Linux guest downloads it, checked by SHA-256, when GPU acceleration is turned on.

## Bundled at build time

`scripts/fetch-proot.sh` builds pinned versions of PRoot (GPL-2.0, Termux's fork),
talloc (LGPL-3.0) and libandroid-shmem (BSD-3-Clause) from source; they are not in this
repository. `scripts/fetch-sherpa.sh` does the same for sherpa-onnx (Apache-2.0), with a prebuilt
ONNX Runtime (MIT) from Maven Central. The app lists every component it ships, with its license, under
settings › licenses (`ui/settings/LicensesScreen.kt`, texts in `app/src/main/assets/licenses/`).

## Google Play In-App Updates

The `play` build, the one on Google Play, includes Google's
[Play In-App Updates library](https://developer.android.com/guide/playcore/in-app-updates)
(`com.google.android.play:app-update`) under the
[Play Core SDK Terms](https://developer.android.com/guide/playcore/license). It is not open
source, so it isn't listed under settings › licenses, and the `foss` build (GitHub releases,
F-Droid) leaves it out.
