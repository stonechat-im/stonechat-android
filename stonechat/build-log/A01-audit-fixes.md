# A01 Fixes for Neon audit A01 (M8a to M11)

Status: done
Date: 2026-12-14
Branch and pull request: `claude/project-thread-fud5fa`, pull request #23 (left open for the owner)
Upstream base: Element X v26.11.1 (`stonechat` at `09f0bd58`, M14)

## Result

Audit A01 (Neon's audit of pull requests #12 to #16, M8a to M11, made at `4d4f00ad`) has 26 findings: 2 high, 14 medium, 9 low, 1 note. M12 to M14 had landed since, so each finding was read again against the code at `09f0bd58`. All 26 still held. This change fixes what could be fixed without a phone or a decision from the owner; the table says which is which.

| Finding | What was done |
|---|---|
| A01-1 (high) | Fixed. The inbox no longer logs a room ID: the failed-action log has the action and the exception's class, `roomNotFound` has no ID in its message, the "already loading a room" warning has none. `SelectNewOwnersWhenLeavingRoom` goes back instead of throwing when the room is gone. Element's `HomeFlowNode`, which is not used, keeps its own `error(...)`. |
| A01-2 (high) | Fixed in the flows. The picker check cannot be in `02_firstrun`: the runner restarts the app between `01_signin` and `02_firstrun` (M13b stores a setting and reads the secure flag), and the prompt is marked shown by then, so the first run of this change showed that `02_firstrun` has not seen the picker since M13b. The check is now at the end of `01_signin` (the picker, its "Dummy" tile, and one of its two buttons tapped, none optional). It has no screenshot (the window is secure until the runner stores the setting). When the app freezes at start (Element's `DefaultNotificationChannels`, M4) and the picker cannot be shown, the runner restarts the app and runs the new `01b_first_run_picker`, which repeats the picker steps without signing in again (a second sign-in of the same user meets the identity screen first). |
| A01-3 | Fixed. A list that is a whole number of pages asks for the next page once for that size, not on every update (`shouldLoadMore`). |
| A01-4 | Fixed. The Requests list, the favourites grid and the search results rebuild their rows on a notification settings change (500 ms debounce, as the main list) and when the date or time zone changes. |
| A01-5 | Fixed. The favourites' rooms are asked for in the same `RoomOrigins.resolve` call as the visible rooms (each call replaces the queue of the one before, so a separate call would have been dropped). |
| A01-6 | Fixed. A list that has no chat to show and no request for one second is the empty inbox, so an account with only a bridge's hidden space and bot room gets the "No chats yet" screen; with pending requests the list stays, so the Requests row stays reachable. |
| A01-7 | Fixed. The sheet keeps the last row it was built from when the chat leaves every loaded list, and the favourite switch follows the tap. |
| A01-8 | Fixed. An empty list from before the query's filter is "loading" until the list answers (at most 1.5 s), so "No chats match" no longer flashes. |
| A01-9 | Fixed. "Mark as read" returns the unread flag's failure too. |
| A01-10 | Partly. The swipe state is no longer saved, so a row that comes back from a scroll or a recreation starts settled and cannot run its action again. Whether a short quick flick passes the velocity threshold is not changed: it needs a phone. |
| A01-11 | Fixed. The picker opens first and is marked after; the mark is kept in memory too, so a failed write shows it once more after a restart, not at every return. |
| A01-12 | Fixed. With known networks and a server that could not be asked, the picker says so, with "Try again"; a spinner shows while the server is asked. |
| A01-13 | Fixed. The two Element onboarding tests that click the QR button use `isAddingAccount = true` (the state in which Element's page is still drawn); new tests cover the welcome screen; CI runs both. |
| A01-14 | Fixed. Only the normal mode takes the network hint (an edit and a reply keep "Message"); the placeholder is a key of the rich editor's `remember`. |
| A01-15 | Fixed. The sheet's scrim follows the theme: graphite at 45% and 72% in dark, the light mockup's ink at 28% and 34% in light. |
| A01-16 | Fixed. The summary's accessibility description is the "Sent on" line. |
| A01-17 | Not changed: needs the Director's decision (see below). |
| A01-18 | Fixed. The space invite preview is a space. |
| A01-19 | Partly. Requests row and the pill grow with text; the avatar button is 48 dp; the favourites' names are cut to a safe length; rows and favourites say what a long press does. Not changed: the favourites grid's four fixed 76 dp cells still need 320 dp. |
| A01-20 | Fixed. The search text is not saved across a restart. |
| A01-21 | Fixed. The results keep clear of the keyboard, and its search key closes it. |
| A01-22 | Fixed. The welcome screen and the empty inbox scroll; the version line is a 48 dp target; the pill button grows with its text; picker tiles that cannot be used say "Not available", and a login problem is told from signed out. |
| A01-23 | Partly. The network name is made safe where the label is made (new lines, direction overrides and control characters removed, 64 characters). Not changed: `Whoami.networkName` at its source (`ProvisioningMappers.kt`, which pull request #21 edits), and the top bar at large font sizes (needs a phone). The comment in `MessagesViewTopBar` now says what the code does. |
| A01-24 | Partly. No animation without a blur to animate; the pinned messages list gets the stronger tint (`blurBehind`). The thread view keeps the blur, tint and "Sent on" line: see Decisions. |
| A01-25 | Partly. `01_signin` checks the name and tagline; `08_requests` the list; `09_search` a query with no match; `setup_smoke.py` fails when a fragment or an invitee chat is missing; CI runs and reports the messages, composer and login tests. Not done: the Muted check of `10_row_actions` cannot be scoped to the chat (the description is a node of its own, apart from the name; a scoped text failed in CI), so the sheet's "Unmute" for that chat is what ties it. See Decisions for the rest. |
| A01-26 | Fixed in the notes: M09, M10 and M11 logs and the ledger. |

## How it was verified

The workflow `Stonechat build` ran on every push to this branch. The results below are those of the last run that had all of this change's files, on `9b05c80f4` (the commit after it only edits this log and `BUILD_LOG.md`, and runs the checks again). The unit-test totals were the same on `e35d6fcb0` and `9b05c80f4`.

- Build fdroid debug APK: green. The debug build, and every unit-test step:
  - networks 432 tests, 6 skipped (they were skipped before); inbox 107 (`InboxPresenterTest` 27, `InboxSmallListsTest` 11, `InboxRoomActionsTest` 9, `InboxSearchPresenterTest` 7, `RequestsPresenterTest` 2, the rest as before); login 25 (the new `StonechatWelcomeScaffoldTest` 11, Element's `OnboardingViewTest` 14); text composer 4 (`TextComposerEndButtonTest`); Element's messages tests of the files edited 135, 1 skipped (`TimelineViewTest`, which skips one test of its own), none failed: `PinnedMessagesListViewTest` 3, `ActionListPresenterTest` 36, `MessageComposerPresenterTest` and the voice message composer's 82, `TimelineViewTest` 12, `DefaultMessagesEntryPointTest` 2. The chat screen step (`ActionLookTest`, `ChatNetworkLabelTest`, `MessagesPresenterTest`) passed; its table is not in the summary because the later step ran the same module and the summary lists the last run of a module.
- Render the networks previews: green, 324 images rendered, which include the three new picker states. They are not committed, because builders cannot download artifacts and the `publish-previews` job runs only for `m/NN-slug` branches. The Director cannot compare these images with the mockups from this branch.
- Networks code against the rig: green.
- Emulator smoke test: green, `=== result: exit 0, only-invited user: passed`, 20 flow passes. For the rig user, `01_signin` failed on its first attempt (nothing was shown for two minutes after the sign-in: the app froze at start) and passed on the second attempt, which restarted the app and ran `01b_first_run_picker` (the picker, its Dummy tile, its Done button); every other flow passed on its first attempt: `01_signin` for the invited-only user, `02_firstrun`, `03_home`, `04_open_chat`, `06_networks`, `07_chips`, `08_requests` (with the new list tag), `09_search` (with the new no-match query), `10_row_actions`, `16_push_status`, `12_form_login_error`, `11_form_login`, `13_appearance`, `13b_appearance_coral`, `14_privacy`, `14b_privacy_hide_off`, `15_app_lock`, `05_invitee_auto_join`. The secure flag and launcher alias checks passed. On `e35d6fcb0` every flow passed on its first attempt, and the welcome name and tagline, the picker and Dummy tile, and the no-match query were seen to run.

Not verified:

- Nothing ran on a phone. Every claim about how a screen looks or behaves comes from unit tests, previews that were rendered but not looked at, or the smoke flows' element dump.
- The scroll of the welcome and empty screens, the picker's spinner and stale notice, the larger touch targets, the keyboard insets of the search results, and the light scrim have only a unit or preview test, if any; none was seen at a large font size or in a small window.
- A01-10's flick sensitivity, A01-14's hint in the rich editor (Compose cannot see the `EditText`'s hint, so there is no test of it), and the thread view's sheet.
- `03_home`'s favourite chat is still found by name only.

What the other runs found (all fixed or recorded, none in the code of the app): two test files did not compile (the request list's test called a method the data source does not have; a second use of `activity!!` in one test lambda did not compile, which a helper function avoids); one new test waited for a state that had already come; the first smoke flow required the picker in `02_firstrun`, where the runner has restarted the app and marked the prompt shown, so the check moved to `01_signin`; a scoped Muted check could not match, as the description is its own node; a screenshot in `01_signin` failed because the window is secure until the runner stores a setting; and on the commit that only edited this log the invited-only user's sign-in froze at start twice in a row (the M4 ANR) and the rig job could not fetch a Gradle plugin once (a re-run passed), so `01_signin` got the restart-and-recheck second attempt that `02_firstrun` has, and it was needed on the next run.

## Changes

New code, all in Stonechat's own modules, under `ca.gureet.stonechat`:

- `features/inbox/impl`: `InboxDataSource.updateFavouriteRooms`, `shouldLoadMore`, `EMPTY_INBOX_CONFIRM_MS` and `SEARCH_RESULTS_WAIT_MS`; `InboxSmallList`, the Requests, favourites and search data sources and the search presenter take `NotificationSettingsService` and `DateTimeObserver`; the presenter, flow node, `InboxRoomActions`, `SwipeToReadRow`, `RequestsRow`, `FavouritesGrid`, `InboxRows`, `InboxTopBar`, `InboxSearchView`, `InboxView` (the empty screen scrolls), the preview providers; strings `stonechat_inbox_long_click_label`.
- `features/networks/impl`: `FirstRunStore`, the picker (state, presenter, view, preview provider; strings for the stale notice, the checking spinner and the tile labels).
- `libraries/stonechatui`: `StonechatWelcomeView` (scrolls, 48 dp version line), `StonechatPillButton` (minimum height).
- `features/messages/impl`: `ActionLook.kt` (theme-aware scrim, `blurBehind`), `ChatNetworkLabel.kt` (`cleanNetworkName`), the previews.
- New tests: `InboxPresenterTest`, `InboxRoomActionsTest`, `InboxSmallListsTest`, `InboxSearchPresenterTest`, `FirstRunStoreTest`, `PickNetworksPresenterTest`, `PickerTilesTest`, `ActionLookTest`, `ChatNetworkLabelTest`, and `StonechatWelcomeScaffoldTest` (new file in `features/login/impl`).
- Smoke: flows `01`, `08`, `09`, `10`, the new `01b_first_run_picker`, `run_on_emulator.sh` (the second attempt for `01_signin`), `setup_smoke.py`, the README.
- CI: a step for the login, composer and messages tests the audit named; the summary and upload lists gain `features/login`, `libraries/textcomposer` and `features/messages`.

Element files edited (each marked `STONECHAT:` in the code, listed in the ledger in `UPSTREAM.md`):

- `features/login/impl/src/test/.../OnboardingViewTest.kt`: `isAddingAccount = true` in two tests.
- `libraries/textcomposer/impl/src/main/.../TextComposer.kt`: the placeholder is for the normal mode only, and a key.
- `features/messages/impl/src/main/.../actionlist/ActionListView.kt`: `blurBehind`, the scrim call, the summary's accessibility description.
- `features/messages/impl/src/main/.../MessagesView.kt`: one line, `blurBehind = true`.
- `features/messages/impl/src/main/.../topbars/MessagesViewTopBar.kt`: a comment.

## Decisions

- On 2026-12-14 pull request #22 (the M13 and M14 audit fixes) merged first, so `stonechat` was merged into this branch (no rebase): the only conflict was the index table of `BUILD_LOG.md`, where both lines are kept. The checks ran again on the merge commit; their result is in the pull request, and is not in the numbers above, which are from before the merge.
- The base is `stonechat` (the repository has no `main`). No finding exists only on the M15 branch. Pull request #21 (M15) and #22 (the M13 and M14 audit fixes) are open, so edits to files they also edit were kept in other places: the ledger rows are amended in place, not appended, and the notes at the end of `UPSTREAM.md` were not edited. Whoever merges second gets, at worst, a trivial conflict in `BUILD_LOG.md`.
- A01-6: the empty inbox is also shown for a list that stays without a chat for a second, because the server's room count includes the bridge's hidden rooms. A second is a guess: long enough for a first page and a filter, short enough that a new user is not left with a blank screen. Pending requests keep the list, as the audit asked.
- A01-24, thread view: a thread opens in the same `MessagesView`, in a chat on the same network, so it keeps the blur, the tint and the "Sent on" line. The M11 brief listed the thread view's actions as out of scope, meaning not restyled; hiding the network there would make the same sheet differ between the chat and its thread. Say so if the brief meant the opposite: it is two conditions.
- A01-23: the name is cleaned in Stonechat's own function, because `cleanBridgeText` is internal to `features/networks`. Where `Whoami.networkName` is read, it is a separate change in a file pull request #21 edits.
- A01-25, not done: `10_row_actions` keeps `.*Muted.*` (the first run of the scoped text, `.*name.*Muted.*`, failed: the description is its own node); `03_home` still finds the favourite chat by name only (the grid and the list cannot be told apart without a selector Maestro is known to support); `05_invitee_auto_join` still treats a caught Requests row as optional, since the app accepts the invite by itself and the row can be gone before the flow looks; Element's own screenshot baselines are not run, because Stonechat's CI only renders previews.
- A01-17 not changed, see below.
- A01-2: `02_firstrun` is back to what it was, and still taps the picker's button when it finds the picker (it never does after the runner's restart, which makes that block dead code; it is left so that the flow and the open pull request that edits it do not conflict). `01_signin` holds the check, so every user who signs in (the rig user and the invited-only user) is checked.
- A01-10: the swipe state is made non-saveable by clearing `LocalSaveableStateRegistry` around `rememberSwipeToDismissBoxState`, because the state's saver is internal to Material.
- Previews of this change are not published: the `publish-previews` job runs only for branches named `m/NN-slug`, and this branch is not.

## Problems and open questions for the Director

1. A01-17: Element's strip "Offline" (`ConnectivityIndicatorContainer` in `LoggedInFlowNode`) and the inbox's "Waiting for network" card show together when the phone is offline. Keeping the strip means dropping `InboxBanner.OFFLINE` (Stonechat files only); keeping the card means editing `LoggedInFlowNode` to hide the strip on the inbox. The card was briefed in M8a, so nothing was removed. Which one?
2. `Whoami.networkName` is shown as the bridge sends it in the tree-derived badge (`ProvisioningMappers.kt`). The chat screen now cleans it; the inbox's chips and badges do not. Clean it at the source after pull request #21 merges?
3. The favourites grid is four fixed 76 dp cells and needs 320 dp. A narrower window (split screen) overflows. Wrap to two rows, or let the cells share the width?
4. Element's `MessagesViewTest` and the other Element tests of edited files that the audit named are run in CI only as far as the new step lists them. If one fails for a reason unrelated to this change, the step's filter is narrowed and the test is named under Problems below.

## For the next hand test

On a phone, in this order:

1. Sign out and in as a new account: the welcome screen says Stonechat, scrolls at the largest font size, and "Choose your networks" opens once.
2. Turn the phone offline and open the picker from the empty inbox after one visit: the tiles show with a line "Couldn't refresh your networks" and "Try again".
3. In the inbox, swipe a chat a short, quick way: does it mark read? (A01-10, the flick.)
4. Long press a favourite in the grid, switch Favourite off: the sheet keeps its title and items.
5. Search: type, then a string nothing matches. "No chats match" shows after a moment, not before. The keyboard's search key closes the keyboard.
6. Light theme: long press a message; the tint is light, not grey graphite.
7. Largest font size: the top pill, Requests row and chat title are not clipped.

## Handoff

1. Audit A01 is answered by this change; the table in Result says what each finding got. Nothing in it was run on a phone.
2. `InboxDataSource.updateFavouriteRooms` and `visibleRoomIds` share one `RoomOrigins.resolve` call: anything new that wants origins resolved must go through them, because each `resolve` call replaces the queue.
3. `EMPTY_INBOX_CONFIRM_MS` (1 s) decides when an account with nothing visible is empty.
4. `01_signin` now fails when the first-run picker does not open after a sign-in. If the app froze at start (the M4 ANR, which a slow emulator shows after a sign-in) the runner restarts it and runs `01b_first_run_picker`, which holds the same picker steps; keep the two in step. `02_firstrun` runs after a restart of the app, so it cannot see the picker: its picker block is dead code. If the picker is changed to show later or not at all, change `01_signin` and `01b_first_run_picker` with it.
5. `actionScrimColor(blurBehind)` is the one place for the sheet's tint; callers that do not blur their list leave `blurBehind` false.
6. Open questions 1 to 3 above are the owner's or the Director's.

## Follow-up (2026-12-15): the three open questions, answered by the owner

The owner answered the three questions of Problems 1 to 3. This follow-up (pull request #25, branch `claude/project-thread-fud5fa` started again from `stonechat` at `4a3fc6fc`, with M15 merged into it) does what the answers say. Status: done.

1. A01-17: the inbox's "Waiting for network" card stays, and Element's "Offline" strip is hidden on the inbox. `LoggedInFlowNode.View` tells `ConnectivityIndicatorContainer` the device is online while the inbox (`NavTarget.Home`) is the active target (Element file, three lines, in the ledger). The strip stays on every other screen of the signed-in app (a chat, Settings). The Requests screen and the Set up notifications screen are inside the inbox's own flow, so they lose the strip too and have no card: they show no offline sign. Not tested by a unit test (the node has none); not seen on a phone.
2. A01-19: the favourites cells share the width when four of 76 dp do not fit (`favouriteCellWidth`), and the avatar shrinks with its cell (`favouriteAvatarSize`), so the grid fits a window as narrow as the cells allow (a 240 dp window gives 56 dp cells and 44 dp avatars). A window wide enough for four cells is laid out as before. New preview `FavouritesGridNarrowPreview` (a 240 dp window, light and dark) and `FavouritesGridTest`.
3. A01-23: the network name is cleaned at the source, in `WhoamiDto.toWhoami()` (`ProvisioningMappers.kt`, a Stonechat file, so no ledger row), with the same `cleanBridgeText` the other bridge text uses (control and direction characters out, spaces trimmed, 32 characters at most). A name that is nothing but such characters becomes missing, and the screens use their own fallback. The chips, the badges, the networks list and the chat screen all read `Whoami.networkName`, so all of them get the clean name. Pull request #21 (M15) is merged, and its hunks in that file are elsewhere, so the change merged with no conflict. New test `whoami network name is cleaned of control and direction characters and capped` in `ProvisioningClientTest`.

How the follow-up was verified (CI of the last code commit of pull request #25, after M15 was merged into the branch):

- Build of the fdroid debug APK: passed.
- Unit tests, none failed in any module: networks 566 run, 7 skipped (the new name test among them); inbox 109 (with `FavouritesGridTest`); login 25; text composer 4; Element messages tests 135, 1 skipped by `TimelineViewTest`; and the other modules the workflow lists.
- Previews rendered for the networks and inbox modules, including `FavouritesGridNarrowPreview`: passed. They are not published from this branch.
- Networks code against the rig: passed.
- Emulator smoke test, all flows with the rig user and the invited-only user: passed.

Not verified: the hidden "Offline" strip (`LoggedInFlowNode` has no unit test, and the smoke flows keep the emulator online); the narrow favourites grid on a real narrow window (only the preview and the width tests); nothing was run on a phone.

For the next hand test, on a phone: turn on airplane mode with the inbox open and check that only the "Waiting for network" card shows and no "Offline" strip; open a chat while still offline and check that the strip shows there; split the screen to a narrow window and check that the favourites stay in one row. A network name with odd characters needs a bridge that sends one, so it is not part of a hand test.
