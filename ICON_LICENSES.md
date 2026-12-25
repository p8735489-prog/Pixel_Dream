# Icon licenses: Solar (CC BY 4.0), Pixelarticons, withicons Sticker and Vadivam (MIT)

The icon artwork in this project (every shape shipped by the React, React Native, Vue, Svelte, Angular, SVG, Swift,
Flutter and Android packages, and shown on the site) comes from four icon sets, each under its own license:

| Set | Where it ships | Author | License |
| --- | --- | --- | --- |
| Solar | package root, e.g. `@icons-d2/react` | 480 Design | CC BY 4.0 (attribution required) |
| Pixelarticons | `pixelarticons` subpath, e.g. `@icons-d2/react/pixelarticons` | Gerrit Halfmann | MIT (keep the notice below) |
| withicons Sticker | `sticker` subpath, e.g. `@icons-d2/react/sticker` | Evergrow (with icons contributors) | MIT (keep the notice below) |
| Vadivam | `vadivam` subpath, e.g. `@icons-d2/react/vadivam` | Praveen Juge | MIT (keep the notice below) |

The project's own code is MIT (see `LICENSE`).

## Solar

- **Author:** 480 Design — https://www.figma.com/community/file/1166831539721848736
- **License:** Creative Commons Attribution 4.0 International (CC BY 4.0) — https://creativecommons.org/licenses/by/4.0/
- **Source data:** Iconify, `@iconify-json/solar` (https://github.com/iconify/icon-sets, https://icon-sets.iconify.design/solar/)

### Changes made

**The artwork has been modified.** icons-d2 ships a refined version of Solar (its "Precision" style, applied by
`scripts/lib/refine.mjs` when the packages are generated):

- The line styles (Linear, Line Duotone, Broken, Outline) are scaled to 92.5% around the centre of the 24 × 24 canvas, so
  frames that were 20 units wide at the stroke centre are now 18.5 and their outer edge spans 20 units with 2 units of
  padding. Stroke widths are not scaled (they stay 1.5, and Solar's 1-unit details stay 1). Bold and Bold Duotone keep
  Solar's size, so a container icon has the same footprint in its line and bold styles.
- Line styles draw every corner with round joins, except 12 icons whose sharp tips Solar's own Outline style keeps.
- A new Line Dual style is derived from Line Duotone: the parts Solar draws at 50% opacity are drawn at full opacity and
  marked `data-color="color-2"`, so a second colour can be applied with CSS.

This project also converts each icon into platform formats: React, React Native, Vue,
Svelte and Angular components (SVG attributes renamed for each framework), plain SVG files and sprites (mask ids
prefixed per icon), Swift path data drawn natively, Flutter SVG strings, and Android Vector Drawables (circles, rects,
transforms and masks rewritten as equivalent paths; group opacity applied per path). Users can scale strokes, recolor,
rotate and flip icons at render time. Icons Iconify marks as hidden (legacy names) are not included.

### Attribution

CC BY 4.0 requires credit when you share the icons. A suitable notice:

> Icons: based on Solar by 480 Design (https://www.figma.com/community/file/1166831539721848736), licensed under
> CC BY 4.0 (https://creativecommons.org/licenses/by/4.0/); modified by icons-d2 (rescaled line styles, round joins, a
> derived dual-colour style).

The license text is at https://creativecommons.org/licenses/by/4.0/legalcode.

## Pixelarticons

- **Author:** Gerrit Halfmann — https://github.com/halfmage/pixelarticons
- **License:** MIT — https://github.com/halfmage/pixelarticons/blob/master/LICENSE
- **Source data:** Iconify, `@iconify-json/pixelarticons` (https://icon-sets.iconify.design/pixelarticons/)

The artwork is converted to the same platform formats as Solar. Pixelarticons are filled shapes on a 24-unit pixel
grid, so there is no stroke width to change. Brand icons in the set depict third-party trademarks, which belong to their
owners; the license covers the drawings, not the marks.

The MIT license requires this notice in all copies or substantial portions of the icons:

```text
MIT License

Copyright (c) 2019 Gerrit Halfmann

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## withicons Sticker

- **Author:** Evergrow (with icons contributors) — https://github.com/withevergrow/withicons
- **License:** MIT — https://github.com/withevergrow/withicons/blob/main/LICENSE
- **Source data:** Iconify, `@iconify-json/withicons-sticker` (https://icon-sets.iconify.design/withicons-sticker/)

The artwork is converted to the same platform formats as Solar, keeping every icon's own colors (these icons are
multicolor, so they are not recolored at render time). The source's `class` attributes (`wm-shadow`, `wm-shine`, …) are
dropped; they only serve the author's own stylesheet. Android Vector Drawables have no group opacity, so the few
translucent shadow shapes drawn with both a fill and a stroke can look slightly darker where the two overlap.

The MIT license requires this notice in all copies or substantial portions of the icons:

```text
MIT License

Copyright (c) 2026 with icons contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Vadivam

- **Author:** Praveen Juge — https://github.com/praveenjuge/vadivam
- **License:** MIT — https://github.com/praveenjuge/vadivam/blob/main/LICENSE
- **Source data:** Iconify, `@iconify-json/vadivam` (https://icon-sets.iconify.design/vadivam/)

The artwork is converted to the same platform formats as Solar without changing its geometry. Every icon is a
round-cap outline drawn at a 2px stroke; `strokeWidth` scales the strokes at render time.

The MIT license requires this notice in all copies or substantial portions of the icons:

```text
MIT License

Copyright (c) Praveen Juge

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
