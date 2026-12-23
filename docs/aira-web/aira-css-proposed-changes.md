# AIRA Web CSS Proposed Changes

Start at [`README.md`](README.md) for how this file fits into the InteropHub ↔ aira-web workflow. This log records reusable AIRA Web styling gaps discovered while adopting `aira.css` in InteropHub. See `docs/aira-web/Migrating Servlets to AIRA CSS.md` section 14 for the detailed decision process.

Entries below the revision history are the **active queue** — proposals not yet implemented upstream. Once a proposal is resolved, its status changes to `Available in this project` with a resolution note (entries are not deleted, so the full reasoning stays visible here); the revision-history table below is the index across releases.

## Revision history

| Version | Date | Revision notes | Proposals addressed |
|---|---|---|---|
| 0.1.5 | 2026-07-31 | [`aira-css-changes-revision-5.md`](aira-css-changes-revision-5.md) | Matrix/board grid table component (`aira-matrix-table`, `aira-entity-card`) |
| 0.1.6 | 2026-07-31 | [`aira-css-changes-revision-6.md`](aira-css-changes-revision-6.md) | Stronger `aira-matrix-table` grid lines; reliable left alignment for `aira-matrix-table__header-inner` |
| 0.1.7 | 2026-08-04 | [`aira-css-changes-revision-7.md`](aira-css-changes-revision-7.md) | Native dialog component (`aira-dialog`) — requested in [`aira-css-request-7.md`](aira-css-request-7.md) |
| 0.1.8 | 2026-08-06 | [`aira-css-changes-revision-8.md`](aira-css-changes-revision-8.md) | Semantic accent-border modifiers for `aira-table-panel` — requested in [`aira-css-request-8.md`](aira-css-request-8.md) |
| 0.1.9 | 2026-08-06 | [`aira-css-changes-revision-9.md`](aira-css-changes-revision-9.md) | Search suggestion / combobox popover component — requested in [`aira-css-request-9.md`](aira-css-request-9.md) |
| 0.1.10 | 2026-08-11 | [`aira-css-changes-revision-10.md`](aira-css-changes-revision-10.md) | Bounded/scrollable `aira-matrix-table-wrap` so sticky headers actually stick; `aira-matrix-table__label` wraps instead of truncating |
| 0.1.11 | 2026-09-15 | [`aira-css-changes-revision-11.md`](aira-css-changes-revision-11.md) | Optional badge count on `AiraActionItem`/`addGlobalAction` — requested in [`aira-css-request-11.md`](aira-css-request-11.md) |
| 0.1.12 | 2026-09-15 | [`aira-css-changes-revision-12.md`](aira-css-changes-revision-12.md) | Fixed `.aira-badge-count` invisible white-on-white text on `primary`/`danger`/`success` button variants |
| 0.1.13 | 2026-10-24 | [`aira-css-changes-revision-13.md`](aira-css-changes-revision-13.md) | Natural-width direct-child buttons in `aira-form`/`aira-stack`; `aira-form--inline`, `aira-field--grow`, `aira-form--narrow`; Forms section in the guide — requested in [`aira-css-request-13.md`](aira-css-request-13.md) |
| 0.1.14 | 2026-10-30 | [`aira-css-changes-revision-14.md`](aira-css-changes-revision-14.md) | `aira-table--compact`; dialog popover contract (`aira-dialog--popover-visible` + `aira-dialog-search`); body row headers styled as data cells — requested in [`aira-css-request-14.md`](aira-css-request-14.md) |
| 0.1.15 | 2026-11-12 | [`aira-css-changes-revision-15.md`](aira-css-changes-revision-15.md) | Page notice that hides itself (`aira-toast-region`, `aira-toast`); global `[hidden]` rule so the attribute wins over component `display` — requested in [`aira-css-request-15.md`](aira-css-request-15.md) |
| 0.1.16 | 2026-11-12 | [`aira-css-changes-revision-16.md`](aira-css-changes-revision-16.md) | `AiraPage` versions stylesheet URLs (`aira.css?v={AIRA Web version}`, local stylesheets `?v={applicationVersion}`) so browsers don't keep a stale cached copy after an upgrade |
| 0.1.17 | 2026-11-17 | [`aira-css-changes-revision-17.md`](aira-css-changes-revision-17.md) | Preformatted code / JSON block (`aira-code-block`, `aira-code-block--wrap`) |
| 0.1.18 | 2026-12-01 | [`aira-css-changes-revision-18.md`](aira-css-changes-revision-18.md) | Disabled state for `aira-search-option` (`aria-disabled="true"`); linked stat figure (`aira-stat`) |
| 0.1.19 | 2026-12-03 | [`aira-css-changes-revision-19.md`](aira-css-changes-revision-19.md) | Optional link on the context header title (`AiraContextConfig.titleHref`, `aira-context-title__link`) |
| 0.1.20 | 2026-12-22 | [`aira-css-changes-revision-20.md`](aira-css-changes-revision-20.md) | Grouped card map (`aira-map`) with a popover script (`/aira/js/aira-map.js`, `AiraPage.Builder.addSharedScript`) |
| 0.1.21 | 2026-12-23 | [`aira-css-changes-revision-21.md`](aira-css-changes-revision-21.md) | Compact action menu (`aira-menu`) |
| 0.1.22 | 2026-12-23 | [`aira-css-changes-revision-22.md`](aira-css-changes-revision-22.md) | Panel that folds to a summary line (`aira-fold`) |

---

## Proposal: Panel that folds to a summary line (`aira-fold`)

**Status:** Available in this project
**Found during:** Folding the top of the meeting agenda page (Dandelion action 799850).
**Date:** 2026-12-23

### Problem

A page often has a section that is needed now and then but takes a lot of room. The native `<details>` element folds it, but AIRA Web has no style for one: there is no panel version, and no summary that holds several facts, a badge and a link on one wrapping line.

### Current local workaround

`.agenda-fold` and `.agenda-fold__summary` in `agenda.css`, marked temporary. Its markup comes from `EsAgendaServlet`. Remembering whether it is open (`agenda-fold.js`) stays local.

### Proposed shared interface

```html
<details class="aira-panel aira-fold">
  <summary class="aira-fold__summary">
    <strong>Tuesday, 5 January 2027</strong>
    <span>11:00 AM - 12:00 PM EST</span>
    <span class="aira-badge aira-badge--success">Finalized</span>
    <a class="aira-button aira-button--primary aira-button--small" href="...">Join Online</a>
  </summary>
  <section>...</section>
  <section>...</section>
</details>
```

### Proposed CSS

The `.agenda-fold` rules in `agenda.css`: a wrapping flex summary, an arrow that turns when open, and a rule above each section inside.

### Why this belongs upstream

Any AIRA application with a long page can use it. The planning tools below the agenda are the next use in InteropHub.

### Compatibility

New classes only.

### Resolution

Shipped in aira-web 0.1.22 ([`aira-css-changes-revision-22.md`](aira-css-changes-revision-22.md)) with the proposed class names and markup. Wrapped lines start beside the arrow, and the summary is taller on touch screens. InteropHub uses it for the meeting details on the agenda page, and the local `.agenda-fold` style is gone.

---

## Proposal: Compact action menu (`aira-menu`)

**Status:** Available in this project
**Found during:** One-click agenda approval on the meeting agenda page (Dandelion action 799846).
**Date:** 2026-12-23

### Problem

A table row often has one main action and several rarer ones. Showing them all as buttons makes tall rows. There is no shared menu: `aira-search-popover` is positioned under a search field, and an absolutely positioned panel inside `aira-table-wrap` is clipped by its `overflow-x: auto`.

### Current local workaround

`.agenda-status-menu` in `agenda.css`, marked temporary. Its markup comes from `EsAgendaServlet.itemStatusFormHtml`.

### Proposed shared interface

```html
<button class="aira-button aira-button--tertiary aira-button--small" type="button"
    popovertarget="menu-1" aria-label="Change status of Welcome">&#8943;</button>
<div class="aira-menu" id="menu-1" popover>
  <button class="aira-button aira-button--ghost aira-button--small" type="submit">Postponed</button>
</div>
```

The native `popover` attribute puts the menu above the page, so nothing clips it, and gives Escape, click-outside and focus return with no script.

### Proposed CSS

```css
.aira-menu {
  padding: 0.25rem;
  border: 1px solid var(--aira-border);
  border-radius: var(--aira-radius-control);
  background: var(--aira-surface-elevated);
  box-shadow: var(--aira-shadow-elevated);
}
.aira-menu:popover-open { display: flex; flex-direction: column; }
.aira-menu .aira-button { justify-content: flex-start; }
@supports (position-area: bottom) {
  .aira-menu {
    inset: auto;
    margin: 0.25rem 0;
    position-area: bottom span-left;
    position-try-fallbacks: flip-block;
  }
}
```

### Why this belongs upstream

Any AIRA application with row actions can use it.

### Compatibility

New class only. A browser without CSS anchor positioning shows the menu centered on the screen, where it still works.

### Resolution

Shipped in aira-web 0.1.21 ([`aira-css-changes-revision-21.md`](aira-css-changes-revision-21.md)) with the proposed class name and markup, plus sideways flipping, size limits, touch-size items and print hiding. InteropHub uses it for item status changes on the meeting agenda, and the local `.agenda-status-menu` style is gone.

---

## Proposal: Grouped card map (`aira-map`)

**Status:** Available in this project
**Found during:** Topic Spaces list on the InteropHub home page (Dandelion action 799778). Nathan approved the look from a mock-up on 2026-12-22.
**Date:** 2026-12-22

### Problem

The InteropHub home page lists up to 15 Topic Spaces in 5 or 6 groups. As headings with full-width names and paragraphs it takes about two screens, has too much text, and shows nothing about how the spaces fit together. We want a compact visual map: each group is a colored region sized by how many items it holds, small groups sit side by side, and each item is a card with a name and two lines of description. The full description appears on hover or keyboard focus.

`aira-resource-grid` / `aira-resource-link` give plain cards, but there is no region that groups cards, no region color, no line clamp, and no hover description.

### Current local workaround

None. InteropHub waits for this. `WelcomeServlet` then uses it for the signed-in list (regions) and the signed-out list (cards only, when everything is in one group).

### Proposed shared interface

```html
<div class="aira-map">
  <section class="aira-map__region aira-map__region--2" style="--aira-map-span: 3" aria-labelledby="map-g3">
    <h3 class="aira-map__title" id="map-g3">Growing AIRA</h3>
    <div class="aira-map__cards">
      <a class="aira-map-card" href="...">
        <span class="aira-map-card__title">Funding Proposals
          <svg class="aira-map-card__lock" aria-hidden="true">...</svg>
          <span class="aira-visually-hidden">Private</span></span>
        <span class="aira-map-card__description">Full description, clamped to two lines</span>
        <span class="aira-map-card__popover" aria-hidden="true">Full description</span>
      </a>
    </div>
  </section>
</div>
```

- `--aira-map-span`: number of cards in the region; sets its share of the row.
- `aira-map__region--1` to `--6`: region colors. No modifier means neutral gray (used for "Other").
- `aira-map__cards` also works without a region, for a plain set of cards.
- Class names are a suggestion; aira-web may choose better ones.

### Proposed `aira.css` changes

Taken from the approved mock-up, with darker green and amber so the small titles have enough contrast:

```css
.aira-map { display: flex; flex-wrap: wrap; gap: var(--aira-section-gap); }
.aira-map__region {
  --aira-map-color: var(--aira-text-muted);
  flex: var(--aira-map-span, 1) 1 calc(var(--aira-map-span, 1) * 10.2rem);
  min-width: min(100%, 10.5rem);
  padding: 0.625rem;
  border: 1px solid var(--aira-border-subtle);
  border-top: 4px solid var(--aira-map-color);
  border-radius: var(--aira-radius-panel);
  background: var(--aira-surface-muted);
}
.aira-map__region--1 { --aira-map-color: #1f4e5f; }
.aira-map__region--2 { --aira-map-color: var(--aira-green-accessible); }
.aira-map__region--3 { --aira-map-color: #8f5212; }
.aira-map__region--4 { --aira-map-color: var(--aira-info); }
.aira-map__region--5 { --aira-map-color: #7a4a8c; }
.aira-map__region--6 { --aira-map-color: #8a3b52; }
.aira-map__title { margin: 0 0 var(--aira-space-2); color: var(--aira-map-color); font-size: 0.8125rem; font-weight: 700; }
.aira-map__cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(9rem, 100%), 1fr)); gap: var(--aira-space-2); }
.aira-map-card,
.aira-main a.aira-map-card {
  position: relative;
  display: block;
  min-height: 6.4rem;
  padding: 0.625rem;
  border: 1px solid var(--aira-border-subtle);
  border-radius: var(--aira-radius-panel);
  background: var(--aira-surface);
  color: var(--aira-text);
  text-decoration: none;
}
.aira-map-card:hover,
.aira-map-card:focus-visible { border-color: var(--aira-map-color, var(--aira-border-strong)); box-shadow: var(--aira-shadow-card); }
.aira-map-card__title { display: block; font-size: 0.9rem; font-weight: 700; line-height: 1.25; }
.aira-map-card__lock { width: 0.75em; height: 0.75em; color: var(--aira-text-muted); }
.aira-map-card__description {
  display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 2; line-clamp: 2;
  overflow: hidden; margin-top: var(--aira-space-1);
  color: var(--aira-text-secondary); font-size: 0.75rem; line-height: 1.35;
}
.aira-map-card__popover {
  display: none; position: absolute; z-index: var(--aira-z-overlay); top: 100%; left: -1px; width: 20rem;
  padding: 0.625rem; border: 1px solid var(--aira-map-color, var(--aira-border-strong));
  border-radius: var(--aira-radius-panel); background: var(--aira-surface);
  box-shadow: var(--aira-shadow-elevated); font-size: 0.8125rem; line-height: 1.4;
}
.aira-map-card:hover .aira-map-card__popover,
.aira-map-card:focus-visible .aira-map-card__popover { display: block; }
```

What the mock-up does not solve, and the shared version should:

- **Right edge.** A 20rem popover on the last card in a row runs past the map. It must stay inside the page at every width.
- **Hover content rules (WCAG 1.4.13).** The pointer can move onto the popover without it closing, and Escape closes it without moving focus. If that needs a small script, ship it with the component.
- **Touch.** With no hover (`@media (hover: none)`), a tap opens the link and no popover appears.
- **Phone widths.** Regions stack full width.
- **Long text.** The longest description today is about 450 characters.

### Why this belongs in `aira.css`

A home page that shows grouped destinations (spaces, projects, applications, tools) is common to AIRA applications.

### Compatibility and migration impact

Additive only.

### Resolution

Shipped in aira-web 0.1.20 ([`aira-css-changes-revision-20.md`](aira-css-changes-revision-20.md)) with the proposed class names, plus a small script that keeps the popover on the page and closes it on Escape. InteropHub uses it for the Topic Spaces on `/welcome` (`TopicSpaceMapRenderer`).

---

## Proposal: Optional link on the context header title

**Status:** Available in this project
**Found during:** Topic Space navigation improvements (Dandelion action 798733).
**Date:** 2026-12-03

### Problem

On every Topic Space page, the context header's dark-blue title (`aira-context-title`) shows the Topic Space name, but it is plain text. Users expect a click on it to take them back to that space's home, the way a page's site or section name usually does. `AiraContextConfig` takes only `title` and `navigationItems`, and `AiraPage.writeContextHeader` always renders the title as `<p class="aira-context-title">`, so an application cannot make it a link.

### Current local workaround

None. InteropHub waits for this. Once it ships, `InteropAiraPageFactory.topicsMeetingsContext` passes `/spaces/{space-code}/topics` as the title link, and all 21 Topic Space pages pick it up.

### Proposed shared interface

- `AiraContextConfig(String title, String titleHref, List<AiraNavigationItem> navigationItems)`, keeping the existing two-argument constructor (`titleHref` null).
- A matching `AiraPage.Builder.context(String title, String titleHref, List<AiraNavigationItem>)` overload.
- When `titleHref` is non-null, render `<p class="aira-context-title"><a class="aira-context-title__link" href="{resolvePath(titleHref)}">{title}</a></p>`; otherwise render as today.

### Proposed `aira.css` changes

```css
.aira-context-title__link {
  color: inherit;
  text-decoration: none;
}
.aira-context-title__link:hover,
.aira-context-title__link:focus-visible {
  text-decoration: underline;
}
```

The title must look the same as now, with the link shown only by hover and focus underline, and it must keep the existing focus ring.

### Why this belongs in `aira.css`

The context header belongs to the shared shell. Any AIRA application with a contextual area (a project, a jurisdiction, a space) wants its title to lead back to that area's home.

### Compatibility and migration impact

Additive only. Existing callers keep the two-argument form and render exactly as before.

### Resolution

Shipped in aira-web 0.1.19 ([`aira-css-changes-revision-19.md`](aira-css-changes-revision-19.md)) as proposed; a blank `titleHref` also falls back to plain text. `InteropAiraPageFactory.topicsMeetingsContext` now links the title to `/spaces/{space-code}/topics` whenever a space code is known.

---

## Proposal: Disabled state for `aira-search-option`

**Status:** Available in this project
**Found during:** Universal person picker (`docs/tasks/universal-person-picker.md`), first used on the topic Followers page and the admin Topic Space members form.
**Date:** 2026-11-30

### Problem

A search popover sometimes needs to show a match that cannot be chosen: a person who already follows the topic, or who is blocked by a private-space rule. Hiding them makes the user wonder whether the search missed them. `aira.css` styles `aira-search-option` hover, focus, and `aria-selected`, but has no disabled look, so a disabled option is indistinguishable from a choosable one and still shows the hover background and pointer cursor.

### Current local workaround

`src/main/webapp/css/person-picker.css`, a single marked temporary rule on `.aira-search-option[aria-disabled="true"]`, loaded only by pages that render the person picker. Delete the file and its two `addLocalStylesheet` calls when this ships.

### Proposed shared interface

Applications set `aria-disabled="true"` on an `aira-search-option` (they keep it in the listbox so it is announced, and their script skips it for keyboard selection). No new class.

### Proposed `aira.css` changes

```css
.aira-search-option[aria-disabled="true"] {
  color: var(--aira-text-secondary);
  cursor: default;
}

.aira-search-option[aria-disabled="true"]:hover,
.aira-search-option[aria-disabled="true"]:focus {
  background: transparent;
}

.aira-search-option[aria-disabled="true"] .aira-search-option__title {
  font-weight: 500;
}
```

### Why this belongs in `aira.css`

Any AIRA application with a type-ahead that shows "already added" or "not available" matches needs the same state, and it belongs with the rest of the search-option states.

### Compatibility and migration impact

Additive. Options without `aria-disabled` are unchanged.

### Resolution

Shipped in aira-web 0.1.18 ([`aira-css-changes-revision-18.md`](aira-css-changes-revision-18.md)) as proposed, plus no background on a disabled option that is also `aria-selected`. InteropHub deleted `css/person-picker.css` and its two local-stylesheet hooks (`EsTopicManageServlet`, `AdminEsTopicSpaceServlet`).

---

## Proposal: Preformatted code / JSON block (`aira-code-block`)

**Status:** Available in this project
**Found during:** Guide status detail view on `/admin/es/guides?view=status&guide=…` (`GuideStatusRenderer`), which shows a guide's raw build manifest as pretty-printed JSON.
**Date:** 2026-11-17

### Problem

`aira.css` has no style for `<pre>` or a block of code. A long JSON document either overflows the right-rail layout horizontally or, with no max height, pushes everything below it far down the page.

### Current local workaround

An inline `style="white-space: pre-wrap; overflow-wrap: anywhere; max-height: 40rem; overflow: auto;"` on the one `<pre id="guide-build-manifest-raw">` in `GuideStatusRenderer.renderDetail`. No local stylesheet. Remove the inline style when `aira-code-block` ships.

### Proposed shared interface

`<pre class="aira-code-block">…</pre>`: monospace, the subtle surface and border used by `aira-table-panel`, panel padding, `overflow: auto`, and a bounded height (`max-height` around 40rem). An optional `aira-code-block--wrap` modifier sets `white-space: pre-wrap; overflow-wrap: anywhere` for content where wrapping reads better than horizontal scrolling.

### Why this belongs in `aira.css` / `aira-web-components`

Any AIRA application that shows a raw payload (HL7 messages, JSON, API responses, logs) needs the same block.

### Compatibility and migration impact

Additive. InteropHub swaps the inline style for the class.

### Resolution

Shipped in 0.1.17 as `aira-code-block` with the `aira-code-block--wrap` modifier. It uses `contain: inline-size` so a long line never widens its container, and removes the height limit when printing. The raw manifest block in `GuideStatusRenderer.renderDetail` now uses `class="aira-code-block aira-code-block--wrap"` with `tabindex="0"` and an `aria-label`, and the inline style is gone.

---

## Proposal: Page notice that hides itself (`aira-toast`)

**Status:** Available in this project
**Found during:** "Send info / question" dialog on the topic page (`EsTopicDetailServlet`). A contractor reported no visible confirmation after sending. The dialog now shows an `aira-alert--success` result, and closing it leaves a short page notice that hides itself after 45 seconds.
**Date:** 2026-11-12

### Problem

`aira-alert` is an in-flow block. There is no shared way to float a brief, dismissible notice over the page (bottom corner, above content, below modal dialogs) after an action finishes and its dialog has closed.

### Current local workaround

`src/main/webapp/css/hub-toast.css`, loaded by `EsTopicDetailServlet`. The class is `hub-toast`, composed with `aira-alert aira-alert--success`. Delete it when `aira-toast` ships.

### Proposed shared interface

See `aira-css-request-15.md`, change 1.

### Why this belongs in `aira.css` / `aira-web-components`

Any AIRA application that saves something from a dialog or inline action wants the same "done" notice.

### Compatibility and migration impact

Additive. InteropHub swaps `hub-toast` for `aira-toast` and deletes `css/hub-toast.css`.

### Resolution

Shipped in 0.1.15 as `aira-toast-region` + `aira-toast` (`--info`/`--success`/`--warning`/`--error`, `__message`, `__dismiss`). It uses `--aira-shadow-elevated` instead of the dialog shadow. The topic page now uses it, and `css/hub-toast.css` has been deleted.

---

## Proposal: Make the `hidden` attribute win over `aira-*` display rules

**Status:** Available in this project
**Found during:** The same dialog. `<div class="aira-form-actions" hidden>` stays visible because `.aira-form-actions { display: flex }` overrides the browser's `[hidden]` style.
**Date:** 2026-11-12

### Problem

Several components (`aira-stack`, `aira-cluster`, `aira-form-actions`, …) set `display`. Only `aira-search-popover[hidden]` restores hiding. Applications toggling `hidden` on these get a silent no-op.

### Current local workaround

Plain wrapper `<div hidden>` elements around the `aira-*` blocks in the topic page dialog. No local CSS.

### Proposed shared interface

See `aira-css-request-15.md`, change 2.

### Resolution

Shipped in 0.1.15 as a global `[hidden]:not([hidden="until-found" i]) { display: none !important; }` rule. The topic page dialog's wrapper divs were removed; `hidden` now sits directly on the `aira-*` blocks.

---

## Proposal: Linked stat figure (`aira-stat`)

**Status:** Available in this project
**Found during:** Topic Reference section on the topic page (`EsTopicDetailServlet`).
**Date:** 2026-11-10

### Problem

The section needs a row of four small figures: a number with a short label under it, and the whole figure is a link (Open, Disposed, Closed, Flags). `aira-meta-chip` is a side-by-side label and value, not a stacked figure. `aira-figure` is an image with a caption. `aira-chip` is a pill, not a count.

### Current local workaround

`css/topic-reference.css`, loaded by `EsTopicDetailServlet` next to `agenda.css`. The class is `topic-reference-stat` (with `__value` and `__label`). It is a temporary stand-in and should be deleted when `aira-stat` is available.

### Proposed shared interface

```html
<a class="aira-stat" href="...">
  <span class="aira-stat__value">3</span>
  <span class="aira-stat__label">Open</span>
</a>
```

A compact inline figure: value above the label, bordered, link-colored only through the existing link treatment (the figure text stays the body color). A row of them sits in `aira-cluster` and wraps on a narrow screen.

### Why this belongs in `aira.css` / `aira-web-components`

Any AIRA page that summarizes a queue (open items, flags, overdue tasks) wants the same linked count. It is not specific to Topic Reference.

### Compatibility and migration impact

Additive. Once it ships, the topic page switches `topic-reference-stat` to `aira-stat` and drops `css/topic-reference.css`.

### Resolution

Shipped in aira-web 0.1.18 ([`aira-css-changes-revision-18.md`](aira-css-changes-revision-18.md)) with `aira-stat`, `aira-stat__value`, and `aira-stat__label`, matching the local stand-in's look. `TopicReferenceSection` now uses the shared classes. `css/topic-reference.css` stays, but holds only the section's layout rules (`topic-reference-stats` alignment and the rule between guides).

---

## Proposal: Body row headers styled as data cells

**Status:** Available in this project
**Found during:** Nathan's review of the Small Group page (`/es/initiatives/{code}/small-groups/{id}`). The first column looked like a header column.
**Date:** 2026-10-30

### Problem

`.aira-table th` gives every `th`, including `<th scope="row">` in `tbody`, the column-header look (muted background, 2px strong border). The components guide's own table example uses body row headers, so any page that follows it gets a grey header column.

### Current local workaround

None. Six InteropHub renderers use body row headers.

### Proposed shared interface

`.aira-table tbody th` styled like `td`, keeping the semantics and `aira-table__cell--primary` bold. See the request.

### Why this belongs in `aira.css` / `aira-web-components`

It's the shared table's default, and the shared guide recommends the markup.

### Compatibility and migration impact

Existing pages with body row headers lose the grey background. That's intended, but spot-check them.


### Resolution

Implemented upstream in `0.1.14` as requested: `.aira-table tbody th` now looks like a data cell, and the brand/sticky header variants target only `thead th`. No InteropHub workaround to remove. InteropHub now consumes `0.1.14` (`pom.xml`).

---

## Proposal: Compact table rows for spreadsheet-style lists

**Status:** Available in this project
**Found during:** Initiative checklist (`/es/initiatives/{code}/checklist`). Thirty-one items with the standard table cell padding and 2.25rem selects made each row about 200px tall.
**Date:** 2026-10-26

### Problem

`.aira-table` cells use `0.5rem 0.75rem` padding, and `.aira-input` / `.aira-select` have a `2.25rem` minimum height. A row that is only a line of text, a checkbox, and a select cannot sit near 40px, so a working checklist becomes a long form instead of a sheet.

### Current local workaround

`initiative-checklist.css` tightens cell padding and the select/input minimum height inside `.initiative-checklist` only. That file is also the home for the drag-target outline and the in-place title editor. Remove the padding and control-height rules when the shared modifier exists.

### Proposed shared interface

`.aira-table--compact` (and the same modifier on cells inside it): cell padding about `0.15rem 0.45rem`, `vertical-align: middle`, and `.aira-input` / `.aira-select` at about `1.5rem` tall with a narrower font. A short note in the Tables section of the components guide.

### Why this belongs in `aira.css` / `aira-web-components`

Any roster, queue, or checklist that should read as a sheet will hit the same row height. The density is a property of the table, not of InteropHub's checklist.

### Compatibility and migration impact

A new modifier has no effect until a page adds it. Existing tables stay as they are.


### Resolution

Implemented upstream in `0.1.14` as `aira-table--compact`. Controls use the existing `--aira-control-height-small` (1.875rem) rather than a new smaller token. Delete the two local padding/control-height rules in `initiative-checklist.css` once the checklist table adopts the modifier.

---

## Proposal: Let a search popover escape a modal dialog

**Status:** Available in this project
**Found during:** Initiatives organization type-ahead inside an `aira-dialog` (`/es/initiatives/{code}/organizations`).
**Date:** 2026-10-24

### Problem

`aira-search-popover` is `position: absolute` under its field. A native modal `<dialog>` uses `overflow: auto`, so the suggestion list is clipped at the dialog's edge instead of drawing over the fields below it. The popover cannot be moved outside the dialog either: the dialog is in the top layer, and page content behind it is covered by the backdrop.

### Current local workaround

`initiative-org.css` only positions the field (`position: relative`) and raises it while the menu is open. `initiative-org-typeahead.js` sets `overflow: visible` on the enclosing dialog for that moment, then clears it. That is an InteropHub behavior hook for this type-ahead, not a shared layout component.

### Proposed shared interface

A modifier such as `.aira-dialog:has(.aira-search-popover)` with `overflow: visible`, or a documented way for `.aira-search-popover` to paint outside a dialog without each application toggling overflow. A short note in the Dialogs section of the components guide would be enough if the CSS change is the `:has()` rule.

### Why this belongs in `aira.css` / `aira-web-components`

Any management dialog with a type-ahead will hit the same clip. The search popover and the dialog are both shared components.

### Compatibility and migration impact

`overflow: visible` on every dialog would let long dialog content spill instead of scroll, so the rule should apply only when a search popover is present. Existing dialogs without a popover stay scrollable.


### Resolution

Implemented upstream in `0.1.14` as an explicit contract rather than `:has()`: add `aira-dialog--popover-visible` to the dialog and wrap the field + popover in `aira-dialog-search`. Only for bounded dialogs. Delete the overflow toggling in `initiative-org-typeahead.js` and the positioning rules in `initiative-org.css` once adopted.

---

## Proposal: Compact management forms (natural-width buttons, inline form, narrow form)

**Status:** Available in this project
**Found during:** Review of the first Initiatives pages (`/es/initiatives/{code}/organizations`, `/people`, `/settings`). Every button and field spanned the full panel width, which made roster management slow and hard to read.
**Date:** 2026-10-24

### Problem

- A button placed directly in `.aira-form` (a grid) stretches to the full width.
- There's no one-line form for filter bars or for "status + note + Save" actions.
- There's no way to keep a stacked form at a readable width inside a wide panel.

The components guide has no Forms section, and doesn't say how to put a form in an `aira-dialog`. See the standalone request for full detail.

### Current local workaround

Wrap buttons in `aira-form-actions`, and lay out short fields with `aira-field-row`. The Initiatives pages are being reworked to a list + dialog + detail-page pattern built from existing components (`aira-table-panel`, `aira-table`, `aira-dialog`). No local form CSS is being added while this is pending.

### Proposed shared interface

See [`aira-css-request-13.md`](aira-css-request-13.md): `.aira-form > .aira-button { justify-self: start }`, `.aira-form--inline` with `.aira-field--grow`, `.aira-form--narrow` with `--aira-form-max-width`, and a Forms section in `components-guide.md`.

### Why this belongs in `aira.css` / `aira-web-components`

Every AIRA application with admin or management screens needs compact forms. The stretched-button default is a trap for any page, not just InteropHub's.

### Compatibility and migration impact

- Change 1 changes how existing pages look: about 60 `aira-form` uses in InteropHub. Any button placed directly in a form becomes natural width. That's intended, but it should be spot-checked.
- Changes 2 and 3 add new modifiers, so they have no effect until a page uses them.

### Resolution

Implemented upstream in `0.1.13` (see [`aira-css-changes-revision-13.md`](aira-css-changes-revision-13.md)), as requested, with one decision on the open question: the natural-width rule also applies to direct-child buttons in `.aira-stack`. A page that really wants a full-width button sets `justify-self: stretch` on that instance. InteropHub now consumes `0.1.13` (`pom.xml`).

---

## Proposal: Optional badge count on a global header action item

**Status:** Available in this project
**Found during:** Design analysis for `docs/interophub-meeting-cadence-design.md` — the shared meeting-action-queue needs a header-level signal when a signed-in user has unresolved actions.
**Date:** 2026-09-14

### Problem

`AiraActionItem`/`Builder.addGlobalAction(label, href, variant)` renders a plain header button with no way to attach a count, and `aira.css` has no numeric-pill badge component to attach to one. See the standalone request for full detail.

### Current local workaround

None available — InteropHub has no markup access into the header shell (it's rendered entirely by `AiraPage.writeGlobalHeader()`), so there is no local CSS/JS fork that could substitute for this without hacking the shared component's DOM after the fact. An interim v1 may bake the count into the button's label text (e.g. `"3 actions needed"`) while this is pending, but that isn't a substitute for the badge itself.

### Proposed shared interface

See [`aira-css-request-11.md`](aira-css-request-11.md) for the full proposal: a 4th optional `badgeCount` component on `AiraActionItem`, a matching `addGlobalAction(label, href, variant, badgeCount)` builder overload, and a new `.aira-badge-count` pill rendered inside the button.

### Why this belongs in `aira.css` / `aira-web-components`

A numeric badge on a header action is a general affordance — any AIRA application with a pending/unread/approval count would want the same primitive, not something specific to InteropHub's meeting cadence.

### Compatibility and migration impact

- Additive on both the Java API and CSS sides; existing 3-arg `AiraActionItem`/`addGlobalAction` usage is unaffected.
- No existing InteropHub page uses `addGlobalAction` today, so there is nothing to migrate.

### Resolution

Implemented upstream in `aira-web-components`/`aira-web-theme` `0.1.11` (see [`aira-css-changes-revision-11.md`](aira-css-changes-revision-11.md), delivered in response to the standalone request [`aira-css-request-11.md`](aira-css-request-11.md)). InteropHub now consumes `0.1.11` (`pom.xml`).

**Follow-up defect found in real use (2026-09-15), fixed in 0.1.12:** `.aira-badge-count` (`color: inherit; background: var(--aira-surface)`) rendered the count invisible on any button variant with white text - `primary` and `danger` both set `color: var(--aira-white)`, so the badge's inherited text color matched its own light background exactly. Fixed upstream by changing to a fixed `color: var(--aira-text)` (see [`aira-css-changes-revision-12.md`](aira-css-changes-revision-12.md)) so the badge's contrast no longer depends on the surrounding button variant. InteropHub's interim workaround (using `secondary` instead of `danger` for the header action-needed badge) has been reverted now that `0.1.12` is consumed (`pom.xml`).

---

## Proposal: Bounded/scrollable `aira-matrix-table-wrap` so sticky headers actually stick

**Status:** Available in this project
**Found during:** Layout feedback on the `/es/topics` board (`EsTopicBoardServlet`) — the board is often taller than one screen, and the column headers did not stay visible while scrolling.
**Date:** 2026-08-11

### Problem

`.aira-matrix-table-wrap` sets `overflow: auto` but no height bound, so it never grows a scrollport of its own — the surrounding page scrolls past it instead. `position: sticky` on `.aira-matrix-table__corner` / `__col-header` / `__row-header` only sticks relative to the nearest ancestor that actually establishes a scrolling box; with an unbounded wrap, the sticky column headers and corner never visibly stuck to anything once a tall board was scrolled, even though the CSS already declared `position: sticky; top: 0;` on those cells.

### Current local workaround

None. This is a shared-component rule; InteropHub does not want to override it locally.

Current rule in `aira.css`:

```css
.aira-matrix-table-wrap {
  width: 100%;
  max-width: 100%;
  overflow: auto;
  border: 1px solid var(--aira-border);
  border-radius: var(--aira-radius-panel);
  background: var(--aira-surface);
}
```

### Proposed shared interface

No markup or class changes. This bounds an existing property.

### Proposed `aira.css` changes

```css
.aira-matrix-table-wrap {
  width: 100%;
  max-width: 100%;
  max-height: var(--aira-matrix-table-max-height, 70vh);
  overflow: auto;
  border: 1px solid var(--aira-border);
  border-radius: var(--aira-radius-panel);
  background: var(--aira-surface);
}
```

`70vh` is a generous default that leaves room for a typical page's global header, contextual nav, and page title above the board, while making the wrap actually scroll — and stick — within itself. Consumers with a shorter or taller layout can override it per instance with the `--aira-matrix-table-max-height` custom property instead of forking the wrap.

### Why this belongs in `aira.css`

This is a correctness fix to a shared component: any consumer using `aira-matrix-table` for a board taller than one screen hits the same dead sticky-header behavior, regardless of application. The component's own documentation already promises headers "remain sticky while the matrix scrolls" — this makes that promise true.

### Compatibility and migration impact

- Only affects `.aira-matrix-table-wrap`. No markup changes needed in InteropHub once the new version is consumed.
- Boards shorter than `70vh` render identically to today (the max-height never engages).
- No other component uses `.aira-matrix-table-wrap`'s sizing rule, so this has no effect outside the matrix table.

### Resolution

Implemented upstream in `aira-web-components`/`aira-web-theme` `0.1.10` (see [`aira-css-changes-revision-10.md`](aira-css-changes-revision-10.md)). InteropHub now consumes `0.1.10` (`pom.xml`).

---

## Proposal: Wrap `aira-matrix-table__label` instead of truncating

**Status:** Available in this project
**Found during:** Layout feedback on the `/es/topics` board (`EsTopicBoardServlet`) — row titles (path names) are truncated to a single line with an ellipsis, and the row header is the only place that title is shown.
**Date:** 2026-08-11

### Problem

`.aira-matrix-table__label` uses `white-space: nowrap; overflow: hidden; text-overflow: ellipsis;`, so any row or column header title longer than its ~13–14rem cell truncates. Unlike a data-table cell (where the full value is usually visible elsewhere, e.g. a detail page), a matrix header label is frequently the only place that title is rendered, so truncation silently hides information rather than trading it off for density. The header cells already reserve enough width for the label to wrap onto a second line instead.

### Current local workaround

None. This is a shared-component rule; InteropHub does not want to override it locally.

Current rule in `aira.css`:

```css
.aira-matrix-table__label {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
```

### Proposed shared interface

No markup or class changes required.

### Proposed `aira.css` changes

```css
.aira-matrix-table__label {
  min-width: 0;
  overflow-wrap: break-word;
  white-space: normal;
}
```

### Why this belongs in `aira.css`

This is a correctness fix to a shared component's default styling, not an InteropHub-specific preference — any board with a title longer than its column width hits the same silent truncation regardless of which application renders it, and the row/column header cells already reserve enough width for a wrapped label to read comfortably.

### Compatibility and migration impact

- Only affects `.aira-matrix-table__label`. No markup changes needed in InteropHub once the new version is consumed.
- Row and column headers with short titles render identically to today; only titles that previously overflowed and were ellipsized now wrap onto a second line, increasing that header cell's height.
- `.aira-entity-card__title` (the topic cards inside matrix cells) is a separate rule and still truncates — this proposal only covers matrix header labels.

### Resolution

Implemented upstream in `aira-web-components`/`aira-web-theme` `0.1.10` (see [`aira-css-changes-revision-10.md`](aira-css-changes-revision-10.md)). InteropHub now consumes `0.1.10` (`pom.xml`).

---

## Proposal: Semantic accent-border modifiers for `aira-table-panel`

**Status:** Available in this project
**Found during:** Pre-migration analysis of `EsAgendaServlet` (`/es/agenda`) — the "Open Items" and "Curated Topic Cadence" sections, each a colored-accent callout wrapping a data table.
**Date:** 2026-08-06

### Problem

`.aira-alert` provides a left-border accent-color callout but only hosts text; `.aira-table-panel` provides the header/title/description/table structure but had no semantic accent-border option. Neither alone covered "a table that needs to visually read as a warning/urgency callout at a glance."

### Current local workaround

None remaining. The agenda page's `.open-items-section`/`.curated-cadence-section` bespoke inline `border-left` CSS is being removed as part of the `/es/agenda` migration now that the shared modifiers are available.

### Proposed shared interface

```html
<section class="aira-table-panel aira-table-panel--warning">
  <div class="aira-table-panel__header">
    <div>
      <h2 class="aira-table-panel__title">Open Items</h2>
      <p class="aira-table-panel__description">Carried forward from previous meetings.</p>
    </div>
  </div>
  <div class="aira-table-wrap">
    <table class="aira-table">...</table>
  </div>
</section>
```

### Why this belongs in `aira.css`

"A flagged/urgent list of items needing attention" is a common cross-application pattern, not specific to meeting agendas. It's a minimal, additive modifier on an existing component rather than a new one.

### Compatibility and migration impact

- Additive; existing unmodified `.aira-table-panel` usage is unaffected.
- `EsAgendaServlet`'s Open Items and Curated Topic Cadence sections adopt `aira-table-panel--warning`/`--danger` during migration; the bespoke inline border-left CSS is deleted.

### Resolution

Implemented upstream in `aira-web-components`/`aira-web-theme` `0.1.8` (see [`aira-css-changes-revision-8.md`](aira-css-changes-revision-8.md), delivered in response to the standalone request [`aira-css-request-8.md`](aira-css-request-8.md)). InteropHub now consumes `0.1.8` (`pom.xml`).

---

## Proposal: Search suggestion / combobox popover component

**Status:** Available in this project
**Found during:** Implementing the InteropHub global header search (`docs/InteropHub_Global_Search_Design.md`) — the search-as-you-type suggestion panel anchored beneath the existing header search field.
**Date:** 2026-08-06

### Problem

The design requires a floating, anchored, grouped, keyboard-navigable combobox/listbox popover beneath `.aira-global-search`: an elevated surface positioned under the input, group headings (Topics / Upcoming meetings / Previous meetings), compact selectable option rows with title + metadata + an optional match-explanation line, a trailing "View all results" action row, an inline no-results/loading status row, and matched-term highlighting. `aira.css` has no anchored popover pattern — only the centered native `aira-dialog` modal — and no consumer of the already-defined `--aira-shadow-elevated` / `--aira-z-overlay` tokens. `.aira-choice-row` is too spacious (page-section padding, leading control column) for a dense scrollable dropdown. Full details, proposed markup, and proposed CSS are in the standalone request [`aira-css-request-9.md`](aira-css-request-9.md).

### Current local workaround

None. InteropHub's global search implementation is paused rather than building a page-specific popover that would fork this pattern locally.

### Proposed shared interface

See [`aira-css-request-9.md`](aira-css-request-9.md) for full markup: `aira-search-popover`, `aira-search-listbox`, `aira-search-group` / `aira-search-group__label`, `aira-search-option` (with `--action` modifier) and its `__title` / `__meta` / `__match` parts, `aira-search-status`, plus `.aira-global-search { position: relative; }` and a `mark` / `.aira-text-highlight` rule.

### Why this belongs in `aira.css`

Type-to-navigate search (an anchored combobox popover) is a general interaction pattern any AIRA application with a non-trivial record count will eventually want, not something specific to InteropHub's topics/meetings model. It generalizes the same way `aira-dialog` (0.1.7) generalized "a small blocking overlay" beyond InteropHub's original legal-terms use case, and it activates two existing-but-unused theme tokens.

### Compatibility and migration impact

- Additive. `.aira-global-search { position: relative; }` has no visible effect on the current plain search form.
- No existing InteropHub page uses a popover pattern today, so nothing needs migration away from a prior approach.
- Once available, InteropHub adopts the shared classes directly for the suggestion panel; local code owns only debounce/fetch/ARIA-state/keyboard behavior.

### Resolution

Implemented upstream in `aira-web-components`/`aira-web-theme` `0.1.9` (see [`aira-css-changes-revision-9.md`](aira-css-changes-revision-9.md), delivered in response to the standalone request [`aira-css-request-9.md`](aira-css-request-9.md)). InteropHub now consumes `0.1.9` (`pom.xml`).

---

## Proposal: Month calendar grid (`aira-calendar`)

**Status:** Proposed
**Found during:** `EsMeetingsServlet` (`/es/meetings`) — the Topic-Space meeting calendar page.
**Date:** 2026-08-06

### Problem

The Meetings page needs a conventional seven-column month calendar: a weekday header row, day cells that hold zero or more small event cards, a current-day highlight, and an overflow affordance (`+N more`) when a day has more events than fit. `aira.css` has table, matrix-table, and card primitives, but nothing for a month/day grid, so this was built as a page-scoped local stylesheet (`css/meetings-calendar.css`).

### Current local workaround

`css/meetings-calendar.css`, loaded only by `EsMeetingsServlet`, implements the grid with `.es-meetings-calendar` (CSS Grid, 7 columns), `.es-meetings-calendar__day` (cell), `.es-meetings-calendar__card` (event card, with `--following`/`--past`/`--cancelled` modifiers), and a native `<details>` for the "+N more" overflow — all using AIRA tokens (`--aira-border`, `--aira-surface-muted`, `--aira-green-accessible`, `--aira-radius-panel`, etc.), not hard-coded values.

### Proposed shared interface

```html
<div class="aira-calendar">
  <div class="aira-calendar__weekday">Sun</div>
  ...
  <div class="aira-calendar__day aira-calendar__day--today">
    <span class="aira-calendar__date">14</span>
    <a class="aira-calendar__event aira-calendar__event--following" href="...">
      <span class="aira-calendar__event-time">2:00 PM</span>
      <span class="aira-calendar__event-title">Weekly Sync</span>
    </a>
    <details class="aira-calendar__more">
      <summary>+3 more</summary>
      ...
    </details>
  </div>
</div>
```

### Why this belongs in `aira.css`

A month calendar is a general scheduling UI pattern, not specific to meetings-within-a-topic-space — any AIRA application tracking dated events (campaigns, deadlines, office hours) would want the same grid, current-day highlight, and overflow handling. This project's implementation is generic enough to lift directly.

### Compatibility and migration impact

- Additive; no existing shared component changes.
- Once available, `EsMeetingsServlet` should switch its `es-meetings-calendar*` classes to `aira-calendar*`, and `css/meetings-calendar.css` can be deleted.

### Resolution

Pending review in the AIRA Web project.

---

## Proposal: Native dialog component

**Status:** Available in this project
**Found during:** `HomeServlet` / `SendWelcomeEmailServlet` / `MagicLinkServlet` migration (the sign-in, register, and magic-link confirmation pages) to the shared AIRA page framework.
**Date:** 2026-08-04

### Problem

The register page (`SendWelcomeEmailServlet`) shows a "More details" modal for each legal term the user must accept, rendered by `LegalTermsUiRenderer`. Before this migration it was built with a `display:none` div toggled by inline `style="position:fixed; inset:0; background:rgba(0,0,0,0.55); ..."` attributes and a hand-rolled surface. `aira.css` had no dialog/modal component, so there was no shared way to express an accessible overlay with a backdrop, a bounded surface, and focus handling.

### Current local workaround

None remaining. `LegalTermsUiRenderer` briefly used a temporary local class (`interophub-legal-term-dialog` in `css/register.css`) while this request was pending; that file was deleted once `0.1.7` was consumed.

### Proposed shared interface

```html
<dialog class="aira-dialog">
  <h3 class="aira-dialog__title">Term title</h3>
  <div class="aira-dialog__body">
    ...
  </div>
  <div class="aira-dialog__actions aira-form-actions aira-form-actions--end">
    <button type="button" class="aira-button aira-button--secondary">Close</button>
  </div>
</dialog>
```

### Why this belongs in `aira.css`

Any AIRA Web application with a confirmation prompt, "more details" popup, or a small blocking form needs the same accessible overlay primitive. The native `<dialog>` element removes the need for any shared JavaScript; applications own their own `showModal()`/`close()` triggers.

### Compatibility and migration impact

- Additive; no existing pages used a dialog before this.
- `LegalTermsUiRenderer` now renders `aira-dialog` / `aira-dialog__title` / `aira-dialog__body` / `aira-dialog__actions` directly.

### Resolution

Implemented upstream in `aira-web-components`/`aira-web-theme` `0.1.7` (see [`aira-css-changes-revision-7.md`](aira-css-changes-revision-7.md), delivered in response to the standalone request [`aira-css-request-7.md`](aira-css-request-7.md)). InteropHub now consumes `0.1.7` (`pom.xml`). `LegalTermsUiRenderer` was updated to the shared classes and the temporary `css/register.css` workaround was deleted.

---

## Proposal: Stronger internal grid lines on `aira-matrix-table`

**Status:** Available in this project
**Found during:** Visual review of `EsTopicBoardServlet` (`/es/board/{code}`) and `EsTopicsServlet` (`/es/topics` board preview) after adopting `aira-matrix-table` from `0.1.5`.
**Date:** 2026-07-31

### Problem

`.aira-matrix-table th` / `.aira-matrix-table td` draw internal cell borders using `--aira-border-subtle` (`#e4e7e8`), which is too low-contrast against `--aira-surface` (white) and `--aira-surface-muted` to read as a visible line. In a data table this is fine because rows are already separated by zebra striping and hover state, but a matrix/board table has no such cues — without a visible border, users scanning the grid can't tell which column or row a cell belongs to, especially once the table is scrolled so the sticky corner/headers no longer line up with the viewport edge.

### Current local workaround

None. This is a shared-component rule; InteropHub does not want to override it locally.

Current rule in `aira.css`:

```css
.aira-matrix-table th,
.aira-matrix-table td {
  border-right: 1px solid var(--aira-border-subtle);
  border-bottom: 1px solid var(--aira-border-subtle);
  vertical-align: top;
}
```

### Proposed shared interface

No markup or class changes. This is a token substitution within the existing rule.

### Proposed `aira.css` changes

```css
.aira-matrix-table th,
.aira-matrix-table td {
  border-right: 1px solid var(--aira-border);
  border-bottom: 1px solid var(--aira-border);
  vertical-align: top;
}
```

`--aira-border` (`#cccccb`) is already the token used for the `aira-matrix-table-wrap` outer border and most other component borders, so this keeps the grid restrained (not a heavy black spreadsheet grid) while making rows and columns trackable. It does not affect `.aira-table`, which has its own separate row-divider rule and is unaffected by this change.

### Why this belongs in `aira.css`

This is a correctness fix to a shared component's default styling, not an InteropHub-specific preference — `--aira-border-subtle` is effectively invisible for this component's purpose regardless of which application uses it.

### Compatibility and migration impact

- Only affects `.aira-matrix-table`. No markup changes needed in InteropHub once the new version is consumed.
- No other component uses `.aira-matrix-table`'s border rule, so this has no effect outside the matrix table.

### Resolution

Implemented upstream in `aira-web-components`/`aira-web-theme` `0.1.6` (see `docs/aira-web/aira-css-changes-revision-6.md`). InteropHub now consumes `0.1.6` (`pom.xml`); no markup or servlet changes were needed.

---

## Proposal: Reliable left alignment for `aira-matrix-table__header-inner` without a trailing control

**Status:** Available in this project
**Found during:** Visual review of `EsTopicBoardServlet` (`/es/board/{code}`) and `EsTopicsServlet` (`/es/topics` board preview) after adopting `aira-matrix-table` from `0.1.5`.
**Date:** 2026-07-31

### Problem

`.aira-matrix-table__header-inner` is a flex container that places a label (`.aira-matrix-table__label`) at the start and, optionally, a trailing control (e.g. a header "+ Add" button, or a row's trash-toggle icon) at the end, using `justify-content: space-between`. This works correctly when both a label and a trailing control are present. When only the label is present — every plain row header (`aira-matrix-table__row-header`) with no trailing control — `space-between` with a single flex item does not reliably render at the start; the label appears centered in the header cell instead of left-aligned. The `.aira-matrix-table__corner`/`__col-header`/`__row-header` rule already sets `text-align: left`, but that has no effect on how the flex child itself is positioned, so it doesn't fix this.

### Current local workaround

None. This is a shared-component rule; InteropHub does not want to override it locally.

Current rule in `aira.css`:

```css
.aira-matrix-table__header-inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--aira-space-2);
  min-width: 0;
}
```

### Proposed shared interface

No markup or class changes required. `aira-matrix-table__header-inner` continues to accept a label plus an optional single trailing control as direct children, in the same order as today (label first, trailing control last).

### Proposed `aira.css` changes

```css
.aira-matrix-table__header-inner {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: var(--aira-space-2);
  min-width: 0;
}

.aira-matrix-table__header-inner > :last-child:not(:only-child) {
  margin-inline-start: auto;
}
```

`justify-content: flex-start` guarantees the label always renders at the start, whether it is the only child or not. The `:last-child:not(:only-child)` rule reproduces the old "trailing control pinned to the end" behavior only when a second child actually exists, by pushing it away from the label with `margin-inline-start: auto` instead of relying on `space-between`'s single-item edge case.

### Why this belongs in `aira.css`

This is a correctness fix to a shared component's layout, not an InteropHub-specific preference. The bug is in the flex layout itself and would reproduce for any consumer that renders a header cell with no trailing control.

### Compatibility and migration impact

- Only affects `.aira-matrix-table__header-inner`. No markup changes needed in InteropHub once the new version is consumed — existing header markup (label, or label + one trailing control, in that order) continues to work unchanged.
- Headers that already have a trailing control (column headers with the "+ Add" button, the trash row) should render identically to today, since the `:last-child:not(:only-child)` rule reproduces the same visual push-to-end result.

### Resolution

Implemented upstream in `aira-web-components`/`aira-web-theme` `0.1.6` (see `docs/aira-web/aira-css-changes-revision-6.md`). InteropHub now consumes `0.1.6` (`pom.xml`); no markup or servlet changes were needed.
