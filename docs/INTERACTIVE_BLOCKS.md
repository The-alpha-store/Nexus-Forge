# Rich replies: Markdown and interactive components

## Markdown
Headings, **bold**, *italic*, ~~strike~~, `<u>underline</u>`, `<sub>`, `<sup>`, `<mark>`, `<kbd>`, `<br>`, inline code,
fenced code (copy / share / collapse), tappable links, nested ordered and unordered lists, **tappable task lists**,
blockquotes (consecutive `>` lines are one quote; a final "— Author" line is an attribution), horizontal rules,
**tables** (alignment from `:--` `:-:` `--:`, cells wrap, columns shrink to fit the screen), LaTeX (`$x_i^2$`, `$$ … $$`,
`\( … \)`, `\[ … \]`), images `![alt](https://…)` (consecutive images become a swipeable gallery; tap to zoom).

LaTeX is rendered natively (no WebView): Greek letters, `\frac`, `\sqrt`, sub/superscripts, `\bar` / `\overline`,
sums/products/integrals, logic and relation symbols, `\text{}`, `\left … \right`. Display equations draw real stacked
fractions; inline fractions flatten to a⁄b. Unknown macros degrade to their name instead of failing.

## Components (one schema, version 1)
A reply embeds a component in a fenced block whose language is `ui`, holding ONE JSON object:

    ```ui
    {"type":"panel","id":"net","title":"Network","summary":true,"children":[
      {"type":"switch","id":"wifi","label":"Wi-Fi","default":true},
      {"type":"radio","id":"proto","label":"Protocol","options":["TCP","UDP"]},
      {"type":"slider","id":"bw","label":"Bandwidth","min":0,"max":100,"unit":"Mbps"}]}
    ```

Every component has a `type`, an optional `"v": 1`, an `id` (generated deterministically if missing, made unique if
repeated), validated properties, and optional `children`. Containers can nest up to 4 levels (80 components per block).
Plain ```json fences are code, never components, except inside a component body, where one that validates is rendered.

| group | types |
|---|---|
| containers | `panel`, `form` (multi-step, validation, submission summary), `steps`, `expandable` |
| controls | `switch`, `checkbox` (single or `options` group), `radio`, `dropdown`, `slider`, `text` (`format`: text, email, number, integer, ip, phone, url), `date`, `button` (`toggle`, `send`, `copy`, `open`, `reset`), `choices` |
| display | `quiz`, `chart` (bar / line / pie, several series, `datasets` to switch), `flow` (flowcharts and network diagrams), `callout`, `summary`, `image`, `gallery`, `math`, `progress`, `markdown` |
| labs | `simulation` with `kind: "demux"` or `"mux"` |

Aliases such as `select`, `toggle`, `accordion`, `line_chart`, `network_diagram`, `latex` map onto these.
Chart data may be `series`, chart.js-style `datasets`, `{label,value}` pairs or plain `values`.

### Behaviour
* Controls update inside their block. A `summary` (or `"summary": true` on a panel) shows their live values.
* `"submit": "Label"` on a control adds a button that **sends the value to the chat** and starts a new reply. Nothing is sent otherwise.
* `form`: required fields and formats are validated per step; Next / Submit are blocked until fields are valid; submitting shows a local summary (optionally "Send to chat" with `"sendToChat": true`).
* `quiz`: several questions, previous / next, jump dots, answers kept while navigating, submit only when everything is answered, score, per-question explanations, review, restart.
* `simulation` / `demux`: switches **D**, **S1**, **S0**; outputs computed locally from `Y0 = D·S1'·S0'`, `Y1 = D·S1'·S0`, `Y2 = D·S1·S0'`, `Y3 = D·S1·S0`; all eight truth-table rows (current row highlighted), explanation of each state, auto demo and reset.
* State lives in a per-block store keyed by stable component ids, so it survives streaming tokens, scrolling and rotation. Two blocks never share state.
* A block that is still streaming shows "Preparing interactive block…" and is only parsed once complete. A payload that fails validation is shown as a code card with the reason.

### Safety
Only the types above are rendered; everything else is rejected. Nothing in a payload is ever executed. Strings and lists are
size-limited, numbers must be finite, image URLs must be `https`, links may only be `http`, `https` or `mailto`, form
formats are named (no model-supplied regular expressions).

## Tests
* `./gradlew testDebugUnitTest`: parsing, schema validation, nesting, aliases, id stability, state preservation, streaming of partial payloads, tables, LaTeX, form rules, quiz engine, DEMUX / MUX logic.
* `./gradlew connectedDebugAndroidTest` (device or emulator): interaction tests for the Compose components in `app/src/androidTest`.
