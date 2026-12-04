# HAWK OPS Visual Design System

> Version: 1.1 · December 2026  
> Scope: Vue 3 frontend, Element Plus bridge, application shell and shared business-page styling.

## 1. Design intent

HAWK OPS is a focused remote-operations workstation, not a marketing dashboard. The interface should feel calm, precise and dependable while keeping dense operational information readable.

The system follows six rules:

1. **Clarity before decoration.** Use hierarchy, spacing and typography to explain structure. Avoid ornamental gradients, glow, excessive glass and decorative cards.
2. **One surface, one purpose.** Navigation, working canvas, data panels and transient overlays have distinct surface roles. Data remains on opaque surfaces for legibility.
3. **Consistent density.** Controls, table rows, headings and spacing share a repeatable scale. Dense information should still have enough room for scanning and touch-safe actions.
4. **Color communicates state.** Neutral colors carry most of the UI. Blue means focus or primary action; green, amber and red are reserved for operational state and outcomes.
5. **Motion is quiet and optional.** Transitions are short, functional and respect `prefers-reduced-motion`.
6. **Glass is a material, not a theme.** Use it only on transient overlays and selected application chrome; the operational canvas remains opaque.

## 2. Surface model

| Token | Purpose |
| --- | --- |
| `--app-bg` | Outer application frame |
| `--content-surface` | Canvas behind workspaces and split views |
| `--surface-1` | Primary readable content surface |
| `--surface-2` | Secondary grouping, table headers and control backgrounds |
| `--surface-3` | Hover, selected neutral and pressed states |
| `--surface-sidebar` | Host navigation and Inspector background |
| `--surface-overlay` | Dialogs, menus and floating surfaces |
| `--brand-soft` | Selected navigation and low-emphasis brand emphasis |

Operational data should not be placed on translucent glass. Translucency is limited to optional chrome and overlays: the unified toolbar, command palette, contextual menus and popovers. Tables, terminals, monitoring charts, file listings, forms, Inspector content and other dense working surfaces remain opaque. If `backdrop-filter` is unavailable or reduced transparency is requested, every glass surface must fall back to an opaque semantic surface.

## 3. Color

The light palette uses cool, low-chroma slate neutrals with a restrained steel-blue accent. The dark palette keeps surfaces distinct rather than using pure black. Both themes are defined in `src/styles/tokens.css` and activated by the system appearance through `stores/theme.ts`.

| Semantic token | Use |
| --- | --- |
| `--text-primary` | Main titles, values and important labels |
| `--text-regular` | Body text and table values |
| `--text-muted` | Supporting labels and metadata |
| `--text-faint` | Timestamps, hints and low-priority metadata |
| `--brand` | Primary action, keyboard focus and active navigation |
| `--success` | Online, healthy and completed |
| `--warning` | Unknown, pending and attention needed |
| `--danger` | Offline failure, destructive or failed state |
| `--purple`, `--cyan` | Secondary chart or module differentiation only |

Do not invent page-specific shades. Use semantic tokens, including their corresponding `*-soft` background tokens.

## 4. Typography

Use the system UI stack for interface text and `--font-mono` for IP addresses, identifiers, commands, durations and terminal-like values. Numeric data should use tabular figures where possible.

| Role | Token | Size |
| --- | --- | ---: |
| Fine metadata | `--font-size-2xs` | 10px |
| Small supporting text | `--font-size-xs` | 11px |
| Controls and dense body | `--font-size-sm` | 12px |
| Default interface text | `--font-size-md` | 13px |
| Emphasized body | `--font-size-lg` | 14px |
| Section heading | `--font-size-xl` | 16px |
| Page heading | `--font-size-2xl` | 20px |
| Large metric | `--font-size-3xl` | 26px |

Page titles should be concise. Supporting descriptions should explain scope, not repeat the title.

## 5. Spacing and shape

Spacing is based on a 4px grid: `--space-1` through `--space-12`. Prefer the tokens to one-off pixel values. Use 16–24px for page rhythm, 12–16px within panels and 8px for compact control groups.

| Token | Value | Typical use |
| --- | ---: | --- |
| `--radius-xs` | 4px | Tiny chips and compact menu details |
| `--radius-sm` | 6px | Inputs and buttons |
| `--radius-md` | 8px | Navigation rows and compact surfaces |
| `--radius-lg` | 10px | Panels and cards |
| `--radius-xl` | 12px | Dialogs and command palette |
| `--radius-pill` | 999px | Status capsules and dots |

Avoid turning every rectangle into a pill or large rounded card. The radius should communicate component hierarchy.

## 6. Controls and data density

- Default controls use `--control-h` (34px); compact controls use `--control-h-sm` (30px); large actions use `--control-h-lg` (40px).
- Table headers use `--table-head-h` (38px); body rows use `--table-row-h` (42px).
- Keep row actions visually quiet. Use primary buttons only for the page's main action.
- Form labels stay above the field. Validation text sits directly below the relevant control.
- Do not use color alone to communicate a critical state; retain readable status text or an icon.

## 7. Application frame

| Area | Responsibility | Visual treatment |
| --- | --- | --- |
| Unified toolbar | Global commands, current context, account and task status | 48px subtle frosted chrome with a fine edge highlight |
| Host navigation | Host selection and host-scoped actions | Quiet sidebar surface, restrained selected row |
| Global management | Cross-host administrative navigation | Same sidebar language and active state |
| Work area | Actual host/global operational task | Main content surface; page panels remain opaque |
| Inspector | Contextual host facts and task/event activity | Secondary side surface separated by one divider |
| Command palette | Fast command discovery | Elevated overlay with keyboard-first list |

The shell must preserve a visible separation between navigation and active work. Do not add a second decorative toolbar inside a page unless the page has genuine local controls.

## 8. Motion and interaction feedback

Motion communicates a change of state; it must not become ambient decoration.

| Token | Default | Use |
| --- | ---: | --- |
| `--motion-instant` | 90ms | Press feedback and tiny state changes |
| `--motion-fast` | 120ms | Hover, focus and control feedback |
| `--motion-base` | 180ms | Page reveal and command palette |
| `--motion-layout` | 220ms | Side-panel entrance and layout change |
| `--motion-slow` | 280ms | Rare, larger surface entrances |

Use `--ease-standard` for state transitions and `--ease-enter` for entrances. Prefer opacity and small translations (2–7px). Do not animate table data, numeric metrics, terminal output, charts on every update or continuously mounted content. A live connection indicator may pulse only while a connection is actively being established. Respect `prefers-reduced-motion` globally.

Interaction details should remain tactile but restrained: 1px hover lift for toolbar controls, a tiny pressed scale on buttons, a slight horizontal emphasis for navigational rows and a clear focus ring. Avoid elastic overshoot, parallax, perpetual shimmer and large scale effects.

## 9. Glass material rules

Glass surfaces use the tokens `--glass-chrome`, `--glass-overlay`, `--glass-border`, `--glass-blur` and `--glass-blur-strong`. Keep the background sufficiently opaque for legibility; use a fine border, a single inset highlight and restrained shadow to describe the material. The blur should separate a floating surface from content behind it, not obscure the content.

Approved locations:

- Unified toolbar (subtle translucent chrome).
- Command palette (stronger frosted overlay).
- Host context menu, dropdowns and popovers.
- Login panel (subtle material, with opaque fallback).

Do not apply glass to host trees, table bodies, file managers, terminal output, monitoring charts, Inspector data sections, forms or full-page cards. Never place dense operational text on a low-opacity surface.

## 10. Component implementation

- Primitive and semantic variables: `src/styles/tokens.css`.
- Global type, layout, Element Plus and table rules: `src/styles/index.css`.
- Shell and shared component-specific layout: `src/layouts/ConsoleLayout.vue` and `src/components/`.
- `--fs-*` aliases remain temporarily for older scoped component styles. New styles should use `--font-size-*`.
- Element Plus must use the semantic tokens through the bridge in `tokens.css`; do not create isolated button, input or table palettes.

## 11. Accessibility and adaptation

- Keyboard focus uses a visible brand-color outline.
- Reduced-motion preferences disable most transitions and animations.
- Reduced-transparency preferences replace glass surfaces with opaque surfaces.
- `backdrop-filter` has an opaque fallback; glass never becomes necessary for comprehension.
- Higher-contrast preferences strengthen borders and supporting text.
- At narrow widths, page headers stack and side panels become overlays rather than shrinking the working area indefinitely.

## 12. Review checklist for future UI work

Before adding a component or changing a page, ask:

1. Is this a new information hierarchy, or another version of an existing component?
2. Can its spacing, color, typography and radius be expressed with current tokens?
3. Does color represent a real state or merely decorate the UI?
4. Is the text size readable without relying on hover?
5. Does the component remain usable in light mode, dark mode and reduced-motion mode?
6. Does it preserve the distinction between global management and a host-specific workspace?
