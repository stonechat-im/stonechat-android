# M17 New chat through bridges

Status: done; CI green; waiting for the hand test before merge
Date: 2026-12-23
Branch and pull request: `claude/project-thread-stggeh`, pull request 27
Upstream base: Element X v26.11.1 (unchanged); branched from `stonechat` at `979708e4`

## Result

New chat offers the linked networks. Pick one, then tap a contact, search for someone, or type a phone number or username, and the chat opens. Element's Start chat (Matrix users and rooms) is one chip away, and is what New chat shows when no network is linked or none can start chats. This was planned for after version 1 and was moved into it.

What each bridge offers follows what it announces. Read from the sources of the v26.11 bridges: mautrix-whatsapp has a contact list and phone lookup; mautrix-meta (Instagram) has search only.

## How it was verified

CI on `d3f9838a`, everything green:

- `fdroid` debug build. Networks unit tests: 594, 0 failed, 8 skipped (the rig tests, which run in the rig workflow), including `NewChatModelTest` (8), `NewChatPresenterTest` (10), `NewChatViewTest` (1), `JoinChatRoomTest` (3) and the new cases in `ProvisioningClientTest`. The other unit test steps of the build job passed too.
- Rig workflow: `BridgeRigTest` 8 of 8. Against the test bridge the M17 case read the capabilities, listed two contacts, searched, made a chat by a contact's Matrix ID and another by a typed name (both arrived as invites and could be joined), checked the contacts' names afterwards, and got "Login not found" for an unknown login.
- Emulator smoke: every flow passed. `20_new_chat` listed the test bridge's two contacts, opened a chat from a contact and one from a typed name, and went to Element's Start chat by the Matrix chip and back. As in other runs, the first sign-in flow needed the harness's one restart.
- Previews rendered. Images (read from a job log, since this branch is not `m/NN-slug`), under `img/M17/`: `stonechat_NewChatView_{Day,Night}_0` to `_8`: contacts, a new number, a number without its country code, search results, before a search, loading, bridge unreachable, chat being made, number not on the network. `_7`, chat being made, shows the Cancel button.

Earlier runs on this pull request failed for three reasons, all dealt with: Robolectric could not download its Android jar in some build job steps (network, gone on the next run); the file added to the test bridge did not name its contacts, so one was renamed to its ID when a chat was made; and the smoke flow expected "New room", which Stonechat hides.

Not verified: anything on a phone; a real WhatsApp or Instagram bridge; the typed phone number path end to end (the test bridge looks up names, not numbers; the number rules and the request are unit tested); Back during "Starting chat" (the test presses Cancel; Back relies on the dialog's default); what a real bridge does with a chat whose wait was cancelled.

## Changes

New, in `features/networks`:

- `api`: `NewChatEntryPoint`.
- `impl/client`: `ContactModels.kt` (`BridgeChatApi`, the capability and person types); `ProvisioningClient` calls `v3/capabilities`, `v3/contacts`, `v3/search_users` and `v3/create_dm`.
- `impl/newchat`: the screen (model, state, presenter, view, nodes, entry point).
- `impl/build.gradle.kts`: the usual setup for Compose screen tests, for `NewChatViewTest`, the first one of this module.
- Rig: `stonechat/testrig/dummy/stonechat_people.go` gives the test bridge a two-person contact list, a search and the capabilities; `rig.sh` adds it to its copy of dummybridge.
- Smoke: flow `20_new_chat.yaml`.

Element files edited (matches the ledger in `UPSTREAM.md`): `appnav/.../LoggedInFlowNode.kt` (New chat opens `NewChatEntryPoint`; one constructor parameter, one call, one import).

No new external dependency. `features:networks:api` and `impl` now depend on `features:startchat:api`.

## Decisions

- New chat is a Stonechat screen placed in front of Element's Start chat, not an edit of `features/startchat`. Only the one call in `LoggedInFlowNode` changed.
- No "New group" row: starting group chats through bridges is not part of this.
- A typed number needs `+` and the country code. A number without one could reach somebody else, so the screen asks for it instead of guessing.
- A contact is asked for by the Matrix ID of the bridge's own user for them, which every bridge understands (Instagram cannot look a username up).
- The app joins the room that the user's own bridge returns for the chat it was just asked to make.
- A bridge that does not announce a way to find people is not offered.
- "Starting chat" can be ended with Cancel or Back (audit A02-39): the bridge may load the chat's history before it answers, and the app waits up to 210 seconds. Cancel ends the wait only. If the bridge makes the chat all the same, it arrives like any other chat from the bridge (as an invite under Requests when the bridge does not put the user in the room itself), so the app says nothing about it.
- Small differences from the mockup `NewChat`: no "New group" row, chips 8 dp apart (mockup 6), "Send with" 12 dp below the search (mockup 16), and chips are text only, as drawn there.
- The branch is `claude/project-thread-stggeh`, not `m/17-...`, as the session required.

## Problems and open questions for the Director

- The line for M17 in `stonechat/BUILD_LOG.md` is not added yet. Pull request 26 added a row at the same place after this branch started, so merge `stonechat` into the branch and add the line just before merging.

## For the next hand test

1. Install the debug APK over the Dec 15 build.
2. Tap the New chat button. The linked networks show as chips under "Send with", WhatsApp's contacts below.
3. Tap a contact. The chat opens. If "Starting chat" stays up for long, Cancel leads back to the list.
4. New chat again, type a number with `+` and the country code, and tap "Chat with +…". The chat opens, or the app says the number is not on WhatsApp.
5. Pick the Instagram chip and type a name. Matching people show; tap one.
6. Tap the Matrix chip. Element's Start chat opens; back returns to New chat.

## Handoff

1. Pull request 27 is left open for the owner's hand test.
2. Before merging: merge `stonechat`, add the `BUILD_LOG.md` index line.
3. The chat calls are `v3` only; a bridge without them is simply not offered.
