# AIRA CSS Changes Revision 20

This note records the AIRA Web changes made for release `0.1.20` in response to the InteropHub proposal "Grouped card map (`aira-map`)" in `docs/aira-web/aira-css-proposed-changes.md`, found while redesigning the Topic Spaces list on the home page (Dandelion action 799778).

## Completed

- **Grouped card map** (`13-card-map.css`), with the class names from the proposal.
  - `aira-map`, `aira-map__region` (`--1` to `--6` for color, neutral gray without a modifier), `aira-map__title`, `aira-map__cards`.
  - `aira-map-card`, with `__title`, `__lock`, `__description` (clamped to two lines), and `__popover` (full description).
  - `--aira-map-span` on a region is its number of cards and sets its share of the row.
  - `aira-map__cards` also works without a region or an `aira-map` around it.
  - At `36rem` and below, regions stack full width and cards drop their minimum height.
  - Print shows full descriptions and no popovers.
- **Popover script** `/aira/js/aira-map.js`, shipped in the theme JAR. This is the first script in AIRA Web.
  - Keeps the popover inside the map and the window at every width, and opens it upward when it doesn't fit below.
  - Escape closes the popover without moving focus. It opens again when the pointer or focus comes back.
  - Only one popover is open at a time, even when one card has focus and another is under the pointer.
  - No popover on a touch tap; the tap opens the link.
  - No popover when the whole description already fits in the card.
  - Listens on the document, so it needs no setup call and works for cards added later.
- **Loading the script** (`aira-web-components`): `AiraPage.Builder.addSharedScript(String)` and `AiraDefaults.MAP_SCRIPT_PATH`. It renders `<script src="…/aira/js/aira-map.js?v={AIRA Web version}" defer>` in the head. No page loads a script unless it asks for one.
- Tests: script tag versioned, deferred, and loaded once; no script by default. The theme build fails if the script is missing from the JAR.
- Demo: "Grouped card map" on `/components`, with six regions, private cards, long descriptions, and a set of cards without regions.
- `docs/components-guide.md`: new "Grouped Card Map" section. README and adoption guide updated, including the statements that AIRA Web ships no JavaScript.
- Root and module versions are `0.1.20`. Published artifacts: `aira-web-components:0.1.20` and `aira-web-theme:0.1.20`.

## Design Decisions and Deviations

- **A script was needed.** CSS alone can't close a popover on Escape.
- **Without the script** the popover still opens on hover and focus, but only as wide as its card, so it can't run off the page.
- **A 0.15 second wait on hover**, so moving the pointer across the map doesn't flash every description. Keyboard focus shows it at once.
- **`aria-labelledby` and `aria-describedby` on the card.** The proposal's markup made the whole description part of the link's name. With these, a screen reader announces the name (and "Private") as the link and the description after it.
- **Touch** is handled by `@media (hover: hover)` and by the script, which covers touch taps on laptops that also have a mouse.

## Checked

In headless Chrome on the demo page, at 1440, 1024, 768, 390, and 320 pixels: every popover stays on the page, only one is open at a time, and nothing runs outside the map. Also checked: moving the pointer onto the popover (below and above the card), Escape with hover and with focus, keyboard tabbing, touch taps, and the page without the script. Region titles have at least 5.4:1 contrast. Not checked in Firefox or Safari, or with a screen reader.

## Compatibility

Additive only. Existing pages render the same.

## InteropHub Migration Notes

- Upgrade `aira-web-components` and `aira-web-theme` to `0.1.20`, then refresh `reference/aira.css`, `components-guide.md`, and `adoption-guide.md`.
- On `/welcome`, add `.addSharedScript(AiraDefaults.MAP_SCRIPT_PATH)` to the page builder.
- Follow the markup in the guide's "Grouped Card Map" section. Give each card unique ids for its title and description, set `--aira-map-span` to the number of cards, and leave the color modifier off "Other".
- Signed-out list: use `aira-map__cards` alone.
- Don't put the map in `aira-card`, which hides overflow and would cut off popovers. `aira-section-card` and `aira-panel` are fine.
- There is no local CSS to remove. Mark the proposal as available in this project.
