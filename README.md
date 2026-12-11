# Veneer

Veneer is an atlas-time composition library for Minecraft 1.21.1 that supports Fabric and NeoForge. It adds a sprite source called `veneer:composite`, which stacks textures into a single sprite while the atlas gets stitched, using a normal atlas JSON. Since the result is just one texture, you don't need extra model quads, there's no z-fighting, and resource pack overrides of the layers carry over on their own.

It's all JSON, so you don't need to write any Java or add a Gradle dependency. The mod only has to be installed.

## Requirements

- Minecraft 1.21.1
- NeoForge 21.1.x, or Fabric Loader 0.16.5+ with Fabric API
- Client only

## A first sprite

I'll put an orange tinted iron ore on top of stone. This goes in `assets/minecraft/atlases/blocks.json`, in either a resource pack or a mod.

```json
{
  "sources": [
    {
      "type": "veneer:composite",
      "sprite": "mypack:block/tinted_ore",
      "layers": [
        { "texture": "minecraft:block/stone" },
        { "texture": "minecraft:block/iron_ore", "tint": "#FF8844" }
      ]
    }
  ]
}
```

Then point a model at `mypack:block/tinted_ore` like any other texture. Layers go from bottom to top.

## Sprite options

| field | default | what it does |
|---|---|---|
| `sprite` | required | id of the sprite that comes out |
| `layers` | required | list of layers, at least one |
| `metadata_source` | `0` | index of the layer whose other `.mcmeta` sections get carried over. A template call counts as one entry, its first layer is used |
| `max_frames` | `64` | cap on unique animation frames |
| `interpolation` | `"auto"` | `"auto"` or `"ignore"` |
| `interpolation_step` | `1` | ticks between samples when an animation gets baked |
| `pbr` | `true` | build `_n` and `_s` textures for this sprite |
| `skip_if_exists` | `false` | do nothing if a texture file for `sprite` already exists |
| `size` | none | `[width, height]` of the sprite, powers of two. Only needed when every layer is generated, otherwise the layers decide |
| `when` | none | only build the sprite if this holds, see [Conditions](#conditions) |

`skip_if_exists` is for letting a pack ship a hand drawn texture instead. The file still has to be picked up by the atlas, which vanilla already does for anything in `textures/block/` and `textures/item/`.

## Layer options

| field | default | what it does |
|---|---|---|
| `texture` | required | texture id, same format as in models. Leave it out on a `generate` layer |
| `blend` | `"normal"` | `normal`, `multiply`, `add`, `subtract`, `difference`, `screen`, `overlay`, `soft_light`, `hard_light`, `darken`, `lighten`, `hue` or `color` |
| `tint` | none | `"#RRGGBB"`, `"RRGGBB"` or an integer |
| `opacity` | `1.0` | from `0.0` to `1.0` |
| `mask` | none | texture whose alpha cuts out this layer |
| `invert_mask` | `false` | flip the mask |
| `rotate` | `0` | `0`, `90`, `180` or `270`, clockwise |
| `flip_x`, `flip_y` | `false` | mirror the layer, applied before `rotate` |
| `optional` | `false` | skip the layer if its texture is missing |
| `palette` | none | `{ "key": ..., "target": ... }`, two textures of the same size. Each color in `key` becomes the color at the same spot in `target` |
| `gradient_map` | none | maps brightness onto a gradient, either a list of `{ "at": 0.0, "color": "#RRGGBB" }` stops or a texture whose top row is the gradient |
| `hsv` | none | `{ "hue": 0, "saturation": 1.0, "value": 1.0 }`, hue in degrees, the other two multiply |
| `levels` | none | `{ "input": [0, 255], "gamma": 1.0, "output": [0, 255] }`, like the levels tool in an image editor. Everything below the low input goes black, above the high one white, gamma over 1 brightens the middle |
| `contrast` | none | `1.0` changes nothing, higher pushes colors away from middle gray, `0.0` makes it all middle gray |
| `posterize` | none | `2` to `256`, how many steps each channel gets. Low numbers give the flat banded look |
| `dither` | none | `{ "levels": 4, "matrix": 4 }`, cuts each channel down to `levels` steps with an ordered dither pattern instead of hard bands. `matrix` is `2`, `4` or `8`, bigger is smoother |
| `animate` | none | turns a static texture into an animation, see below |
| `region` | whole frame | `[x, y, w, h]`, only use this part of the texture, in its own pixels |
| `offset` | none | `[x, y]`, draw the layer at its own size at this spot instead of stretching it over the sprite. Anything past the edge gets cut off |
| `tile` | `false` | repeat the layer at its own size across the whole sprite, starting from `offset` if there is one |
| `generate` | none | draw the layer instead of loading a texture, see below |
| `normal_from_height` | none | `{ "strength": 1.0 }`, makes a `_n` for this layer out of its own brightness, see [Normal and specular maps](#normal-and-specular-maps) |
| `when` | none | skip the layer unless this holds, see [Conditions](#conditions) |

Color changes happen in a fixed order: `palette`, then `gradient_map`, then `hsv`, then `levels`, then `contrast`, then `posterize`, then `dither`, then `tint`, then `opacity`, then the blend. `palette` only touches exact matches, anything else passes through, same idea as vanilla's `paletted_permutations` for trims. None of the color options touch alpha. The dither pattern lines up with the sprite's pixels, so it stays put across animation frames.

`hue` keeps the brightness and saturation of what's below and takes the layer's hue, `color` takes hue and saturation and keeps only the brightness. That's the easy way to recolor something without losing its shading. Both work like they do in Photoshop, so a gray layer on `hue` just makes things gray.

`optional` is handy for compat overlays from a mod that might not be there. It only covers the texture though, a missing mask is still an error. Masks also stay put when you rotate or flip a layer.

Texture sizes have to be powers of two with matching aspect ratios, and smaller ones get scaled up to the largest with nearest neighbor. Quarter turns need square frames.

`region` crops first, then `rotate` and `flip`, then the layer gets placed. With a `region` the cropped size is what counts for all of the above, so a `[0, 0, 8, 8]` crop of a 16x texture is an 8x layer. On animated textures it crops every frame the same way. Layers with `offset` or `tile` are drawn pixel for pixel and don't decide how big the sprite is, the other layers do. Their `offset` is in sprite pixels. If every layer has one, the biggest of them sets the size.

```json
{ "texture": "minecraft:item/diamond", "region": [4, 4, 8, 8], "offset": [8, 0] }
```

### Generated layers

A layer can draw itself instead of using a texture. It's always the size of the sprite, so it needs at least one textured layer next to it or a `size` on the sprite.

```json
{ "generate": { "type": "outline", "color": "#3A1F0B" } }
```

| field | default | what it does |
|---|---|---|
| `type` | required | `solid`, `gradient`, `noise`, `outline`, `shadow` or `bevel` |
| `color` | `"#000000"`, `"#FFFFFF"` for `bevel` | `solid`, `outline`, `shadow`, and the lit top and left edges of `bevel` |
| `shade` | `"#000000"` | `bevel` only, the bottom and right edges |
| `stops` | black to white | `gradient` and `noise`, list of `{ "at": 0.0, "color": "#RRGGBB" }` |
| `direction` | `"vertical"` | `gradient` only, `vertical`, `horizontal`, `diagonal` or `radial` |
| `seed` | `0` | `noise` only |
| `scale` | `1` | `noise` only, size of the blobs in pixels. It wraps around the edges so it tiles on blocks |
| `width` | `1` for `outline` and `bevel`, `0` for `shadow` | how far it spreads out from the pixels below, or how thick the `bevel` edges are |
| `offset` | `[0, 0]` for `outline`, `[1, 1]` for `shadow` | `[x, y]`, shifts it |

`outline` and `shadow` look at everything stacked below them and go underneath it, so they only show where it's see-through. They ignore `blend`, but `opacity` and `mask` still work. Generated layers have no `_n`/`_s` and count as flat there unless they use `normal_from_height`, and `outline` and `shadow` leave the maps alone.

`bevel` is the old-school block edge: a light strip along the top and left, a dark one along the bottom and right, see-through in the middle. Turn `opacity` down or put it on `overlay` so it doesn't look painted on.

```json
{ "generate": { "type": "bevel" }, "blend": "overlay", "opacity": 0.4 }
```

## Animations

Animated layers work as they are, with their usual `.mcmeta`, as long as the frames are in a vertical strip. Layers with different frame counts and timings get merged into one loop that covers all of them.

Interpolation goes one of two ways. If every animated layer has `interpolate` on and their frame timings line up, Veneer keeps the keyframes and lets vanilla do the blending, which costs no extra frames. If they don't line up, or some are smooth and some aren't, it bakes the in-between frames itself, sampling every `interpolation_step` ticks. `"interpolation": "ignore"` makes everything snap.

The catch is that loops which don't divide into each other get long fast. Vanilla prismarine alone is 6600 ticks. Past `max_frames` the animation gets cut short and you get a warning in the log, so either raise the cap, raise the step, or pick layers whose loops fit together.

### Animating static layers

`animate` on a layer makes frames out of a texture that has none. They go through the same merging as real animations, so they mix fine with animated layers and count toward `max_frames`.

```json
{ "texture": "mypack:effect/stripes", "animate": { "type": "scroll", "dx": 1 } }
```

| field | default | what it does |
|---|---|---|
| `type` | required | `scroll`, `pulse` or `flicker` |
| `frames` | see below | how many frames to make |
| `frametime` | `1` | ticks per frame |
| `interpolate` | `false` | let it blend between frames |
| `dx`, `dy` | `0` | `scroll` only, pixels moved per frame, wraps around |
| `channel` | `"opacity"` | `pulse` and `flicker`, `opacity` or `brightness` |
| `min`, `max` | `0.0`, `1.0` | `pulse` and `flicker`, range of the value. Brightness can go over 1 |
| `seed` | `0` | `flicker` only |

`pulse` goes from `min` up to `max` and back down over the loop. `flicker` picks a random value per frame, and the same seed always gives the same flicker. If you leave `frames` out, `scroll` uses however many it takes to get back to the start and the other two use 16. A scroll that needs more than `max_frames` is an error instead of a jumpy loop, so a 1px scroll on a 128x texture needs `max_frames` of 128.

`_n` and `_s` scroll along with the texture. Only static textures can be animated, putting `animate` on one that already has an `.mcmeta` animation is an error.

## Entity and other textures

Textures that don't go through an atlas, like `textures/entity/zombie/zombie.png`, can be composited too. Put a json at `assets/<namespace>/veneer/textures/<path>.json` and Veneer serves it as `<namespace>:textures/<path>.png` whenever something loads that texture.

`assets/minecraft/veneer/textures/entity/zombie/zombie.json`:

```json
{
  "layers": [
    { "texture": "minecraft:entity/zombie/zombie" },
    { "texture": "mypack:entity/zombie_scars", "blend": "multiply" }
  ]
}
```

It takes the same fields as composite minus `sprite`, since the file path already says which texture it is. Layer ids work the same way too, so `minecraft:entity/zombie/zombie` means `textures/entity/zombie/zombie.png`.

- If the texture already exists, the composite replaces it. A layer pointing at that same texture reads the original from the pack, so the example above works.
- `skip_if_exists` flips that, the pack's own file wins.
- `blur` and `clamp` in the `metadata_source` layer's `.mcmeta` carry over.
- Animated results animate too, frame timing and interpolation included. Vanilla doesn't animate these textures, so Veneer ticks them itself. Anything else reading the PNG directly sees the first frame. `_n`/`_s` stay on their first frame.
- `_n` and `_s` work like they do for sprites.
- Don't use this for block or item textures. The atlas finds those by listing files, so it won't see these. Use `veneer:composite` there.

## Variants

`veneer:variants` runs one layer stack over a bunch of sprites and stitches a `<sprite>_<suffix>` copy of each. Good for recolor or effect sets where you'd otherwise write one composite per block.

```json
{
  "type": "veneer:variants",
  "suffix": "frozen",
  "sources": { "namespace": "minecraft", "prefix": "block/" },
  "exclude": ["minecraft:block/ice"],
  "layers": [
    { "texture": "$self" },
    { "texture": "mypack:effect/frost", "blend": "screen", "opacity": 0.6 }
  ]
}
```

That gives you `minecraft:block/stone_frozen`, `minecraft:block/dirt_frozen` and so on. `$self` works in `texture`, `mask`, `palette` and `gradient_map` and gets swapped for each matched sprite.

| field | default | what it does |
|---|---|---|
| `suffix` | required | added to each sprite as `_<suffix>`, lowercase letters, digits, `_`, `.` and `-` |
| `sources` | none | `namespace` (any if left out) and `prefix`, matched against texture files like vanilla's `directory` source |
| `sprites` | `[]` | extra sprite ids to include |
| `exclude` | `[]` | sprite ids to leave out |
| `max_sprites` | `512` | if more than this match, nothing gets added and you get an error |
| `layers` | required | same as composite layers |

You need `sources` or `sprites`, or both. Every sprite option from composite except `sprite` works here too and applies to each copy, PBR included. `_n` and `_s` files under the prefix are skipped since they're not sprites.

Matching looks at files, not at what other sprite sources added, so it can't pick up another composite. A wide prefix adds up fast too. The log says how many sprites and pixels each variants source added, and warns past 2048x2048 worth.

## Templates

If the same stack of layers keeps showing up, put it in `assets/<namespace>/veneer/templates/<name>.json` and fill in the parts that change with `$` placeholders:

```json
{
  "defaults": { "color": "#FFFFFF" },
  "layers": [
    { "texture": "$base" },
    { "texture": "mypack:block/ore_overlay", "tint": "$color" }
  ]
}
```

Then use it anywhere a layer goes, in composites, variants and entity textures. It gets swapped for its layers right there, so plain layers can go before and after it:

```json
{ "template": "mypack:ore", "args": { "base": "minecraft:block/deepslate", "color": "#E0B33B" } }
```

A placeholder that's the whole value gets replaced by the arg as is, so it can be a number, a list or a whole object too. Inside a longer string, like `"mypack:block/ore_$kind"`, the arg has to be plain text or a number. `defaults` covers args you leave out. A missing arg, an arg the template doesn't use or a missing template is an error and the sprite doesn't get built.

Templates can use other templates. In variants, `$self` works inside templates too, and you can pass `"$self"` as an arg.

## Conditions

`when` goes on a layer, a template call, a whole composite, variants or entity texture, or a `veneer:ctm` entry. If it doesn't hold, the layer gets skipped like a missing `optional` one, and a whole sprite just doesn't get made. For entity textures that means the original stays.

```json
{ "texture": "create:block/andesite_casing", "when": { "mod_loaded": "create" } }
```

| field | what it checks |
|---|---|
| `mod_loaded` | a mod id or a list of them, all have to be loaded |
| `texture_exists` | a texture id or a list, all have to be real files in some resource pack. Veneer's own composites don't count |
| `not` | another condition that has to fail |
| `any_of` | a list of conditions, at least one has to hold |
| `date` | `{ "from": "12-01", "to": "12-26" }`, today's month and day falls in the range, both ends included. If `from` comes after `to` it wraps over new year |

Put more than one field in the same object and they all have to hold.

`date` gets checked when resources load, so a texture that should switch on at midnight shows up after the next reload or restart.

## Connected textures

`veneer:ctm` draws connected texture tiles from a plain block texture and a bordered one, so you don't have to paint every tile by hand. It can make the 5 tiles [Athena](https://github.com/terrarium-earth/Athena) wants, a tile sheet for [Fusion](https://github.com/SuperMartijn642/Fusion), or the numbered tiles [Continuity](https://github.com/PepperCode1/Continuity) reads from OptiFine-style `.properties`.

```json
{
  "type": "veneer:ctm",
  "format": "athena",
  "sprite": "mypack:block/glass",
  "base": "mypack:block/glass_base",
  "border": "mypack:block/glass_border"
}
```

| field | default | what it does |
|---|---|---|
| `format` | required | `athena`, a Fusion layout or a Continuity method, see below |
| `sprite` | required | for Athena the tiles come out as `<sprite>_particle`, `_vertical`, `_horizontal`, `_center` and `_empty`. For Fusion it's the one sheet. For Continuity it's the folder the tiles go in |
| `base` | required | the texture with no border, what the middle of a big wall looks like. Not for overlays |
| `border` | required | the texture with its full border, what a lone block looks like. Not for overlays |
| `overlay` | overlays only | what spills over from the neighbor, drawn all around the edges. See below |
| `corner` | none | what an inside corner looks like. Without it the outer corner of `border` gets used |
| `border_width` | 1/16 of the width, 1/4 for overlays | how thick the border is in pixels, so `1` at 16x. Capped at half the tile |
| `when` | none | only make the tiles if this holds |
| `fusion` | none | Fusion formats only, extra keys for the sheet's `fusion` metadata |

All of them have to be the same size and not animated. Veneer only makes the textures, so the Athena side is still yours to write. Point `ctm_textures` in your `athena:ctm` model at the 5 sprites:

```json
"ctm_textures": {
  "particle": "mypack:block/glass_particle",
  "center": "mypack:block/glass_center",
  "vertical": "mypack:block/glass_vertical",
  "horizontal": "mypack:block/glass_horizontal",
  "empty": "mypack:block/glass_empty"
}
```

For Fusion you get a single sprite with every tile in a grid and the `fusion` section already in its metadata. Use it in a Fusion `connecting` model like any connected texture you drew yourself.

| format | Fusion layout | grid |
|---|---|---|
| `fusion_full` | `full` | 8x6 |
| `fusion_compact` | `compact` | 5x1 |
| `fusion_pieced` | `pieced` | 5x1 |
| `fusion_simple` | `simple` | 4x4 |
| `fusion_horizontal` | `horizontal` | 4x1 |
| `fusion_vertical` | `vertical` | 1x4 |
| `fusion_overlay` | `overlay` | 6x3 |

`fusion_compact` has fewer tiles, so outer corners fall back to the lone block tile, which is how Fusion's compact layout works anyway. `fusion_pieced` uses the same 5 tiles, but Fusion cuts them into quarters and puts every corner together on its own, so it looks like `fusion_full`.

Anything else Fusion reads from the `fusion` section, like `render_type`, `emissive` or `connections`, goes in a `fusion` object on the `veneer:ctm` entry and gets copied over as is. `type` and `layout` come from `format`, so you can't set those there. `fusion_simple` doesn't know about diagonal neighbors, so it never draws inside corners.

For Continuity, point `sprite` at the folder your `.properties` file sits in, like `mypack:optifine/ctm/glass`. Veneer hands out numbered tiles there in the order the method expects, and you write the `.properties` next to them yourself:

| format | `method=` | `tiles=` |
|---|---|---|
| `continuity` | `ctm` | `0-46` |
| `continuity_compact` | `ctm_compact` | `0-4` |
| `continuity_horizontal` | `horizontal` | `0-3` |
| `continuity_vertical` | `vertical` | `0-3` |
| `continuity_horizontal_vertical` | `horizontal+vertical` | `0-6` |
| `continuity_vertical_horizontal` | `vertical+horizontal` | `0-6` |
| `continuity_overlay` | `overlay` | `0-16` |
| `continuity_random` | `random` | `0` to `count - 1` |

```properties
method=ctm
tiles=0-46
matchBlocks=mypack:glass
```

### Random

`continuity_random` makes a handful of variations of one texture for Continuity's `method=random`, so a floor or a stone wall doesn't repeat so obviously. It only takes `base`, no `border`.

```json
{
  "type": "veneer:ctm",
  "format": "continuity_random",
  "sprite": "mypack:optifine/ctm/cobblestone",
  "base": "minecraft:block/cobblestone",
  "count": 6,
  "jitter": { "hue": 4, "value": 0.08 }
}
```

| field | default | what it does |
|---|---|---|
| `count` | `4` | how many tiles, up to `64`. Tile `0` is always `base` as is |
| `seed` | `0` | same seed, same tiles every time |
| `rotate` | `true` | tiles get turned by a random quarter turn. Needs a square texture |
| `flip` | `true` | tiles get mirrored sometimes |
| `jitter` | none | `{ "hue": 0, "value": 0 }`, nudges each tile's hue by up to that many degrees either way and its brightness by up to that fraction |

These only work on `continuity_random`. The `_n` and `_s` tiles get the same turns and flips but no jitter.

### Overlays

`fusion_overlay` and `continuity_overlay` are for stuff that spills onto the blocks next to it, like grass creeping over the top edge of dirt. Instead of `base` and `border` they take one `overlay` texture: the spill-over drawn along all four edges, see-through in the middle. Each tile keeps only the edges and corners it needs and leaves the rest see-through, and the mod stacks them on the neighbor's face. `border_width` is how far in from the edge a strip reaches, and the default of a quarter of the texture suits most overlays.

Which blocks get the overlay is set in the Fusion model or the Continuity `.properties` (`connectTiles` or `connectBlocks`), same as with hand-drawn overlay tiles.

The tiles only exist while the block atlas is loaded, so put the `veneer:ctm` entry in `assets/minecraft/atlases/blocks.json`.

If `base`, `border` or `corner` has a `_n` or `_s` next to it, the tiles get them too, cut the same way. The ones that are missing count as flat and rough. With Fusion and Iris, the sheet is also handed out at its own texture path, since that's where Fusion looks for its metadata when it builds the maps.

## Normal and specular maps

If any layer has a `_n` or `_s` texture next to it, Veneer composites those too, following [LabPBR 1.3](https://shaderlabs.org/wiki/LabPBR_Material_Standard). They're handed out when something asks the resource manager for `<sprite>_n.png` or `<sprite>_s.png`, which is how Iris finds them, so they never take up space in the block atlas.

- Layers without a map count as flat and rough.
- Normals follow `rotate` and the flips.
- Material values in `_s` (everything except smoothness) switch over instead of fading, since a halfway value means a different material.
- For that reason `_s` animations don't get vanilla's runtime interpolation.
- A real `_n` or `_s` file in a pack always wins over the generated one.

No `_n` to start from? `normal_from_height` on a layer makes one out of the layer's brightness, bright parts stick out and dark parts sink in. It's a guess, not a hand-made map, but it gives shaders something to work with. `strength` makes the slopes steeper. It wraps around the edges so blocks still tile, follows `rotate` and the flips, and a layer that does have a real `_n` ignores it. The brightness also ends up as the height in the `_n` alpha, so shaders with parallax will push dark spots in.

## Seeing what came out

Run `/veneer dump` in game. It writes everything Veneer made since the last resource reload to `.minecraft/veneer-dump/`, laid out like a resource pack: composites, variants, entity textures, CTM tiles and sheets, each with its `_n`/`_s` and an `.mcmeta` when there's animation or other metadata to keep. It runs in the background and tells you in chat when it's done. The folder gets wiped first, so copy out anything you want to keep.

Handy for checking a recipe without staring at the atlas, or for baking the results into a plain pack. Add a `pack.mcmeta` and it loads without Veneer.

For just one, `/veneer preview <sprite>` opens a screen with it blown up, its `_n` and `_s` next to it, and the animation playing. Tab completes every sprite and entity texture Veneer made. Like any texture animation it only moves while you're in a world.

## Building

Java 21.

```
./gradlew build
```

Jars end up in `fabric/build/libs` and `neoforge/build/libs`. To try it with shaders on Fabric, `./gradlew :fabric:shaderClient` launches the game with Sodium, Iris and Euphoria Patches. Drop a shader pack into `fabric/run/shaderpacks` first.

## License

LGPL-3.0-only. The text is in [COPYING.LESSER](COPYING.LESSER), which builds on the GPL in [COPYING](COPYING).
