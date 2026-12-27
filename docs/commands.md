# Command reference

The root command is `/devtool`, with `/att` as an alias.

The alias is a fallback, not a guarantee. Minecraft resolves duplicate command names by last registration wins, and an alias never displaces another command's own name. So a mod claiming `devtool` leaves `/att` working. But a mod whose own command **is** `att` takes the alias, and nothing reports that this happened.

Every subcommand requires permission level 2, whether typed or run from a bundle. A bundle runs as its caller, so a caller below level 2 cannot run any of them from a bundle either.

An unknown subcommand fails and, in the chat reply, names the closest real one when there is one: `/devtool logging` answers "Did you mean log?". The `ERROR` record in the log carries only the typed name. A typed word shorter than three letters gets no suggestion. Otherwise the suggestion is a subcommand one edit away; failing that, a subcommand of at least three letters that the typed word starts with, or that starts with the typed word; failing that, a subcommand two edits away. Nothing runs.

## Diagnostics

| Command | Effect |
| --- | --- |
| `devtool help` | List subcommands |
| `devtool capabilities` | Report this build's version, commands, inspection types and logging categories, read from the live registry |
| `devtool environment` | Minecraft and Forge versions, server context, dimension, difficulty, position |
| `devtool mods` | Every loaded mod id and version, one record each |

`capabilities` is derived from the running build, never from a written list, so it cannot claim a feature the jar does not have.

## Logging

| Command | Effect |
| --- | --- |
| `devtool log <category> on` | Enable a category |
| `devtool log <category> on arena` | Enable, restricted to this dimension's arena |
| `devtool log <category> on radius <n>` | Enable, restricted to within n blocks of where you stand now. The centre stays there when you move |
| `devtool log <category> on radius <n> follow` | From 1.10.0: within n blocks of you wherever you are at each event, in your current dimension. Status names it `radius=<n> follow player=<name>`; while you are offline nothing is recorded, and the first event that finds you gone writes one `LOGGING filter=paused reason=playerGone` record; it is written again only after an event of the category has found you back |
| `devtool log <category> off` | Disable a category |
| `devtool log all off` | Disable everything and clear all filters |
| `devtool log status` | Every enabled category and its filter |

An unknown category fails the command. From 1.13.0 the message lists the valid names (`Unknown logging category: <name>. Valid categories: block_place, ...`; before, it pointed at `devtool log status`), and the `ERROR` record carries them as `valid`.

See [logging.md](logging.md) for the categories and the record format.

## Sessions and marks

| Command | Effect |
| --- | --- |
| `devtool session start <name>` | Start a session |
| `devtool session stop` | Stop it. From 1.13.0 `devtool session end` does the same |
| `devtool session status` | Report the active session and its operator, if bound |
| `devtool session operator <player>` | Bind exactly one online player as the session's operator, by name or selector. Zero or several matches are refused. The binding ends when the session stops or the player disconnects, and every change writes an `OPERATOR` record |
| `devtool mark <label>` | Write a labelled marker record. The chat reply repeats the label, so an operator can tell which marker fired |

A session lives in memory. `session stop` forgets the session's fixture handles, but the tags stay on the entities, so a new session of the same name finds and adopts them again, on its first `fixture list` or `fixture claim`; nothing is adopted by itself. A full restart of the game or the server ends the session; only a scenario checkpoint restores one.

A session belongs to one world save. Leaving to the title screen and reopening the same save keeps it. Opening a different save stops it first, with `SESSION_STOP reason=worldChanged`, and ends its operator binding and fixtures. See [logging.md](logging.md#worlds).

## Bundles

| Command | Effect |
| --- | --- |
| `devtool bundle list` | Loaded bundles and their command counts |
| `devtool bundle show <name>` | One bundle's commands, in order, with delays |
| `devtool bundle check <name>` | From 1.15.0: say which commands of a bundle, and of the bundles it runs, would fail as written, without running anything. See [bundles.md](bundles.md#checking-a-bundle-1150) |
| `devtool run <name> [quiet=true\|false]` | Run a bundle. From 1.9.0 `quiet=` decides whether the run keeps its chat to itself; see [bundles.md](bundles.md#quiet-runs). `devtool bundle run <name> [quiet=...]` is the same |
| `devtool await chunks <x1> <z1> <x2> <z2> [timeoutTicks] [populated]` | Inside a bundle: pause it until every chunk touching that block rectangle, in the caller's current dimension, is loaded, or the timeout passes. Coordinates may be `~`-relative. Default timeout 200 ticks, maximum 12000, region capped at 1024 chunks. A timeout fails the command with `devtool.wait.timeout`; a dimension change cancels it with `devtool.wait.cancelled`. Never loads a chunk. Typed outside a bundle it checks once and reports. From 1.8.0, `populated`, as the last word, also waits until those chunks and the ones one chunk toward -X and -Z are decorated; see [bundles.md](bundles.md#waits) |
| `devtool await screenshot <label> [timeoutTicks]` | From 1.10.0, inside a bundle: pause until the client reports the latest picture this bundle asked with `devtool screenshot <label>`: `saved` passes, `failed` fails with `devtool.screenshot.failed`, no report within the timeout (default 200, maximum 12000) fails with `devtool.wait.timeout`. Refused at once with `devtool.screenshot.noReport` for a client older than 1.10.0, which never reports, with `devtool.client.waitOutsideBundle` outside a bundle, and ends on its first poll with `devtool.wait.cancelled` when the picture's player has left (`AWAIT reason=senderLost`, or from 1.11.0 `reason=targetLost` when that is another player named on `devtool screenshot`). From 1.13.0 it also waits for a picture a client step asked in this run with `screenshot=<label>` (`devtool client tooltip 0 screenshot=tooltip wait=done`, then `devtool await screenshot tooltip`), the latest under that label from either source; that needs a 1.13.0 client (`devtool.screenshot.noReport` otherwise). When the step's answer says it took no picture (`picture=notAsked` or `picture=failed`), the wait fails at once with `devtool.screenshot.failed` and the detail `step-<result>:<reason>` |
| `devtool await client <player> [timeoutTicks]` | From 1.11.0, inside a bundle: pause until that player is online with a toolkit client that has said hello (`CLIENT_HELLO`); passes at once when it already is. Default 200 ticks, maximum 12000; a timeout fails with `devtool.wait.timeout` and the detail `player=<name>`. Refused outside a bundle with `devtool.client.waitOutsideBundle`. From 1.13.0 the `AWAIT` record and the timeout's detail say `player`, `online`, `toolkitClient`, `hello`, `clientVersion` (`none` before a hello) and `allowActions` (`true`, `false`, or `unknown` before a hello); it passes with `allowActions=false` too. From 1.16.0 it stays pending while a reconnect asked with `client reconnect` is not finished, also while the old connection is still open, and both say `reconnecting` (`true` or `false`; `false` again after `inboxRejoinWindowSeconds`, 120 by default, when the client never came back). A `leave` or `quit` through the client's own request channel is not known to the server before the logout: there, wait for the logout or the next `CLIENT_HELLO` instead |
| `devtool await record <TYPE> [<field>=<value> ...] [timeoutTicks]` | From 1.11.0, inside a bundle: pause until the server writes a toolkit record of that type whose named fields have exactly those values (`devtool await record SCREENSHOT action=saved label=shot1`); a value is one word, without spaces. Only records written after the step starts count, and a `side=CLIENT` record never does. Default 200 ticks, maximum 6000; a timeout fails with `devtool.wait.timeout` and the detail `waitedFor=<type and fields>`. Refused outside a bundle with `devtool.client.waitOutsideBundle`. `AWAIT condition=record` with `waitedFor`, `matchedType` and `matchedTick` |
| `devtool await log server\|client <text> [timeoutTicks]` | From 1.11.0, inside a bundle: pause until a log line that is not the toolkit's own contains the text, in the server's log or your client's (a 1.11.0 client; an older one is refused at once with `devtool.await.noClientReport`). Only lines written after the step starts count, never a line carrying `[DevToolkit]` (records, and replies as the console or the chat logs them); plain, case-sensitive text, part of the line's message, lines cut to 1000 characters; quote a text with spaces or a trailing number (`devtool await log client "Saved screenshot"`). Single player writes one log, so there `await log server` also sees the client's lines. Default 200 ticks, maximum 6000; a timeout fails with `devtool.wait.timeout` and `waitedFor=<text>`. Refused outside a bundle with `devtool.client.waitOutsideBundle`. `AWAIT condition=log` with `source`, `waitedFor`, `matchedLine` (cut to 200), `matchedTick`, and `player` and `clientTick` for a client line |
| `devtool client await <use\|attack\|binding> [waitTicks]` | From 1.10.0, inside a bundle: pause until the latest hold of that input started in this bundle ends, judged as `wait=done` is (see [Waiting for the client](#waiting-for-the-client-1100)) |
| `devtool checkpoint arm <label> [timeoutTicks]` | Show the label to the operator, from 1.9.0 in the toolkit's prompt panel (with `Type /devtool checkpoint ack`) when their client has toolkit 1.9.0 or later, else as a title (labels over 12 characters go on the subtitle line, so they fit), and, inside a bundle, pause until they type `devtool checkpoint ack` or the timeout passes (default 1200 ticks). A timeout fails with `devtool.wait.timeout`. Only one checkpoint may be armed at a time |
| `devtool checkpoint cue <label> [chat|actionbar|title|panel] [sound]` | Show the label prominently, with a sound if asked. Does not pause. Records the cue tick. Default `panel` for a client with toolkit 1.9.0 or later, else `actionbar`; `panel` asked of an older client is shown as `actionbar` |
| `devtool checkpoint ack` | Record that the operator is ready or has acted, with the latency since they were last asked. Records only; never performs any action. From 1.10.0 no chat reply when everything it answers was armed or cued by a quiet run: the panel closing is the confirmation, and the `CHECKPOINT` record says `quiet=true` |
| `devtool assert entities count <n> within <r> [type <id>] [name <name>]` | Exact count of entities around the caller. Writes an `ASSERT` record with `expected`, `observed` and `outcome`; a mismatch fails the command with `devtool.assert.failed` |
| `devtool assert entity <uuid> present\|absent [at <x> <y> <z>]` | Whether a loaded entity has that UUID. A dying entity, at zero health in its death animation, counts as absent, with `dead=true` on the record. Absent is only a verdict when the place it should be is loaded: give `at`, or use a claimed fixture, otherwise the outcome is `unloaded` with `devtool.assert.unloaded` |
| `devtool assert entity <uuid> dimension <d>` and `within <r> of <x> <y> <z>` | Where a loaded entity is |
| `devtool assert entity <selector\|uuid> health <n>` | From 1.10.0: the current health of exactly one loaded living entity, at two decimals (`predicate=entity.health`). A dying one is compared with `dead=true`; none, several or a non-living one is refused as `assert attribute` refuses it; a fixture's UUID whose last place is not loaded is `unloaded` |
| `devtool assert player <name> dimension <d>`, `gamemode <mode>` and `health <n>` | Where a player is, how they play, and from 1.8.0 their current health, compared at two decimals: after 3.5 damage from 20, `health 16.5` passes and `health 20` fails |
| `devtool assert player <name> riding <uuid\|none>` | From 1.12.0: the UUID of what the player rides, or `none` on foot, compared without regard to case. A player who is not online is observed `offline`, which fails, `none` included |
| `devtool assert entity <selector\|uuid> passengers <n>` and `passenger <uuid>` | From 1.12.0: how many entities ride exactly one loaded entity, or whether one UUID is among them. With no passengers, `passenger` fails |
| `devtool assert attribute <target> <attribute> value <n>` | An attribute's final value, compared at two decimals. `<target>` is a selector or UUID matching exactly one living entity; `<attribute>` is the registry name, such as `generic.armor` |
| `devtool assert picture <label> color <#RRGGBB> min <n> [max <n>]`, `assert picture <label> same <otherLabel>` | From 1.14.0, in a bundle: how many pixels have a colour, or whether two regions are equal, in this run's picture under the label; use `await screenshot` first |
| `devtool assert nbt entity <selector\|uuid\|entityId> <path> <value>`, `assert nbt block <x> <y> <z> <path> <value>`, `assert nbt held <path> <value>` | From 1.10.0: one NBT value by path (see [One NBT value by path](#one-nbt-value-by-path)) against the declared value: at two decimals when the tag is a number and the value reads as one (`Health 20` matches a stored `20.0`), otherwise as exact text. The path ends at the first space outside quotes and the rest of the line is the value. A mismatch, or a path that finds nothing (`observed=missing`), fails with `devtool.assert.failed`; an unloaded block or fixture is `unloaded` |
| `devtool assert attribute <target> <attribute> modifier <uuid\|name> [amount <n>]` | Whether the attribute has that modifier, and with `amount` its amount. A name may hold spaces: every word up to `amount` is the name. A name that matches several modifiers fails with `devtool.assert.ambiguous` rather than choosing one. Vanilla gives all four armour pieces the name `Armor modifier`, so assert those by UUID. A target that matches nothing, several entities, or a non-living entity fails before any comparison and writes no `ASSERT` record |
| `devtool fixture claim <handle> <selector\|uuid\|entityId>` | Mark exactly one non-player entity as this session's fixture under a handle, by adding the tag `devtool.fx.<session>.<handle>`. A handle is letters, digits, `_` and `-`, with no dot; in the tag, every other character of the session name, a `.` or a space included, becomes `_`. Claiming, under a handle the session does not hold yet, an entity that already carries this session's tag for that handle adopts it (`adopted=true`), as after a `session stop`. Refused: a handle the session already holds, even for the same entity (so after a `fixture list` has refilled the handles, a `claim` of the same fixture fails), a handle another entity holds, and an entity that is already this session's fixture under another handle. These refusals name the other side and have no key. Changed in 1.12.0: a claim adopts an entity that carries the tag only when it is the handle's cached entity or nothing is cached. When an entity other than the cached one carries a cached handle's tag, as a copy made from the fixture's NBT does, a claim that meets it is refused with `reason=copiedTag`, an `ERROR` and a `FIXTURE outcome=refused` record naming the cached fixture (its handle as `cachedHandle`) and the carrier; before 1.12.0 it could adopt the copy. The refusal's message, and the `ERROR` record's `detail` after `to claim, in order:`, give the steps that let the claim succeed in the state found; follow them in order. A release frees a handle only when one living entity carries its tag (with two or more it is refused as a duplicate), so the steps first take the tag off the extra carriers with `scoreboard players tag <uuid> remove <tag>`. For a claim under another handle, they take the tag off every carrier but the cached fixture, which keeps its handle, then claim again. For a claim under the copied handle, they leave one carrier (the cached fixture when it carries the tag, otherwise one copy), then `fixture release <handle>`, then claim again. When the cached fixture is loaded and carries the tag, that release takes its handle and tag away. When it is not loaded, the release forgets the handle and untags only the loaded carriers: the old fixture keeps the tag on disk, and once it is loaded again the handle is a duplicate. Take the tag off it then, with the same `scoreboard` command. Two cases have no steps. When the handle asked for already belongs to another entity, the claim is refused as a taken handle first, since no step about the copy could make it succeed; the copy is not reported then, only on the next claim. When the claimed entity carries a copy and is dying, the refusal says it is dying: claim a living entity. After a claim, `${fixture.<handle>.uuid}` names the claimed entity |
| `devtool fixture list` | Each fixture of the session as `loaded`, `unloaded`, `absent`, `removing` (dying or being removed), `untagged` (found, but its tag is gone) or `duplicate` (two living entities carry the tag, listed as `carriers`), judged at its last known place; from 1.12.0 `mismatch` when the one living entity carrying the tag is not the cached fixture, with both UUIDs (`uuid` and `carrierUuid`), the handle still naming the cached one. A fixture that changed dimension keeps its UUID and is not a mismatch. A server never unloads its spawn chunks, so a fixture standing there is always `loaded` |
| `devtool fixture clear <handle\|all>` | Remove fixtures whose entity still carries this session's tag, without a death: no loot, no experience, no death events, riders left in the world. The `removed` record is written once the removal is confirmed, a tick later, with `confirmedTick`. An entity without the tag is refused (`notOwned`), a duplicate is refused, an unloaded fixture is `notLoaded`, a dying one `alreadyRemoving`. A removal not yet confirmed when the server stops is `unconfirmed reason=serverStopped`. From 1.8.0 a cleared handle is free: every fixture action treats it as unknown, and a new `claim` may take it. Its `${fixture.<handle>.uuid}` still names the removed entity until the session ends or a new claim replaces it, so `assert entity ${fixture.<handle>.uuid} absent` works after the clear, at the fixture's last place, with no `at`. From 1.9.0, `devtool fixture clear <handle|all> strict` fails with `devtool.fixture.notLoaded` after writing its `notLoaded` records (the `removed` records still come a tick later) when any fixture was not loaded, keeping that handle, so a `stopOnFailure` bundle stops there. From 1.12.0 a `mismatch` is refused (`reason=mismatch`) and neither entity is removed |
| `devtool fixture release <handle\|all>` | Take the tag off and forget the handle, leaving the entity in the world. Refused for an entity without the tag (`notOwned`) and for a duplicate; `notLoaded` for an unloaded fixture. From 1.12.0 a `mismatch` is forgotten (`outcome=forgotten`): the handle goes, its tag is taken off every loaded entity that carries it (`untagged` counts them), no entity is removed, and you claim the one you mean afresh. A released handle's placeholder is unbound at once, since its entity is still alive |
| `devtool scenario checkpoint <id> next <bundle> [clean\|fatal]` | Store, inside the world save, that `<bundle>` must be the next bundle run: its name and hash, the session, its operator, and its fixtures with their last places. Until it runs, `devtool run` of any other bundle, or of that bundle with changed text, is refused with `devtool.scenario.mismatch` naming both sides. Bundles the allowed bundle runs inside itself are not checked again |
| `devtool scenario status` | The standing checkpoint, or none, or corrupt |
| `devtool scenario complete <id>` and `abandon <id>` | Clear it, with a record. The resume bundle must not start a session itself; the resume restores the stored one, its operator and its fixtures before the bundle runs |
| `devtool reload` | Reload bundles and configuration from disk |
| `devtool save` | Save player data and every loaded world |

`reload` does not disturb an active session, enabled categories, their filters, or a bundle already running. A bundle in flight completes with the commands it started with. It writes a `RELOAD` record with `trigger=command`. The same reload also runs by itself at every server start, with `trigger=serverStart`, so a file edited while no world was open is read when the world opens. Type `reload` only after editing a file while a world is open.

`save` works on single player and dedicated servers alike, where vanilla `save-all` exists only on a dedicated server and needs permission level 4. It leaves each world's saving flag as it found it, so a `save-off` typed earlier stays off. It writes a `SAVE` record with `worlds`, `dimensions` and `durationMs`. A failure writes an `ERROR` and fails the command with `devtool.save.failed`.

**The prompt panel (from 1.9.0).** A client with toolkit 1.9.0 or later shows `checkpoint arm` and `checkpoint cue` in a panel the toolkit draws on the right of the screen, clear of the chat, the potion icons, every toast shown at that moment, the subtitles and a shown scoreboard sidebar. It goes away at `checkpoint ack` (which removes every player's panel), when an armed checkpoint's wait ends or its `timeoutTicks` pass, when the session stops or a new `session start` replaces it, at a world change, or when the player leaves. A cue's panel has no timeout of its own. F1 hides it with the rest of the HUD. Older clients see the 1.8.0 forms. From 1.10.0, while your client hides its chat history (see [Hiding the chat history](#hiding-the-chat-history-1100)), the panel also shows a quiet run's or inbox request's failure line for 10 seconds, in red under any checkpoint, which keeps the top of the panel.

`devtool run` refuses a call that does not come from the server thread. RCON runs its commands on its own thread, so start bundles from chat, the server console or the inbox instead.

**A fixture's handle is a cache; its tag is the truth.** Placeholders, tab completion and scenario checkpoints read the session's handles, and placeholders, from 1.8.0, also the UUIDs of handles cleared in the session. After a `session stop` and a new `session start` of the same name, a fixture known only by its tag is unbound in `${fixture.<handle>.uuid}` and missing from a checkpoint until `fixture list` or `fixture claim` fills the handles again. Session names that map to the same tag part, such as `my test`, `my_test` and `my.test`, share fixtures. From 1.12.0 a handle never moves to an entity with another UUID: if a copy of a fixture's tag turns up on another entity, `fixture list` reports `mismatch` with both UUIDs, `clear` refuses it, and `release` forgets the handle and takes its tag off every loaded carrier, removing no entity, so you can claim the entity you mean afresh. A carrier in an unloaded chunk keeps the tag: when its chunk loads, a fixture command finds the handle again on that entity, under its own UUID. Before 1.12.0 the handle followed the tag, and `clear` removed the new carrier.

A 1.3.0 tag with a dotted handle, or from a session whose name had a dot, belongs to no session in 1.4.0. Remove it with vanilla `kill` or `scoreboard players tag <entity> remove <tag>`. A 1.3.0 scenario checkpoint of a dotted session resumes its fixtures as `untagged`.

See [bundles.md](bundles.md) for the file format.

## Arena

| Command | Effect |
| --- | --- |
| `devtool arena create [w] [h] [l] [block]` | Build an arena centred on you |
| `devtool arena info` | Bounds, origin, start position and construction block |
| `devtool arena reset` | Rebuild the structure and empty the interior |
| `devtool arena clear` | Empty the interior without rebuilding structure |

Width, height and length describe the **interior**. `create 20 10 20` gives twenty blocks to walk in.

One arena per dimension, stored in the world save. Creating a new one replaces the record without restoring the previous terrain.

`reset` is idempotent and safe to run at the start of every test. Neither `reset` nor `clear` removes players.

The floor lighting keeps hostile mobs from spawning inside, except slimes, which ignore light: a flat world spawns them in its slime chunks (about one chunk in ten) below y 40. Before a test with a summoned mob, keep the test alive with vanilla commands: an unbreakable helmet on an undead mob (`ArmorItems:[{},{},{},{id:"minecraft:leather_helmet",Count:1b,tag:{Unbreakable:1b}}]`; a plain helmet wears out in the sun in about two minutes) or Fire Resistance (it still looks on fire), and `effect @s minecraft:resistance 300 4 true` with instant health for yourself. A first bundle with `gamerule doMobSpawning false`, a moment of `difficulty peaceful` and `kill` for items and orbs clears a fresh world; `v42_world_prepare` in the source repository's `verification/bundles/` does that, once copied into `config/devtool/bundles/` (the verification bundles do not ship in the jar).

Creating an arena also moves your respawn point to its start position, unless `setRespawnPoint` is disabled in the config.

Minecraft revalidates a respawn point when you die, and falls back to the world spawn if the start position has become obstructed. When that happens it tells you **"Your home bed was missing or obstructed"**, which is misleading here because no bed is involved. If you die and land at world spawn after seeing that message, the arena start was blocked, not lost.

Arena commands place blocks without emptying containers first. A loot chest inside the arena's volume rolls its loot table and drops the items when `create`, `reset` or `clear` replaces it.

**These commands are destructive and do not prompt.** See the warning in the README.

## Inspection

| Command | Effect |
| --- | --- |
| `devtool inspect player [selector]` | Position, health, hunger, experience, gamemode, held items, effects, and `openContainer`: `inventory`, or the class of another container the server has open for the player. The server cannot tell the player's own inventory screen from no screen: both are `inventory`. From 1.12.0 also who rides what: `vehicle` (its type, or `none`) with `vehicleUuid`, and `passengers` (a count) with `passengerUuids` when there are any. From 1.13.0 also `spawnProtectionTicks`, the ticks left of the game's protection after a login or respawn (see [Hurting an entity](#hurting-an-entity-1130)) |
| `devtool inspect entity <selector>` | Registry id, position, motion, health, effects; from 1.12.0 who rides what, as for a player, and for a living entity the hurt details `hurtTime`, `maxHurtTime`, `hurtResistantTime`, `lastDamage` and, for 40 ticks after damage got through, `lastDamageType` and `lastDamageTrueSource` (see [logging.md](logging.md)) |
| `devtool inspect block <x> <y> <z>` | Block id, metadata, blockstate, tile entity class, and from 1.8.0 `blockLight` and `skyLight`, the stored light values (0 to 15) |
| `devtool inspect chunk [<x> <z>]` | From 1.8.0: whether the chunk holding that block column, default your own, is loaded, and when it is, its `terrainPopulated` (decorated), `lightPopulated` and `populated` flags, in one `CHUNK_INSPECT` record. Never loads it |
| `devtool find block <block> [<property=value,...>] <x1> <y1> <z1> <x2> <y2> <z2> [limit <n>]` | From 1.8.0: every position of that block in the box, in loaded chunks only. See [Finding a block](#finding-a-block) |
| `devtool inspect container <x> <y> <z>` | A container's occupied slots, one record each |
| `devtool inspect inventory [selector]` | Occupied slots across main inventory, armour and offhand, and bauble slots when Baubles is installed |
| `devtool inspect attributes [selector\|uuid] [attributeName]` | Every attribute of a living entity, default yourself, with its base value, final value and modifiers; from 1.13.0 with its limits (`min`, `max`, `ranged`), and with a name after the target only that attribute |
| `devtool entities nearby <radius>` | Every entity within the radius, one record each |
| `devtool nbt entity <selector|uuid|entityId>` | Raw NBT for an entity. A UUID or an entity ID finds a loaded entity in any dimension without the selector engine; the record says which dimension, and a miss writes an `ERROR` with the `dimensionIds` that were searched, so an entity left in a dimension that has since unloaded reads as exactly that. When a selector matches nothing, the `ERROR` record carries `selectorPermission`, `dimensionCount`, `dimensionIds`, `senderDimension` and `liveEntities` |
| `devtool nbt block <x> <y> <z>` | Raw NBT for a tile entity |
| `devtool nbt held` | Raw NBT for the held item: the stack's `tag` only. From 1.10.0 raw `nbt` refuses any word after its target other than `path=...`, inbox requests included; 1.9.0 ignored them |
| `devtool nbt entity <target> path=<path>`, `nbt block <x> <y> <z> path=<path>`, `nbt held path=<path>` | From 1.10.0: one value by path, as an `NBT_VALUE` record. See [One NBT value by path](#one-nbt-value-by-path) |

A selector matching more than one entity is an error, not an invitation to pick one. Name your fixtures and select on the name.

NBT goes to the log, never to chat, and is truncated at `maxNbtOutputLength` characters. Truncation is always reported along with the original length, so you can tell whether raising the limit would recover the rest.

Inspection reports what Minecraft and Forge expose. A modded tile entity's class is named; its contents are not interpreted.

**Inspection never loads a chunk.** `inspect block`, `inspect container` and `nbt block` check that the position is loaded before reading it. Reading an unloaded position would make Minecraft load the chunk, or generate and save it if it was never made, so a read would change the world. An unloaded position fails with `devtool.inspect.notLoaded` and an `ERROR` record naming the position and dimension. This holds in chat, in bundles and through the inbox. `inspect chunk` and `find block` (from 1.8.0) read only chunks already loaded, and neither loads a chunk nor keeps one loaded longer.

**The light fields are the stored values**, as the F3 screen shows them. A solid block stores 0 unless it gives light itself, so read the light on a face from the air block beside it. `skyLight` is the value before the time of day dims it, so an air block open to the sky reads 15 at night too.

**Loaded does not mean decorated.** The world generator decorates a chunk (trees, ores, lakes) only once its +X, +Z and +X+Z neighbours are loaded, and that decoration writes into those neighbours. So a chunk can be loaded before the decoration reaching into it has run, and a `fill` right after it loads can be partly overwritten a moment later. `inspect chunk` shows the flags, and `await chunks ... populated` waits for them.

`inspect chunk` takes block coordinates, which may be `~`-relative; from the console give absolute ones. An unloaded chunk is reported as `loaded=false`, not as a failure.

`inspect inventory` with Baubles installed adds one record per occupied bauble slot, with `section=baubles area=baubles` and the slot's type as `slotType`, for example `slot=1 slotType=ring`.

`inspect attributes` writes one `ATTRIBUTE` record per attribute, sorted by name, each followed by one `ATTRIBUTE_MODIFIER` record per modifier, sorted by UUID. A target that is not a living entity fails with an `ERROR`.

From 1.13.0 each `ATTRIBUTE` record also says `min` and `max`, the limits the game clamps the value to, read through the attribute's own clamp so a cap another mod raised shows, and `ranged=true` when either limit is finite. A limit with no bound is `none`; a limit not zero but under 0.005 is written in full in Java's `Double.toString` form, such as `1.401298464324817E-45` for `generic.maxHealth`'s `min`, rather than as `0.00`; any other has two decimals, so a limit a mod set to `Double.MAX_VALUE` prints as a 309-digit number, with `ranged=true`. When an attribute's clamp throws, its record leaves the three out and one `ERROR` per attribute name per launch says so. To read one attribute, name it after the target: `devtool inspect attributes @s generic.maxHealth` (a lone word is the target). The name is matched as the game matches it, case ignored. A name the target lacks fails the command (`Developer has no attribute named generic.nothing.`), with an `ERROR` carrying `target` and `targetUuid`; a third word is a usage error. This is the place to read what an attribute is right now.

To pin an attribute for a test, give an item that carries the modifier; vanilla applies it while the item is in the named slot, from the player's next tick:

```
give @s minecraft:stick 1 0 {AttributeModifiers:[{AttributeName:"generic.attackDamage",Name:"pin_test",Amount:-1.0d,Operation:2,UUIDMost:1001L,UUIDLeast:1L,Slot:"mainhand"}]}
```

`AttributeName` is the registered name (vanilla `generic.*` or a mod's own, as `inspect attributes` lists it). `Operation` 0 adds, 1 adds `Amount` times the base plus every operation-0 amount, 2 multiplies the total by 1 + `Amount`, so `2` with `-1.0d` forces 0. `Slot` is `mainhand`, `offhand`, `head`, `chest`, `legs` or `feet` (every slot without it). Give each modifier a non-empty `Name` and its own UUID. The list replaces the item's own modifiers. Check with `devtool assert attribute @s generic.attackDamage modifier pin_test amount -1` a tick later.

### Two commands inspect a block, and they answer different questions

`inspect block` reports **identity and state**: the block id, metadata, blockstate, and the tile entity class. It does **not** report what is inside a container. That is by design, and it is easy to mistake for the whole answer.

`nbt block` reports the tile entity's **raw NBT**, which for a container includes every occupied slot with its item id, count, damage and per-item NBT. If you want to know what is in a chest, this is the command.

```
devtool inspect block 10 64 -3
devtool nbt block 10 64 -3
```

`inspect container` reports the same contents as one parseable record per occupied slot.

One useful consequence: a container whose loot table has not yet rolled writes a `LootTable` reference **instead of** items. So `nbt block` tells "the loot has not been generated yet" apart from "these are the generated contents".

`inspect container` gives the same answer without rolling the loot. Reading any slot of such a container would make vanilla fill it, so the slots are not read. The command writes one record with `lootRolled=false` and `lootTable=<id>`, and no `occupiedSlots`, so it never reads as an empty container. A container with no pending loot table is reported as before.

NBT output is truncated at `maxNbtOutputLength`, and truncation is always reported with the original length, so a large container may need that limit raised.

### One NBT value by path

From 1.10.0, `path=<path>` after any `nbt` target writes one value instead of the whole compound, as an `NBT_VALUE` record with `path`, `found`, and `type` and `value`, or `missingAt` (the steps up to the first that found nothing). A path is keys separated by dots and list indexes in brackets, counted from 0. An index counts saved entries, not slots: vanilla saves only occupied slots, so `Items[0]` is the first saved item and `Items[0].Slot` says which slot it is in:

```
devtool nbt held path=Damage
devtool nbt held path=tag.ench[0].lvl
devtool nbt block 10 64 -3 path=Items[0].id
devtool nbt entity @p path=ForgeCaps."jawms:player_mana".currentMana
devtool assert nbt held Damage 5
```

A key with a dot, a bracket, a double quote or a space goes in double quotes, with `\"` and `\\` inside them for a quote and a backslash. A colon needs no quotes, so `ForgeCaps.jawms:player_mana.currentMana` is the same path as the last one. Forge saves capabilities under `ForgeCaps.<capability id>` for entities, block entities and item stacks, so a mod's capability value can be read when the mod saves it there.

For the held item a path reads the whole saved stack: `id`, `Count`, `Damage`, `tag` and `ForgeCaps`. Plain `nbt held` still writes only `tag`.

`value` is a number as the game stores it, without NBT's type letter (damage 5 is `5`, a health of 20 is `20.0`, a true/false flag saved as a byte `1` or `0`; `assert nbt ... Damage 5s` compares as text and fails), a string's text without quotes, or, for a compound, a list or an array, its NBT text cut to `maxNbtOutputLength` with `truncated`. `type` is `byte`, `short`, `int`, `long`, `float`, `double`, `string`, `list`, `compound`, `byteArray`, `intArray` or `longArray`.

### Finding a block

From 1.8.0, `devtool find block <block> [<property=value,...>] <x1> <y1> <z1> <x2> <y2> <z2> [limit <n>]` lists where a block is in a box of the caller's dimension, for example `devtool find block minecraft:diamond_block ~-10 0 ~-10 ~10 80 ~10`. The block is a registry id. The state, when given, is one word written as in a blockstate, such as `facing=north,half=lower`; only positions whose stored state has every value given are found. Coordinates may be `~`-relative from a player; from the console give absolute ones. Through the inbox the line is `find block ...`.

- It writes one `BLOCK_FOUND` record per position found, with `block`, `dimension`, the position and `blockState`, then one `BLOCK_SEARCH` summary with `found`, `truncated`, `chunksSearched`, `chunksSkipped` (not loaded, so not read), `chunksNotRead` (loaded, left unread once the limit was reached), the box as searched and `elapsedMillis`.
- Only loaded chunks are read, and none is loaded. `found=0` with `chunksSkipped` above 0 is not "nowhere": part of the box was not searched.
- `limit` is 1 to 1024, default 64; past it the search stops with `truncated=true`. The box covers at most 1024 chunks, or the command fails with `devtool.find.tooLarge`. Its height is clamped to 0 to 255, and a box entirely outside that fails with a message and no key.
- An unknown block fails with `devtool.find.unknownBlock`. A property the block does not have, a value it cannot take, or a property the world does not store (one worked out from the neighbours when the block is drawn, such as a fence's sides) fails with `devtool.find.badState`.
- A block half that does not store a wanted property is left out: a door's upper half stores its hinge but not its facing, so `facing=north` finds lower halves only.
- The whole search runs in one server tick, so keep boxes small.

## Hurting an entity (1.13.0)

| Command | Effect |
| --- | --- |
| `devtool heldslot <player> <0-8>` | From 1.14.0: make that hotbar slot a player's held one, from the server, whatever screen is open and with any client. Writes `HELD_SLOT`. It sets a state; `client select` is the step that selects as a player does |
| `devtool hurt <selector\|uuid\|entityId\|player> <amount> [source=<name>] [resetCooldown]` | One hit on exactly one living entity, through the game's own damage call, with one of the game's own damage sources. Writes `HURT` whatever logging is on |

- The amount is a number above zero (`4`, `2.5`). Not a number, not finite, or zero or less is refused. Records show two decimals, so an amount under 0.005 reads `amount=0.00`.
- The source, case ignored, is one of 20: `generic` (the default), `magic`, `inFire`, `onFire`, `lava`, `fall`, `outOfWorld`, `starve`, `drown`, `wither`, `cactus`, `inWall`, `hotFloor`, `lightningBolt`, `cramming`, `flyIntoWall`, `anvil`, `fallingBlock`, `dragonBreath`, `fireworks`. Each is the game's own object, so a mod that compares sources sees the real one. Another name is refused and the message lists the valid ones.
- `resetCooldown` sets the target's hurt cooldown to 0 first, so a second hit right after another is tried at its full amount.
- Refused, with no `HURT`. An unknown source, a bad amount, a target that matches no entity or several, and a target that is not living each write an `ERROR`. A usage error (too few or too many words, a word that is neither `source=` nor `resetCooldown`, or either twice) writes none: it only fails the command, and in a bundle the bundle's own failure record shows it.
- It needs no test session and no client; the console can use it. It is not an inbox verb: put it in a bundle.
- `HURT` has `target`, `targetUuid`, `source`, `amount`, `resetCooldown`, `accepted`, `healthBefore`, `healthAfter`, and for a player `spawnProtectionTicks`. `accepted=true` means the game took the hit, not that health dropped; `accepted=false` is the game refusing it, not a failed command. `ENTITY_DAMAGE` (with `entity_damage` on) comes after `HURT`, except on a hit that kills: the hits that caused a death are written before it, so on a hit that kills a running bundle's operator the order is `ENTITY_DAMAGE` (and `ENTITY_DEATH` with `entity_death` on), `OPERATOR_DEATH`, `HURT`, in one tick.
- **The protection after a login or respawn.** For 60 ticks the game refuses every source but `outOfWorld` (on a dedicated server with PvP on, `fall` gets through too), so a `hurt` then says `accepted=false` with `spawnProtectionTicks` above 0. `devtool inspect player` shows the ticks left. Give the `hurt` a `delayTicks` of 61 or more after the respawn. A player in creative or spectator mode refuses every source but `outOfWorld` at any time.

```json
"devtool client respawn wait=done",
{ "command": "devtool hurt @s 4", "delayTicks": 61 }
```

## Screenshots

| Command | Effect |
| --- | --- |
| `devtool screenshot <label> [delayTicks] [player] [hide=chat\|hud\|toasts[,...]] [find=#RRGGBB[,...]] [tolerance=<0-64>] [region=<x>,<y>,<width>,<height> [anchor=<point>]] [camera=<yaw>,<pitch>,<distance>] [burst=<2-100> every=<1-20> [clip=mp4\|gif\|sheet[,...] [slow=<1-20>]]] [land=<x>,<z>[,<x2>,<z2>] [landTicks=<1-1200>]]` | Ask a player's client to save a screenshot after the delay |
| `devtool screenshots <label> <delayTicks> <player>[@<yaw>,<pitch>,<distance>] ... [hide=<set>] [waitTicks=<1-1200>]` | From 1.15.0: ask 1 to 8 different players' clients for a picture in the same tick, each from its own camera or as it sees. In a bundle and in the inbox it waits for all of them and writes one `SCREENSHOT_GROUP`; anything but all saved fails with `devtool.screenshots.incomplete`. When one player cannot take a picture, none is asked: `devtool.screenshots.refused` names each. Equal ticks are not the same animation frame |
| `devtool tour <label> <place> ... [player=<name>] [hide=<set>] [landTicks=<0-1200>]` | From 1.16.0: one picture from each of 1 to 64 places, `[<name>@]<x>,<y>,<z>,<yaw>,<pitch>` as in `tp`, in the player's dimension. The player is held at each place until the land around is there and drawn (at most `landTicks`, 200 if not given), and is back at the first place at the end, also after a failure. The labels are `<label>-<name>` or `<label>-<number>`. In a bundle and in the inbox it is waited for and writes one `PICTURE_TOUR` and one `PICTURE_TOUR_STOP` a place; anything but all saved and back fails with `devtool.tour.incomplete`. The player is really at each place, so mobs and traps can react, and flies there. Needs a 1.16.0 client. Refused: `devtool.hold.dead`, `devtool.hold.riding`, `devtool.hold.active`, `devtool.tour.active`, `devtool.tour.playerRequired`, `devtool.screenshot.noClient` |
| `devtool tour stop [player=<name>]` | From 1.16.0: end a tour now and bring the player back; the places not yet visited are `notReached` |

- The label is 1 to 48 letters, digits, `_` or `-`. It becomes a file name, so nothing else is accepted. A refused label writes an `ERROR` and fails with a message, not a failure key.
- The delay is 0 to 600 ticks, default 0.
- The target is the named player, or else you. In a bundle that is whoever ran the bundle; through the inbox it is the inbox operator. The command's chat reply goes to whoever ran it. Without `hide`, the target sees the "Saved screenshot" chat line on their own client when the capture happens, as F2 prints it; with `hide`, no line is printed, so it cannot land in the next picture.
- The file is `screenshots/<label>-<requestTick>.png` on the target's computer, where `requestTick` is the target's world tick when the request was made. The capture includes an open inventory or menu.
- The target's client must have the toolkit installed. If it does not, nothing is sent and the command fails with `devtool.screenshot.noClient`. A client without the toolkit can still join a server that has it.
- From 1.14.0, `find=#RRGGBB[,...]` counts the pixels of up to 8 colours in the picture and gives the box around them (`PICTURE_COLOR`), with `tolerance=<0-64>` for near colours. `region=<x>,<y>,<width>,<height>`, in GUI points, gives the mean colour and a hash of that part (`PICTURE_REGION`), and `find` then searches only there. `anchor=<point>` counts `x` and `y` from a corner, the middle of a side or the center (`top_left`, `top_center`, `top_right`, `center_left`, `center`, `center_right`, `bottom_left`, `bottom_center`, `bottom_right`), so one region fits every window size; left and up are negative. Two regions with the same hash are the same, pixel by pixel. The options are the last words, in any order beside `hide`, and need a 1.14.0 client.
- From 1.16.0, `land=<x>,<z>[,<x2>,<z2>]` takes the picture only when the client has that land and has drawn it, within `landTicks=<1-1200>` (200 if not given); else there is no file and the record says `landMissing`. Every picture's record says how much land it had. See [AGENTS.md](../AGENTS.md#land-in-a-picture-from-1160).
- From 1.14.0, `burst=<2-100> every=<1-20>` takes a row of pictures, that many client ticks apart. `camera=<yaw>,<pitch>,<distance>` takes a picture from another side: 0 is behind the player, 90 at their left, -90 at their right, 180 in front; pitch 90 looks down. `clip=mp4|gif|sheet[,...]` joins the row into a video, a GIF or one image with all pictures side by side, and `slow=<1-20>` shows each picture longer. `devtool await screenshot <label>` waits for all of it. The MP4 is large, since it is not compressed: use a small window. The limits are in `AGENTS.md`, under Recording an animation.
- From 1.8.0, `hide=chat`, after the other words, leaves the chat lines out of the picture, and `hide=hud` the whole HUD as F1 does: hotbar, crosshair, hand and chat. Only the captured frame is changed: the next frame shows chat again, and the player's own F1 state comes back. From 1.16.0 a picture with `land=` is drawn that way from the moment its chunks are there until it is taken, usually for less than a second. An open screen is not hidden, and with a screen open the game draws the HUD behind it anyway, so then `hide=hud` leaves out the chat lines, the hand and the block outline, and `hide=chat` the chat lines; close the screen first with `client close`. Because F1 hides the first-person hand, a `hide=hud` picture of your own view shows no held item and no arm; use `hide=chat,toasts` for a still of a held item or a first-person animation. `hide` needs the toolkit 1.8.0 on the target's client: an older one is refused at once with `devtool.screenshot.noClient`, and nothing is sent. Without `hide`, a screenshot is as in 1.7.0.
- Known limit: with Gnetum 1.4.3 installed (a mod that spreads HUD drawing over several frames), the chat stays in a `hide=chat` picture, and the record still says `hide=chat`; without Gnetum the chat is left out. Other HUD-caching mods may do the same; none was tested. Use `hide=hud` there: it left out the whole HUD with Gnetum too.
- From 1.9.0, `hide=toasts` leaves the toasts in the top right corner (recipes, advancements, the tutorial's hints) out of the picture; they are put back, in order, right after it. The toolkit's own prompt panel is not a toast: `hide=toasts` leaves it, with any failure line it shows, in the picture; only F1 or `hide=hud` leaves it out. `hide` also takes a comma list, such as `hide=chat,toasts`, written back in the order `chat,hud,toasts`. `toasts` and lists need the toolkit 1.9.0 on the target's client: an older one is refused at once with `devtool.screenshot.noClient`, the message naming its version and 1.9.0. When the toasts cannot be reached, the picture is still taken and the client's record says `hideFailed=toasts`.
- The player actions take the same choice as `screenshotHide=chat|hud|toasts[,...]`, next to their `screenshot=`.
- From 1.10.0 a 1.10.0 client reports the picture to a 1.10.0 server once it is saved or failed, and the server writes `SCREENSHOT side=SERVER action=saved|failed` with `player`, `label`, `requestTick`, `file`, `frameClientTick` and on a failure the client's `reason`. In a bundle, `devtool await screenshot <label>` waits for it. From 1.13.0 a 1.13.0 client also reports to a 1.13.0 server the picture after a client step (`screenshot=`) and a hover's own picture in a world, so the server writes `SCREENSHOT side=SERVER` for those too. Pictures at a menu are not reported.

For a picture of a hover in another mod's screen, from 1.11.0 `client hover <x> <y> screenshot=<label>` holds the game's pointer over the point and takes the picture at the hover's last tick (see [The game's pointer, hover, and queued screen clicks](#the-games-pointer-hover-and-queued-screen-clicks-1110)). Up to 1.10.0 the toolkit could not point the mouse, and with a client older than 1.11.0 it still cannot: ask the person to hold the mouse over the item and press F2, and read the newest picture in `screenshots/`, or for your own inventory use the tooltip action's `screenshot=`.

The server writes `SCREENSHOT action=requested`, with `hide` when given. The client writes `SCREENSHOT side=CLIENT action=saved` with the file once it is on disk, or `action=failed` with a `reason`; `reason=noFile`, when no new file appeared, also names the `file`. With `hide` the client's record carries `hide` too, and `screen`, the open screen's class, when a screen was open; from 1.9.0 `hideFailed=toasts` when the toasts could not be left out. At most 8 screenshots wait on one client; more fail with `reason=queueFull`, and waiting ones fail with `reason=disconnected` when the player leaves the world.

## Client actions

Four steps a person used to do by hand, so a test can run them from a bundle or the inbox.

| Command | What the client does |
| --- | --- |
| `devtool client reconnect [awaySeconds] [logout]` | Leave the world, wait `awaySeconds` at the menu (0 to 60, default 0), and come back to the same place: the same server entry on a dedicated server, the same save in single player, saved in full before it stopped. With `logout` (1.7.0), a single-player leave logs you out as Save and Quit does |
| `devtool client respawn` | Press Respawn on the death screen, once its buttons are enabled (20 ticks). Waits up to 100 ticks for a death screen still opening. In a bundle add `wait=done` before a step that needs the living player: without it the step passes while the game still brings them back. The `screen` in its answer is the one whose button was pressed, `GuiGameOver`, not the one open afterwards |
| `devtool client close` | Close the open screen the way Escape does, telling the server when it is a container. A tick later it records what is showing |
| `devtool client quit` | Close the game. The client reports `left` first, leaves as a reconnect does, and then closes the game instead of coming back. In single player the world is saved as the game stops; on a dedicated server the client disconnects cleanly first |

- The target is you: the player typing it, the caller of a bundle, or the inbox operator through the inbox. The console, a command block and `/execute` are refused, with no key, so a bundle cannot tolerate that refusal. From 1.11.0 `client for <player> <step>` sends a step to another player's client instead, and the console may send that (see [Another player's client](#another-players-client-1110)).
- It is off unless your client allows it. The client needs the toolkit, 1.4.0 or later, and `B:allowActions=true` under `client` in its own `devtool.cfg`. Unlike the client defaults, this does not need `applyOnJoin`. In single player, reopening a world picks up a change; a client joining a dedicated server reads it at game start, so restart the client after changing it.
- At every login a 1.4.0 server says hello to such a client, and the client answers whether it allows actions. So the server refuses at once, with a key a bundle can tolerate: `devtool.client.noClient` when the client has no toolkit or one older than 1.4.0, and `devtool.client.notAllowed` when it has not allowed actions or its answer has not arrived. Neither side is ever sent a message it cannot read: a client older than 1.4.0 gets no hello, and a server older than 1.4.0 sends none, so a 1.4.0 client there never answers.
- `quit` needs a client that said hello with 1.5.0 or later. A 1.4.0 client that allows actions is refused `quit` with `devtool.client.noClient`, since it would not know the step and would never answer. A 1.4.0 client that has not allowed actions gets `devtool.client.notAllowed` instead, because the version is checked only for a client that allows actions.
- The server also refuses a respawn asked of a living player, with `devtool.client.notDead`, and any step while your client is on a reconnect, about to leave or back but not yet reported, with `devtool.client.busy`. That ends once the reconnect reports, 10 seconds after the player is back without a report, or after `inbox.rejoinWindowSeconds`. From 1.11.0 also a second `respawn` or `close` for the same player while one of its kind still waits for its answer (`devtool.client.busy`, until the answer comes or for at most 10 seconds): the two answers carry no token and could not be told apart. A step held behind a turn waiting for a teleport (see `look` and `face` under Input and screen steps) is checked again when it is released, so such a refusal then comes late, as a failure line or the bundle step's failure, with the same key; a step held behind a turn can also fail `devtool.client.teleportPending`, and its `action=requested` carries `heldForTeleport`.

The client refuses what only it can know. The command itself has already succeeded, so the refusal is a `reason` in the client's record and in its report to the server:

| Step | Client refusals |
| --- | --- |
| Any step | `notAllowed` when the client's own setting changed since it said hello. `busy` for a close or respawn while a reconnect is under way |
| `close` | `noWorld`, `noScreen`, `deathScreenUseRespawn` (use `respawn`), `credits`, `bedScreen`, `loadingScreen`, `busy` (a close still pending). After closing, `failed reason=stillOpen` when another mod kept or reopened the same screen |
| `respawn` | `noWorld`, `credits`, `hardcore` (the button means Spectate World there), and, after waiting, `notDeadYet`, `noDeathScreen` or `timeout`. `busy` for a second respawn |
| `reconnect` | `noWorld`, `realms`, `openToLan` (stopping a world open to LAN would throw every other player out), `noServerData`. `busy` while a close or respawn is still pending |
| `quit` | `noWorld`. `busy` while a reconnect, close or respawn is still pending. A world open to LAN is not refused: the game closes, and every other player is thrown out with it |

The server writes `CLIENT_ACTION action=requested` before sending. The client writes `CLIENT_ACTION side=CLIENT` with `step`, `result` (`done`, `refused`, `failed`, or `left` for a reconnect or a quit leaving), `reason`, `screen` and `showing`, and sends the same as a report, which the server writes as `CLIENT_ACTION action=reported`, together with `player`, `step` and `requestTick`. From 1.10.0 both server records also carry `playerUuid` and `connection`, the number of that client's connection, so a rejoin shows a new number. A logout forgets a close, respawn or quit its client had not answered, so no answer is taken from an earlier connection. A report nobody asked for is dropped without a record. See [logging.md](logging.md).

**Put `client reconnect` and `client quit` last in a bundle.** The client leaves about a second after the request, and the bundle's later steps are lost with it: on a dedicated server they end with `senderLost`, and in single player the run is discarded when the integrated server stops. Do the work after the return in a second bundle or request.

**Closing a game whose player has no operator rights:** `client quit` then fails with `caller lacks permission`. Write `quit` into the client's own request channel, which needs no rights, or let the server inbox ask with `client for <player> quit`.

### Another player's client (1.11.0)

`devtool client for <player> <step>` sends one client step, any step in this file the lifecycle steps included, to the named online player's client instead of yours; `client for <player> await <input>` waits on that client's hold. The permission is that of `devtool`, and the console may send it. That client acts only when its own `allowActions` is true.

- The refusals (`noClient`, `notAllowed`, `dead`, `busy`, `notDead`) are the target's and name it in the reply and the `ERROR` record (a single inbox request's result has the key alone in `detail`, a `run`'s in `firstFailure`); a player who is not online is refused with `devtool.client.noPlayer`.
- `face <selector>` and `expect=` resolve as for the target (`@s` is the target), in its dimension; `wait=`, `expect=` and `client await` wait on the target's answer. A timeout or a cancel names the target after its key (`devtool.wait.cancelled: player=Bob`), and the `AWAIT` record has `player`. The target leaving cancels the wait with `AWAIT reason=targetLost`; a wait on your own client still ends `reason=senderLost`.
- A late failure of a forwarded step sent by a single inbox request is shown to the inbox operator, as `[DevToolkit] Inbox request 'client for Bob use' failed: <reason>`.
- The server's `CLIENT_ACTION` records name the target as `player` and add `forwardedBy`, the sender's name or `server`; a 1.11.0 client writes `forwardedBy` on its own record too. An older client is sent the step as before.
- `/execute` never sends a step to the client of the entity it runs as.
- Use `devtool await client <player>` in a bundle before the first step sent to a second client.

### Reconnect and logout

In single player a reconnect does not log you out unless asked: its leave stops the world without the quitting packet the pause menu sends, so the server never writes `left the game` and `PlayerLoggedOutEvent` does not fire. A test of what a mod does at logout then passes for the wrong reason. Add `logout` (`client reconnect 3 logout`, toolkit 1.7.0 on client and server) to leave as Save and Quit does. On a dedicated server every reconnect logs you out. The records say `logout=true` or `false`, and when the client is back the server writes one `CLIENT_ACTION action=returned` with the player, the UUID, the inbox request's id, the time away, the logout and the connection, before the inbox resumes.

**The join name's case.** The game keeps the single-player host's data in `level.dat` only for a join whose name equals the world owner's exactly, with case, and in `playerdata/<uuid>.dat` otherwise. With a real account the first join of a launch can carry the account's spelling and later joins the launch name, so a reconnect reads the other copy. The toolkit writes `WARNING reason=hostNameCase` at such a join. Launch with the account's exact case.

**`save`** names, from 1.7.0, the player file it wrote for whoever ran it: `playerFile`, its size and time, and `hostDataInLevel=true` for the single-player host whose name equals the owner's exactly, with case.

From 1.9.0, in single player with `logout`, the client first opens its own "Leaving..." screen, which pauses the game, and proves the pause with two tasks on the integrated server before it leaves as Save and Quit does, in one tick; the leave can no longer stop the server under the client and freeze it. The records add `leave=paused` and `leaveWaitMs`. A pause not proven within 10 seconds ends the reconnect `failed` with `leaveTimeout`, and the player stays in the world; another screen in its place, or a leave by the player, ends it `failed` with `leaveInterrupted` before anything is sent. `leave` says `paused`, or `notPaused` when the game never read as paused. After a leave by the player the client cannot report the failure: the server sees an ordinary logout, and the inbox's rejoin window decides when the suspension ends.

### A reconnect, step by step

1. The client writes `result=left` and reports it.
2. It waits at least 5 ticks and one second, so the run that asked for it is answered first, stops reading the connection, and lets what it already received be handled.
3. It leaves. In single player it stops the integrated server and waits at the title screen; on a dedicated server it disconnects as the pause menu does.
4. At any menu, after at least 20 ticks and the away time, it rejoins.
5. Back in the same world, the server says hello again, and the client writes and reports `result=done` with `awayMs`.

If the connection fails, a different world is joined, the save is gone, or the client is not back within 60 seconds after the away time (4 minutes more while a single-player world is still loading), the client writes `result=failed` with `connectFailed`, `joinedElsewhere`, `saveNotFound`, `loadAborted`, `notAtMenu` or `timeout`, and `folder` in single player. That record cannot reach the server.

A reconnect does not take you to another server or world, and it does nothing at the title screen: once the client is at the menu, no server can reach it. At the menu, the [client request channel](#the-client-request-channel) is the way in.

### A quit, step by step

1. The client writes `result=left` and reports it.
2. It waits as a reconnect does, so the run or request that asked is answered first, and stops reading the connection.
3. On a dedicated server it disconnects as the pause menu does. Then it closes the game. In single player the integrated server stops with the game and saves the world.

There is no `done`: `left` is the client's last record. The inbox closes, with `operatorLeft` on a dedicated server, or `serverStopped` or `operatorLeft` in single player. A quit is not a reconnect: the inbox is not suspended, and nothing starts the game again. That stays with you.

## Player actions

From 1.7.0, small player actions on your own client. Same rules as the client actions: your own client (from 1.11.0, or a named player's with `client for`), the toolkit on it, and `B:allowActions=true`.

| Command | What the client does |
| --- | --- |
| `devtool client select <0-8>` | Make that hotbar slot the held one |
| `devtool client use` | One right click on what the crosshair is on |
| `devtool client attack` | One left click on what the crosshair is on |
| `devtool client hold use\|attack <ticks>` | Keep the input down for 1 to 1200 ticks, then let go |
| `devtool client drop [all]` | Drop one of the held item, or the whole stack |
| `devtool client inventory` | Open the inventory, as its key does |
| `devtool client tooltip <0-40> [advanced] [shift] [ctrl] [alt]` | Show the inventory with that slot's tooltip and write its lines into the log; close after `showTicks=<ticks>` (default 20) |

- Any action takes `delay=<ticks>` (0 to 1200) before it acts, and `screenshot=<label>` with `screenshotDelay=<ticks>` (0 to 200) for a picture after it. From 1.8.0 `screenshotHide=chat|hud`, with `screenshot=`, leaves the chat lines or the HUD out of that picture, as `hide` does for `devtool screenshot`; a client older than 1.8.0 is then refused with `devtool.client.noClient`. From 1.9.0 also `toasts` or a comma list, for which a client older than 1.9.0 is refused.
- `client use` on the default route calls the interaction directly: it counts one press of the use binding, which the game turns into its own right click, so its right-click code runs the interaction, with no raw mouse event. RLCombat's off-hand attack listens to the raw `MouseEvent`, so it needs `route=queue`.
- A click goes through the game's key handling. The game's and Forge's events of the click fire as for a person; the raw mouse events do not on this default route (see the routes below). `result=done` means the toolkit made the input; read what the game did from its own records or an inspection.
- The player actions do not move or turn you. Aim in the bundle with `tp @s ~ ~ ~ <yaw> <pitch>`, or from 1.9.0 with `client look` or `client face` (below).
- A server teleport can read you as "not on ground" for up to 20 ticks: the client answers it with a position packet whose on-ground flag vanilla always sets to false, and the server keeps that until the client sends its on-ground state again, with its next movement or, after a teleport to the position, yaw and pitch it last reported, only with the position it re-sends every 20 ticks. A mod rule that acts only on the ground sees all of it; put at least 21 ticks (`"delayTicks": 21`) between such a `tp` and the step under test, or teleport to a spot more than 0.03 blocks away (for example a 0.05 block offset), or with a different yaw: the client sends a position only after a move of more than about 0.03 blocks (the square root of 9.0E-4), so a 0.01 offset changes nothing.
- The server refuses a client older than 1.7.0 (`devtool.client.noClient`), one that does not allow actions, a click, hold, drop or tooltip asked of a dead player (`devtool.client.dead`), and anything during a reconnect. The client refuses `noWorld`, `screenOpen`, `unbound`, `emptySlot` and `modifierUnavailable`.
- A `hold` writes `result=started` when the input goes down and `result=done` when it is released, with `heldTicks` and `released`: `done`, `left`, `died`, `screenOpen`, `focusLost` (the window had focus at the start and lost it) or `nextAction`. No input stays down after a release.
- A `tooltip` writes one record when the view closes: `slot`, `item`, `count`, `lines` (the count), `line1` and on (up to 200 in the client's own record, the first 20 in the server's), `keys` and `keysSeen` with modifier keys, and `closed` (`done`, `person`, `replaced`, `died`, `left`).
- Every client record says whether the game window had focus (`focus`). See `AGENTS.md`, Player actions, for every field.

### Waiting for the client (1.10.0)

In a bundle, a client step can pause the bundle until its client reports, and fail with the client's reason. All of it is decided on the server; the client is sent the step's words without these options, so a 1.9.0 client works too (without `alive` and `health`; `face ... expect=` needs a 1.10.0 client and is refused at once for an older one with `devtool.client.expectNeedsNewClient`).

| Option or step | Effect |
| --- | --- |
| `wait=started\|done` | On the player actions, `key ... press\|hold`, `look`, `face`, `view`, `record` and the screen steps, and from 1.11.0 on `respawn` and `close` (not on `reconnect` or `quit`, whose leave ends the bundle). `done` waits for the final answer: `done` passes; `refused`, `failed` or `left` fails with `devtool.client.actionFailed` (`result=refused reason=screenOpen` in the detail); a hold or turn released other than `done` fails with `devtool.client.releasedEarly` (`released=focusLost heldTicks=12`). `started` passes on the first answer that is not a refusal; a hover with `item=` or `screenshot=` needs `done`, since it judges the tooltip and takes the picture at its end |
| `wait=server` | From 1.11.0, on `look`, `face` and `select`: waits as `done`, then until the server sees the result: the rotation within 0.5 degrees of the client's reported end yaw and pitch (yaw modulo 360), or the held slot. Not seen by the end of `waitTicks`: `devtool.client.serverMismatch`, with `clientYaw` `clientPitch` `serverYaw` `serverPitch` or `slot` `serverSlot` in the detail. Server-side, so any toolkit client works. A paused single player sends no held slot, so there the server sees a selection only once the game is unpaused |
| `waitTicks=<1-1200>` | How long to wait, counted from the request (default 200). Cover the step's `delay` and a hold's ticks. No answer in time: `devtool.wait.timeout`; your client leaving: `devtool.wait.cancelled` |
| `expect=<selector\|uuid>` | On `use`, `attack`, `hold use\|attack` and `face <selector\|uuid>`. Resolved when asked to exactly one loaded entity in your dimension (none: `devtool.client.noTarget`; several: `devtool.client.ambiguousTarget`, both at once). A dying mob is found only by its UUID; a vanilla selector skips it. Waits as `wait=done`, and fails with `devtool.client.wrongTarget` when the client reported another entity under the crosshair, or none, and `devtool.client.targetDead` when it reported that one dying or dead |
| `client await <use\|attack\|binding> [waitTicks]` | Waits for the latest hold of that input started in this bundle to end, as `wait=done` |
| `client [for <player>] await screen [class] [timeoutTicks]` | From 1.13.0 (1.13.0 client): waits until a screen is open that is `class` (a full class name) or a subclass of it, or any screen without a class; checked at once and then each client tick. Default 200 ticks, maximum 12000. Passes with the screen in the `AWAIT` record's `screen`; no such screen in time is `failed reason=timeout` from the client and `devtool.wait.timeout` for the step. Presses nothing, so holds go on. An older client is refused at once with `devtool.client.noClient` |

- Outside a bundle these, and `await screenshot`, are refused with `devtool.client.waitOutsideBundle`, before anything is sent. From 1.13.0 one exception: a single inbox request (the command inbox or the server inbox) with `wait=started` or `wait=done` runs as a one-step run and is answered when its wait ends (see [Results and status](#results-and-status)); a request with only `wait=server` or `expect=`, without `wait=started` or `wait=done`, and `client await` are still refused there. A step without them behaves as in 1.9.0, apart from what 1.11.0 changed for every step: a turn after a teleport is held, and a screen click goes through the mouse queue.
- `wait=done` means the client reported the action done, not that the server already sees its effect: after `client select 1 wait=done`, the new held slot reaches the server in the following ticks, so a server read in the same tick (`nbt held`, `inspect inventory`) can still see the old item; give it `delayTicks` of a few ticks, or from 1.11.0 use `wait=server`.
- `CLIENT_ACTION action=requested` carries `wait` and `waitTicks`, and with `expect` the resolved `expectUuid` and `expectType`. The client's records of an entity target add `alive` and, for a living one, `health` (two decimals).
- The wait ends with `AWAIT condition=client` with `step`, `requestTick`, `mode`, `input` (for `client await`), `result`, `released`, `heldTicks`, and with `expect` `expectUuid`, `entityUuid`, `alive`; a failure is `outcome=failed` with `key` and `detail`.

### Input and screen steps (1.9.0)

`devtool client key <binding> press|hold <ticks>|release`, `keys [prefix]`, `use|attack route=event|queue` or `keepHold=true`, `look <yaw> <pitch> [over=<ticks>]`, `face <selector|uuid>` or `face block <x> <y> <z> [face]`, `view first|back|front`, `focus lost|gained`, `screen`, `click slot|button|at ...`, `scroll <amount>` and `tooltip container <slot>` are accepted and checked, here and through the inbox, and sent only to a client whose toolkit is 1.9.0 or later; an older one is refused at once with `devtool.client.noClient`, and the message names its version and 1.9.0. Each goes through the game's own input path and its record names the `route` it drove.

| Command | What the client does |
| --- | --- |
| `devtool client key <binding> press [route=queue]` | One press of a key binding by its registered name (`key.jump`, `key.forward`, or a mod's own): down for one tick, counted once |
| `devtool client key <binding> hold <1-1200> [keepHold=true] [route=queue]` | Keeps the binding down for the ticks, then lets go |
| `devtool client key <binding> release` | Ends a running hold of that binding only |
| `devtool client hold use\|attack <ticks> keepHold=true` | The player action's hold, beside the holds already running |
| `devtool client keys [prefix]` | One `KEY_BINDING` record per binding under the prefix (at most 300), with its key, category, modifier, context, and `duplicate=true` for a shared name |
| `devtool client use\|attack route=event\|queue` | A click that other mods detect: `event` also posts Forge's mouse input event; `queue` puts a real button press in the mouse queue |
| `devtool client look <yaw> <pitch> [over=<0-200>]` | Turns the view as the mouse does, at once or evenly over the ticks |
| `devtool client face <selector\|uuid>` / `face block <x> <y> <z> [face]` | Turns to an entity's eyes, or a block's centre or face centre, as the server finds it |

From 1.11.0 `look` and `face` (your own or with `client for`) are held on the server while a teleport of that player waits for the client's confirmation, and sent once no teleport has been pending at two tick ends in a row: a turn sent then could be undone by the position the server sends again after a "moved wrongly". While one of a player's steps is held, every other `devtool client` step of that player is held behind it and sent after it in order, so a click asked after a turn, even as a separate inbox request, still comes after the turn (`devtool screenshot` is not held). `action=requested` says `heldForTeleport=<ticks>` (`0` when nothing was pending, `unknown` when the server cannot tell). `face <selector>` finds its entity when it is sent. In a bundle the step pauses the bundle until it is sent; after 40 ticks still pending it fails with `devtool.client.teleportPending` (`CLIENT_ACTION action=refused reason=teleportPending`), and the steps held behind it with it. Typed or from a single inbox request, a step never sent is said later as a failure line, with `targetLost` when its player left. After `tp`, put the turn right after it (it is held for you), with `wait=server` when the next step depends on the server's view: `tp @s 0.5 4 0.5 0 0`, then `devtool client look 0 -90 wait=server`, then the click.
| `devtool client view first\|back\|front` | Sets the camera view, as F5 does |
| `devtool client focus lost\|gained` | Takes the effects of the window losing or regaining focus, without touching the window. From 1.13.0 `focus gained force=true` forces the game's own focus for a window in the back (below) |
| `devtool client screen` | Describes the open screen: one `SCREEN_INFO`, then a `SCREEN_BUTTON` per button (at most 100) and a `SCREEN_SLOT` per container slot (at most 200) |
| `devtool client click slot <n> [left\|right\|shift\|key=<1-9>]` | Clicks a container slot at its centre, through the screen's own click handling |
| `devtool client click button <id>` / `click button label=<text>` | Presses a shown button, by id or exact label. From 1.13.0 bare `shift`, `ctrl`, `alt` written between `button` and the target (`click button shift label=OK`), or after an id, are held while the screen handles the press (record: `keys`, `keysSeen`) |
| `devtool client click at <x> <y> [left\|right]` | Clicks a point, in the screen's GUI units. From 1.13.0 also with bare `shift`, `ctrl`, `alt`, as a button |
| `devtool client scroll <amount>` | Turns the wheel over the open screen, through the mouse queue |
| `devtool client tooltip container <slot> [advanced] [shift] [ctrl] [alt]` | Draws a container slot's tooltip over the open container and records its lines |

- A name that matches no binding is refused `unknownKey`, one shared by two bindings `ambiguousKey`. A binding with no key is `unbound`; from 1.15.0 a press, hold and release act on it (`bound=false` in the record) without giving it a key, and `unbound` stays only for `route=queue`, `raw=true` and an open screen. A press the game counted on another binding on the same key (or on none, as with a modifier not held) is `failed` with `notCounted` and `countedOn`. On the default route no `KeyInputEvent` is posted for a binding with a key; for one without a key it is, with no real key behind it; `route=queue` lets the game post its own (below). `raw=true` (on `press` and `hold`) also holds the key in the keyboard library's own state, for mods that call `Keyboard.isKeyDown`, where the running game's library allows it (the toolkit looks for LWJGL 2's and Cleanroom's); otherwise the step is refused `routeUnavailable`. The records carry `binding`, `keyCode`, `modifier`, `context`, `route` (`binding`, `binding+raw`, `queue` or `queue+raw`), `pressedTick` and `releasedTick`; a hold writes `started`, then `done` with `heldTicks` and `released`; a press writes its record a tick later; a release ends that binding's hold with `released=released` and writes `wasHeld`.
- Holds are kept per key, so several can run at once. `keepHold=true` (on `use`, `attack`, `hold`, and a `key ... press` or `hold`) leaves running holds and a running turn going; any other step ends them with `released=nextAction`, except `keys`, `view`, a `release` and `focus`. Example: `client key key.forward hold 60`, then 10 ticks later `client key key.sneak hold 30 keepHold=true`: both held, each ending at its own time. `hold` with `keepHold` needs a 1.9.0 client. A `keepHold` step on a key already held is refused `held`. An attack, use or pick-block press made while a hand is active (a raised shield, a drawn bow) says `taken=true` or `taken=false` (drained by the game unused), or `unknown`. `taken=false` can also mean a mod took the press by polling `isPressed()` in its own tick handler while the hand was active, which empties the count the same way; read that mod's own effect.
- `route=event` posts Forge's `InputEvent.MouseInputEvent` right after the counted press, so a mod that acts on input events hears it: Spartan Shields' bash, with `client hold use 40` and then `client attack route=event keepHold=true`, which pushed and damaged the target on Cleanroom where the default route did neither. `route=queue` puts a real button press in the mouse queue at the next tick start and its release a tick later, so the game runs its whole click path, Forge's `MouseEvent` included: RLCombat's attack, which ignores every click while a hand is active, so never during a held use. On Cleanroom its swing through a cobweb and its off-hand attack came only through the queue, and a queued click during a held use did no damage; RLCombat 2.2.6 crashed a Forge development client at world start in its own code. `key key.use|key.attack press` takes the same routes; through the queue, a `key` press of a binding on a keyboard key goes through the keyboard queue instead (below). A click through the queue needs the binding on a mouse button; a click due while a screen is open or after `focus lost` is refused (`screenOpen`, `noFocus`) and never queued. The queue is used where the running game's mouse library allows it (the toolkit looks for LWJGL 2's and Cleanroom's); otherwise the click is refused `routeUnavailable` for the rest of the launch, the first refusal naming the exception in `detail` (from 1.14.0 also the class, field or method that was not found). The toolkit never builds a `MouseEvent`.
- `route=queue` on `key <binding> press` or `hold <ticks>` puts a real key-down event into the keyboard queue at the next tick start and the key-up at the release (the tick start after a press, or after the hold ends), so the game runs its whole key path, its own `KeyInputEvent` included, with that key's code and state (no typed character). A mod that only listens for that event hears it: Hwyla's configuration key: `client key waila.keybind.wailaconfig press route=queue` opened its configuration screen on Cleanroom, which the default route did not. A key the game reads by its code rather than a binding works the same way with an unused binding put on it: on the development client, `key.spectatorOutlines` on F1, pressed through the queue, hid the HUD as F1 does, and on Escape opened the pause menu. A binding on a mouse button goes through the mouse queue instead, for a press and a hold alike, with a queued click's release (let go a tick later unless the real button is down); a key known only by its character (a code above 255) is refused `routeUnavailable` with `detail=notQueueable`. Before the key-down is queued the game's own lookup is asked which binding it will count the press on: a press counted elsewhere, or on none, is not queued and is `failed` with `notCounted` and `countedOn` at that tick start; a hold so counted is queued anyway, with `countedOn` in `started`. A key-down due while no world is open, a screen is open or after `focus lost` is refused (`noWorld`, `screenOpen`, `noFocus`) and nothing is pressed; a key-up due then lets the binding go directly, and a tick after a queued key-up the binding is let go unless the real key is down. A queued hold writes `started` when its key goes down; one that ends before that (another step, `focus lost`, its `release`, a screen) is `refused` with that reason and no `started`. Key-ups go into the queue before key-downs at a tick start, and a default-route hold or key press of the same key started while a queued hold's or queued press's key-up is due drops that key-up, so the binding stays down with no gap; the game never reads that key-up, so a mod tracking the key through `KeyInputEvent` sees a key-down without a key-up (queue the next input too, or wait a tick past the release, when that matters). `queue+raw` also holds the key in the library's own key state while it is down. Queued events carry `System.nanoTime()` as their time, not the library's own event clock. The queue is used where the running game's keyboard library allows it (the toolkit looks for LWJGL 2's and Cleanroom's; shown working on the development client, on Cleanroom 0.7.14, and with 1.13.0 on Cleanroom 0.7.20-alpha; on Cleanroom 0.7.16 and later queued keys need the toolkit 1.13.0, since the queued keys of older toolkit versions are refused `routeUnavailable` there); otherwise the step is refused `routeUnavailable` for the rest of the launch, the first refusal naming the exception in `detail` (from 1.14.0 also the class, field or method that was not found). With this route the toolkit never builds a `KeyInputEvent`.
- `look` takes the yaw (-360 to 360; 0 south, 90 west) and pitch (-90 up to 90 down) and turns the short way round; the rotation reaches the server as the player's own. `face` turns to a point the server finds when it is asked; when not exactly one loaded entity that is not dead matches in your dimension, or the block is not loaded, it is refused at once with `devtool.client.noTarget`. A turn at once also aims a click asked in the same tick. A turn over ticks writes `started`, then `done` with `released`, and ends like a hold. Records: `startYaw`, `startPitch`, `endYaw`, `endPitch`, `turnTicks`, and `aimX`, `aimY`, `aimZ` for `face`.
- The screen steps act through the open screen's own handlers, as the game calls them for a person, so a button's action event and a container's click to the server happen as for a click. `screen` changes nothing; its `SCREEN_INFO` has `screen` (`none` with none open), `width`, `height`, `scale`, `container`, `buttons`, `slots` and `listed=buttons,slots`; only the screen's own button list and a container's slots are read, never a list or widget the screen keeps itself. `SCREEN_BUTTON` has `id`, `label` (formatting removed), `x`, `y`, `width`, `height`, `enabled`, `visible`; `SCREEN_SLOT` has `slot`, `index`, `x`, `y` (its top left corner), `item`, `count`, `enabled`.
- `click slot`: `shift` holds Shift for the click (from the press to the release on the 1.11.0 queue route, for the call only on the direct route; refused `modifierUnavailable` where it cannot be held), `key=<n>` presses that hotbar key with the slot as the hovered one, which swaps the item to that hotbar slot (refused `unbound` when the hotbar key has no keyboard key). `click button` matches the exact label as `SCREEN_BUTTON` writes it. `click` and `scroll` take `expect=<screen class>`, refused `screenChanged` when the open screen is neither that class nor a subclass. Refusals: `noScreen`, `noSlot`, `noButton` (from 1.13.0 with `present=true|false`, whether any button, shown or hidden, has that id or label, and when one has, `visible`, `enabled` and `matches`, so a hidden button tells itself apart from a missing one), `buttonDisabled`, `ambiguousButton`, and `routeUnavailable` when the screen's handlers (for a direct click) or the mouse queue (for a scroll) cannot be found. A click's record names the screen and what shows after it, the slot or button, `route=queue` or `route=direct` from 1.11.0 (`route=screen` from a 1.10.0 client), and for a slot the item in it and on the cursor (`cursor`, `cursorCount`) afterwards, as the client sees it. A click ends running holds like any action. Drag-splitting is not offered. `scroll` queues one wheel notch per unit (`route=queue`, `notches`) at the mouse's position; it says the wheel was queued, not what the screen did.
- `tooltip container` draws the slot's tooltip at its centre after the container draws, for at least 20 ticks, through the open screen's own tooltip drawing, so lines a screen adds only while drawing are there (the creative search tab's tab name, `line2=Building Blocks` for stone). It writes the final lines that drawing hands to Forge's tooltip event as `client tooltip` does, with `route=screen`, at the first frame that draws it (normally right after the step's tick); a tooltip event another mod cancelled still gives its lines, as when a tooltip-overhaul mod draws the tooltip its own way. Where the drawing method is missing it draws and records the screen's line list with `detail=noTooltipMethod`; when no frame drew it before it ended, the record has that list with `detail=notDrawn`; refused `noScreen` without a container, `noSlot`, `emptySlot`, `modifierUnavailable`. Shown on Cleanroom beside Inventory Tweaks, Mouse Tweaks and Scaling GUIs: the slot clicks and tooltip lines were the same as without them, `scale` reported Scaling GUIs' own scale, and Inventory Tweaks' sort button, clicked by its label, sorted a chest. Inventory Tweaks and Mouse Tweaks read the real mouse and keyboard (seen in their code), and the clicks neither set them off nor were disturbed by them: observed in 1.10.0 on the direct route, and in 1.11.0 on the queued default beside Inventory Tweaks and Mouse Tweaks (Scaling GUIs was not part of that check).
- `focus lost` ends the toolkit's holds and turn with `released=focusLost`, lets go of its presses and every key binding, stops the game taking the mouse, and opens the pause menu when the client's pause on lost focus is on; until the game takes focus again, queued clicks are refused `noFocus`. `focus gained` gives the game the mouse back, and is refused `noRealFocus` while the real window has no focus. Both say `emulated=true windowChanged=false`: the window itself is never touched, so a mod that asks the window sees no change.
- **Keys on a button or point click (1.13.0, client and server).** Bare `shift`, `ctrl`, `alt`, in any order: for a button between `button` and its target (`click button shift ctrl label=Hold shift` is the label "Hold shift" with Shift and Ctrl), or after an id (`click button 4 shift`); for a point after the position and mouse button (`click at 120 80 right ctrl`). Everything after `label=` is label text, so a label click takes keys only before `label=`. The keys are down while the screen handles the click and go up right after it, also when it fails, and when the click opens or closes a screen they go up before the old screen's `onGuiClosed` runs, so a closed screen leaves no sneak or sprint on. The record adds `keys` and `keysSeen`. An older client is refused at once with `devtool.client.noClient`; `modifierUnavailable` where the key state cannot be written.
- **Bare words (1.13.0).** On `tooltip`, `tooltip container`, `hover` and the button and point clicks, `shift=true` (or `ctrl=`, `alt=`, any value) is refused `badArguments` with `detail=bareWord:<key>`; write the bare word. A slot click's `shift` is its own click and is not affected.
- **Modifier keys on Cleanroom.** The tooltip's, the hover's and the click's keys are written in the same key state as `raw=true`, which the toolkit finds on LWJGL 2 and on Cleanroom; they are refused `modifierUnavailable` only where neither is found or a key does not read back, not on Cleanroom as such (earlier notes said otherwise). With 1.13.0, `tooltip 0 shift`, `tooltip container 36 shift` and a hover with `shift` wrote `keys=shift keysSeen=shift` on the Forge development client and on Cleanroom 0.7.20-alpha, in single player and on Cleanroom's dedicated server. The checks used no item with a Shift-only tooltip line, so this shows that the game read Shift as held, not the line itself.
- **Game focus (1.13.0, client and server).** Every input record that has `focus` also says `gameFocus` (the game's own focus, which a mod reading keys only while the game has focus goes by) and `forcedFocus`. A held attack digs only with the game's own focus: in a window in the back it is one click, with `gameFocus=false`. `client focus gained force=true` is a test-only step that sets the game's focus field directly, without the window. Refused `noWorld`, `screenOpen`, and `pauseOnLostFocus` when the client's pause on lost focus is on; already focused, it answers `done` and forces nothing. While forced the game acts focused, so a held attack really mines blocks. The force ends at `client focus lost`, a screen opening, leaving the world, something else clearing the focus, or the first tick the real window has focus, each with one `FOCUS side=CLIENT forced=false` and its `reason`: `focusLost`, `screenOpened`, `leftWorld`, `focusCleared` or `windowFocused`. From 1.15.0 a held attack goes on digging when the window comes to the front in the middle of it. With the window in front, a force asked after `client focus lost` ends at once with `windowFocused`, and a force already ended writes no `leftWorld` when you quit. Seen on the Forge development client with its window in the back: a held attack left the block without the force and dug it with the force on. What the cursor does during and after a forced focus has not been observed (it needs a person watching the window), so it is not stated here.


#### The game's pointer, hover, and queued screen clicks (1.11.0)

These need a 1.11.0 client; an older one is refused with `devtool.client.noClient`, naming its version and 1.11.0.

- `client hover <x> <y> [shift] [ctrl] [alt] [ticks=<1-200>] [expect=<screen class>] [item=<item id>|item=none] [probe=true] [screenshot=<label>] [park=true]` holds the game's pointer at that point of the open screen for the ticks (default 20); your real cursor does not move. The `HOVER` record says whether the pointer was placed, whether a tooltip was seen drawn through Forge's tooltip drawing (`tooltip=drawn` with its `item` and lines, or `tooltip=notObserved`), the picture, and whether the pointer was put back (`restored`) or parked. With `item=`, a missing tooltip is `noTooltip` and another item `wrongItem` (`devtool.client.noTooltip`, `devtool.client.wrongItem` with `wait=done`). The lines are those of Forge's `RenderTooltipEvent.Pre`, before wrapping, also when another mod cancels the drawing; nothing is decided before a frame was drawn at the point (`detail=noFrame` when none was). From 1.13.0 (client and server) bare `shift`, `ctrl` and `alt` are held for the whole hover and go up at its end, when its screen is no longer open or another is about to open, and at `client focus lost`; a real loss of the window's focus lets them go only if the hover started with the window focused, so a hover started in a window in the back keeps them. The record adds `keys` and `keysSeen` (what the game read at the last tick). From 1.13.0 a hover without `screenshot=` writes no `picture` field. From 1.15.0 (client and server) `wait=started` goes on after the first frame drawn with the pointer in place, while the hover lasts; use `wait=done` with `item=` or `screenshot=`, since the tooltip is judged and the picture taken at the end, and a next step that moves the pointer or changes the screen ends the hover before that.
- **What a hover can judge.** From 1.12.0 every `HOVER` record says `watched=forgeTooltipEvent`: the hover sees only a tooltip drawn through Forge's tooltip drawing. `tooltip=notObserved` is not "no tooltip". A mod that draws its own tooltip box, as many do for their own buttons, is not seen. For a mod's own control, take a picture with `screenshot=` and judge the picture; judge `item` and the lines only for an item's tooltip. For example, a hover over a chest slot holding stone with `item=minecraft:stone wait=done` ends `done` with `tooltip=drawn item=minecraft:stone line1=Stone`. A hover over a mod's own button with `screenshot=modbutton` can end `tooltip=notObserved` while the picture shows the button's tooltip, because the mod drew it its own way: judge that one by the picture.
- `probe=true` (1.12.0, needs a 1.12.0 client and `item=`) never fails on what the hover saw: it ends `done` with `matched=true` or `matched=false`, so a waited probe lets the bundle go on. A probe that ends `matched=false detail=noFrame` proves nothing. Without `item=` it is refused `badArguments` with `detail=probeNeedsItem`. The refusals that are not about what was seen (`noScreen`, `screenChanged`, `badArguments`, `routeUnavailable`) still fail a probe.
- `client pointer park` parks the pointer at the first free corner of the screen (`noFreePoint` when none is free); `client pointer release` gives it back. Record: `POINTER`.
- `client click` goes through the mouse queue by default, with the pointer held at the click point, so mods that act on Forge's screen mouse events receive it. `route=direct` keeps the 1.10.0 call into the screen's own click handling. When the queue cannot be used, the click goes the direct way with `fallback=noPointer|noMouseQueue|noKeyQueue|focusLost`. The record says `route=queue` or `route=direct`. A queued press is always followed by its release: when the queue cannot take the release, the screen's own release handler gets it, the screen's pressed button is cleared, and the click is `failed reason=releaseNotQueued` (`detail=eventButtonKept` when that button could not be cleared).
- `client type <text>` types the rest of the command (1 to 256 characters, no control characters; option words at the end such as `route=` are options, `wait=` anywhere is the bundle's) into the open screen, and `client type key=<backspace|delete|enter|escape|tab|left|right|up|down|home|end> [times=<1-100>]` presses an editing key. By default each character goes into the keyboard queue as a person's key: the key a US layout types it with goes down carrying the character, then up, one character a client tick, so Forge's screen keyboard events fire and a mod's own field that listens there (HEI's search) gets it. Shift is not held: a capital travels on its letter's key with the capital itself. A character no key gives goes in on key 0. A typed letter that is also a key binding acts as a person's key would (`e` closes an inventory with no focused field, a digit over a slot swaps it). Ctrl combinations are not offered. `route=direct` calls the screen's key handling only. Where the queue cannot be used: `route=direct fallback=noKeyQueue` or `fallback=focusLost`. Click a field first: the text goes to what has the focus. With `wait=` and no `waitTicks` the wait is the characters plus `delay` plus 40 ticks, at least 200. The `TYPE` record has `chars` or `key` and `times`, `route`, `typed`, and `fieldText`, the focused vanilla text field's text afterwards, cut to 100. Refused `noScreen`, `badArguments`, `routeUnavailable`; `failed reason=screenChanged` or `queueFailed` when it stops part way. `client key` with a screen open is still refused `screenOpen`.
- `client config <modid>` opens the config screen the mod's Config button in the Mods list opens, returning to the open screen, or in play to play; over an open container the screen is made first, and only then is the container closed as Esc closes it (`closedContainer=true`); a refused or failed `config` leaves it open. Refused `noMod` (no loaded mod of that id) and `noConfigScreen` (the mod offers none); `failed reason=openFailed` when the screen's own setup threw. Record: `CONFIG_SCREEN` with `modid`, `screen`, `parent`, `showing`. In single player a config screen, like any screen that pauses the game, pauses the integrated server: the next bundle steps and inbox requests still wait until it closes. Work on it through the client request channel: from the title screen (`config`, `click`, `type`, `screen`), or in a single-player world while the screen pauses it, where the channel takes `screen`, `hover`, `pointer`, `type`, `click` and `screenshot` on it (open it there with `client config` as a bundle's last step). On a dedicated server no screen pauses, and the bundle's own steps work on it.
- A click, scroll, hover, pointer, type or config step, and a `screen` or `tooltip container`, that comes while a queued click or typing is under way waits and is taken after it, in order, so a `screen` right after a `click` reads the screen the click left on the client. A screen the server opens in answer to the click (a mod's container screen, such as a backpack's) can come a round trip later, and a `screen` taken at once can then still show the screen before it: in a bundle give the click `wait=done` and the read a `delayTicks` of a few ticks, or read it again. Once 16 wait, the next is refused `busy`. A `screen` or `tooltip container` with `wait=done` sent right after a long `type` without a wait waits for the typing first, and its `waitTicks` counts from its request, so give it a larger `waitTicks`, or give the `type` its own `wait=done`. A queued click lands a tick or two after it is asked, so give it `wait=done` before a server read (`inspect`, `assert`) of what it changed. A scroll lands where the game's pointer is, so at the hover's point during a hover and at the parking point while parked.

#### Reading the camera and the HUD heights (1.12.0)

These need a 1.12.0 client; an older one is refused at once with `devtool.client.noClient`, naming its version and 1.12.0.

- `client camera` reads where you look, without moving anything, and writes `CAMERA`: the open `screen`, `dimension`, `view` (`first`, `back` or `front`), `viewEntity` (`self`, `none`, or the type of the entity you spectate, with `viewEntityUuid`), the eyes this tick (`eyeX/Y/Z`), the camera of the last drawn frame (`cameraX/Y/Z`; in first person 0.1 block in front of the eyes), `yaw`, `pitch`, `fov` (the field-of-view setting, not the drawn field of view), `guiHidden`, the crosshair's target as a player action names it, and on a hit `hitX/Y/Z` and `distance`. When it is `done`, the server writes its own `CAMERA` with the player's name, UUID and connection. It works for a dead player and takes no delay or picture. With no world it is refused `noWorld`.
- `client hud on|off` turns Forge's HUD heights' records on or off until the game closes (`client.hudHeights` turns them on from game start). While on, the client writes `HUD_HEIGHT` when the left or right height at an element's start or end changes, at most 100 records a second. Only a change is written, so a cancelled start whose heights equal the last ones written for that element and phase writes nothing: a missing `cancelled=true` does not prove that no mod cancelled. The `CLIENT_ACTION` says `hudWas` and `hud`. See [logging.md](logging.md) for the fields.

### Recording on the client (1.14.0)

`devtool client record <input|sounds|particles|camera|frames> on [seconds=<1-600>]` records on your client until `devtool client record <kind> off`, `devtool client record off` (all), the time (60 seconds if not given), 20,000 lines, or leaving the world. Its records are in the client's log, between `RECORDING action=started` and `RECORDING action=ended` with the `reason`.

- `input`: what you do with the keyboard and the mouse, for a test that you play by hand. One `INPUT_TRACE` line for each tick with input, in order and with times, and one `INPUT_CLICK` line for each attack or use with what it met. You see a chat line when it starts and when it ends; while you hide the chat, it shows in the toolkit's panel. **What you type is never recorded:** while a screen is open, every key that types something is written as `typed`.
- `sounds`: one `SOUND` line for each sound about to play, also with the volume at 0 (`muted=true`), with its category, volume, pitch, place and distance. A mod with its own sound player is not seen.
- `particles`: one `PARTICLES` line for each tick with new particles: what the world was asked for by type, and what the game really added by class. A mod with its own particle engine is not seen.
- `camera`: one `CAMERA_TRACE` line for each tick: the camera as mods left it, and as it was really drawn with the game's own tilts.
- `frames`: from 1.16.0 with `players=<1-200> [playersTicks=<1-1200>]`, starts only when one frame drew that many other players. One `FRAME_TIME` record at the end, with how many other players the frames drew (from 1.16.0), the shortest, average, longest and 99 percent frame time, how many frames took over 50 and 100 ms, and what else shapes them: the frame limit, vertical sync, focus, a pause, and the toolkit's own pictures.

A recording only reads; it never changes what it watches, and costs nothing while off.

### A body pose (1.14.0)

`devtool client pose [player]` writes a `POSE` record with the angles of the head, body, arms and legs a player was drawn with in the next frame. In first person your own player is not drawn, so it is refused `notDrawn`; use `devtool client view back` first. The same goes while you look through another entity's eyes as a spectator.

From 1.15.0 the record also has `bodyYaw` and `headYaw`, the directions in the world, and `devtool client body <yaw> [of=<player>]` turns the body your client draws a player with, at once. It is refused `headTooFar` more than 50 degrees from where the player looks, since the game would turn it back, `riding` for a rider and `notFound` for a player not in your client's world. Walking or swinging turns the body again. Nothing changes on the server.

## Holding, dimension moves and riding (1.12.0)

These run on the server and work with any client. `dimension move` and `ride` (and from 1.16.0 `land`) need a test session; outside one they fail `devtool.session.none`, and from 1.13.0 the `ERROR` record says `A test session is needed; start one with devtool session start <name>` with the step as `detail`. `hold` needs none.

| Command | Effect |
| --- | --- |
| `devtool hold <player> <x> <y> <z> [<yaw> <pitch>] ticks=<1-1200> [wait=done]` | Keeps an online player at the place, and the view when given (otherwise the view at the start), for the ticks: put back whenever they drift, fall distance cleared every tick. The place may be `~`-relative to the player. A new hold of the same player replaces the old one. With `wait=done`, only in a bundle, the bundle waits for the end and fails `devtool.hold.ended` when it ended for another reason than `done` |
| `devtool hold release <player>` | Ends the hold early. A player who is not held is not an error; a player who is not online fails `devtool.hold.notOnline` |
| `devtool dimension move <player> <dimension> [<x> <y> <z> [<yaw> <pitch>]] [wait=arrived]` | Moves an online player to another dimension without a portal, through the game's own dimension change, so mods see a real one. The position is absolute, and a whole-number `x` or `z` is taken as the block's centre, as with `/tp`. Without one, dimension 0 uses the top block above its spawn; every other dimension, the End included, needs a position. No End credits play. With `wait=arrived`, only in a bundle, the bundle waits until the client has confirmed the arrival (600 ticks at most) |
| `devtool ride mount <player> <selector\|uuid> [force=true]` | Mounts the player on exactly one loaded entity in their dimension, within 16 blocks, through the game's own riding calls. `force=true` skips the room check, as the game's forced riding does. A player rider has no riding cooldown. Taming and saddles are never checked |
| `devtool ride dismount <player>` | Dismounts the player |

A hold ends with `reason` `done`, `released`, `replaced`, `died`, `left`, `dimensionChanged`, `riding` (the player started riding), `moved` (moved more than 2 blocks by something else, not by the player's own fall through air), `sessionStopped` or `serverStopping`. While a hold runs, a `client look` or `face` and a `ride mount` of that player are refused at once with `devtool.hold.active`.

**Block clicks during a hold.** Each time a hold puts the player back, the server ignores the client's right clicks on blocks until the client confirms that move. So a block click during a hold may do nothing. Let the hold end before a click that must land. **On a ladder, you need no hold:** holding sneak stops the slide down, as in the game, with no teleport (`devtool client key key.sneak hold 1200`).

Refusals: `devtool.hold.notOnline`, `devtool.hold.dead`, `devtool.hold.riding`; `devtool.dimension.unknown` (not registered), `devtool.dimension.same`, `devtool.dimension.riding` (rides or is ridden), `devtool.dimension.dead`, `devtool.dimension.positionRequired`, `devtool.dimension.cancelled` (a mod kept the player where they were); `devtool.ride.otherDimension`, `devtool.ride.loop`, `devtool.ride.tooFar`, `devtool.ride.full` (no room, without `force=true`), `devtool.ride.cancelled` (the game or a mod refused), `devtool.ride.notRiding` (a dismount of a player who rides nothing). Records: `HOLD`, `DIMENSION_MOVE`, `RIDE`; see [logging.md](logging.md).

**Random ticks.** Crops grow and leaves decay only in chunks that get random ticks: chunks that are forced, or that a player who is **not a spectator** watches from less than **128 blocks** away, measured horizontally from the chunk's centre. A spectator never counts. A bundle's world-time waits (a delay of 20 ticks or more, `await record`, `await log server`, `await chunks`) are watched for chunks without them, and a `WORLD_TICKS` record says why: see [bundles.md](bundles.md#random-ticks-during-a-delay-1120).

## Land and blocks (1.16.0)

| Command | What it does |
| --- | --- |
| `devtool land hold <name> <x1> <z1> <x2> <z2> [dimension=<id>] [waitTicks=<1-12000>]` | Keeps the area loaded and working without a player, with one chunk more on each side. Needs a test session, and ends with it. In a bundle it waits until the land is ready |
| `devtool land watch <name> <x1> <z1> <x2> <z2> [dimension=<id>]` | Loads nothing; says whether the area unloaded meanwhile. Needs a test session |
| `devtool land release <name>` / `land list` | Ends one; writes a record for each |
| `devtool blocks snapshot <name> <x1> <y1> <z1> <x2> <y2> <z2> [dimension=<id>]` | Remembers a box of blocks in a file, at most 16,777,216 blocks |
| `devtool blocks compare <name> [from=<block>] [to=<block>] [limit=<0-1024>] [expect=<n>]` | Says which blocks changed since, and fails on another number than `expect` |
| `devtool blocks forget <name>` | Deletes the file |
| `devtool blocks count <x1> <y1> <z1> <x2> <y2> <z2> [dimension=<id>] [states=true]` | Counts the blocks of an area by name or by state, at most 4,096 chunks |
| `devtool blocks update <block> <x1> <y1> <z1> <x2> <y2> <z2> [dimension=<id>]` | Gives every such block one update, so standing lava or water can start to flow |

Forge limits how much land a mod may keep loaded: `config/forgeChunkLoading.cfg`, by default 5,000 chunks in each dimension. A `land hold` that does not fit is refused with the numbers and the setting's name; the toolkit does not change the file. The rules, the records and a worked example are in [AGENTS.md](../AGENTS.md#land-without-a-player-from-1160).

## Server speed and items (1.16.0)

| Command | What it does |
| --- | --- |
| `devtool phase start <name>` / `phase stop <name>` | Measures every server tick between the two: mean, median, 95 and 99 percent, the longest and its tick, ticks over 50 ms, new chunks, and a file with every tick |
| `devtool item snapshot <name> [player]` | Remembers the items in both hands with all the data that is saved of them |
| `devtool item compare <name> [player] [expect=same\|changed]` | Says for each hand whether the item is still the same, and names the first difference |

The tick times are the ones `/forge tps` reads; they leave out what mods, a bundle's commands included, do at the very end of a tick. What the numbers and the comparison cannot tell is in [AGENTS.md](../AGENTS.md#how-fast-the-server-runs-from-1160).

## Command inbox

| Command | Effect |
| --- | --- |
| `devtool inbox open` | Open the inbox for yourself |
| `devtool inbox close` | Close it |
| `devtool inbox status` | Say whether it is open, for whom, and whether it is suspended |

The inbox lets an AI assistant start a bundle, reload, save, run a read-only toolkit command, take a screenshot, or ask for a client action by writing a file, without anyone typing it. It is closed unless both hold:

1. `B:enabled=true` under `inbox` in `config/devtool/devtool.cfg`. It is false by default.
2. Since the current server started, a player typed `/devtool inbox open` in chat, or, with `B:openOnLocalJoin=true` under `inbox` too, you joined from this computer. See [Opening at a local join](#opening-at-a-local-join).

The open state is held in memory only. The inbox closes when the player who opened it logs out, when the server stops, when a reload finds the key turned off, or on `inbox close`. In single player, leaving the world closes it, so you open it again each time you open a world, unless `openOnLocalJoin` opens it at each of your joins. A reconnect the toolkit started itself only suspends it; see [Across a reconnect](#across-a-reconnect). Opening is refused when the key is false (the message names it), when the inbox is already open for another player, and when the command comes from a bundle (`fromBundle`), so a bundle or join automation (the bundle `join.bundle` runs when an operator joins) can never open it. The opening at a local join, below, is a separate check of the toolkit's own, made only under `openOnLocalJoin`. Typing it yourself while a bundle waits on a delay or a checkpoint is allowed. The console, a command block and `/execute` cannot open it.

The player who opened it, by typing or by a local join, is the **inbox operator**. Every request runs as that player, with that player's permissions, and a bundle it starts records `channel=inbox` and that player as `caller`.

From 1.12.0, when a bundle started by an inbox `run` begins while a session is active and no operator is bound, the inbox operator becomes the session's operator, with `OPERATOR action=bound by=inbox`; the same is checked right after each of its steps that started a session. So a bundle `devtool session start t`, `say ${operator.name}` names you without a `session operator` step. An operator already bound is kept, a `devtool session operator` step replaces it as before, and the binding lasts until the session stops or you leave. A session started inside a nested bundle, a bundle typed in chat, and a bundle from the [server inbox](#the-server-inbox-1120) get no binding this way.

### Opening at a local join

With `B:openOnLocalJoin=true` under `inbox`, as well as `B:enabled=true`, the inbox opens without anyone typing `devtool inbox open` when you join from this computer. Both are false by default.

- **Single player**: your join as the host, over the game's in-process connection. You are the host when your name equals the world's owner ignoring case, as vanilla decides who has cheats: a development launch as `mahghuuuls` joining with the account name `Mahghuuuls` is the host (from 1.6.0; 1.5.0 compared with case and stayed closed). A LAN guest never opens it. You must be allowed toolkit commands, which in single player means cheats on. The keys are read each time a world opens.
- **Dedicated server**: an operator whose client proves it shares the server's folder. When both keys are on as the server starts, it writes a fresh random secret into `config/devtool/local-join.secret`, and removes it when it stops. A client with the toolkit, 1.5.0 or later, reads that file from its own `config/devtool/`, so it finds it only when it runs from the same game folder as the server, as a development client and server sharing `run/` do. It sends the secret after joining, only to a server at 1.5.0 or later that it reached over loopback, and the server accepts it only from a loopback connection. Join with `localhost` or `127.0.0.1`: a join by your computer's LAN address sends nothing, and nothing opens. The server reads the keys when it starts, so restart it after turning them on. `allowActions` is not needed for this.

The opening writes `INBOX action=opened reason=localJoin`. From then on it is exactly as if you had typed it: requests already waiting are refused `placedBeforeOpen`, `status.json` is written, requests run as you, it closes when you leave, and a toolkit reconnect suspends it. When the inbox is already open, for you or someone else, nothing changes.

It is refused, with `INBOX action=refused`, when you may not run toolkit commands (`localJoinNotOperator`: single player with cheats off, or a non-operator on a dedicated server; written at each such join), when a client sent a secret that does not match, or not over loopback (`localJoinNotProven`, written once per player each time the server runs), and, from 1.6.0, when a single-player join over the in-process connection is not the owner's name (`localJoinNotHost`, with `owner`; check the launch name, since such a player usually has no cheats either). Nothing is written when a key is off or no secret arrived.

**Operator rights at a proven local join (1.7.0).** On a development dedicated server, with `B:localJoinOperator=true` under `inbox` as well (off by default), a player whose join passes the proof above and who is not in `ops.json` gets operator rights for that session, so the inbox opens with nothing typed. The server writes `OP action=granted`; the rights are taken back with `OP action=revoked` at the player's leave, at an orderly stop, or at the next start after a crash. A player already in `ops.json` is left as is (`OP action=kept`). Nothing is given on an online-mode server (`localJoinOnlineMode`) or to a game from another folder. Use it on a development server only: anyone who can run a game from that folder becomes an operator. See `AGENTS.md` for every case.

The dedicated-server case needs the client and the server in one game folder, so they also share `run/logs/`: the second to start archives the first one's `latest.log`, and both then write into one file, which on Windows can be left with NUL bytes that make search tools skip it. Read it with a binary-tolerant tool, keep both the current log and the dated archive, and tell the two apart by `[Server thread]` and `[Client thread]`. `AGENTS.md` covers this under "`latest.log` is not a stable identifier".

### Across a reconnect

A reconnect the toolkit started suspends the inbox instead of closing it. In single player the host is told from a LAN guest by the same name rule as the join, ignoring case (from 1.6.0). When the inbox operator's own `client reconnect`, from a request, a bundle or typed, makes their client leave, the inbox writes `INBOX action=suspended reason=reconnect` with `resumeDeadlineMillis` and stops reading requests; they wait in the folder. When the same client is back with the one-time token it was sent away with, the inbox writes `INBOX action=resumed` and reads the waiting requests, without anyone typing `inbox open`.

From 1.8.0 the inbox takes the name you come back with, which can differ in case from the one it opened with (the same UUID): `status.json` and the `INBOX` records from `resumed` on show that current name, and every `INBOX` record carries `operatorUuid`.

Between the reconnect request and the leave, the inbox already holds further requests, for at most 30 seconds (a single-player logout leave may spend up to 10 of them proving the pause), so a batch's next line runs after the return.

Every other path closes it, with a reason:

- `rejoinTimeout`: the deadline passed. That is `I:rejoinWindowSeconds` under `inbox` (default 120, 10 to 600) of wall-clock time, and it also passes while no server runs at all in single player. Keep it longer than the away time plus a world load.
- `returnedOtherRoute`: the operator logged in again, but no token arrived within 10 seconds.
- `tokenMismatch`: the token was wrong.
- `worldChanged`: a different world loaded.
- The key turned off, `inbox close`, or a dedicated server's stop.

A leave by the pause menu is an ordinary leave and closes it with `operatorLeft`. A game quit while suspended leaves `status.json` behind, as a crash does, until the next server start deletes it; the new process starts closed.

### Requests

The folder is `config/devtool/inbox/`, on the machine running the server. While the inbox is open the toolkit reads it every 10 ticks. While it is closed, no request is read and no request, claim or result file is changed. The one exception is at server start: a `status.json` left behind by a crash or a killed process is deleted, since the inbox is closed.

- A request is a file `<id>.req` holding one line of printable ASCII, at most 2,048 characters (512 up to 1.15.0). The id is 1 to 64 letters, digits, `_`, `.` or `-`. Other files are ignored.
- Write it as `<id>.tmp` and rename it to `<id>.req` when complete. The rename is required: on some systems a file written straight to its `.req` name can be read half-written.
- The toolkit claims a request by renaming it to `<id>.claimed` before reading it, so each runs at most once. Ids must be unique: a new `<id>.req` whose `<id>.claimed` is still there is never run, and only an `INBOX action=refused reason=duplicateId` record says so. It gets no result file, since one would overwrite the earlier answer.
- Requests already waiting when the inbox opens are refused with `placedBeforeOpen`, never run.
- Requests run in file-name order. A `reload` request ends the batch; the rest wait for the next poll.
- The toolkit never deletes request, claim or result files.

Accepted lines, and nothing else:

| Line | Runs |
| --- | --- |
| `run <bundle> [quiet=true\|false]` | `devtool run <bundle>`; quiet unless `quiet=false` (from 1.9.0) |
| `check <bundle>` | `devtool bundle check <bundle>` (from 1.15.0) |
| `reload` | `devtool reload` |
| `save` | `devtool save` |
| `mark <label>` | `devtool mark <label>` |
| `inspect ...`, `entities ...`, `nbt ...`, `find ...` | The toolkit command of that name, with the same arguments (`find` from 1.8.0) |
| `blocks snapshot\|compare\|count\|forget ...` | From 1.16.0: `devtool blocks ...`, answered when the work is over. Not `blocks update` |
| `phase start\|stop <name>`, `item snapshot\|compare ...` | From 1.16.0: `devtool phase ...` and `devtool item ...` |
| `screenshot <label> [delayTicks] [hide=chat\|hud\|toasts[,...]]` | `devtool screenshot`, to the inbox operator only (`hide` from 1.8.0, last; `toasts` and lists from 1.9.0). From 1.15.0 the last words may be `wait=done [waitTicks=<1-1200>]`: the request is then answered when the picture is saved, with `file` and, from a 1.15.0 client, `screen`, or `failed` with the reason in `detail`. It waits 200 ticks after the picture's own delay unless `waitTicks` says otherwise |
| `screenshots <label> <delayTicks> <player>[@...] ...` | `devtool screenshots` with the same words, answered when every picture is saved or has failed (from 1.15.0) |
| `tour <label> <place> ...`, `tour stop` | `devtool tour` with the same words; the tour is answered when it is over (from 1.16.0) |
| A command of another mod | From 1.16.0, when you put its name on `S:allowedCommands` under `inbox`; see below |
| `client for <player> <step>` | From 1.11.0: any `client` line below, sent to that online player's client instead of the operator's. The player is a plain name of 1 to 16 letters, digits or `_` |
| `client reconnect [awaySeconds] [logout]`, `client respawn`, `client close`, `client quit`, and the player actions (`client select <0-8>`, `use`, `attack`, `hold use\|attack <ticks>`, `drop [all]`, `inventory`, `tooltip <0-40> [advanced] [shift] [ctrl] [alt]`, with `delay=`, `screenshot=`, `screenshotDelay=`, `screenshotHide=`, `showTicks=` last) | `devtool client ...`, for the inbox operator's own client. `awaySeconds` is 0 to 60. Lower case only: `client Reconnect` is `badArguments`. `client quit` is answered in the tick it runs; then the game closes, and the inbox with it |

From 1.10.0 every line other than `run` runs quietly, as an inbox-started bundle does: its toolkit replies and vanilla feedback stay out of the chat, since the result file and the log carry the result, and a failure shows as one red line `[DevToolkit] Inbox request '<verb>' failed: <key>`, a `client` request named with its step (`'client close'`). A `client` step that its client reports refused or failed after the request was answered, such as `client close` with nothing open (`CLIENT_ACTION result=failed reason=noScreen`), shows one red line `[DevToolkit] Inbox request 'client <step>' failed: <reason>` when the report arrives; a `done` report shows nothing. See [bundles.md](bundles.md#quiet-runs) for what quiet mode does and does not keep out of the chat.

A leading `/` is accepted. A vanilla command, any other toolkit command, or a line starting with `devtool` is refused with `verbNotAllowed`; from 1.7.0 a line starting with `devtool` carries a `detail` with the same line without the root (`use:client respawn`). Other refusal reasons: `badArguments` (from 1.16.0 always with a `detail`: what was wrong, or `use: <form>` with the accepted form; an allowed verb with arguments it does not take, such as `client reconnect 99`, `screenshot s1 hide=all`, or `screenshotHide=` without `screenshot=`), `malformed` (empty, several lines, non-ASCII, too long, or a file over 4096 bytes), `placedBeforeOpen`, `operatorLeft` (the operator is no longer online; the inbox closes too), `duplicateId`, and `noHandler` (the toolkit's request handler is not installed yet, which cannot happen once the mod has started). An accepted request fails with `rootShadowed` when another mod has taken both `devtool` and `att`, so the request is never handed to that mod's command.

**Commands of other mods (from 1.16.0).** List their names in `devtool.cfg` under `inbox`, one on each line, and both inboxes run them with the rights of the inbox: its operator's, or the server's in the server inbox. The list is empty by default and is read at the server's start and at `devtool reload`.

```
S:allowedCommands <
    ast
 >
```

- The answer adds `replies`, the lines the command said while it ran (at most 200 of 500 characters, `repliesLeftOut` counts the rest). A failure has its `key`. Lines sent later, after the command ended, are not in it. A name that you type with two slashes in chat, such as `//wand`, is listed and sent with two.
- Commands of the game, of Forge and of the toolkit never run this way: `gameCommand` or `verbNotAllowed`. A listed name that no command has is `unknownCommand`. One `ERROR` record names such entries when the list is read, and `status.json` lists the usable ones in `allowedCommands`.
- **A listed command can do all that its mod lets it do.** List only what your test needs. The list protects against mistakes, not against a program that can change files.

### Results and status

Every claimed request except a reused id gets exactly one `<id>.result.json`, written under a temporary name and then moved into place. It holds `schemaVersion`, `id`, `request`, `verb`, `outcome` (`done`, `failed` or `refused`) and a `reason` when not `done`. A `malformed` request has no `verb`, and one whose file was unreadable or over 4096 bytes has no `request` either.

`reason` is one of:

- a refusal reason above
- `commandFailed`: the command failed, with its message in `detail`. A `run` whose bundle never started, because the bundle does not exist or a scenario checkpoint refused it, is answered this way
- `runNotStarted`: the command reported success but no run began, as when another mod cancelled it
- `bundleFailed`, `senderLost` or `serverStopped`: a run that did not finish cleanly
- `rootShadowed`
- the name of an exception that escaped while the request ran

A `run` is answered when its bundle ends, with the bundle's `BUNDLE_END` counters (`bundle`, `hash`, `executed`, `failed`, `tolerated`, from 1.10.0 `toleratedBuiltIn` and `toleratedDeclared`, `total`, `stoppedEarly`, `durationTicks`), `senderLost` or `discardedOnServerStop` when they apply, from 1.11.0 `stopKey=devtool.bundle.operatorDied` when the operator died and the bundle stopped, `firstFailure`, the failing key or message of the first command that failed, from 1.9.0 `detail` when that failure names a step to run first (an unbound placeholder: the key, then the step) and from 1.11.0 when it is a client wait's timeout or cancel (the key, then the player waited on: `devtool.wait.timeout: player=Bob`), and from 1.6.0 `resultFile`, the name of the bundle's result file when it has `"result": true` and the file was written (it is on disk before this answer appears). For a vanilla command it is often the translation key, such as `commands.fill.failed`.

From 1.13.0 a `client` request with `wait=started` or `wait=done` (and an optional `waitTicks=`), on a step that takes it, is answered when its wait ends rather than at dispatch: `done`, or `failed` with `reason=commandFailed` (or `senderLost`, `serverStopped`), the step's failure key in `key` (such as `devtool.client.actionFailed` or `devtool.wait.timeout`) and its detail in `detail`; both carry `waited=true` and `durationTicks`. It runs quietly as the one-step bundle `inbox-request-<id>`, which may go on with the operator dead, so a request file holding `client respawn wait=done` brings a dead operator back and answers once the respawn is reported. A run that cannot start is `failed reason=commandFailed` with the cause in `detail`. a request with only `wait=server` or `expect=`, without `wait=started` or `wait=done`, and `client await` are still refused `devtool.client.waitOutsideBundle`; `client await screen` with a class is `badArguments`. Read the step's own records for what the client did, rather than relying on where the answer file falls among them in time. From 1.15.0 the answer to a client step without `wait=started` or `wait=done` has `clientReport=notWaited`: `done` then says only that the step was sent.

The log differs in one detail: when a command fails, the `INBOX action=failed` record's `reason` is the command's own message, where the result file says `commandFailed` and puts the message in `detail`.

While the inbox is open, `status.json` in the same folder holds `schemaVersion`, `open`, `operator`, `operatorUuid`, `world` (the save folder), `openedWorldTick`, `openedAtMillis` and from 1.16.0 `allowedCommands`, and while suspended also `suspended`, `reason` and `resumeDeadlineMillis`. From 1.8.0 `operator` is your current name after a reconnect. It is deleted when the inbox closes and when the server stops, and a stale one is removed at server start. A request written while the inbox is suspended waits and runs after the return.

Every open, close, claim, refusal, dispatch, suspension and resume writes an `INBOX` record, from 1.8.0 with `operatorUuid`. See [logging.md](logging.md).

In single player the game pauses when its window loses focus or a screen that pauses it is open (a book, the pause menu, many mods' own screens; not the inventory), and a paused game reads no requests: a request written then gets no answer and no record until the game runs again. `noPauseOnLostFocus` under `client`, together with `applyOnJoin`, turns the focus pause off; see [Client defaults](#client-defaults).

**The pause note (from 1.8.0).** While a screen pauses a single-player game, your client keeps `config/devtool/inbox/paused.json`, with `schemaVersion`, `paused`, `screen` (the open screen's class), `sinceMillis` and `worldTick` (the last world tick the client saw). It is removed when the game runs again, when you leave the world, at every world entry and at launch, so a note from a game closed while paused does not stay. It is written only when the inbox folder already exists, from 1.14.0 also in an existing `server-inbox/`, and a client of a dedicated server never writes it. When a request gets no answer, look for `paused.json`: its `screen` says what to close.

**Use the inbox in a development or test instance only.** A mod that runs commands as the real player, as some quest or macro mods do, looks like chat to the toolkit and could open the inbox. That needs such a mod installed and configured, but it is why the inbox is off by default.


### The server inbox (1.12.0)

With `B:serverInbox=true` under `inbox` (false by default), a **dedicated** server opens a second inbox at start, in `config/devtool/server-inbox/` under the server's directory, which runs each request as the server, as the server console would, so it works with no player online. Use it on a development or test server only: whoever can write into that folder runs the inbox's lines as the server, and its `run` starts any bundle with the server's full permissions, whatever `permissionLevel` its `BUNDLE_START` shows (that is the level the toolkit checked, 2).

- It opens once the server has started (`INBOX action=opened operator=server inbox=server`) and stays open until the server stops (`action=closed reason=serverStopped`). The key is read at start, so restart the server after changing it. It needs neither `B:enabled=true` nor `devtool inbox open`, and the command inbox works beside it as before.
- On an integrated server (single player) this key alone does nothing: each world opening writes one `INBOX action=refused reason=integratedServer inbox=server`, and no server inbox opens.
- From 1.14.0 `B:serverInboxSinglePlayer=true` opens it in single player, when a world starts (`INBOX action=opened ... world=singlePlayer`). Use it when a test must run while a mod blocks the host's commands, or the host is dead. Opening the world to LAN closes it (`reason=openedToLan`) until a world is opened again. While the game is paused nothing is read, and `paused.json` is in this folder too. The key does nothing on a dedicated server.
- It has the command inbox's file rules and lines (see [Requests](#requests)), its own `status.json` with `operator` set to `server` and no `operatorUuid`, and its `INBOX` records carry `inbox=server` and `operator=server`. From 1.12.0 the command inbox's records carry `inbox=player`. It is a local folder only, with no network port.
- A bundle it starts records `caller=Server channel=inbox inbox=server` on `BUNDLE_START` and `inbox=server` on `BUNDLE_END` and in its result file, and has no operator, so its steps that need one fail as they do from the console. A failure line, also the late one of a `client for` step, goes to the server's log, not to that player's chat.
- `screenshot` and every `client` line for the sender's own client need a player, so they are refused at once with `badArguments` and `detail=needsPlayer`. `client for <player> <step>` names its player and runs.

Vanilla RCON cannot take its place: in 1.12.2 each RCON connection handles one packet, because every `continue` in `RConThreadClient.run` passes through a `finally` block that closes the socket and sets it to null. The login is answered, and reading the command then fails with a `NullPointerException`. Whether Cleanroom fixes this is not verified.

## The client request channel

At the title screen no server runs, so neither the command inbox nor a client action can reach the game. The client request channel covers that: your client reads request files from a folder of its own and takes one of its steps. Create a single-player world, open a save, connect to a server on this computer or your local network, or quit the game; from 1.9.0 also describe or picture the menu on screen, show a mod's entry in the Mods list, and, in a world, close a screen that pauses single player. From 1.11.0 it also hovers, parks the pointer, clicks and types at a menu or in a screen that pauses single player, opens a mod's config screen at a menu, and quits from inside a world; from 1.15.0 it leaves a world to the title screen. No command text.

It is off unless your client's `devtool.cfg` has `B:requestChannel=true` under `client`. With it on, the channel listens from game start, with no click. The client's configuration is read at game start and, in single player, each time a world opens and on `devtool reload`, so after changing the key at the title screen, restart the game. It does not need `applyOnJoin`.

A world opened by a step behaves as one you opened by hand: the server writes its `WORLD` and `RELOAD` records, the command inbox opens at your join or when you type it, client defaults apply at the first join of the launch, and a later `client reconnect` comes back to it.

### Requests

The folder is `config/devtool/client-inbox/`, on the client's computer, beside the command inbox's folder. It uses the command inbox's file protocol, so a program that writes inbox requests can write these too:

- A request is a file `<id>.req` holding one line of printable ASCII, at most 512 characters, in a file of at most 4096 bytes. The id is 1 to 64 letters, digits, `_`, `.` or `-`. Write it as `<id>.tmp` and rename it.
- The client claims it by renaming it to `<id>.claimed`, and answers with one `<id>.result.json`. Ids must be unique: a new `<id>.req` whose `<id>.claimed` is still there is never run: it gets one `MENU_STEP` refusal record with `reason=duplicateId`, said once per launch for that id, and no result file, since one would overwrite the earlier answer. The `.req` stays in the folder. Because files are never deleted, the old `<id>.result.json` is still there too, so a program waiting for it gets the earlier answer at once. Put a timestamp in every id, so ids stay new across launches.
- The folder is read every 10 client ticks, from the title screen on.
- Requests already waiting at the first read of a launch were placed before it. One with a new id is refused `placedBeforeStart`, with a result file; one with a reused id gets no result file, only its `duplicateId` record, at that first read. The same happens when the key is turned back on.
- One step at a time. Requests waiting in one read are taken in file-name order; once one starts a step, the rest of that read are refused `busy`.
- The toolkit never deletes request, claim or result files.

`status.json` in the folder holds `schemaVersion`, `listening` and `startedAtMillis`. It is written at the first read of each launch, written again with a new `startedAtMillis` when the key is turned back on, and deleted when the key is turned off or the channel's own `quit` runs. It is not deleted by `devtool client quit`, a crash or closing the window, so a file from the previous launch can still be there for a moment after the game starts. Write the first request only once the file says `listening: true` with a `startedAtMillis` later than the moment you started the launch; one written earlier is refused `placedBeforeStart`.

A step begins only at a menu: no world open, no single-player server running, no connection, and a menu screen showing. The "Disconnected" screen counts as a menu. The connecting and loading screens do not, and neither does Forge's old-save confirmation. Otherwise the request is answered at once: `inWorld` while a world is open (for every request but `close`, from 1.11.0 `quit`, from 1.15.0 `leave`, and from 1.11.0, while single player is paused, the screen steps `screen`, `hover`, `pointer`, `type`, `click` and `screenshot`, which then act on the screen that pauses it, with `paused=true` in their answers and `MENU_STEP` records; the bundle and the command inbox still wait while single player is paused, so work on a pausing screen goes through the channel (a `click` on the pause menu's Save and Quit or Disconnect runs the game's own leave, not the toolkit's: leave with `quit` or `client quit`); every other request is still `inWorld` there, and without a pause or on a dedicated server the screen steps are `inWorld` too), since in a world the command inbox is the way in (from 1.8.0 with `detail` `paused=<true|false>`, followed by ` screen=<class>` when a screen is open, which says whether a command-inbox request can be answered now), and `busy` while another step or a toolkit reconnect or quit is under way, or while the client is connecting, loading or showing the old-save confirmation (from 1.11.0 also a `quit` in a world while a connecting, loading or terrain screen is open). While one of Forge's startup questions or notices is on screen, the client does not tick, and nothing is read or answered until someone clicks; see [Forge's startup questions](#forges-startup-questions).

### Steps

| Line | Does |
| --- | --- |
| `create <name> [option=value ...]` | Create a single-player world and open it |
| `open <folder>` | Open an existing save in `saves/`, as the world list does |
| `connect <host[:port]> [retries=<1-5>]` | Join a server on this computer or the local network. From 1.16.0 `retries=` tries again up to that many times more, 2 seconds later, only when the login got no answer |
| `quit` | Write the result and the record, then close the game; from 1.11.0 also in a world, which it leaves first |
| `leave` | From 1.15.0, only in a world: leave it and show the title screen, with the game open. Then `open`, `create` or `connect` starts the next one. Refused `notInWorld` without a world |
| `open <folder> onQuestion=report\|confirm\|cancel` | From 1.9.0: report or answer the questions the world asks as it opens |
| `screen` | From 1.9.0: describe the screen on show, as `client screen` does |
| `hover <x> <y> [option=value ...]` | From 1.11.0: hold the game's pointer over a point of the menu on show, as `client hover` does |
| `pointer park\|release` | From 1.11.0: park the game's pointer or give it back, as `client pointer` does |
| `click slot\|button\|at ...` | From 1.11.0: click the menu on show, as `client click` does, without `delay`, `screenshot` or a wait |
| `type <text>` or `type key=<name> [times=<n>]` | From 1.11.0: type into the menu on show, as `client type` does, without `delay`, `screenshot` or a wait (a `wait=` word is refused, not typed) |
| `config <modid>` | From 1.11.0: open the mod's config screen over the menu on show, as `client config` does |
| `screenshot <label> [hide=...]` | From 1.9.0: picture the menu on show |
| `mods <modId> [screenshot=<label>] [hide=...]` | From 1.9.0, at the title screen: show that mod's entry in the Mods list, picture it, go back |
| `close <screen class>` | From 1.9.0, in a world, only while single player is paused: Esc on the open screen |

**`create`.** The name is 1 to 32 letters, digits, `_` or `-`, and is also the save folder, except a Windows device name such as `CON`, which becomes `_CON_` as the Create New World screen makes it. If anything of that folder name is in `saves/`, readable or not, the request is refused `exists`: a create never replaces a save and never picks another folder. Each option at most once:

| Option | Values | Default |
| --- | --- | --- |
| `seed` | Text up to 32 characters, no spaces. A whole number is used as is; other text is hashed as the screen does; `0` means random | random |
| `type` | `default`, `flat`, `largeBiomes`, `amplified` | `default` |
| `flat` | A flat-world layer string, only with `type=flat` | Classic Flat |
| `structures` | `true` or `false` | `true` |
| `cheats` | `true` or `false` | `true` |
| `mode` | `survival`, `creative`, `adventure`, `spectator` | `creative` |
| `bonusChest` | `true` or `false` | `false` |

The game would silently fall back on a bad value, so every value is checked first, and a bad one is refused `badArguments` with a `detail` such as `unknownMode:survivor`, before anything is created.

A `flat` string has the 1.12.2 shape `3;<layers>;<biome>;<features>`. Layers go bottom first, comma separated, each `[count*]namespace:block[:meta]`, with meta 0 to 15, at most 256 in total, and blocks the game knows. The biome is a numeric id the game knows; 1 is plains. Features come from the 1.12.2 set (`village`, `biome_1` for temples, `mineshaft`, `stronghold`, `oceanmonument`, `lake`, `lava_lake`, `dungeon`, `decoration`), each with at most one parameter, as in `village(size=2)`, because the request line cannot hold the space vanilla puts between two. For example `flat=3;minecraft:bedrock,3*minecraft:stone,minecraft:grass;1;decoration`.

`type=flat` without `flat` is Classic Flat: bedrock, two dirt, grass, plains, villages. With `structures=false` a flat world loses its structure features while lakes, dungeons and decoration stay; any other type generates no structures, as the screen's button does.

**`open`.** The folder is the rest of the line: letters, digits, `_` and `-`, with single spaces between words, as in `open New World`, at most 64 characters. It must match the folder's name exactly, case included, even on Windows: `open new world` is `notFound` for a folder `New World`. Refused `notFound` when there is no loadable save of that name, and `newerVersion` when the save is from a newer Minecraft version.

**`connect`.** `host`, `host:port` or `[v6]:port`, with the port 1 to 65535, default 25565. The host is looked up once, and every address it resolves to must be on this computer or the local network: loopback, private IPv4, link-local, or IPv6 unique-local. `0.0.0.0`, `::`, `100.64.0.0/10` (carrier networks and Tailscale use it to reach other machines), Tailscale's `fd7a:115c:a1e0::/48`, multicast and public addresses are refused `notLocal`, and nothing connects. A name that does not resolve is `unknownHost`. The client then connects to the number it found, so no later DNS or SRV lookup can change where it goes. The lookup holds the game while it runs, so `localhost` or a number is quickest.

**`quit`.** Writes `done` to the result and the log, deletes `status.json`, and closes the game. Requests after it in the same read stay unread, and the next launch refuses them `placedBeforeStart`. From 1.11.0 the answer has `leftWorld=false` at a menu, and a `quit` in a world leaves it first, as `client quit` does (a single-player world saved as its server stops, a remote server told you are quitting), shows the title screen as the Disconnect button does, then answers `done` with `leftWorld`, `saved` and `paused`, and only then closes the game. `saved=true` proves only that the integrated server reports stopped (the game marks it stopped also when its save threw); from single player `saved=false` means the unload threw, with `detail`, and `leftWorld` then says whether a world was still loaded; from a remote server `saved` is always `notApplicable`, with `detail` when the unload threw; also `notApplicable` when the world was already left. A title screen that throws adds `menu:<exception>` to `detail`; the answer still comes. When the stages before the world is unloaded do not finish within 60 seconds, the quit is `failed reason=leaveTimeout` with `leftWorld=false`, and the game stays open; the unload itself is not bounded, and a hang inside it leaves no answer.

**`screen`.** Writes `SCREEN_INFO`, `SCREEN_BUTTON` and `SCREEN_SLOT` with the request's id as `requestId` (from 1.14.0; a button's `id` is its own), and answers `done` with `screen`, `container`, `buttons`, `slots`, `listed`. It also runs on the old-save confirmation, which the game keeps drawing.

**`screenshot`.** Saves `screenshots/<label>-<millis>.png` (numbered by the clock, since no world tick runs at a menu) and answers when it is saved: `done` with `file` and `screen`, or `failed`. `hide` takes the set of `devtool screenshot`. A request written while one of Forge's startup questions shows waits unread until the question is answered, since the client does not tick then; it is then taken like any other.

**`mods`.** Refused `notFound` for a mod id that is not loaded, and `notTitleScreen` away from the title screen. It opens the Mods list as its button does, works with the list that opened (Forge's, or Cleanroom's own in its place; both shown in a game), selects the entry as the list's own selection does, scrolls it into view, waits two frames, takes the picture when asked, and goes back to the title screen. `done` carries `modId`, `name`, `version`, `screen` (the list's class) and `file`. `failed`: `hidden` with `filter` (Cleanroom's kept search and options, or on Forge's list `childOf:<parent>` or `notListed`), `unsupportedList` with `detail`, `listClosed`, `timeout` after 60 seconds; on any failure it goes back to the title screen first when the list is still open. It never changes the list's filters or favourites (Cleanroom writes its favourites file itself whenever its list opens).

**`close`.** Only in a world while single player is paused: types Esc into the open screen when its class, or a superclass, is the one named, and answers `done` with `screen` and `showing`. Refused `notPaused` (not paused, or no world), `confirmScreen` (a yes-or-no screen, a Forge question or notice, a backup failure: left for a person), `screenMismatch`, `routeUnavailable` with `detail` when the screen's key handler cannot be found.

### Results

Each claimed request gets one `<id>.result.json`, written under a temporary name and moved into place, with `schemaVersion`, `id`, `request`, `step`, `outcome` (`done`, `failed` or `refused`), `reason` when not `done`, `detail` for a `create` refused over its options and, from 1.8.0, for an `inWorld` refusal, and `folder` for `create` and `open` when the step ran. From 1.9.0 the new requests add their fields: `question` and `text`, `screen`, `showing`, `container`, `buttons`, `slots`, `listed`, `file`, `modId`, `name`, `version`, `filter`. `request` is missing when the file could not be read or was over 4096 bytes, and is cut to 80 characters for a `malformed` line. `step` is missing for `verbNotAllowed` and `malformed`.

Refusal reasons: `verbNotAllowed` (not one of the steps), `badArguments` (from 1.16.0 always with a `detail`: what was wrong, or `use: <form>`), `malformed`, `placedBeforeStart`, `inWorld`, `busy`, `exists`, `notFound`, `newerVersion`, `notLocal` and `unknownHost`; from 1.9.0 `notPaused`, `confirmScreen`, `screenMismatch`, `routeUnavailable` and `notTitleScreen`; from 1.11.0 `noScreen`, `noMod` and `noConfigScreen` for `type` and `config`, and a click's own refusals for `click`. From 1.11.0 the answers add, for `quit`, `leftWorld`, `saved` and `paused` (and `waitedMs` on a `leaveTimeout`); for `hover`, `pointer`, `click` and `type`, `screen` (the screen when the step began), `showing` (the screen after it) and the fields of the step's own record, such as `typed` and `fieldText` after a `type`; for `config`, `screen` (the screen it opened over), `showing` (the config screen), `modid`, and `closedContainer` and `detail` when they apply. A `config` answer has no `parent`; the `CONFIG_SCREEN` record has the config screen's class as `screen` and the screen before as `parent`. A reused id is refused `duplicateId` in the log only, with no result file.

From 1.13.0 a `click` refused `noButton` adds `present` and, when a button matched, `visible`, `enabled` and `matches` to its answer and its `MENU_STEP` record, as in a world; other refusals carry only `reason`, `detail` and `paused`.

A step that started is `done` once you are in the expected world: the save of that folder, or the server it connected to. From 1.13.0 `connect`, `open` and `create` answer `done` only once the client has a world and a player and no joining screen (connecting, downloading terrain) is open, so the answer can come later than before; a different world joined is still said at once. In a bundle that follows, `devtool await client <player>` is still the way to know the client said hello. Otherwise it is `failed` with one of:

- `connectFailed` or `loadFailed`: the "Disconnected" screen appeared. From 1.10.0 the record and the result file carry the screen's `disconnectTitle` and `disconnectMessage` (each left out when it cannot be read) and `waitedMs`, how long the step waited. From 1.16.0 a `connectFailed` whose login got no answer within the game's own 30 seconds also has `cause=noAnswer`, in every language, with or without `retries=`; no other failure has a `cause`. Every `connect` answer says `attempts` and, with more than one, `attemptsMs` and `lastReason`.
- `connectAborted` or `loadAborted`: back at a menu for 40 ticks with nothing starting. The connection was cancelled, the world never started, or a Forge startup question was answered with cancel.
- `joinedElsewhere`: a different world was joined.
- `question` (from 1.9.0): an `open` met a question under `onQuestion=report`, with `question` and `text`.
- `cancelled` (from 1.9.0): an `open` answered a question no.
- `leaveTimeout` (from 1.11.0): a `quit` in a world whose stages before the unload did not finish within 60 seconds; the game stays open.
- `leaveFailed` (from 1.15.0): a `leave` after which a world is still loaded or no screen could be shown; the game stays open.
- for `hover`, `pointer`, `click`, `type` and `config` (from 1.11.0): the failures of the `client` steps of the same name, such as `noTooltip`, `wrongItem`, `noFreePoint`, `screenChanged`, `queueFailed`, `releaseNotQueued` or `openFailed`.
- for `screenshot` and `mods`: `noFile` or an exception name when the picture was not saved, and `timeout` after 60 seconds (a `mods` step goes back to the title screen first).
- `timeout`: not in the world within 60 seconds, plus 4 minutes while a single-player server exists. It is counted only while the client ticks, so a Forge startup question delays it until the click. A world or connection still under way may still finish afterwards, so check what the client is doing before the next step.

Every claim and answer writes a `MENU_STEP` record with `side=CLIENT`, in the client's log. See [logging.md](logging.md).

### Forge's startup questions

Starting a single-player world can make Forge stop and ask first, and two kinds of screen behave differently.

**Startup questions and notices.** A yes/no question while the world starts, such as one about blocks or items that are missing or changed, or a notice such as "missing mods", holds the client inside the world's start until someone clicks. The client does not tick meanwhile: nothing in `client-inbox/` is claimed or answered, there is no `timeout` and no `busy`, and nothing is logged. A program driving the folder must therefore keep its own deadline, and a step that stays unanswered after its `started` record is most likely waiting on such a screen. A `timeout` can only come after the click.

**Answering them per request (from 1.9.0).** `open <folder> onQuestion=report|confirm|cancel` watches for these screens during that one `open` and writes `MENU_STEP action=question` with `question` (`oldSave`, `missingRegistries`, `missingEntries`, `backupLevelDat`, `notice`, or `other`) and `text`. With `report` (the default) the step fails at once with `reason=question`, and the screen stays for you. With `confirm` the toolkit answers yes as the screen's button does (`action=answered`) and the step ends `done` when the world opens: **on missing blocks or items Forge then backs the save up into a zip in `saves/` and opens the world with each missing block as an invisible stand-in that acts as air and reads as its old id (its tile entity data is not kept)**, so use it on copies of test saves. With `cancel` it answers no and the step fails `cancelled`. A notice is acknowledged under both. Escape is never sent to these screens. Seen in Forge's and Cleanroom's code, and in the development client: the old-save question answered `cancel`, the missing-blocks question answered `cancel` and `confirm`, and a missing-blocks question reported (an old-save `confirm` was not run).

Add the JVM argument `-Dfml.queryResult=cancel` to the game's launch to answer every yes/no question with cancel at once: the world does not open, and the step fails `loadAborted`. It answers questions only: a "missing mods" notice still waits for a click.

**The old-save confirmation.** A save from an old Forge version whose data needs converting makes the world list show a confirmation screen before the world starts. It is an ordinary screen that the property does not answer, and the client keeps ticking: new requests are answered `busy`, and unless someone clicks, the step fails `timeout` after 60 seconds.

## Baubles

Available only when Baubles is installed. Baubles is optional: the toolkit loads after it when present and never requires it. Without it these commands fail with `devtool.baubles.absent` and everything else is unchanged.

| Command | Effect |
| --- | --- |
| `devtool baubles set <slot> <item> [count] [meta] [player]` | Put one item in a bauble slot |
| `devtool baubles clear <slot\|all> [player]` | Empty one slot, or all of them |

- Slots are numbered from 0. With Baubles 1.5.2 they are `amulet`, `ring`, `ring`, `belt`, `head`, `body`, `charm`. From 1.10.0 the commands also work with Bubbles, which names each slot's type itself: a Baubles type is written by its name alone (`ring`), another mod's in full (`somemod:wing`).
- A slot holds one item, as the Baubles screen allows, so a count other than 1 is refused, and so is an item the slot does not accept. Both write a `BAUBLES` record with `outcome=rejected` and fail with `devtool.baubles.rejected`; nothing is forced. Tolerating that key in a bundle therefore also hides a mistyped count. Replacing an item is allowed and recorded.
- Both commands call the bauble's equip and unequip hooks once each, as the Baubles screen does, none when the new item equals the old one, and none while official Baubles has its events blocked. A mod that grants a bonus on equip behaves as it would for a player. Baubles' own `/baubles` command skips those hooks.
- `clear` on empty slots succeeds, so `clear all` is safe in a teardown bundle.
- A Baubles provider the toolkit cannot drive fails with `devtool.baubles.unsupported`, naming the method that failed (1.10.0).
- Each change writes a `BAUBLES` record.

Building the toolkit with `-Pdev_runtime_baubles=true` puts Baubles on its development runtime. That is for developing the toolkit; to test your own mod with Baubles, install Baubles like any other mod.

## Client defaults

Optional settings applied on your client, off unless `B:applyOnJoin=true` under `client` in `config/devtool/devtool.cfg`. They apply once per launch, at the first world join, and are ignored on a dedicated server. That join is handled once whether or not `applyOnJoin` is on, so a change to any of these keys, `applyOnJoin` included, takes effect after you restart the game. Every key below other than `applyOnJoin` does nothing unless `applyOnJoin` is true, and with it on, brightness and music are always set to their configured values.

| Key under `client` | Default | Effect |
| --- | --- | --- |
| `brightness` | `1.0` | Gamma, 0 to 1 |
| `musicVolume` | `0.0` | Music volume, 0 to 1 |
| `masterVolume`, `weatherVolume`, `hostileVolume`, `friendlyVolume`, `ambientVolume` | `-1` | Volume of that sound category, 0 to 1. `-1` leaves it as it is. Friendly is vanilla's `neutral` category |
| `noPauseOnLostFocus` | `false` | Turn off the pause when the game window loses focus. It only ever turns the pause off. Esc still opens the menu |

Each setting is saved to `options.txt`, like the game's own sliders, so it stays after you turn the key off. Press F3+P in game to turn the pause on lost focus back on.

The client writes one `ENVIRONMENT` record with `side=CLIENT` when it applies them: `brightnessWas`, `brightnessNow`, `musicWas`, `musicNow`, and `<name>Was` and `<name>Now` only for the volumes and the pause it actually set. An absent field means that setting was left alone.

`allowActions` and `requestChannel` under `client` are not among these defaults. They need no `applyOnJoin`, and are described under [Client actions](#client-actions) and [The client request channel](#the-client-request-channel).

`hudHeights` under `client` (default `false`, from 1.12.0, no `applyOnJoin` needed) records Forge's HUD heights from game start; `devtool client hud on|off` changes it until the game closes. See [Reading the camera and the HUD heights](#reading-the-camera-and-the-hud-heights-1120).

`leaveMouseAlone` under `client` (default `false`, from 1.15.0, read at game start, no `applyOnJoin` needed) makes the game leave your mouse alone, so you can use the computer while a test runs. The game does not move, hide or hold the mouse on its own. Click inside the game window to play by hand; a screen that opens gives the mouse back. After you have played by hand, your mouse can appear in another place when you change to another window or come back to the game. The toolkit's steps work the same, and every input record says `mouseHeld`, with the setting off too. The game no longer puts the pointer in the middle when a screen opens, so a picture of an open screen can show a slot lit, with its tooltip, where the game last saw your mouse, even when the mouse is outside the window by now: send `client pointer park` before a picture you compare. It is about the mouse only: the window can still open in front, and the game still makes sound and uses the computer. A mod that reads the real mouse itself, or asks whether the game holds the mouse, can behave differently, so turn the key off to test one. A mod that moves the mouse in its own screen still does. It is tested on Windows; on macOS the game can still take the mouse when the pointer leaves the window.

### Hiding the chat history (1.10.0)

`hideChatHistory` under `client` (default `false`, no `applyOnJoin` needed) starts the game with the chat history hidden. The key binding **Toggle chat history**, in the Controls screen under "Agent Test Toolkit", turns it off and on while you play; it is unbound until you set a key, so it takes none your pack already uses. The key's change lasts until the game closes; the next game starts from the option again.

While the history is hidden, no chat lines are drawn, in play or in the open chat screen, and a screenshot has none. The chat screen still shows the line you type, its box, and a list of several tab completions just above the box; the `/` of the command key stays. Hidden lines give no hover text and take no clicks. Only the game's own chat screen is changed, not the bed screen's chat or another mod's chat screen. Nothing is deleted: every line still reaches the chat and `latest.log`, and showing the history again shows what came meanwhile. When the server and your client both have toolkit 1.10.0, a quiet bundle's or inbox request's failure line also appears in the prompt panel for 10 seconds, since its chat line cannot be seen. A HUD mod that draws the chat its own way may still draw it. The bed screen's chat, another mod's chat screen, and the game's own chat screen when the toolkit could not read its opening text (an `ERROR` record says so) still give hidden lines their hover text and take clicks on them. While hidden, `screen=` in the client's records names `com.mahghuuuls.agenttesttoolkit.client.HistoryHiddenChat` for the open chat screen instead of `net.minecraft.client.gui.GuiChat`.

Each change writes the client record `CLIENT_OPTION side=CLIENT option=hideChatHistory value=true|false by=config|key`; `by=config` only when the option hides the history at game start.

`dismissTutorial` under `client` (from 1.9.0, default `false`, no `applyOnJoin` needed) sets the tutorial to done at the first title screen of a launch, so its hints never cover a test or a picture. The game saves it in `options.txt`; the client writes `ENVIRONMENT side=CLIENT tutorialDismissed=true` with `tutorialWas` when it changed it.
