# F03 Adjustable favourites area

Status: in progress
Date: 2026-12-23
Branch and pull request: `claude/project-thread-yk0ixs`
Upstream base: `v26.11.1` (unchanged)

## Result

The owner found that the favourites area used little of the screen and asked for it to be dynamic or adjustable. Both are done:

- The grid sizes itself. Favourites that fit in one row share its whole width, with avatars up to 96 dp (before: always 60 dp in the left-hand slots). With more, rows hold three or four, whichever fills them better.
- Settings > Appearance has a Favourites section: Size (Automatic, Small, Medium, Large) and Number shown (up to 4, 8, 12 or 16; before: always 8).

## Changes

- `features/appearance/api`: `FavouritesSettings`, `FavouritesDisplay`, `FavouritesSize`.
- `features/appearance/impl`: `FavouritesSettingsStore` (DataStore `stonechat_favourites`), the section on the Appearance screen.
- `features/appearance/test`: `FakeFavouritesSettings`.
- `features/inbox/impl`: `favouritesLayout` in `FavouritesGrid.kt`, the list holds up to 16 and the presenter cuts it to the chosen number.
- Element files edited: none.

## Decisions

- **Automatic is the default**, so the change shows without opening Settings. Eight stays the default number.
- **A single row is spread over the width**, in every size. With several rows the columns are kept, as before, so a chat stays in its column.
- **The settings are on the Appearance screen.** The mockup has no favourites section.
- **Automatic follows the favourites on screen**, so choosing a chip that leaves fewer favourites can draw them bigger.
- **A wide window gets more to a row**, so the grid does not grow very tall in landscape or on a tablet.
- The settings are the device's, like the theme, and stay after a sign-out.

## How it was verified

See the pull request.

## For the next hand test

1. Open the inbox: the favourites should be clearly bigger than before.
2. Settings > Appearance > Favourites: try each Size and go back to the inbox.
3. Set Number shown to 12 or 16 with more than eight favourites: the extra ones appear.

## Handoff

1. The grid's sizes are in `favouritesLayout` (`FavouritesGrid.kt`), with `FavouritesGridTest`.
2. The inbox reads the settings through `FavouritesSettings` (`features/appearance/api`).
