# Changelog

## 1.0.0

- `veneer:variants` sprite source, runs one layer recipe over many sprites and stitches `<sprite>_<suffix>` copies
- composites for entity and other non-atlas textures, from `veneer/textures/<path>.json`. can replace existing textures, `_n`/`_s` included
- `palette`, `gradient_map` and `hsv` color options on layers
- `animate` on layers, makes a static texture scroll, pulse or flicker
- `veneer:ctm` sprite source, draws connected texture tiles from a base and a border texture, for Athena, as a Fusion `full`/`compact` sheet or as Continuity's 47 `ctm` tiles, `_n`/`_s` included
- `region`, `offset` and `tile` on layers, crop a texture, put it somewhere on the sprite or repeat it
- generated layers: `solid`, `gradient`, `noise`, plus `outline` and `shadow` around whatever is below them. `size` on the sprite for when nothing else sets it
- more `veneer:ctm` layouts: Fusion `simple`, `horizontal`, `vertical` and Continuity `ctm_compact`, `horizontal`, `vertical`, `horizontal+vertical`, `vertical+horizontal`
- layer templates in `veneer/templates/`, with `$` placeholders and defaults, usable anywhere a layer goes
- `when` conditions on layers, template calls and whole sprites: `mod_loaded`, `texture_exists`, `not`, `any_of`
- `/veneer dump` writes everything Veneer made to `veneer-dump/` as a resource pack layout, maps and mcmeta included
- `fusion_pieced` ctm format, and a `fusion` object on `veneer:ctm` for extra Fusion keys like `render_type` or `connections`
- `fusion_overlay` and `continuity_overlay` ctm formats, built from one `overlay` texture
- `levels` and `contrast` color options on layers
- animated entity and other standalone textures actually animate now instead of keeping the first frame
- `size` has to be powers of two, `border_width` gets capped at half the tile, and a `scroll` that needs more than `max_frames` is an error
- `metadata_source` counts a template call as one layer
- `$self` works in `palette` and `gradient_map` too
- Continuity tiles exist before Continuity looks for them, they used to come up missing
- new blend modes: `subtract`, `difference`, `soft_light`, `hard_light`, `hue`, `color`
- `posterize` and `dither` color options on layers
- `bevel` generated layer, light top and left edges, dark bottom and right
- `normal_from_height` on layers, makes a `_n` from the texture's brightness when there's no real one
- `continuity_random` ctm format, seeded variations of one texture for `method=random`
- `date` condition, for holiday textures that switch on by themselves
- `/veneer preview <sprite>` shows one result with its maps and animation
- the preview border is the `veneer:preview_frame` gui sprite, packs can restyle it

## 0.1.1

- ported to 26.1.2 (Fabric and NeoForge), needs Java 25
- fixed animated `_n`/`_s` maps drifting out of step with the texture under Iris, so glow could land on the wrong frame. this is an Iris bug on 26.1, the fix works for any animated LabPBR texture, not just Veneer's
- same features as 0.1.0 otherwise

## 0.1.0

- first release, 1.21.1
