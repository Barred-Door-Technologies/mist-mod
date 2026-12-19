# Mist SMP plugin / mod protocol

This is the contract between `mist-plugin` (Paper, server) and `mist-mod` (Fabric, client).
Both sides implement it by hand: Paper hands plugins raw `byte[]`, Fabric uses typed codecs.
Change this file and both implementations together. src/main/java/com/mistsmp/mod/network/MistProtocol.java

Current protocol version: **6**

## Principles

- The server is the only source of truth. The client renders what it is told and never decides what a player owns.
- The mod is inert unless the server registers the `mistsmp:hello` channel. On any other server it sends nothing.
- No secrets, tokens or credentials ever cross this channel or live in the mod. This repo is public.
- The protocol version changes when the wire format changes in a way older clients cannot read, or when the server depends on a new client feature to look right (4: waystones, which show a bare lodestone under the model on older mods; 6: waystones moved to waxed copper grates, which older mods draw) Other rendering or asset changes do not bump it.

## Channel registration

Plugin messaging only flows on channels both sides have registered.

- The plugin registers `mistsmp:hello` as an incoming channel. Paper advertises it to the client with `minecraft:register`.
- The mod registers `mistsmp:welcome` and `mistsmp:loadouts` as receivable. Fabric advertises them with `minecraft:register`. Paper will not deliver a plugin message to a client that has not registered the channel, so the plugin should wait for the hello before sending anything.

## Handshake

```
client                                  server (plugin)
  |   <-- minecraft:register [mistsmp:hello]
  |-- mistsmp:hello ------------------->|   protocol check
  |<-- mistsmp:welcome -----------------|   accepted
  |<-- mistsmp:loadouts (replaceAll) ---|   full snapshot
  |<-- mistsmp:loadouts (delta) --------|   whenever any loadout changes
```

- If the hello reports a protocol version the server does not support, the server disconnects the client with a message pointing to the update instructions.
- If no hello arrives within the server's timeout, the server disconnects the client with a message pointing to the install instructions (the mod is mandatory). A staff bypass permission may skip this check.

## Primitive types

All multi-byte integers are big-endian (Netty default).

| Type | Encoding |
|---|---|
| Boolean | 1 byte, `0x00` false, `0x01` true |
| Long | 8 bytes, signed, big-endian |
| VarInt | Minecraft VarInt: 7 data bits per byte, low bits first, high bit set means another byte follows. Max 5 bytes. |
| String | VarInt byte length, then that many UTF-8 bytes |
| UUID | Long most-significant bits, then Long least-significant bits |

## Messages

### `mistsmp:hello` (client to server)

| Field | Type | Notes                                      |
|---|---|--------------------------------------------|
| protocolVersion | VarInt | The mod's protocol version, currently `6`  |
| modVersion | String | e.g. `0.9.0`, for logging and support only |

### `mistsmp:welcome` (server to client)

| Field | Type | Notes |
|---|---|---|
| serverProtocolVersion | VarInt | The protocol version the server speaks |

### `mistsmp:loadouts` (server to client)

| Field | Type | Notes |
|---|---|---|
| replaceAll | Boolean | `true`: full snapshot, client discards everything first. `false`: delta. |
| entryCount | VarInt | Max 1024 |
| entries | entryCount x Entry | |

Entry:

| Field | Type | Notes |
|---|---|---|
| player | UUID | |
| cosmeticCount | VarInt | Max 16. `0` clears this player's loadout. |
| cosmetics | cosmeticCount x Cosmetic | |

Cosmetic:

| Field | Type | Notes |
|---|---|---|
| slot | VarInt | Slot wire id, see below |
| cosmeticId | String | Namespaced id, e.g. `mistsmp:cosmetic/head/top_hat`. Max 256 chars. Matches the cosmetic key in the database and the model path in the server resource pack. |
| paramCount | VarInt | Max 16. Usually `0`. |
| params | paramCount x (String key, String value) | Optional settings for this cosmetic. Key max 64 chars, value max 256. Clients ignore keys they don't know. Known: `tint` (hex color, e.g. `#FFAA00`). |
In a delta, each listed player's entry fully replaces that player's previous loadout.

Clients skip unknown slot ids and unparseable cosmetic ids instead of failing, so the server can add slots without breaking older clients in the same protocol version.

### `mistsmp:relic_projectiles` (server to client, mod 0.9.7+)

Thrown tridents that are relics. The game never sends a thrown trident's item to clients, so the plugin names them. Sent when a player starts tracking a thrown trident whose item is a relic. Only sent to players who are welcomed and have registered the channel; older mods never get it.

| Field | Type |
|---|---|
| count | VarInt (at most 256) |
| entityId | VarInt, repeated `count` times with relicId |
| relicId | String (the relic's id, for example `poseidons_fork`) |

The mod keeps the mapping until it disconnects (entity ids are not reused within a session) and draws the relic's `thrownModel` from its effects file (see ASSETS.md, Relics).

### `mistsmp:waystones` (server to client, mod 0.9.8+)

Waxed copper grates that are waystones (lodestones before protocol 6), in the player's current world, with each one's particle color. 
The mod stops drawing those blocks and their block outline, so only the waystone model 
(a display entity the plugin places on the grate) shows, and draws the waystone particles itself 
(see ASSETS.md, Waystones). On the server they stay grates: collision, mining, and drops are unchanged. 
Only sent to players who are welcomed and have registered the channel. 
Protocol 4 exists for this message: older mods would show a bare lodestone inside every waystone, so the server turns them away. Protocol 6 moved waystones from lodestones to waxed copper grates, because a lodestone hides its neighbors' faces and Sodium skipped the mod's fix for that, leaving see-through faces next to every waystone. Older mods would draw the grate, so the server turns them away too.
5: spawn ward particles, which older mods don't draw)****

| Field | Type |
|---|---|
| replaceAll | Boolean |
| addedCount | VarInt (at most 4096) |
| x, y, z, color | VarInt each, then String (`#RRGGBB`, or empty for the default color), repeated `addedCount` times |
| removedCount | VarInt (at most 4096) |
| x, y, z | VarInt each, repeated `removedCount` times |

The plugin sends `replaceAll = true` with every waystone in the world right after welcome and after each world change (split into more messages, the rest with `replaceAll = false`, if there are over 4096), then one message per waystone placed, broken, or recolored. A recolor is an add for a waystone the mod already has; it replaces the color. The mod clears the list on disconnect.

### `mistsmp:emitters` (server to client, mod 0.9.9+)

Blocks in the player's current world that give off mod-drawn particles, each with the name of its emitter 
file (`assets/mistsmp/emitters/<id>.json`, see ASSETS.md). Spawn wards are the first user. 
Only sent to players who are welcomed and have registered the channel. 
Protocol 5 exists for this message: older mods would show spawn wards without their particles.

| Field | Type |
|---|---|
| replaceAll | Boolean |
| addedCount | VarInt (at most 4096) |
| x, y, z, id | VarInt each, then String (at most 64 characters), repeated `addedCount` times |
| removedCount | VarInt (at most 4096) |
| x, y, z | VarInt each, repeated `removedCount` times |

The plugin sends `replaceAll = true` with every emitter block in the world right after welcome and 
after each world change (split into more messages, the rest with `replaceAll = false`, if there are over 4096), 
then one message per block added or removed. An add for a block the mod already has replaces its emitter. 
The mod clears the list on disconnect.

### `mistsmp:lore_book` (server to client, mod 1.0.2+)

Opens the lore book screen. Sent when a player reads a lore book they hold, or a book in the archive. Only sent to clients that registered the channel; the server tells older clients to update instead, so the protocol version is unchanged.

| Field | Type | Notes |
|---|---|---|
| bookId | Long | The book's id |
| title | String | At most 64 characters |
| body | String | At most 50,000 characters. Blank lines separate paragraphs |
| footer | String | Shown in italics after the text, e.g. who returned it to the archive. Empty for none |

The mod keeps the text only while the screen is open and never writes it to disk.

## Slots

| Wire id | Slot | Renders when |
|---|---|---|
| 0 | HEAD | Something is worn on the head. The worn item is hidden and the cosmetic is drawn instead. |
| 1 | CHEST | A chestplate is worn. It is hidden and the cosmetic is drawn instead. |
| 2 | LEGS | Leggings are worn. Same rule. |
| 3 | FEET | Boots are worn. Same rule. |
| 4 | BACK | Wings: an elytra is worn, same rule. Capes: always, like a vanilla cape. |
| 5 | HELD | An item the cosmetic applies to is in hand. Its model is replaced in hand only; inventories show the real item. |
| 6 | FACE | Always while equipped (no vanilla item). |
| 7 | FOLLOWER | Always while equipped (no vanilla item). One per player. |
| 8 | AURA | Always while equipped (no vanilla item). Particles only. |

Wire ids are permanent once a release ships. Never reuse a retired id. Protocol 2 replaced the unreleased draft ids from protocol 1.

## Assets

Cosmetic models, textures, and definition files ship in the server resource pack, not in the mod. The mod looks them up by `cosmeticId`. If the pack has nothing for an id, the client renders vanilla for that slot. File layout and the definition format are in ASSETS.md.

## Animated titles

Titles do not use a plugin channel. They ride inside normal chat and tab list text, so they need no handshake and older clients simply see a still gradient.

The plugin sends an animated title (brackets included) as one text component per letter, each already colored as a gradient from the first to the second color. Each letter's `insertion` field holds a marker:

```
mistfx:1;fx=shimmer;mo=none;gl=1;sp=4.0;a=4BECD7;b=FFFFFF;i=3;n=10
```

| Key | Meaning |
|---|---|
| `fx` | Color effect: `static`, `flow`, `shimmer`, `pulse`, `rainbow`, `sparkle`, `ember` |
| `mo` | Motion: `none`, `wave`, `float`, `shake`, `glitch` |
| `gl` | `1` for a soft breathing glow (colored text shadow) |
| `sp` | Seconds per cycle |
| `a`, `b` | First and second color, `RRGGBB` |
| `i`, `n` | This letter's position and the title's length |

The mod recolors and moves marked letters every frame (`client/title/TitleEffects`, hooked in `FontGlyphMixin`) and ignores the marker on shift-click. Unknown keys or values fall back to the still gradient, so the server can add looks without a mod release. The Reduce Motion key bind shows every animated title as its still gradient.