# Global management and host operations

## Product boundary

HAWK OPS now declares a page scope in `frontend/src/config/pages.ts`:

- `home`: the workbench landing page.
- `global`: cross-host resources, task/alert workflows, and system administration.
- `host`: an operation that belongs to one explicit host workspace.

This scope is the source of truth for page navigation and host-workspace routing. Permissions remain defined in the same page definition and are still enforced by the route guard and backend.

## Global management

| Group | Pages | Responsibility |
| --- | --- | --- |
| Overview | Dashboard | Cross-system summary |
| Assets & connections | Hosts, groups, credentials, SSH sessions | Manage assets and connection resources across hosts |
| Tasks & alerts | Tasks, templates, alerts | Manage asynchronous operations and cross-host events |
| System administration | Audit, users | Governance, access and traceability |

These pages live in the global Console workspace. The global navigation panel filters entries using `workbench.canOpen`, so the UI only presents pages the current user can access.

## Host operations

| Page | Responsibility |
| --- | --- |
| Terminal | Interactive SSH session |
| Monitor | Metrics and system health for one host |
| Process & services | Inspect and manage processes/services on one host |
| Files | Browse and manage one host's file system |
| Operations modules | Execute an allowed module against one host |

These pages are opened inside the workspace whose `hostId` matches the target host. Switching between host workspaces updates the active host context centrally.

## Navigation behavior

- The sidebar has two modes: **Hosts** and **Management**. The mode changes the navigation content, not the current page by itself.
- Opening a global page activates the Console workspace and switches the sidebar to Management.
- Opening/activating a host workspace switches the sidebar to Hosts.
- Selecting a host from the host tree records a remembered selection. It does not silently change the global page currently being viewed.
- A host becomes the active operational context only when its host workspace is active. `target` represents the remembered selection; `activeTarget` represents the host workspace currently on screen.
- Host-only toolbar actions and Command Palette actions are available only when `targetWorkspaceActive` is true.
- The WorkArea does not replace a global management page with a selected-host preview. The selected-host preview is only used on the workbench/home surface or when the selected host differs from the active host workspace.
- The activity inspector filters by host only while a host workspace is active. In the global workspace it shows cross-host activity.

## Permission behavior

- Global navigation entries are filtered with `workbench.canOpen(pageKind)`.
- Host operation entries continue to be permission-filtered and additionally require a usable host context.
- The router guard and backend authorization remain authoritative. Hiding an entry is a usability affordance, not a security boundary.

## Verification scenarios

1. Open a global page after selecting a host. The global page must remain visible; it must not be replaced by the selected-host preview.
2. In Management mode, the Command Palette must not show actions under "Current host" merely because a host was selected earlier.
3. Open Host A, then open Monitor and Files. Both views must belong to Host A without asking the user to select it again.
4. Switch from Host A to the global Task Center and back to Host A. The remembered selection may remain, but host-only toolbar actions must only appear when Host A's workspace is active.
5. Open a global page using a direct URL. The sidebar must enter Management mode and the page must be displayed in the Console workspace.
6. Sign in with an account that lacks `host:view` but has a global permission. Management navigation must still be available without rendering the host tree.
