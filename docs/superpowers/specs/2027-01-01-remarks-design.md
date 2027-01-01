# 备注 2.0（Option A · 行内高亮）— Design

Date: 2027-01-01
Status: approved by owner (`go with option A`)
Mockups: `docs/ui-candidates/remarks.html#a`

## 1. Intent

Each block currently holds a single `tagId` and an optional single-line `note` that is invisible everywhere except CSV export. The owner wants richer per-block remarks without adding format friction or turning capture into a decision.

## 2. Model

Three layers, reusing existing `Point.note: String?`:

- **Tag** (`tagId`, one per block): fixed category for color and top-level period totals.
- **Freestyle remark** (`note`): free-form multi-line text, no separate title line.
- **Inline `#label`**: any `#xxx` written anywhere in the remark (start, middle, end) is automatically extracted by `parseRemark(note)`. Supports ASCII, CJK, `_`, `-`, and hierarchical `/` (e.g. `#读书/小说`). Case-insensitive dedup, preserving first seen casing.

No Room schema migration, no changes to watch or side-button capture, no changes to required CSV columns.

## 3. Touchpoints

1. **LabelSheet** (`phone/src/main/kotlin/dev/timetracker/phone/ui/LabelSheet.kt`):
   - Context-ranked horizontal `#label` suggestion strip (`Same as previous: ...` highlighted first when not actively typing `#...`, then tags ranked by same tag + time window + day type, then same tag, then overall, then recency).
   - Typing `#...` filters suggestions with prefix matches first.
   - Multi-line `OutlinedTextField` with inline `#label` highlighting (`RemarkHighlightTransformation`).
   - Tapping a tag chip still applies and closes immediately when the remark is blank; keeps the sheet open when the user has already written a remark.

2. **Day timeline** (all 5 themes: Rail, Dose, Dusk, Sticker, Dial):
   - Renders up to 2 lines of the remark below the tag/cross-day subtitle with inline `#label` highlighting (`RemarkPreview`), collapsing newlines into spaces. Invisible (zero height) when `note` is blank.

3. **Week / Month overview** (`OverviewScreen.kt` + `TimelineViewModel.kt`):
   - When a tag row is focused (`Focus.OnTag`), expands inline to show a **By #label** duration breakdown (`LabelBreakdown`) with progress bars, a **No label** row if applicable, and a note when any block carries multiple `#labels`.

## 4. Non-goals

- Separate title field or separate `labels` database table.
- Watch-side remark capture or editing.
- Rating / mood field.
- Dedicated search screen (can be added later on top of `parseRemark` and `labelBreakdownFor`).
