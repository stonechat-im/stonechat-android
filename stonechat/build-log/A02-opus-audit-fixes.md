# A02 Fixes for the medium findings of audit A02 (M0 to F01)

Status: done (merge waits for the owner)
Date: 2026-12-23
Branch and pull request: `claude/project-thread-emx5j9`, pull request #32
Upstream base: Element X v26.11.1 (`stonechat` at `266377d58`, F01)

## Result

Audit A02 read the whole of Stonechat's own code at `266377d58` and found nine medium and 35 low findings, none high. The owner asked for the nine medium ones. The numbers are the audit's.

| Finding | What was done |
|---|---|
| 19, the PIN screen can be captured in debug builds | Fixed. `FLAG_SECURE` is on in every build. The reason it was off is known now (see Decisions). |
| 3, a bridge that is down at start is not tried again | Fixed. A refresh counts the bridges that gave no usable answer and says when the server could not be asked; both make the start-up loop ask again, with its pauses (six tries in two minutes). After that, a new chat in any bridge's space, or the app staying in or coming back to the foreground, asks them again. |
| 4, new chats in WhatsApp communities stay under Requests | Fixed. The start-up loop watches every room the bridges' spaces list, communities and their chats included, not only the rooms with a badge. |
| 2, a push registration that fails once stays failed, and nothing says so | Fixed. A registration that failed on the homeserver, the push server or the connection is tried again while the app is open and online: after 2 seconds, 15 seconds, a minute, and then every five minutes. From the second failure in a row the inbox says "Notifications are not working", with "Set up", where the reason and "Check again" are. |
| 1, the inbox never says that a network signed you out | Fixed. A banner names the network ("WhatsApp signed you out") and opens Networks. It comes right after "Waiting for network", before the recovery and push banners. The bridges are asked again while the app is open (see 3), so an app that stays open learns of it within about five minutes. |
| 5, the app can freeze right after the first sign-in | Fixed. The server's name is saved on a background thread, so it no longer waits for the main thread while the main thread waits for it. The emulator test no longer restarts a frozen app and tries again: a freeze, in any flow, fails the run. |
| 39, New chat cannot be stopped while the bridge is busy | Written and handed to pull request #27, which adds that screen: the "Starting the chat" window has a Cancel button. It is tested and merged there, not here. |
| 24, no style check runs on Stonechat's code | Fixed. ktlint and detekt check the whole repository on every pull request, with Element's settings, and what they found in 95 files is cleared. |
| 32, CI skips most of Element's tests | Fixed. Every pull request runs all unit tests of every module that holds Stonechat's code or an edited Element file, 26 modules now. The short lists in the build workflow stay. |

## How it was verified

Everything ran in GitHub Actions on `ddc62130e`, pull request #32. The commits after it only complete the notes, add the images, and remove the step that printed them.

- **Build** of the fdroid debug APK: green, with the unit tests it runs by name (1,104 tests, none failed; 8 skipped, 7 of them because they need the rig).
- **Unit tests of every edited module** (new): green, 2,889 tests in 384 classes, 298 of the classes Element's. None failed. 10 skipped: the 7 for the rig, and 3 that Element skips. It takes 8 minutes.
- **Code style** (new): green, ktlint and detekt on the whole repository without a finding. It takes 5 minutes.
- **Previews:** green, 368 images. The two new banners were looked at in light and dark and are fine: `img/A02/stonechat_InboxBannerView_Day_8.png` and `Night_8` ("Notifications are not working"), `Day_9` and `Night_9` ("WhatsApp signed you out"). 276 images are identical to the ones that earlier milestones committed, so the clean-up changed nothing there. The others have no committed image or belong to screens that later milestones changed; they were not looked at.
- **Networks code against the rig:** green, 7 tests.
- **Emulator test:** green in 30 minutes. All 24 flows passed at the first attempt, which is the only one now, 21 for the rig's user and 3 for the user who is only invited. The app froze in none. The window of the PIN screen was secure when `15b` typed the PIN on it. Two sign-ins without a freeze say little on their own, because 19 of the 32 earlier ones went well too. The unit test is what shows the cause and the fix.

Not verified:

- Nothing ran on a phone.
- Findings 1 to 4 were tested with fakes only. No real bridge was stopped and started again, no network signed the user out, there was no real WhatsApp community, and no push server failed.
- The new text of the Delivery card for an earlier registration that could not be removed was rendered, but not looked at.

## Changes

New, in Stonechat's own code:

- `features/networks`: `BridgeRegistry.bridgeRoomIds`, `RefreshResult.bridgesNotAnswered` and `needsFullRefresh`, `NetworksSummary.signedOutNetworks()`; `NetworksStartup` asks the bridges again; `FakeNetworksSummary` in the test module.
- `features/push`: `PushBanner.Failed`; `PushStatusSession` tries again.
- `features/inbox/impl`: the banners `PUSH_FAILED` and `NETWORK_SIGNED_OUT`, and Networks as a screen of the inbox's flow.
- `libraries/preferences/impl` (an Element module): the new file `ca/gureet/stonechat/preferences/EditInBackground.kt`.
- `.github/workflows/stonechat-checks.yml` and `stonechat/scripts/edited_modules.py`; a step for the settings store's tests in `stonechat-build.yml`.
- Emulator test: `15_app_lock` is split in two (`15b_app_lock_pin`), with a check of the PIN screen's secure flag in between; a freeze of the app fails the run; `01b_first_run_picker` and the second attempt are gone.
- For the style check only: 95 files with a new layout or small rewrites, and ten test tag objects and small classes in files of their own name.

Element files edited (in the ledger):

- `libraries/preferences/impl/.../store/DefaultAppPreferencesStore.kt`: one line, the only Element file that is new in the ledger.
- `features/lockscreen/impl/.../unlock/activity/PinUnlockActivity.kt`: the secure flag without its condition.
- For the style check only, eleven files that carried Stonechat edits before. Nine got a new layout of those edits, `LoggedInView.kt` a suppression, and `DefaultLockScreenService.kt` a condition written in two steps.

## Decisions

- **3, a bridge that fails is still not trusted.** A bridge that answered earlier in the run and then fails keeps losing its trust until it answers again (its invites are not accepted meanwhile), as the test from the M3 audit demands. It is asked again soon, so this costs little.
- **3, the foreground loop does not repeat hopeless retries.** Every five minutes in the foreground the bridges are asked once. The six retries follow only when the answer differs from the one the last retries ran out on, so a bridge that is gone for good, or a community with groups the user is not in, costs one round every five minutes.
- **1, the banner's place.** The recovery banner stays until it is dealt with or closed, so a banner behind it might never be seen. A network that stopped is the more urgent of the two.
- **1, one network at a time.** With two networks signed out, the second banner comes when the first is closed or solved. Closing one lasts until the app restarts, unless the user was signed in to that network in between.
- **1, only what the bridge said in this run.** A sign-out that was only saved from the last run is not shown until the bridge was asked again, so the banner does not flash at every start after the user signed in again elsewhere.
- **1, only signed-out accounts.** A login for which the bridge reports another problem still shows in Settings and in Networks only: signing in again may not help there, and some of these pass by themselves.
- **2, what is not tried again by itself.** No push app installed, several and none chosen, and an account that is not verified wait for the user, as before. A failure without a connection does not count towards the banner, because the inbox says "Waiting for network" then.
- **2, a quiet retry.** The status keeps showing the problem while a retry runs, instead of "Setting up…", so the banner and the Delivery card do not come and go every few minutes. "Check again" still shows "Setting up…".
- **2, one problem stays out of the inbox.** "Stonechat could not remove its earlier registration" is retried like the others but shows in Settings only: notifications still arrive, through the public gateway that the user refused.
- **5, the smallest edit.** Element creates its notification channels with `runBlocking` on the main thread, and that is the deeper fault. Moving it would change when channels exist and touch much more of Element. The other half of the deadlock is one line at the sign-in, so that is what changed. A test shows both: the two saves get through now, and with DataStore's own `edit` they wait for each other for ever.
- **5, how often it froze.** In the 16 emulator logs of audit A02 the app froze in 13 of 32 sign-ins, always at this point and never in another flow. The audit counted runs: 11 of 16. So a check for freezes in every flow should not fail runs by chance.
- **24, a clean-up that changes nothing.** Most of it is ktlint's own formatter. detekt's findings were worked through by hand: conditions named or split, `runCatching` (which also swallows a coroutine's cancellation) replaced by Element's `runCatchingExceptions` and `tryOrNull`, ten test tag objects and small classes moved to files of their own name. Three long loops keep their shape with the suppression Element uses for its own. `LocalStonechatCallsHidden` is suppressed too: its place in detekt's list of allowed locals would be one more edited Element file.
- **24, one check for the whole repository.** The two tools run as Element runs them, not only on Stonechat's files: Element's code is clean, so there is nothing to filter, and an edit in any file is covered.
- **32, on every pull request, not once a day.** The audit offered both. The job runs beside the emulator test, which takes longer, so nobody waits for it, and a broken test shows before the merge.
- **32, the list of modules makes itself.** The build workflow names test classes by hand, which is how most of Element's were left out. A script now reads which modules hold Stonechat's files or a `STONECHAT` mark.
- **19, why flow 15 typed a wrong PIN.** Maestro 1.39.0 taps a second time when a tap seems to change nothing: neither the element tree nor a screenshot is different (`retryTapIfNoChange`, on unless a flow says no; read in the byte code of `maestro-client` and `maestro-orchestra` 1.39.0). The keypad's four dots have no text, so only the screenshot could show the change, and a secure window gives none. So 2, 5, 8, 0 became 2, 2, 5, 5. The in-app PIN check passed because it is a text field, whose text is in the tree. The keypad taps now say `retryTapIfNoChange: false`.

## Problems and open questions for the Director

1. The 35 low findings of the audit are not part of this change.
2. Element's `DefaultNotificationChannels` still blocks the main thread at the first start after a sign-in. The one save that met it is out of the way now. Another save into the same settings file, on the main thread and in that same moment, would freeze the app again. The emulator test would show it.
3. The network picker's line "Couldn't refresh your networks" can stay until "Try again" is tapped, although the start-up loop has reached the server in the meantime and the tiles are up to date.
4. The steps in `stonechat-build.yml` that run Element's tests by class name repeat what the new job runs. They can go once that job has proved itself.
5. `InboxBanner.isPush` is used by a test only.
6. `cleanNetworkName` cuts a name at 64 characters and can leave a space at its end.
7. Element's `plugins/` build has ktlint findings of its own. No check covers it, Element's neither.

## For the next hand test

On a phone, in this order:

1. Sign in for the first time after installing: "Choose your networks" opens, and the app does not freeze.
2. With App lock on, take a screenshot of the PIN screen: Android refuses it.
3. Stop one bridge on the server, start the app, start the bridge again: within about five minutes, with the app open, its chats and badges are back without a restart of the app.
4. In WhatsApp on the phone, under Linked devices, log the bridge out: within about five minutes, with Stonechat open, the inbox says "WhatsApp signed you out", and "Open Networks" leads to signing in again.
5. Join a group in a WhatsApp community while Stonechat is open: the chat comes up in the list, not under Requests.

"Notifications are not working" can only be seen when the registration fails twice in a row, for example while the push server is down.

## Handoff

1. Pull requests #27 to #30 were open while this was made. Merge them first and this one last: they and this one touch the same lines in a few places (`BridgeRigTest.kt` with #27; `AppearanceView.kt` and `InboxPresenterTest.kt` with #29; `NetworksListView.kt` and `BridgeRegistryFactory.kt` with #30), and their code has a few style findings that the new check will name.
2. One conflict that git does not show: #30 adds a callback to `NetworksEntryPoint.createNode`. `InboxFlowNode` calls it for the signed-out banner, so that call needs the callback (`openRoom` goes to the inbox's `navigateToRoom`) once both are in.
3. "Stonechat checks" fails on one ktlint or detekt finding. Run ktlint before a push; `UPSTREAM.md` says how.
4. A module gets all its unit tests run in CI as soon as it holds a Stonechat file or a `STONECHAT` mark. There is no list to update.
5. `NetworksStartup` is the only place that asks the bridges again by itself. `RefreshResult.needsFullRefresh` says that only asking the server and the bridges again can help; a membership pass does not ask them.
6. `bridgeRoomIds` has every room of the bridges' spaces, communities included. `roomBadges` has only the rooms that get a badge.
7. A new inbox banner goes at the end of the `InboxBanner` enum, because the preview images are numbered by it. Its rank is in `InboxBanners.pick`.
8. `RegistrationFailureKind.isWorthRetrying` decides which failed registrations are tried again by themselves.
9. Emulator test: taps on a keypad need `retryTapIfNoChange: false` when the window is secure. No flow gets a second attempt, and a freeze of the app fails the run.
10. The app settings file (`DefaultAppPreferencesStore`): a save that can run on the main thread around the sign-in goes through `editInBackground`.
