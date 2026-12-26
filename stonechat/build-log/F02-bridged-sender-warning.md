# F02 No false sender warning on bridged messages

Status: done
Date: 2026-12-23
Branch and pull request: `claude/project-thread-i0z3zg`, pull request #28 (left open for the owner)
Upstream base: Element X v26.11.1 (`stonechat` at `979708e4`)

## Result
With end-to-bridge encryption on, every bridged message showed a red question mark and "The sender of the event does not match the owner of the device that sent it". That warning is now removed where the room's own bridge explains it: messages from the bridge's contacts, and the user's own messages that the bridge sent for them (double puppeting). It stays for everyone else, including a real Matrix user in a bridged room, and every other warning is unchanged.

## Why it happens
mautrix bridges encrypt every message with the bridge bot's device, also those sent as a contact's ghost user. mautrix-go adds `fi.mau.double_puppet_source` inside the encrypted content of double-puppeted messages (read in v0.33.0, the version mautrix-whatsapp v26.11 builds with). The protocol's answer is MSC4350. matrix-rust-sdk merged it on 2026-12-03 behind an experimental feature (pull request 7251), after this app's SDK (26.11.17) was built, so the app cannot use it.

## The rule
The warning is removed only when all of these hold:
1. The SDK reports `MismatchedSender` (no other warning is touched).
2. The room was detected as bridged by the bridge's space or its bridge info. A manual tag never counts, and a tag of "none" switches the rule off.
3. The bridge's bot is on the user's own server.
4. Either the sender is a ghost of that bot on the same server (bot `whatsappbot`, ghosts `whatsapp_…`), or the sender is the user and the decrypted content carries the double puppet mark.

## How it was verified
CI on the code commit `e3c5ed2f` (workflow run 51253752636 and the rig run):
- `fdroid` debug build: green.
- Unit tests: green on the second attempt, including `BridgeShieldsTest`, the new case in `DefaultRoomOriginsTest`, and Element's `TimelineItemsFactoryTest`, `TimelinePresenterTest` and `PinnedMessagesListPresenterTest`. On the first attempt, tests that need Robolectric failed in two modules (one of them untouched) because the Android jar could not be downloaded from Maven Central.
- Emulator smoke test: green (first attempt). Networks rig: green.

Not verified: a phone; the user's server; a real bridge. The test rig has no encrypted bridge.

## Changes
New: `features/messages/impl/src/main/kotlin/ca/gureet/stonechat/features/messages/shields/BridgeShields.kt` and its test; `RoomOrigins.bridgeBots` in the networks modules (with a test); more Element test classes in the CI step for the chat screen.
Element files edited (ledger in `UPSTREAM.md`): `TimelineItemsFactory.kt`, `TimelineItemsFactoryFixtures.kt`.

## Decisions
- The warning is removed, not greyed: it says nothing the user can act on for a bridged contact.
- The filter sits where timeline items are built, so the timeline, the message action sheet, threads and pinned messages agree without editing each view.
- The SDK gives no sender device for a mismatched message, so the app cannot check that the bot's device encrypted it. The rule rests on who can send as the sender: ghost names are reserved for the bridge on the user's own homeserver. What the rule gives up: that homeserver, or whoever runs it, could put a message in a bridged chat without this warning. They already run the bridge, which reads every message.
- Ghost names come from the bot's name (mautrix defaults). A bridge configured otherwise keeps its warnings.

## Problems and open questions for the Director
- When the app's SDK has MSC4350 and the bridges support it, this rule can be removed.
- The SDK checks for a mismatch before other problems, so for bridged messages this also hides anything it would have said about the bot's device. The room's identity-reset banner is separate and unchanged.

## For the next hand test
1. Open the WhatsApp chat that showed the red question mark: it is gone from the contact's messages, old and new.
2. Send a message from the WhatsApp phone app: it arrives as yours with no warning.
3. A plain encrypted Matrix chat looks as before.

## Handoff
1. `BridgeShields.kt` holds the whole rule (`isSentThroughBridge`).
2. `RoomOrigins.bridgeBots` is for security decisions: detected bridges only.
