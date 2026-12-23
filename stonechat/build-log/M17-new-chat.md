# M17 New chat through bridges

Status: in progress
Date: 2026-12-23
Branch and pull request: `claude/project-thread-stggeh`
Upstream base: Element X v26.11.1 (unchanged); branched from `stonechat` at `979708e4`

## Result

New chat offers the linked networks. Pick one, then tap a contact, search for someone, or type a phone number or username, and the chat opens. Element's Start chat (Matrix users and rooms) is one chip away, and is what New chat shows when no network is linked or none can start chats. This was planned for after version 1 and was moved into it.

What each bridge offers follows what it announces. Read from the sources of the v26.11 bridges: mautrix-whatsapp has a contact list and phone lookup; mautrix-meta (Instagram) has search only.

## How it was verified

CI on `7f64e536` (pull request 27):

- `fdroid` debug build green. Networks unit tests green: 591, 0 failed, 8 skipped (the rig tests, which run in the rig workflow), including `NewChatModelTest` (8), `NewChatPresenterTest` (8), `JoinChatRoomTest` (3) and the new cases in `ProvisioningClientTest`.
- Rig workflow: `BridgeRigTest` 8 of 8. Against the test bridge the M17 case read the capabilities, listed two contacts, searched, made a chat by a contact's Matrix ID and another by a typed name (both arrived as invites and could be joined), and got "Login not found" for an unknown login.
- Previews rendered.
- Some later unit test steps of the build job (chat screen and Settings, not touched here) failed because Robolectric could not download its Android jar.
- Emulator smoke: flow `20_new_chat` got as far as opening a chat from a contact, then failed: the rig's bridge renamed that contact to its ID when the chat was made. The fault was in the rig's added file, fixed after this run.

Images (rendered in CI, read from the job log), under `img/M17/`: `stonechat_NewChatView_{Day,Night}_0` to `_8`: contacts, a new number, a number without its country code, search results, before a search, loading, bridge unreachable, chat being made, number not on the network.

Not verified: anything on a phone; a real WhatsApp or Instagram bridge.

## Changes

New, in `features/networks`:

- `api`: `NewChatEntryPoint`.
- `impl/client`: `ContactModels.kt` (`BridgeChatApi`, the capability and person types); `ProvisioningClient` calls `v3/capabilities`, `v3/contacts`, `v3/search_users` and `v3/create_dm`.
- `impl/newchat`: the screen (model, state, presenter, view, nodes, entry point).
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
- Small differences from the mockup `NewChat`: no "New group" row, chips 8 dp apart (mockup 6), "Send with" 12 dp below the search (mockup 16), and chips are text only, as drawn there.
- The branch is `claude/project-thread-stggeh`, not `m/17-...`, as the session required.

## Problems and open questions for the Director

- None yet.

## For the next hand test

To be written when CI is green.

## Handoff

To be written when the milestone closes.
