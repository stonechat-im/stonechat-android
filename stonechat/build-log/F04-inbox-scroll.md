# F04 Inbox scrolling and a release test build

Status: in progress
Date: 2026-12-26
Branch and pull request: `claude/project-thread-vid1qa`
Upstream base: Element X v26.11.1 (`stonechat` at `266377d58`, F01)

## Result
An inbox row no longer builds its swipe background (the accent strip with its icon and "Read" or "Unread") until the row is being swiped. Material's `SwipeToDismissBox` always composes that background, so every row built it while the list scrolled.

A release build (R8 on, not debuggable) for comparing speed against the debug build: `.github/workflows/stonechat-release-test.yml` builds it, signed with the repository's debug key, and checks on an emulator that it starts, signs in, opens a chat and sends a message.

## How it was verified
ktlint 1.8.0 on the changed files: clean.
CI, first run on the pull request: the three new swipe tests failed (the other 109 inbox tests passed) because the inbox module did not give unit tests its Android resources and manifest. Fixed in the module's build file; the run with the fix is pending. The release build was still running.
Not verified: a phone; how much faster scrolling is (not measured).

## Changes
`SwipeToReadRow.kt`: `RevealedSwipeBackground`. New test `SwipeToReadRowTest`. `features/inbox/impl/build.gradle.kts` turns on the Compose UI test libraries the repository already uses (`includeTestComposeView`).
`.github/workflows/stonechat-release-test.yml`, `stonechat/smoke/release/` (the flow and its runner).
Element files edited: none so far.

## Decisions
- The row reads `SwipeToDismissBoxState.dismissDirection` through `derivedStateOf`, so a swipe recomposes the background twice (out and back), not on every frame.
- The release test build is a workflow of its own, so the debug build and its checks do not wait for R8. M16a's release pipeline replaces it.

## Problems and open questions for the Director

## For the next hand test
1. Swipe a chat to the right and hold it part of the way: the accent strip with "Read" or "Unread" shows as before.
2. Let go past about 40% of the width: the chat is marked, and the row returns.

## Handoff
1. The release test build waits until pull requests 27 to 30 and 32 are in `stonechat`.
