# F02 Message the bridge bots

Status: in progress
Date: 2026-12-23
Branch and pull request: `claude/project-thread-ji5xi3`
Upstream base: `v26.11.1` (unchanged)

## Result

The inbox hides the chats with the bridges' bots, so there was no way to reach a bot without searching for it. Settings > Networks now offers "Message the bot" on every network whose bridge names its bot: it opens that chat, or starts it.

## How it was verified

See the pull request.

## Changes

- `features/networks/impl`: `botchat/BotChatOpener` and `DeviceKeysReader`; "Message the bot" in a row's sheet; the Networks list's presenter, state and view; `NetworksBackend.whoami`.
- The rig bridge now allows end-to-bridge encryption (`stonechat/testrig/rig.sh`), not by default.
- `features/networks/api`: `NetworksEntryPoint.createNode` takes a callback that opens a room.
- Tests: `BotChatOpenerTest`, new cases in the Networks list's tests, `BotChatBridgeRigTest` (against the rig bridge), smoke flow `21_message_bot`.
- Element files edited: `appnav/.../LoggedInFlowNode.kt`, `features/preferences/api/.../PreferencesEntryPoint.kt`, `features/preferences/impl/.../PreferencesFlowNode.kt` and its `DefaultPreferencesEntryPointTest.kt`. All are in the ledger.

## Decisions

- **The entry is on the Networks screen**, in each network's sheet, not a new screen or an inbox row. The bot chats stay hidden from the inbox.
- **A row without a login now opens its sheet** ("Connect", "Message the bot") when tapped. Its Connect button still connects in one tap.
- **The bridge's management room is opened first**, because a bridgev2 bot takes a command without the prefix (`!wa help`) only there (read in mautrix-go v0.34.0, `bridgev2/queue.go`). The bridge is asked at the tap, not only the saved state.
- **With no management room, a new chat is made even if another chat with the bot exists**: the bridge marks the new one, and the old one would need the prefix.
- **The chat is encrypted whenever the bot can read it**, because the owner wants encryption on for everything. The sign is the bot's published device keys (`keys/query` on the user's homeserver): mautrix makes the bot a device only when `encryption.allow` is true. With keys, a new chat is made encrypted and an older unencrypted one has encryption turned on when opened, which cannot be undone. Without keys (encryption off, as the setup guide first installs it) the chat is not encrypted, since the bot could not read it. When the homeserver cannot be asked, no chat is made. Cross-signing was not used as the sign, because a bridge with `self_sign` off can still decrypt.

## Problems and open questions for the Director

- The bot chats are hidden from the inbox, so a notice from a bot (for example that a network signed the account out) shows no unread mark anywhere. The Networks screen still shows the account under Needs attention.

## For the next hand test

In Settings > Networks, tap a connected network, then "Message the bot". The chat with the bot should open; type `help` and it should answer with its list of commands, without any `!` prefix. Back should return to Networks.

## Handoff

1. `DefaultBotChatOpener` is the one place that decides which room is the chat with a bot, and whether it is encrypted.
2. `NetworksEntryPoint.createNode` takes a `Callback` to open a room over the Networks screen.
