# AIRA CSS Changes Revision 18

This note records the AIRA Web changes made for release `0.1.18` in response to two InteropHub proposals in `docs/aira-web/aira-css-proposed-changes.md`:

- "Disabled state for `aira-search-option`", found on the universal person picker (topic Followers page, admin Topic Space members form).
- "Linked stat figure (`aira-stat`)", found on the Topic Reference section of the topic page (`EsTopicDetailServlet` / `TopicReferenceSection`).

## Completed

- **Disabled search option** (`04-global-shell.css`, next to the other `aira-search-option` states).
  - `.aira-search-option[aria-disabled="true"]`: secondary text color and a default cursor.
  - No hover, focus, or `aria-selected` background on a disabled option.
  - Its `aira-search-option__title` drops to weight 500 so it reads as unavailable next to choosable matches.
  - No new class. Applications set `aria-disabled="true"`, keep the option in the listbox so it is announced, and skip it in their keyboard and click handling.
- **Linked stat figure** (`13-topic-dashboard.css`, after `aira-meta-chip`).
  - `aira-stat` with `aira-stat__value` and `aira-stat__label`: value stacked over the label, centered, `min-width: 4.5rem`, subtle border, control radius, surface background.
  - Works on an `<a>` (the usual case) or a `<span>`. The rule includes `.aira-main a.aira-stat` so the figure text stays the body color and is not underlined, overriding the general `.aira-main a` link styling.
  - Hover and `:focus-visible` on a linked stat use `--aira-row-hover`. The global focus ring still applies.
  - The value uses tabular numerals so a row of counts lines up.
- Demo component page: a disabled "Already following" option in the search suggestions example, and a new "Linked stats" section card with four stats in an `aira-cluster`.
- `docs/components-guide.md`: the disabled option is documented under "Search Suggestions", and a new "Linked Stats" section. README component list mentions linked stat figures.
- Root and module versions are `0.1.18`. Published artifacts: `aira-web-components:0.1.18` and `aira-web-theme:0.1.18`.

## Design Decisions and Deviations

- **Disabled option also suppresses the `aria-selected` background.** The proposal listed hover and focus. A script that tracks the active option could still mark a disabled one selected, so that state is covered too.
- **`aira-stat` values match InteropHub's stand-in (`topic-reference-stat`)**, so swapping the class changes nothing visually. The proposal asked for the figure text to stay the body color; it does, including on hover.
- **No wrapper class for a stat row.** `aira-cluster` already wraps. Layout of the row within its section (for example right-aligned beside other content) stays with the application.

## InteropHub Migration Notes

- Upgrade `aira-web-components` and `aira-web-theme` to `0.1.18`, then refresh `reference/aira.css`, `components-guide.md`, and `adoption-guide.md`.
- Person picker: delete `css/person-picker.css` and stop adding it as a local stylesheet. `aria-disabled="true"` on the options is all the shared rule needs.
- Topic Reference section: change `topic-reference-stat`, `topic-reference-stat__value`, and `topic-reference-stat__label` to `aira-stat`, `aira-stat__value`, and `aira-stat__label`, and delete those three rules from `css/topic-reference.css`. The file's other rules (`topic-reference-stats` row alignment and the rule between guides) are page layout and stay local.
- Mark both proposals as available in this project.
