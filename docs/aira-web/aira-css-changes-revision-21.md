# AIRA CSS Changes Revision 21

This note records the AIRA Web changes made for release `0.1.21` in response to the InteropHub proposal "Compact action menu (`aira-menu`)" in `docs/aira-web/aira-css-proposed-changes.md`, found while adding one-click agenda approval (Dandelion action 799846).

## Completed

- **Action menu** (`14-menu.css`): `aira-menu`, with the class name and markup from the proposal. It is a native `popover` holding `aira-button` items and needs no script.
  - Opens below its button with right edges aligned. Flips up near the bottom of the screen, and to the other side near the left edge.
  - Items fill the menu's width and are left-aligned, whether buttons, links, or buttons in their own forms.
  - Never larger than the screen: long labels wrap and a very tall menu scrolls.
  - Items are at least `2.5rem` tall on touch screens.
  - Hidden in print.
- Demo: "Row action menu" on `/tables`.
- `docs/components-guide.md`: new "Action Menu" section. README and adoption guide updated, including the statements that AIRA Web has no menus.
- Root and module versions are `0.1.21`. Published artifacts: `aira-web-components:0.1.21` and `aira-web-theme:0.1.21`.

## Design Decisions and Deviations

- **Sideways flipping, size limits, text resets, and touch sizing** are additions to the proposed CSS. The text resets matter because a menu inside `aira-table__cell--actions` inherits right alignment and no wrapping.
- **Stronger item hover** (`--aira-row-hover`). The normal ghost hover is almost invisible on the white menu.
- **No `role="menu"`.** It promises arrow-key movement, which would need a script. Tab moves through the items.
- **Tabbing past the last item leaves the menu open.** This is how native popovers work. Escape still closes it.

## Checked

- **Chrome 159 (headless), demo page:** at 1440, 768, 390, and 320 pixels, opening down and up, including touch taps on phone sizes. Also near the left edge, with a long label, opening with Enter, Tab order, focus ring, Escape returning focus to the button, click outside, and print.
- **Without anchor positioning** (rules removed in Chrome, 1440 and 320 pixels): the menu opens centered on the screen.
- **Firefox 162 (headless):** at 1440, 390, and 320 pixels, opening down and up, Escape, and Tab order after opening with a click. Opening with Enter or Space could not be checked: the headless window had no focus, and a plain button ignored the keys too.
- **Not checked:** Safari, or a screen reader.

## Known Issue, Not Changed

In Chrome, a table wider than a phone screen can make the whole page wider when its last column heading is `aira-visually-hidden`, because the hidden text escapes `aira-table-wrap`. The "Topics under review" demo table does this at 390 pixels, and did before this release. On such a page a menu near the bottom of a phone screen can open below the visible area. Adding `position: relative` to the table wrappers fixed both in testing. It is left out because this release only adds the menu.

## Compatibility

Additive only. Existing pages render the same.

## InteropHub Migration Notes

- Upgrade `aira-web-components` and `aira-web-theme` to `0.1.21`, then refresh `reference/aira.css`, `components-guide.md`, and `adoption-guide.md`.
- In `EsAgendaServlet.itemStatusFormHtml`, change the class `agenda-status-menu` to `aira-menu`. The rest of the markup already matches, and the menu ids can stay.
- Delete the `.agenda-status-menu` rules from `agenda.css`, including the `@supports` block.
- If `agenda-status.js` updates a row without replacing the menu, it must close the menu with `hidePopover()`.
- Check the agenda on a phone-width screen for the known issue above.
- Mark the proposal as available in this project.
