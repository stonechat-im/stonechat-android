# F04 Inbox scrolling and a release test build

Status: done
Date: 2026-12-26
Branch and pull request: `claude/project-thread-vid1qa`, pull request #33
Upstream base: Element X v26.11.1 (`stonechat` at `c92c15c75`, A02)

## Result
An inbox row no longer builds its swipe background (the accent strip with its icon and "Read" or "Unread") until the row is being swiped. Material's `SwipeToDismissBox` always composes that background, so every row built it while the list scrolled.

A release build (R8 on, not debuggable) for comparing speed against the debug build: `.github/workflows/stonechat-release-test.yml` builds it, signed with the repository's debug key, and checks on an emulator that it starts, signs in, opens a chat and sends a message.

## How it was verified
ktlint 1.8.0 on the changed files: clean.
CI on `7ca292a33` (with pull requests 27 to 30 merged in, before 32): debug build and inbox unit tests, previews, emulator smoke test, release build and the emulator check of the release APK all green. The pull request is merged only if these, and the style and unit test checks that pull request 32 added, are green on its last commit.
Two earlier runs failed. The new swipe tests could not start because the inbox module did not give unit tests its Android resources and manifest; fixed in its build file. The release check once did not reach the chat list after sign-in, without a crash, on a branch that did not yet have the first-sign-in freeze fix of pull request 32. That this was the freeze is likely but not confirmed; it passed on the next run.
Not verified: a phone; how much faster scrolling is (not measured); the networks screens and badges in the release build.

## Changes
`SwipeToReadRow.kt`: `RevealedSwipeBackground`. New test `SwipeToReadRowTest`. `features/inbox/impl/build.gradle.kts` turns on the Compose UI test libraries the repository already uses, and Android resources for unit tests.
`.github/workflows/stonechat-release-test.yml`, `stonechat/smoke/release/` (the flow and its runner).
Element files edited: none.

## Decisions
- The row reads `SwipeToDismissBoxState.dismissDirection` through `derivedStateOf`, so a swipe recomposes the background twice (out and back), not on every frame.
- The release test build is a workflow of its own, so the debug build and its checks do not wait for R8. M16a's release pipeline replaces it.

## Problems and open questions for the Director
- The release check leaves out the networks screens, because the release build refuses the test rig's plain `http` bridge. A release-only break there (from R8) would not show in CI.

## For the next hand test
1. Install the arm64 APK of the release test build. It is a separate app, "Stonechat", next to "Stonechat dbg": sign in and verify it.
2. Compare scrolling and opening chats with the debug app.
3. Check that the network badges show and that Settings > Networks works.
4. Swipe a chat to the right and hold it part of the way: the accent strip with "Read" or "Unread" shows as before.
5. Let go past about 40% of the width: the chat is marked, and the row returns.

## Handoff
1. "Stonechat release test build" runs by hand from the Actions tab, or on pull requests that change the workflow or `stonechat/smoke/release/`. It is signed with the debug key in the repository; M16a replaces it, and installs from it cannot be updated by a build with another key.
2. The F-Droid release build is shrunk but not renamed, so its stack traces are readable.
3. The inbox module can now run Compose tests (`isIncludeAndroidResources`).
