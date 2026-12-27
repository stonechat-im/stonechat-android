# U01 Move to Element X 26.12.3

Status: done (the release test build's result is on the pull request)
Date: 2026-12-27
Branch and pull request: `claude/project-thread-jsbxrj` into `stonechat`, pull request #34
Upstream base: `v26.12.3` (commit `3725ebb6ca59226d992b1b204b72fb69efa59585`), from `v26.11.1`

## Result

Stonechat now contains Element X 26.12.3 (558 upstream commits after `v26.11.1`).

The reason to move: the Matrix Rust SDK in this release includes 0.20.1, which fixes five critical and one moderate encryption flaws
(GHSA-5wm5-prvm-whmh, GHSA-pmx6-3xfv-mh87, GHSA-f7mj-mq4w-h54w, GHSA-45gv-27rj-p9hg, GHSA-847h-2gmw-xp5h, GHSA-88h7-52fr-r3r8).
All of them need a malicious homeserver.

What a user can see:

- Element's new message renderer and timeline animations are on by default.
- Settings has a new "Message text size" row, between Appearance and Media upload quality.
- Whatever else Element changed in 26.12.

## How it was verified

CI at commit `66451d6e`, all passed: the `fdroid` debug APK, code style (ktlint and detekt), the unit tests of every edited module,
rendering of the previews, the networks code against the rig, and the emulator smoke test. Nothing needed fixing after the first push.

The release test build (`stonechat-release-test.yml`, R8 on) was lost twice, after about 50 minutes each time: GitHub reported that the
runner stopped answering, which it puts down to CPU or memory starvation, and no log was kept. Before the move its build step took
about 11 minutes. The first run had the upgrade's changes only, the second also 8 GB of swap. The workflow now runs release lint after
R8 and prints the free memory. That the cause is memory is GitHub's reading; no log has shown it.

Before the first push, in the workspace: ktlint 1.8.0 and detekt 2.0.0-alpha.8 (without type resolution, without Element's own rules)
over Stonechat's Kotlin files and every file with a `STONECHAT` mark. Nothing was compiled there.

Not verified: nothing has been run on a phone. The rendered previews have not been looked at, because the workspace may not download
CI artifacts and CI publishes images to a branch only for `m/` branches.

## Changes

New files: this log.

Element files edited: no file is newly edited. The ledger row of `PreferencesRootNode.kt` gained one sentence.

Merge conflicts, all resolved keeping both sides' intent:

- `README.md`: Stonechat's text kept.
- `ElementXApplication.kt`: the auto-lock tracker and upstream's `applicationInfoLogger.log()`.
- `LoggedInFlowNode.kt`: upstream's `loggedInEventProcessorFactory` change and `networksSessionStarter`.
- `AttachmentsBottomSheet.kt`: the hidden-Poll condition around upstream's new `ListItem` form.
- `PreferencesRootNode.kt`: Stonechat's Settings root, now also passed `onOpenMessageTextSize`.

Stonechat code changed for the new base:

- Sign-in form of a network (`LoginFormView.kt`) and the theme gallery: Element removed the `TextField(value, …)` overloads, so they
  use `TextFieldState`. Typed values stay in the composition only, as before.
- `StonechatSettingsRootView.kt`: the "Message text size" row, and a test for it.
- `InboxRowFactoryTest.kt`: `LatestEventValue.RoomInvite` lost its `timestamp`.
- Style: Element 26.12 turns on more detekt rules. Unused caught exceptions are named `_`, a regex and some test strings became raw
  strings, and `WebLoginPage` suppresses `EqualsWithHashCodeUseSameFields` (equal pages have equal keys).
- Stonechat's workflows: `-Dorg.gradle.unsafe.isolated-projects=false` on every Gradle call with `--no-configuration-cache`.
- `stonechat-release-test.yml`: 8 GB of swap, release lint in its own step after the APK, and a free-memory printout that stops
  Gradle before the runner starves.

## Decisions

- Merged the release tag, so that the next upstream merge starts from a common ancestor. The pull request must be merged with
  "Create a merge commit", not squashed.
- Added "Message text size" to Stonechat's Settings. Stonechat draws its own Settings root, so the new setting would otherwise be
  unreachable. It opens Element's screen with Element's string.

## Problems and open questions for the Director

- The owner has to disable eight Element workflows in the Actions settings. The list is in `stonechat/UPSTREAM.md`.
- Release builds (M16) may need a larger runner or less memory per build than before the move.

## For the next hand test

The APK is in the `stonechat-fdroid-debug-arm64-v8a` artifact of the "Stonechat build" run on the pull request. Install it over the
current build. Going back to an older build afterwards will probably need a new sign-in, because the new SDK upgrades
its local store.

1. The app opens without asking to sign in again, and the inbox and earlier messages are there.
2. Open a bridged chat. Text, links, lists, quotes, mentions and emoji draw as before. Bubbles keep their shape and colours.
3. Send, reply, edit, react and long-press a message. Watch for jumping or flicker while new messages arrive.
4. Settings > Message text size: change it and look at the chat again.
5. Settings > Networks: start a sign-in that asks for a field, and type into it.
6. With app lock on, lock and unlock with the PIN.
7. A notification arrives while the app is closed.

## Handoff

- Upstream turns Gradle's isolated projects on. Keep the flag on any new Gradle call with `--no-configuration-cache`.
- Merge this pull request with a merge commit.
- The Gradle cache is cold after the toolchain change until a run on `stonechat` writes it, so the first builds take much longer.
