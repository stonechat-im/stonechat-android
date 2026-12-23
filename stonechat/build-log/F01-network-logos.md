# F01 Network logos without federation

Status: done
Date: 2026-12-23
Branch and pull request: `claude/project-thread-0bp0yl`, pull request #26
Upstream base: `v26.11.1` (unchanged)

## Result

The owner reported from a hand test that the bridges' logos were missing. The app now ships the logos of eleven networks (WhatsApp, Instagram, Messenger, Signal, Telegram, Discord, Google Messages, Google Chat, X, Bluesky, iMessage) and draws them on the chat badges, the favourites, the networks list and the network picker. A network not on the list still shows the bridge's icon, or its first letter.

## Cause

Each mautrix bridge writes its network's icon into `whoami` and the bridge info as a fixed `mxc://maunium.net/...` URL (checked in the published Go modules of mautrix-whatsapp and mautrix-meta v0.2612.0; `network_icon` has no config option in mautrix-go v0.34.0). A homeserver with federation off cannot fetch media of another server, so the icon fails to load. This was not reproduced against the owner's server: it rests on the bridge source and on the setup guide turning federation off.

## Changes

- `libraries/stonechatui`: `NetworkLogo`, `NetworkLogoImage`, `NetworkAvatar`, eleven vector drawables, `NetworkLogoTest`.
- `features/inbox/impl`: `NetworkBadge` draws the shipped logo first.
- `features/networks/impl`: the networks list and the picker draw through `NetworkAvatar`.
- `features/networks/uitests`: `NetworkLogosPreview`.
- Element files edited: none.

## Decisions

- **The logos are shipped in the app.** `inbox-module-sketch.md` and the M7 brief say the real icons come from the bridges at runtime; that cannot work without federation. Fetching them from `maunium.net` instead would have the phone contact an outside server.
- **A shipped logo wins over the bridge's icon**, so a known network never asks for an image that fails. A bridge that sends its own icon for one of these networks shows the shipped one.
- The glyph paths are from Simple Icons 16.41.0 (CC0-1.0), copied into drawables, not added as a dependency. The marks are trademarks of their owners and are used only to name the network.
- Slack, LinkedIn and Google Voice have no logo there, so they keep the old behaviour.

## How it was verified

CI of the code commit (pull request #26, head `5421e53b`, run 51249557472 and the rig workflow):

- Build of the fdroid debug APK: passed.
- Unit tests: none failed. Networks 566 run, 7 skipped; inbox 109; `NetworkLogoTest` 3; Element messages tests 135, 1 skipped; and the other modules the workflow lists.
- Previews rendered (364 images, `NetworkLogos` Day and Night among them). They are not published from this branch.
- Networks code against the rig: passed.
- Emulator smoke test: passed. The invited-only user's first sign-in failed once on the picker and passed on the runner's retry (the start-up freeze of A01's Handoff point 4).

The shapes of the eleven logos were also looked at by drawing the drawables' paths in a desktop browser.

Not verified: the logos as Android draws them were not looked at (builders cannot download the images), nothing ran on a phone, and the smoke test's bridge is not on the list, so no flow shows a shipped logo.

## For the next hand test

With a WhatsApp and an Instagram bridge: the chat rows show each network's logo in the corner of the avatar, and Settings > Networks and "Choose your networks" show the same logos.

## Handoff

1. Draw a network's picture with `NetworkAvatar` (`libraries/stonechatui`), never with a bare `mxc://` icon.
2. To add a network, add a drawable, an entry in `NetworkLogo` and its IDs in `NetworkLogo.of`: both the bridge's `network_id` and the `protocol.id` of its bridge info.
