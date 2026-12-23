> Mirrored from the `aira-web` project's `docs/adoption-guide.md`, current as of aira-web `0.1.22`.
> Refresh this copy from the source project on every version bump — see `docs/aira-web/README.md`.
# AIRA Web Adoption Guide

This guide explains how Java Servlet applications can adopt shared AIRA web resources.

AIRA Web is intended for dense AIRA-branded technical applications, not AIRA marketing or public-facing website pages. The default stylesheet favors compact operational layouts, desktop information density, and predictable application controls while preserving AIRA identity and accessibility support.

## Maven Dependencies

Use `aira-web-theme` when an application only needs shared static resources:

```xml
<dependency>
  <groupId>org.immregistries</groupId>
  <artifactId>aira-web-theme</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>
```

Use `aira-web-components` when an application also wants the generated AIRA shell:

```xml
<dependency>
  <groupId>org.immregistries</groupId>
  <artifactId>aira-web-components</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>
```

`aira-web-components` depends on `aira-web-theme`, so the CSS is included transitively.

## Resource Loading

Servlet containers expose static resources found in dependency JARs under `META-INF/resources`.

The theme JAR contains:

```text
META-INF/resources/aira/css/aira.css
META-INF/resources/aira/images/AIRA_2018Logo_BlueGreen_Hor.png
```

When the JAR is in `WEB-INF/lib`, request:

```text
{contextPath}/aira/css/aira.css
```

Load application CSS after the shared theme:

```html
<link rel="stylesheet" href="{contextPath}/aira/css/aira.css?v={airaWebVersion}">
<link rel="stylesheet" href="{contextPath}/css/application.css?v={applicationVersion}">
```

### Stylesheet versioning

The stylesheet path itself never changes between releases, so browsers may keep using a cached copy after an upgrade. They guess how long to keep it, because no `Cache-Control` header is sent. Since 0.1.16, `AiraPage` adds a `v` query parameter to every same-origin stylesheet link, so each release gets a new URL:

- The shared `aira.css` gets the AIRA Web release version, which Maven stamps into the components jar at build time (`AiraWebVersion.get()`).
- Each `addLocalStylesheet(...)` path gets the application's `applicationVersion(...)`. An existing query string is kept, and `&v=` is appended to it.
- Absolute `http://` and `https://` stylesheet URLs are left unchanged.

Bump `applicationVersion` whenever you deploy changed application CSS. Applications that write their own `<link>` instead of using `AiraPage` should append `?v=` themselves, using `AiraWebVersion.get()` for the shared stylesheet.

## Canonical Resource Paths

| Resource | Request path | Public contract |
|---|---|---|
| Shared stylesheet | `{contextPath}/aira/css/aira.css` | Stable first-release path. In Java, use `AiraDefaults.STYLESHEET_PATH`. `AiraPage` appends `?v={AIRA Web version}` (see Stylesheet versioning). |
| Grouped card map script | `{contextPath}/aira/js/aira-map.js` | Only for pages that use `aira-map`. In Java, use `addSharedScript(AiraDefaults.MAP_SCRIPT_PATH)`, which appends `?v={AIRA Web version}`. |
| Default horizontal AIRA logo | `{contextPath}/aira/images/AIRA_2018Logo_BlueGreen_Hor.png` | Stable first-release path for the packaged default logo. In Java, use `AiraDefaults.DEFAULT_LOGO_PATH`. |

Other files under `/aira/` should be treated as internal unless the documentation explicitly lists them as public.

## Logo Integration

The packaged default logo is not automatically selected, because some applications may need a different approved asset or a dark-background variant later. Configure the default logo explicitly when building the shell:

```java
AiraPage page = AiraPage.builder()
    .applicationName("InteropHub")
    .applicationVersion(applicationVersion)
    .documentTitle("AIRA Web Demo")
    .contextPath(request.getContextPath())
    .logo(new AiraLogo(AiraDefaults.DEFAULT_LOGO_PATH, AiraDefaults.DEFAULT_LOGO_ALT_TEXT))
    .build();
```

This resolves to:

```html
<img class="aira-logo"
     src="{contextPath}/aira/images/AIRA_2018Logo_BlueGreen_Hor.png"
     alt="American Immunization Registry Association">
```

If `.logo(...)` is omitted, `AiraPage` renders a small text placeholder. That fallback prevents broken markup during early development, but applications should configure an approved logo before release.

Alt text guidance:

- Use the organization name for the default logo: `American Immunization Registry Association`.
- Keep alt text concise.
- Do not describe visual colors or shapes unless that information is meaningful to the task.

## Recommended Shell Structure

The first-release shell is:

1. Skip link.
2. Global header with AIRA identity, app name/subtitle, optional search, optional global actions, optional account/sign-in area, and optional environment badge.
3. Optional contextual header with a contextual title and navigation.
4. Main content generated by the application.
5. Required institutional footer.

Use the Java renderer when possible so the shell is consistent:

```java
AiraPage page = AiraPage.builder()
    .applicationName("InteropHub")
    .applicationSubtitle("Collaboration workspace")
    .applicationVersion(applicationVersion)
    .documentTitle("Topics - InteropHub")
    .contextPath(request.getContextPath())
    .identityHref("/")
    .logo(new AiraLogo(AiraDefaults.DEFAULT_LOGO_PATH, AiraDefaults.DEFAULT_LOGO_ALT_TEXT))
    .search(new AiraSearchConfig("/search", "q", "Search", "Search topics"))
    .addGlobalAction("Explore", "/", "secondary")
    .account(new AiraAccountConfig("Signed in user", "Account", "/account"))
    .environment(new AiraEnvironmentConfig("Test", "Test environment"))
    .context(new AiraContextConfig("Emerging Standards for Immunizations", List.of(
        new AiraNavigationItem("Home", "/", false),
        new AiraNavigationItem("Topics", "/topics", true),
        new AiraNavigationItem("Meetings", "/meetings", false))))
    .addLocalStylesheet("/css/application.css")
    .build();

page.writeStart(writer);
renderApplicationContent(writer);
page.writeEnd(writer);
```

## Shared CSS Contract

The stable public CSS contract is the `aira-` class namespace and the CSS custom properties. The theme provides component categories for shell, layout, typography, buttons, forms, badges, cards, choice rows, event lists, tables, alerts, management layouts, footer, and small utilities.

Applications may add local classes for domain-specific composition. They should not duplicate or redefine the shared shell, footer, brand tokens, button system, form controls, or table baseline.

Layouts are desktop-first. The core CSS provides defensive wrapping and overflow behavior for headers, search, tables, technical figures, sidebars, right rails, and browser zoom. Mobile-optimized task flows should be explicit application-specific patterns rather than implicit overrides of every shared component.

Links in `aira-main` are intentionally quiet and underline on hover. Use `aira-prose` or `aira-inline-link` when inline prose links should be underlined without hover.

First-release shared variants include:

| Component | Public variants |
|---|---|
| Buttons | `aira-button--primary`, `aira-button--secondary`, `aira-button--tertiary`, `aira-button--success`, `aira-button--danger`, `aira-button--ghost`, `aira-button--link`, `aira-button--small`, `aira-button--icon` |
| Badges | `aira-badge`, `aira-badge--outline`, `aira-badge--subtle`, `aira-badge--info`, `aira-badge--success`, `aira-badge--warning`, `aira-badge--danger` |

Use `aira-button--tertiary` for low-emphasis actions that should still look like actionable controls. It is appropriate for preview, refresh, view details, or optional workflow actions that need more presence than `aira-button--link` but less emphasis than `aira-button--secondary`.

Use `aira-badge--subtle` for secondary metadata and low-emphasis status labels. It should read softer than `info`, `success`, `warning`, or `danger` while retaining readable text contrast in the light theme.

Prefer shared badge variants before defining local status colors. Recommended baseline mapping:

| Domain status meaning | Recommended shared badge variant |
|---|---|
| Neutral or draft | `aira-badge--outline` or `aira-badge--subtle` |
| Informational or proposed | `aira-badge--info` |
| Positive, accepted, or finalized | `aira-badge--success` |
| Caution, needs revision, or postponed | `aira-badge--warning` |
| Negative, cancelled, or blocked | `aira-badge--danger` |

This mapping is presentation guidance only. Applications should keep domain-specific status logic in application code.

Use panels, cards, and elevation deliberately:

| Pattern | Use |
|---|---|
| `aira-panel` | General grouped application sections and forms. |
| `aira-panel aira-fold` | A `<details>` section that folds to one summary line. |
| `aira-section-card` | Compact dashboard/topic sections with a header and body. |
| `aira-card` | Repeated content items such as resources or topic summaries. |
| `aira-card--elevated` | Emphasized or intentionally highlighted cards only. |

Use `aira-right-rail-layout` for pages with a sticky secondary rail:

```html
<div class="aira-right-rail-layout">
  <div class="aira-stack">Main content appears first in document order.</div>
  <aside class="aira-right-rail" aria-label="Recently viewed topics">...</aside>
</div>
```

The right rail scrolls naturally with the page and is excluded from print so the main content can use the printable width.

Use `aira-meta-chip` for label/value metadata, not for categorical tags or semantic statuses:

```html
<span class="aira-meta-chip">
  <span class="aira-meta-chip__label">Path</span>
  <span class="aira-meta-chip__value">Leadership Review</span>
</span>
```

The theme also includes compact topic-page components for curated outcomes, meeting summaries, related-topic rows, resource links, recently viewed topics, figures, and bottom topic detail strips. Outcome rows use explicitly named fields for type, summary, source, date, and action. Stage and Path cards use white surfaces with restrained warning or information accents. These are presentational building blocks only; applications keep meeting, task, intake, and domain rules in application code.

Default table density is already compact for technical applications.

Tables use light headers by default and should remain semantic HTML tables. Wrap wide tables in `aira-table-wrap` so columns scroll horizontally instead of being hidden or converted into cards. Use `aira-table-panel` when a table needs a title, description, or actions. Use `aira-table--brand-header` only for occasional branded summary tables, `aira-table__sort` with `aria-sort` for application-owned sorting controls, `aira-table-scroll` plus `aira-table--sticky-header` for explicit constrained scrolling, and `aira-table__empty` for no-records states.

## Application-Specific Behavior

Apart from the small popover script for the grouped card map (`AiraDefaults.MAP_SCRIPT_PATH`, added with `addSharedScript`), AIRA Web does not implement JavaScript interactions. It does not implement authentication, routing, form processing, menu behavior beyond the native popover used by `aira-menu`, dialog behavior, bottom sheets, drag-and-drop, or domain rules. Use native HTML controls where possible and layer application behavior separately.

## Upgrades

Consume versioned Maven artifacts and upgrade intentionally. Review release notes, run tests, and inspect desktop and narrow-width layouts before deploying an application with a new AIRA Web version.
