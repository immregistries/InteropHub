# Topic Reference Author Breadcrumbs: Templates Report

**Plan:** `topic-reference-author-onboarding.md` (A1 to A7), templates side. **Date:** 2026-11-18.
**Repository:** `content-publishing-templates`, worktree `author-breadcrumbs` (branch `author-breadcrumbs`, from `bc331fb`).
**State:** Everything is in the working tree. Nothing is committed, pushed, or tagged. `VERSION`, `CHANGELOG.md`, and `process-releases.json` are untouched. `validate.ps1` passes.
**Built against:** InteropHub 0.12.0 contract: Section 2 (`help`), 2.1 (help page anchors), 3.7 (`GET /api/token`), and 7.5 (labels).

## 1. Files changed and why

### New

| File | Why |
|---|---|
| `templates/topic-reference/profiles/public/fragments/AGENTS_PUBLISHING.txt` | The "Publishing to InteropHub" section for public projects: the GitHub Pages workflow, `--settings-only`, and the `gh secret set` step. |
| `templates/topic-reference/profiles/private/fragments/AGENTS_PUBLISHING.txt` | The same section for private Git projects. It covers both `hosting` values: an `interophub` upload, and a `local` guide's `--manifest-only`. |
| `templates/topic-reference/profiles/private-workspace/fragments/AGENTS_PUBLISHING.txt` | The same section for a private project kept in a workspace: the environment variable only, with no secret or workflow. It covers raising `version`, uploading, and the hand-upload fallback when a firewall blocks the API. |
| `templates/topic-reference/profiles/workspace/fragments/AGENTS_PUBLISHING.txt` | Workspace Topic References: not published, no token, so don't ask for one. Every profile must define the same fragments. |

### Changed

| File | Why |
|---|---|
| `tools/publish_guide_to_hub.py` | `--check-token`; the 14-day expiry warning before an upload or `--manifest-only`; the server's `help` link on every error; plain explanations for `comments_closed`, `insufficient_scope` (names the scope), `forbidden` (must be a topic editor), and `server_error`; the HTML (firewall) case; the missing-token message with `#create-a-token`; and `--settings-only` (decision D1). All requests now go through one `call()` helper. The guide argument is optional for `--check-token` and `--settings-only`. |
| `templates/topic-reference/project/AGENTS.md` | A new `## Publishing to InteropHub` section, after Validation, filled by `{{AGENTS_PUBLISHING}}`. |
| `tools/new_topic_reference.py` | `HUB_URL` is now set for every Standing profile (`--hub`, or the production hub), not only public, because the private fragments name the hub. After creating a Standing project, it prints one line pointing to AGENTS.md and the help page. |
| `templates/topic-reference/profiles/{public,private,private-workspace}/fragments/README_PUBLISHING.txt` | The project README's publishing section adds: where the token lives, the help page link, `--check-token`, `--display` and `--comment-mode`, and a pointer to AGENTS.md. |
| `guidance/TopicReference.md` | New sections **Becoming an author** and **Version display and comment modes**, placed after "Saving the build manifest". "Guide hosting" and "Saving the build manifest" lose their `$env:INTEROPHUB_TOKEN = "<token>"` lines (decision D4). "Starting a Standing Topic Reference" steps 5 and 6 link to Becoming an author. Nothing in the front section was touched. |
| `guidance/Process.md` | Step 11 ("Render and release"): check the token, then choose display and comment mode, with links to the two new sections. |
| `README.md` | The tool list shows `--check-token` and `--settings-only`. |
| `tests/mock_hub.py` | `GET /api/token` (contract 3.7 shape, `Cache-Control: no-store`, 405 for other methods). `help` on every error, with anchors as in contract 2.1. `requiredScope` and the scope in `WWW-Authenticate` for `insufficient_scope`. Contract wording for `invalid_token` and `forbidden`. Expired tokens are refused. Two switches: `state.firewall` (HTML 403 for every `/api/` call) and `state.token_endpoint = False` (HTML 404 for `/api/token`, as an older hub answers). |
| `tests/test_publish_guide_to_hub.py` | The shared setup moved into a `HubToolCase` base class. New `TokenAndHelpTest` (11 tests). |
| `tests/test_mock_hub.py` | New `MockTokenEndpointTest` (3 tests): response shape, no token or email in the body, a reader's `guides: []`, a guide token, 401/405/403/404 bodies with `help`. |
| `tests/test_new_topic_reference.py` | New `PublishingInstructions` (4 tests): the section in each profile, with the right hub, topic link, commands, and relay text. Workspaces get no token text. |
| `tests/README.md` | Documents the mock's token endpoint, the `help` field, and the two switches. |

## 2. AGENTS.md as built

`templates/topic-reference/project/AGENTS.md` ends with:

```markdown
## Publishing to InteropHub

{{AGENTS_PUBLISHING}}
```

### Public project, as generated (`--visibility public --topic 7 --topic-name "Sample Topic"`)

````markdown
## Publishing to InteropHub

InteropHub (https://informatics.immregistries.org/hub) links this guide from its topic and keeps its
comments. A guide is not published until InteropHub has saved its build
manifest.

- **The token.** Every call to InteropHub uses a personal access token in
  `INTEROPHUB_TOKEN`: an environment variable on the author's machine, and a
  repository secret of the same name for the publishing workflow. Never
  print, log, or commit it, and never ask the author to paste it into the
  conversation.
- **First call.** Check the token, and stop to relay a step below if it
  reports a problem:

  ```powershell
  python process/tools/publish_guide_to_hub.py --check-token --hub https://informatics.immregistries.org/hub
  ```

- **Publishing.** Pushing to `main` publishes `/main/` on GitHub Pages, and
  pushing a `vX.Y.Z` tag publishes that version and `/latest/`. The
  `publish-guide.yml` workflow then saves the build manifest.
- **Version settings.** Only when the author asks, set how InteropHub shows a
  published release:

  ```powershell
  python process/tools/publish_guide_to_hub.py --settings-only --hub https://informatics.immregistries.org/hub `
      --label v0.4.0 --display current --comment-mode release
  ```

  `--display` is `current` (the one version readers are pointed to),
  `listed`, `unlisted` (the default), `authors_only`, or `retired`.
  `--comment-mode` is `open` (the default), `release` (only comments made on or
  before this release), or `closed`.

Only the author can do these steps. Pass them on as written:

- No token, or it is expired or lacks `topics:write`: "Please create a
  personal access token on your InteropHub account page
  (https://informatics.immregistries.org/hub/account, Access tokens) with the Author preset. Set it as the
  INTEROPHUB_TOKEN environment variable yourself, then start me again from a
  new terminal. Please don't paste it into this chat."
- The workflow stops for want of the secret: "Please run
  `gh secret set INTEROPHUB_TOKEN` in this repository and paste the token
  when gh asks for it."
- This guide is not among the account's guides: "Please ask the champions
  of the topic Sample Topic (https://informatics.immregistries.org/hub/es/topic/7) or its space admin to make you
  an editor of the topic. Then register this guide on the topic's guide
  settings page if it is not registered yet."

Errors from the tool carry a link to their entry on the help page for
authors and their agents: https://informatics.immregistries.org/hub/help/topic-reference-authors.
````

### Private project (Git), fragment source

````markdown
InteropHub ({{HUB_URL}}) keeps this guide's comments when `guide.json` has
`"hosting": "interophub"`, and hosts it for the topic's readers. A guide is
not published until InteropHub has saved its build manifest.

- **The token.** (as public)
- **First call.** (as public)
- **Publishing**, by `hosting` in `guide.json`:
  - `interophub`: the publishing workflow uploads `main` on a push to
    `main`, and the tag and `latest` for a `vX.Y.Z` tag. To upload by hand:

    ```powershell
    python process/tools/publish_guide_to_hub.py output/guide/index.html `
        --label v0.4.0 --label latest
    ```

  - `local`: there is no workflow, and the guide is shared only with people
    who may see the topic. When releasing, save its build manifest:

    ```powershell
    python process/tools/publish_guide_to_hub.py output/guide/index.html `
        --manifest-only --hub {{HUB_URL}} --label v0.4.0
    ```

- **Version settings.** Only when the author asks, add `--display` and
  `--comment-mode` to either command to set how InteropHub shows the release,
  or set them on a release already published with
  `--settings-only --hub {{HUB_URL}} --label v0.4.0` and no guide file.
  (Values as public.)

Only the author can do these steps. (The same three relay items as public;
the second says "The workflow fails for want of the secret".)

Errors from the tool carry a link … {{HUB_URL}}/help/topic-reference-authors.
````

### Private project kept in a workspace, fragment source

````markdown
This guide is published only by uploading it to InteropHub ({{HUB_URL}}),
which hosts it for the topic's readers and keeps its comments. The upload
carries the build manifest, which InteropHub must save before the guide
counts as published.

- **The token.** Every call to InteropHub uses a personal access token in
  the `INTEROPHUB_TOKEN` environment variable on the author's machine. This
  project has no repository, secret, or workflow. Never print, log, or save
  the token in this folder, and never ask the author to paste it into the
  conversation.
- **First call.** … `python process/tools/publish_guide_to_hub.py --check-token`
  (guide.json names the hub).
- **Publishing.** Raise `version` in `guide.json` (for example from `v0.1.0`
  to `v0.2.0`), run `build.ps1`, then upload with that version:
  `… output/guide/index.html --label v0.2.0 --label latest`.
  If the hub answers with an HTML page instead of JSON, something in front
  of it stopped the upload; the author uploads the guide by hand in
  InteropHub instead.
- **Version settings.** As private, with `--settings-only --label v0.2.0`.

Only the author can do these steps: the token item and the topic-editor
item, as public (no `gh secret` item).

Errors from the tool carry a link … {{HUB_URL}}/help/topic-reference-authors.
````

### Workspace Topic Reference

```markdown
A Workspace Topic Reference is not published to InteropHub and has no
InteropHub topic, so it needs no access token. Do not ask the author for one.
Publishing begins when the workspace is promoted to a Standing Topic
Reference; see "Promoting a Workspace Topic Reference" in
`process/guidance/TopicReference.md`.
```

The full fragment texts are in the four `AGENTS_PUBLISHING.txt` files.

## 3. The tool, as built

`--check-token` output against local InteropHub, run as the test editor (`author.guide-test@example.invalid`) with an Author token:

```text
Account: Guide Author (user 110)
Token: personal token "templates check-token (author)", scopes: comments, topics:write
Expires: 2026-12-18T14:19:55.000Z (30 days left)
Guides this account can publish: contextual-conditions, guide-hosted-test, guide-private-test
This guide, guide-hosted-test: registered, hosting HUB; upload it with --label.
Help for agents: http://localhost:8080/hub/help/topic-reference-authors#if-you-are-an-agent
```

- **Exit code:** `0` only when the token has `topics:write` and this guide's document key is listed. Otherwise `1`, with what to ask the author and a help link on stderr:
  - no `topics:write`: `#create-a-token`;
  - key not listed: `#who-can-author`, covering both "not registered" and "not an editor".
- **Document key:** from `--document`, `comments.document`, or `id`. If there is none, or no `guide.json` at all (with `--hub`), it still reports the token.
- **Hosting hint:** for a guide the token can publish, it says which command fits (`--label` for HUB, `--manifest-only` for EXTERNAL).

An error, from a run with a `comments`-only token against local InteropHub:

```text
latest settings: 403 insufficient_scope. The token lacks the topics:write scope. Ask the author to create a personal access token with the Author preset (comments and topics:write) and set it as INTEROPHUB_TOKEN.
  InteropHub: The access token does not include the topics:write scope, which this request needs. Ask the author to create a personal access token with topics:write on their InteropHub account page.
  Help: http://localhost:8080/hub/help/topic-reference-authors#troubleshooting-insufficient_scope
```

An HTML answer, as produced against the mock's firewall switch:

```text
latest: 403 from POST /api/guide/document/versions/latest, as an HTML page instead of InteropHub's JSON. Something in front of InteropHub, such as a firewall, stopped the request before it reached the hub. Ask the author to report the status (403), the time (2026-11-18 14:05:12 UTC), and the endpoint (POST {hub}/api/guide/document/versions/latest) to the hub's administrators.
  Help: {hub}/help/topic-reference-authors#troubleshooting-html-response
```

## 4. Decisions

- **D1. Added `--settings-only`.** A public project publishes through its workflow, so without this the tool had no way to make a release Current or set its comment mode. The alternatives were a hand-written `curl` PATCH, or re-sending a locally built manifest with `--manifest-only --display …`. `--settings-only --label X --display … --comment-mode …` sends no guide and calls only `PATCH …/labels/{label}`. It needs exactly one `--label`, and at least one of `--display` and `--comment-mode`. It is mutually exclusive with `--manifest-only` and `--check-token`.
- **D2. The expiry pre-check is silent on failure.** Before an upload or `--manifest-only`, the tool calls `GET /api/token` only to warn at 14 days or fewer. Any failure is left for the publishing request itself to report: a 404 from an older hub, a 401, or an HTML answer. That keeps one error per cause. `--check-token` treats any 404 as an older hub, whatever the body (Tomcat's 404 is HTML), so it is not mistaken for a firewall.
- **D3. Help links:**
  - **JSON errors:** the tool prints the server's `help` only. A hub older than 0.12.0 sends none, and none is invented, because those hubs have no help page.
  - **Built by the tool:** `#create-a-token` (missing token, expiry warning, missing `topics:write`), `#who-can-author` (guide not listed), and `#troubleshooting-html-response` (HTML answer), as the plan specifies.
- **D4. No token values in guidance examples.** The `$env:INTEROPHUB_TOKEN = "<personal access token>"` lines in TopicReference.md were removed. An agent copying them would ask for the token. The guidance says where the token goes and defers to the help page's `#where-the-token-goes` for the shell lines.
- **D5. Never-rules in the agent's words.** A7 is written for the agent: never print, log, or commit the token, and never ask the author to paste it. The relay text asks the author to set the variable themselves and restart the agent from a new terminal, which `setx` needs.
- **D6. Each profile fragment holds the whole section.** The shared rules (token, first call, relay text) are repeated in the three InteropHub profiles rather than split between skeleton and fragment. Otherwise the Workspace profile would carry token rules that don't apply to it. `PublishingInstructions` checks that the three stay in step.
- **D7. `HUB_URL` for every Standing profile.** Private projects now get it too (`--hub`, else production). The private `local` command and every help link need it. Public projects are unchanged, since `--hub` is refused for them.
- **D8. Private fragment avoids the workflow's file name.** One private fragment serves both `hosting` values, and a local project has no `publish-guide.yml`. The existing test that keeps public-only phrases out of private projects caught this.
- **D9. Exit status:** `--check-token` exits `1` when the token cannot publish this guide, so a script or agent can branch on it.
- **D10. Mock 404 for an older hub is HTML,** matching what Tomcat sends for an unmapped path.

## 5. Validation

| Run | Result |
|---|---|
| Unit tests before changes | 119 run, OK |
| `validate.ps1` after changes | **Passed.** 137 unit tests OK (18 new); fixture reading copy, content checks, fixture guide build, headless browser check (annotations panel and guide comments, including comment modes), new-project checks for the public, private, and workspace profiles, infographic export, and PowerPoint builds all passed. |

Ports 8765 and 8766 were busy (another validation) on the first check. They were free when I ran `validate.ps1`, except for an unrelated PHP server on `[::1]:8765`.

**Check against local InteropHub** (`http://localhost:8080/hub`, 0.12.0):
- Every anchor the tool and fragments link to exists on the help page: `#who-can-author`, `#create-a-token`, `#if-you-are-an-agent`, `#troubleshooting-<code>`, `#troubleshooting-html-response`.
- **Without a token, and with a bogus one:** the missing-token message, and `401 invalid_token` with the server's help link.
- **Signed in by dev magic link** as `author.guide-test@example.invalid`, I created two 30-day tokens: Author preset, and `comments` only. Each was written straight to a scratch file and never printed.
- **Runs:**
  - `--check-token`, Author token: exit 0 (Section 3).
  - an unregistered key: exit 1, `#who-can-author`.
  - the `comments` token: exit 1, "lacks topics:write".
  - `--settings-only` with the `comments` token: 403 `insufficient_scope` with help, and no label changed.
- No output contained either token.
- **Cleanup:**
  - revoked exactly those two tokens (ids 55 and 56, matched by label); both now return 401 on `/api/token`;
  - deleted the token files and cookie jar;
  - no other token, label, upload, or guide setting was touched.

## 6. Upgrade steps for existing projects (for the CHANGELOG)

Impact: **config**. No rebuild is needed for this alone; guide output is unchanged.

1. Move `process/` to the release.
2. Copy the `## Publishing to InteropHub` section into the project's `AGENTS.md`, after "Validation", from `templates/topic-reference/profiles/<profile>/fragments/AGENTS_PUBLISHING.txt`. Replace:
   - `{{HUB_URL}}`: the hub, such as `https://informatics.immregistries.org/hub`, or `comments.hub` in `guide.json`;
   - `{{TOPIC_NAME}}` and `{{TOPIC_URL}}`: the InteropHub topic and its page.

   The profile is `public`, `private`, `private-workspace` (private, kept in a shared folder), or `workspace`.
3. Optionally, append the new paragraph of the profile's `README_PUBLISHING.txt` to the README's publishing section, with the same replacements.
4. Remove any `$env:INTEROPHUB_TOKEN = "<…>"` lines a project copied into its own docs.
5. Each author runs `python process/tools/publish_guide_to_hub.py --check-token` (with `--hub` when `guide.json` doesn't name one). If it reports a problem, they fix the token or their editor role before the next release.

Suggested CHANGELOG lines:
- **Agent breadcrumbs for authors:**
  - The project `AGENTS.md` gains "Publishing to InteropHub": where the token lives, the never-rules, the first call, the publishing commands for the project's hosting with `--display` and `--comment-mode`, the steps only the author can take in words to pass on, and the help page link.
  - `new_topic_reference.py` points to it.
- **`publish_guide_to_hub.py`:**
  - `--check-token` reports the account, scopes, expiry, and whether the token can publish this guide (`GET /api/token`, InteropHub 0.12.0).
  - Uploads and `--manifest-only` warn when the token expires within 14 days.
  - Every error shows InteropHub's `help` link and a plain explanation, including `comments_closed`, `insufficient_scope` (with the scope), and `forbidden` (must be a topic editor). A missing token points to `#create-a-token`.
  - An HTML answer is reported as a firewall, with what to report and `#troubleshooting-html-response`.
  - `--settings-only` sets a published label's display state and comment mode without sending a guide.
- **Guidance:** TopicReference.md gains "Becoming an author" and "Version display and comment modes". Process.md step 11 and the README publishing fragments match.
- **Tests:** `tests/mock_hub.py` serves `GET /api/token`, adds `help` to every error, and can stand in for a firewall or a hub older than `/api/token`.

## 7. Notes for InteropHub

- **`GET /api/token` on a comments-only token:** it lists guides with `canPublish: false`, as the contract says. The tool then reports "this token cannot publish it" for the guide, instead of a hosting hint.
- **Production check:** item 12 of the InteropHub report still applies. Once `curl -i https://informatics.immregistries.org/hub/api/token` returns the JSON 401, `--check-token` works in production. Until then, an HTML answer there is reported as a firewall, which is also the right instruction.
