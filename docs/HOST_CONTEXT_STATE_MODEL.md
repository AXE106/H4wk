# Host Context and State Model

This refactor makes `stores/workbench.ts` the single owner of selected-host context, host inventory snapshots, and active SSH-session indexes. It does not change backend APIs or persistence formats for server-side data.

## State ownership

| State | Owner | Meaning |
| --- | --- | --- |
| `selectedHostId` | Workbench store | Host currently selected/focused by the user. |
| `selectedSessionUuid` | Workbench store | The selected host's active SSH session, if one is selected. |
| `hostsById` | Workbench store | Normalized host records used by navigation and host pickers. |
| `hostContextById` | Workbench store | Small host identity/status snapshot retained for open workspaces if a host is temporarily absent from the current inventory page. |
| `sessionsByHostId` | Workbench store | Active SSH sessions grouped by host ID. |
| `sessionsKnown` | Workbench store | Whether the session inventory has been fetched successfully. An empty list is authoritative only after this becomes true. |
| `target` | Derived | Read model assembled from the selected host, its latest host record/snapshot, and selected session. It must not be assigned directly. |
| `selectedHostDetails` | Derived | Full host record for the selected host, or `null` while details are not loaded. |
| `activeWorkspaceHostId` | Derived | Host ID that owns the active host workspace; global/home workspaces have no host owner. |
| `targetWorkspaceActive` | Derived | True only when the selected target and visible host workspace refer to the same host. |

`WorkbenchWorkspace.hostId` identifies the host that owns a workspace. It is not a second selected-host state. `PageTab.hostId` binds a page to the resource it was opened for; this is intentionally stable even when the sidebar selection changes. Page tabs no longer copy `hostName`; their display title is refreshed from the central host record. `PageTab.sessionUuid` is terminal-page resource identity, not the global selected-session state.

## Selection versus opening

- Single-clicking a host calls `selectHostContext()`. It updates focus only; it does not switch workspaces.
- Double-clicking or choosing Open calls `openHostWorkspace()`. It updates focus and activates that host's workspace as one operation.
- Activating a host workspace restores that workspace's host context through `syncTargetFromWorkspace()`.
- Activating the Home workspace clears the selected host, so returning Home reliably returns to the start page. Activating other global workspaces preserves the last selected host for workflows such as task creation, while host-only toolbar actions remain unavailable unless `targetWorkspaceActive` is true.
- Opening a host-bound page goes through `openPage()`, which selects the page's host and activates the matching host workspace.

## Session consistency

All active sessions are indexed by host ID. `selectHostContext()` validates a requested session against the index once session inventory is known. Before the first successful session fetch, an explicit session ID can be retained temporarily (for example, when restoring a route); a later successful refresh reconciles it.

A failed session request is not treated as an empty result. `HostTreePanel` passes `undefined` when its session request fails or the user lacks `session:view`, preserving the last known session index. A successful empty response is authoritative and clears a stale selected session. Explicit IDs returned by a just-created or reconnected session are accepted immediately; the next successful session refresh reconciles them against the active-session list. Closing a session removes it from the shared index immediately.

## Availability rule

`isHostUnavailable()` is the shared rule used by host navigation and host-only actions:

1. `OFFLINE`, `DEAD`, and `TERMINATED` are hard-unavailable states.
2. Otherwise, `ONLINE` is available.
3. An unknown/non-online status is considered usable only when an applicable active SSH session exists.

This rule can be revised centrally if product requirements later distinguish read-only host operations from SSH-dependent operations.

## Host inventory refresh

`HostTreePanel` is the primary loader for the shared host directory. Host-bound views consume `hostsById` rather than independently fetching a competing host list. The full Host List page still loads its own paginated/search result because that is a distinct table query; when a user opens or edits a row, the full row is upserted into the shared store. Full records for a selected host or an open workspace are retained if that host falls outside the latest inventory page, while unreferenced records are pruned. A failed or out-of-order refresh cannot overwrite newer host/session state.

A host deletion calls `removeHost()`, which removes the host record, retained snapshot, session index, host workspace, favorites, and recents, and clears selection when necessary.

## Validation notes

The refactor is frontend-only. It preserves existing REST/WebSocket contracts and existing workspace storage key. Legacy duplicated host/session fields are discarded when reading saved workspaces. TypeScript transpilation can validate syntax, but a full `vue-tsc`/Vite build is still required in an environment with the project's npm dependencies installed.
