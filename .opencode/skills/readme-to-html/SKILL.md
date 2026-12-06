---
name: README to HTML
description: Convert README.md into the single self-contained page at web/index.html, copying referenced images to web/images and reusing the deletionPage visual style. Use when asked to convert the README to HTML, regenerate or update web/index.html, or build a one-page site from a markdown document.
---

## Output

One self-contained HTML file at `web/index.html`, images in `web/images/`. No JS, no external
assets except the images. The page must open via `file://` with relative paths only.

## Workflow

1. Read the markdown source (default `README.md`, or the file the user names).
2. Copy every referenced image into `web/images/`, flattening paths to bare filenames
   (`./docs/screens/home.jpg` → `web/images/home.jpg`). Rewrite image `src` to
   `./images/<filename>`. Copy only images that are referenced.
3. Convert content to HTML following the structure rules below. Use `template.html` from this
   skill's directory as the style and structure reference — it is the canonical output for the
   current README. Re-derive the content from the markdown source instead of copying the template
   blindly, because the README may have changed.
4. Verify (see checklist at the end).

## Link rules

- Remove all relative links to other `.md` files. Keep the link text and the sentence around it.
- Keep external `http(s)` links (e.g. Google Play) and same-page `#anchor` links. Anchors need a
  matching `id` on the target section.
- Remove sentences that only point at removed md sections (e.g. "jump to Technical documentation
  below") unless the target section still exists.

## Image rules

- Do not upscale images beyond their native pixel size: phone screenshots are 256×455.
- Markdown tables whose cells are images become a `.screens` grid of `<figure>` elements; the
  table headers become `<figcaption>` text.
- A single screenshot between paragraphs becomes `<img class="shot">` (256px, centered).
- Wide diagrams become `<img class="diagram">` (full card width).
- The logo goes in the header at 72px with rounded corners.
- After removing a section, delete its image from `web/images/` and any CSS rule that became
  unused.

## Structure mapping

| Markdown | HTML |
| -------- | ---- |
| `# Title` + first paragraph | `header.header`: `<img class="logo">`, `<h1>`, `p.lead` |
| intro list ("project consists of…") | first `<section class="card card-muted">` + `p.note` |
| each `##` section | `<section class="card">` with `<h2>` |
| lists | `<ul>` with `<strong>` term names |
| image table | `.screens` grid with `<figure>`/`<figcaption>` |
| last | `footer.footer` with site name + app store link |

## Style

Reuse the deletionPage visual language, already baked into `template.html`
(derived from `deletionPage/src/styles.css`):

- CSS variables: `--page-bg: #f5f6f8`, `--card-bg: #ffffff`, `--text: #1f2430`,
  `--muted: #5b6472`, `--accent: #4a5fc1`, `--accent-dark: #3a4aa8`, `--border: #e3e6eb`,
  `--radius: 12px`.
- System font stack, 16px body, line-height 1.55.
- White `.card` sections with 1px border, 12px radius, subtle shadow, 24px padding.
- Inline SVG favicon (white "W" on `--accent`, rounded rect).
- 480px mobile media query (smaller `h1`, tighter padding).

Do not restyle freely; changes to the look should come from the user.

## Layout math

`.page` is `max-width: 900px` on purpose: card content is
900 − 32 (page padding) − 48 (card padding) − 2 (border) = 818px, which fits three 256px
screenshots plus 2×16px gaps (800px) in one row. The `.screens` grid uses
`repeat(auto-fit, minmax(180px, 256px))` with `justify-content: center` so images never upscale
and wrap on narrow screens. Do not shrink the column below 882px or the three-exercise row breaks.

## Project-specific content decisions

These override what a naive README conversion would produce; keep them unless the user says
otherwise:

- The "Technical documentation" section is intentionally omitted from the page, and
  `web/images/tech-stack.jpg` is not copied.
- The intro note is just "This page describes the app features in plain words."
- The footer links to Google Play:
  https://play.google.com/store/apps/details?id=com.aglushkov.wordteacher

## Verification checklist

- `grep` for `\.md` in `web/index.html` — no matches.
- Every `./images/...` referenced by the HTML exists in `web/images/`, and no unused files remain
  there.
- Section count matches the README (minus omitted sections); anchors resolve.
- The page renders from `file://` without a server.
