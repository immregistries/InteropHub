# InteropHub MCP Server: User Guide

InteropHub runs a remote MCP server so an AI agent (Claude Code, or another MCP client) can work with InteropHub directly. Nothing is installed: the client connects over HTTP with your personal access token.

The public help page for agents, `/help/topic-reference-authors`, covers the same ground for the HTTP API; its "Topics, and the MCP server" section is the short version of this guide.

## 1. Connect

1. In InteropHub, open **Account**, and under **Access tokens** create a token. The **Author** preset (`comments`, `topics:write`) covers everything here. `topics:read` alone is enough to read topics.
2. Put the token in the `INTEROPHUB_TOKEN` environment variable. Don't paste it into a chat.
3. Add the server to Claude Code:

   ```
   claude mcp add --transport http interophub https://informatics.immregistries.org/hub/mcp \
     --header "Authorization: Bearer $INTEROPHUB_TOKEN"
   ```

   For a local development hub, use `http://localhost:8080/hub/mcp`.

The server speaks MCP streamable HTTP (protocol versions 2025-03-26, 2025-06-18, 2025-11-25) and answers with plain JSON, without SSE streams. Sessions last 12 hours and are kept in memory, so a redeploy of InteropHub ends them; clients start a new session on their own.

A tool the token's scopes don't cover returns an error result with `"error": "insufficient_scope"`. Other errors come back as tool results with `isError: true` and the same JSON body the HTTP API returns (`error`, `status`, `field`, `message`, and for a conflict `current`).

## 2. Topic tools

| Tool | Scope | HTTP equivalent |
|---|---|---|
| `list_topic_spaces()` | `topics:read` | `GET /api/topic-spaces` |
| `get_topic_space(space)` | `topics:read` | `GET /api/topic-spaces/{spaceCode}` |
| `list_topics(space, status?, query?, updated_since?)` | `topics:read` | `GET /api/topic-spaces/{spaceCode}/topics?status=&q=&updatedSince=` |
| `get_topic(topic)` | `topics:read` | `GET /api/topics/{topicCode or topicId}` |
| `update_topic(topic, expected_updated_at, fields, dry_run?)` | `topics:write` | `PATCH /api/topics/{topicCode or topicId}?dryRun=` |
| `create_topic(space, topic_code, topic_name, fields?, dry_run?)` | `topics:write` | `POST /api/topic-spaces/{spaceCode}/topics?dryRun=` |

Each tool calls the same service (`TopicApiService`) as its HTTP endpoint, so the answers are the same. Design: `docs/tasks/topic-mcp-tools.md`.

- **Who may do what.** Anyone who can see a space can read its topics. A topic's editors (its champions and support subscribers, the admins of its space, and global admins) may update it. Only admins of a space may create topics in it, and only while the space is active. `list_topic_spaces` shows `canCreateTopics` per space; `GET /api/token` lists the same spaces as `canCreateTopicsIn`.
- **Topics are found by code or ID.** `topic` accepts the `topicCode` or the numeric `topicId` (the number in `/es/topic/{id}` and in a guide's `guide.json`). Every topic in an answer carries both.
- **Fields.** `topicName`, `topicSummary` (at most 300 characters), `description`, `searchKeywords`, `topicEmoji`, `neighborhoods` (a list of names that replaces the whole set), `stage`, `path`, `status` (`ACTIVE`, `ARCHIVED`, `RETIRED`), `policyStatus`, `topicType`, `confluenceUrl`. Stage, path, and neighborhood are names from `get_topic_space`, matched ignoring case. In an update, a field left out is unchanged and a field sent as `null` is cleared; `topicName` and `status` cannot be cleared. Priorities, the topic's space, its code, meetings, followers, and resources are not part of the API.
- **Conflict check.** `update_topic` needs `expected_updated_at`, the `updatedAt` from the last read. If someone has changed the topic since, the update is refused with `conflict` and the current topic.
- **Dry run.** With `dry_run: true` every check runs and the answer shows the topic as it would be saved and the field-by-field `changes`, but nothing is saved.
- **Read-only extras on `get_topic`.** `editors` (display names and role, never email addresses), `relationships` to other topics you can see (type, direction, and the other topic's code, ID, and name; these are curated in the periodic relationship review, not through the API), and `topicReferences` (guides registered on the topic).
- **Record.** Every create and update is written to `es_topic_change` with source `API`, the account, and the token used.

### Rules the tool descriptions give the agent

- Call `get_topic_space` before creating or editing, and use only the names it returns.
- Search with `list_topics(query=…)` before creating, and report likely duplicates instead of creating another topic.
- Propose a `topicCode` in the style of the space's existing codes and confirm it with the user.
- Dry-run first and get the user's agreement before creating a topic or changing a topic's name, status, or stage.
- After a conflict, show the user what changed, re-read, and retry only with their agreement.

## 3. Example: create a topic

> **User:** Add an idea to the Opportunity Nursery for a national directory of vaccination sites.

1. `list_topic_spaces()`: `aira-opportunity-nursery` shows `canCreateTopics: true`.
2. `get_topic_space(space="aira-opportunity-nursery")`: stages `New Seedlings`, `Growing Ideas`, `Ready for Review`, `Directed Next Steps`; paths `Keep Growing`, `Cultivate inside AIRA`, and so on. Existing codes are upper case with hyphens.
3. `list_topics(space="aira-opportunity-nursery", query="vaccination site")`: no matches, so it is not a duplicate. (Had there been one, the agent would show it to the user and stop.)
4. The agent proposes `NATIONAL-VACCINATION-SITE-DIRECTORY`, a name, a summary, stage `New Seedlings`, and path `Keep Growing`. The user agrees.
5. `create_topic(space="aira-opportunity-nursery", topic_code="NATIONAL-VACCINATION-SITE-DIRECTORY", topic_name="National Vaccination Site Directory", fields={"topicSummary": "…", "stage": "New Seedlings", "path": "Keep Growing", "topicEmoji": "📍"}, dry_run=true)`: the answer shows the topic as it would be saved and every field set. The agent shows it to the user.
6. On the user's OK, the same call with `dry_run=false` creates it and returns `topicId` and `url`.

## 4. Example: set up a new Topic Reference

> **User:** Start a Topic Reference for the vaccination site directory idea.

1. `list_topics(space="aira-opportunity-nursery", query="site directory")` finds the topic, or it is created as in Section 3.
2. Optionally, `get_topic(topic="NATIONAL-VACCINATION-SITE-DIRECTORY")`, then `update_topic` with the `updatedAt` it returned to refine the summary or description (dry run first).
3. The agent creates the repository from `content-publishing-templates` (`new_topic_reference.py --hosting interophub --hub …`).
4. It registers the guide with `POST /api/guides` (HTTP; the guide tools come with the rest of the MCP server), dry run first, using the topic code and `hosting: HUB`.
5. It writes the topic's `topicId` and the `comments` setting into the repository's `guide.json`, builds the guide, and publishes it with `publish_guide_to_hub.py`.
6. For the guide's "Related Work" chapter, `get_topic` lists the topic's current `relationships`.

## 5. Not yet on the MCP server

The guide registration, hosting, and comment operations are HTTP-only for now (see the help page). They join the MCP server as stream H4 of `docs/tasks/topic-reference-comments-workstreams.md`, calling the same services as their HTTP endpoints.
