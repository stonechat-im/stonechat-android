# M17 New chat through bridges

Status: in progress
Date: 2026-12-23
Branch and pull request: `claude/project-thread-stggeh`
Upstream base: Element X v26.11.1 (unchanged); branched from `stonechat` at `979708e4`

## Result

New chat offers the linked networks. Pick one, then tap a contact, search for someone, or type a phone number or username, and the chat opens. Element's Start chat (Matrix users and rooms) is one chip away, and is what New chat shows when no network is linked or none can start chats. This was planned for after version 1 and was moved into it.

What each bridge offers follows what it announces. Read from the sources of the v26.11 bridges: mautrix-whatsapp has a contact list and phone lookup; mautrix-meta (Instagram) has search only.

## How it was verified

CI: not run yet.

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
- The branch is `claude/project-thread-stggeh`, not `m/17-...`, as the session required.

## Problems and open questions for the Director

- None yet.

## For the next hand test

To be written when CI is green.

## Handoff

To be written when the milestone closes.
