# Agent Test Toolkit

A development tool for Minecraft mod authors. **This is not a gameplay mod.** It adds no items, no blocks, no recipes, and nothing to find in a world.

It is for someone developing a Minecraft mod. It works on its own, as a way to set up a test scenario without typing the same eight commands every time. But its main purpose is to help an AI coding assistant stop relying on you to describe what happened on screen, by writing what the game actually did into `latest.log` in a form a program can read.

The toolkit sets the world up, takes player input such as a key, a click, a turn toward a target or a click in an open screen, watches, and writes it down. You still do the parts of a test that need your own judgment, or input it cannot make, such as dragging items across slots.

## Where to read what

| If you are | Read |
| --- | --- |
| An AI assistant using the toolkit | [AGENTS.md](AGENTS.md) |
| Looking for a command | [docs/commands.md](docs/commands.md) |
| Writing a bundle file | [docs/bundles.md](docs/bundles.md) |
| Parsing the log | [docs/logging.md](docs/logging.md) |
| Deciding whether to install it | [MOD-PAGE.md](MOD-PAGE.md) |

`AGENTS.md` is the one that matters most, and it is deliberately self-contained: an AI assistant pointed at that file alone has the whole command surface, the bundle format, all 108 record types, and twenty-one worked examples of testing a freshly implemented feature, one of them run entirely through the command inbox, one with a reconnect in the middle, and one a whole launch from the title screen to the game closing, with nobody typing. The `docs/` pages are the same material written for a person.

It also covers the traps that waste a test run: why an absent record is ambiguous, why `entity_spawn` floods, and why `latest.log` may not be the file you think it is.

## Features

### Test arenas

```
/devtool arena create 20 10 20
```

A sealed, lit, empty box, centred on you, floor level with your feet. The numbers are the **interior**, so you get twenty blocks of usable space and the walls sit outside that.

Lighting is embedded in the floor rather than the ceiling, so it works at any height. Nothing spawns inside.

One arena per dimension, stored in the world save, so it survives a restart. Creating one moves your respawn point inside it.

```
/devtool arena reset
```

Rebuilds the shell, clears every non-player entity and dropped item, and returns you to the start position. **Idempotent**: running it twice leaves the same state as running it once, which is what makes it safe at the top of every test.

### Command bundles

Named lists of commands in JSON, under `config/devtool/bundles/`, scanned recursively.

```json
{
  "damage_setup": {
    "description": "Prepare one target for manual damage testing",
    "commands": [
      "devtool arena reset",
      "gamerule doMobSpawning false",
      "summon minecraft:zombie ~3 ~ ~ {CustomName:\"target\",NoAI:1}",
      "devtool log entity_damage on arena",
      { "command": "devtool mark READY", "delayTicks": 20 }
    ]
  }
}
```

- **Per command tick delays**: the toolkit waits, then runs that command. Measured from the previous command finishing, so inserting a command shifts what follows rather than compressing the gaps.
- **Stop on failure**, on by default. A failure means the game raised a command error. A command that only removes things and finds nothing to remove is tolerated, so neither a `kill` matching nothing nor a `clear` on an empty inventory halts a teardown on its second run; from 1.10.0 any other command that matches nothing, such as `testfor`, fails unless the step declares the key. From 1.11.0 a bundle also stops when its operator dies, whatever `stopOnFailure` says, unless the bundle sets `"operatorMayDie": true`.
- **Nesting.** A bundle can run another. The parent waits, and the child's failure counts as one failed command. Cycles are refused by name before anything runs.
- **`BUNDLE_START` and `BUNDLE_END`** in the log, so events your setup caused can be told apart from events of the test that followed. Both carry a hash of the bundle's text, and every load writes `BUNDLE_SOURCE` with the file's SHA-256, so a log line proves which text a run came from. `BUNDLE_START` also says who started the run and through which channel: chat, console, command block, join, inbox, or another bundle.
- **Tolerated failures, on the record.** Declare the failure key a command may end with, such as `commands.fill.failed` on a second run, and the bundle carries on. Each tolerated step writes a `TOLERATED` record, so it never reads as a command that simply worked.
- **Read again at every world start.** Bundles and configuration reload by themselves whenever a world opens, so a file edited at the title screen is used without typing `devtool reload`.
- **Waits.** `devtool await chunks` parks the bundle until a region is loaded, or with `populated` (from 1.8.0) loaded and decorated by the world generator, with a timeout that is always finite. From 1.11.0 `devtool await record` waits for a toolkit record with given field values, `devtool await log` for a line containing some text in the server's or your client's log, and `devtool await client <player>` until that player is online with a toolkit client. Never a guessed delay for something the toolkit can check. From 1.12.0 a wait on world time writes a `WORLD_TICKS` warning when the arena, or the operator's chunk, gets no random ticks, because only spectators or no players are within 128 blocks; the wait still runs. From 1.13.0 `devtool client await screen` waits until a screen is open on the client, `devtool await screenshot` also waits for the picture a client step takes, and `await client` records whether the player is online, has a toolkit client that has said hello, and allows actions, also when it times out.
- **Checkpoints.** `devtool checkpoint arm` shows a label to the person and pauses until they type `devtool checkpoint ack`; `cue` shows a label without pausing. The ticks asked and answered are recorded.
- **An operator and placeholders.** Bind one player with `devtool session operator @s`, then write `${operator.name}`, `${operator.uuid}`, `${operator.selector}` or `${fixture.<handle>.uuid}` in any command. Those four are the whole list, and an unknown one refuses the file. From 1.12.0 a bundle the command inbox runs binds the player who opened the inbox when a session is active and nobody is bound yet.
- **A step that must fail.** From 1.14.0, `"expectFailure": { "key": "..." }` (or `"detail"`) on a command passes only when the command fails with exactly that, so a bundle can prove that a mod refuses something. A success, or another failure, fails the step.
- **A check before the run.** From 1.15.0, `devtool bundle check <name>` reads a bundle and the bundles it runs without running anything, and names each command that would fail as written, may fail, or cannot be judged beforehand.
- **Assertions and result files.** `devtool assert` compares a count, a presence, a dimension, a game mode, a player's health or (from 1.12.0) who rides what with a value you declare, and writes the outcome; `"result": true` on a bundle also writes one JSON file per run with every assertion, failure, marker, checkpoint and wait, and which run it was: how it started, by whom, from which inbox request, when, and in which world.
- **Fixtures.** `devtool fixture claim` names the one entity you just summoned; `list` says whether it is still there; `clear` removes exactly it, without a death, by a tag the toolkit owns, and nothing else, while its placeholder still names it so its absence can be asserted; `release` takes the tag off and leaves it in the world. From 1.12.0 a handle never moves to another entity that carries a copy of its tag: the claim is refused with the steps that fix it, and `list` reports the mismatch.
- **Scenario checkpoints.** `devtool scenario checkpoint` stores in the world save which bundle must run next, across a stop and restart, and refuses anything else until it has run or you abandon it.

They live outside the world save, so they survive making a fresh test world. They are deliberately **not** a scripting language: no variables, no conditionals, no loops, and the placeholders are lookups rather than expressions.

A verdict from an assertion means only that an observation matched, or did not match, the value you declared. It never says the mod is right or wrong. Deciding that is still your job, and the toolkit's job is to make sure you decide from records rather than from a description.

### Command inbox

```
/devtool inbox open
```

Off by default, and opened by you typing it, once each time you open a world, or, with `B:openOnLocalJoin=true` under `inbox`, by itself when you join from your own computer: as the single-player host with cheats on, or as an operator connecting through `localhost` to a development server that shares your client's folder. While it is open, an AI assistant can start one of its bundles, reload, save, take a screenshot, ask for a client action, or run a read-only inspection by writing a small file into `config/devtool/inbox/`, and reads the answer from a result file next to it. Requests run as you, with your permissions. From 1.16.0 it also runs those commands of other mods whose names you list in `S:allowedCommands` under `inbox`; the list is empty at first. Nothing else is accepted, and no vanilla command in particular: put those in a bundle, where you can read them. It closes when you leave, when the server stops, or when you type `/devtool inbox close`. While a screen pauses a single-player game, nothing is read, and your client leaves a `paused.json` note beside the requests saying which screen it is. A reconnect the toolkit started itself only suspends it: requests wait, and run once you are back. From 1.13.0 a single client step sent with `wait=done`, such as `client respawn wait=done`, is answered when the step has ended rather than when it is sent.

Turn it on with `B:enabled=true` under `inbox` in the configuration, in a development or test instance only.

From 1.12.0 a dedicated server can also open a server inbox at start, with `B:serverInbox=true` under `inbox`; from 1.14.0 a single-player world can, with `B:serverInboxSinglePlayer=true`. It reads `config/devtool/server-inbox/` and runs each request as the server, so it works with no player online, and in single player also while a mod blocks your own commands. Vanilla RCON cannot do this job in 1.12.2: each RCON connection closes its socket after the login packet, so the command that follows is never read.

### Event logging

Eleven categories, all off by default:

`block_place`, `block_break`, `entity_spawn`, `entity_death`, `entity_damage`, `player_interaction`, `entity_interaction`, `item_use`, `item_pickup`, `entity_remove`, `entity_join_cancelled`

```
/devtool log entity_damage on arena
/devtool log block_place on radius 32
/devtool log status
```

Each can be narrowed to the dimension's arena or to a radius anchored where you stood when you applied it, or, from 1.10.0 with `follow`, centred on you wherever you are. One filter per category.

From 1.12.0 a damage record names the hit's direct and true source with their UUIDs, a spawn record carries the entity's UUID and, for a dropped item, the item, `entity_remove` says why an entity left the world, and `entity_join_cancelled` records an entity's cancelled join, without naming who cancelled it.

An excluded event and an event that never happened look identical in the log. So every change to what is being recorded writes its own `LOG_CONFIG` record, as does `log status`, and each one carries the full enabled set. Any single line tells you what was being watched at that moment, without needing chat or the command history.

### Inspection

```
/devtool inspect player
/devtool inspect entity @e[name=target]
/devtool inspect block ~ ~-1 ~
/devtool inspect chunk
/devtool find block minecraft:chest ~-16 0 ~-16 ~16 80 ~16
/devtool inspect container 10 64 -3
/devtool inspect inventory
/devtool inspect attributes
/devtool entities nearby 20
/devtool nbt held
```

Structured records rather than chat output. A selector matching more than one entity is an error rather than an invitation to pick one, so name your fixtures and select on the name.

`inspect block` answers what a block **is**: id, metadata, blockstate, tile entity class, and the light stored there. `inspect chunk` says whether a chunk is loaded and whether the world generator has decorated it yet, and `find block` lists where a block is in a box of loaded chunks, saying how many chunks it could not search. `inspect container` answers what is **in** it, one record per occupied slot, and reports a loot table that has not rolled yet without rolling it. For the raw tile entity tag, use `nbt block`. From 1.12.0 `inspect player` and `inspect entity` also say what an entity rides and what rides it, and `inspect entity` gives a living entity's hurt time and last damage.

`inspect attributes` lists a living entity's attributes with every modifier, and `devtool assert attribute` checks a value or one modifier by UUID or name. From 1.13.0 each attribute also carries the lower and upper limit the game clamps it to, and a name after the target, as in `inspect attributes @s generic.maxHealth`, reads that attribute alone. With Baubles installed, `inspect inventory` includes the bauble slots, and `devtool baubles set` and `clear` fill and empty them. Baubles is optional and never required.

Inspection only observes. A position whose chunk is not loaded is refused, or for `inspect chunk` and `find block` reported as not loaded, rather than loaded or generated.

### Land, blocks, server speed and items

```
/devtool land hold nether -64 -64 63 63 dimension=-1
/devtool blocks snapshot before -20 0 -20 20 80 20
/devtool blocks compare before
/devtool blocks count -128 0 -128 127 127 127
/devtool phase start explosion
/devtool item snapshot sword
```

All from 1.16.0. `land hold` needs a test session and keeps an area loaded and working without a player, within Forge's own limits, and `land watch` says whether tested land unloaded. `blocks` remembers a box and says what changed, counts an area, or gives each block of one kind one update, so generated lava starts to flow if it can. `phase start` and `phase stop` measure every server tick between them. `item snapshot` and `item compare` say whether anything saved of the items in both hands changed, and name the first difference. From 1.17.0 `blocks count` also counts by light, for example dark lava, and lists the places. The inbox takes these too, except `land` and `blocks update`.

### Saves and screenshots

```
/devtool save
/devtool screenshot inv_open 200
```

`save` saves player data and every loaded world, in single player too, and leaves a `save-off` in place. `screenshot` asks a player's client to save a labelled screenshot after a delay, and with `hide=chat`, `hide=hud` or `hide=toasts` (or a list such as `hide=chat,toasts`) leaves the chat, the whole HUD or the toasts out of that one picture; that client needs the toolkit installed. With Gnetum installed, `hide=chat` leaves the chat in the picture; use `hide=hud` there.

From 1.14.0 a picture can also be measured, taken from another side, and repeated into a clip:

```
/devtool screenshot hearts find=#FF1313 region=-91,-39,81,9 anchor=bottom_center
/devtool screenshot swing burst=14 every=1 camera=90,0,4 hide=hud clip=mp4,gif,sheet slow=10
```

The first counts the pixels of one colour in the part of the HUD where the hearts are, at any window size. In a bundle, after `devtool await screenshot`, `devtool assert picture` compares the count with a number, or two pictures' regions with each other. The second, right after a `devtool client attack` step, takes 14 pictures, one each tick, from the player's left side, and joins them into a video, a GIF and one image with all of them side by side; `slow=10` plays the video and the GIF ten times slower. The MP4 is small enough to share.

NBT goes to the log, bounded by a configurable limit, and truncation is always reported along with the original length.

From 1.15.0 one command takes a picture in the games of up to 8 players, asked in the same tick, each with its own camera if you want:

```
/devtool screenshots duel 0 PlayerA@180,0,4 PlayerB@0,0,4 hide=hud
```

In a bundle or an inbox request it waits for all of them, and its `SCREENSHOT_GROUP` record says which pictures were saved, failed or missing, and how many ticks lie between them.

From 1.16.0 `devtool tour` takes one picture from each of up to 64 places and brings the player back:

```
/devtool tour castle front@100,80,40,180,10 back@100,80,-40,0,10 hide=hud
```

Every picture's record says how much land the client had, and `land=<x>,<z>[,<x2>,<z2>]` on a screenshot takes the picture only when that land is there and drawn.

### Your eyes: a tour you answer, and the "look at this" key

Some things only a person can judge. Both are from 1.17.0, and both need the toolkit on your own client.

**A tour.** The AI assistant lists up to 64 places with a question each, for example "Does this look like ribs?". A panel says how many there are, and nothing moves you before you press the start key, the right arrow. At each place you can walk, fly and look around as long as you want. Then you press:

| Key | What it does |
| --- | --- |
| Up arrow | Good. You go to the next place |
| Down arrow | Looks wrong. It saves a picture. Type a note if you want, then press Enter to go on. Escape goes back to the place without a note |
| Right arrow | Go on without an answer |
| Left arrow | Go back, for example to change an answer |
| End | Stop the tour |

When a key binding of your game already has one of these keys, the tour uses the number pad: 8 good, 2 looks wrong, 6 go on and start, 4 back, and 5 stop. The panel always shows the keys that count. At the end you are back where you were. A place without an answer stays "not answered"; the toolkit never answers for you. It does not protect you from monsters either, so do the tour in creative or on peaceful.

**The "look at this" key.** You see a hole in a roof. Press F9: it saves a picture without the HUD and writes the exact place and the block you look at into the log. Then tell the assistant "look at my mark". F9 works at once in a test game with `B:requestChannel=true` under `client`. In your other games the key is empty until you set "Look at this" under Controls, "Agent Test Toolkit". A key that something else uses is never taken.

### Client actions

```
/devtool client reconnect 3
/devtool client respawn
/devtool client close
/devtool client quit
```

Four steps you used to do by hand: leave the world and come back to the same place, press Respawn on the death screen, close the open screen, close the game. They act on your own client, and only when it has the toolkit and allows it with `B:allowActions=true` under `client`. Off by default. From 1.11.0 `devtool client for <player> <step>` sends one step, these or the player actions below, to another online player's client instead, which acts only under its own `allowActions`.

**Using your computer while a test runs.** From 1.15.0, with `B:leaveMouseAlone=true` under `client`, the game does not move, hide or hold your mouse on its own. The window can still open in front. Click inside the game window to play by hand. Turn it off to test a mod that reads the mouse itself. Tested on Windows; on macOS the game can still take the mouse.

### Player actions

```
/devtool client select 3
/devtool client use screenshot=after_use
/devtool client attack
/devtool client hold use 20
/devtool client drop all
/devtool client inventory
/devtool client tooltip 0 shift screenshot=tip
/devtool client key key.forward hold 40
/devtool client face @e[type=zombie,c=1]
/devtool client click slot 0
/devtool client hover 168 77 ticks=40
/devtool client type stone
/devtool client config yourmod
```

From 1.7.0, small player actions on your own client, so a test whose action is a click needs no person: pick a hotbar slot, right click, left click, keep a mouse button down for a time, drop the held item, open the inventory, or show an item's tooltip (with Shift, Ctrl or Alt held for it if asked) and write its lines into the log. A click goes through the game's own key handling, so the game and other mods see it as a click; what it does is the game's decision. From 1.9.0 it also presses, holds and releases any key binding by name (several at once), turns you to a direction or to face an entity or block, switches the camera view, and clicks, scrolls and reads tooltips in an open screen. A key or click can also go through Forge's input events or the game's input queue, for mods that listen there. From 1.11.0 a click in an open screen goes through the game's mouse queue by default, so mods that act on Forge's screen mouse events receive it as from a person (`route=direct` keeps the 1.10.0 call). It also holds the game's pointer over a point of the open screen so the screen draws its hover tooltip, parks the pointer in a free corner, types text and editing keys into the focused field, and opens a mod's config screen as its Config button in the Mods list does. With `wait=server`, a turn or a hotbar pick waits until the server sees it, and a turn right after a teleport is held until the client has confirmed the teleport. From 1.12.0 it also reads where you look without moving anything (`client camera`), records Forge's HUD heights (`client hud on`), and a hover can probe for an item without failing (`probe=true`). From 1.13.0 a hover and a click on a screen button or point can hold Shift, Ctrl or Alt (`keys`, with `keysSeen` for what the game saw held), every input record says whether the game itself has focus (`gameFocus`), and, for tests, `client focus gained force=true` gives a window in the back the game's focus without touching the window, so a held attack mines blocks there. Same rules as the client actions above.

From 1.12.0 the server can also hold a player at a place for a time (`devtool hold`), move a player to another dimension without a portal (`devtool dimension move`), and mount or dismount a player (`devtool ride`). A hold may make block clicks do nothing while it runs; to keep a player on a ladder, hold the sneak key instead.

From 1.13.0 `devtool hurt` hits one living entity once with a set amount and one of 20 vanilla damage sources, and its `HURT` record says whether the game took the hit, with the health before and after. `inspect player` gives the ticks left of the game's protection after a join or respawn.

From 1.15.0 `client key` also presses and holds a mod's key binding that has no key assigned, without giving it one, so your controls stay as they are. It does not reach a screen that is open.

### Recordings

```
/devtool client record sounds on seconds=20
/devtool client record input on
/devtool client record off
```

From 1.14.0, your client can record what only a client knows: `input` (your keys, mouse and the target of each attack and use, for a test you play by hand), `sounds`, `particles`, `camera` (the angles as mods left them and as drawn) and `frames` (one record with the frame times, from 1.16.0 also with how many other players were drawn). Each recording ends by itself, after 60 seconds if you give no time, and only reads. What you type in a screen is never recorded, only that something was typed, and a chat line says when an input recording starts and ends. `devtool client pose` writes the angles of the head, body, arms and legs a player was drawn with, and from 1.15.0 `devtool client body <yaw>` turns the body first, so two pictures show it the same way.

The records are in the client's `latest.log`, and the steps need `B:allowActions=true` under `client`, as the client actions do.

### Client request channel

At the title screen no server runs, so nothing above can reach the game. With `B:requestChannel=true` under `client`, your client reads small request files from `config/devtool/client-inbox/` and acts on them: create a single-player world with the settings the Create New World screen offers, open a save (reporting or answering a question the world asks as it opens), connect to a server on your own computer or local network, quit, list or picture the screen on show, picture a mod's entry in the Mods list, or, while a menu or a book pauses single player, close it. From 1.11.0 it also hovers, parks the pointer, clicks, types and opens a mod's config screen at a menu; while a screen pauses single player, it lists, pictures, hovers, clicks and types in that screen; and its `quit` also leaves a world and then closes the game. From 1.13.0 `create`, `open` and `connect` answer only once the client is in the world with no joining screen open. A create never replaces an existing save, and a connect never goes anywhere outside your own network. Off by default; with it on, it listens from game start, with no click. Together with the inbox opening at your own join, an AI assistant can run a whole test from the title screen to closing the game while you only launch it.

From 1.15.0 its `leave` goes back to the title screen and keeps the game open, so one launch can test several worlds. From 1.16.0 `connect` with `retries=<1-5>` tries again when the server gave no answer to the login.

### Sessions and marks

```
/devtool session start damage_test
/devtool mark ABOUT_TO_HIT
```

A session stamps every record with its name and a tick counter from its start. A mark is a labelled bookmark carrying no verdict. A session belongs to one save: every world start writes a `WORLD` record, and opening a different save ends the session first.

Put a mark before each step you ask a human to perform. Then a missing record means something: you can tell "the action produced nothing" from "they never got that far".

### Self reporting

```
/devtool capabilities
/devtool environment
/devtool mods
```

`capabilities` reads the live command registry and the logging category enum, so it reports what the running build supports rather than what a document claims. It cannot drift from the jar.

## Configuration

`config/devtool/devtool.cfg`. Arena defaults and construction block, the NBT truncation limit, whether a bundle runs when an operator joins, whether spawn logging includes dropped items (from 1.12.0 also for removals and cancelled joins), whether removal logging includes chunk unloads (from 1.12.0), whether the command inbox may be opened, whether a dedicated server opens its server inbox (`inbox.serverInbox`, from 1.12.0) or a single-player world does (`inbox.serverInboxSinglePlayer`, from 1.14.0), whether it opens by itself at your own join, how long it waits for you across a reconnect, and which commands of other mods it may run (`inbox.allowedCommands`, from 1.16.0), whether your client allows client actions, whether it reads client request channel requests, and optional client defaults: brightness, music, master, weather, hostile, friendly and ambient volume, keeping the game running when its window loses focus, and dismissing the tutorial's hints; whether a development dedicated server gives you operator rights at your own join from the same game folder, whether your client hides the chat history (from 1.10.0; the "Toggle chat history" key, unbound by default, switches it while the game runs), whether your client records Forge's HUD heights (`client.hudHeights`, from 1.12.0), whether the game leaves your mouse alone while a test runs (`client.leaveMouseAlone`, from 1.15.0), and which key marks a place in a test game (`client.lookKey`, from 1.17.0).

Everything that could change your world or your settings without being asked is off until you turn it on.

## Warning: use a disposable world

**This mod modifies the world irreversibly and without confirmation.**

`arena create` replaces every block in its volume. `arena reset` and `arena clear` delete every non-player entity inside the bounds, dropped items included. A loot chest inside the volume rolls its loot and drops it when it is replaced. Nothing prompts, and nothing can be undone.

That is deliberate. A confirmation prompt would make these commands unusable from a bundle, and resetting the arena is the most common first step of a setup routine. The size limit on creation is the only guard.

Commands can also run from a command block, so a redstone circuit can trigger them with nobody watching.

Use a world you are willing to lose.

## How this differs from what you already have

Two parts of this overlap things that exist. The honest comparison matters more than a feature list.

**Bundles against vanilla functions.** Minecraft 1.12 has functions, which are also ordered command lists. Bundles are not a capability vanilla lacks. They differ in that they live outside the world save and survive a fresh test world, support per command delays and stop on failure, and mark their own boundaries in the log. If none of that matters to you, use functions.

**Inspection against TellMe.** TellMe covers comparable ground and does it well for a human audience. This is not filling a gap. Output lands in `latest.log` next to Forge and your own mod's output rather than in separate dump files, targeting is by deterministic selector rather than interactive right click, and the format is meant for parsing rather than reading. If you are reading it yourself, TellMe is likely the better tool.

## Installing

Two places carry released builds:

- **CurseForge.** The project page is titled **Agent Diagnostics Toolkit**, not Agent Test Toolkit. That platform reserves `Test` as a release-stage word, so the page had to be named differently. Same mod, same `agenttesttoolkit` mod id, same jar.
- **GitHub Releases**, on this repository, with the jar attached to the tag.

Each release records the SHA-256 of its jar in the release notes. To check what you downloaded:

```bash
sha256sum agenttesttoolkit-<version>.jar
```

```powershell
Get-FileHash agenttesttoolkit-<version>.jar -Algorithm SHA256
```

A version tag on its own is **not** a release. If you find a tag with no attached artifact, the jar for that version was never published, and building from source is the only way to obtain it. That is worth avoiding: an early consumer of this toolkit had to resolve the tag, build it, run its tests, inspect the jar and hash it themselves, purely to get a runtime that should have been a download.

Building from source needs a JDK and produces `build/libs/agenttesttoolkit-<version>.jar`:

```bash
./gradlew clean build
```

The build is reproducible from a given commit. Building the same revision twice produces a byte-identical jar, so a checksum published against a revision can be re-derived rather than taken on trust.

### In your mod's development setup

Put the release jar in your mod's development runtime only. In a project from the CleanroomMC ForgeDevEnv template (RetroFuturaGradle), copy it into `libs/` and add one line to `gradle/scripts/dependencies.gradle`:

```groovy
runtimeOnly rfg.deobf(files('libs/agenttesttoolkit-<version>.jar'))
```

`rfg.deobf` remaps the release jar to the development names, so it loads in `runClient` and `runServer`. Do not add it to `implementation` or `compileOnly`, do not pack it into your jar, and do not list it as a dependency of your mod: your mod does not need it to run. Another build setup needs its own runtime-only path with the same remapping. The settings then live in `run/config/devtool/devtool.cfg`.

## Requirements

Minecraft 1.12.2 with Forge. Everything the toolkit records happens on the server, so that is where it needs to be installed. In singleplayer that means installing it normally. The optional client defaults, the chat history option, screenshots, client actions, the client request channel and the inbox opening at a local join to a dedicated server are the only parts that need it on a client, and they need it installed there too, including on another player's client that a step is sent to. A client without the toolkit can still join a server that has it.

Baubles is optional. When it is installed, the toolkit loads after it and adds bauble slots to inventory inspection; without it, nothing else changes. From 1.10.0 the bauble commands and slots also work with Bubbles, a reimplementation of Baubles.

Every subcommand needs permission level 2, typed or inside a bundle. Start with `/devtool help`.

Example bundles are written to `config/devtool/bundles/` on first run and never overwritten, so edit them freely.

## Licence

See [LICENSE](LICENSE).
