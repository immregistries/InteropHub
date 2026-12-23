# AIRA Web Components Guide

`aira-web-components` is a plain Java library for rendering the common AIRA application shell around servlet-generated page content.

The shared CSS is tuned for dense, desktop-first AIRA technical applications. It provides defensive responsive behavior for wrapping, overflow, sidebars, right rails, and browser zoom, but mobile-optimized workflows should be explicit application-specific patterns.

It does not provide a base servlet and does not render page-specific business components. Applications keep their own servlet classes and compose `AiraPage` where they write the response.

## Core Types

- `AiraPage` - document and shell renderer.
- `AiraLogo` - optional approved logo asset.
- `AiraActionItem` - global action link rendered as a button-style link, with an optional badge count.
- `AiraSearchConfig` - optional global search form.
- `AiraAccountConfig` - optional account/sign-in area.
- `AiraEnvironmentConfig` - optional non-production badge.
- `AiraContextConfig` - optional contextual title (optionally linked to the context's home) and navigation.
- `AiraNavigationItem` - contextual navigation link with active/current state.
- `AiraFooterConfig` - optional footer URL/year overrides.

## Default Resource Constants

`AiraDefaults` includes constants for public resource paths so applications do not need to hard-code filenames:

- `AiraDefaults.STYLESHEET_PATH` - `/aira/css/aira.css`
- `AiraDefaults.MAP_SCRIPT_PATH` - `/aira/js/aira-map.js`, needed only by pages with a [grouped card map](#grouped-card-map)
- `AiraDefaults.DEFAULT_LOGO_PATH` - `/aira/images/AIRA_2018Logo_BlueGreen_Hor.png`
- `AiraDefaults.DEFAULT_LOGO_ALT_TEXT` - `American Immunization Registry Association`

The `AiraPage` renderer uses `AiraDefaults.STYLESHEET_PATH` automatically. Applications should use `AiraDefaults.DEFAULT_LOGO_PATH` when they want the packaged default logo.

## Example

```java
AiraPage page = AiraPage.builder()
    .applicationName("Example Application")
    .applicationSubtitle("Operational workspace")
    .applicationVersion(applicationVersion)
    .documentTitle("Dashboard")
    .contextPath(request.getContextPath())
    .identityHref("/")
    .logo(new AiraLogo(AiraDefaults.DEFAULT_LOGO_PATH, AiraDefaults.DEFAULT_LOGO_ALT_TEXT))
    .addGlobalAction("Explore", "/", "secondary")
    .search(new AiraSearchConfig("/search", "q", "Search", "Search records"))
    .account(new AiraAccountConfig("Signed in user", "Account", "/account"))
    .environment(new AiraEnvironmentConfig("Local", "Local development environment"))
    .context(new AiraContextConfig("Program Area", List.of(
        new AiraNavigationItem("Home", "/", true),
        new AiraNavigationItem("Reports", "/reports", false))))
    .addLocalStylesheet("/css/application.css")
    .build();

page.writeStart(writer);
renderApplicationContent(writer);
page.writeEnd(writer);
```

### Linking the Context Title

The context title can link to the context's home page (for example a project, jurisdiction, or space home). Pass a title link as the second argument:

```java
.context("Emerging Standards", "/spaces/es/topics", List.of(
    new AiraNavigationItem("Topics", "/spaces/es/topics", true),
    new AiraNavigationItem("Meetings", "/spaces/es/meetings", false)))
```

`new AiraContextConfig(title, titleHref, navigationItems)` does the same. The link is resolved against the context path like other application-relative paths and renders as `<a class="aira-context-title__link">` inside `aira-context-title`. It looks the same as the plain title; hover and keyboard focus underline it, and the global focus ring applies. A null or blank link renders the plain-text title, which is what the two-argument forms do.

## Logo Behavior

`AiraLogo` is optional. If omitted, the shell renders a compact text placeholder so the header remains structurally valid. For real application pages, configure an approved logo:

```java
.logo(new AiraLogo(AiraDefaults.DEFAULT_LOGO_PATH, AiraDefaults.DEFAULT_LOGO_ALT_TEXT))
```

The logo source is resolved through the configured servlet context path. With a context path of `/hub`, the default logo is requested from:

```text
/hub/aira/images/AIRA_2018Logo_BlueGreen_Hor.png
```

Use concise alt text that identifies the organization. The default constant is appropriate for the packaged horizontal AIRA logo.

## Output Responsibilities

The renderer writes:

- HTML document start and metadata.
- Shared `aira.css` link before local stylesheets.
- Shared scripts added with `addSharedScript(...)`, deferred. None by default.
- Skip link.
- Global header and optional header controls.
- Optional contextual title/navigation with `aria-current`.
- Opening `main` element.
- Optional page heading and intro.
- Closing `main`, required institutional footer, and document end.

Applications write everything inside `main`.

## Escaping

All text and attribute values accepted by the shared renderers are escaped. The library accepts plain text for its own fields; it does not sanitize arbitrary HTML generated by applications.

Applications remain responsible for safely generating and escaping their page-specific content.

## Context Paths

Pass `request.getContextPath()` to `contextPath(...)`. Application-relative paths such as `/css/application.css`, `/reports`, and `/` are resolved correctly for both an empty context path and a deployed context path.

Absolute `http://` and `https://` URLs are left unchanged. Fragment links such as `#section` are left unchanged.

## CSS Components

The renderer only emits the shell. Page content should use the shared `aira-` CSS classes directly. First-release CSS categories include:

- Layout primitives.
- Typography and page headers.
- Header search suggestion popovers.
- Buttons and actions.
- Action menus.
- Forms and selection controls.
- Badges, tags, and statuses.
- Cards, panels, folding panels, choice rows, and empty states.
- Event lists.
- Right-rail layouts and compact topic-page patterns.
- Tables.
- Preformatted code blocks.
- Native dialog surfaces.
- Alerts.
- Toast notifications.
- Management sidebars/layouts.
- Utilities.

### Density, Panels, and Cards

Dense application layouts are the default. Use `aira-panel` or `aira-section-card` for ordinary structural sections. Use `aira-card` for repeated content items. Cards are flat by default; add `aira-card--elevated` only for intentionally emphasized content, floating surfaces, or highlighted cards. Interactive card hover uses the smaller card shadow; reserve elevated shadows for overlays or explicitly elevated content.

```html
<section class="aira-section-card">
  <div class="aira-section-card__header">
    <h2 class="aira-section-card__title">Recent Outcomes</h2>
  </div>
  <div class="aira-section-card__body">...</div>
</section>
```

### Folding Panel

Use `aira-fold` with `aira-panel` on a native `<details>` for a section that is needed now and then but takes a lot of room. It folds to one summary line, which can hold a plain title or several facts, a badge, and a link. It needs no script.

```html
<details class="aira-panel aira-fold">
  <summary class="aira-fold__summary">
    <strong>Tuesday, January 5, 2027</strong>
    <span>11:00 AM &ndash; 12:00 PM EST</span>
    <span class="aira-badge aira-badge--success">Finalized</span>
    <a class="aira-button aira-button--primary aira-button--small" href="/join">Join Online</a>
  </summary>
  <section>...</section>
  <section>...</section>
</details>

<details class="aira-panel aira-fold">
  <summary class="aira-fold__summary"><h2 class="aira-section-title">Open Items (2)</h2></summary>
  ...
</details>
```

- Put each fact in its own element, not as bare text. The line wraps between them on a phone, and a long title wraps beside the arrow.
- Links and buttons in the summary work without opening or closing the panel. Give buttons `type="button"` unless they submit a form.
- Each `<section>` directly inside the panel gets a rule above it. Other content can go straight in the panel.
- When the facts don't say what the panel is, start the summary with a label in `aira-visually-hidden`, such as "Meeting details: ".
- Add the `open` attribute to start open. Remembering the reader's choice, and opening panels to print, belong to the application; a folded panel prints folded.

### Right-Rail Layout

Use `aira-right-rail-layout` when the main content should remain first in document order and a sticky secondary rail should sit to the right on desktop. The rail is sticky but scrolls naturally with the page; it does not create its own nested scrollbar. The rail stacks below the main content when the viewport can no longer support both columns and is excluded from print.

```html
<div class="aira-right-rail-layout">
  <div class="aira-stack">Main topic content</div>
  <aside class="aira-right-rail" aria-label="Topic activity">Rail content</aside>
</div>
```

### Metadata Chips

Use metadata chips for compact label/value facts such as stage, path, champion, visibility, and last updated. Use tags for categorization and badges/status styles for state.

```html
<span class="aira-meta-chip">
  <span class="aira-meta-chip__label">Stage</span>
  <span class="aira-meta-chip__value">Growing Idea</span>
</span>
```

### Linked Stats

Use `aira-stat` for a small count stacked over a short label, such as Open, Overdue, or Flags on a queue summary. It is usually a link to the filtered list; a `span` works for a count with no destination. Put a row of them in `aira-cluster` so they wrap on narrow screens. The text stays the body color; hover and focus get the row-hover background.

```html
<div class="aira-cluster">
  <a class="aira-stat" href="/queue?status=open">
    <span class="aira-stat__value">3</span>
    <span class="aira-stat__label">Open</span>
  </a>
  <a class="aira-stat" href="/queue?status=flagged">
    <span class="aira-stat__value">0</span>
    <span class="aira-stat__label">Flags</span>
  </a>
</div>
```

Use metadata chips, not stats, for side-by-side label/value facts.

### Grouped Card Map

Use `aira-map` for a compact overview of grouped destinations, such as spaces, projects, or applications. Each group is a colored region, and small regions sit side by side. Each card is a link with a title and a description cut to two lines; the full description opens on hover or keyboard focus.

Add the popover script to the page:

```java
.addSharedScript(AiraDefaults.MAP_SCRIPT_PATH)
```

```html
<div class="aira-map">
  <section class="aira-map__region aira-map__region--3" style="--aira-map-span: 3" aria-labelledby="map-growth">
    <h3 class="aira-map__title" id="map-growth">Growth</h3>
    <div class="aira-map__cards">
      <a class="aira-map-card" href="/spaces/proposals" aria-labelledby="map-proposals-title" aria-describedby="map-proposals-description">
        <span class="aira-map-card__title" id="map-proposals-title">Funding Proposals
          <svg class="aira-map-card__lock" viewBox="0 0 16 16" fill="currentColor" aria-hidden="true"><path d="M4 7V5a4 4 0 0 1 8 0v2h1v8H3V7h1zm2 0h4V5a2 2 0 0 0-4 0v2z"/></svg>
          <span class="aira-visually-hidden">Private</span></span>
        <span class="aira-map-card__description" id="map-proposals-description">Full description</span>
        <span class="aira-map-card__popover" aria-hidden="true">Full description</span>
      </a>
      <!-- more cards -->
    </div>
  </section>
</div>
```

- Set `--aira-map-span` to the number of cards in the region. It sets the region's share of the row.
- `aira-map__region--1` to `--6` set the color. Leave the modifier off for neutral gray, for example for "Other". Color only separates the regions, so always give each one a title.
- Use `aira-map__cards` alone, without a region or `aira-map`, for a plain set of cards.
- Put the same full text in the description and the popover. CSS does the cutting, and the popover stays closed when the whole description already fits.
- Keep the ids and the `aria-labelledby` / `aria-describedby` pair, so the link's name is the title rather than the whole description. Leave out the lock and its "Private" text on public cards, and leave out `aria-describedby`, the description, and the popover when there is no description.
- The popover is part of the link, so it can hold only text.
- Don't place the map in an element that hides overflow, such as `aira-card`; it would cut off popovers. `aira-section-card` and `aira-panel` work.

The script needs no setup call and also covers cards added later. It keeps the popover on the page, closes it on Escape, and skips it for touch, where a tap opens the link. Without the script the popover still opens, only as wide as its card.

### Links

Application links are visually quiet by default: links inside `aira-main` are not underlined until hover. Use `aira-prose` or `aira-inline-link` when inline prose links need to be visibly underlined without hover. Buttons, navigation links, resource links, recently viewed topics, sidebar links, and other structured controls suppress inappropriate underlines through their component styles.

### Search Suggestions

Use the search suggestion classes for an anchored combobox/listbox popover under the global header search input. AIRA Web provides only the visual surface and row styles. Applications own debouncing, fetching, `aria-expanded`, `aria-activedescendant`, keyboard handling, loading state, and when to show or hide the popover.

```html
<div class="aira-global-search aira-search--has-suggestions">
  <form class="aira-search-form" role="search">
    <input
      class="aira-search-input"
      type="text"
      name="q"
      role="combobox"
      aria-expanded="true"
      aria-controls="global-search-listbox"
      aria-activedescendant="global-search-option-2"
      autocomplete="off">
  </form>

  <div class="aira-search-popover" id="global-search-popover">
    <div class="aira-search-listbox" id="global-search-listbox" role="listbox">
      <div class="aira-search-group" role="group" aria-label="Topics">
        <p class="aira-search-group__label">Topics</p>
        <a class="aira-search-option" id="global-search-option-1" role="option" href="/topics/certificate-management">
          <span class="aira-search-option__title"><mark>Certificate</mark> Management</span>
          <span class="aira-search-option__meta">Emerging Standards &middot; Gathering Information</span>
        </a>
      </div>

      <div class="aira-search-group" role="group" aria-label="Upcoming meetings">
        <p class="aira-search-group__label">Upcoming meetings</p>
        <a class="aira-search-option" id="global-search-option-2" role="option" aria-selected="true" href="/meetings/focus-group-2026-08-14">
          <span class="aira-search-option__title">Immunization Focus Group</span>
          <span class="aira-search-option__meta">Aug 14, 2026 &middot; 9:25 AM MDT &middot; Emerging Standards</span>
          <span class="aira-search-option__match">Agenda match: <span class="aira-text-highlight">Certificate</span> Management</span>
        </a>
      </div>
    </div>

    <a class="aira-search-option aira-search-option--action" role="option" href="/search?q=certificate">
      View all results for "certificate"
    </a>

    <p class="aira-search-status" hidden>No matching topics or meetings</p>
  </div>
</div>
```

A match that can't be chosen (already added, not allowed) can stay in the list so the person knows the search found it: set `aria-disabled="true"` on its `aira-search-option`. It shows in secondary text with no hover or selected background and a default cursor. Your script must skip it during keyboard navigation and ignore clicks on it; use a non-link element (`div` or `button disabled`) so it doesn't navigate.

```html
<div class="aira-search-option" id="picker-option-3" role="option" aria-disabled="true">
  <span class="aira-search-option__title">Avery Morgan</span>
  <span class="aira-search-option__meta">Already following</span>
</div>
```

Use `hidden` on `aira-search-popover` when suggestions are closed. Use `aira-search-status` inside the popover for loading and empty messages. Use `mark` or `aira-text-highlight` for matched terms.

### Tables

Use semantic tables for technical data. The standard header is light and restrained; use `aira-table--brand-header` sparingly when a stronger branded summary is appropriate. Tables preserve columns on narrow screens and should sit inside `aira-table-wrap` for horizontal overflow rather than converting rows into cards or hiding columns.

Use `<th scope="row">` for a body cell that identifies its row. In `aira-table`, body row headers are visually styled like data cells; add `aira-table__cell--primary` when the identifying value should remain bold. This rule is limited to `aira-table`, so the intentionally header-styled row labels in `aira-matrix-table` are unchanged.

```html
<section class="aira-table-panel">
  <div class="aira-table-panel__header">
    <div>
      <h2 class="aira-table-panel__title">Topics under review</h2>
      <p class="aira-table-panel__description">Current review queue.</p>
    </div>
    <div class="aira-table-panel__actions">
      <button class="aira-button aira-button--small aira-button--secondary" type="button">Export</button>
    </div>
  </div>
  <div class="aira-table-wrap">
    <table class="aira-table">
      <caption class="aira-visually-hidden">Topics under review</caption>
      <thead>
        <tr>
          <th scope="col" class="aira-table__cell--primary">Topic</th>
          <th scope="col">Stage</th>
          <th scope="col" class="aira-table__cell--date">Last Updated</th>
          <th scope="col" class="aira-table__cell--actions"><span class="aira-visually-hidden">Actions</span></th>
        </tr>
      </thead>
      <tbody>
        <tr aria-selected="true">
          <th scope="row" class="aira-table__cell--primary">PHACT <span class="aira-badge aira-badge--subtle">Selected</span></th>
          <td><span class="aira-badge aira-badge--info">Growing Idea</span></td>
          <td class="aira-table__cell--date">Jul 2026</td>
          <td class="aira-table__cell--actions"><a href="/topics/phact">Open</a></td>
        </tr>
      </tbody>
    </table>
  </div>
</section>
```

Add `aira-table--compact` to a working table that should read like a spreadsheet or queue. It uses `--aira-space-1` / `--aira-space-2` cell padding, vertically centers cell content, and reduces inline inputs, selects, buttons, and badges. The compact controls use the existing small-control and spacing tokens; this density is intended for desktop working lists and does not preserve the default full touch-target height.

```html
<table class="aira-table aira-table--compact">
  <thead>
    <tr><th scope="col">Included</th><th scope="col">Person</th><th scope="col">Role</th><th scope="col">Status</th></tr>
  </thead>
  <tbody>
    <tr>
      <td><label class="aira-check"><input type="checkbox" checked><span class="aira-visually-hidden">Include Avery Morgan</span></label></td>
      <th scope="row" class="aira-table__cell--primary">Avery Morgan</th>
      <td><select class="aira-select" aria-label="Role for Avery Morgan"><option>Participant</option></select></td>
      <td><span class="aira-badge aira-badge--success">Active</span></td>
    </tr>
  </tbody>
</table>
```

Use semantic `aira-table-panel` accent modifiers when the table as a whole needs to read as a flagged callout. Available variants are `aira-table-panel--info`, `aira-table-panel--success`, `aira-table-panel--warning`, and `aira-table-panel--danger`.

```html
<section class="aira-table-panel aira-table-panel--warning">
  <div class="aira-table-panel__header">
    <div>
      <h2 class="aira-table-panel__title">Open Items</h2>
      <p class="aira-table-panel__description">Carried forward from previous meetings.</p>
    </div>
  </div>
  <div class="aira-table-wrap">
    <table class="aira-table">
      <caption class="aira-visually-hidden">Open items</caption>
      <thead>
        <tr>
          <th scope="col">Prior Item</th>
          <th scope="col">Reason</th>
          <th scope="col" class="aira-table__cell--actions"><span class="aira-visually-hidden">Actions</span></th>
        </tr>
      </thead>
      <tbody>
        <tr>
          <th scope="row" class="aira-table__cell--primary">Transport retry policy</th>
          <td><span class="aira-badge aira-badge--warning">Needs revision</span></td>
          <td class="aira-table__cell--actions">
            <button class="aira-button aira-button--small aira-button--secondary" type="button">Re-add</button>
          </td>
        </tr>
      </tbody>
    </table>
  </div>
</section>
```

Standard cell classes include `aira-table__cell--primary`, `aira-table__cell--secondary`, `aira-table__cell--numeric`, `aira-table__cell--date`, `aira-table__cell--nowrap`, `aira-table__cell--actions`, `aira-table__cell--code`, and `aira-table__cell--wrap`.

Sortable headings are presentational only; applications own sorting behavior. Put `aria-sort` on the sorted `th` and include a visible non-color indicator.

```html
<th scope="col" aria-sort="ascending">
  <a class="aira-table__sort" href="?sort=topic&amp;direction=desc">Topic <span aria-hidden="true">▲</span></a>
</th>
```

Use `aira-table-scroll` with `aira-table--sticky-header` only when a constrained table region is intentional. Empty tables should render one cell with the correct `colspan`.

### Preformatted Code Blocks

Use `aira-code-block` on a `<pre>` to show a raw payload such as pretty-printed JSON, an HL7 message, an API response, or a log excerpt. The block uses the monospace font, the same surface, border, and radius as `aira-table-panel`, panel padding, and a bounded height (`max-height: 40rem`). Content that is taller or wider than the block scrolls inside it.

```html
<pre class="aira-code-block" tabindex="0" aria-label="Build manifest JSON"><code>{
  "guide": "example-guide",
  "status": "built"
}</code></pre>
```

Add `aira-code-block--wrap` when wrapped lines read better than horizontal scrolling, such as long JSON string values, URLs, or log lines. It sets `white-space: pre-wrap` and `overflow-wrap: anywhere`, so even unbroken tokens wrap and the block only scrolls vertically.

```html
<pre class="aira-code-block aira-code-block--wrap" tabindex="0" aria-label="Raw manifest">…</pre>
```

- HTML-escape the content. The class adds no escaping or syntax highlighting.
- The block can be placed directly inside `aira-section-card__body`, `aira-panel`, or either column of `aira-right-rail-layout`. It always fills the width of its container and never widens it, so a long unwrapped line scrolls inside the block instead of making the page scroll horizontally.
- A scrolling `<pre>` should be reachable by keyboard: add `tabindex="0"` and an `aria-label` (or `aria-labelledby`) so keyboard users can focus and scroll it. The shared focus ring applies.
- An inner `<code>` element is optional and inherits the block's font and color.
- Colors come only from theme tokens (`--aira-surface`, `--aira-border`, `--aira-text`), so the block follows any theme that redefines them.
- In print, the height limit is removed and lines wrap so the whole payload prints.

### Matrix Tables and Entity Cards

Use `aira-matrix-table` for two-axis boards where a row header and column header both define the meaning of each cell. The wrapper is height-bounded (`max-height`, default `70vh`, overridable per instance with `--aira-matrix-table-max-height`) so it becomes the actual scrolling region; the corner, column headers, and row headers remain sticky while the matrix scrolls within that bounded box. Header labels stay left-aligned whether or not a trailing control is present, and wrap onto multiple lines instead of truncating, since a header label is often the only place that title appears.

Use `aira-entity-card` for compact records inside matrix cells or other dense lists. The leading handle and trailing action are optional. Applications own drag-and-drop behavior and data-grid logic.

```html
<div class="aira-matrix-table-wrap">
  <table class="aira-matrix-table">
    <caption class="aira-visually-hidden">Topic board by path and stage</caption>
    <thead>
      <tr>
        <th scope="col" class="aira-matrix-table__corner">
          <div class="aira-matrix-table__header-inner">
            <span class="aira-matrix-table__label">Path / Stage</span>
          </div>
        </th>
        <th scope="col" class="aira-matrix-table__col-header">
          <div class="aira-matrix-table__header-inner">
            <span class="aira-matrix-table__label">Growing Idea</span>
            <button class="aira-button aira-button--small aira-button--ghost" type="button">Add</button>
          </div>
        </th>
      </tr>
    </thead>
    <tbody>
      <tr>
        <th scope="row" class="aira-matrix-table__row-header">
          <div class="aira-matrix-table__header-inner">
            <span class="aira-matrix-table__label">Leadership Review</span>
          </div>
        </th>
        <td class="aira-matrix-table__cell">
          <div class="aira-stack aira-stack--compact">
            <article class="aira-entity-card">
              <span class="aira-entity-card__handle" aria-hidden="true">::</span>
              <a class="aira-entity-card__title" href="/topics/phact">PHACT</a>
              <a class="aira-entity-card__action" href="/topics/phact">Open</a>
            </article>
          </div>
        </td>
      </tr>
      <tr>
        <th scope="row" class="aira-matrix-table__row-header">Inactive path</th>
        <td class="aira-matrix-table__cell aira-matrix-table__cell--disabled">Not used for this path</td>
      </tr>
    </tbody>
  </table>
</div>
```

### Forms

Use `aira-form` for vertically stacked forms and wrap each label/control/help group in `aira-field`. Use `aira-field-row` for short fields that should share a row when space allows, and put related submit/cancel controls in `aira-form-actions`. Direct-child buttons and button links also keep their natural width rather than stretching across the form.

```html
<form class="aira-form aira-form--narrow">
  <div class="aira-field-row">
    <div class="aira-field">
      <label for="person-name">Name</label>
      <input class="aira-input" id="person-name" name="name">
    </div>
    <div class="aira-field">
      <label for="person-code">Code</label>
      <input class="aira-input" id="person-code" name="code">
    </div>
  </div>
  <div class="aira-form-actions">
    <button class="aira-button aira-button--primary" type="submit">Save</button>
  </div>
</form>
```

Add `aira-form--narrow` for an ordinary stacked data-entry form that should remain readable inside a wide panel. Its maximum width is `--aira-form-max-width`; `aira-field-row` still lays out short fields side by side within that width.

Add `aira-form--inline` for filter bars and one-line actions. It aligns controls and buttons at their bottom edges and wraps them on narrow viewports. Controls use a natural width; add `aira-field--grow` to the field that should consume remaining space.

```html
<form class="aira-form aira-form--inline" method="get">
  <div class="aira-field">
    <label for="filter-status">Status</label>
    <select class="aira-select" id="filter-status" name="status"><option>Active</option></select>
  </div>
  <div class="aira-field aira-field--grow">
    <label for="filter-name">Organization</label>
    <input class="aira-input" id="filter-name" name="organization">
  </div>
  <button class="aira-button aira-button--secondary" type="submit">Filter</button>
</form>
```

For a form in a native dialog, compose the form directly inside `<dialog class="aira-dialog">` as a compact `aira-stack`. Do not wrap form fields in `aira-dialog__body`: that class uses `white-space: pre-wrap` for text content and can expose the source markup's indentation as whitespace.

```html
<dialog class="aira-dialog" id="add-organization" aria-labelledby="add-organization-title">
  <form class="aira-stack aira-stack--compact" method="post">
    <h3 class="aira-dialog__title" id="add-organization-title">Add organization</h3>
    <div class="aira-field">
      <label for="organization-name">Name</label>
      <input class="aira-input" id="organization-name" name="name" required>
    </div>
    <div class="aira-dialog__actions aira-form-actions aira-form-actions--end">
      <button class="aira-button aira-button--ghost" type="button">Cancel</button>
      <button class="aira-button aira-button--primary" type="submit">Add</button>
    </div>
  </form>
</dialog>
```

For a management list, use an `aira-table-panel`, place the Add button in `aira-table-panel__actions`, link each row's primary cell to its detail page, and handle add/edit actions in an `aira-dialog`. This keeps the table compact while preserving a clear route to full record details.

```html
<section class="aira-table-panel">
  <div class="aira-table-panel__header">
    <h2 class="aira-table-panel__title">Organizations</h2>
    <div class="aira-table-panel__actions">
      <button class="aira-button aira-button--small aira-button--secondary" type="button">Add</button>
    </div>
  </div>
  <div class="aira-table-wrap">
    <table class="aira-table">
      <thead><tr><th scope="col">Organization</th><th scope="col">Status</th></tr></thead>
      <tbody><tr><th scope="row" class="aira-table__cell--primary"><a href="/organizations/42">Example Health</a></th><td>Active</td></tr></tbody>
    </table>
  </div>
</section>
```

### Buttons and Actions

Use shared button variants before defining application-specific action colors:

| Variant | Intended use |
|---|---|
| `aira-button--primary` | Main action for the page or workflow step. |
| `aira-button--secondary` | Standard alternative action with clear affordance. |
| `aira-button--tertiary` | Low-emphasis action that should still read as a button, more visible than link style and less dominant than secondary. |
| `aira-button--ghost` | Quiet action inside dense toolbars or secondary action groups. |
| `aira-button--link` | Inline or text-like action where button chrome would add too much weight. |
| `aira-button--success` | Explicit positive/confirming action when the action outcome is semantic. |
| `aira-button--danger` | Destructive or negative action. |

Button variants work on both native buttons and links:

```html
<button class="aira-button aira-button--tertiary" type="button">Preview</button>
<a class="aira-button aira-button--tertiary" href="/reports">Open report</a>
```

### Action Menu

Use `aira-menu` for the less common actions of a table row or card, behind a small button such as ⋯. Keep the main action as its own button beside it. The menu uses the native `popover` attribute, so it needs no script and isn't clipped by `aira-table-wrap` or `aira-table-panel`.

```html
<button class="aira-button aira-button--success aira-button--small" type="submit" name="status" value="accepted" aria-label="Accept Welcome">Accept</button>
<button class="aira-button aira-button--tertiary aira-button--small" type="button"
    popovertarget="item-1-menu" title="More actions" aria-label="More actions for Welcome">&#8943;</button>
<div class="aira-menu" id="item-1-menu" popover>
  <button class="aira-button aira-button--ghost aira-button--small" type="submit" name="status" value="postponed">Postponed</button>
  <a class="aira-button aira-button--ghost aira-button--small" href="/items/1/history">View history</a>
</div>
```

- Give each menu a unique `id`, and point the button's `popovertarget` at it. The button must be `type="button"`; a submit button inside a form submits instead of opening the menu.
- Name the row in the button's `aria-label`. The browser reports open and closed to screen readers, so don't add `aria-expanded`.
- Items are ghost buttons or links. They can submit a form around the whole menu, or each sit in their own form inside it.
- Don't add `role="menu"`. It promises arrow-key movement, which this doesn't have; Tab moves through the items.
- Escape or a click outside closes the menu. If a script handles an item without loading a new page, it must close the menu with `menu.hidePopover()`.
- Don't set `display` on the menu; that would show it while closed.

The menu opens below its button with right edges aligned, and flips up or to the other side when it doesn't fit. Browsers without CSS anchor positioning show it centered on the screen, where it works the same.

### Dialogs

Use `aira-dialog` on a native HTML `<dialog>` element for small blocking prompts, confirmation details, and bounded modal content. AIRA Web provides only the styling contract. Applications own the JavaScript that calls `showModal()` and `close()`.

```html
<button class="aira-button aira-button--secondary" type="button" data-dialog-open="term-details">
  More details
</button>

<dialog class="aira-dialog" id="term-details" aria-labelledby="term-details-title">
  <h3 class="aira-dialog__title" id="term-details-title">Term title</h3>
  <div class="aira-dialog__body">
    Legal term details or confirmation text.
  </div>
  <div class="aira-dialog__actions aira-form-actions aira-form-actions--end">
    <button type="button" class="aira-button aira-button--secondary" data-dialog-close="term-details">
      Close
    </button>
  </div>
</dialog>
```

```html
<script>
  document.querySelectorAll("[data-dialog-open]").forEach(function (button) {
    button.addEventListener("click", function () {
      var dialog = document.getElementById(button.getAttribute("data-dialog-open"));
      if (dialog && typeof dialog.showModal === "function") {
        dialog.showModal();
      }
    });
  });

  document.querySelectorAll("[data-dialog-close]").forEach(function (button) {
    button.addEventListener("click", function () {
      var dialog = document.getElementById(button.getAttribute("data-dialog-close"));
      if (dialog) {
        dialog.close();
      }
    });
  });
</script>
```

For a bounded dialog containing an anchored type-ahead, add `aira-dialog--popover-visible` to the dialog and wrap the input and `aira-search-popover` in `aira-dialog-search`. The modifier makes dialog overflow visible, while the wrapper supplies the positioning context and overlay stacking. The application still owns combobox behavior and toggles the popover's `hidden` attribute; it does not need to toggle dialog overflow.

```html
<dialog class="aira-dialog aira-dialog--popover-visible" aria-labelledby="add-person-title">
  <form class="aira-stack aira-stack--compact">
    <h3 class="aira-dialog__title" id="add-person-title">Add person</h3>
    <div class="aira-field aira-dialog-search">
      <label for="person-search">Person</label>
      <input class="aira-input" id="person-search" role="combobox"
             aria-expanded="true" aria-controls="person-results" autocomplete="off">
      <div class="aira-search-popover">
        <div class="aira-search-listbox" id="person-results" role="listbox">
          <button class="aira-search-option" type="button" role="option">Avery Morgan</button>
        </div>
      </div>
    </div>
  </form>
</dialog>
```

Use this opt-in only for dialogs whose content already fits in the viewport: visible overflow removes the dialog's clipping/scroll containment. Long dialogs should retain normal scrolling or use a different interaction. The contract uses an explicit modifier instead of `:has()` so behavior remains deterministic in embedded browser environments and does not depend on live descendant-selector support.

### Toast Notifications

Use `aira-toast-region` for brief, nonmodal confirmations that remain visible after a dialog closes or an inline action completes. Keep the live region in the page before an action occurs, then insert or reveal individual `aira-toast` elements inside it so assistive technology can announce the update reliably.

```html
<div class="aira-toast-region" role="status" aria-live="polite" aria-atomic="false">
  <div class="aira-toast aira-toast--success" id="saved-toast" hidden>
    <p class="aira-toast__message">Your changes were saved.</p>
    <button class="aira-toast__dismiss" type="button" aria-label="Dismiss notice">&times;</button>
  </div>
</div>
```

The available semantic variants are `aira-toast--info`, `aira-toast--success`, `aira-toast--warning`, and `aira-toast--error`. Applications own the JavaScript that shows, times, and removes a toast. For confirmations, keep the notice available for 30–60 seconds, pause the timer while the pointer or keyboard focus is within the toast, and provide a dismiss button. A toast may repeat an error summary, but must never contain the only copy of an error or required action.

The region forms a bottom-right stack on wider screens and moves to a nearly full-width bottom-center layout on narrow screens. It is above normal and sticky page content but remains below a modal native dialog, which the browser places in the top layer. Toasts are excluded from print.

### Hidden State

Use the native `hidden` attribute to remove any AIRA component from layout. The shared stylesheet guarantees that ordinary `hidden` wins over component `display` rules, including flex and grid components such as `aira-stack`, `aira-cluster`, and `aira-form-actions`. `hidden="until-found"` remains available for browser find-in-page disclosure behavior and is intentionally not forced to `display: none`.

### Badges and Status Guidance

Use shared badge variants for status labels and secondary metadata before defining local status colors. The CSS contract includes `aira-badge`, `aira-badge--outline`, `aira-badge--subtle`, `aira-badge--info`, `aira-badge--success`, `aira-badge--warning`, and `aira-badge--danger`.

`aira-badge--subtle` is for low-emphasis metadata, counts, secondary state, or labels that should read softer than semantic information, success, warning, or danger.

```html
<span class="aira-badge aira-badge--subtle">Draft</span>
<span class="aira-badge aira-badge--info">Proposed</span>
```

Recommended baseline status mapping:

| Domain status meaning | Recommended shared badge variant |
|---|---|
| Neutral or draft | `aira-badge--outline` or `aira-badge--subtle` |
| Informational or proposed | `aira-badge--info` |
| Positive, accepted, or finalized | `aira-badge--success` |
| Caution, needs revision, or postponed | `aira-badge--warning` |
| Negative, cancelled, or blocked | `aira-badge--danger` |

This mapping is guidance for consistent presentation. Applications remain responsible for their own domain logic and status text.

### Global Action Badge Counts

`Builder.addGlobalAction(label, href, variant, badgeCount)` attaches a numeric badge to a global header action, for a pending-count, unread-count, or approval-count that should be visible on any page, not just a dashboard:

```java
.addGlobalAction("Action needed", "/welcome", "primary", pendingActionCount)
```

A `badgeCount` of `0` or less renders no badge, identically to the existing 3-arg `addGlobalAction(label, href, variant)` overload. When a positive count is supplied, the rendered `<a class="aira-button">` gains an `aira-button--has-badge` class, a nested `<span class="aira-badge-count" aria-hidden="true">` showing the count, and an `aria-label` that includes the count in text (e.g. `"Action needed, 3 pending"`) so assistive tech announces it once rather than twice.

`.aira-badge-count` uses a fixed `background: var(--aira-surface)` / `color: var(--aira-text)` pairing so it reads as a light count chip with its own self-contained contrast, legible against any button variant it sits on (`primary`, `danger`, etc.) regardless of that variant's own text color, instead of introducing a competing accent color.

### Topic and Meeting Components

Topic pages can compose `aira-topic-header`, `aira-topic-status-grid`, `aira-topic-overview`, `aira-figure`, `aira-outcome-list`, `aira-meeting-list`, `aira-relationship-list`, `aira-resource-grid`, `aira-recent-topic`, and `aira-topic-details-strip`.

Stage and Path status cards use white surfaces with restrained left-border accents. Stage uses the warning accent and Path uses the information accent.

Use `aira-figure` for screenshots, diagrams, architecture graphics, and explanatory images. `aira-topic-overview` supports overview text beside an optional figure. Add `aira-figure--scroll` when a technical diagram must retain its natural width and scroll horizontally inside the frame.

```html
<figure class="aira-figure">
  <div class="aira-figure__frame">
    <img class="aira-figure__image" src="/images/topic-diagram.svg" alt="Diagram explaining the topic concept">
  </div>
  <figcaption class="aira-figure__caption">Topic concept overview</figcaption>
</figure>
```

```html
<div class="aira-outcome-list">
  <article class="aira-outcome-row">
    <span class="aira-outcome-row__type aira-badge aira-badge--info">Decision</span>
    <span class="aira-outcome-row__summary">Use leadership review as the next checkpoint.</span>
    <span class="aira-outcome-row__source">Leadership Review</span>
    <span class="aira-outcome-row__date">Jul 2026</span>
    <a class="aira-outcome-row__action" href="/meetings/summary">View meeting summary</a>
  </article>
</div>
```

Use compact meeting rows for summaries inside dashboards or topic pages. Keep the larger event-row component for more prominent event lists.

```html
<article class="aira-meeting-row">
  <span class="aira-meeting-row__title">Immunization Focus Group</span>
  <span class="aira-meeting-row__meta">Aug 2026</span>
  <a class="aira-meeting-row__action" href="/meetings/focus-group">Open meeting</a>
</article>
```

Default table padding is already compact for technical applications.

## Deliberately Not Included

The only shared JavaScript is the small popover script for the [grouped card map](#grouped-card-map). The [action menu](#action-menu) and [folding panel](#folding-panel) use native browser behavior. This release does not include menus with arrow-key navigation, bottom sheets, drag-and-drop, authentication hooks, session handling, data-grid renderers, or domain-specific component renderers.
