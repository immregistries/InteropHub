# Topic Reference v0.22: Change Markers and the Front Section, Report

**Date:** 2026-11-18
**Plan:** `topic-reference-summary-annotations-and-guide-status.md`, Workstream D (D1–D5) and Workstream C (C1–C6), decisions D1–D7
**Repository:** `C:\dev\writing\content-publishing-templates`, on `main` after `bc331fb`.
**State:** All work is in the working tree. Nothing is committed, staged, tagged, or released. `VERSION`, `CHANGELOG.md`, and `process-releases.json` are untouched. So are the other agent's files: `tools/publish_guide_to_hub.py`, the skeleton's `AGENTS.md`, the README publishing fragments, and "Becoming an author".
**Validation:** `validate.ps1` passes (section 5).

## 1. Summary

- **Change markers (D):**
  - `<!-- changed v0.5.0[ feedback][ rows=A,B]: note -->` is parsed (multi-line notes allowed), checked, and placed.
  - The guide gets the `guide-change-markers` element (with `blockIndex`), so the annotations panel shows real markers.
  - The version rule decides which markers show; older ones are reported as `STALE_CHANGE_MARKER`.
  - Every output shows them: guide badges, an italic note in Word, a quoted note in the reading copy.
  - The front section lists them under "What changed in vX", feedback wanted first.
  - The manifest counts them.
  - A marker that can't be placed fails the content check and the build.
- **Front section (C):**
  - `00-executive-summary.md` and `00-scope.md` replace `00-status-and-scope.md`, which is now an error with migration steps.
  - The guide opens with the status banner, the Executive Summary, What changed, the infographic, and the Scope as cards. None of these is in the section bar or counted as a chapter.
  - Word follows the same order, via a new Quarto Lua filter that also makes the Scope a table; the infographic now goes before the Scope heading.
  - The C2 checks report stable codes. The manifest has the new structure fields.
  - The skeleton, generator templates, guidance, and fixture are updated.
- **Panel fix:** a two-digit count no longer wraps the tab header ("Comments 13" stays on one line).
- **End to end:** I migrated a scratch copy of the real Immunization CDS guide and added six markers. It was built as guide, Word, and reading copy, checked against the mock, and uploaded to local InteropHub under a new label of mine, then checked as an author and as a reader.

## 2. Files changed and why

### New

| File | Why |
|---|---|
| `tools/change_markers.py` | The marker parser (D1), the version rule (D2), stale warnings, and the reading-copy rendering (D3). `--current-version` prints the version whose markers are shown; `build.ps1` passes it to Quarto. |
| `tools/front_section.py` | The C2 checks: Executive Summary word count and limits, Scope structure, out-of-scope links, missing files, the retired file (with the migration steps in the message). Each finding has a stable code. |
| `templates/word/topic-reference.lua` | The Word filter (C5, D3, D4): marker notes for the current version, the status notice in the "Status Notice" style, "What changed" before the Scope heading, and the Scope as a two-column table with Not yet decided as a full-width row. |
| `templates/infographic/icons/circle-x.svg` | The "x" icon for the Out of scope card (C4). The icon set had check and help but no x. It is from the same Lucide release as the others (ISC license, already in `icons/LICENSE`). |
| `templates/topic-reference/project/content/00-executive-summary.md`, `00-scope.md` | The skeleton's front section. It has starter text and CONFIRM prompts, and passes its own checks (a new project gets only a `SUMMARY_SHORT` warning). |
| `tests/fixture-project/content/00-executive-summary.md`, `00-scope.md` | The fixture's front section. It keeps the `fixture-introduction` anchor and block positions, so earlier tests still hold. The summary is 168 words. |
| `tests/test_front_and_markers.py` | 21 tests (section 5). |

### Changed

| File | Change |
|---|---|
| `tools/build_guide.py` | Each marker becomes a placeholder before pandoc. `resolve_change_markers` finds what each covers in the annotated HTML: a section, a commentable block (`blockIndex`), table rows, or the area. The placeholders are removed. `front_layout` puts the status notice as a banner above the summary, turns the Scope's lists into cards with icons, and marks the front sections. `place_front` puts What changed and the infographic after the summary. The front is left out of `guide_sections` (section bar and chapter count). `guide-data.front` lists the front parts for the rail, and the title links to the top. The C2 errors and bad markers fail the build. The manifest gains the C and D structure fields and the coded warnings from the content check (built with the build's version). |
| `tools/check_content.py` | Runs the marker parser on every content file (problems fail the check) and the front-section check, and records coded warnings, including stale markers. New `version` parameter. The command line prints a "warning(s)" block. |
| `tools/build_core_markdown.py` | Reading copy: markers per D3, the status notice as a quote (GitHub does not draw pandoc fenced divs), and "What changed" after the summary, with GitHub heading links. New `--version`. `row_anchors()` now allows `rows=` markers between `<!-- row-anchors -->` and its table. |
| `tools/insert_word_infographic.py` | The infographic goes before the Scope heading, and before its bookmark, which Quarto writes just before the heading paragraph. A document with no Scope falls back to the first Heading 1. |
| `templates/guide/guide.js` | While the reader is in the front section, the right rail lists its parts under "Overview". |
| `templates/guide/guide.css` | Status banner, What changed list, Scope cards (side by side, stacked below 48rem), title link, and the tab-header fix (`nowrap`; the tablist scrolls sideways if the panel is at its 280 px minimum). |
| `templates/word/aira-reference-document.docx` | Adds the "Status Notice" paragraph style: shaded, with a navy left rule. Author metadata is still empty. |
| `templates/topic-reference/project/` | `Project.qmd` includes the two new files first. `guide.json` drops `status-and-scope` from `navLabels`. `_quarto.yml` adds the Lua filter. `build.ps1` passes `-M change-version:` to `quarto render`. `content/README.md` and `infographic.yml` (refs `scope` and `in-scope`) are updated, and `00-status-and-scope.md` is deleted. |
| `templates/topic-reference/profiles/*/fragments/SCOPE_STATUS.txt` | Plain text instead of a block quote, because it now sits inside the `status-notice` block. |
| `templates/topic-reference/optional/presentation/.../slides.json`, `templates/powerpoint/example-*.json` | Sources moved off the retired file and the old fixture file. |
| `guidance/TopicReference.md` | "What every Topic Reference contains"; new sections "Executive Summary and Scope" and "Change markers"; a release step; the infographic placement. "Becoming an author" is not touched. |
| `guidance/Process.md`, `guidance/Conventions.md` | The release step, and the Executive Summary as the one exception to "state each fact once" (D2). |
| `templates/guide/README.md`, `templates/word/README.md`, `templates/infographic/README.md`, `tests/README.md` | The front section, the Word filter and style, the new icon, and real fixture markers. |
| `tests/fixture-project/` | `00-summary.md` is replaced by the two new files. `01-detail.md` has five real markers (a section, a feedback block, and two rows, one feedback); the summary has one more. `Example.qmd` and `guide.json` are updated, and `CoreDocument.md` is regenerated (section 4). |
| `tests/browser_check.py` | Uses the fixture's real markers instead of injecting samples. New front-section checks: none of the front in the section bar; the Overview rail; banner before summary; the title link; cards side by side and stacked when narrow; the What changed order. |
| `tests/test_build_guide.py`, `tests/test_new_topic_reference.py`, `tests/test_annotations_data.py` | Updated for the new structure. The sample-marker tests are removed. |
| `validate.ps1` | Asserts the fixture guide has 5 markers, the banner, What changed, Scope cards, no front link in the section bar, and no leftover placeholders. |
| `tests/sample_change_markers.py` | **Deleted:** real markers replace it, so nothing uses it any more. |

## 3. Decisions the plan didn't cover

1. **"Newest tag plus one"** is the next patch version (v0.3.0 → v0.3.1), the smallest step. That way markers written for any coming release (v0.3.1, v0.4.0, v1.0.0) all show on `main`.
2. **Where the version comes from:**
   - The tag rule applies only when the project root is the top of its own Git repository, as a content project is. A folder inside another repository, such as the fixture, has no release, so every marker shows.
   - A commit exactly on a release tag counts as that release, so a release build shows that release's markers.
   - A Workspace Topic Reference without a `version` shows every marker.
3. **Marker placement details:**
   - A marker before a non-commentable block (a code block or an image figure) covers its review area, with no `blockIndex`.
   - Several markers may stack before one block.
   - A row marker may sit before or after the `<!-- row-anchors -->` line.
   - A marker before a row-anchored table without `rows=` is an error, rather than marking every row.
   - Notes may not contain `<` or `>`, so they stay plain text.
4. **What changed list:**
   - Its title is "What changed in vX" when all shown markers share one version, otherwise "What changed".
   - Each item names the section its spot is in.
   - In the guide it has a "Show them in the text" link (`?lens=changes`) and a stable ID, `guide-what-changed`, under the reserved prefix.
   - It also appears in Word and in the reading copy, not only the guide.
5. **Rail title:** in the front section the rail's title is "Overview", and it lists Executive Summary, What changed (when present), and Scope.
6. **The build also fails on the C2 errors,** not just the content check: missing files in a Topic Reference, the retired file, a summary over 650 words, or a malformed Scope. This follows D3 ("the build fails above 650") and D5 ("no compatibility mode").
7. **Who must have the front files:** only projects with `"documentType": "Topic Reference"`. Any project that has them gets them checked, as the fixture shows.
8. **Word count:** code blocks are not counted either, alongside headings, the status notice, and HTML comments.
9. **New error codes:** `SCOPE_HEADING` and `SCOPE_SECTION` for Scope structure errors. `SUMMARY_LONG` is used both as the warning (over 550) and as the error (over 650).
10. **Reading-copy notice:** the status notice becomes a quote, because GitHub shows pandoc's `:::` fences as text.
11. **Word "What changed"** is a Heading 1 placed before the Scope heading. `insert_word_infographic.py` then puts the figure between it and the Scope, which reproduces the guide's order.
12. **Manifest counts:** `changeMarkers` and `feedbackMarkers` count markers shown in the build. A `rows=OQ-1,OQ-2` marker counts once, though it covers two rows.

## 4. Deviations, and notes on the fixture's reading copy

- **A2 versus the build:** the codes `SUMMARY_MISSING`, `SCOPE_MISSING`, and `RETIRED_STATUS_AND_SCOPE` are errors. A2 lists them as warning codes, but because they fail the build they never reach a built guide's manifest. `check_content.py` prints each with its code (`[CODE] file: message`).
- **The skeleton's `AGENTS.md`** (the other agent's file) still says not to add summaries. It needs a line for the Executive Summary exception and one on change markers. `guidance/Conventions.md` already has the exception.
- **The `SCOPE_STATUS` fragments** changed from a block quote to plain text, because they now sit inside `::: {.status-notice}`.
- **Report filename:** the requested path ended in `.m`; I used `.md`.
- **Reading-copy diff (fixture):** I reviewed it. Changes:
  - The front section now leads, with the status notice as a quote.
  - One quoted marker note in the summary, then "What changed in v0.2.0" (five links, feedback first), then the Scope.
  - The Detail chapter gains its four notes, including "(FX-1)" and "(FX-2)" on the rows.
  - Everything else is unchanged.

## 5. Validation

**`validate.ps1`** (`powershell -File validate.ps1`): **exit 0**, "Repository validation passed."
- `Ran 137 tests … OK`, up from 119: +21 in `test_front_and_markers.py`, −3 sample-marker tests, and updated assertions elsewhere.
- **Browser check:** passed with the full 65-second refresh test. Its summary line now starts "Front section (banner, summary, What changed, scope cards, rail) and annotations panel …".
- **First full run failed** on the example PowerPoint build: `templates/powerpoint/example-*.json` cited the fixture's old `content/00-summary.md`. I fixed the sources and the rerun passed.
- **Port 8765** is also used by an unrelated PHP dev server bound to `localhost` (not the other agent's validation). The check binds 127.0.0.1 and runs alongside it.

**`tests/test_front_and_markers.py`** covers:
- **The parser:** blocks, headings, rows, and multi-line notes; nine errors, each with its message.
- **The version rule:** release labels, workspaces, and a real Git repository (tag at HEAD, tag plus one, a subfolder).
- **The reading copy:** quoted notes, hidden markers leaving no gap, and the fixture's What changed and notice.
- **The C2 checks:** word count exclusions; missing files only in a Topic Reference; the 149/150/550/551/651 limits; Scope headings, empty lists, and unlinked items; the retired file's migration message; coded warnings in the content check.
- **The guide build:** placement of all five fixture markers; front order and navigation; What changed order; manifest counts; old markers left out under a later version; build failures on a bad `rows=`, a trailing marker, and a 700-word summary.
- **Word placement:** before the Scope heading, with the bookmark inside or before the heading; the fallback without a Scope.
- **The Lua filter** (Quarto installed): notes and What changed with the current version, none with a later version, the Status Notice style, `gridSpan`, and no raw markers.

**End to end, real content** (scratch copy of Immunization CDS; the project's `git status` is clean before and after):
- **Migration:** 1,114 words of `00-status-and-scope.md` became a 200-word Executive Summary, a Scope, and a new "Background" chapter. Markers: one on the summary, a feedback block (`requester-responsibility`), two sections (`capability-discovery`, and `target-disease` as feedback), and rows `WD-9` and `OQ-13` (feedback).
- **First migration attempt:** it failed the build with "duplicate id value(s): 'in-scope', 'out-of-scope'". My script had left the old scope sections in Background; the build's duplicate-ID check caught it.
- **Built with v0.4.0:** the content check passed. The guide resolved all six markers: chapters 5, appendices 1, changeMarkers 6, feedbackMarkers 3.
- **Word** (full `build.ps1` sequence): the headings run Executive Summary, What changed in v0.4.0, infographic, Scope, then the chapters, with six notes and the scope table. While checking this I found and fixed the placement: Quarto writes the heading bookmark before the paragraph, not inside it.
- **Against the mock:** 5 of 5 checks passed (front not in the section bar, the Overview rail, the front order, six What changed items with feedback first, Changes count 6).
- **Local InteropHub:**
  - Uploaded to a new label of mine, `v0.4.0-frontcheck` on `guide-hosted-test`.
  - Checked as the admin (an author) and as `reader.guide-test@example.invalid`: 12 of 12 passed. Both see the front order, no front links in the section bar, six markers with three feedback wanted, and the tab header on one line ("Comments 13", 19 px tall). The author has flag buttons and the reader doesn't. The reader's Changes tab lists six.
  - A before/after comparison of `es_guide_label` and the uploads shows only my new upload. No other label changed.
  - The temporary token (57) was revoked (the API returns 401) and deleted.

## 6. Screenshots and artifacts

All in `C:\dev\writing\content-publishing-templates\output\v0.22-front\` (git-ignored):

| File | Shows |
|---|---|
| `icds-1-front.png` | Real guide: status banner, Executive Summary, Overview rail, section bar starting at Background |
| `icds-2-what-changed.png` | What changed in v0.4.0, feedback first, then the infographic |
| `icds-3-infographic-scope.png` | Scope cards: In scope and Out of scope side by side, Not yet decided beneath |
| `icds-4-changes-lens.png` | Changes lens on a feedback-wanted section |
| `icds-5-review-lens.png` | Review lens with a flag and a feedback-wanted block |
| `icds-6-decisions-rows.png` | Row markers on WD-9 and OQ-13 |
| `icds-7-front-narrow.png`, `icds-8-scope-narrow.png` | 420 px: front section and stacked scope cards |
| `hub-1-front-author.png` … `hub-4-comments-tab-author.png` | The same guide on local InteropHub, author and reader; tab header fix |
| `front-1-scope.png` | Fixture scope cards (browser check) |
| `wide-*.png`, `narrow-*.png`, `modes-*.png` | Browser-check screenshots of the panel on the migrated fixture |
| `icds-word.docx` | The real guide's Word document: open it to see the front order, the notes, and the scope table |
| `icds-reading-copy.md` | The real guide's reading copy |

## 7. Migrating an existing project to the front section (for the CHANGELOG)

Upgrade impact: **content**. For each Topic Reference:

1. Move `process/` to v0.22.0.
2. **Create `content/00-executive-summary.md`:**
   - `# Executive Summary`;
   - then a `::: {.status-notice}` … `:::` block holding the status text from `00-status-and-scope.md`, without its `> ` quote marks;
   - then the old "In brief" text, expanded for a reader who reads nothing else to 150–550 words (the build fails above 650).
3. **Create `content/00-scope.md`:**
   - `# Scope` and the old Purpose as one sentence;
   - `## In scope`, the old "What this project covers";
   - `## Out of scope`, the old "does not cover". Each item gets a link to where it is handled, or "(not covered by any current topic)".
   - Optionally `## Not yet decided`, each item linked to its open question or working decision. No other headings.
4. **Move anything else** from the old file (use cases, background, related work) into a chapter. Keep its heading IDs and anchors, so comments and links stay attached.
5. **Delete `content/00-status-and-scope.md`.** In the assembly `.qmd`, replace its include with the two new includes, first. Update `content/README.md`.
6. **`guide.json`:** remove `status-and-scope` from `navLabels` (add a label for any new chapter).
7. **Fix links and references** to the old file (the content check lists broken links) and `content/infographic.yml` refs to its headings, such as `status-and-scope`, `purpose`, and `what-this-project-covers`.
8. **`_quarto.yml`:** under `format: docx:`, add
   ```yaml
       filters:
         - process/templates/word/topic-reference.lua
   ```
9. **`build.ps1`:** before `quarto render`, add
   ```powershell
   $changeVersion = & $python.Source .\process\tools\change_markers.py --current-version
   ```
   and change the render to `& $quarto.Source render -M "change-version:$changeVersion"`, as in the skeleton.
10. **With the presentation option,** change `slides.json` sources that cite `content/00-status-and-scope.md`.
11. **Optionally,** mark what changed in this version with `<!-- changed vX.Y.Z[ feedback][ rows=…]: note -->`.
12. **Rebuild and publish:** run `python process/tools/build_core_markdown.py --assembly <Project>.qmd`, `validate.ps1`, and `build.ps1`. Fix errors and review warnings, then publish, and confirm the guide is current on InteropHub's status page.

## 8. Known gaps

- **Reading copy after a release:** on the first commit after tagging, the release's markers become stale. The reading copy then no longer matches until it is regenerated, so `--check` fails until the author rebuilds and deletes the stale markers. This follows D2 ("stop showing once the version moves on"), but authors should expect it.
- **Marker position:** markers must be top-level block lines. A marker indented inside a list item is not seen by Word or the guide, and the content check doesn't flag it.
- **Word "What changed"** entries are not links.
- **Word infographic placement** finds the Scope by its section ID `scope`. A project that gives its Scope heading another explicit ID gets the fallback: before the first heading.
- **The skeleton's `AGENTS.md`** needs the Executive Summary exception and a change-marker note (section 4). It is the other agent's file.
- **The other agent's TopicReference.md work:** my changes are in "What every Topic Reference contains", two new sections before "Primary infographic", and "Releases and status". A merge with "Becoming an author" should be clean, but it is unchecked.
- **No CHANGELOG entry or release records**, as instructed. v0.22.0 needs them, with upgrade impact `content` and the steps in section 7.
- **Left in the local database:** the upload `v0.4.0-frontcheck` on `guide-hosted-test`.
- **The guide's front section** shows the status notice's blocks as commentable in the "Start of document" area. That's harmless, but it is a new area for comments.
