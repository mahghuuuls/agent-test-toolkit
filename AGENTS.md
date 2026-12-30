# Agent Test Toolkit

A Forge 1.12.2 mod that turns a manual test into something you can build from a file and read back from a log.

This document is self-contained. Everything you need to use the toolkit is here: the commands, the bundle format, the record vocabulary, and worked examples. `docs/` holds the same material written for a human.

## What you use this for

You have just implemented a feature. You cannot play the game, and asking a person "did it work?" gets you a sentence when you need evidence.

This toolkit gives you two things:

1. **A way to build the test environment from a file you write.** One JSON file becomes one command a person types. Arena, fixtures, gamerules, logging, marks: all of it set up identically every run.
2. **A machine-readable account of what the game did**, written into `latest.log` next to Forge's output and your own mod's output.

The intended shape of a test is: you write the setup, a person performs two or three specific actions, you read the log and decide.

## Your working loop

You never type in the game. **Your hands are the filesystem.**

```
1. WRITE    run/config/devtool/bundles/<yourfile>.json
2. ASK      person runs:  /devtool reload
                          /devtool run <bundle_name>
3. ASK      person performs the actions you listed, in order
4. READ     run/logs/latest.log
```

Step 2 is two commands and never more. If you find yourself asking a person to type a sequence of setup commands, that sequence belongs in the bundle instead.

`reload` re-reads bundles and configuration from disk. It does not disturb an active session, the enabled categories, their filters, or a bundle already running. The same reload runs by itself at every server start, so a file you edited while no world was open is read when the world opens, and nobody needs to type `reload` after opening a world. You need it after a file edit made **while a world is open**; a person who forgets it will run the previous version of your bundle, and the log will not say so. The `RELOAD` record says which reload ran (`trigger=command` or `trigger=serverStart`).

### The loop with the inbox

When the owner has enabled the command inbox, you can start bundles yourself:

```
1. ASK      person, once per world opening:  /devtool inbox open
            (or nothing, when inbox.openOnLocalJoin opens it at the owner's own join)
2. WRITE    run/config/devtool/bundles/<yourfile>.json
3. WRITE    run/config/devtool/inbox/<id>.tmp, then rename it to <id>.req
4. WAIT     for run/config/devtool/inbox/<id>.result.json
5. ASK      person performs the actions you listed, in order
6. READ     the result file and run/logs/latest.log
```

The inbox runs only bundles and read-only toolkit commands, never a vanilla command. From 1.16.0 it also runs those commands of other mods that a person has listed; the list is empty at first. See [The command inbox](#the-command-inbox) and worked example I.

### The loop from the title screen

When the owner has also enabled the client request channel and the inbox's opening at a local join, the owner only launches the game:

```
1. ASK      person launches the game
2. WAIT     for run/config/devtool/client-inbox/status.json with listening: true and a
            startedAtMillis later than the moment you started the launch
3. WRITE    run/config/devtool/client-inbox/<id>.req (through .tmp):  create <name> ...
4. WAIT     for its result, then for run/config/devtool/inbox/status.json
5. WRITE    inbox requests as above, the last one:  client quit
6. READ     the result files, and run/logs/latest.log once the game has exited
```

The client request channel takes these requests at a menu: create, open, connect, quit, from 1.9.0 screen, screenshot and mods, and from 1.11.0 hover, pointer, click, type and config. In a world, the command inbox is the channel; the channel steps taken there are `close`, for a screen that pauses single player, from 1.11.0 `quit`, which leaves the world and closes the game, from 1.15.0 `leave`, which leaves it and shows the title screen, and from 1.11.0, while single player is paused, the screen steps `screen`, `hover`, `pointer`, `type`, `click` and `screenshot` on the screen that pauses it. See [The client request channel](#the-client-request-channel) and worked example K.

### Paths

| What | Where |
| --- | --- |
| Bundles you write | `run/config/devtool/bundles/*.json` (scanned recursively) |
| Configuration | `run/config/devtool/devtool.cfg` |
| Result files | `run/config/devtool/results/<bundle>-<startTick>.json` |
| Inbox requests and answers | `run/config/devtool/inbox/` |
| Server inbox requests and answers (a dedicated server from 1.12.0, single player from 1.14.0) | `run/config/devtool/server-inbox/` |
| Client request channel requests and answers | `run/config/devtool/client-inbox/` of the client |
| Local-join secret (dedicated server only) | `run/config/devtool/local-join.secret` |
| Screenshots on request | `run/screenshots/` of the client that took them |
| The log you read | `run/logs/latest.log` |

On a dedicated server these live under the **server's** directory, not the client's, except screenshots and the client request channel, which belong to the client. A client-side copy of a bundle or a request has no effect on what the server runs.

## Writing a bundle

A file maps bundle names to definitions. One file can hold many bundles; names share a single global namespace across all files.

```json
{
  "feat_redstone_block_setup": {
    "description": "Arena, one placed test block, logging armed",
    "stopOnFailure": true,
    "commands": [
      "devtool session start redstone_block",
      "devtool arena reset",
      "gamerule doMobSpawning false",
      "gamerule doDaylightCycle false",
      "devtool log player_interaction on arena",
      "devtool log block_place on arena",
      { "command": "devtool mark SETUP_COMPLETE", "delayTicks": 20 }
    ]
  }
}
```

Rules that matter to you:

- **Commands take no leading slash inside a bundle.** In chat a person types `/devtool run x`; in the file it is `devtool run x`.
- `stopOnFailure` defaults to **true**. Leave it true for setup, so a broken step does not produce a half-prepared world you then test in.
- `delayTicks` means **wait, then run this command**. The wait starts when the previous command finishes, not at the bundle's start. After `devtool run` that is the nested run's end (before 1.15.0 its start). Commands run at the end of a server tick, after the worlds have ticked, so what a command changes is ticked for the first time in the next tick. Two commands with `delayTicks: 20` put the second 40 ticks in. 20 ticks per second. Put the delay on the command that must run after the wait: to let chunks load after a teleport, keep the teleport immediate and delay the command that follows it. Set `"trace": true` on a bundle to get a `BUNDLE_STEP` record per command showing when it was due and when it ran.
- **`toleratedFailures` lets one command fail without stopping the bundle**, for the specific reasons you name. An idempotent setup like a `fill` that is already done fails on its second run; declare `["commands.fill.failed"]` on that command and it will be tolerated, while a typo in the same command still fails. The key is where the `detail` field of the `ERROR` record begins: most failures have the key alone there, and an unbound placeholder has the key followed by the step to run first (`devtool.placeholder.unbound: run devtool session start <name> first`). Declare the key, the part before any `: `. A command another mod refuses through Forge's command event (its `detail` begins with the error's class, such as `CommandException: `) cannot be tolerated; a step that must be refused that way declares `expectFailure`. A tolerated failure is recorded as a success carrying a note that names the key, so it never reads as a command that simply worked. Each tolerated step also writes one `TOLERATED` record naming the key, with `source=declared` for a key the step declared and `source=builtIn` for the built-in list below, and `BUNDLE_END` counts them in `tolerated`, split from 1.10.0 into `toleratedBuiltIn` and `toleratedDeclared`; `failed` still counts only real failures. A key the step declares is counted as declared even when the built-in list also covers it.
- **`expectFailure` says one command must fail** (from 1.14.0), for a refusal you want to prove: a disabled command, missing resources, a permission, a cooldown. `{ "command": "xp 14L @s", "expectFailure": { "detail": "Vanilla XP is disabled." } }` passes only when the command fails with exactly that; a command that succeeds, or fails for another reason, fails the step with `devtool.assert.failed`. Give either `key`, the failure's key, or `detail`, the whole text the failure would have in the `detail` of its `ERROR` record; both are compared as written, with no pattern and no placeholder. Prefer the key. To learn both, run the step once with any `key`: the `ASSERT` record of that try has the real failure's `key` and `detail`, ready to copy. (The `ERROR` of a step without `expectFailure` is no safe source for the key: it says `caller lacks permission` for `commands.generic.permission` and `no such command` for `commands.generic.notFound`, a wait's or placeholder's detail goes on after its key, and a nested run's says only that it failed.) A mod that throws plain text has that text as its key; one that refuses through Forge's command event has it as its key too, and a detail that begins with `CommandException: `. It writes one `ASSERT` with `predicate=command.failure`, `by`, `expected`, `observed` (`failed` or `succeeded`) and the real failure's `key` and `detail`; an expected failure counts as neither failed nor tolerated, so the run can end `failed=0 tolerated=0`, and the next steps, such as a check that nothing changed, run. It works for waits too, such as `devtool.wait.timeout` for something that must not happen, and for `devtool run`, judged by the nested bundle's first failure; the nested run's own records still say it failed. A step cut off before it ended, because the operator died or left or the server stopped, has no such record; the run then says why. It cannot stand beside `toleratedFailures` on one command. Two limits: a mod that cancels a command without giving an error makes it count as a success (`note="handled by another mod"`), as the game itself does; and a toolkit older than 1.14.0 ignores the word, so there the refused command fails the bundle.
- **Only removal commands may match nothing without a declaration.** Without a declaration, a failure that only says nothing matched (`commands.generic.selector.notFound`, `commands.generic.entity.notFound`, `commands.generic.player.notFound`, `commands.clear.failure`, `commands.effect.failure.notActive`, `commands.effect.failure.notActive.all`) is tolerated for these commands only: `kill`; `clear`; `effect <target> clear`; `scoreboard players reset`; `scoreboard players tag <target> remove`. They remove something, and a teardown that finds nothing to remove is already in the state it wanted. Every other command that matches nothing fails unless its step declares the key: `testfor`, `execute`, `tp`, `teleport`, `give` and every other command, another mod's included. Changed in 1.10.0: up to 1.9.0 the first three keys and `commands.clear.failure` were tolerated for every command, so a `testfor` or an `execute` that matched nothing passed.
- **Two vanilla keys you will often declare.** `commands.fill.failed` is what `fill` reports when every block in the region already is the block you asked for. `commands.setblock.noChange` is what `setblock` reports when the block is already there. Both are the second run of an idempotent setup, and neither is tolerated unless you declare it, on the command itself: `{ "command": "fill -2 99 -1 2 99 4 minecraft:stone", "toleratedFailures": ["commands.fill.failed"] }`. The second run then ends `failed=0` with `tolerated=1`, and its inbox `run` answers `done`, where an undeclared one reports `failed=1` on every run after the first.
- **The toolkit has failure keys of its own**, in the `devtool.` namespace, and you tolerate them the same way: `devtool.wait.timeout` when a wait ran out of time, `devtool.wait.cancelled` when it became impossible, such as the caller changing dimension mid-wait. `devtool.placeholder.unbound` when a placeholder has no value yet, `devtool.placeholder.unsafe` when its value could break the command. `devtool.assert.failed` when an assertion did not match, `devtool.assert.unloaded` when an absence could not be judged because the place is not loaded, `devtool.assert.ambiguous` when a modifier name matches several modifiers. `devtool.scenario.mismatch` when a scenario checkpoint expects a different bundle, or this bundle with different text. `devtool.inspect.notLoaded` when an inspection names a position whose chunk is not loaded. `devtool.save.failed` when `devtool save` could not save a world. `devtool.screenshot.noClient` when the target player's client does not have the toolkit (from 1.8.0, for a screenshot with `hide`, also a client whose hello does not say 1.8.0 or later). `devtool.client.noClient` when your own client does not have the toolkit, 1.4.0 or later (for `quit`, a client that allows actions but said hello with a version older than 1.5.0; for a player action or a reconnect's `logout`, a client whose hello says it is older than 1.7.0; from 1.8.0, for a player action with `screenshotHide`, a client whose hello says it is older than 1.8.0; from 1.9.0, for an input or screen step, a client whose hello says it is older than 1.9.0; from 1.11.0, for `hover`, `pointer`, `type`, `config` or a click with `route=`, one older than 1.11.0; from 1.12.0, for `camera`, `hud` or a hover with `probe=true`, one older than 1.12.0; from 1.13.0, for `client await screen`, `focus gained force=true`, or bare `shift`, `ctrl` or `alt` on a hover or on a button or point click, one older than 1.13.0; the message then names the client's version and the one the step needs), for a `devtool client` step, `devtool.client.notAllowed` when it has not allowed client actions, `devtool.client.notDead` when a respawn is asked of a living player, `devtool.client.dead` when a click, hold, drop or tooltip (from 1.11.0 also `type` or `config`) is asked of a dead player, `devtool.client.busy` while your client is on a reconnect, from the request until it is back and reported (from 1.11.0 also for a second `respawn` or `close` of the same player while one of its kind waits for its answer), and from 1.9.0 `devtool.client.noTarget` when a `client face` finds no single loaded target in your dimension (from 1.10.0 also an `expect=` that finds none). From 1.10.0, in a bundle, for a step that waits on its client's answer (see [Waiting for the client](#waiting-for-the-client-from-1100)): `devtool.client.actionFailed` when the client refused, failed or left the action, `devtool.client.releasedEarly` when a hold or turn ended before its ticks ran out, `devtool.client.wrongTarget` when the client reported another entity under the crosshair than the expected one, or none, `devtool.client.targetDead` when it reported the expected entity dying or dead, from 1.11.0 `devtool.client.noTooltip` when a hover with `item=` saw no tooltip and `devtool.client.wrongItem` when it saw another item's (a hover sees only a tooltip drawn through Forge's tooltip drawing, so `noTooltip` can also mean a tooltip a mod drew its own way; see [the hover step](#the-games-pointer-hover-and-queued-screen-clicks-from-1110)); `devtool.client.ambiguousTarget` when an `expect=` matches several entities, `devtool.client.expectNeedsNewClient` when `face ... expect=` is asked of a client older than 1.10.0, and `devtool.client.waitOutsideBundle` when `wait=`, `expect=`, `client await`, `await screenshot`, or from 1.11.0 `await record` or `await log`, or from 1.13.0 `client await screen`, is typed outside a bundle (from 1.13.0 a single inbox request with `wait=started` or `wait=done` is not refused: it is answered when its wait ends). `devtool.screenshot.failed` when a picture waited on with `await screenshot` could not be saved (from 1.13.0 also a client step's picture that the step's answer says was never taken), `devtool.screenshot.noReport` when its client is older than 1.10.0 and cannot report it (from 1.13.0, for a picture a client step asked with `screenshot=`, a client older than 1.13.0). From 1.15.0, `devtool.bundle.problems` when `devtool bundle check` found commands that fail as written, `devtool.screenshots.refused` when a player named in `devtool screenshots` cannot take a picture, so none was asked, and `devtool.screenshots.incomplete` when not all of them were saved. From 1.13.0, `devtool.screenshot.labelInUse` when a picture is asked of a player under a label already asked of them in the same tick (with `devtool screenshot` or a client step's `screenshot=`) and still kept by a bundle run for its `await screenshot`, which would share its file and report; refused before anything is sent. Use another label, or ask it in a later tick. From 1.11.0, `devtool.await.noClientReport` when `await log client` is asked of a client older than 1.11.0 (or none), which cannot watch its log; `devtool.client.serverMismatch` when a `wait=server` step was reported done but the server did not see its result in time; `devtool.client.teleportPending` when a `look` or `face` was held 40 ticks for a teleport that stayed unconfirmed. `devtool.baubles.absent` when Baubles is not installed, `devtool.baubles.rejected` when a bauble slot refuses the item, from 1.10.0 `devtool.baubles.unsupported` when the installed Baubles provider cannot be driven: one of its methods failed, and the message and an `ERROR` record's `detail` name it. From 1.8.0, `devtool.find.unknownBlock` when `find block` names no block, `devtool.find.badState` when the block cannot have the state asked (a property it lacks, a value it cannot take, or a property the world does not store), `devtool.find.tooLarge` when the box covers more than 1024 chunks. From 1.9.0, `devtool.fixture.notLoaded` when `devtool fixture clear ... strict` found a fixture not loaded. From 1.11.0, `devtool.client.noPlayer` when `devtool client for <player>` names a player who is not online, and `devtool.bundle.operatorDied` when a bundle stopped, or failed at its start, because its operator died (see below). From 1.12.0 (see [Holding, dimension moves and riding](#holding-dimension-moves-and-riding-from-1120)): `devtool.session.none` when `dimension move`, `ride` or, from 1.16.0, `land` runs outside a test session; `devtool.hold.notOnline`, `devtool.hold.riding` and `devtool.hold.dead` when a hold cannot start (`devtool.hold.notOnline` also for a `hold release` of a player who is not online); `devtool.hold.active` when a `client look`, `face` or `ride mount` is asked of a held player; `devtool.hold.ended` when a `hold ... wait=done` ended for another reason than `done`; `devtool.dimension.unknown`, `devtool.dimension.same`, `devtool.dimension.riding`, `devtool.dimension.dead`, `devtool.dimension.positionRequired` and `devtool.dimension.cancelled` when a dimension move is refused or cancelled; `devtool.ride.otherDimension`, `devtool.ride.loop`, `devtool.ride.tooFar`, `devtool.ride.full`, `devtool.ride.cancelled` and `devtool.ride.notRiding` when a mount or dismount is refused. `devtool.assert.notMeasured` when an assertion names a picture that no `find=` or `region=` measured. From 1.16.0: `devtool.land.limit`, `devtool.land.unknown` and `devtool.land.ended` for held or watched land; `devtool.blocks.tooLarge`, `devtool.blocks.unknown`, `devtool.blocks.busy`, `devtool.blocks.otherWorld` and `devtool.blocks.failed` for the `blocks` steps; `devtool.phase.running`, `devtool.phase.tooMany` and `devtool.phase.unknown`; `devtool.item.tooMany` and `devtool.item.unknown`; `devtool.tour.active`, `devtool.tour.playerRequired` and `devtool.tour.incomplete`; the sections of these steps say when. That is the whole list; tolerate any of them on the one command that may fail that way.
- **Some refusals carry no key.** A screenshot label with a forbidden character fails with an `ERROR` record and a message, not a key, so a bundle cannot tolerate it by key. Fix the label instead.
- **Placeholders.** Bind the human once with `devtool session operator @s`, then write `${operator.name}`, `${operator.uuid}` or `${operator.selector}` in any command; a claimed fixture is `${fixture.<handle>.uuid}` once `devtool fixture claim` has named it, and from 1.8.0 a fixture `devtool fixture clear` removed keeps that value until the session ends, so its absence can be asserted (a released one does not). That is the whole list. An unknown placeholder fails the file at reload. A value is filled in when the command runs, and a command whose value is missing fails with `devtool.placeholder.unbound` instead of running with a blank. From 1.9.0 its message names the missing step: `devtool session start <name>` with no session, `devtool session operator <player>` with no operator, `devtool fixture claim <handle> ...` for a handle not claimed; the key is the same. The bundle's `ERROR` record carries that step in `detail`, after the key (`detail="devtool.placeholder.unbound: run devtool session start <name> first"`), and an inbox `run` answer whose first failure is one carries the same text in `detail`, so you read it without the chat.
- **Quiet runs (from 1.9.0).** A run the inbox started is quiet; a run typed in chat, at the console, by a command block or by join automation is not, unless it asks. `devtool run <bundle> quiet=true|false` (also `devtool bundle run ...`, and `run <bundle> quiet=false` in an inbox request) or `"quiet": true|false` in the bundle file decide it instead; the word on the command outranks the file. A nested run follows its parent unless its own `quiet=` word or its file says otherwise. While a quiet run's command executes, vanilla command feedback ("Teleported ...") reaches nobody's chat, neither yours nor the grey line other operators see, and the toolkit's own `[DevToolkit]` replies are dropped too; the server log keeps the vanilla line whenever the `logAdminCommands` rule is on (the default). A failed command still shows one red line: `[DevToolkit] Bundle '<name>' command <index> failed: <key>`, with `index` counted from 0 as in the records. **Still visible:** chat a command sends by itself rather than as feedback (`list`, `help`, `say`, `tellraw`, `msg`, a `gamerule` query, a mod's own messages), the failure message of a command run inside `/execute`, which vanilla sends to the sender directly (with the `commandBlockOutput` rule on), titles and action bars, and a checkpoint cue in the `chat` form. `BUNDLE_START` and `BUNDLE_END` carry `quiet`, and `BUNDLE_END` carries `chatSuppressed`, the lines kept out of the chat. `quiet` is not part of the bundle's `hash`.
- **Quiet mode keeps out of the chat (from 1.10.0):** in a quiet run, vanilla feedback and the toolkit's replies, as above; for every inbox request other than `run`, its toolkit replies and vanilla feedback too ("Reloaded", "Asked your client to close"), since its answer file and the log carry the result; and the reply to `devtool checkpoint ack` when everything it answers was armed or cued by a quiet run (the panel closing is the confirmation, and the `CHECKPOINT action=ack` record says `quiet=true`). **It does not keep out:** the one red failure line (`[DevToolkit] Bundle '<name>' command <index> failed: <key>` for a run, from 1.11.0 `[DevToolkit] Bundle '<name>' at its start failed: devtool.bundle.operatorDied` for a run that failed before its first step, `[DevToolkit] Inbox request '<verb>' failed: <key>` for a single request, a `client` request named with its step, as `'client close'`), a refused acknowledgement's error, the lines listed as still visible above, vanilla's and other mods' own messages, and a person's own typed commands and their replies other than the acknowledgement. A client step a single request sent that its client reports refused or failed after the request was answered (a `client close` with nothing open ends `CLIENT_ACTION result=failed reason=noScreen`) also shows one red line, `[DevToolkit] Inbox request 'client <step>' failed: <reason>`, when the report arrives; `done` shows nothing, and a step a bundle sent follows the bundle's rules.
- **Result files.** Put `"result": true` on a bundle and each run writes `run/config/devtool/results/<bundle>-<startTick>.json`: the `BUNDLE_END` counters including `tolerated` (from 1.10.0 also `toleratedBuiltIn` and `toleratedDeclared`), then assertions with outcomes, failures, markers, checkpoints, waits, and `toleratedSteps` with one entry per `TOLERATED` record, all copied from the log records. From 1.6.0 it also says which run it is: `channel`, `caller` and, for a run an inbox request started (or a bundle nested in one), that request's `requestId`, all from `BUNDLE_START`; and `startedAtMillis` (wall-clock milliseconds, a number) and `world` (the save folder, left out when there is none), noted when the run started and carried by no record. From 1.12.0 a run the [server inbox](#the-server-inbox-from-1120) started also has `inbox=server`, from `BUNDLE_START`, so its `requestId` is read against that inbox's folder; any other run's file has no `inbox`. Two runs of a bundle at the same tick share the file name, and the later overwrites the earlier; these fields tell you which one you are reading. The inbox answer of a `run` names the file as `resultFile` once it is written. Read that when you want a run's verdicts without grepping; read the log when you want everything. From 1.15.0 it has `openScreen`, as `BUNDLE_END` does. From 1.17.0 a failed or tolerated command also has `failureText`: the failure as a person reads it in the chat, its values filled in, on one line of at most 500 characters, in the records `ERROR`, `TOLERATED` and `ASSERT predicate=command.failure`, in this file and in the inbox answer. The key alone says `commands.generic.num.tooBig`; the text also says which number. It depends on the game's language, so a check or a `toleratedFailures` entry compares the key, never the text.
- **No comments.** JSON has none, and a `"_comment"` key at the top level fails the *entire file*, because every top-level entry must be a bundle. Use `description`.
- **A duplicate name loads from neither file**, and the error names both. Prefix your bundles so they cannot collide: `feat_`, or the feature's name.
- `example_` is reserved for the bundles the toolkit ships.
- **Not a scripting language.** No variables, conditionals, loops, or arithmetic. The four placeholder forms above are lookups, not a language: `say ${player}` is not one of them, so the file is refused at reload with the placeholder named. If you want a variable, write two bundles.
- **Nesting works**: a command may be `devtool run other_bundle`. The parent waits; the child's whole outcome counts as one command. Cycles and nesting past depth 10 are refused before anything runs.
- **A bundle stops when its operator dies (changed in 1.11.0).** The operator is the player the bundle runs as: whoever ran it, or the inbox operator for an inbox run. When that player dies, the bundle stops whatever `stopOnFailure` says: a step already running finishes, an active wait ends `AWAIT outcome=cancelled reason=operatorDied`, no further step runs, `BUNDLE_END` says `stoppedEarly=true reason=operatorDied`, and the run counts one failure with `devtool.bundle.operatorDied` (an `ERROR` record with that `key` and the `index` of the step that was running, in the result file's failures; the inbox answer's `firstFailure` and `stopKey`). A bundle started while its operator is dead fails the same way at its start, runs no step and restores no scenario checkpoint; its `ERROR` record has no `index`. A nested bundle follows the bundle that started it, and ends first: its `AWAIT` and `BUNDLE_END` come before the parent's `BUNDLE_END` and answer. Another player's death never stops a bundle. Put `"operatorMayDie": true` on a bundle whose steps kill or may kill the operator on purpose: it runs on, and a later step can bring the operator back (`client respawn wait=done`). Its own `operatorMayDie` counts only when the bundle is not nested. The `OPERATOR_DEATH` record is written either way. `operatorMayDie` is part of the bundle's `hash` only when true. Up to 1.10.0 a bundle went on after its operator died.
- A bundle runs **as whoever ran it**, fully. Permissions, position, world, and sender identity are the caller's own, so a command may omit its player argument exactly as if typed in chat: `gamemode creative` works, and so do bare `clear`, `kill`, `tp`, `xp`, `spawnpoint`, `setworldspawn` and `scoreboard`. A bundle is a convenience for typing, never a way to widen permissions.
- **Every `devtool` subcommand needs permission level 2**, typed or inside a bundle. A caller below level 2 cannot run any of them from a bundle either. `BUNDLE_START` records the level the toolkit checked as `permissionLevel`, with `caller` and `channel`.
- **In 1.0.0 that was not true.** Those eight commands failed with `commands.generic.player.unspecified` when their player argument was omitted, because the sender was substituted. Fixed in 1.0.1. If you are writing for 1.0.0, pass an explicit selector such as `@p`.

### Checking a bundle before you run it (from 1.15.0)

`devtool bundle check <name>`, or the request `check <name>` in the inbox, reads the loaded bundle in the order it would run, with the bundles it runs. It follows the test session, the fixtures and the online clients from how they are now, runs nothing and changes nothing. Use it before a long run: a `ride mount` without a session at command 138 is found at once, not after 137 commands.

A finding is one of three kinds:

- **`problem`**: the command fails as written. Reasons: `wrongWords` (the command does not take these words; `detail` is its answer), `unknownBundle`, `nestingRefused` (a bundle that would run itself, or too deep), `noSession`, `fixtureNotClaimed` for a `${fixture...}` placeholder, `clientTooOld` for a player who is online and named in plain words, not by a placeholder or a selector.
- **`possible`**: it depends on the run, so nobody can say it beforehand. The same reasons, and `operatorNotBound`, said once, at the first command that needs one: a run from the inbox binds the player who opened it by itself. A step with `toleratedFailures` or `expectFailure` is at most `possible`; so is a bundle that is not loaded, named after a `devtool reload`, and a name made with a placeholder, as in `devtool run setup_${operator.name}`. After `execute`, `function`, or a nested bundle that is not known, a finding about a session or a fixture is at most `possible` until the bundle starts or stops a session itself, and one about a bundle or a client to the end. Everything in a nested bundle run after it is at most `possible` too, and that nested bundle makes the session and the fixtures uncertain again. So put an `execute` as late as you can. Commands in a bundle run after a `devtool reload` are also at most `possible`, and that bundle too makes the session and the fixtures uncertain. After a nested bundle that may stop early, a finding about what that bundle may have changed is at most `possible`.
- **`notChecked`**: nothing is said about it. `notToolkit` is a command of the game or of another mod. `wordsNotRead` is a toolkit command whose words only its run reads: `checkpoint`, `assert`, `inspect`, `nbt`, `find`, `log`, `arena`, `baubles`, `scenario`, and wrong-looking words with a `~`. `tooManyCommands` is where a check stops, after 10000 commands.

Each finding is one `BUNDLE_CHECK` record, and a last one has `kind=counts`; the fields are in [docs/bundles.md](docs/bundles.md#checking-a-bundle-1150). With a `problem` the command fails with `devtool.bundle.problems`; `possible` and `notChecked` do not fail it. **No problem found does not mean that the run passes**: it does not look at the world, at what a command finds there, or at commands of the game and of other mods. Of the commands that start other commands it knows only `execute` and `function`: when another one starts or stops your session, a `problem` after it can be wrong. A bundle written to fail on purpose gives a `problem` unless the step says so with `expectFailure`.

### Split setup from teardown

Write them as separate bundles and make teardown re-runnable:

```json
{
  "feat_redstone_block_teardown": {
    "description": "Return to a neutral state without ending the session",
    "stopOnFailure": false,
    "commands": [
      "devtool log all off",
      "devtool arena clear",
      "kill @e[name=probe]",
      "clear @p"
    ]
  }
}
```

`kill` matching nothing and `clear` on an empty inventory both **succeed**, deliberately, so a teardown survives being run twice.

## What you can observe

Eleven categories (`item_pickup` from 1.8.0, `entity_remove` and `entity_join_cancelled` from 1.12.0). **All are off by default**, and a category that is off produces no records at all.

| Category | Records | Emits |
| --- | --- | --- |
| `block_place` | a block being placed | `BLOCK_PLACE` |
| `block_break` | a block being broken | `BLOCK_BREAK` |
| `entity_spawn` | an entity genuinely spawning | `ENTITY_SPAWN` |
| `entity_death` | an entity dying | `ENTITY_DEATH` |
| `entity_damage` | damage dealt, with the outcome | `ENTITY_DAMAGE` |
| `player_interaction` | right or left clicking a block | `PLAYER_INTERACT` |
| `entity_interaction` | right clicking an entity | `ENTITY_INTERACT` |
| `item_use` | using an item while targeting nothing | `ITEM_USE` |
| `item_pickup` | a player picking an item up, from 1.8.0 | `ITEM_PICKUP` |
| `entity_remove` | a non-player entity leaving a server world, with why, from 1.12.0 | `ENTITY_REMOVE` |
| `entity_join_cancelled` | a non-player entity's join to a world that a listener cancelled, from 1.12.0 | `ENTITY_JOIN_CANCELLED` |

```
devtool log <category> on
devtool log <category> on arena
devtool log <category> on radius <n>
devtool log <category> on radius <n> follow
devtool log <category> off
devtool log all off
devtool log status
```

A category name not in the table fails the command, and so a bundle step, rather than doing nothing. From 1.13.0 its message lists the valid names (`Unknown logging category: entity_damge. Valid categories: block_place, ...`; it used to point at `devtool log status`, which shows only the enabled ones), and its `ERROR` record carries them as `valid`.

**Enable narrowly and late; disable early.** Put the enables at the end of your setup bundle, immediately before the mark, so the setup's own block placements do not fill the log you are about to read.

**Filter the noisy ones.** `entity_spawn` in particular will produce hundreds of records if a person walks into fresh terrain, because generating terrain genuinely spawns hundreds of entities. That is correct behaviour and it will still make your log unreadable. One filter per category, replacing any previous one; a radius filter is anchored where the person stood when it was applied and does not follow them. From 1.10.0, `radius <n> follow` centres it on the player who turned it on wherever that player is at each event, in their current dimension, so a test that teleports far away still records around them; `log status` names it `radius=<n> follow player=<name>`. While that player is not online nothing is recorded, and the first event that finds the player gone writes one `LOGGING filter=paused reason=playerGone` with `category`, `player` and `playerUuid`. The filter notices the player is back only when an event of that category finds them online, so it writes the record again only after such an event: a leave and a return with no event of the category between them count as one absence; status then adds `(PLAYER GONE, admitting nothing)`. Any word after the radius other than `follow` is refused and changes nothing.

**A spawn egg names its entity after `ENTITY_SPAWN` is written.** Minecraft spawns the entity first and applies the egg's custom name afterwards, so the spawn record of an entity from a named egg has no `name`. Select it by position or type, or inspect it a tick later, rather than expecting the name on the spawn record.

**A pickup removes the item entity.** `ITEM_PICKUP` carries `count`, the amount that entered the inventory: a stack that only partly fits writes the part that went in, and the rest gets its own record when it is picked up later. Once the whole stack is in, the item entity is gone, so an entity count or `devtool entities nearby` right after it reads 0 for that item. The `ITEM_PICKUP` record is the evidence of the pickup. The filter is judged at the item entity's position.

**A removal says what the toolkit saw, not who did it** (from 1.12.0). Forge has no event for an entity leaving a world; the toolkit listens to each server world and reads the entity as it goes. `ENTITY_REMOVE` `reason` is `died` (a living entity at zero health, about 20 ticks after its `ENTITY_DEATH`), `dimension` (it travelled to another dimension; the copy that arrives there is a new spawn with the same UUID, and the record's `dimension` and position are where it left from, which is also where the filter judges it), `removedAlive` (a living entity removed with health left: a despawn and a mod's removal look the same), `removed` (any other entity: an arrow picked up, a projectile that hit something) or `unloaded` (its chunk unloaded, written only with `diagnostics.removeIncludeUnloads`). Players are never recorded. Dropped items and experience orbs follow `diagnostics.spawnIncludeItems` as in `entity_spawn`. Each new category has its own filter, set with `devtool log entity_remove on ...` or `devtool log entity_join_cancelled on ...`; `entity_spawn`'s filter does not apply to them. `ENTITY_JOIN_CANCELLED` says that a join was cancelled, never who cancelled it, since Forge's event does not carry that: `kind` is `newSpawn` or `chunkLoad`, and `forced=true` marks a new spawn the world let in anyway. Forge itself cancels one join: a dropped item whose item has its own entity class is replaced by that entity, so with dropped items included it shows as an `ENTITY_JOIN_CANCELLED` of the `minecraft:item`, then an `ENTITY_SPAWN` of a different entity.

You can turn categories on and off **mid-test** from a second bundle. This is the right tool when a first run gives you an ambiguous result: re-run with one more category enabled rather than enabling everything up front.

## Commands

Every subcommand requires permission level 2, typed or inside a bundle. Root command `devtool`, alias `att` (a fallback, not a guarantee: a mod whose own command is `att` takes it, and nothing reports that).

An unknown subcommand fails with an `ERROR` record and, in the chat reply only, names the closest real one when there is one: `devtool logging` answers "Did you mean log?". The `ERROR` record carries only the typed name. A typed word shorter than three letters gets no suggestion. Otherwise the suggestion is a subcommand one edit away; failing that, a subcommand of at least three letters that the typed word starts with, or that starts with the typed word; failing that, a subcommand two edits away. It is text only; nothing runs.

### Environment preparation

| Command | Effect |
| --- | --- |
| `devtool arena create [w] [h] [l] [block]` | Build a sealed, lit, empty box centred on the caller |
| `devtool arena reset` | Rebuild structure and empty the interior. **Idempotent** |
| `devtool arena clear` | Empty the interior, leave the structure |
| `devtool arena info` | Bounds, origin, start position, construction block |

Dimensions are the **interior**: `create 20 10 20` gives twenty blocks to walk in. One arena per dimension, stored in the world save, so it survives a restart. Lighting is in the floor, not the ceiling, so it works at any height and nothing hostile spawns inside, except slimes, which ignore light (in a slime chunk below y 40).

`arena reset` at the top of every setup bundle is the single highest-value habit here. It is what makes two runs comparable.

Creating an arena also moves the caller's respawn point to its start position. Minecraft revalidates that on death and silently falls back to world spawn if the position has become obstructed, reporting **"Your home bed was missing or obstructed"**, which is misleading, since no bed is involved. If a person reports respawning far away after seeing that, the arena start was blocked.

Arena commands place blocks without emptying containers first. A loot chest inside the arena's volume therefore rolls its loot table and drops the items when `create`, `reset` or `clear` replaces it. Build loot tests outside the arena, or place the chest after the reset.

### Keeping test mobs and the player alive

A card with a hostile mob fails for the wrong reason when the mob burns in daylight or kills the player before the step the card is about. None of this needs a toolkit command:

- **An undead mob that does not burn.** A helmet in its head slot stops daylight burning, as long as the helmet lasts: the sun wears it down, and a plain leather helmet breaks after about two minutes, so make it unbreakable: `summon minecraft:zombie ~4 ~ ~ {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:"minecraft:leather_helmet",Count:1b,tag:{Unbreakable:1b}}]}` (the list is feet, legs, chest, head). Or give it Fire Resistance after summoning it: `effect @e[type=minecraft:zombie,r=8] minecraft:fire_resistance 1000000 0 true`; it still catches fire and looks it, only the damage stops, and a burning zombie can set the player alight. Or avoid the sun: `time set night` with `gamerule doDaylightCycle false`. A modded mob may burn by its own rule; check that one in game.
- **A player who survives the mob.** `effect @s minecraft:resistance 300 4 true` (level 5; each level takes 20 percent off, so level 5 takes all of it, though not damage from falling out of the world or from starving) and `effect @s minecraft:instant_health 1 4 true` before the mob arrives. A death in the middle of a card loses the state the card set up: drops, position, respawn point.
- **A clean test world.** A world the client request channel created or opened can fill with mobs while nobody is looking, and a flat world spawns slimes in its slime chunks (about one chunk in ten) below y 40, at any light level, `structures=false` or not. Start the first bundle of a launch with `gamerule doMobSpawning false`, a moment of `difficulty peaceful` (it removes every hostile mob in the loaded chunks, slimes included, over the next ticks; mobs saved in unloaded chunks come back with them, and a hardcore world stays hard), then the card's own difficulty, and remove the dropped items and orbs. A `kill` that finds nothing is already tolerated (`commands.generic.selector.notFound`):

```json
{
  "world_prepare": {
    "description": "No spawning, no hostile mobs, no drops, a healed player",
    "stopOnFailure": true,
    "commands": [
      "gamerule doMobSpawning false",
      "difficulty peaceful",
      { "command": "difficulty normal", "delayTicks": 20 },
      "kill @e[type=minecraft:item]",
      "kill @e[type=minecraft:xp_orb]",
      "effect @s minecraft:instant_health 1 4 true",
      "devtool mark WORLD_PREPARED"
    ]
  }
}
```

### Setting a player's held slot (from 1.14.0)

`devtool heldslot <player> <0-8>` makes that hotbar slot one online player's held one, from the server: on the server at once and on the client through the game's own packet, whatever screen is open, and also for a client without the toolkit. The slots count as in `client select`. It writes `HELD_SLOT` with `player`, `from`, `to` and `item` (`empty` for none). A slot outside 0 to 8, or a name that is not one online player, fails the command. It sets a state for a test; it does not test how a player selects a slot, which `client select` does. It is not an inbox verb: put it in a bundle.

### Hurting an entity with a named source (from 1.13.0)

`devtool hurt <target> <amount> [source=<name>] [resetCooldown]` hits exactly one living entity once, through the game's own damage call (`attackEntityFrom`), with the game's own damage source of that name, so armour, potions, the hurt cooldown, Forge's damage events and every mod's listeners treat it as any other hit of that source. It needs no test session and works with any client, or none; the console and its bundles may use it. It is not an inbox verb: put it in a bundle and `run` it.

- **The target** is read as the other entity commands read it: a selector, a UUID, an entity id or a player name, and in a bundle `${fixture.<handle>.uuid}`.
- **The amount** is a number above zero, such as `4` or `2.5`. Not a number, not finite, or zero or less is refused. An amount under 0.005 is still a hit, but records write two decimals, so it shows as `amount=0.00`.
- **The source** is one of 20 names, case ignored: `generic` (the default), `magic`, `inFire`, `onFire`, `lava`, `fall`, `outOfWorld`, `starve`, `drown`, `wither`, `cactus`, `inWall`, `hotFloor`, `lightningBolt`, `cramming`, `flyIntoWall`, `anvil`, `fallingBlock`, `dragonBreath`, `fireworks`. Each is the game's own object, never a new source with the same name, so code that compares sources by identity sees the real one. Any other name is refused, and the message lists the valid ones (`Unknown damage source: fire. Valid sources: generic, magic, ...`).
- **`resetCooldown`** sets the target's hurt cooldown (`hurtResistantTime`) to 0 before the hit, so the full amount is tried even right after another hit. Without it, a hit inside the cooldown does only what exceeds the last hit, or nothing.
- **Refusals**, none with a `HURT`. These write an `ERROR`: an unknown source (`Unknown damage source`), a bad amount (`Hurt amount is not a number`, `is not finite`, `is not above zero`), a target that matches no entity or several, and a target that is not a living entity, such as an item or an item frame (`Hurt target is not a living entity`). A usage error writes none: too few or too many words, a word that is neither `source=` nor `resetCooldown`, or either of them twice. It only fails the command with the usage; in a bundle the bundle's own failure record shows it.

**The `HURT` record** is written whatever logging is on: `target`, `targetUuid`, `source`, `amount`, `resetCooldown`, `accepted`, `healthBefore`, `healthAfter`, and for a player `spawnProtectionTicks`, read before the hit. `accepted` is what the damage call answered: `true` means the game took the hit, not that health dropped (armour, a potion or a mod can still bring it to nothing); `accepted=false` is the game refusing the hit, not a failure of the command. How much got through is in `ENTITY_DAMAGE` with `entity_damage` on, written at the end of the tick as for any hit, so after `HURT`. A hit may kill: on a fatal hit the death comes inside the damage call, and the hits that caused a death are written before it, so the order is `ENTITY_DAMAGE` (with `entity_damage` on, and `ENTITY_DEATH` right after it with `entity_death` on), then `OPERATOR_DEATH` (when the target is the operator), then `HURT`, all in one tick. A bundle whose `hurt` may kill its operator needs `"operatorMayDie": true`.

**The protection after a join or respawn.** For 60 ticks after a player logs in or respawns, the game refuses every damage source but `outOfWorld`; on a dedicated server with PvP on it also lets `fall` through. A `hurt` of that player then answers `accepted=false`, and `HURT` shows `spawnProtectionTicks` above 0. `devtool inspect player` shows the ticks left as `spawnProtectionTicks`. Wait it out in a bundle with `"delayTicks"` on the `hurt` (61 or more after the join or respawn), or check `spawnProtectionTicks=0` first. A mob has no such protection. A player in creative or spectator mode refuses every source but `outOfWorld` at any time, by the game's own rule.

```json
"devtool log entity_damage on",
"summon minecraft:zombie ~3 ~ ~ {CustomName:\"probe\",NoAI:1b}",
"devtool hurt @e[type=minecraft:zombie,name=probe] 4 source=magic",
"devtool hurt @e[type=minecraft:zombie,name=probe] 4 source=magic resetCooldown"
```

Read back (an excerpt, fields in record order) `HURT target=minecraft:zombie source=magic amount=4.00 resetCooldown=false accepted=true healthBefore=20.00 healthAfter=16.00`, then `ENTITY_DAMAGE outcome=APPLIED`, and for the second hit `resetCooldown=true accepted=true healthBefore=16.00 healthAfter=12.00`. Without `resetCooldown` the second hit, inside the cooldown, would take nothing. `magic` passes armour by the game's own rule, as `generic`, `onFire` and `outOfWorld` do, which is why the example uses it: a zombie has 2 armour points, so a source that armour reduces, such as `inFire`, `lava` or `cactus`, would take 3.94 of the 4 and leave `healthAfter=16.06`. With an armour-reduced source, read the health from the record rather than assuming the full amount.

### Forcing an attribute with a held item

To pin an attribute for a test (a mod's crit chance at 0, a fixed attack damage), give the player an item whose NBT carries the modifier. Vanilla 1.12.2 applies it while the item is in the named slot, with no toolkit command:

```
give @s minecraft:stick 1 0 {AttributeModifiers:[{AttributeName:"generic.attackDamage",Name:"pin_test",Amount:-1.0d,Operation:2,UUIDMost:1001L,UUIDLeast:1L,Slot:"mainhand"}]}
```

- `AttributeName` is the registered name: vanilla's `generic.*` (`generic.attackDamage`, `generic.attackSpeed`, `generic.movementSpeed`, `generic.armor`, `generic.luck`, ...) or a mod's own. `devtool inspect attributes` lists the names the player has, and from 1.13.0 `devtool inspect attributes @s <name>` reads one attribute's live value, with its modifiers and its limits (`min`, `max`): the place to look for what an attribute is right now.
- `Operation` 0 adds `Amount`, 1 adds `Amount` times the base plus every operation-0 amount (the base and the additions together), 2 multiplies the total by 1 + `Amount`. So `Operation:2` with `Amount:-1.0d` forces the value to 0, and the attribute's own minimum still applies.
- `Slot` is `mainhand`, `offhand`, `head`, `chest`, `legs` or `feet`; without it the modifier applies in every slot. Each modifier needs a non-empty `Name` and a UUID of its own (`UUIDMost`, `UUIDLeast`): two with one UUID on one attribute clash.
- The list replaces the item's own modifiers: a sword given this way loses its usual damage and speed.
- The game applies a held item's modifiers at the player's next tick. Check a tick later: `devtool assert attribute @s generic.attackDamage modifier pin_test amount -1`, then `... value 0`.

### Session and marks

| Command | Effect |
| --- | --- |
| `devtool session start <name>` | Stamp every subsequent record with a name and a relative tick |
| `devtool session stop` | End it. From 1.13.0 `devtool session end` does exactly the same |
| `devtool session status` | Report the active session and its operator, if bound |
| `devtool session operator <player>` | Bind exactly one online player as the session's operator, by name or selector. Zero or several matches are refused. The binding ends when the session stops or the player disconnects, and every change writes an `OPERATOR` record |
| `devtool mark <label>` | Write a labelled marker record. The chat reply repeats the label, so an operator can tell which marker fired |

Start a session in every setup bundle. Without one you are searching a log; with one you are reading a slice of it.

A session lives in memory. `session stop` forgets the session's fixture handles, but the tags stay on the entities, so a new session of the same name finds and adopts them again on its first `fixture list` or `fixture claim` (see the fixture rows below). A full restart of the game or the server ends the session; only a scenario checkpoint restores one.

A session belongs to one save. Leaving to the title screen and reopening the same save keeps it. Opening a different save stops it first, with `SESSION_STOP reason=worldChanged`, which also ends its operator binding and forgets its fixtures. See [Worlds and sessions](#worlds-and-sessions).

**Marks are how you tell "the action produced nothing" from "they never got that far."** When you ask a person for a sequence of actions, put a mark before each one. Then a missing record is informative instead of ambiguous.

### Inspection

| Command | Effect |
| --- | --- |
| `devtool inspect player [selector]` | Position, health, hunger, experience, gamemode, held items, effects, and `openContainer`: `inventory`, or the class of another container the server has open for the player. The server cannot tell the player's own inventory screen from no screen: both are `inventory`. From 1.12.0 also who rides what: `vehicle` (its type, or `none`) with `vehicleUuid`, and `passengers` (a count) with `passengerUuids` (comma separated) when there are any. From 1.13.0 also `spawnProtectionTicks`, the ticks left of the game's protection after a login or respawn (see [Hurting an entity](#hurting-an-entity-with-a-named-source-from-1130)); left out, with one `ERROR` per launch, when it cannot be read |
| `devtool inspect entity <selector>` | Registry id, position, motion, health, effects. From 1.12.0 also `vehicle`, `vehicleUuid`, `passengers` and `passengerUuids` as for a player, and for a living entity its hurt details (`hurtTime`, `lastDamage` and more; see `ENTITY_INSPECT` under [Record vocabulary](#record-vocabulary)) |
| `devtool inspect block <x> <y> <z>` | Block id, metadata, blockstate, tile entity class, and from 1.8.0 `blockLight` and `skyLight`, the light values stored at the position (0 to 15) |
| `devtool inspect chunk [<x> <z>]` | From 1.8.0: the flags of the chunk holding that block column (default your own), as one `CHUNK_INSPECT` record: `dimension`, `chunkX`, `chunkZ`, `loaded`, and when loaded `terrainPopulated` (the generator has decorated it), `lightPopulated` and `populated`, the game's own flags. Coordinates may be `~`-relative; the console must give absolute ones. An unloaded chunk is `loaded=false`, not a failure, and it is not loaded |
| `devtool find block <block> [<property=value,...>] <x1> <y1> <z1> <x2> <y2> <z2> [limit <n>]` | From 1.8.0: every position in the box, in the caller's dimension, holding that block (a registry id), and with a state only those whose stored state has every value given. See [Finding a block](#finding-a-block) |
| `devtool inspect container <x> <y> <z>` | A container's occupied slots, one `INVENTORY_INSPECT` record each. A container whose loot table has not rolled yet is reported as `lootRolled=false lootTable=<id>` with no `occupiedSlots`, and its loot is **not** rolled |
| `devtool inspect inventory [selector]` | Occupied slots across inventory, armour, offhand, and bauble slots when Baubles is installed (`section=baubles area=baubles slotType=...`) |
| `devtool inspect attributes [selector\|uuid] [attributeName]` | One `ATTRIBUTE` record per attribute of a living entity (default the sender), each followed by one `ATTRIBUTE_MODIFIER` per modifier. A target that is not a living entity fails with an `ERROR`. From 1.13.0 each `ATTRIBUTE` adds `min` and `max`, the attribute's limits, and `ranged`; with an attribute name after the target, only that attribute and its modifiers are written. See [Attribute limits and one attribute](#attribute-limits-and-one-attribute-from-1130) |
| `devtool entities nearby <radius>` | Every entity within the radius, one record each |
| `devtool nbt entity <selector|uuid|entityId>` | Raw NBT for an entity. A UUID or an entity ID finds a loaded entity in any dimension without the selector engine; the record says which dimension, and a miss writes an `ERROR` with the `dimensionIds` that were searched, so an entity left in a dimension that has since unloaded reads as exactly that. When a selector matches nothing, the `ERROR` record carries `selectorPermission`, `dimensionCount`, `dimensionIds`, `senderDimension` and `liveEntities` |
| `devtool nbt block <x> <y> <z>` | Raw NBT for a tile entity |
| `devtool nbt held` | Raw NBT for the held item: only the stack's `tag` |
| `devtool nbt entity <target> path=<path>`, `nbt block <x> <y> <z> path=<path>`, `nbt held path=<path>` | From 1.10.0: one value by path, as one `NBT_VALUE` record with the lookup fields of `NBT`, `path`, `found`, and `type` and `value`, or `missingAt` (the steps up to the first that found nothing). A held item's path is read from the whole saved stack (`id`, `Count`, `Damage`, `tag`, `ForgeCaps`), so `path=Damage` works where raw `nbt held` shows only `tag`. See [NBT paths](#nbt-paths-from-1100) |

**Raw `nbt` takes nothing after its target (changed in 1.10.0).** Any word after the target other than `path=...` is refused as a usage error, in chat, bundles and inbox requests alike. 1.9.0 ignored such words, so a mistyped `path=` wrote the whole compound and looked like an answer.

**`inspect block` does not report container contents.** It answers what a block *is*: id, metadata, blockstate, tile entity class. For what is *inside* a chest, use `nbt block`, which writes the tile entity's raw NBT including every occupied slot. Two commands, two questions, and mistaking one for the other has already cost an external project a workaround it did not need.

A container whose loot table has not rolled writes a `LootTable` reference instead of items, so `nbt block` also distinguishes "loot not generated yet" from "these are the contents". `inspect container` says the same thing as `lootRolled=false` and leaves the loot unrolled, because reading any slot of such a container would roll it. Neither command changes the container.

**Inspection never loads a chunk.** `inspect block`, `inspect container` and `nbt block` check that the position is loaded before reading it. An unloaded position fails with `devtool.inspect.notLoaded` and an `ERROR` record naming the position and dimension, and nothing is loaded or generated. This holds in chat, in bundles and through the inbox. To inspect something far away, get a player there first, or wait for its chunks with `devtool await chunks`. `inspect chunk` and `find block` (from 1.8.0) read only chunks already loaded and never load one either, nor keep one loaded longer.

**The light fields are the stored values,** as the F3 screen shows them. A solid block stores 0 unless it gives light itself, so read the light on a face from the air block beside it; a torch's own position reads its 14. `skyLight` is the value before the time of day dims it: an air block open to the sky reads 15 at night too.

**Loaded does not mean decorated.** The world generator decorates a chunk (trees, ores, lakes, flowers) only once its +X, +Z and +X+Z neighbours are loaded too, and that decoration writes into those neighbours. A chunk can be loaded for a while before the decoration that reaches into it has run, so a `fill` right after a plain `await chunks` can be overwritten a moment later. `devtool inspect chunk` shows the flags; `devtool await chunks ... populated` waits for them.

**A selector matching more than one entity is an error, not an invitation to pick one.** Name your fixtures on summon and select on the name:

```
summon minecraft:zombie ~3 ~ ~ {CustomName:"probe",NoAI:1}
devtool inspect entity @e[name=probe]
```

Inspection reports what Minecraft and Forge expose. A modded tile entity's class is named; its contents are not interpreted.

NBT goes to the log, never to chat, and is truncated at `maxNbtOutputLength`. Truncation is always reported with the original length, so you can tell whether raising the limit would recover the rest.

#### NBT paths (from 1.10.0)

A path is keys separated by dots and list indexes in brackets: `Inventory[0].id`, `tag.ench[0].lvl`, `ForgeCaps."jawms:player_mana".currentMana`. A key holding a dot, a bracket, a double quote or a space is written in double quotes, with `\"` and `\\` for a quote and a backslash inside them; a colon needs no quotes, so `ForgeCaps.jawms:player_mana.currentMana` is the same path. An index reads a list, or a byte or int array, from 0. It counts saved entries, not slots: vanilla saves only occupied slots, so `Items[0]` is the first saved item, and its `Slot` field (`Items[0].Slot`) says which slot it is in. Forge saves an entity's, a block entity's and a stack's capabilities under `ForgeCaps.<capability id>`, so a mod's capability value is readable when the mod saves it there. A mistyped path is refused with an `ERROR` naming what is wrong.

`type` is the NBT type: `byte`, `short`, `int`, `long`, `float`, `double`, `string`, `list`, `compound`, `byteArray`, `intArray` or `longArray`. `value` is a number as the game stores it, without NBT's type letter (a damage of 5 is `5`, a zombie's health `20.0`, a true/false flag saved as a byte `1` or `0`; so `assert nbt ... Damage 5s` compares as text and fails), a string's text without quotes (an empty string has no `value` field), and for a compound, a list or an array its NBT text, cut to `maxNbtOutputLength` with `truncated` always and `valueLength` and `limit` when it was cut. A diamond sword with damage 5 and Sharpness V: `nbt held path=Damage` writes `type=short value=5`, `nbt held path=tag.ench[0].lvl` writes `value=5`.

#### Attribute limits and one attribute (from 1.13.0)

`devtool inspect attributes [target] [attributeName]` reads an attribute's live value: `base`, `value` (the final value, every modifier applied) and the modifiers, now with the limits the game clamps the value to.

- **`min` and `max`** are read through the attribute's own clamp, by asking it what it makes of minus and plus infinity, so a cap another mod raised shows, however it raised it. `generic.armor` reads `min=0.00 max=30.00`; `generic.maxHealth` reads `max=1024.00` and `min=1.401298464324817E-45` (the smallest float above zero), not `0.00`.
- **How a limit is written.** An infinite limit, no limit on that side, is `none`. A limit that is not zero but under 0.005 is written in full in Java's `Double.toString` form (`1.401298464324817E-45`), since two decimals would show it as `0.00`. Any other limit has two decimals, so a limit a mod set to `Double.MAX_VALUE` to lift a cap prints in full as a 309-digit number with `.00`, and the attribute still counts as `ranged=true`.
- **`ranged`** is `true` when either limit is finite: whether the clamp limits the value at all, read from the limits themselves rather than from the attribute's class.
- When an attribute's clamp throws on the probe (a mod's clamp may not expect infinity), its `ATTRIBUTE` record leaves `min`, `max` and `ranged` out, and one `ERROR` per attribute name per launch says so; `base`, `value` and the modifiers are still written.
- **One attribute.** With a name after the target, only that attribute and its modifiers are written. The name is matched as the game matches it, case ignored, and a mod's namespaced name is written as registered, such as `potioncore.magicShielding`. A lone word is always the target, so a name needs a target before it: `devtool inspect attributes @s generic.maxHealth`. A name the target does not have fails the command, naming the target (`Developer has no attribute named generic.nothing.`), with an `ERROR` that carries `target` and `targetUuid`. A third word is a usage error, not ignored.

### Finding a block

From 1.8.0, `devtool find block <block> [<property=value,...>] <x1> <y1> <z1> <x2> <y2> <z2> [limit <n>]` searches a box for a block, such as `devtool find block minecraft:wooden_door facing=north,half=lower ~-20 60 ~-20 ~20 80 ~20`. The state is one word written as in a blockstate; a word without `=` is not a state. Coordinates may be `~`-relative from a player; the console must give absolute ones. Through the inbox the line is `find block ...`.

- **Records.** One `BLOCK_FOUND` per position found, with `block`, `dimension`, `posX/Y/Z` and `blockState`, then one `BLOCK_SEARCH` with `block`, `state` (when given), `dimension`, `from` and `to` (the box as searched, `x,y,z`), `found`, `limit`, `truncated`, `chunksSearched`, `chunksSkipped` (not loaded, so not read), `chunksNotRead` (loaded, left unread once the limit was reached) and `elapsedMillis`.
- **Only loaded chunks are read**, and none is loaded. A box reaching outside the loaded area says so in `chunksSkipped` instead of reading as "nothing found": `found=0` is a verdict only with `chunksSkipped=0`.
- **Bounds.** `limit` is 1 to 1024, default 64; past it the search stops with `truncated=true`. The box covers at most 1024 chunks, as `await chunks` does, or it fails with `devtool.find.tooLarge`. Its height is clamped to 0 to 255; a box entirely outside that fails with a message and no key.
- **Refusals.** An unknown block fails with `devtool.find.unknownBlock`. `devtool.find.badState` is a property the block does not have, a value it cannot take, or a property the world does not store: one worked out from the neighbours when the block is drawn, such as a fence's sides or a wire's connections. Those are refused rather than never matched.
- **A block half that does not store a wanted property is left out.** A door's upper half stores its hinge but not its facing, so `facing=north` finds only lower halves.
- **It runs in one server tick.** Keep boxes small: a large box holds the server for that tick, and `elapsedMillis` says how long.

### Bundles and self-reporting

| Command | Effect |
| --- | --- |
| `devtool run <name> [quiet=true\|false]` | Run a bundle. From 1.9.0 `quiet=` decides whether the run keeps its chat to itself (see Writing a bundle) |
| `devtool await chunks <x1> <z1> <x2> <z2> [timeoutTicks] [populated]` | Inside a bundle: pause it until every chunk touching that block rectangle, in the caller's current dimension, is loaded, or the timeout passes. Coordinates may be `~`-relative. Default timeout 200 ticks, maximum 12000, region capped at 1024 chunks. A timeout fails the command with `devtool.wait.timeout`; a dimension change cancels it with `devtool.wait.cancelled`. Never loads a chunk. Typed outside a bundle it checks once and reports. From 1.8.0, `populated` (the last word) also waits until those chunks, and the chunks one chunk toward -X and -Z of the rectangle, are loaded and decorated (`TerrainPopulated`), since a neighbour's decoration writes into them: then the generator has finished writing into the rectangle. From 1.17.0 a timeout says `cause=beyondViewDistance` and `reach=<chunks>`, in its record and its text, when a missing chunk is farther from every player than the server sends land (one chunk less with `populated`): more time does not help, so move a player nearer or use `land hold`. |
| `devtool await screenshot <label> [timeoutTicks]` | From 1.10.0, inside a bundle: pause it until the client reports the latest picture this bundle asked with `devtool screenshot <label>`. `saved` passes; `failed` fails with `devtool.screenshot.failed`; no report within the timeout (default 200 ticks, maximum 12000) fails with `devtool.wait.timeout`. Refused at once with `devtool.screenshot.noReport` when the picture's client said hello with a version older than 1.10.0 (it never reports), with `devtool.client.waitOutsideBundle` when typed outside a bundle, and when the picture's player has left, the wait ends on its first poll as `AWAIT outcome=cancelled reason=senderLost` (from 1.11.0 `reason=targetLost` when the picture was asked of another player named on `devtool screenshot`) with `devtool.wait.cancelled`, and with a message when this bundle asked no picture under that label. A failed picture's detail carries the client's `reason`. The `AWAIT` record says `condition=screenshot` with `label`, `requestTick`, and once reported `saved`, `file` and `frameClientTick`. From 1.13.0 it also waits for a picture a client step asked with `screenshot=<label>` in this run, such as `devtool client tooltip 0 screenshot=tooltip wait=done` then `devtool await screenshot tooltip`: the latest picture under that label from either source counts. The step's own answer can settle it first: when the client answers `picture=notAsked` or `picture=failed`, the wait fails at once with `devtool.screenshot.failed` and the detail `step-<result>:<reason>` (such as `step-refused:noScreen` for a click asked with no screen open), or `step-<result>` when the answer has no reason. A client step's picture is refused `devtool.screenshot.noReport` at once when its client is older than 1.13.0; the message and the `ERROR` record name the client's version and the one needed (`Developer (client toolkit 1.12.0, reporting a client step's picture needs 1.13.0)`, or `reporting a picture needs 1.10.0` for a `devtool screenshot` picture). With no picture under the label the message says the wait tracks the pictures asked with `devtool screenshot` and with a client step's `screenshot=` |
| `devtool await client <player> [timeoutTicks]` | From 1.11.0, inside a bundle: pause it until that player is online with a toolkit client that has said hello (the server writes `CLIENT_HELLO` then), so a step sent to that client next is not refused only because it is still joining. Passes at once when it already is. Default timeout 200 ticks, maximum 12000; a timeout fails with `devtool.wait.timeout` and the detail `player=<name>`. Typed outside a bundle it is refused with `devtool.client.waitOutsideBundle`. The `AWAIT` record says `condition=client` with `player`, `online` and, once said, `clientVersion`. From 1.13.0 the record and the timeout's detail both say `player`, `online`, `toolkitClient` (the client has the toolkit), `hello`, `clientVersion` (`none` before a hello) and `allowActions` (`true`, `false`, or `unknown` before a hello); it still passes when actions are not allowed, and then says `allowActions=false`. From 1.16.0 it stays pending while a reconnect asked with `client reconnect` is not finished, also while the old connection is still open, and both say `reconnecting` (`true` or `false`; `false` again after `inboxRejoinWindowSeconds`, 120 by default, when the client never came back). A `leave` or `quit` through the client's own request channel is not known to the server before the logout: there, wait for the logout or the next `CLIENT_HELLO` instead |
| `devtool await record <TYPE> [<field>=<value> ...] [timeoutTicks]` | From 1.11.0, inside a bundle: pause it until the server writes a toolkit record of that type (as the log writes it, such as `SCREENSHOT`) whose named fields have exactly those values (`devtool await record SCREENSHOT action=saved label=shot1`). A value is one word: a field whose value has a space cannot be named. Only records written after the step starts count, and only the server's: a record with `side=CLIENT` (single player writes the client's records through the same writer) never matches. Default timeout 200 ticks, maximum 6000; a timeout fails with `devtool.wait.timeout` and the detail `waitedFor=<type and fields>`. Typed outside a bundle it is refused with `devtool.client.waitOutsideBundle`. The `AWAIT` record says `condition=record` with `waitedFor`, and on a pass `matchedType` and `matchedTick` (the record's own `worldTick`, else the server tick it was seen at) |
| `devtool await log server\|client <text> [timeoutTicks]` | From 1.11.0, inside a bundle: pause it until a log line that is not the toolkit's own contains the text: `server` in the server's log, `client` in your client's log (it needs a 1.11.0 client; an older one, or none, is refused at once with `devtool.await.noClientReport`). Only lines written after the step starts count, and never a line carrying `[DevToolkit]` (the toolkit's records, and its replies as a dedicated server logs them or a client logs them as chat), so a wait is never answered by its own reply. The text is plain and case-sensitive, matched as a part of the line's message (no patterns), the rest of the words joined by single spaces, 1 to 256 characters; put it in quotes when its last word is a number, so that word is not read as the timeout (`devtool await log client "Saved screenshot"`). Lines are those the log file takes (info and above), cut to 1000 characters before they are matched. Single player writes both sides into one log, so there `await log server` also sees the client's lines. A picture taken with `hide=`, or at a menu, prints no "Saved screenshot" chat line, and the client logs that line before the server writes its `SCREENSHOT action=saved`: wait for one or the other after a `devtool screenshot`, not for the line after the record. Default timeout 200 ticks, maximum 6000; a timeout fails with `devtool.wait.timeout` and the detail `waitedFor=<text>`; your client leaving cancels a client wait (`reason=senderLost`). Typed outside a bundle it is refused with `devtool.client.waitOutsideBundle`. The `AWAIT` record says `condition=log`, `source` (`server` or `client`), `waitedFor`, `player` for a client wait, and on a pass `matchedLine` (cut to 200 characters) and `matchedTick` (the server tick it was seen at), with `clientTick` for a client line. The client writes its own `AWAIT side=CLIENT condition=log source=client` when its watch matches (`outcome=satisfied`), runs out (`timedOut`) or ends with the connection (`cancelled`) |
| `devtool client await <use\|attack\|binding> [waitTicks]` | From 1.10.0, inside a bundle: pause it until the latest hold of that input started in this bundle ends, judged as `wait=done` is. See [Waiting for the client](#waiting-for-the-client-from-1100) |
| `devtool checkpoint arm <label> [timeoutTicks]` | Show the label to the operator, from 1.9.0 in the toolkit's prompt panel with the line `Type /devtool checkpoint ack` when their client has toolkit 1.9.0 or later, else as a title (labels over 12 characters go on the subtitle line, so they fit), and, inside a bundle, pause until they type `devtool checkpoint ack` or the timeout passes (default 1200 ticks). A timeout fails with `devtool.wait.timeout`. Only one checkpoint may be armed at a time |
| `devtool checkpoint cue <label> [chat|actionbar|title|panel] [sound]` | Show the label prominently, with a sound if asked. Does not pause. Records the cue tick. The default is `panel` for a client with toolkit 1.9.0 or later, else `actionbar`; `panel` asked of an older client is shown as `actionbar`. `CHECKPOINT` says the form used |
| `devtool checkpoint ack` | Record that the operator is ready or has acted, with the latency since they were last asked. Records only; never performs any action. From 1.10.0 it sends no chat reply when everything it answers was armed or cued by a quiet run; the `CHECKPOINT action=ack` record then says `quiet=true` |
| `devtool assert entities count <n> within <r> [type <id>] [name <name>]` | Exact count of entities around the caller. Writes an `ASSERT` record with `expected`, `observed` and `outcome`; a mismatch fails the command with `devtool.assert.failed` |
| `devtool assert entity <uuid> present\|absent [at <x> <y> <z>]` | Whether a loaded entity has that UUID. A dying entity (health at zero, in its death animation) counts as absent, with `dead=true` on the record. Absent is only a verdict when the place it should be is loaded: give `at`, or use a claimed fixture, otherwise the outcome is `unloaded` with `devtool.assert.unloaded` |
| `devtool assert entity <uuid> dimension <d>` and `within <r> of <x> <y> <z>` | Where a loaded entity is |
| `devtool assert entity <selector\|uuid> health <n>` | From 1.10.0: the current health of exactly one loaded living entity, compared at two decimals as `assert player ... health` is (`predicate=entity.health`, `targetUuid`). A dying entity is compared with its current health and `dead=true` on the record; a selector does not match a dying mob, so name one by its UUID. None, several and a non-living entity are refused as `assert attribute` refuses them. A UUID no loaded entity has, where the place a claimed fixture was last seen is not loaded, is `outcome=unloaded` (`devtool.assert.unloaded`). A cow at full health: `health 10` passes; after 3 damage `health 7` passes and `health 10` fails with `devtool.assert.failed` |
| `devtool assert player <name> dimension <d>`, `gamemode <mode>` and `health <n>` | Where a player is, how they play, and from 1.8.0 their current health, compared at two decimals (`predicate=player.health`): after 3.5 damage from 20, `health 16.5` passes |
| `devtool assert player <name> riding <uuid\|none>` | From 1.12.0: the UUID of what the player rides, or `none` on foot, compared without regard to case. A player who is not online is observed `offline`, which fails, `none` included |
| `devtool assert entity <selector\|uuid> passengers <n>` and `passenger <uuid>` | From 1.12.0: how many entities ride exactly one loaded entity, or whether one UUID is among them. With no passengers, `passenger` fails |
| `devtool assert attribute <target> <attribute> value <n>` | An attribute's final value, compared at two decimals. `<target>` is a selector or UUID matching exactly one living entity; `<attribute>` is the registry name, such as `generic.armor` |
| `devtool assert attribute <target> <attribute> modifier <uuid\|name> [amount <n>]` | Whether the attribute has that modifier, and with `amount` its amount. A name may hold spaces: every word up to `amount` is the name. A name that matches several modifiers fails with `devtool.assert.ambiguous` instead of choosing one; vanilla gives all four armour pieces the name `Armor modifier`, so assert those by UUID. A target that matches nothing, several entities, or a non-living entity fails before any comparison and writes no `ASSERT` |
| `devtool assert picture <label> color <#RRGGBB> min <n> [max <n>]` and `assert picture <label> same <otherLabel>` | From 1.14.0, in a bundle: the number of pixels with a colour, or whether two regions are equal, in this run's latest picture under the label. See [Measuring a picture](#measuring-a-picture-from-1140) |
| `devtool assert nbt entity <selector\|uuid\|entityId> <path> <value>`, `assert nbt block <x> <y> <z> <path> <value>`, `assert nbt held <path> <value>` | From 1.10.0: one NBT value, read as `nbt ... path=` reads it ([NBT paths](#nbt-paths-from-1100)), against `<value>`. The path ends at the first space outside quotes; the rest of the line is the value. When the tag is a number and the value reads as one, they are compared at two decimals (`assert nbt entity <uuid> Health 20` passes on a stored `20.0`), otherwise as exact text, case included; `comparedAs` says `number` or `text`. The `ASSERT` record (`predicate=nbt.entity`, `nbt.block` or `nbt.held`) carries the lookup fields, `path`, `found`, `type`, `value`, `expected`, `observed` and `outcome`; a mismatch, and a path that finds nothing (`observed=missing`, with `missingAt`), fail with `devtool.assert.failed`. A block whose chunk is not loaded, and a fixture UUID last seen in a place not loaded, are `outcome=unloaded` (`devtool.assert.unloaded`); an entity that matches nothing or several is refused as `assert entity ... health` refuses it |
| `devtool fixture claim <handle> <selector\|uuid\|entityId>` | Mark exactly one non-player entity as this session's fixture under a handle, by adding the tag `devtool.fx.<session>.<handle>`. A handle is letters, digits, `_` and `-`, no dot; in the tag, every other character of the session name (a `.` or a space included) becomes `_`. Claiming, under a handle the session does not hold yet, an entity that already carries this session's tag for that handle adopts it (`adopted=true`), as after a `session stop`. Refused: a handle the session already holds, even for the same entity (so after a `fixture list` has refilled the handles, a `claim` of the same fixture fails), a handle another entity holds, and an entity that is already this session's fixture under another handle; these refusals name the other side and have no key. Changed in 1.12.0: a claim adopts an entity that carries the tag only when it is the handle's cached entity or nothing is cached. When an entity other than the cached one carries a cached handle's tag, as a copy made from the fixture's NBT does, a claim that meets it (of that entity under any handle, or of that handle) is refused with `reason=copiedTag`, an `ERROR`, and a `FIXTURE outcome=refused` record naming the cached fixture (its handle as `cachedHandle`) and the carrier; before 1.12.0 it could adopt the copy. The refusal's message, and the `ERROR` record's `detail` after `to claim, in order:`, give the steps that let the claim succeed in the state found; follow them in order. A release frees a handle only when one living entity carries its tag (with two or more it is refused as a duplicate), so the steps first take the tag off the extra carriers with `scoreboard players tag <uuid> remove <tag>`. For a claim under another handle, they take the tag off every carrier but the cached fixture, which keeps its handle, then claim again. For a claim under the copied handle, they leave one carrier (the cached fixture when it carries the tag, otherwise one copy), then `fixture release <handle>`, then claim again. When the cached fixture is loaded and carries the tag, that release takes its handle and tag away. When it is not loaded, the release forgets the handle and untags only the loaded carriers: the old fixture keeps the tag on disk, and once it is loaded again the handle is a duplicate. Take the tag off it then, with the same `scoreboard` command. Two cases have no steps. When the handle asked for already belongs to another entity, the claim is refused as a taken handle first, since no step about the copy could make it succeed; the copy is not reported then, only on the next claim. When the claimed entity carries a copy and is dying, the refusal says it is dying: claim a living entity. After a claim, `${fixture.<handle>.uuid}` names the claimed entity |
| `devtool fixture list` | Each fixture of the session as `loaded`, `unloaded`, `absent`, `removing` (dying or being removed), `untagged` (found, but its tag is gone) or `duplicate` (two living entities carry the tag, listed as `carriers`), judged at its last known place; from 1.12.0 `mismatch` when the one living entity carrying the tag is not the cached fixture, with both UUIDs (`uuid` the cached one, `carrierUuid` the other): the handle keeps naming the cached UUID. A fixture that changed dimension keeps its UUID and is not a mismatch. A server never unloads its spawn chunks, so a fixture standing there is always `loaded` |
| `devtool fixture clear <handle\|all>` | Remove fixtures whose entity still carries this session's tag, without a death: no loot, no experience, no death events, riders left in the world. The `FIXTURE outcome=removed` record is written once the removal is confirmed, a tick later, with `confirmedTick`. An entity without the tag is refused (`notOwned`), a duplicate is refused, an unloaded fixture is `notLoaded`, a dying one `alreadyRemoving`; a removal not yet confirmed when the server stops is `unconfirmed reason=serverStopped`. From 1.8.0 a cleared handle (`removed` or `alreadyRemoving`) is free: every fixture action treats it as unknown, and a new `claim` may take it. Its `${fixture.<handle>.uuid}` still names the removed entity until the session ends, or until a new claim of the handle replaces it, so `assert entity ${fixture.<handle>.uuid} absent` works after the clear, at the fixture's kept last place with no `at`. From 1.9.0, `strict` as the last word fails the command with `devtool.fixture.notLoaded` after its `notLoaded` records (the `removed` records still come a tick later) when any fixture was not loaded (its handle kept), so `stopOnFailure` stops the bundle; without it, as before. From 1.12.0 a `mismatch` is refused (`reason=mismatch`) and neither entity is removed |
| `devtool fixture release <handle\|all>` | Take the tag off and forget the handle, leaving the entity in the world. Refused for an entity without the tag (`notOwned`) and for a duplicate; `notLoaded` for an unloaded fixture. From 1.12.0 a `mismatch` is forgotten (`outcome=forgotten`): the handle goes, its tag is taken off every loaded entity that carries it (`untagged` counts them), no entity is removed, and you claim the one you mean afresh. A released handle's placeholder is unbound at once, since its entity is still alive |
| `devtool scenario checkpoint <id> next <bundle> [clean\|fatal]` | Store, inside the world save, that `<bundle>` must be the next bundle run: its name and hash, the session, its operator, and its fixtures with their last places. Until it runs, `devtool run` of any other bundle, or of that bundle with changed text, is refused with `devtool.scenario.mismatch` naming both sides. Bundles the allowed bundle runs inside itself are not checked again |
| `devtool scenario status` | The standing checkpoint, or none, or corrupt |
| `devtool scenario complete <id>` and `abandon <id>` | Clear it, with a record. The resume bundle must not start a session itself; the resume restores the stored one, its operator and its fixtures before the bundle runs |
| `devtool reload` | Re-read bundles and configuration from disk. Writes `RELOAD trigger=command`. The same reload runs at every server start with `trigger=serverStart` |
| `devtool save` | Save player data and every loaded world, on single player and dedicated servers alike. Leaves each world's saving flag as it found it, so a `save-off` typed earlier stays off. Writes `SAVE`. A failure writes an `ERROR` and fails with `devtool.save.failed`. Vanilla `save-all` exists on a dedicated server only and needs level 4; this needs level 2 |
| `devtool screenshot <label> [delayTicks] [player] [hide=chat\|hud\|toasts[,...]] [find=#RRGGBB[,...]] [tolerance=<0-64>] [region=<x>,<y>,<width>,<height> [anchor=<point>]] [camera=<yaw>,<pitch>,<distance>] [burst=<2-100> every=<1-20> [clip=mp4\|gif\|sheet[,...] [slow=<1-20>]]] [land=<x>,<z>[,<x2>,<z2>] [landTicks=<1-1200>]] [refuseInBlock=true]` | Ask a player's client to save a screenshot after the delay. The label is 1 to 48 letters, digits, `_` or `-`; the delay is 0 to 600 ticks, default 0. The target is the named player, else the sender, which in a bundle is its caller and through the inbox is the inbox operator. The client must have the toolkit installed, or the command fails with `devtool.screenshot.noClient` and nothing is sent. From 1.8.0, `hide` (after the other words; from 1.14.0 in any order with the other `key=value` options) leaves the chat lines or the whole HUD out of the picture, and from 1.9.0 the toasts, or a comma list of these; see **Screenshots** below |
| `devtool screenshots <label> <delayTicks> <player>[@<yaw>,<pitch>,<distance>] ... [hide=<set>] [waitTicks=<1-1200>]` | From 1.15.0: ask 1 to 8 different players' clients for a picture in the same tick, each from its own camera or as it sees. One result for all of them; see [Pictures of several players](#pictures-of-several-players-from-1150) |
| `devtool tour <label> <place> ... [player=<name>] [hide=<set>] [landTicks=<0-1200>] [refuseInBlock=true]` and `devtool tour stop [player=<name>]` | From 1.16.0: one picture from each of 1 to 64 places `[<name>@]<x>,<y>,<z>,<yaw>,<pitch>`, and the player back at the first place. See [Pictures from fixed places](#pictures-from-fixed-places-a-tour-from-1160) |
| `devtool walk add <label> <name>@<x>,<y>,<z>,<yaw>,<pitch> <text>`, `devtool walk start <label> [player=<name>] [keys=arrows\|numpad] [limitTicks=<1200-144000>] [wait=done]` and `devtool walk stop [player=<name>]` | From 1.17.0: a person walks to up to 64 places and answers at each with a key. See [A tour that a person answers](#a-tour-that-a-person-answers-from-1170) |
| `devtool client reconnect [awaySeconds] [logout]\|respawn\|close\|quit` | Ask your own client to leave and come back, press Respawn on the death screen, close the open screen, or close the game. See [Client actions](#client-actions) |
| `devtool client select <0-8>\|use\|attack\|hold <use\|attack> <ticks>\|drop [all]\|inventory\|tooltip <0-40> [advanced] [shift] [ctrl] [alt]`, each with `[delay=<ticks>] [screenshot=<label>] [screenshotDelay=<ticks>] [screenshotHide=chat\|hud]` | Ask your own client to hold a hotbar slot, right click once, left click once, keep a mouse button down for a time, drop the held item, open the inventory, or show an item's tooltip. See [Player actions](#player-actions) |
| `devtool inbox open\|close\|status` | Open, close or report the command inbox. See [The command inbox](#the-command-inbox) |
| `devtool bundle list` | Loaded bundles and their command counts |
| `devtool bundle show <name>` | One bundle's commands in order, with delays |
| `devtool bundle check <name>` | From 1.15.0: read a bundle, and the bundles it runs, without running anything, and write what would fail as written. See [Checking a bundle before you run it](#checking-a-bundle-before-you-run-it-from-1150) |
| `devtool bundle run <name> [quiet=true\|false]` | The same as `devtool run` (from 1.9.0) |
| `devtool capabilities` | Version, commands, inspection types, logging categories |
| `devtool environment` | Minecraft and Forge versions, dimension, difficulty, position |
| `devtool mods` | Every loaded mod id and version |

`capabilities` is read from the live command registry and the category enum, never from a written list, so it cannot claim a feature the jar does not have. Use it when you need to know what build is actually running.

**The prompt panel (from 1.9.0).** For a client with toolkit 1.9.0 or later, `checkpoint arm` and `checkpoint cue` are shown in a panel the toolkit draws itself on the right of the screen, away from the chat: 4 pixels in from the right edge, below the potion icons and below every toast shown at that moment (it moves as toasts come and go; with no room below them it stays below the potion icons and a toast covers it while shown), above the subtitles, and above or below a shown scoreboard sidebar (beside it when neither fits). It shows the label and, for an arm, `Type /devtool checkpoint ack`. It stays until the acknowledgement, the arm's wait ending (timeout, cancel), the session stopping or being replaced by a new `session start`, a world change, or the player leaving; an arm's panel also goes after the arm's own `timeoutTicks` (counted while the game is not paused), a cue's has no timeout. A newer prompt to the same player replaces it, and each player's panel is separate. An acknowledgement removes every panel, since it answers the armed checkpoint and the last cue together. It is part of the HUD: F1 and a screenshot with `hide=hud` leave it out; toasts and open screens are drawn over it. A client below 1.9.0 is shown what 1.8.0 showed (a title for arm, the action bar for cue). From 1.10.0, while the client hides its chat history (see [Hiding the chat history](#hiding-the-chat-history-from-1100)), the panel also shows a failure line for 10 seconds, in red under any checkpoint; the checkpoint keeps the top of the panel.

`devtool run` refuses a call that does not come from the server thread. RCON runs its commands on its own thread, so start bundles from chat, the server console or the inbox instead.

**Screenshots.** The server writes `SCREENSHOT action=requested` with the file name it asked for, `screenshots/<label>-<requestTick>.png`, where `requestTick` is the target's world tick when the request was made. The client writes `SCREENSHOT side=CLIENT action=saved` with the file once it is on disk, or `action=failed` with a `reason`. The capture is of the whole window, an open inventory or menu included, so pair it with a `checkpoint cue` that tells the person what to have on screen. At most 8 screenshots wait on a client at once; more fail with `reason=queueFull`, and waiting ones fail with `reason=disconnected` when the player leaves the world. In a dedicated-server setup the file is on the client's computer, not the server's.

**A picture without chat or the HUD (from 1.8.0).** `hide=chat` leaves the chat lines out of the captured frame; `hide=hud` leaves out the whole HUD as F1 does: hotbar, crosshair, hand and chat. Only that one frame is changed, on the target's client: the next frame shows chat again, and the player's own F1 state comes back after it. From 1.16.0 a picture with `land=` is drawn that way from the moment its chunks are there until it is taken, so the wait sees what the picture will show: usually for less than a second, at most for `landTicks`. The same holds for `hide=toasts` and `camera=`. An open screen is not hidden, and with a screen open the game draws the HUD behind it whatever F1 says, so then `hide=hud` leaves out the chat lines, the hand and the block outline, and `hide=chat` the chat lines; close the screen first with `client close` when the picture must show the world alone. Without `hide` the client prints the "Saved screenshot" chat line, as F2 does; with `hide` it prints none, so the line cannot land in the next picture. The server's `SCREENSHOT action=requested` and the client's record carry `hide`, and the client's record also `screen` (the open screen's class) when a screen was open. The server's record of the request has no `screen`, since the server does not know the client's screen. From 1.15.0 the client's record of every picture taken has it, `none` without one, and so has the server's `action=saved` record from a 1.15.0 client, which for a burst gives the first picture's. A client whose hello does not say 1.8.0 or later is refused at once with `devtool.screenshot.noClient`, and nothing is sent, since it would take the picture with what it was asked to leave out. Without `hide` everything is as in 1.7.0. A player action takes the same values as `screenshotHide=chat|hud`, next to its `screenshot=`. **`hide=hud` also hides the first-person hand**, since F1 does: a `hide=hud` picture of your own view shows no held item and no arm, so a still of a held item or a first-person animation comes back empty. Use `hide=chat,toasts` for those.

**Toasts and lists (from 1.9.0).** `hide=toasts` leaves the toasts in the top right corner (a new recipe, an advancement, the tutorial's hints) out of the captured frame: the toolkit takes the shown and waiting toasts out of the game's toast overlay for that frame and puts them back, in the same order, right after the capture, so none is lost or shown twice. The toolkit's own prompt panel (above) is not a toast: `hide=toasts` leaves it, with any failure line it shows, in the picture; only F1 or `hide=hud` leaves it out. `hide` takes a comma list, such as `hide=chat,toasts`, each value at most once; it is written back in the order `chat,hud,toasts`, so `hide=toasts,chat` is recorded as `hide=chat,toasts`. `toasts`, and any list, need the toolkit 1.9.0 on the target's client, since an older one reads only `chat` or `hud`: an older client is refused at once with `devtool.screenshot.noClient`, the message naming its version and the one needed (`Developer (client toolkit 1.8.0, this screenshot needs 1.9.0)`), and nothing is sent; `chat` and `hud` alone still need 1.8.0. When the toast overlay cannot be reached in the running game, the picture is still taken and the client's record adds `hideFailed=toasts`, so look at the picture. `client.dismissTutorial` (see [Configuration](#configuration)) keeps the tutorial's hints away for good.

#### Measuring a picture (from 1.14.0)

Ask a picture for numbers, so you need not look at it. The options go last on `devtool screenshot`, in any order beside `hide`, and need a 1.14.0 client; an older one is refused with `devtool.screenshot.noClient`.

- **`find=#RRGGBB[,...]`** (1 to 8 colours) writes one `PICTURE_COLOR` record per colour in the **client's** log: `count` (pixels), `boxPx` and `boxGui` (the smallest box around them as `left,top,right,bottom`, in pixels and in GUI points; right and bottom are the last matching one), `solid` (every pixel in the box matches), `color`, `tolerance`, `guiScale`. An absent colour has `count=0` and no box. `tolerance=<0-64>`, 0 if not given, is how far red, green and blue may each be off.
- **`region=<x>,<y>,<width>,<height>`** in GUI points, as `client screen` gives them, writes one `PICTURE_REGION` record: `gui`, `px` (the same in pixels), `guiScale`, `average` (the mean colour) and `hash`, equal for two regions exactly when their size and every pixel are equal. With `find`, only the region is searched. A region that is not fully inside the picture has `reason=outsidePicture` instead, and nothing is counted; the picture is kept. `pictureGui` and `picturePx` give the picture's size in GUI points and in pixels. Other reasons are `noImage`, when another mod took over the saving, and an error's name.
- **`anchor=<point>`** counts the region's `x` and `y` from that point of the picture instead of the top left corner, so the same test fits every window size and GUI scale: `top_left`, `top_center`, `top_right`, `center_left`, `center`, `center_right`, `bottom_left`, `bottom_center` or `bottom_right`. Right and down are positive, so left of or above the point is negative: `region=90,-35,40,20 anchor=bottom_center` starts 90 points right of the middle and 35 above the bottom edge. The middle is the size halved and rounded down, as the game places its hotbar. The record then also has `anchor` and `asked` (the numbers you wrote), and `gui` is the place they gave. The region's numbers are always GUI points; `px` says which pixels they were.
- **Compare in a bundle:** `assert picture <label> color <#RRGGBB> min <n> [max <n>]` and `assert picture <label> same <otherLabel>`, after `await screenshot` for each picture. The `ASSERT` record has `expected`, `observed` (the count, or the hash), and `color`, `tolerance`, `boxGui` or `otherLabel`. A picture that this run did not ask, is not reported yet, or has not the measurement fails with `devtool.assert.notMeasured`.
- **The count grows with the GUI scale** (four times as many pixels at scale 2 as at 1), so fix the scale or use a wide `min`. The world behind a HUD moves and is lit; use `hide`, a screen, or a region of plain HUD. A colour drawn half transparent, scaled or smoothed is not the colour in your code: measure once, then write down what is there.

```json
"devtool screenshot bar_full find=#00C800 region=100,200,80,10",
"devtool await screenshot bar_full",
"devtool assert picture bar_full color #00C800 min 300"
```

#### Land in a picture (from 1.16.0)

A client draws only the land the server has sent it, so a picture right after a far teleport shows sky. Every picture's `side=CLIENT` record says what land it had, also without an option:

- `viewDistance` is the client's own setting in chunks, `landExpected` all chunks within it, and `landChunks` those the client has. **Fewer than expected is normal when the server sends less:** compare with `serverViewDistance` on the server's `action=requested` record. A server at 4 sends at most 81 chunks (9 by 9) however far the client could see, and in new land only 49 (7 by 7): a chunk is sent once its neighbours are loaded too.
- `landPending=true`: land in this view still waited to be drawn.

**`land=<x>,<z>[,<x2>,<z2>]`** on `devtool screenshot` takes the picture only when the client has every chunk of that point or rectangle (block coordinates, at most 65 chunks each way), and no land in the picture's view has waited to be drawn for 10 frames in a row and a tenth of a second. `landTicks=<1-1200>`, 200 if not given, is how long it waits after the delay. A burst waits before its first picture. When the land does not come, **no file is made**: the client writes `action=failed reason=landMissing` with `missingChunks`, `firstMissingChunk` (chunk coordinates), `viewDistance`, `landPending`, `framesDrawn` (the frames counted once its chunks were there and no other picture was due) and `quietFramesMost` (the most of them in a row without waiting land), and `await screenshot` fails with `devtool.screenshot.failed`. Give that wait more ticks than the delay and `landTicks` together.

**A camera inside a block (from 1.17.0).** A picture from inside stone shows nothing of what you built, and looks like a broken render. Every client picture in a world therefore says `eyesInBlock` (the id of the block with the camera's point in it, or `none`) and `viewCovered=true` when the game drew that block over the whole view. A spectator's view is never covered, so read `eyesInBlock` too. **`refuseInBlock=true`** on `devtool screenshot` and `devtool tour` makes no file when a solid block hides the view, covered or not: the record says `action=failed reason=inBlock`, and `await screenshot` fails with `devtool.screenshot.inBlock`. Water, glass, leaves and barriers hide nothing, so such a picture is saved. In a tour the place counts as `failed` with `reason=inBlock`, the tour goes on and ends with `devtool.tour.incomplete`. Both need a 1.17.0 client.

```json
"tp Alex 3000 70 3000",
"devtool screenshot castle 0 Alex hide=hud land=2960,2960,3040,3040",
"devtool await screenshot castle 400"
```

- Ask only for land within the server's view distance of the player, and in new land one chunk less: more never comes, and the picture fails.
- It needs a 1.16.0 client; an older one is refused with `devtool.screenshot.noClient`.
- **A render mod that does not tell the game what still waits to be drawn** makes the second half of the check, and `landPending`, useless. They then say only what the client received. Without such a mod, a chunk that takes longer than a tenth of a second to build can still be missed. Look at one picture before you trust many.
- **`landMissing` with `missingChunks=0`:** all chunks were there, and the drawing never came to rest. Few `framesDrawn` mean a slow game, land that came late, or another picture that was taken first: give more `landTicks`. Many mean that something in view changes all the time.
- Ask one picture with `land=` at a time: a second one waits behind the first, and its time runs too.

#### Pictures from fixed places: a tour (from 1.16.0)

`devtool tour <label> <place> ... [player=<name>] [hide=<set>] [landTicks=<0-1200>] [refuseInBlock=true]` takes one picture from each of 1 to 64 places, in order, and brings the player back.

- **A place is `[<name>@]<x>,<y>,<z>,<yaw>,<pitch>`**, without spaces: where the feet go, as in `tp` (a whole number of `x` or `z` is the middle of its block; no `~`), and where the player looks. All places are in the player's dimension. The picture's label is `<label>-<name>`, or `<label>-<number>` counted from 1.
- **At each place** the player is held, the picture settles for 10 ticks, and then waits for the land around as `land=` does, at most `landTicks` (200 if not given; 0 waits for nothing). The land around is what the server sends in every case: one chunk less in each direction than its view distance. **A picture whose land did not come is not taken**, and the tour goes on. What lies farther away than the server sends is never in the picture: go nearer, or raise the server's `view-distance`.
- **The player comes back** to the first place, view and flying state without fall damage, also after a failure, a stop, the end of the run or the session, a leave, or the stop of the server. `returned=false` says that they are not: they died, or a mod kept them in another dimension or on a mount. **After a crash or a killed game nothing can bring them back**: they can be saved at the place they were at, and a survival player saved in the air falls at the next join. The next bundle should `tp` them first.
- **The player is really there.** Mobs, traps, portals and gravel at a place act on them, and a survival player can be hurt. Everybody flies during a tour, so the view is about a tenth wider than that of somebody who stands.
- Refused before anything moves: `devtool.hold.dead`, `devtool.hold.riding`, `devtool.hold.active` (held already), `devtool.tour.active` (on another tour), `devtool.tour.playerRequired` (the console names nobody), and `devtool.screenshot.noClient` (it needs a 1.16.0 client). During a tour `devtool hold`, `hold release`, `ride mount`, `client look` and `client face` of its player are refused with `devtool.tour.active`.
- `devtool tour stop [player=<name>]` ends it early.

In a bundle and as a request in the inbox the tour is waited for. When it is over it writes one `PICTURE_TOUR` record (`asked`, `saved`, `failed`, `landMissing`, `notReached`, `returned`, `endedBy`) and one `PICTURE_TOUR_STOP` for each place with its `outcome`. Anything but all saved and back fails with `devtool.tour.incomplete`, whose detail names the places. The pictures are ordinary ones: each has its `SCREENSHOT` records, with the land fields on the client's.

```json
"devtool tour castle gate@100,70,60,0,10 100,90,100,180,45 yard@120,75,120,135,20 player=Alex hide=hud"
```

- `endedBy` is `done`, `stop`, `runEnded`, `sessionStopped`, `serverStopping`, `left`, `error`, or why the player was no longer held there: `died`, `dimensionChanged`, `riding`, `moved`.
- After a stop, the picture on its way counts as `failed`. Its file can still appear, and may show the first place: use only files that a `PICTURE_TOUR_STOP` names.

#### A tour that a person answers (from 1.17.0)

When only a person can judge how something looks, let them walk there and answer in the game. They need not read coordinates, change windows, or type.

```
"devtool walk add ribs north@100,80,40,180,10 Does this look like ribs?",
"devtool walk add ribs gate@140,72,60,90,0 Is the gate too small?",
"devtool walk start ribs player=Alex wait=done"
```

1. **`walk add`** once for each place: a name, the place as fixed numbers (x, y, z, yaw, pitch; never `~`), and what you ask, in at most 200 characters. Adding a name again gives the place its new numbers and text. The places wait for `walk start`, which takes them; a session's stop forgets them.
2. **`walk start`** shows the number of places in the panel at the right of the screen. Nobody is moved before the person presses the start key, the right arrow.
3. **At each place** they stand there, look the given way, and are free: they can walk, fly and look around, also in survival. The panel shows the question and the keys: up arrow is good, down arrow is looks wrong, right goes on, left goes back, End stops the tour. After **looks wrong**, which saves a picture without the HUD, they can type a note, and Enter goes on. Escape in the note's line leaves the note out and goes back to the place; the answer stays.
4. **After the last place** they say that it is over, and are brought back to where they were before the start, with their view, dimension and flight.

- **Read the answers as they come.** Each one writes a `WALK_ANSWER` with `answer=good` or `wrong`, `note`, `file`, and the person's exact place and view at that moment, which may be far from the place you gave. A note comes in a second `WALK_ANSWER` of the same place; the last one of a place counts. At the end one `WALK_PLACE` for each place gives its last answer, or `notAnswered`, and one `WALK action=ended` the numbers and `endedBy`.
- **`wait=done`** works in a bundle and in an inbox request, and is met when the person ended the tour, after the last place (`endedBy=done`) or before (`player`). `wrong` answers do not fail it. Any other end fails it with `devtool.walk.incomplete`: `stop`, `limit` (after `limitTicks`, 72,000 if not given, which is one hour), `left`, `died`, `sessionStopped`, `serverStopping`, or `error` when the person could not be moved to a place. Without `wait=done` the step ends at once and you read the records.
- **An answer is the person's.** Never press these keys for them with `client key`, and never count `notAnswered` as good.
- **The keys** are the arrows, or the number pad (8 good, 2 wrong, 6 on, 4 back, 5 stop) when another key binding has one of the arrows or End; `keys=` names the set yourself. With both sets in use it takes the arrows and says `keysTaken=true` in `WALK action=started`: such a key then does both things. Keys do not count while a screen or the chat is open.
- **Keep the person safe yourself**: the toolkit does not. Use creative or peaceful, since a death ends the tour.
- Refused before anything is shown: `devtool.walk.noPlaces`, `devtool.walk.active` or `devtool.tour.active` (on a tour already), `devtool.hold.active`, `devtool.hold.dead`, `devtool.hold.riding`, `devtool.walk.playerRequired` (the console names nobody), `devtool.client.noClient` (it needs a 1.17.0 client), and `devtool.walk.full` for a 65th place. During it, `devtool hold` and `devtool tour` for that person fail with `devtool.walk.active`.

#### Recording an animation: a burst, another side and a clip (from 1.14.0)

These options of `devtool screenshot` work together, with `hide` and with the measuring options. They need a 1.14.0 client.

- **`burst=<2-100> every=<1-20>`** takes that many pictures, each the given number of client ticks after the one before. The files are `<label>_01-<requestTick>.png` and on. Each `SCREENSHOT` record adds `frame`, `dueTick`, `clientTick`, `partialTick` and `lateTicks`. At the end comes `SCREENSHOT action=burstEnded` with `asked`, `saved`, `failed`, `maxLateTicks`, and `reason` when the player left the world. A game that draws fewer than 20 frames a second cannot keep up with `every=1`; `lateTicks` shows it. The distance is counted in the client's own ticks; `clientTick` and `dueTick` are the world's clock, which the server corrects, so they can jump by one or two. While single player is paused, a burst waits.
- **`camera=<yaw>,<pitch>,<distance>`** draws the pictured frame from a camera around the player's eyes: `yaw` -180 to 180 from where the player looks (0 is behind the player, 90 at their left, -90 at their right, 180 in front), `pitch` -90 to 90 (90 looks straight down), `distance` 1 to 16 blocks. The player, their angles and their own view stay as they are, and the server learns nothing of it. It works for one picture too. The record adds `camera` and `cameraInBlock` (`true` when the camera stood in a solid block: choose another side or a shorter distance). Refused `sleeping` for a sleeping player, `viewIsNotYourOwn` while the player looks through another entity's eyes, and `worldNotDrawn`.
- **`clip=mp4|gif|sheet[,...]`** joins the burst into `<label>-<requestTick>.mp4`, `.gif` and `-sheet.png`. The single pictures stay. **`slow=<1-20>`** shows each picture that many times longer. Each file gives one `CLIP` record: `action=saved` with `format` `file` `frames` `missing` `seconds` `width` `height` `bytes` and for an MP4 from 1.17.0 `compressed=true`, or `action=failed` with `format` and `reason` (`noPictures`, `burstStopped`, or an error's name).
- **`await screenshot <label>`** waits for the whole burst and its clips, and fails when a picture or a clip is missing; the server's `reason` says what, such as `missing:3/14 clip:mp4`. The default wait is 200 ticks: give a timeout of at least `burst` times `every` plus 200, 10 more for each picture at 1920 by 1080, where writing the files takes longer, and 4 more for each picture with `clip=mp4`. Files not yet written when the game closes are lost, so wait before `client quit`.

```json
"devtool client attack",
"devtool screenshot swing burst=14 every=1 camera=90,0,4 hide=hud clip=mp4,gif,sheet slow=10",
"devtool await screenshot swing 400"
```

**Which file to look at.** If you read pictures and not video, open the `sheet`: up to 25 pictures on one image, each with its number and client tick above it; more pictures give `-sheet2.png` and on. An AI service that takes video looks at only some frames a second, so a short animation needs `slow`: with `every=1 slow=20` each picture stays for one second. The GIF is at most 640 pixels wide and has 256 colours a picture.

**Size.** From 1.17.0 the MP4 is compressed: about 0.05 to 0.15 MB a picture at 960 by 540, more the busier it is, so 60 pictures stay below 10 MB. Its colours and fine edges are slightly changed; judge a single pixel on the single pictures, which stay exact. It has no sound. Every picture stands alone, so a viewer can start anywhere. One above 1920 by 1080 is scaled down. (Before 1.17.0 it was not compressed and about ten times larger.) Pictures wait for the disk in at most 256 MiB of memory, 4 bytes a pixel: about 160 pictures at 854 by 480, 32 at 1920 by 1080. One that does not fit is not taken: `action=failed reason=memoryLimit` with its `frame`. A larger `every` gives the disk time.

**Limits.**

- One burst at a time on a client, until its last file is written; a second is refused `burstRunning`.
- With the measuring options every picture is measured, and its records have `frame`. `assert picture` then compares the last picture, and only when every picture and every clip was saved; otherwise it fails `devtool.assert.notMeasured`.
- A burst `swing` writes `swing_01`, `swing_02` and on. Do not ask for a single picture with such a label in the same tick: it would be the same file.
- Other mods' screenshot handlers do not see the pictures of a burst.
- From another side, particles and flat sprites still face the player's own view, land that the player's own place hides can be missing, and shader mods are not tested. A `camera` recording shows the side camera in the frames that were pictured.

#### Pictures of several players (from 1.15.0)

`devtool screenshots <label> <delayTicks> <player>[@<yaw>,<pitch>,<distance>] ... [hide=<set>] [waitTicks=<1-1200>]` asks 1 to 8 different players' clients for a picture in the same tick.

- Each player may have its own camera, as `camera=` on `devtool screenshot`. Without one the picture is what that player sees. `hide=` is for all of them.
- Each picture is an ordinary one with the label `<label>-<player>`, so `assert picture duel-Alex ...` works on it. `<label>` has at most 31 characters.
- **All or none.** Every player is checked first. When one is not online, has no toolkit, or has one too old (1.10.0 is needed, and 1.14.0 for a camera), nothing is asked and the command fails with `devtool.screenshots.refused`. Its message and the `ERROR` record's `detail` name every such player and why; an inbox answer has the key only.
- In a bundle, and as the request `screenshots ...` in the inbox, it waits until each picture is saved or failed, its player has left, or `waitTicks` (default 200) after the delay are over. Then it writes one `SCREENSHOT_GROUP` record and one `SCREENSHOT_GROUP_PLAYER` a player, with `outcome` `saved`, `failed`, `left` or `late` (no answer in time, or the run was stopped first). Anything but all saved fails with `devtool.screenshots.incomplete`, whose detail names the players (`label=duel Bob=left`). Typed by a person, it only asks: there is nothing to pause, and no group record.
- **Equal ticks are not the same animation frame.** `tickSpread=0` says that the clients drew their pictures in the same tick of the world's clock, as each has it. Each client draws several frames in a tick, and its copy of the clock can be a little off.

```json
"devtool screenshots duel 10 Alex@90,0,4 Bob hide=hud",
"devtool assert picture duel-Alex color #FF0000 min 50"
```

**The client reports the picture (from 1.10.0).** A client with toolkit 1.10.0 or later tells a 1.10.0 server how a picture asked with `devtool screenshot` went, after its own record, and the server writes `SCREENSHOT side=SERVER action=saved` (or `action=failed`) with `player`, `label`, `requestTick`, `file`, `frameClientTick` (the client world's tick of the captured frame, `-1` without a world) and, for a failure, the client's `reason` (`queueFull`, `noFile`, an exception name). A bundle waits for it with `devtool await screenshot <label>` instead of a guessed delay. From 1.13.0 a 1.13.0 client also reports to a 1.13.0 server the picture after a client step (`screenshot=`) and a hover's own picture taken in a world, so the server writes `SCREENSHOT side=SERVER` for those too and `await screenshot` can wait for them. Pictures at a menu are not reported. An older client reports nothing, and an older server is sent nothing.

**Known limit of `hide=chat`.** With Gnetum 1.4.3 installed (a HUD mod that, in its own words, distributes HUD updates over multiple frames), the chat stays in a `hide=chat` picture, and the record still says `hide=chat`; the same modpack without Gnetum leaves the chat out. Other mods that cache the HUD may do the same; none was tested. Look at the picture before you trust it, and with such a mod use `hide=hud`, which left out the whole HUD with Gnetum installed too.

**A hover in another mod's screen.** From 1.11.0, `client hover <x> <y> screenshot=<label>` holds the game's pointer over a point of the open screen, any mod's included, and takes the picture at the hover's last tick; `item=` also checks the tooltip's item. See [The game's pointer, hover, and queued screen clicks](#the-games-pointer-hover-and-queued-screen-clicks-from-1110) and worked example O. Up to 1.10.0 the toolkit could not point the mouse. With a client older than 1.11.0 that still holds: use the [tooltip view](#player-actions) with its `screenshot=` for your own inventory, and for another mod's screen ask the person to hold the mouse over the item and press F2, then read the newest picture in the client's `screenshots/` folder.

### Client actions

Four steps a person used to do by hand, so a test can run them from a bundle or the inbox:

| Command | What the client does |
| --- | --- |
| `devtool client reconnect [awaySeconds] [logout]` | Leaves the world, waits `awaySeconds` (0 to 60, default 0) at the menu, and comes back to the same place: the same server entry on a dedicated server, the same save in single player, saved in full before it stopped. With `logout` (from 1.7.0), a single-player leave logs the player out as Save and Quit does; see [A reconnect and the logout](#a-reconnect-and-the-logout) |
| `devtool client respawn` | Presses Respawn on the death screen, once its buttons are enabled (20 ticks). Waits up to 100 ticks for a death screen still opening. In a bundle add `wait=done` before a step that needs the living player: without it the step passes while the game still brings them back. The `screen` in its answer is the one whose button was pressed, `GuiGameOver`, not the one open afterwards |
| `devtool client close` | Closes the open screen the way Escape does, telling the server when it is a container. A tick later it records what is showing |
| `devtool client quit` | Closes the game. Reports `left` first, then leaves as a reconnect does and closes the game instead of coming back. In single player the world is saved as the game stops; on a dedicated server the client disconnects cleanly first |

**The target is the sender**: the player typing it, the caller of a bundle, the inbox operator through the inbox. The console, a command block and `/execute` are refused. From 1.11.0, `devtool client for <player> <step>` sends the step to that online player's client instead; see [Another player's client](#another-players-client-from-1110). `/execute` never sends a step to the client of the entity it runs as.

**It is off unless the client allows it.** The client needs the toolkit, 1.4.0 or later, and `client.allowActions=true` in its own `devtool.cfg`. At every login a 1.4.0 server says hello to such a client, and the client answers whether it allows actions. So the server refuses at once, with a key a bundle can tolerate: `devtool.client.noClient` when the client has no toolkit or one older than 1.4.0, `devtool.client.notAllowed` when it has not allowed actions (or its answer has not arrived). Neither side is ever sent a message it cannot read: a client older than 1.4.0 gets no hello, and a server older than 1.4.0 sends none, so a 1.4.0 client there never answers. `quit` needs a client that said hello with 1.5.0 or later: a 1.4.0 client that allows actions is refused `quit` with `devtool.client.noClient`, since it would drop a step it does not know and never answer. A 1.4.0 client that has not allowed actions gets `devtool.client.notAllowed` instead, because the version is checked only for a client that allows actions.

**The server refuses** with a key: a respawn asked of a living player (`devtool.client.notDead`), and any step while the sender's client is on a reconnect, about to leave or back but not yet reported (`devtool.client.busy`; it ends once the reconnect reports, 10 seconds after the player is back without a report, or after `inbox.rejoinWindowSeconds`). From 1.11.0 also a second `respawn` or `close` for the same player while one of its kind still waits for its answer (`devtool.client.busy`, until the answer comes or for at most 10 seconds): the two answers carry no token and could not be told apart. The refusal of a sender that is not a player (the console, a command block, `/execute`) has no key, so a bundle cannot tolerate it.

**The client refuses** what only it can know, with a reason in its record and in its report to the server; the command itself has already succeeded. Any step: `notAllowed` when its own setting changed since it said hello, `busy` for a close or respawn while a reconnect is under way.

- `close`: `noWorld`, `noScreen`, `deathScreenUseRespawn` (use `respawn`), `credits`, `bedScreen`, `loadingScreen`, `busy` (a close still pending); after closing, `failed reason=stillOpen` when another mod kept or reopened the same screen.
- `respawn`: `noWorld`, `credits`, `hardcore` (the button means Spectate World there), and, after waiting, `notDeadYet`, `noDeathScreen` or `timeout`; `busy` for a second respawn.
- `reconnect`: `noWorld`, `realms`, `openToLan` (stopping a world open to LAN would throw every other player out), `noServerData`; `busy` while a close or respawn is still pending.
- `quit`: `noWorld`; `busy` while a reconnect, a close or a respawn is still pending. A world open to LAN is not refused: the game closes, and every other player is thrown out with it.

**Records.** The server writes `CLIENT_ACTION action=requested` with `player`, `step`, `requestTick` and for a reconnect `awaySeconds`, before sending. The client writes `CLIENT_ACTION side=CLIENT` with `step`, `result` (`done`, `refused`, `failed`, and `left` for a reconnect or a quit leaving), `reason`, `screen` (the screen's class) and `showing` (what is open a tick after a close), and sends the same as a report; the server writes it as `CLIENT_ACTION action=reported`. A report nobody asked for is dropped without a record. From 1.10.0 the server's `action=requested` and `action=reported` also carry `playerUuid` and `connection`, the number the server gave that client's connection at its hello (left out before the first hello), so two clients, or one client before and after a rejoin, are told apart. A logout forgets the respawn, close or quit that player's client had not answered, so an answer can never be taken from an earlier connection; a reconnect's request is kept across the logout it causes.

**Put `client reconnect` and `client quit` last in a bundle.** The client leaves about a second after the request, and the bundle's later steps are lost with it: on a dedicated server they end with `senderLost`, in single player the run is discarded when the integrated server stops. Do the work after the return in a second bundle or request.

**Closing a game whose player has no operator rights.** After a `deop`, `client quit` as a request in the player's own inbox fails with `caller lacks permission`. Two ways need no rights: write `quit` into the client's own request channel (`config/devtool/client-inbox/` under that client's directory, with `client.requestChannel=true`; see [the client request channel](#the-client-request-channel)), or have the server ask, as `client for <player> quit` in the [server inbox](#the-server-inbox-from-1120). Do one of them before you stop the server, or stop the server first and use `quit` at the title screen.

**A reconnect, step by step.** The client writes `result=left` and reports it, waits at least 5 ticks and one second, so the run that asked for it is answered first, stops reading the connection and lets what it already received be handled, then leaves. In single player it stops the integrated server and waits at the title screen; on a dedicated server it disconnects as the pause menu does. At any menu, after at least 20 ticks and the away time, it rejoins. Back in the same world, the server says hello again and the client writes and reports `result=done` with `awayMs`. If the connection fails, a different world is joined, the save is gone, or it is not back within 60 seconds after the away time (4 minutes more while a single-player world is still loading), the client writes `result=failed` with `connectFailed`, `joinedElsewhere`, `saveNotFound`, `loadAborted`, `notAtMenu` or `timeout`, and `folder` in single player; that one cannot reach the server.

**What reconnect does not do.** It does not take you to another server or world, and it does nothing at the title screen: once the client is at the menu, no server can reach it. At the menu, the [client request channel](#the-client-request-channel) is the way in.

**A quit, step by step.** The client writes `result=left` and reports it, waits as a reconnect does, so the run or request that asked is answered first, and stops reading the connection. On a dedicated server it then disconnects as the pause menu does; then it closes the game. In single player the integrated server stops with the game and saves the world. There is no `done`: `left` is the client's last record, and the game process ends. The inbox closes, with `operatorLeft` on a dedicated server, or `serverStopped` or `operatorLeft` in single player, and `status.json` is deleted. **A quit is not a reconnect**: the inbox is not suspended, and nothing starts the game again. Starting it again is the owner's.


### A reconnect and the logout

**In single player a reconnect does not log the player out unless asked.** Its leave stops the integrated server without the quitting packet the pause menu sends first, because sending that packet from the toolkit once let the server stop before the client's shutdown and hang. So by default the server never writes `left the game` and `PlayerLoggedOutEvent` does not fire: a test of what a mod does at logout passes for the wrong reason. Add `logout` (`client reconnect 3 logout`, client and server 1.7.0 or later) to leave as Save and Quit does, quitting packet first, so the player is logged out before the world stops. On a dedicated server every reconnect logs the player out, with or without the word. A client older than 1.7.0 is refused `logout` with `devtool.client.noClient`, since it would leave without the logout; without the word it reconnects as before.

The reconnect's records say which happened: `logout=true` or `logout=false` on the server's `action=requested`, on the client's `left` and `done`, and in their reports.

**From 1.9.0 the single-player logout leave pauses the game first.** A logout sent while the integrated server was in the middle of a tick could let the server stop itself before the client's own shutdown had run, and the client then waited forever. So, after the usual wait and drain, the client opens its own screen ("Leaving..."), which pauses single player as the pause menu does, has the integrated server run two marker tasks, the second queued only after the first has run, and then, in one client tick, does what the pause menu's Save and Quit does: the quitting packet, the world unloaded, the title screen. The server logs the player out as for a person's Save and Quit, and the reconnect goes on to its rejoin. The client's `done`, its report, and the server's `action=returned` add `leave=paused` and `leaveWaitMs` (milliseconds from the pause screen opening to the leave). When the pause is not proven within 10 seconds (a pause or a proof that first arrives later counts as not proven), the pause screen closes, the player stays in the world, and the reconnect ends `result=failed reason=leaveTimeout`; when another screen takes the pause screen's place (another mod's screen, or Escape) or the player leaves first, it ends `result=failed reason=leaveInterrupted` before anything is sent. The client writes the failure (`side=CLIENT`, with `logout=true`, `leaveWaitMs`, and `leave=paused` when the game was paused by then or `leave=notPaused` when it never read as paused). While the player is still in the world it also reports it, so the server's `action=reported` has it, `devtool.client.busy` ends, and the inbox stops holding requests for that reconnect. When the player left first, there is no connection to report on: only the client's own record has `leaveInterrupted`, and the server sees an ordinary logout (`left the game`) after the client's `left`. The reconnect is not resumed, so the server's `devtool.client.busy` and the inbox's suspension last until 10 seconds after the person comes back by hand (the inbox then closes with `returnedOtherRoute`) or `inbox.rejoinWindowSeconds` passes (`rejoinTimeout`). Without `logout`, and on a dedicated server, the leave is as before.

**What the logout brings with it in single player.** The server handles the host's leave as any logout: the inbox writes `INBOX action=suspended reason=reconnect` at the logout (not at the server's stop), and a bound session operator is unbound (`OPERATOR action=unbound reason=disconnect`), as on a dedicated server. A bundle that uses operator placeholders after the return binds the operator again first.

**One record when the client is back.** When the reconnect's client returns with its token, the server writes `CLIENT_ACTION action=returned` with `player`, `uuid`, `requestId` (the inbox request that asked for the reconnect, when one did), `awayMs` (the client's own measure, from its leave to its return; for a client older than 1.7.0, which does not report it, the server's, from the request to the return), `logout`, `remote` (the connection's address) and `connection` (a number counted from 1 since the process that runs the server started, the game itself in single player, new at every connection), before the inbox writes `action=resumed`. A test that waits for the return reads this one record. A client that comes back with another token writes none.

### The join name's case

In single player the game keeps the host's player data in two places: in the world's `level.dat`, read only when the joining name equals the world owner's name exactly, with case, and in `playerdata/<uuid>.dat`, read otherwise. With a real account, the first join of a launch can carry the account's own spelling (`Mahghuuuls`) and later joins the launch name (`mahghuuuls`), so a reconnect in the same launch reads the other copy, and the player comes back with older data. The toolkit cannot change which copy the game reads. It writes `WARNING reason=hostNameCase player=<joining name> owner=<owner>` at such a join. Launch with the account's exact case to avoid it. The development client's name, `Developer`, never differs.

### Player actions

From 1.7.0 the toolkit can also take a few small player actions on your own client, so a test whose action is a click can run with no person:

| Command | What the client does |
| --- | --- |
| `devtool client select <0-8>` | Makes that hotbar slot the held one, as its number key does |
| `devtool client use` | One right click with the held item, on what the crosshair is on: a block, an entity, or the air |
| `devtool client attack` | One left click on what the crosshair is on |
| `devtool client hold use\|attack <ticks>` | Keeps the right or left mouse button's input down for 1 to 1200 ticks, then releases it: draws a bow, eats, breaks a block |
| `devtool client drop [all]` | Drops one of the held item, or with `all` the whole held stack, as the drop key does |
| `devtool client inventory` | Opens your own inventory, as the inventory key does: the creative inventory in creative, a ridden horse's inventory when riding one |
| `devtool client tooltip <0-40> [advanced] [shift] [ctrl] [alt]` | Shows your inventory with the tooltip of the item in that slot, as the game draws it when the mouse is over it, writes the tooltip's lines into the record, and closes the view after `showTicks=<ticks>` (1 to 1200, default 20). Slots: 0 to 8 hotbar, 9 to 35 main inventory, 36 to 39 armour (36 feet to 39 head), 40 off hand |

**A click goes through the game's key bindings.** The toolkit counts one press of the key bound to use or attack, and the game turns that into its own click on its next tick, through the same code a mouse click reaches. So the game's and Forge's events of the click itself fire as for a person (the interact and attack events, the item use), and what the click does is the game's decision. What does not fire: the raw mouse input events (Forge's `MouseEvent` and `InputEvent.MouseInputEvent`), since no mouse button is pressed, and the key is not held down: one `attack` on a block breaks it in creative, and in survival breaks only a block that breaks at once, as one quick click does; it does not keep breaking the way a held button does. A key bound with a modifier (Ctrl, Shift or Alt) is not pressed, though the record still says `done`; keep the use and attack keys on plain mouse buttons. `result=done` means the toolkit made the input. What the game then did is read from the game's own records and the toolkit's inspections, such as `devtool inspect block` for a placed block or the target's health after an attack.

**`client use` on the default route is a press the game turns into its own click, with no raw mouse event.** It counts one press of the use binding, so the game's own right-click code calls the interaction directly at its next tick, but no raw mouse event (`MouseEvent`, `InputEvent.MouseInputEvent`) is posted. A mod that acts only on those events does not hear it: RLCombat's off-hand attack needs `route=queue` (see [the click routes](#key-bindings-by-name-from-190)).

**A delay and a screenshot with any action.** Add `delay=<ticks>` (0 to 1200) and the client waits that many ticks before it acts; one action waits at a time, and any newer action takes its place (the waiting one is refused `nextAction`); a waiting action never acts in another world: when the player leaves, it is refused `noWorld` (only the client's record has it then). Add `screenshot=<label>` and the same client takes a screenshot after the action, `screenshotDelay=<ticks>` (0 to 200, default 0) ticks after it, by the rules of `devtool screenshot`: the label is 1 to 48 letters, digits, `_` or `-`, the file is `screenshots/<label>-<requestTick>.png`, and the client writes its `SCREENSHOT side=CLIENT action=saved` record (the server writes no `SCREENSHOT action=requested` for it). The action's records name the label (`screenshot`) and the delay (`delay`). From 1.8.0 add `screenshotHide=chat|hud` to leave the chat lines or the HUD out of that picture, as `hide` does for `devtool screenshot`, and from 1.9.0 `toasts` or a comma list (`screenshotHide=chat,toasts`), which a client older than 1.9.0 is refused at once; it needs `screenshot=` (alone it is `badArguments` through the inbox and a usage error typed), it is named on the server's `action=requested` as `screenshotHide` and on the client's `SCREENSHOT` record as `hide`, and a client whose hello says it is older than 1.8.0 is refused the action at once with `devtool.client.noClient`. A refused action takes no screenshot. For `inventory`, the screenshot shows the inventory; for a `hold`, it counts from the input going down; for a `tooltip`, `screenshotDelay` is at most `showTicks` minus 2, so the picture is taken while the view shows (more is `badArguments`). With `screenshotDelay`, `wait=done` can answer before the picture is taken: it waits for the action. Use `await screenshot <label>` to wait for the picture. The client's records carry no world tick: read the time from the server's `action=reported` `worldTick` against `requestTick`. Example: `client use screenshot=after_use`, `client attack delay=40`, `client hold use 20 screenshot=bow screenshotDelay=10`.

**The tooltip view.** `tooltip` opens a view of your own inventory, drawn as the game draws it, without the recipe book button and the potion effects beside it (also in creative, where the game's own inventory key opens the creative tabs instead), and draws the game's tooltip of the chosen slot as if the mouse were over it: the hover highlight, the tooltip, and the lines and drawing that other mods add through Forge's tooltip events. The real mouse does not move. Nothing moves in this view through the game's own handling: clicks, drags, number keys and the drop key do nothing; another mod's own handlers on container screens are not blocked. Escape or the inventory key closes it early. Its one record is written when it closes: `slot`, `advanced`, `keys`, `showTicks`, `item`, `count`, `lines` (how many lines the tooltip has), `line1`, `line2` and on (formatting codes removed, at most 256 characters each), and `closed`: `done` (after `showTicks`), `person` (closed with nothing else showing: Escape, the inventory key, `client close`), `replaced` (another screen took its place), `died` or `left`. The client's own record has up to 200 lines; the report to the server, and so the server's `action=reported`, has the first 20 with `lines` still counting all, so that it fits one network message. In single player both records are in the same `latest.log`. With a dedicated server, read the client's own log for a longer tooltip (a development client and server started from one `run` folder share and roll one `latest.log`, so take the server's records from its console capture there). With `advanced` the tooltip is the advanced (F3+H) form. Add `screenshot=<label>` to save the drawn tooltip (`screenshotDelay` at most `showTicks` minus 2). Add `shift`, `ctrl` or `alt`, in any order, for the lines a mod shows only while those keys are held: the toolkit marks them held in the keyboard library's own key state, which the game and mods read, only while it builds and draws the tooltip, and restores it at once; no key is pressed anywhere else. The record names them (`keys`), and `keysSeen` says which of them the game read as held while it built the lines, through the same keyboard check mods use; with `keys` but an empty `keysSeen`, the trick did not take effect. The keys are written through the same raw key state as `raw=true` (below), which the toolkit finds on the development client's LWJGL 2 and on Cleanroom's LWJGL 3 bridge; only where it finds neither, or a key written does not read back, the action is refused `modifierUnavailable` (Cleanroom is not refused as such: earlier notes said it was. With 1.13.0, `tooltip 0 shift` and `tooltip container 36 shift` wrote `keys=shift keysSeen=shift` on the Forge development client and on Cleanroom 0.7.20-alpha, in single player and on Cleanroom's dedicated server. The checks used no item with a Shift-only line, so `keysSeen` showed that the game read Shift as held, not the line itself). Write the keys as bare words: from 1.13.0 `shift=true`, `ctrl=true` or `alt=true` is refused `badArguments` with `detail=bareWord:<key>` (`bareWord:shift`), on `tooltip`, `tooltip container`, `hover` and the button and point clicks. Refused `emptySlot` for an empty slot, `screenOpen` while another screen is open (an `inventory` asked in the same tick counts as open), `noWorld`; `failed` with an exception's name when another mod's tooltip handler threw (the view is closed again), `failed reason=viewNotOpened` when another mod cancelled or replaced the view as it opened.

**A hold always ends with the input released.** The client writes `CLIENT_ACTION step=hold result=started` when the input goes down (with `input`, `ticks`, the target and the held item), and `result=done` when it is released, with `heldTicks` and `released`: `done` (the ticks ran out; `heldTicks` counts the game ticks the input was down), `left` (no world any more), `died`, `screenOpen` (a screen opened; the game also lets go of every key then), `focusLost` (the window had focus when the hold started and lost it), or `nextAction` (another player action is taken: at once for one without a delay, at the end of its delay for a delayed one; it runs after the release). A hold started while the window has no focus is not released for focus. A held use works without focus (the game's use path has no focus check; seen in the 1.7.0 tests with the window in the back): a bow is drawn and released, and the arrow flies. A held attack keeps breaking a block only while the game holds the mouse (its in-game focus), which the game drops whenever a screen opens; when the screen closes it takes it back if the window has focus, and for a window in the back only when someone clicks into it. With the pause on lost focus off, a window put in the back keeps it. Without it, a held attack is one click. From 1.13.0 the record's `gameFocus` says whether the game had that focus; for a window in the back, `client focus gained force=true` gives it (see the focus steps). After a `left` release the client cannot report, so only the client's record has it.

**A drop and the inventory.** `drop` presses no key: it calls what the drop key calls, so no key binding matters, and the record names the item and count held before (`all` true or false). `inventory` presses the inventory key; its record is written one tick later, with `showing` naming the screen the game opened (`none` if nothing opened, for example while a ridden horse's inventory still waits for the server).

**Every player action's record says whether the game window had focus** (`focus=true` or `false`), so a test that runs with the window in the back can show it did.

**One more limit of the key path:** a click presses the one binding the game finds for that key, and a hold holds every binding on it, so another mod's binding on the same mouse button can take a click or be held along with a hold. Give an `attack` at least one tick after a `close` or a tooltip view closing: the game ignores a left click in the tick after a screen closes.

**The player actions do not move or turn the player** (from 1.9.0 `look` and `face` do; see [Turning, facing and the camera](#turning-facing-and-the-camera-from-190)). Aim with vanilla commands in the bundle before the click: `tp @s ~ ~ ~ <yaw> <pitch>` sets the look direction, or place the target in front of the player. Keep `client.noPauseOnLostFocus` on (it takes effect with `client.applyOnJoin`): with the game's pause on lost focus, a window without focus opens the pause menu, and every action is refused `screenOpen`.

**A server teleport can read the player as "not on ground" for up to 20 ticks.** The client answers every server teleport (`tp`, `teleport`, `spreadplayers`, a toolkit `tp` in a bundle) with a position packet whose on-ground flag vanilla always sets to false, so the server reads the player as in the air, even on a floor, until the client sends its on-ground state again. The client sends it with its next movement; after a teleport to the position, yaw and pitch it last reported nothing has moved, so it comes only with the position the client re-sends every 20 ticks, and the reading can last up to 20 ticks, not one. A mod rule that acts only on the ground (a ground check, a jump or critical-hit rule) sees all of it. Give the step under test at least 21 ticks after such a teleport (`"delayTicks": 21`), or teleport to a spot more than 0.03 blocks from where the player stands (for example a 0.05 block offset), or with a different yaw, so the client's next movement carries its on-ground state at once: the client sends a position only once it has moved more than about 0.03 blocks (the square root of 9.0E-4) since the last one it sent, so a 0.01 offset changes nothing.

**The rules of the client actions hold**: your own client (from 1.11.0, or a named player's with `client for`), the toolkit on it and `client.allowActions=true`. The server refuses at once with a key: `devtool.client.noClient` for a client without the toolkit or one whose hello says it is older than 1.7.0, whatever it allows (it has no handler for the action and would drop the connection), and from 1.8.0 for an action with `screenshotHide` a client whose hello says it is older than 1.8.0, `devtool.client.notAllowed`, `devtool.client.busy` during a reconnect, and `devtool.client.dead` for `use`, `attack`, `hold`, `drop` and `tooltip` asked of a dead player. A `select` or an `inventory` is sent to a dead player, but the death screen is open, so the client refuses it `screenOpen`.

**The client refuses** with a reason in its record and report: `noWorld` when no world is open, `screenOpen` when a screen is open (a click would go to the screen, and the game ignores the action keys meanwhile), `unbound` when the key the action presses is unbound in the client's controls, `notAllowed` and `busy` as for the other steps. `failed` with the name of an exception when reading the target or the item threw; nothing was pressed then. The target and the held item are read when the toolkit presses the key, one tick before the game's click.

**Input and screen steps (from 1.9.0).** `devtool client` also takes `key <binding> press|hold <ticks>|release [raw=true] [keepHold=true]`, `keys [prefix]`, `use` and `attack` with `route=binding|event|queue` or `keepHold=true`, `hold use|attack <ticks> keepHold=true`, `look <yaw> <pitch> [over=<0-200>]`, `face <selector|uuid>`, `face block <x> <y> <z> [face]`, `view first|back|front`, `focus lost|gained` (from 1.13.0 `focus gained force=true`), `screen`, `click slot <n> [left|right|shift|key=<1-9>]`, `click button <id>` or `click button label=<text>` (the label may run over several words, up to the next option), `click at <x> <y> [left|right]`, `scroll <amount>` and `tooltip container <slot> [advanced] [shift] [ctrl] [alt]`, with `expect=<screen class>` on `click` and `scroll`, and `delay=` and `screenshot=` as for the player actions (not on `keys` and `screen`). The inbox's `client` verb takes the same words; a malformed or out-of-bounds one is `badArguments`. These steps travel in messages only a 1.9.0 client reads, so the server refuses a client whose hello says it is older at once with `devtool.client.noClient`, naming its version and 1.9.0 (`Developer (client toolkit 1.8.0, this step needs 1.9.0)`; an older client shows the same text). `use` and `attack` without `route` (or with `route=binding`) and without `keepHold`, and `hold` without `keepHold`, stay the player actions above, for any 1.7.0 client. A dead player is refused (`devtool.client.dead`) every step but `screen`, `keys` and `view`. The server's `action=requested` carries `options`, the step's words after the step as the client reads them. The input steps and the screen steps are below. A step whose words the client's own parser does not accept (as from a newer server) is answered `result=refused reason=badArguments`. Every input step goes through the game's own input path, so a mod listening there reacts as to a person, and its record names the route it drove; what the toolkit cannot drive in the running game is refused, never recorded as done. The common refusals of the player actions hold (`notAllowed`, `busy`, `noWorld`; `screenOpen` for `key`, `use`, `attack`, `look` and `face`).

**Records.** The server writes `CLIENT_ACTION action=requested` with `step`, and `slot` for a select. The client writes `CLIENT_ACTION side=CLIENT` and reports it; the server writes the report as `action=reported`. Both carry what the click met and with what: `target=block` with `targetX`, `targetY`, `targetZ`, `face` and `targetBlock`; `target=entity` with `entityId`, `entityType` and `entityUuid`; or `target=miss`; and `held` (the main-hand item's id, or `empty`) with `heldCount`. A select carries `slot` and the newly held item.

#### Key bindings by name (from 1.9.0)

`client key <binding> press|hold <1-1200>|release` acts on one key binding, named by its registered name: the name in `options.txt` without `key_`, such as `key.jump`, `key.forward`, `key.sneak`, or a mod's own such as `waila.keybind.wailaconfig`. `press` sets it down for one tick and counts one press; `hold` sets it down and counts one press, keeps it down for the ticks (set again every tick), then lets it go; `release` ends a running hold of that binding only, `released=released`, and leaves every other hold running (it is taken while a screen is open too). Refused `unknownKey` (no binding has that exact name), `ambiguousKey` (two bindings share it: `client keys` shows them), `unbound` (it has no key; from 1.15.0 only for `route=queue`, `raw=true` or an open screen, see [A key without a button](#a-key-without-a-button-from-1150)). As with a real key, the key's state reaches every binding on the same key, and the game counts the press on the one binding on that key whose modifier and context are active: a binding with a modifier (Shift, Ctrl, Alt) is counted only while the modifier is held, and an `IN_GAME` binding reads as up while a screen is open. When the press was counted on another binding, or on none, the press's record is `result=failed reason=notCounted` with `countedOn` (the binding that got it, or `none`); a hold so counted is still held, and its `started` carries `countedOn`. On this route the toolkit posts no `KeyInputEvent` for a binding with a key (its listeners would read the last real keyboard event, and ModifierKeyFix acts on that); `route=queue`, below, lets the game post its own. `raw=true` also holds the key in the keyboard library's own key state, so code that calls `Keyboard.isKeyDown` itself sees it, where the running game's keyboard library allows it: the toolkit looks for the state of LWJGL 2 (the development client) and of Cleanroom's LWJGL 3 bridge, writes a key and reads it back before trusting it, and otherwise refuses `routeUnavailable`, the first refusal naming what failed in `detail`. A binding on a mouse button has no such state (`detail=mouseBinding`). A raw key is always let go through the library that set it, even after a later write failed. From 1.17.0 a held raw key is set before other mods run in each client tick, so they see it from the first full tick of the hold to its last, whatever order the mods loaded in; before, on standard Forge, a mod that loaded earlier than the toolkit read it as up (on Cleanroom it read it as down). The record adds `downTicks` (the ticks at whose start the key read as down after all mods had run) and `listenersBefore` (how many tick listeners of other mods ran before the toolkit set the key; `unknown` when Forge's list cannot be read). **`downTicks` alone does not prove that your mod saw the key: a listener counted in `listenersBefore`, one of the highest priority that was registered earlier, can read it as up.** With `listenersBefore=0` every tick listener saw it.

**A key whose name has spaces (from 1.17.0, client and server).** Some mods register a text such as `Open Skill GUI` as the key's name. Write such a name in double quotes, wherever a key's name goes: `client key "Open Skill GUI" press`, `client keys "Open S"`, `client await "Open Skill GUI"`, in a bundle, in both inboxes and typed (in a bundle's JSON the quotes are written `\"`). Any characters are allowed, up to 128; a quote or backslash inside the name takes a backslash before it. Some mods register a **translated** text, so the name changes with the game's language: read it with `client keys`, whose `KEY_BINDING` records show it as `binding="Open Skill GUI"`, and do not write it down for another language. An `unknownKey` refusal has up to three of the nearest registered names in `detail`, written as you would write them (`nearest: "Open Skill GUI"`); with `wait=` the step's failure and the inbox answer have them too. For a client older than 1.17.0 a name that needs the quotes is refused with `devtool.client.noClient`.

Records, on both sides: `binding`, `keyCode`, `modifier` (`NONE`, `SHIFT`, `CONTROL`, `ALT`), `context` (`IN_GAME`, `GUI`, `UNIVERSAL`, or a mod's own), `route` (`binding`, `binding+raw`, `queue`, `queue+raw`, and for the use and attack bindings the click routes below), and `pressedTick` and `releasedTick` (the client world's tick when the key went down and up). A hold writes `result=started` when the key goes down, with `ticks`, and `result=done` when it is let go, with `heldTicks` and `released`, by the hold's reasons above or `released`. A press writes one record a tick later, once the game has handled it. A `release` writes `done` with `wasHeld` (whether a hold of that binding was running).

##### A key without a button (from 1.15.0)

Many mods leave a binding without a key. `client key <binding> press`, `hold` and `release` now act on such a binding too: the toolkit sets the binding itself, and it is never given a key, so the player's controls stay as they are. The record has `bound=false` and `keyCode=0`. Forge's `KeyInputEvent` is sent at the press and at the release, so a mod that reads its binding in that event acts; none is sent for a release after the player left the world or while a screen is open. No real key is behind this event: a mod that reads the keyboard in it, and not its binding, sees the last real key again, and may act on that one. When another mod does something you did not ask for at this step, that is the likely reason; give the binding a key and use `route=queue`.

`unbound` is still the answer, with a `detail`, where only a real key works: `routeQueueNeedsAKey`, `rawNeedsAKey`, and `anOpenScreenReadsKeysOnly` while a screen is open. A client before 1.15.0 answers `unbound` to all of them. When this game's `KeyBinding` lacks the value the toolkit sets, the answer is `routeUnavailable` with `detail` `KeyBinding.pressTime` or `KeyBinding.pressed`.

**Keys through the input queue.** `client key <binding> press|hold <ticks> route=queue` puts a real key-down event into the keyboard library's event queue at the next tick start, before the game reads it, and the key-up at the release: the tick start after a press, or the tick start after a hold ends. The game then runs its whole key path from that event: it sets and counts the bindings on that key itself, and it posts Forge's `KeyInputEvent` with this key as the current keyboard event, so a mod that only listens for that event hears the key. Hwyla's configuration key is one: `client key waila.keybind.wailaconfig press route=queue` opened its configuration screen on Cleanroom, where the default route opened nothing. A key the game reads by its code rather than through a binding goes the same way once an unused binding is on it for the launch: with `key.spectatorOutlines` (which does nothing outside spectator mode) put on F1 in `options.txt`, a queued press hid the HUD (the prompt panel with it) as F1 does, and on Escape it opened the pause menu, both on the development client. The event carries the key's code and state, no typed character, and is never a repeat. A binding on a mouse button goes through the mouse queue instead, as a click's `route=queue` does (below), for a press and for a hold alike; a mod that cancels the button's release cannot leave it held, since a tick after the queued release the binding is let go unless the real button is down. A key the game knows only by its character (a key code above 255, which the keyboard library has no code for) cannot be queued: refused `routeUnavailable` with `detail=notQueueable`. Before a key-down goes into the queue, the toolkit asks the game's own lookup which binding it will count the press on, by the rule above (the modifier keys held and the contexts active at that tick start): a press that would count on another binding, or on none, is not queued and writes `result=failed reason=notCounted` with `countedOn` at that tick start, without `pressedTick`; a hold so counted is queued all the same and its `started` carries `countedOn`. Nothing goes into the queue while no world is open, a screen is open, or the game is without focus after `client focus lost`: a key-down due then is refused at that tick start (`noWorld`, `screenOpen`, `noFocus`) and nothing is pressed; a key-up due then is replaced by letting the binding go directly; and a tick after a queued key-up the binding is let go unless the real key is down, so nothing stays pressed. A queued hold writes `started`, with `pressedTick`, when its key-down goes into the queue rather than when it is asked, and ends by the hold's reasons above. A queued hold that ends before its key-down went in (another action, `focus lost`, `key ... release`, a screen opening) writes `result=refused` with that reason (`nextAction`, `focusLost`, `released`, `screenOpen`, ...) and no `started`, and nothing is queued. At one tick start every queued key-up goes in before any key-down, so a key held again right after its hold ended goes up and then down. A hold of the same key by the default route, or a `key ... press` by it, started while the key-up of a queued hold or a queued press is still due, drops that key-up: the new input keeps the binding down and lets it go itself, with no tick in between. The game never reads that key-up, so a mod that tracks the key through `KeyInputEvent` sees the queued key-down without a key-up (the default route posts no key event of its own); queue the next hold or press too (`route=queue`), or wait a tick past the release, when such a mod must see the key go up. The queue is used where the running game's keyboard library allows it: the toolkit looks once for LWJGL 2's read buffer (the development client) and for Cleanroom's window input queues; where neither is found, or once writing one has failed, the step is refused `routeUnavailable` for the rest of the launch, the first refusal naming the exception in `detail` (from 1.14.0 also the class, field or method that was not found). Both backends have been shown in a game: held and pressed keys through the queue on the development client and on Cleanroom 0.7.14, and with 1.13.0 on Cleanroom 0.7.20-alpha. Cleanroom 0.7.16 changed its queue's key method, so there queued keys need the toolkit 1.13.0: up to 1.12.0 every queued key was refused `routeUnavailable`, and `client type` and a slot click with `key=<n>` fell back to the direct route with `fallback=noKeyQueue`. The record names `route=queue`. With `raw=true` it is `queue+raw`: the key is also held in the keyboard library's own key state from the moment its key-down goes into the queue until the press or hold ends, for a mod that calls `Keyboard.isKeyDown` while it handles the event. A queued event carries `System.nanoTime()` as its time, not the clock of the library's own events (LWJGL 2 stamps them with the time the operating system gave, Cleanroom with SDL's); the game reads no event time, but a mod that compares it with a real event's time sees an unrelated number. With this route the toolkit never builds a `KeyInputEvent` itself.

`client keys [prefix]` writes, on the client, one `KEY_BINDING` record per binding whose name starts with the prefix (every binding without one; at most 300) with `binding`, `category`, `keyCode`, `key` (the key's name as the controls screen shows it), `modifier`, `context`, and `duplicate=true` when another binding has the same name; then `CLIENT_ACTION result=done` with `listed` and `truncated` (true when more matched than were listed). It changes nothing.

**Holds per key, and keepHold.** Each held key is its own hold, released by its own rules with its own record, so several can run at once. A step with `keepHold=true` (`use`, `attack`, `hold use|attack`, `key ... press`, `key ... hold`) leaves the running holds and a running turn going; any other step ends them first, each with `released=nextAction`, except `keys` and `view` (which press nothing), `key ... release` (which ends only its own binding's hold) and `focus` (below). Example: `client key key.forward hold 60`, then 10 ticks later `client key key.sneak hold 30 keepHold=true`: both are held together, sneak ends `done` after its 30 ticks, the walk after its 60. `hold use|attack` with `keepHold=true` travels in the 1.9.0 input message (a client older than 1.9.0 is refused it with `devtool.client.noClient`); without it, it is the player action above. A `keepHold` step that presses or holds a key already held is refused `held`. A press or click of the attack, use or pick-block binding made while a hand is active (an item in use: a raised shield, a drawn bow, food) says whether the game took it: `taken=true` when a mod read it during an input event, or the hand was free by the game's next key handling; `taken=false` when the game drained it unused, as it does every such press while a hand is active; `taken=unknown` when the press count cannot be read. Other bindings carry no `taken`. `taken=false` can also mean that a mod took the press by polling `isPressed()` in its own tick handler while the hand was active: that empties the count as the game's drain does, outside any input event, and the toolkit cannot tell the two apart. Read that mod's own effect before concluding the press was lost.

#### Click routes (from 1.9.0)

`use`, `attack`, and `key key.use press` or `key key.attack press` take `route=binding|event|queue`. `binding`, the default, is the click above. `event` also posts Forge's `InputEvent.MouseInputEvent` right after the counted press, in the same tick, so a mod that acts on input events hears the click before the game's next key handling; the event carries no fields, so a listener that reads the mouse sees the last real mouse event. `queue` puts a real button press into the mouse library's event queue at the next tick start, its release at the tick start after, and a tick later lets the binding go unless the real button is down (a mod that cancels the release's mouse event would otherwise leave it pressed); the game runs its whole click path, Forge's `MouseEvent` included. It needs the binding on a mouse button (else `routeUnavailable` with `detail=keyboardBinding`; a `client key` press of a binding on a keyboard key goes through the keyboard queue instead, as above). Nothing goes into the queue while no world is open, a screen is open, or the game is without focus after `client focus lost`: at its tick start the click is then refused (`noWorld`, `screenOpen`, `noFocus`), nothing is clicked, and a release due then is made by letting the binding go instead. The queue is used where the running game's mouse library allows it (the toolkit looks for LWJGL 2's and Cleanroom's queue); where it cannot be found, or once writing it has failed, the click is refused `routeUnavailable` for the rest of the launch, the first refusal naming the exception in `detail` (from 1.14.0 also the class, field or method that was not found). The toolkit never builds a `MouseEvent`, and a `KeyInputEvent` only for a binding without a key. A click through these routes, or with `keepHold`, writes its record a tick later, with the target, the held item, `route`, `pressedTick`, `releasedTick`, and `taken` as above. Beside other mods (shown on Cleanroom): Spartan Shields bashes from any input event while a shield is raised and the attack press is counted, so `client hold use 40`, then after 10 ticks `client attack route=event keepHold=true` bashed (the target pushed back and damaged), where the default route did neither; RLCombat attacks from `MouseEvent` (seen in its code) and ignores every click while a hand is active, so only `route=queue` reaches it (its swing through a cobweb and its off-hand attack came only through the queue), and never during a held use (a queued click then did no damage). RLCombat 2.2.6 crashed a Forge development client at world start in its own code, so its part was shown on Cleanroom only.

#### Turning, facing and the camera (from 1.9.0)

`client look <yaw> <pitch> [over=<0-200>]` turns your view to that yaw (-360 to 360, the game's: 0 south, 90 west, 180 north, -90 east) and pitch (-90 straight up to 90 straight down), the short way round, through the mouse's own turn: the game clamps the pitch, a ridden entity follows, and the rotation reaches the server as the player's own. Without `over` (or `over=0`) the turn is made at once; with it, evenly over that many ticks. `client face <selector|uuid>` turns to one loaded entity's eyes (any entity that is not dead: a mob, a player, an item, a minecart), `client face block <x> <y> <z> [down|up|north|south|west|east]` to a block's centre or the centre of that face. The server finds the point when the step is asked, and turns to it whatever moves afterward; when not exactly one loaded entity that is not dead matches in your dimension, or the block is not loaded, it refuses at once with `devtool.client.noTarget` and writes `CLIENT_ACTION action=refused reason=noTarget` with `matched` and `requestTick`. Its `action=requested` names the target: `target=entity` with `entityUuid` and `entityType`, or `target=block` with `targetX`, `targetY`, `targetZ`. The client's records carry `startYaw`, `startPitch`, `endYaw`, `endPitch` and `turnTicks`, and for `face` the point (`aimX`, `aimY`, `aimZ`). A turn at once is `done` in the tick it is taken, and the crosshair's target is read again, so an `attack` asked in the same tick meets what the view now faces. A turn over ticks writes `started` with `over`, then `done` with `released`; it ends like a hold: `nextAction` unless the next step keeps it, and `left`, `died`, `screenOpen`, `focusLost`. `client view first|back|front` sets the camera as F5 does, the entities redrawn and the view's shader reloaded (`view`, `viewWas`); it changes nothing in the world, also for a dead player.

**A turn waits for a pending teleport (changed in 1.11.0).** After a `tp`, the server ignores the client's rotation until the client confirms the teleport, and when the client then stands more than a quarter block from where the server expects it ("moved wrongly" in the log), the server sends the position again with the rotation the client last sent, which undoes a turn the client made in between. So `look` and `face`, your own or sent with `client for`, are held on the server while a teleport of that player is pending, checked every tick, and sent once no teleport has been pending at two tick ends in a row (the second is a one-tick safety margin); their `action=requested` record says `heldForTeleport=<ticks>` (`0` when nothing was pending, `unknown` when the server cannot tell, and the step is then sent at once). While a step of a player is held, every other `devtool client` step of that player (own or with `client for`, from a bundle, a typed command or a single inbox request) is held behind it and sent after it in the order asked, its record with `heldForTeleport` too, so `look` and then `use` as two separate inbox requests still click after the turn. `devtool screenshot` is not held. `face <selector>` finds its entity when it is sent, and the server's checks are made again then, so a held step can be refused late with the key it would have had at once (a second `close` held behind the first is refused `devtool.client.busy` when it is released). At most 16 steps of one player are sent in one tick when a hold ends; the rest go in the next ticks, in order, since a client keeps at most 16 steps waiting. With more than 32 steps of one player due at once, a later step in a bundle can reach its time limit before it is sent and end with `devtool.wait.timeout`. In a bundle the step pauses the bundle until it is sent (and then waits as its `wait=` says), so the next step never reaches the client first; a teleport still pending after 40 ticks fails the step with `devtool.client.teleportPending` and writes `CLIENT_ACTION action=refused reason=teleportPending heldForTeleport=40`, and the steps held behind it fail with it. Typed or sent by a single inbox request, the command answers at once and a step never sent is said later as a failure line to whoever asked; when its player leaves while it is held, the line says `targetLost`. The order to use after a teleport: `tp`, then the turn in the same or the next step (it is held for you), with `wait=server` when a later step depends on where the server thinks you look:

```json
"tp @s 0.5 4 0.5 0 0",
"devtool client look 0 -90 wait=server",
"devtool client use route=queue wait=done"
```

Worked example Q shows it whole, with what to read back.

#### Focus, emulated (from 1.9.0)

`client focus lost` takes what the game does when its window loses focus, without touching the window: the toolkit's holds and turn end `released=focusLost` (never `nextAction`), its pending presses are let go and its queued clicks not yet queued are refused `noFocus`, every key binding is let go, the game stops taking the mouse (turning and block breaking stop), and with the client's `pauseOnLostFocus` on the pause menu opens (`showing` names it). Until the game takes focus again (`client focus gained`, a click into the window, or the pause menu closing), the toolkit counts the game as without focus, as for a real loss: a hold or turn started meanwhile runs as one started without focus (it is not released for focus), and a queued click is refused `noFocus`. `client focus gained` gives the game the mouse again, as a click into the window does, which also closes an open screen such as that pause menu; it is refused `noRealFocus` while the real window has no focus. Both records say `emulated=true windowChanged=false`: the real window keeps its focus, so a mod that asks the window itself (`Display.isActive`) sees no change, and `focus` still says the real window's state.

From 1.13.0 (client and server) every input record that carries `focus` also says `gameFocus`, the game's own focus (`inGameHasFocus`, which a mod reading its keys only while the game has focus goes by), and `forcedFocus`, whether the toolkit forced it. `client focus gained force=true`, a test-only step for an unfocused window, sets the game's own focus field directly, without the game's own focus call and without touching the window. It needs a world open (`noWorld`), no screen open (`screenOpen`) and the client's `pauseOnLostFocus` off (`pauseOnLostFocus`). When the game already has its focus, nothing is forced: the step answers `done` with `gameFocus=true forcedFocus=false`. While the focus is forced the game acts as a focused one does, so a held attack mines blocks. The force ends at `client focus lost`, when a screen is about to open or is open, when the player leaves the world, when something else already cleared the game's focus, and at the first tick the real window has focus (the game then takes its focus its own way when no screen is open, unless a toolkit hold has the attack key down: that hold digs on), so with the window in front a force asked after `client focus lost` ends at once; each end writes `FOCUS side=CLIENT forced=false` with `reason` `focusLost`, `screenOpened`, `leftWorld`, `focusCleared` or `windowFocused`. Asked of an older client it is refused at once with `devtool.client.noClient`, naming 1.13.0. Without `force=true`, `focus gained` is unchanged, `noRealFocus` included.

Why it matters, and what to read. A held attack digs a block only while the game has its own focus: in a window in the back, `client hold attack 40` is one click, and its records say `gameFocus=false`. A mod that reads its keys only while the game has focus likewise ignores key steps in such a window. When `gameFocus=false` explains a step that did nothing, either bring the window to the front or force the focus first: `client focus gained force=true`, then the step, then `client focus lost` (or a screen opening) to end it. Use it only in tests: while forced, a held attack really mines. On the Forge development client with its window in the back, `client hold attack 40` left a block standing, and after `focus gained force=true` (`focus=false gameFocus=true forcedFocus=true`) the same hold dug it. With the window in front (seen on the development client and on Cleanroom 0.7.20-alpha) there is nothing to force: the step answers `forcedFocus=false`, or after `client focus lost` the force ends at once with `FOCUS reason=windowFocused`. From 1.15.0 a held attack goes on digging when the window comes to the front in the middle of it; before, on standard Forge, the game stopped digging and the hold still said `released=done`. With `client.leaveMouseAlone` off, the game takes the mouse at that moment and can turn the view away from the block, so check the block itself or turn the setting on. What the mouse cursor does while the focus is forced and after it ends (whether the game takes the mouse) has not been observed, since that needs a person watching the window, so it is not stated here.

#### Screens (from 1.9.0)

These act on the screen open on your own client, in a world, through the screen's own handling (from 1.11.0 a click goes through the mouse queue by default, see [below](#the-games-pointer-hover-and-queued-screen-clicks-from-1110)): the same calls the game makes for a person's click or key, so the game's and Forge's events (a button's `ActionPerformedEvent`, a container's click sent to the server) fire and another mod's screen does what it does for a person. Positions are in the screen's own GUI units, as `client screen` lists them. Shown on Cleanroom beside Inventory Tweaks, Mouse Tweaks and Scaling GUIs: the slot clicks gave the same results as without them, and Inventory Tweaks' sort button, pressed by its label (`s`), sorted a chest. Inventory Tweaks and Mouse Tweaks read the real mouse and keyboard (seen in their code), and the clicks neither set them off nor were disturbed by them: observed in 1.10.0 on the direct route, and in 1.11.0 on the queued default beside Inventory Tweaks and Mouse Tweaks (Scaling GUIs was not part of that check). Scaling GUIs gives a screen a scale of its own, which `scale` reports.

`client screen` changes nothing. It writes, on the client, one `SCREEN_INFO` record: `screen` (the class, or `none` with no screen open), and with a screen `width` and `height` (GUI units), `scale` (window pixels per GUI unit, for this screen), `container` (`true` for a screen with item slots), `buttons` and `slots` (the counts), `listed=buttons,slots`, and `truncated=true` when there were more than the records hold. Then one `SCREEN_BUTTON` per button, at most 100: `id`, `label` (formatting codes removed), `x`, `y`, `width`, `height`, `enabled`, `visible`. Then, for a container, one `SCREEN_SLOT` per slot, at most 200: `slot` (the number `click slot` takes), `index` (the slot's index in its own inventory), `x`, `y` (its top left corner on the screen; its centre is 8 further each way), `item` (or `empty`), `count`, `enabled`. Each carries the request's `requestTick`. Only the screen's own button list and a container's slots are read: lists, text fields and controls a screen keeps in fields of its own (the Mods list, the world list, a mod's own widgets) are not listed, which `listed` says; where the button list itself cannot be read, `listed=slots` and no button is listed. Then `CLIENT_ACTION result=done` with `container`, `buttons`, `slots`, `listed`.

`client click slot <n>|item=<id>[:<damage>] [in=container|player] [nth=<n>] [left|right|shift|key=<1-9>]` clicks a container slot at its centre: `left` (the default) and `right` as the mouse buttons, `shift` as a left click with Shift read as held (from the press to the release on the queue route, for the call only on the direct route; refused `modifierUnavailable` where the keyboard's state cannot be written, as for the tooltip's keys), `key=<n>` as that number key pressed with the mouse over the slot, which moves the slot's item to that hotbar slot (the hotbar key's own binding is typed; refused `unbound` when it has none or is on a mouse button). `client click button <id>` or `button label=<text>` presses a shown button at its centre, by id or by its exact label as `SCREEN_BUTTON` writes it. `client click at <x> <y> [left|right]` clicks that point. From 1.13.0 (client and server) a button or point click takes bare `shift`, `ctrl` and `alt`, in any order: for a button between `button` and its target (`click button shift ctrl label=Hold shift` is the label "Hold shift" with Shift and Ctrl), after an id also behind it (`click button 4 shift`); for a point after the position and mouse button (`click at 120 80 right ctrl alt`). A label still runs to the first option word, every word of it label text. The keys are down while the screen handles the click, so `GuiScreen.isShiftKeyDown()` and the like read them in `mouseClicked` or `actionPerformed`, and go up right after it, also when the click fails, and when the click opens or closes a screen, before the old screen's `onGuiClosed` runs, with what the game read of them kept first (so a closed screen leaves no sneak or sprint on); the record adds `keys` and `keysSeen` (what the game read of them during the click). `shift=true` and the like (outside a label) are refused `badArguments` with `detail=bareWord:<key>`; keys sent to an older client are refused at once with `devtool.client.noClient`, naming 1.13.0; `modifierUnavailable` where the keyboard's state cannot be written. Refusals: `noScreen`, `noSlot` (no such slot number, a switched-off slot, or a screen without slots), `noButton` (no shown button with that id or label; from 1.13.0 its record, and its report to a 1.13.0 server, say `present=true|false`, whether any button, shown or hidden, has that id or label, and when one has, `visible` and `enabled` of the first such button and `matches`, how many have it, so a hidden button tells itself apart from a missing one), `buttonDisabled`, `ambiguousButton` (two shown buttons with that id or label: the toolkit does not guess), `routeUnavailable` with `detail` when the click goes the direct way (asked, or as a fallback from the queue) and the screen's handlers cannot be found in the running game. A click's record names the screen (`screen`) and what shows after it (`showing`), `target`, `slot` or `button` and `label`, `mouse` (`left`, `right`, `shift`, `key<n>`), `x`, `y`, `route=queue` or `route=direct` (with `fallback` when the queue could not be used; a 1.10.0 client writes `route=screen`), `pressedTick` and `releasedTick` on the queue route, `keys=shift` for a shift click; for a slot the slot's `item` and `count` after the click, and in any container the stack on the cursor (`cursor`, `cursorCount`). These are the client's own view as the game predicts it; read the server's records (`inspect container`, `inspect player`) for what it kept. Two clicks on the same slot within a quarter second count as a double click, as for a person. Drag-splitting is not offered. From 1.17.0 (client and server) a slot can be named by its item: `item=<mod>:<id>` or with a damage `item=<mod>:<id>:<damage>`, then optionally `in=container` or `in=player` (your own inventory) and `nth=<n>`, counted from 1 in the container's order. Switched-off slots do not count. Where a screen gives several slots the same number, as the creative inventory's own tab does, all of them are numbered by their place, also in `SCREEN_SLOT`. When several slots have the item and `nth` is not given, the step is refused `severalSlots`; with none, or fewer than `nth`, `itemNotFound`. Both say `matches` and name the first 16 in `detail=slots:3,7,12`, also in a waited step's failure text. The record's `slot` is the one that was used. Example: `client click slot item=minecraft:iron_ingot in=player shift wait=done`.

`client scroll <amount>` turns the mouse wheel over the open screen, one notch per unit (positive away from you, -50 to 50, not 0), through the mouse library's own event queue at the mouse's position, as the click route `queue` does: LWJGL 2's on the development client, Cleanroom's on Cleanroom (both shown in a game); where it cannot be found, `routeUnavailable` with `detail`. The record says `route=queue` and `notches`; it says the wheel was queued, not what the screen did with it: read the screen again.

`click` and `scroll` take `expect=<screen class>`: refused `screenChanged` when the open screen is neither that class nor a subclass of it. A click is an action: it ends the running holds and turn first (`released=nextAction`), as the other steps do; `screen` ends nothing.

#### The game's pointer, hover, and queued screen clicks (from 1.11.0)

These need a 1.11.0 client; an older one is refused at once with `devtool.client.noClient`, the message naming its version and 1.11.0. They take `wait=started|done` and `waitTicks` as the other screen steps do.

`client hover <x> <y> [shift] [ctrl] [alt] [ticks=<1-200>] [expect=<screen class>] [item=<item id>|item=none] [probe=true] [screenshot=<label>] [screenshotHide=...] [park=true]` holds the game's pointer at that point of the open screen for `ticks` client ticks (default 20), so the screen and other mods see that point as the mouse and draw what they draw there. Your real cursor does not move. The client writes one `HOVER` record: `x`, `y`, `ticks`, `placed=true|false`; `tooltip=drawn` with `item` (the registry id, or `none` for a tooltip without an item) and `lines`, `line1` to `line20`, or `tooltip=notObserved`; `picture=saved|failed|notAsked` when a picture was asked (the picture is taken at the last tick; from 1.13.0 no `picture` field without `screenshot=`); and `restored=true|false`, or with `park=true` `parked=true|false` and `parkX`, `parkY`. A tooltip is seen only when it is drawn through Forge's tooltip drawing: its lines are the ones Forge's `RenderTooltipEvent.Pre` gives, before they are wrapped to the screen, also when another mod cancels the drawing to draw it its own way, the last tooltip of the hover winning. One drawn another way is `notObserved`, which does not mean there was none. **What a hover can judge (from 1.12.0 every `HOVER` record says `watched=forgeTooltipEvent`).** `tooltip=notObserved` is not "no tooltip". A mod that draws its own tooltip box, as many do for their own buttons and controls, is not seen. For a mod's own control, take a picture (`screenshot=`) and judge the picture. Judge `item` and the lines only for an item's tooltip, which vanilla screens and most mods draw through Forge. Nothing is decided before a frame was drawn with the pointer at the point; a hover whose screen drew no frame at all is decided on what it saw, with `detail=noFrame`. With `item=`, the client reports `failed reason=noTooltip` when no tooltip was seen and `failed reason=wrongItem` when the seen tooltip's item is another; with `wait=done` the step then fails `devtool.client.noTooltip` or `devtool.client.wrongItem`. From 1.12.0, with `probe=true` (which needs `item=`) the hover never fails on what it saw: it ends `done` with `matched=true|false` instead. A probe that ends `matched=false detail=noFrame` proves nothing, since no frame was drawn with the pointer at the point. `probe=true` without `item=` is refused `badArguments` with `detail=probeNeedsItem`; the refusals that are not about what was seen still fail a probe. Refusals: `noScreen`, `screenChanged` (with `expect`), `badArguments` (a point outside the screen), `routeUnavailable` (the pointer cannot be written; the first refusal names the exception in `detail` (from 1.14.0 also the class, field or method that was not found); a hover whose pointer was let go while its screen stayed ends `failed reason=routeUnavailable detail=pointerLetGo`). A hover cut short by another pointer step ends `failed reason=nextAction`, and a hover with `park=true` that a `client pointer release` or another step ended gives the pointer back rather than parking it.

A short example. On an open chest with stone in its first slot, a hover at the slot's centre (`x`+8, `y`+8 of the slot as `client screen` lists it) with `item=minecraft:stone wait=done` ends `done`, and its `HOVER` says `tooltip=drawn item=minecraft:stone line1=Stone watched=forgeTooltipEvent`. A hover over a mod's own button with `screenshot=modbutton wait=done` and no `item=` can end `tooltip=notObserved` while the picture shows the button's tooltip, because the mod drew it its own way. Judge that one by the picture. With `item=` it would fail `devtool.client.noTooltip`, which here says nothing about the button.

**Keys during a hover, and its picture field (from 1.13.0, client and server).** `client hover <x> <y> shift` (and `ctrl`, `alt`, bare words in any order) holds those keys in the keyboard library's own key state for the whole hover, written again at every tick and frame start, so a screen or mod that shows more while Shift is held (a tooltip's extra lines) draws it at the hovered point. They go up at the hover's end, early when its screen is no longer the open one or another screen is about to open, and at `client focus lost`. A real loss of the window's focus lets them go only when the hover started with the window focused: a hover started in a window in the back keeps its keys until `client focus lost` or its end, so a test with the window behind others still works. The `HOVER` record adds `keys` (as written) and `keysSeen` (what the game read as held at the hover's last tick; empty when the keys were let go early), and from 1.17.0 `downTicks` and `listenersBefore`, as `raw=true` has; a click through the queue has them too. Refused `modifierUnavailable` when the key state cannot be written, `badArguments` with `detail=bareWord:<key>` for `shift=true` and the like, and at once with `devtool.client.noClient` (naming 1.13.0) when sent to an older client. Cleanroom's key state is the one `raw=true` uses. A hover with Shift over an inventory slot wrote `keys=shift keysSeen=shift` on the Forge development client and on Cleanroom 0.7.20-alpha, in single player and on Cleanroom's dedicated server; on the development client with its window in the back, a hover kept its keys to its end, and one cut by `client focus lost` ended with `keysSeen` empty. From 1.13.0 a hover with no `screenshot=` writes no `picture` field (it wrote `picture=notAsked` before); one that asked a picture says `picture=saved`, `failed` or, when it ended before its last tick, `notAsked`, which also fails an `await screenshot` of that label at once. **From 1.15.0, client and server, `wait=started` on a hover goes on after the first frame drawn with the pointer in place**, while the hover lasts, so the next step can take a picture during it; `wait=done` waits for its end. With an older client `wait=started` waits for the end. Judge a tooltip with `item=` only together with `wait=done`: with `wait=started` the step has passed before the tooltip is judged, and a wrong or missing one is only in the `HOVER` record.

`client pointer park` moves the pointer to the first corner of the open screen (top left, top right, bottom left, bottom right) inside no listed button and no slot, and keeps it there until `client pointer release`, another pointer step, or the screen closes; with no free corner it fails `reason=noFreePoint` with `parked=false`. `client pointer release` gives the pointer back to your real position. Record: `POINTER action=parked|released`, with `x`, `y` and `parked` for a park, `restored` and `wasHeld` for a release.

From 1.11.0, `client click slot|button|at` goes through the mouse queue by default: the pointer is held at the click point, a real button press goes into the mouse queue at the next tick start and its release a tick later, so mods that act on Forge's screen mouse events (Inventory Button Bar's buttons) receive the click as from a person. `shift` holds Shift from the press to the release; `key=<n>` sends the number key through the keyboard queue with the pointer over the slot. `route=direct` keeps the 1.10.0 call into the screen's own click handling. Where the queue cannot be used the click goes the direct way and the record says `route=direct fallback=<why>`: `noPointer`, `noMouseQueue`, `noKeyQueue`, or `focusLost` after `client focus lost`. The click record names `route=queue` or `route=direct` (a 1.10.0 client still writes `route=screen`). A queued click whose screen changed before its press is `failed reason=screenChanged`, and nothing was pressed. Once the press is in, its release always follows: when the queue cannot take the release, it goes through the screen's own release handler, which also clears the button the screen saw go down, and the click is `failed reason=releaseNotQueued` with `detail` (the queue's exception, and `eventButtonKept` when the screen's pressed button could not be cleared in that game, so a later mouse motion may count as a drag until the next real click). A click, scroll, hover, pointer, type or config step, and a `screen` or `tooltip container`, that comes while a queued click or typing is under way waits for it and is taken after it, in order, so a `screen` right after a `click` reads the screen the click left on the client. A screen the server opens in answer to the click, such as a backpack's, can come a round trip later: in a bundle give the click `wait=done` and the read a `delayTicks` of a few ticks, or read it again. Once 16 wait, the next is refused `busy`. A `screen` or `tooltip container` with `wait=done` sent right after a long `type` without a wait waits for the typing first, and its `waitTicks` counts from its request, so give it a larger `waitTicks`, or give the `type` its own `wait=done`. A queued click lands a tick or two after it is asked (the press at the next tick start, the release a tick later), so a server read right after it (`inspect`, `assert`) can see the state from before: give the click `wait=done`, which passes once the release went in. A scroll lands where the game's pointer is: at the hover's point while a hover runs, at the parking point while the pointer is parked.

`client type <text>` types the text into the open screen as a person's typing: the text is the rest of the command, 1 to 256 characters, no control characters, the words joined by single spaces. Option words at the end are read as options (`route=`, `delay=`, `screenshot=`, `screenshotDelay=`, `screenshotHide=`), and `wait=` and `waitTicks=` anywhere are the bundle's wait; any other word is text. `client type key=<backspace|delete|enter|escape|tab|left|right|up|down|home|end> [times=<1-100>]` presses that editing key, once by default. By default each character goes into the keyboard queue as a person's key gives it: the key a US keyboard layout types it with goes down carrying the character, then comes up, and an editing key goes down and up; one character or key at each client tick start, so the screen reads them in order and Forge's screen keyboard events fire with each: a mod's own field that listens there, such as HEI's search, gets the text. A capital or a shifted symbol travels on its key with the character itself; Shift is not held, so a screen or mod that reads Shift sees it up. A character no key of that layout gives (a letter with an accent) goes in on no key (key 0) with the character, and no key-up. Since the key travels with the character, a typed letter that is also a key binding acts as a person's key would: an `e` in an inventory with no focused field closes it, a digit over a slot swaps it with that hotbar slot, `q` drops, and HEI's keys act on the item under the pointer. Ctrl combinations are not offered. `route=direct` hands each key and character to the screen's own key handling at once, which the mods that listen to Forge's events do not hear. Where the queue cannot be used the step goes the direct way with `route=direct fallback=noKeyQueue` (the keyboard queue was not found or failed before anything went in, with `detail`; `detail=noScanCode:<code>` for an editing key Cleanroom's keyboard has no scan code for) or `fallback=focusLost` (after `client focus lost`). The text goes to whatever has the focus on the screen: click a field first. `client key` with a screen open is still refused `screenOpen`. With `wait=` and no `waitTicks`, the wait lasts the step's characters or presses plus its `delay` plus 40 ticks, and at least 200, so 256 characters do not run out of time. The client writes one `TYPE` record when the step ends: `screen`, `chars` (how many characters) or `key` and `times`, `route`, `fallback` when there was one, `typed` (how many characters or presses went in), and `fieldText`, the text of the screen's focused vanilla text field afterwards (`GuiTextField` or a subclass, also inside a Forge config screen's entries), cut to 100 characters; a mod's field drawn another way has no `fieldText`. The step is `done` at the end of the tick that read the last character. Refused `noScreen` with no screen open, `badArguments` for bad words, `routeUnavailable` when the direct route is needed and the screen's key handler cannot be found. `failed reason=screenChanged` when another screen opened before the last character (the last key closing the screen, as `key=enter` in the chat, is still `done`), `failed reason=queueFailed` when the queue failed after a key went down (nothing that went in is typed again; `detail=keyUpNotQueued` when a key-down went in and its key-up could not follow), or an exception's name when the screen's handler threw. Example: `client click at 120 40` on a field, then `client type stone wait=done`.

`client config <modid>` opens the config screen the mod's Config button in the Mods list opens (the mod's screen factory, or Forge's default screen for a mod with `@Config` classes), with the open screen as the screen it returns to, or in play none, so its Done goes back to play. Over an open container (a chest, your inventory) the config screen is made first, and only when one was made is the container closed as Esc closes it, so the server is told, and the screen shown; it then returns to play, and the records say `closedContainer=true`. A refused or failed `config` leaves the container open. Refused `noMod` when no loaded mod has exactly that id, `noConfigScreen` when the mod offers none (its Config button is disabled); `failed` with an exception's name when the mod's factory threw, `failed reason=openFailed` with the exception in `detail` when the screen's own setup threw as it opened (the screen it would return to is shown again). The client writes `CONFIG_SCREEN` with `modid`, `screen` (the class made), `parent` (the screen before), `showing` (the screen open after, another when a mod replaced it as it opened) and `closedContainer` when it closed one. **In single player a config screen pauses the game.** Forge's config screen, like any screen that pauses the game, pauses the integrated server while it is open, so the next bundle steps and every command inbox request still wait until it closes. So work on a config screen (click its fields, type, Done) through the [client request channel](#the-client-request-channel): from the title screen, whose `config` opens it, or in a single-player world, where the channel takes `screen`, `hover`, `pointer`, `type`, `click` and `screenshot` on the screen while the game is paused (see [On a paused screen](#on-a-paused-screen-from-1110)); there open it with `client config` as a bundle's last step, since the channel's `config` is a menu step. On a dedicated server no screen pauses, and the bundle's own steps work on it. Worked example P does it from the title screen. A config entry that needs a world restart is disabled while a world is open anyway.

`client tooltip container <slot>|item=<id>[:<damage>] [in=container|player] [nth=<n>] [advanced] [shift] [ctrl] [alt]` draws the tooltip of the item in that slot of the open container, at the slot's centre, after the container has drawn itself, the way the game draws a hovered slot's tooltip, for at least 20 ticks and until 10 ticks past a `screenshotDelay`, while the container stays open. It is drawn through the open screen's own tooltip drawing (`renderToolTip`), so a screen that adds lines only while drawing has them: the creative inventory's search tab adds the item's tab name as the second line (`line2=Building Blocks` for stone), which the screen's line list alone does not have. The recorded lines are the final ones that drawing hands to Forge's tooltip event (`RenderTooltipEvent.Pre`), after every mod's tooltip handlers, taken from the toolkit's own draw only, never from a hover by the real mouse. A tooltip event that another mod cancelled still gives its lines (a tooltip-overhaul mod that cancels the event and draws the tooltip its own way, for example), so the record has the lines although the picture shows that mod's drawing; so the record is written at the first frame that draws it, normally the frame right after the step's tick, not at the step's tick. The fields are those of `client tooltip` (`lines`, `line1`...; `item`, `count`, `advanced`, `keys`, `keysSeen`, `showTicks`), with `route=screen` (a click from 1.11.0 says `route=queue` or `route=direct`); `keysSeen` is read while that frame draws. When the drawing method cannot be found in the running game, the tooltip is drawn from the screen's line list instead and the record, written at the step, says `detail=noTooltipMethod`; when no frame drew it before the drawing ended (the container closed first, or the screen drew no tooltip through Forge's tooltip drawing), the lines are the screen's line list, read at the step, with `detail=notDrawn`. In both cases a screen's drawing-only lines are missing. A mod's tooltip handler that throws while the first frame draws makes it `failed` with the exception's name, and the drawing stops. `advanced` is the F3+H form, set only while the lines are built and drawn. Refused `noScreen` with no container open, `noSlot`, `emptySlot`, `modifierUnavailable`. Add `screenshot=<label>` for the picture. Example: `client tooltip container 0 screenshot=chest_tip`. From 1.17.0 the slot can be named by its item, as for a click: `client tooltip container item=minecraft:bone in=player`.

#### Reading the camera and the HUD heights (from 1.12.0)

Both need a client with the toolkit 1.12.0 or later; an older one is refused at once with `devtool.client.noClient`, the message naming its version and 1.12.0.

`client camera` reads where your view is, without moving anything, and writes `CAMERA` on the client: `screen`, `dimension`, `view` (`first`, `back` or `front`), `viewEntity` (`self`, `none`, or the type of the entity you spectate, with `viewEntityUuid`), `eyeX/Y/Z` (the eyes, this tick), `cameraX/Y/Z` (the camera of the last drawn frame: in first person it sits 0.1 block in front of the eyes, in a third-person view up to 4 blocks away, and it can lag while you move), `yaw`, `pitch`, `fov` (the field-of-view setting, not the drawn field of view), `guiHidden`, then the crosshair's target with the fields a player action names, then for a hit `hitX/Y/Z` and `distance` (from the eyes; none on a miss), and `requestTick`. When the client reports it `done`, the server writes `CAMERA` too, with `player`, `playerUuid`, `connection`, `screen`, the same fields and `requestTick`, so a dedicated server's log alone has it. It is sent to a dead player as well, and takes no `delay=` and no picture. With no world it is refused `noWorld`; a read that throws, as a modded view entity can, ends `failed` with the exception's simple name as the reason.

`client hud on|off` turns Forge's HUD heights' records on or off until the game closes, whatever `client.hudHeights` says; its `CLIENT_ACTION` says `hudWas` and `hud`. While on, the client writes `HUD_HEIGHT` when Forge's `left_height` or `right_height`, read at an element's start (`phase=pre`) or end (`phase=post`), differs from the last value for that element and phase: `element`, `phase`, `left`, `right`, `scaledWidth`, `scaledHeight`, `cancelled=true` for a start that was cancelled, by another mod or by the toolkit itself (it cancels the `CHAT` element while the chat history is hidden and for a picture without chat), and `clientTick`. Only a change is written, so a cancelled start whose heights equal the last ones written for that element and phase writes nothing: a missing `cancelled=true` does not prove that no mod cancelled. A HUD mod places its own bars by these heights, so the records show where a bar would go and which element moved it. The listener runs last and also hears cancelled starts. At most 100 records a second are written; the next record after a cut says `suppressed=<n>`, how many were left out.

### Recording on the client (from 1.14.0)

`client record <kind> on [seconds=<1-600>] [players=<1-200> [playersTicks=<1-1200>]]` starts a recording on the player's client, and `client record <kind> off` ends it; `client record off` ends all. The kinds are `input`, `sounds`, `particles`, `camera` and `frames`. Different kinds may run at the same time, one of each. The step answers as soon as the recording has started or ended, with `kind`, `seconds` or `stopped` (how many ended; 0 when none ran), so a bundle goes on at once (from 1.16.0 `players=` with `wait=done` waits until that many players are drawn, or fails with the reason): do the thing to record in the next steps, then end it.

- **The records** are in the **client's** log. `RECORDING action=started` has `kind`, `seconds` and `requestTick`; `RECORDING action=ended` has `kind`, `reason`, `lines`, `seconds` and `omitted` (what was left out: lines over a limit, and the events over 64 in a line of `input`; 0 for none). The reasons are `off`, `timeUp` (after `seconds`, 60 if not given), `leftWorld`, and `lineLimit` after 20,000 lines. The chat lines of `input` are `devtool.client.record.inputStarted` and `devtool.client.record.inputEnded`. Time is counted on the clock, also while the game is paused. Every line has `clientTick`, the client world's time; `INPUT_TRACE` is written at its tick's end, so it says one more than the `INPUT_CLICK` and `SOUND` lines of an input read in the same tick. While single player is paused, the world's time stands still and so does `clientTick`.
- **Refusals:** `alreadyRecording` when that kind runs; `noWorld`; `noSoundSystem` for `sounds` when the game has no sound system, as on a computer without a sound device. A client before 1.14.0 is refused at once with `devtool.client.noClient`.
- **A recording only reads.** It never cancels or changes what it watches, and a kind that is off costs nothing.

**`input`** writes what a person does with the keyboard and the mouse. Use it when a person plays a test card and you must know what their hand really did. The player sees a chat line when it starts and when it ends, also in a quiet run; that cannot be turned off. While the chat is hidden, by the toolkit's option or key or by the game's chat setting, the line shows in the toolkit's panel as well. It is not seen while the player hides the whole HUD with F1, and not at the end when they leave the world; the first line says that leaving ends it.

- `INPUT_TRACE`, one line for each tick with input. `events` lists them, separated by `; `, each as `<milliseconds from the start> [toolkit] <what>`: `press W key.forward`, `release W key.forward`, `press mouse0 key.attack`, `wheel 120`, `move 12 -3` (the mouse movement since the event before, right and up positive, with the time of its last part). A key or button has the binding it belongs to. From 1.15.0 a binding without a key that the toolkit pressed is there too, marked `toolkit` and with only its own name: `toolkit press key.example`. Also `frames` (drawn since the last line), `yaw` and `pitch`, and `turnYaw` and `turnPitch` since the last line.
- `order=known`: the events are in the order they happened. The game itself reads all mouse events of a tick first and its keys after them, so a mod may meet them in another order than the line. `order=ambiguous`: a key and a mouse event of this tick have the same time, or one is a person's and one the toolkit's, whose clocks cannot be compared; then do not conclude which came first. On Forge the times have whole milliseconds, so a key pressed while the mouse moves is often ambiguous by one small movement.
- `INPUT_CLICK`, one line for each press of attack or use with no screen open: `binding`, `target` and its fields as in `CLIENT_ACTION`, `heldSlot`, `item`, read before the game acts on the press. With attack or use on a key, a person's press written as `typed` has no such line and is not counted in `omitted`, since it would say which key it was.
- `toolkit` marks what the toolkit made: a queued key or button, and a step that presses a binding without an input event. A screen step on its direct route makes no input event and is not listed.
- **Typed text is never recorded.** While a screen is open, only keys that type nothing are named (Escape, Enter, Tab, Backspace, Delete, Insert, Home, End, the page and arrow keys, function and modifier keys); every other key is `typed`, also the release of a key pressed before the screen opened. In the tick that opens a screen keys are named up to the first press, and a key typed in a screen is `typed` when it is let go too. A mod that takes text without opening a screen cannot be told apart from play. At most 64 events a line.

**`sounds`** writes one `SOUND` line for each sound the client is about to play, after other mods replaced or cancelled it: `sound`, `category`, `volume`, `pitch`, `x`, `y`, `z`, `distance` (from the player), `attenuation`, `repeats` and `muted`; `unreadable` names the error when a mod's sound fails to give them. It works with the volume at 0, and then says `muted=true`: the category's or the master volume is 0. With `attenuation=NONE` (music, menu clicks) the place and the distance mean nothing. At most 32 lines a tick. A sound too far away is written too; compare `distance` with the range, about 16 blocks for a `volume` up to 1. A mod with its own sound player is not seen, and the record does not judge how a sound sounds.

**`particles`** writes one `PARTICLES` line for each tick with new particles, with two readings that see different ones:

- `asked`: what the world was asked for, by vanilla type, such as `crit:5,smoke:2`, with `box`, the smallest box around them (`minX,minY,minZ,maxX,maxY,maxZ`). It has those too that the game then does not draw, for their distance or the Particles video setting. It does not have what is added without asking the world: the spell of a breaking potion, and many mods' own particles.
- `added`: what the game really added, by class, such as `ParticleCrit:5`; a mod's class has its full name. `none` when nothing was added, `unavailable` when the lists cannot be read. A particle can show here one tick after `asked`.
- Each lists its 8 largest; the rest is `other:<sum>`. A mod with its own particle engine shows in neither.

**`camera`** writes one `CAMERA_TRACE` line for each tick in which the world was drawn. `yaw`, `pitch` and `roll` are the last frame's camera as mods left it in Forge's camera event; a mod's screen shake shows here. `drawnYaw`, `drawnPitch` and `drawnRoll` are the same frame as it was really drawn, where the game's own tilts are in it too: the tilt of a hit, the walk, nausea (which also stretches the picture, so its angles are near and not exact). `rollMin` and `rollMax` are the smallest and largest `drawnRoll` of the tick's `frames`. Angles are in the game's sense, as for `client look`: yaw 0 is south, a pitch above 0 looks down. In the front view (F5 twice) the drawn camera looks back at you, so its yaw is turned by 180. When you look straight up or down, a tilt can carry the camera past the vertical, as walking does: the same view is then written with yaw and roll both turned by about 180. Look a little less steeply to read a small tilt.

**`frames`** writes nothing while it runs, and one `FRAME_TIME` record at its end: `frames`, `seconds`, `minMs`, `avgMs`, `maxMs`, `p99Ms` (99 of 100 frames took no longer), `over50Ms` and `over100Ms` (how many frames took longer), `focus` (`true`, `false` or `changed`), `fpsLimit` (`none` when unlimited), `vsync`, `paused` (the game was paused in between) and `pictures` (pictures the toolkit saved meanwhile; each one makes a slow frame). Compare two runs only with the same `fpsLimit`, `vsync` and `focus`; with a limit of 30 a frame takes about 33 ms, whatever the mod does.

From 1.16.0 the record also says **how many players were drawn**, so a test of a crowd is not measured on empty land: `playersMin` and `playersMax` (the lowest and highest number of different other players one frame drew), `selfDrawn` (the player at the computer was drawn, as in a third person view), and `playersTakenOver` (the most whose drawing a mod took over; the game then does not say that they were drawn, so they are not in the other numbers; a mod that cancels only the living-entity event is not seen). `client record frames on players=<1-200> [playersTicks=<1-1200>]` starts only when one frame drew that many other players. The step then answers when the recording starts, with `playersAsked` and `playersDrawn`; when they do not come within `playersTicks` (200 if not given) it fails with `reason=playersNotDrawn` and `playersDrawn`, the most one frame drew, and nothing is recorded. The record then adds `playersAsked`, `framesBelow` (frames with fewer) and `sample=complete` or `incomplete`: do not use an incomplete sample. The toolkit makes no players; a fake player that is no entity in the client's world is not drawn. `players` needs a 1.16.0 client.

```json
"devtool client record sounds on seconds=30",
"devtool hurt @e[type=minecraft:zombie,name=probe] 4",
{ "command": "devtool client record off", "delayTicks": 20 }
```

Read back `SOUND sound=minecraft:entity.zombie.hurt`, then `RECORDING action=ended kind=sounds reason=off`.

#### Reading a body pose (from 1.14.0)

`client pose [player]` writes one `POSE` record in the client's log with the angles a player's model was drawn with: yourself, or the named player in your client's world. Use it to check an animation by number: read the pose, play the animation, read it again.

- `head`, `body`, `rightArm`, `leftArm`, `rightLeg`, `leftLeg`: each part's turn around x, y and z in degrees, as `x,y,z`. `headPivot` and so on: the point it turns around, in the model's units (16 to a block, y down). An arm raised to the front has a negative x.
- `rightArmPose` and `leftArmPose`: the game's name for what the arm does, `EMPTY`, `ITEM`, `BLOCK` or `BOW_AND_ARROW` (a bow being drawn). `swing`: the progress of the arm's swing, 0 to 1. Also `sneaking`, `riding`, `mainHand`, `offHand`, `view` (`first`, `back`, `front`), `player`, `playerUuid`, `clientTick` and `requestTick`.
- From 1.15.0 `bodyYaw` and `headYaw`: the directions in the world the body and the head were drawn in, -180 to 180. `head` and `body` above are turns within the model, so they do not say it.
- It is read from the next frame that draws that player in the world. The step is refused `notDrawn` after 20 client ticks without one, with `detail`: `firstPersonDoesNotDrawYou` (the usual case: send `client view back` first), `viewIsNotYourOwn` (you look through another entity, as a spectator can), `playerNotInThisWorld`, or `outOfView`. The client's `CLIENT_ACTION` names the player in `poseOf`.
- What an animation mod did to the model is in the angles, unless it undoes it before the player is finished. An extra turn a mod gives the held item itself is not read, and neither is a renderer that replaces the player's model. A client before 1.14.0 is refused.

```json
"devtool client view back wait=done",
"devtool client pose wait=done"
```

#### Turning a body (from 1.15.0)

`client body <yaw> [of=<player>]` sets the direction your client draws a player's body in: yours, or the named player's in your client's world. Use it before a picture that compares armour or a model: a teleport and a `look` turn the head, and the body follows only as the player walks.

- `<yaw>` is a direction in the world, -360 to 360. The body is there at once, not in steps. Nothing changes on the server or on another client: for a picture from another client, send the step to that client with `client for`, and `of=` the player.
- Refused `headTooFar` when the body would be more than 50 degrees from where the player looks: the game would turn it back. Turn the head first, with `client look`. Refused `riding` for a rider, whose mount turns the body, and `notFound` for a player who is not in that client's world.
- It holds while the player stands still. Walking or swinging turns the body again.
- After a join, other clients draw a player's head up to 6 degrees off until that player turns the head once; the game does this itself. Before you compare, send `client look` to another direction and back.
- The answer and the record have `bodyOf`, `bodyYaw` and `headYaw`, also on a refusal. `client pose` reads the result. An open screen does not refuse it. It takes `delay=`, `screenshot=` and `wait=`. A client before 1.15.0 is refused with `devtool.client.noClient`.

```json
"devtool client look 0 0 wait=done",
"devtool client body 40 screenshot=turned wait=done"
```

#### How far the land is shown (from 1.17.0)

`client distance <2-32>` sets how many chunks your client shows, as the video settings do, and `client distance reset` puts the player's own value back. The answer says `before` and `now`.

- **The player's value always comes back:** at `reset`, at the end of the test session, when the player leaves the world, when the game closes, and at the next start after a crash. A change of dimension keeps the test's value.
- **A player who changes the setting in the menu meanwhile wins.** Their value stays, and nothing is put back over it; the client writes `action=changedByPlayer`.
- **The server decides how much land is sent.** On a dedicated server that sends less than you asked for, the report says `limitedByServer=true` with `serverViewDistance`: farther land will not come. In single player the server follows your number.
- **New land needs time.** Give the next picture `land=` for the area it is about.
- Refused `tooFar` above the game's own highest value (32 on a 64-bit Java with a heap of about 1 GB or more, else 16), and `distanceWaiting` while an earlier value still waits for its note on the disk or an old note is held by another program, or `options.txt` is, for up to about 10 seconds after a reset or after the player's own change. `failed` with `changedByPlayer`: the player chose another value while yours waited. `failed` with `reset`: a `distance reset`, or the end of the test, came while yours waited. `failed` with `noteNotWritten` means that the player's value could not be noted, so nothing was changed.

#### Waiting for the client (from 1.10.0)

A client step returns as soon as it is sent; the client acts on its next ticks and reports. In a bundle, a step can instead pause the bundle until that report comes, and fail with the client's own reason, so the next step never runs on a guess.

- `wait=started|done` and `waitTicks=<1-1200>` (default 200) on the player actions (`use`, `attack`, `hold`, `select`, `drop`, `inventory`, `tooltip`), `key ... press|hold`, `look`, `face`, `view` and the screen steps (`screen`, `click`, `scroll`, `tooltip container`), `record` (for `players=` the default is at least `playersTicks` and 40 more, and never over 1200: with `playersTicks` over 1160 the wait can end before the client says why), and from 1.11.0 on `respawn` and `close`, which pass on `done` and fail on `refused` or `failed` as any step does (so `kill @s` and then `client respawn wait=done` in a bundle with `operatorMayDie` brings the operator back before the next step). Not on `key ... release`, `keys`, `focus`, `reconnect` or `quit`: the client leaves, and the bundle that asked does not outlive the leave. `wait=done` pauses until the client says the action finished: `done` passes; `refused`, `failed` or `left` fails with `devtool.client.actionFailed`, the client's `reason` in the failure's detail (`result=refused reason=screenOpen`); a hold or turn whose `released` is not `done` (`screenOpen`, `died`, `focusLost`, `nextAction`, `released`) fails with `devtool.client.releasedEarly` (`released=focusLost heldTicks=12`). `wait=started` passes on the client's first answer when it is not a refusal: for a hold or a turn over ticks that is `started`, and the hold runs on; from 1.15.0 also for a hover, once its pointer is in place (a hover with `item=` or `screenshot=` needs `wait=done`: it judges the tooltip and takes the picture at its end, and a next step that moves the pointer or changes the screen ends it before that). No answer within `waitTicks` fails with `devtool.wait.timeout`; your client leaving cancels it with `devtool.wait.cancelled` (`AWAIT reason=senderLost`, or from 1.11.0 `reason=targetLost` when the step went to another player's client with `client for`). From 1.11.0 the failure's detail names the player waited on, after the key (`devtool.wait.timeout: player=Bob`); it is the `detail` of the `ERROR` record and of an inbox `run` answer whose first failure it is.
- `waitTicks` counts from the request, so it must cover the step's `delay=` and, for `wait=done` on a hold, the hold's ticks: `client key key.forward hold 300 wait=done` needs `waitTicks=320` or so, or it times out at 200.
- `wait=done` means the client has reported the action done, not that the server already sees its effect: after `client select 1 wait=done`, the client sends the new held slot to the server in the following ticks, so a server read in the same tick (`nbt held`, `inspect inventory`) can still see the old item. Give such a read `delayTicks` of a few ticks, or from 1.11.0 use `wait=server`.
- `wait=server` (from 1.11.0, on `look`, `face` and `select` only) waits as `wait=done` does and then until the server sees the result: the player's rotation within 0.5 degrees of the client's reported `endYaw` and `endPitch` (the yaw compared modulo 360), or the server's held slot equal to the selected one. When the client reported done but the server has not seen it by the end of `waitTicks`, the step fails with `devtool.client.serverMismatch`, the client's values beside the server's in the detail (`clientYaw=0.00 clientPitch=-90.00 serverYaw=0.00 serverPitch=0.00`, or `slot=3 serverSlot=0`); no answer at all is still `devtool.wait.timeout`. `waitTicks` covers both the answer and the server's view. It is the server's alone, so it works with any toolkit client. A paused single player sends no held slot to its server, so there the server sees a selection only once the game is unpaused. With `expect=` on `face`, `wait=server` keeps both checks.
- `expect=<selector|uuid>` on `use`, `attack`, `hold use|attack` and `face <selector|uuid>`: the server resolves it when the step is asked to exactly one loaded entity in your dimension that is not dead, and refuses at once otherwise. A mob in its death animation is found only by its UUID: a vanilla selector already skips it, so a selector naming only a dying mob is refused `devtool.client.noTarget`, never `targetDead`; name it by UUID to see `targetDead`. The refusals: `devtool.client.noTarget` for none, `devtool.client.ambiguousTarget` for several (`CLIENT_ACTION action=refused reason=noTarget` or `reason=ambiguousTarget` with `matched`). The step then waits as `wait=done` does (`wait=started` with `expect` is refused as bad usage), and also fails with `devtool.client.wrongTarget` when the entity the client reported under the crosshair is not that one or there is none, and with `devtool.client.targetDead` when the client reported it dying or dead (`alive=false`). For a hold the target is the one under the crosshair when it went down. `expect` on a screen step is the screen class, as before.
- `devtool client await <use|attack|binding> [waitTicks]` (default 200) pauses the bundle until the latest hold of that input started in this bundle ends, and passes or fails as `wait=done` does, so several holds can run together and each be checked. `use` and `attack` name a `hold use|attack`; a binding name, a `key <binding> hold`. Refused with a message when this bundle started no such hold; the server remembers only your last 64 steps sent in bundles, so a hold followed by more than 63 other steps is forgotten.
- `devtool client [for <player>] await screen [class] [timeoutTicks]` (from 1.13.0, client and server; read before the hold form, so `screen` is never taken as a binding) pauses the bundle until a screen is open that is `class` (a full class name) or a subclass of it, as `expect=` matches, or any screen when no class is given; checked when the client takes it and then at each client tick. Default 200 ticks, maximum 12000. It passes with the screen's class in the `AWAIT` record's `screen`. When no such screen opens in time the client answers `failed reason=timeout`, and the step fails with `devtool.wait.timeout`; the server's own limit is the asked ticks plus 20, which also ends in `devtool.wait.timeout`. It presses nothing: a hold goes on and an action still waiting out its `delay=` still acts. Refused outside a bundle with `devtool.client.waitOutsideBundle` and, asked of an older client, at once with `devtool.client.noClient` naming 1.13.0; the player leaving cancels it as any client wait.
- From 1.13.0 a single command-inbox or server-inbox request that is a client step with `wait=started` or `wait=done` (and an optional `waitTicks`), on the steps above that take it, is not refused `waitOutsideBundle`: it runs as a one-step run of the inbox and is answered when its wait ends, `done`, or `failed` with the step's failure key and detail (see [Reading the answer](#reading-the-answer)). Without `wait=` a request is answered at dispatch, as before; `expect=` or `wait=server` alone is still refused outside a bundle.
- Outside a bundle `wait=`, `expect=` and `client await` are refused with `devtool.client.waitOutsideBundle` before anything is sent: only a bundle can pause, and a typed command must not hold the server. A step without these options behaves as in 1.9.0, apart from what 1.11.0 changed for every step: a turn after a teleport is held until the teleport is confirmed, and a screen click goes through the mouse queue.
- All of this is the server's: the client is sent the step's words without them, so it works with a 1.9.0 client too. What a 1.9.0 client lacks: `alive` and `health` (so `targetDead` is never seen) and, for `face`, the target after the turn, so `face ... expect=` asked of a client older than 1.10.0 is refused at once with `devtool.client.expectNeedsNewClient`, before anything is sent, the message naming the client's version. `expect=` on a click or hold works with a 1.9.0 client.

Records: `CLIENT_ACTION action=requested` gains `wait` and `waitTicks` for a waiting step, and `expectUuid` and `expectType` for one with `expect`. The client records (and reports to a 1.10.0 server) for an entity under the crosshair also `alive=true|false` and, for a living one, `health` (two decimals, as the client sees it); `face` now names what the view faces after the turn (`target` with its fields). The wait ends with `AWAIT condition=client`, `step`, `requestTick` (the request's), `mode` (`started` or `done`, from 1.11.0 `server` for `wait=server`), `input` (for `client await`), `result` (the client's last answer, `none` before one), `released` and `heldTicks` when reported, `expectUuid`, `entityUuid` and `alive` with `expect`, and `outcome`; a failed one says `outcome=failed key=<failure key>` and `detail`.

#### Another player's client (from 1.11.0)

`devtool client for <player> <step>` sends one client step to the named online player's client instead of yours: any step on this page, the lifecycle steps included (`reconnect`, `respawn`, `close`, `quit`), and `client for <player> await <input>`. The permission is that of `devtool`; the console may send it too. That client acts only under its own `client.allowActions`, as for its own player.

- Everything that depends on the player is the target's: the refusals (`noClient` with the client's version, `notAllowed`, `dead`, `busy`, `notDead`) name the target in the reply and the `ERROR` record (a single inbox request's result has the key alone in `detail`, a `run`'s answer in `firstFailure`), `face <selector>` and `expect=` resolve as for the target (`@s` is the target) in its dimension, and `wait=`, `expect=` and `client await` wait on the target's answer.
- A player who is not online is refused `devtool.client.noPlayer`.
- A wait that times out or is cancelled names the target after its key, such as `devtool.wait.cancelled: player=Bob`, in the failure's `detail` and an inbox `run` answer's `detail`; the target leaving cancels it with `AWAIT reason=targetLost`, not `senderLost`, since the run's own player is still there. Every client wait's `AWAIT` record has `player`.
- A single inbox request's late failure line for a forwarded step (`[DevToolkit] Inbox request 'client for Bob use' failed: notAllowed`) is shown to the inbox operator who asked, not to the target.
- Records: the server's `CLIENT_ACTION` `action=requested` and `action=reported` name the target as `player` and add `forwardedBy`, the sender's name or `server` for the console. A client with toolkit 1.11.0 or later writes `forwardedBy` on its own `side=CLIENT` record too; an older client is sent the step as before and writes no `forwardedBy`. A step of your own client has no `forwardedBy`.
- Steps a 1.10.0 client already knows can be sent to it; a 1.11.0 step (`hover`, `pointer`, `type`, `config`) is refused with the version message.
- In a bundle, wait for a second client with `devtool await client <player>` before the first step you send it. The server writes `CLIENT_HELLO` (`player`, `playerUuid`, `connection`, `clientVersion`, `allowActions`) each time a toolkit client says hello.
- Worked example S coordinates two clients: each one's ready signal, one client's step released by the other's answer, a time limit that names the missing player, and a trace that only looks like a pass.

```json
{
  "feat_two_clients": {
    "commands": [
      "devtool await client Bob 600",
      "devtool client for Bob look 90 0 wait=done",
      "devtool client for Bob key key.sneak hold 100 wait=done waitTicks=200"
    ]
  }
}
```

### Holding, dimension moves and riding (from 1.12.0)

`devtool hold <player> <x> <y> <z> [<yaw> <pitch>] ticks=<1-1200> [wait=done]` keeps an online player at a place for that many server ticks: put back when they drift, the fall distance cleared every tick. It needs no test session. `devtool hold release <player>` ends it early. A `HOLD` record is written at `action=started` and `action=ended` with `reason`: `done`, `released`, `replaced` (held again), `died`, `left`, `dimensionChanged`, `riding` (the player started riding, by any means), `moved` (moved more than 2 blocks away by something else; from 1.16.0 the player's own fall through air is not that, however far they fell while the server stood still), `sessionStopped` or `serverStopping`. With `wait=done`, only in a bundle, the step waits for the end and fails `devtool.hold.ended` when the reason is not `done`. Refusals: `devtool.hold.notOnline`, `devtool.hold.dead`, `devtool.hold.riding`. A `client look` or `face`, and a `ride mount`, of a held player is refused `devtool.hold.active`. A `look ... over=` already running when a hold starts is not cancelled; the hold puts the player back each tick it turns.

The position and view may be `~`-relative to the held player; without a view the player's view at the start is kept. `HOLD` carries `action`, `player`, `playerUuid` and `dimension`. `action=started` adds `x` `y` `z` `yaw` `pitch` and `ticks`; `action=ended` adds `reason`, `heldTicks` (the ticks it ran), `ticks` (the ticks asked; absent for a tour's own holds, which write both records at every place) and `teleports` (how many times it placed the player, including the first placement). A waited hold writes `AWAIT condition=hold` with `player` `ticks` `heldTicks` `teleports` and, when the hold ended, `holdEnded` (its reason); its time limit is the hold's ticks plus 20. `hold ... wait=done` typed outside a bundle fails `devtool.client.waitOutsideBundle`. A `hold release` of a player who is not held is not an error. Holds end with the server and none survive a restart.

**What a hold does to the player's own clicks.** Each time a hold puts the player back, the server waits for the client to confirm that move, and until it does the server ignores the client's right clicks on blocks. So a block click (`client use` on a block) during a hold may do nothing. Let the hold end, or release it, before a click that must land. To keep a player on a ladder you need no hold: holding sneak stops the slide down, as in the game, with no teleport at all (`client key key.sneak hold 1200`).

`devtool dimension move <player> <dimension> [<x> <y> <z> [<yaw> <pitch>]] [same=teleport] [wait=arrived]` moves a player to another dimension without a portal, and `devtool ride mount <player> <selector|uuid> [force=true]` and `devtool ride dismount <player>` mount and dismount. Both run only in a test session: outside one they fail `devtool.session.none`, and from 1.13.0 the `ERROR` record's message names the command to run (`A test session is needed; start one with devtool session start <name>`), with the step as its `detail`. They write `DIMENSION_MOVE` and `RIDE`. Dimension refusals: `devtool.dimension.unknown`, `devtool.dimension.same`, `devtool.dimension.riding`, `devtool.dimension.dead`, `devtool.dimension.positionRequired` (every dimension but 0, the End included, needs a position: the End's spawn is over the void without the platform a portal builds), `devtool.dimension.cancelled` (a listener kept the player). Ride refusals: `devtool.ride.otherDimension`, `devtool.ride.loop`, `devtool.ride.tooFar` (more than 16 blocks), `devtool.ride.full`, `devtool.ride.cancelled`, `devtool.ride.notRiding`.

A dimension move's position is absolute: no `~`. As with `/tp`, a whole-number `x` or `z` is taken as the block's centre (`5` arrives at `5.5`), and `askedX/Y/Z` show the position after that change. Without one, dimension 0 places the player on the top block above the world spawn. No End credits are shown on a move out of the End. `DIMENSION_MOVE` carries `player` `playerUuid` `from` `to` `asked` (`position` or `spawn`), `askedX/Y/Z` when a position was given, and `loadedDimension=true` when the dimension had to be loaded; then where the player stands, `arrivedX/Y/Z` and `arrivedDimension`, and `outcome`: `moved` (no wait), `cancelled` (a listener kept the player), or with `wait=arrived` `arrived` once the client has confirmed the arrival, or `notArrived` when the wait ended without it. A waited move adds `wait=arrived` and, on arrival, `confirmed=true`, or `confirmed=unknown` when the server could not tell and took the arrival as confirmed. Its `AWAIT condition=arrived` carries `player` and `dimension`; it is cancelled with `reason=targetLost` when the player leaves and `reason=dimensionChanged` when the player is moved on first, and its time limit is 600 ticks. `wait=arrived` typed outside a bundle fails `devtool.client.waitOutsideBundle`. From 1.17.0 `same=teleport`, before or after `wait=arrived`, teleports a player who is in that dimension already to the place instead of refusing `devtool.dimension.same`; the record has `teleported=true`. The other refusals stay.

`ride mount` takes exactly one loaded entity in the player's dimension, within 16 blocks, through the game's own riding calls, so mods and clients see a real mount. `force=true` skips the vehicle's room check, as the game's forced riding does; a player rider has no riding cooldown, so a mount right after a dismount is not refused. Taming and saddles are never checked. `RIDE` carries `action` (`mounted` or `dismounted`) `player` `playerUuid` `vehicle` (its type) `vehicleUuid`, for a horse `tame` and `saddled`, and on a mount `forced`. To check riding, `inspect player` and `inspect entity` name `vehicle` and `passengers`, and `assert player <name> riding <uuid|none>` and `assert entity ... passengers <n>` or `passenger <uuid>` judge them (see [Bundles and self-reporting](#bundles-and-self-reporting)).

**Random ticks during a wait.** Crops grow, leaves decay and ice melts only in chunks that get random ticks. The game gives them to a chunk that is forced, or that a player who is **not a spectator** watches from less than **128 blocks** away, measured horizontally from the chunk's centre. A spectator never counts: a test watched only in spectator mode sees no growth at all. So a bundle's world-time waits are watched: a `delayTicks` of 20 or more, `await record`, `await log server` (not `await log client`) and `await chunks`. Once a second the server checks the watched area: the arena's chunks when the dimension of whoever ran the bundle has an arena, otherwise the chunk the bundle's operator stands in, only when the operator is online and in that same dimension; with neither, nothing is checked. When some chunk got no random ticks at a check, the wait's end writes one `WORLD_TICKS` record with `bundle` `hash` `step` `wait` (`delayTicks`, `record`, `log` or `chunks`) `randomTicks=off` `reason` `area` (`arena` or `operator`) `dimension`, `chunksOff` and `chunks` at the worst check, and `offChecks` and `checks`. `reason` is `spectatorsOnly` (only spectators are near), `playersFar` (a player who is not a spectator watches the chunk but is 128 blocks or more from its centre) or `noPlayer` (nobody watches it). The record never fails the bundle and changes nothing.

### Baubles slots (only with Baubles installed)

| Command | Effect |
| --- | --- |
| `devtool baubles set <slot> <item> [count] [meta] [player]` | Put one item in a bauble slot through Baubles' own handler. A slot holds one item, so a count other than 1 is refused, and so is an item the slot does not accept. Both refusals write `BAUBLES outcome=rejected` and fail with `devtool.baubles.rejected`; nothing is forced. Tolerating that key therefore also hides a mistyped count. Replacing an item is allowed and named in the record as `replaced` |
| `devtool baubles clear <slot\|all> [player]` | Empty one slot or all of them. Empty slots are a success, so `clear all` is safe in a teardown |

Slots are numbered from 0. With Baubles 1.5.2 the seven slots are typed `amulet`, `ring`, `ring`, `belt`, `head`, `body`, `charm`, and the records carry that type as `slotType`. From 1.10.0 the commands also work with Bubbles, a reimplementation of Baubles: it names each slot's type itself, and the record writes a Baubles type by its name alone (`ring`) and another mod's type in full (`somemod:wing`). Both forms call the bauble's equip and unequip hooks once each, as the Baubles screen does, none when the new item equals the old one, and none while official Baubles has its events blocked, so a mod that grants a bonus on equip behaves as it would for a player. Baubles' own `/baubles` command skips those hooks; this one does not. Each change writes a `BAUBLES` record. Without Baubles, both forms fail with `devtool.baubles.absent`. A provider the toolkit cannot drive fails with `devtool.baubles.unsupported`, naming the method.

Baubles is optional. The toolkit loads after it when it is present and never requires it; without it, everything else behaves exactly the same.

### Land without a player (from 1.16.0)

`devtool land hold <name> <x1> <z1> <x2> <z2> [dimension=<id>] [waitTicks=<1-12000>]` keeps every chunk of the area loaded and working (blocks, liquids, machines, entities) although no player is near, also in a dimension nobody is in. Use it to test world generation, spreading liquids or machines on a dedicated server without a client.

- It needs a **test session** (`devtool.session.none`), since it changes what the server does. It ends with `land release <name>`, with the same name used again, with the session, or when the server stops. After a crash nothing stays loaded. The records of an end by the session come right after `SESSION_STOP` and carry no `session`.
- The land is given back over the next ticks, a few chunks in each, so a large area stays awake a moment longer than its `released` record.
- A name has 1 to 64 letters, digits, `_`, `-` or `.`, not a dot first. The old area of a name is let go before the new one is checked against the limits, so a refused `hold` leaves neither.
- One more chunk on each side is kept loaded too: a chunk only works, and is only decorated, when its neighbours are there. In a bundle the step waits until all are loaded and decorated (default 2400 ticks). When the time runs out it fails with `devtool.wait.timeout`, says how many chunks are missing and names the first 8, and lets the land go. A hold that fails always writes an `ERROR` record too, also when no bundle waits for it.
- Without `dimension=` it takes the caller's; at the console 0. The Nether is `-1`.
- **Forge's own limits decide how much fits**: `config/forgeChunkLoading.cfg`, by default 200 tickets of 25 chunks for each mod in each dimension, 5,000 chunks. The border counts. An area that does not fit is refused with `devtool.land.limit`; the detail says how many are asked, how many are free, and which setting to raise. A test of 512 x 512 blocks asks for 1,156.
- Loading is spread over ticks, at most about 25 ms of each, but one new chunk with structures can take longer by itself. `slowestTickMs` says the longest server tick while it loaded, without the start of the dimension and its first chunk, which the command does at once. Forge can write "cascading worldgen lag" warnings that name this mod while new land is made: they are about the land's own generation.

`devtool land watch <name> <x1> <z1> <x2> <z2> [dimension=<id>]` loads nothing. It tells you whether land you tested stayed loaded: `action=unloaded` at the first chunk that unloads, and at its end `action=watched` with `unloaded`, `notLoadedAtStart` and `asleep`. **`asleep=true` means a "nothing changed" result proves nothing**: land that is not loaded does not work. A hold is watched the same way. `BUNDLE_END` and the result file say `landAsleep=true` or `false` when land was held or watched during the run. At most 65,536 chunks.

`devtool land list` writes one `action=listed` record for each. A release of an unknown name fails with `devtool.land.unknown`; a hold that ends while a bundle waits for it fails with `devtool.land.ended`. No inbox takes `land` as a request (`verbNotAllowed`): put it in a bundle.

This run builds a stone box with lava in it, high above the land and with no player near, and proves that nothing runs out:

```json
{
  "lava_stays_in": {
    "stopOnFailure": true,
    "commands": [
      "devtool session start lava_stays_in",
      "devtool land hold pool 0 0 31 31 dimension=0",
      { "command": "fill 0 180 0 31 199 31 minecraft:air", "toleratedFailures": ["commands.fill.failed"] },
      { "command": "fill 0 200 0 31 220 31 minecraft:air", "toleratedFailures": ["commands.fill.failed"] },
      "fill 8 200 8 24 210 24 minecraft:stone 0 hollow",
      "fill 9 201 9 23 203 23 minecraft:lava",
      "devtool blocks snapshot before 0 180 0 31 220 31 dimension=0",
      "devtool blocks update minecraft:lava 0 180 0 31 220 31 dimension=0",
      { "command": "devtool blocks compare before from=minecraft:air to=minecraft:flowing_lava expect=0", "delayTicks": 400 },
      "devtool blocks compare before from=minecraft:air to=minecraft:lava expect=0",
      "devtool land release pool",
      "devtool session stop"
    ]
  }
}
```

The first two `fill` lines empty the box. **Keep them for your own building too:** lava that ran out in an earlier run would be in the new snapshot, and the same leak would not show. Put your own building command in the place of the other two. A `fill` wakes its lava itself, so the update finds little to do here. Lava that a structure or generated land puts down without block updates stands still until the update wakes it. Both comparisons are needed: lava that still runs is another block than lava at rest. Give lava time: it moves one block in 30 ticks, in the Nether one in 10. `land` and `blocks` take `dimension=-1` for the Nether; a vanilla `fill` acts in the dimension of whoever runs the bundle, and that is the Overworld for the server.

**What the numbers mean:** lava that your building lets flow into its own air counts as a leak too, so take the snapshot when it has come to rest. Lava that burns a block away, or turns to stone in water, does not match `from=minecraft:air`; `changed` counts it.

**Generated land has lava of its own, and it moves too**, in the Nether for thousands of ticks, so `expect=0` over generated land fails without any mistake. Compare a box that holds your building and little else, or run once without the building and see in the `line=place` records what changes by itself.

### Boxes of blocks: compare, count, update (from 1.16.0)

All of these work in parts over several ticks and load nothing. Those with a box take `y` from 0 to 255 and `dimension=<id>`; a comparison uses the box and the dimension of its snapshot. A bundle, and a request in an inbox, waits for the end; typed in chat or at the console the records tell it, a failure as an `ERROR` record. `slowestTickMs` is the longest server tick with this work in it, before the records are written.

- **`devtool blocks snapshot <name> <x1> <y1> <z1> <x2> <y2> <z2>`** remembers a box in `config/devtool/snapshots/<name>.blocks.gz`, also over a restart. The same name replaces it, `devtool blocks forget <name>` deletes it. At most 16,777,216 blocks, such as 256 x 256 x 256.
- **`devtool blocks compare <name> [from=<block>] [to=<block>] [limit=<0-1024>] [expect=<n>]`** says what changed since. `changed` counts every changed block, `matched` those that `from=` (what it was) and `to=` (what it is) let through; without them the two are equal. `expect=<n>` makes it an assertion on `matched`: another number fails with `devtool.assert.failed`. Then come `BLOCK_CHANGE` records: `line=kind` for each kind of change that matched with its `count`, most first, at most 64 (the rest in one `line=rest`), and `line=place` for the first `limit` places (default 16).
- **`devtool blocks count <x1> <y1> <z1> <x2> <y2> <z2> [states=true] [block=<block>] [blockLight=<min>-<max>] [skyLight=<min>-<max>] [positions=<0-64>]`** counts every block of at most 4,096 chunks by name, or by full state. `BLOCK_COUNT` has the sum and `complete`; one `BLOCK_TOTAL` a kind follows, most first, at most 128, then one with `restKinds`. The `file` in `config/devtool/results/` has all. Chunks that are not loaded are skipped, counted in `chunksSkipped`, and make `complete=false`; the step does not fail, unless the whole dimension is not running (`devtool.inspect.notLoaded`). From 1.17.0 a filter may follow, in any order: `block=<block>` or a state of it, `blockLight=<min>-<max>` and `skyLight=<min>-<max>` (0 to 15, both ends included, as the chunk stores them; `skyLight` is 0 where the dimension has no sky and does not change with the time of day). Then `blocks` counts only what fits, `blocksRead` says how many were read, and `lightUnfinished` (with a light or `positions`) how many chunks the game had not finished lighting, whose values can still change. `positions=<0-64>` also writes the first places that fit, one `BLOCK_COUNT_PLACE` each with both lights. The corners are fixed numbers, never `~`. An example is under [Finding blocks by their light](#finding-blocks-by-their-light-from-1170).
- **`devtool blocks update <block> <x1> <y1> <z1> <x2> <y2> <z2>`** gives each such block one update, as if the block above it changed. Generated lava and water stand still until something touches them; this makes them flow if they can. The blocks are found first, so each gets one update however far they spread. `BLOCK_UPDATE` says `found` and `updated`. It changes the world, so no inbox takes it as a request: use a bundle.
- A `<block>` is a name, such as `minecraft:lava` or `lava`, or a name with some properties: `minecraft:lava[level=0]`. A name the game does not know fails with `devtool.find.unknownBlock`. Flowing lava is another block, `minecraft:flowing_lava`; after it comes to rest it is `minecraft:lava` again.
- **Land that is not loaded is never read as air.** `snapshot`, `compare` and `update` fail with `devtool.inspect.notLoaded` and the chunk; `update` needs the chunks beside the box too. Hold the land first.
- **What is not compared:** what is inside a chest or machine, entities, light and biomes. Two chests with other items are the same block. For contents use `inspect container` or `nbt block`.
- A box that changes while it is read is a mix of moments. `firstTick` and `lastTick` say between which world ticks it was read; both are -1 when a count found no loaded chunk.
- **One step at a time for one snapshot.** A second one while the first still works on that name fails with `devtool.blocks.busy`; two requests in an inbox can meet so, since the second starts before the first is answered. Wait for the first answer, or put both in one bundle.
- In a bundle, the step's `AWAIT` record (`condition=blocks`) has the main numbers too: `changed` and `matched`, `blocks` and `complete`, or `found` and `updated`. The result file keeps that record; the `BLOCK_` records are in the log.
- A snapshot of another world fails with `devtool.blocks.otherWorld`, an unknown name with `devtool.blocks.unknown`, too large a box with `devtool.blocks.tooLarge`, and a file that cannot be read or written with `devtool.blocks.failed`.

#### Finding blocks by their light (from 1.17.0)

Say lava must glow, and some of it looks dark. Load the land, then ask for lava that stores less than its own light:

```
"devtool land hold area 96 96 111 111",
"devtool blocks count 100 20 100 107 24 107 block=lava blockLight=0-14 positions=8"
```

```
[BLOCK_COUNT] side=SERVER worldTick=222 dimension=0 box=100,20,100..107,24,107 by=block blocks=3 kinds=1 block=minecraft:lava blockLight=0-14 lightUnfinished=0 blocksRead=320 chunksRead=1 chunksSkipped=0 complete=true ...
[BLOCK_COUNT_PLACE] side=SERVER worldTick=222 block=minecraft:lava[level=0] posX=101 posY=21 posZ=101 blockLight=0 skyLight=0
```

Three lava blocks are dark, and the first is at 101 21 101. Trust it when `complete=true` and `lightUnfinished=0`; otherwise wait a moment and count again. `devtool land hold` needs a test session.

### How fast the server runs (from 1.16.0)

`devtool phase start <name>` and `devtool phase stop <name>` measure every server tick between them, for example while land is generated or a machine works. The stop writes `TICK_TIME action=ended` with the mean, median, `p95Ms`, `p99Ms` and `maxMs`, the world tick of the longest one in `maxTick`, how many took over 50 ms, and how many chunks were loaded and decorated. A name is the same phase in upper and lower case, and the records keep it as it was started. `/forge tps` shows only a mean of the last 100 ticks, which hides one slow tick. The `file` in `config/devtool/results/` has one line for each tick: `tick,ms,chunksLoaded,chunksDecorated`.

- **What the times are:** the game's own time for each tick, the one `/forge tps` reads. The game stores it before mods get their end-of-tick event, so work done there is not in it. That includes the commands of a bundle or an inbox and the toolkit's own work on land and blocks (`ownWork=true` when some ran in the phase). To load the server with a command, start something that goes on in later ticks.
- **When work outside those times matters**, compare `ticks` with `seconds`: a server that keeps up does 20 ticks in each second, whatever the cause of a delay.
- Another busy program on the computer makes ticks longer too. Compare two phases of the same run, and repeat a result that surprises you.
- Up to 8 phases at once, each with its own name and numbers, at most 72,000 ticks each (one hour). A phase that reaches it ends with `endedBy=limit`; the server's stop ends one with `endedBy=serverStopping`. Then `phase stop` fails with `devtool.phase.unknown`. A second start of a running name fails with `devtool.phase.running`, a ninth phase with `devtool.phase.tooMany`.

Compare a quiet stretch with the one you test, in the same run. Here a player makes new land in the second phase, because they are moved into it (put your player's name in the place of `Alex`). They arrive high in the air, and creative mode keeps the fall from killing them:

```json
{
  "worldgen_speed": {
    "stopOnFailure": true,
    "commands": [
      "devtool session start worldgen_speed",
      "gamemode creative Alex",
      "devtool phase start quiet",
      { "command": "devtool phase stop quiet", "delayTicks": 200 },
      "devtool phase start generate",
      "tp Alex 20000 200 20000",
      { "command": "devtool phase stop generate", "delayTicks": 200 },
      "devtool session stop"
    ]
  }
}
```

Read the two `TICK_TIME action=ended` records: `p99Ms` and `maxMs` of both (new land takes a few long ticks, which `medianMs` and `p95Ms` hardly show), and `chunksDecorated` of the second, which must not be 0. Use land that is new in this world, and check `ownWork=false`. **`devtool land hold` is no way to measure this:** it makes its land outside these times, so a slow generator would look free. The cost of a hold is `slowestTickMs` and `ticks` of its `LAND action=ready`.

### Did an item change (from 1.16.0)

`devtool item snapshot <name> [player]` remembers the items in both hands with everything the game and the mods save of them. `devtool item compare <name> [player] [expect=same|changed]` writes one `ITEM_COMPARE` for each hand: `same`, `changed` with the number of `differences` and the first one's `path`, `before` and `after`, or `unreadable`. `itemBefore` names the earlier item when it was another one. The `path` is one that `nbt held path=` reads; mod data starts with `ForgeCaps`.

- `expect=same` fails with `devtool.assert.failed` when a hand is not `same`. `expect=changed` needs at least one changed hand and none unreadable.
- **`unreadable` is never `same`:** a mod failed while its item was saved, and `detail` has its error.
- Values have the game's type marks, such as `1s` for a short number and `1b` for a byte; `missing` is a value that is not there. Text over 200 characters is cut and says its whole length.
- **What it cannot see:** a change that was undone between the two steps, and a change of data that the mod does not save.
- The order of named values does not count, the order in a list does. A mod that saves a list in another order each time shows a difference that is none; look at the `path`.
- An empty hand is a value too. The items are remembered for the player until they leave or the server stops, under at most 16 names each (`devtool.item.tooMany`); the same name replaces. An unknown name fails with `devtool.item.unknown`. A console names the player.

Prove first that the comparison sees a change, then that your command makes none:

```json
{
  "inspect_changes_nothing": {
    "stopOnFailure": true,
    "commands": [
      "replaceitem entity Alex slot.weapon.mainhand minecraft:iron_pickaxe 1 0",
      "devtool item snapshot start Alex",
      "replaceitem entity Alex slot.weapon.mainhand minecraft:iron_pickaxe 1 5",
      "devtool item compare start Alex expect=changed",
      "devtool item snapshot start Alex",
      "devtool inspect player Alex",
      "devtool item compare start Alex expect=same"
    ]
  }
}
```

The first comparison names `path=Damage before=0s after=5s`. Put your own command in the place of `devtool inspect player`.

## The command inbox

The inbox lets you start a bundle, reload, save, run a read-only toolkit command, take a screenshot, or ask for a client action yourself, by writing a file. It is closed unless both hold:

1. the owner set `inbox.enabled` to true in `run/config/devtool/devtool.cfg` (`B:enabled=true` under `inbox`; false by default), and
2. since the current server started, a player typed `/devtool inbox open` in chat, or, with `inbox.openOnLocalJoin` also true, the owner joined from this computer (see [Opening at a local join](#opening-at-a-local-join)).

The opening is held in memory only, never written to disk. It closes when the player who opened it logs out (`reason=operatorLeft`), when the server stops (`serverStopped`), when a reload finds the key turned off (`disabled`), or when someone types `devtool inbox close` (`closed`). In single player leaving the world closes it, so the owner opens it again each time a world is opened, unless `inbox.openOnLocalJoin` opens it at each of their joins. `devtool inbox status` reports whether it is open, for whom, and whether it is suspended.

**Across a reconnect the toolkit started**, the opening is suspended instead of closed. In single player the toolkit tells the host's leave from a LAN guest's by the same name rule as the join, ignoring case (from 1.6.0; 1.5.0 closed a host's opening whose launch name differed in case). When the inbox operator's own `client reconnect` (from a request, a bundle, or typed) makes their client leave, the inbox writes `INBOX action=suspended reason=reconnect` with `resumeDeadlineMillis`, and stops reading requests; they wait in the folder. `status.json` stays, with `suspended: true`, `reason` and `resumeDeadlineMillis`. When the same client is back with the one-time token it was sent away with, the inbox writes `INBOX action=resumed` and reads the waiting requests, without anyone typing `inbox open`. From 1.8.0 the resumed inbox takes the name the player comes back with, which can differ in case from the one it opened with (same UUID; see [The join name's case](#the-join-names-case)): `status.json` and every `INBOX` record from `resumed` on show that current name, and every `INBOX` record carries `operatorUuid`, so match the operator by UUID. Between the reconnect request and the leave, the inbox already holds further requests, for at most 30 seconds (a single-player logout leave may spend up to 10 of them proving the pause), so a batch's next line runs after the return. Every other path closes it, with a reason: the deadline, `inbox.rejoinWindowSeconds` (default 120) of wall-clock time, passing (`rejoinTimeout`, also while no server runs at all in single player); the operator logged in again but no token arrived within 10 seconds (`returnedOtherRoute`); a wrong token (`tokenMismatch`); a different world loading (`worldChanged`); the key turned off; `inbox close`; a dedicated server's stop. A leave by the pause menu is an ordinary leave and closes it (`operatorLeft`). A game quit while suspended leaves `status.json` behind, as a crash does, until the next server start deletes it; the new process starts closed.

Opening is refused, with an `INBOX action=refused` record, when the key is false (`reason=disabled`; the chat message names the key), when it is already open for another player (`openForAnother`), and when the command comes from a bundle (`fromBundle`). A bundle, or join automation (the bundle `join.bundle` runs when an operator joins), can never open the inbox, and neither can the console, a command block, or `/execute`. The opening at a local join below is separate from join automation: it is the toolkit's own check, made only under `inbox.openOnLocalJoin`. A person typing it while a bundle waits on a delay or a checkpoint is not refused. **Never put `devtool inbox open` in a bundle.** Ask the owner to type it, or to turn on `inbox.openOnLocalJoin`.

The player who opened it, by typing or by a local join, is the **inbox operator**. Every request runs with that player as the sender and with that player's permissions, and a bundle it starts carries `caller=<operator> channel=inbox`.

**The inbox operator as the session's operator (from 1.12.0).** When a bundle the inbox's `run` started begins while a session is active and no operator is bound, the toolkit binds the inbox operator as the session's operator and writes `OPERATOR action=bound by=inbox`. It checks again right after each step of that bundle that started a session, such as `devtool session start`, so a bundle `devtool session start t`, `say ${operator.name}` names the inbox operator with no `session operator` step. An operator already bound is kept. A `devtool session operator` step replaces the binding as before (its `OPERATOR` record has `replaced=` and no `by`). The binding then lasts as any binding does: until the session stops or the player leaves, also after the bundle ends. Only the bundle the request started binds this way: a session started inside a bundle it runs nested gets no binding from it, and a bundle typed in chat or run from the [server inbox](#the-server-inbox-from-1120) binds nobody.

### Opening at a local join

With `inbox.openOnLocalJoin=true` (`B:openOnLocalJoin=true` under `inbox`; false by default) and `inbox.enabled=true`, the inbox opens without anyone typing `devtool inbox open` when the owner joins from this computer:

- **Single player**: the host's join, over the game's in-process connection. The host is the player whose name equals the world's owner ignoring case, as vanilla decides who has cheats: the owner is the launch name as typed, the player's name the account's own, so a development launch as `mahghuuuls` joining as `Mahghuuuls` is the host (from 1.6.0; 1.5.0 compared with case and stayed closed without a record). A LAN guest never opens it. The host must be allowed toolkit commands, which in single player means cheats on. The keys are read at every world opening, with the rest of the configuration.
- **Dedicated server**: an operator (level 2) whose client proves it shares the server's folder. When both keys are on as the server starts, it writes a fresh random secret into `config/devtool/local-join.secret`, and removes it at the stop. A client with the toolkit, 1.5.0 or later, reads that file from its own `config/devtool/`, so it finds it only when it runs from the same game folder as the server, as a development client and server sharing `run/` do. It sends the secret after the server's hello, only to a server at 1.5.0 or later that it reached over loopback, and the server accepts it only from a loopback connection. So join with `localhost` or `127.0.0.1`: a join by the computer's LAN address sends nothing, and nothing opens. The server reads the keys at start: turn them on, then restart it. `client.allowActions` is not needed for this.

The opening writes `INBOX action=opened reason=localJoin` with the `operator`. From then on it is exactly a typed opening: requests already waiting are refused `placedBeforeOpen`, `status.json` is written, requests run as that player, it closes when that player leaves, and a toolkit reconnect suspends it. When the inbox is already open, for this player or another, or suspended across a reconnect, nothing changes and nothing is recorded.

Refusals, as `INBOX action=refused` with the player as `operator`:

| `reason` | Meaning |
| --- | --- |
| `localJoinNotOperator` | A local join by a player who may not run toolkit commands: single player with cheats off, or a non-operator on a dedicated server. Written at each such join |
| `localJoinNotProven` | A client sent a secret that does not match, or not over loopback. Written once per player per server run |
| `localJoinOnlineMode` | With `inbox.localJoinOperator` on, a proven join to a server in online mode: no operator rights are given there (from 1.7.0) |
| `localJoinNotHost` | Single player: a player over the in-process connection whose name is not the world's owner, with `owner` naming it. Written at the join, from 1.6.0. Check the launch name: a player who is not the host by this rule usually has no cheats either, so a typed `devtool inbox open` is refused too |

Nothing is recorded when a key is off or when no secret arrived at all.

**Operator rights at a proven local join (from 1.7.0).** On a development dedicated server, the join still needs an operator. With `B:localJoinOperator=true` under `inbox` (besides `enabled` and `openOnLocalJoin`; off by default; `devtool reload` applies a change from the next join), a player whose join passes the proof above, and who is not in `ops.json` at any level, gets operator rights for that session, from the join's own name and UUID, at the server's `op-permission-level` as the `op` command gives them, before the inbox decision, so the inbox opens at that first join with nothing typed. The server writes `OP action=granted reason=localJoin` with `player` and `uuid`. A player already in `ops.json`, at any level, is left exactly as is (`OP action=kept`; if that level is below 2 the inbox is still refused `localJoinNotOperator`). The rights are taken back, with `OP action=revoked`, when that player leaves (`reason=logout`; a toolkit reconnect takes them back at the leave and the proven join that follows gives them again) or the server stops in order (`reason=serverStop`, as with `stop`). The toolkit writes each grant into its own list, `config/devtool/local-join-ops.json`, before giving it; when that list cannot be written or read, it gives nothing and logs an error. A server killed or crashed before its stop keeps the rights in `ops.json` until its next start with the toolkit, which takes them back before anyone joins (`reason=leftover`). It never removes a player it did not add, with two exceptions: an `op` given by hand to the same player while the toolkit's grant is active, or between a crash and the next start, is removed with it. When the list cannot be read, the rights given in the running server are still taken back from memory, and the file is left for you to look at. A join that fails the proof gets nothing (`localJoinNotProven`), and an online-mode server gives nothing, recorded at each such join as `localJoinOnlineMode` (one refusal for the join, not a second `localJoinNotOperator`). Single player never gives or takes back anything. Use it on a development server only: anyone who can run a game from that folder becomes an operator.

The dedicated-server case works only with a client and a server sharing one game folder, which means they also share `run/logs/`: the second process to start archives the first one's `latest.log`, and both then write into one file. Read [`latest.log` is not a stable identifier](#latestlog-is-not-a-stable-identifier) before you trust what that file holds.

### Writing a request

The folder is `run/config/devtool/inbox/`, on a dedicated server under the server's directory. While the inbox is open the toolkit reads it every 10 ticks, on the server thread. While it is closed, no request is read and no request, claim or result file is changed. The one exception is at server start: a `status.json` left behind by a crash or a killed process is deleted, since the inbox is closed.

1. Check that `status.json` exists. It is present exactly while the inbox is open, with `schemaVersion`, `open`, `operator`, `operatorUuid`, `world` (the save folder), `openedWorldTick` and `openedAtMillis`, and while suspended also `suspended`, `reason` and `resumeDeadlineMillis`. From 1.8.0 `operator` is the operator's current name after a reconnect. No file means closed or not started. A request written while it is suspended waits and runs after the return. In single player, while a screen pauses the game, a `paused.json` beside it says why nothing is read; see [A paused game](#a-paused-game).
2. Write the request to `<id>.tmp`, then rename it to `<id>.req`. The rename is mandatory: the toolkit reads only `.req` files, and on some systems a file written straight to its `.req` name can be claimed half-written.
3. Wait for `<id>.result.json`.

Rules:

- `<id>` is 1 to 64 letters, digits, `_`, `.` or `-`. Files named any other way are ignored.
- **Ids must be unique.** The toolkit claims a request by renaming `<id>.req` to `<id>.claimed` before reading it, so it runs at most once. A new `<id>.req` whose `<id>.claimed` is still in the folder is never run: it gets one `INBOX action=refused reason=duplicateId` record with the id and the request line, and **no result file**, since one would overwrite the earlier answer. Put a counter or a timestamp in every id.
- One request per file: one line of printable ASCII, at most 2,048 characters (512 up to 1.15.0). Only a key's name in double quotes may have other letters, in UTF-8 (from 1.17.0). A trailing line break is fine; a second line is not.
- A request placed before the inbox opened is never run. Opening claims every waiting `.req` and refuses it with `placedBeforeOpen`, each with a result file. Write requests after `status.json` appears.
- Requests waiting in one poll run in file-name order. A `reload` request ends that poll; the rest wait for the next one.
- The toolkit never deletes request, claim or result files. Tidy the folder yourself while the inbox is closed, or keep using new ids.

### What a request may say

| Line | Runs |
| --- | --- |
| `run <bundle> [quiet=true\|false]` | `devtool run <bundle>`. The name is 1 to 128 letters, digits, `_`, `.` or `-`. A run from the inbox is quiet; from 1.9.0 `quiet=false` makes it show its chat |
| `check <bundle>` | `devtool bundle check <bundle>` (from 1.15.0) |
| `reload` | `devtool reload` |
| `save` | `devtool save` |
| `mark <label>` | `devtool mark <label>` |
| `inspect ...` | `devtool inspect ...`, any form |
| `entities ...` | `devtool entities ...` |
| `nbt ...` | `devtool nbt ...` |
| `find ...` | `devtool find ...`, from 1.8.0 |
| `blocks snapshot\|compare\|count\|forget ...` | From 1.16.0: `devtool blocks ...`, answered when the work is over. Not `blocks update` |
| `phase start\|stop <name>`, `item snapshot\|compare ...` | From 1.16.0: `devtool phase ...` and `devtool item ...` |
| `screenshot <label> [delayTicks] [hide=chat\|hud\|toasts[,...]] [refuseInBlock=true]` | `devtool screenshot`, always to the inbox operator. No player argument. `hide` from 1.8.0, last; `toasts` and comma lists from 1.9.0; any other `hide=` value is `badArguments`. `refuseInBlock=true` from 1.17.0, after `hide`. From 1.15.0 the last words may be `wait=done [waitTicks=<1-1200>]`: the request is then answered when the picture is saved, with `file` and, from a 1.15.0 client, `screen`, or `failed` with the reason in `detail`. It waits 200 ticks after the picture's own delay unless `waitTicks` says otherwise. A client older than 1.10.0 cannot say when: the picture is asked, and the request fails with `devtool.screenshot.noReport` |
| `screenshots <label> <delayTicks> <player>[@...] ...` | `devtool screenshots` with the same words, answered when every picture is saved or has failed (from 1.15.0) |
| `tour <label> <place> ...`, `tour stop` | `devtool tour` with the same words; the tour is answered when it is over and the player is back (from 1.16.0) |
| `walk add ...`, `walk start <label> ...`, `walk stop` | `devtool walk` with the same words; with `wait=done` it is answered when the person has ended the tour (from 1.17.0) |
| A command of another mod | From 1.16.0, when a person put its name on `inbox.allowedCommands`. See [Commands of other mods](#commands-of-other-mods-in-the-inbox-from-1160) |
| `client for <player> <step>` | From 1.11.0: `devtool client for <player> ...`, any `client` line below sent to that online player's client instead of the operator's. A plain name of 1 to 16 letters, digits or `_`; a selector is `badArguments` |
| `client reconnect [awaySeconds] [logout]`, `client respawn`, `client close`, `client quit` | `devtool client ...`, for the inbox operator's own client. `awaySeconds` 0 to 60; `logout` last. Lower case only: `client Reconnect` is `badArguments`. `client quit` is answered `done` in the tick it runs; then the game closes and the inbox with it |
| `client select <0-8>`, `client use`, `client attack`, `client hold use\|attack <ticks>`, `client drop [all]`, `client inventory`, `client tooltip <0-40> [advanced] [shift] [ctrl] [alt]` | `devtool client ...`, a [player action](#player-actions) on the inbox operator's own client. Lower case only; `delay=`, `screenshot=`, `screenshotDelay=`, `screenshotHide=` (from 1.8.0) and, for a tooltip, `showTicks=` last; a select slot outside 0 to 8, a tooltip slot outside 0 to 40, ticks outside 1 to 1200, an option out of bounds, or `screenshotDelay` or `screenshotHide` without `screenshot` is `badArguments`. From 1.10.0 a request with `wait=`, `waitTicks=` or `expect=`, and `client await`, is accepted and then fails with `devtool.client.waitOutsideBundle`: a request is never inside a bundle, so put waiting steps in a bundle and `run` it. From 1.13.0 a request with `wait=started` or `wait=done` (with or without `waitTicks=`) on a step that takes it, `client respawn wait=done` and `client close wait=done` included, is no longer refused: it runs as a one-step run and is answered when its wait ends (see [Reading the answer](#reading-the-answer)). A request with only `wait=server` or `expect=`, without `wait=started` or `wait=done`, and `client await` are still refused that way (`expect=` together with `wait=done` runs and checks as in a bundle); `client await screen` alone or with only ticks is accepted and refused that way, `client await screen <class>` is `badArguments` |
| `client key <binding> press\|hold <ticks>\|release`, `client keys [prefix]`, `client use\|attack route=...`, `client look <yaw> <pitch> [over=<ticks>]`, `client face <selector\|uuid>`, `client face block <x> <y> <z> [face]`, `client view first\|back\|front`, `client focus lost\|gained`, from 1.12.0 `client camera` and `client hud on\|off`, from 1.13.0 `client focus gained force=true`, from 1.15.0 `client body <yaw> [of=<player>]`, from 1.17.0 `client distance <2-32>\|reset` | `devtool client ...`, an input step on the inbox operator's own client (from 1.9.0; see [Player actions](#player-actions) and the sections after it), checked as the typed command checks it. Out of bounds or malformed is `badArguments`; the same wait rule as above applies |
| `client screen`, `client click slot\|button\|at ...`, `client scroll <amount>`, `client tooltip container <slot>`, from 1.11.0 `client hover <x> <y> ...` (from 1.12.0 with `probe=true`), `client pointer park\|release`, `client type ...`, `client config <modid>` | `devtool client ...`, a screen step on the inbox operator's own client (from 1.9.0; see [Screens](#screens-from-190) and [The game's pointer, hover, and queued screen clicks](#the-games-pointer-hover-and-queued-screen-clicks-from-1110)), checked as the typed command checks it. Out of bounds or malformed is `badArguments`; the same wait rule as above applies |

A leading `/` is accepted. Nothing else is, except a listed command of another mod (see its row above): no vanilla command, no other toolkit command (`hold`, `dimension move` and `ride` included: put them in a bundle and `run` it), no `devtool` or `att` prefix. Anything that changes the world goes in a bundle you wrote, which the owner can read, and the inbox starts it with `run`.

Refusals, on both the `INBOX` record and the result file:

| `reason` | Meaning |
| --- | --- |
| `verbNotAllowed` | The first word is not in the table above, `devtool` included. A line that starts with `devtool` or `/devtool` gets a `detail` with the same line without the root, such as `use:client respawn` for `devtool client respawn` (that line is then checked like any other, so it may be refused in turn), in its result file and its `INBOX action=refused` record |
| `badArguments` | The verb is allowed but its arguments are not, such as `run` with two words, `reload` with one, a screenshot delay over 600, or `client reconnect 99`. From 1.16.0 its `detail` always says what was wrong or, as `use: <form>`, the accepted form, such as `use: client select <0-8>`. From 1.12.0, on the [server inbox](#the-server-inbox-from-1120) only, also a line that needs a player, with `detail=needsPlayer` |
| `malformed` | Empty, more than one line, not printable ASCII (but for a key's name in quotes), over 2,048 characters, or a file over 4096 bytes |
| `placedBeforeOpen` | Already waiting when the inbox opened |
| `operatorLeft` | The inbox operator is no longer online. The inbox closes too |
| `duplicateId` | The id was already claimed. Record only, no result file |
| `gameCommand` | From 1.16.0: the word is on `inbox.allowedCommands`, and is a command of the game or of Forge, or has the name of one |
| `unknownCommand` | From 1.16.0: the word is on `inbox.allowedCommands`, and no command has that name |
| `noHandler` | The toolkit's request handler is not installed yet. Cannot happen once the mod has started; said rather than dropped |

An accepted request can still fail, with `outcome=failed`: `rootShadowed` when another mod has taken both `devtool` and `att`, so the toolkit will not hand your request to that mod's command; or the name of an exception that escaped while it ran.

### Reading the answer

Every claimed request, except a reused id, gets exactly one `<id>.result.json`. It is written under a temporary name and then moved, so you never read half a file. From 1.17.0 an answer is not lost when another program (a virus scanner, or a reader of yours) holds the file for a moment: the toolkit tries again for up to 10 seconds while the game goes on, and so for `status.json`, result files, snapshot files, `paused.json` and clip files. When it gives up, one `ERROR` record names the file. A closing game or stopping server tries for 2 more seconds; a closing game first writes one `ERROR` record for each file still held (`still held by another program while the game closes, so it may be missing`), so look for the file itself then. A request file that is held is taken at a later look; after 10 seconds one record says so (`INBOX action=waiting`, or `MENU_STEP action=waiting` for the client inbox, with `reason=fileHeld`), and it still runs once when it is let go. Close a file as soon as you have read it. Fields:

- `schemaVersion`, `id`, `request` (the line), `verb`. A `malformed` request has no `verb`, and one whose file was unreadable or over 4096 bytes has no `request` either
- `outcome`: `done`, `failed` or `refused`
- `reason` when not `done`: a refusal reason above, or `commandFailed` (the command's message is in `detail`), `runNotStarted`, `bundleFailed`, `senderLost`, `serverStopped`, `rootShadowed`, or the name of an exception that escaped. A `run` whose bundle never started, because the bundle does not exist or a scenario checkpoint refused it, is `commandFailed` with the reason in `detail`. `runNotStarted` means the command reported success but no run began, as when another mod cancelled it
- for `run`: `bundle`, `hash`, `executed`, `failed`, `tolerated`, from 1.10.0 `toleratedBuiltIn` and `toleratedDeclared`, `total`, `stoppedEarly` and `durationTicks`, the same values as `BUNDLE_END`; `senderLost` when the operator disconnected mid-run; from 1.11.0 `stopKey=devtool.bundle.operatorDied` when the operator died and the bundle stopped; `discardedOnServerStop` when the server stopped first; `firstFailure`, the failing key or message of the first command that failed, when one did. For a vanilla command it is often the translation key, such as `commands.fill.failed`. From 1.9.0, `detail` when that first failure names a step to run first (an unbound placeholder): the key, then the step. From 1.6.0, `resultFile` (the file name in `results/`) when the bundle has `"result": true` and its file was written; the file is on disk before this answer appears, or was given up with an `ERROR` record
- `failureText` when a command failed (from 1.17.0): the failure as a person reads it in the chat, its values filled in, such as `The number you have entered (99) is too big, it must be at most 64`. One line, at most 500 characters. The words follow the game's language and mods change them, so show it to a person but compare the key

From 1.13.0 a `client` step with `wait=started` or `wait=done` is answered when its wait ends, like a `run`: `done` when the step passed, otherwise `failed` with `reason` `commandFailed` (or `senderLost`, `serverStopped`), the step's failure key in `key` (such as `devtool.client.actionFailed` or `devtool.wait.timeout`) and its detail in `detail`; both carry `waited=true` and `durationTicks`. Its run is recorded as the bundle `inbox-request-<id>`, may go on with the operator dead (so `client respawn wait=done` after a death works), and does not stop with `devtool.bundle.operatorDied`. When it cannot start at all, the answer is `failed reason=commandFailed` with the cause in `detail`. Read the step's own `CLIENT_ACTION` and `AWAIT` records for what the client did; do not rely on where the answer file falls among them in time. From 1.15.0 the answer to a client step without `wait=started` or `wait=done` has `clientReport=notWaited`: `done` then says only that the step was sent.

A `run` is answered when its bundle **ends**, not when it starts, so a bundle with a long checkpoint answers late. It is `done` only when the run finished with `failed=0`. Every other verb is answered in the tick it ran, except a waited `client` step (above), answered when its wait ends, from 1.15.0 `screenshots` and `screenshot ... wait=done`, answered when their pictures are saved or have failed, and from 1.16.0 `blocks` and `tour`, answered when they are over. From 1.10.0 every other verb also runs quietly: its replies stay out of the chat, and a failure shows as one red line `[DevToolkit] Inbox request '<verb>' failed: <key>`, a `client` request named with its step (`'client close'`) (see Quiet mode in [Writing a bundle](#writing-a-bundle)). A waited `client` step runs quietly as its one-step run, and its failure line names that run (`Bundle 'inbox-request-<id>'`), as a quiet bundle's does.

The log tells the same story: `INBOX action=claimed`, then `refused`, or the command's own records followed by `INBOX action=dispatched` (or `failed`). When a command fails, the `INBOX action=failed` record's `reason` is the command's own message, while the result file says `reason=commandFailed` and puts that message in `detail`; for a refused client step both are its key alone (`devtool.client.notAllowed`), and the `ERROR` record names the player. The result file is a convenience; the log is the authority.

### Commands of other mods in the inbox (from 1.16.0)

A person can let both inboxes run commands of other mods. The names go in `devtool.cfg` under `inbox`, one on each line; the list is empty by default and is read at the server's start and at `devtool reload`:

```
S:allowedCommands <
    ast
 >
```

Then a request such as `ast build hut 10 70 10` runs that command once, with the rights of the inbox: its operator's, or the server's in the server inbox. The words after the name reach the command as you wrote them. `status.json` lists in `allowedCommands` what a request can run now.

The answer is `done`, or `failed` with `reason=commandFailed` and the failure's `key` and `detail` (`commands.generic.permission` when the asker may not use the command). It adds `replies`, the lines the command said to its asker while it ran, without colours: at most 200 lines of 500 characters, and `repliesLeftOut` counts the rest. The asker still sees every line. The `INBOX` records of such a request have `allowedCommand=true`.

- **Refused, and nothing runs:** `verbNotAllowed` for a name that is not on the list; `gameCommand` for a command of the game or of Forge, or any command with the name of one, also when a mod has replaced it; `unknownCommand` for a listed name that no command has. `devtool` and `att` never run this way, and a word of the inbox itself, such as `mark`, stays the inbox's.
- When the list is read, one `ERROR` record names its entries that never run anything, each with the reason (`op (gameCommand), gone (unknownCommand), mark (inboxWord)`).
- **A listed command can do all that its mod lets it do**, also run other commands. The list protects against mistakes. It does not stop a program that can change files, since that program can change the list too. As an agent, ask the person before you add a name.
- Lines that a command sends after it ended, from a later tick, are not in `replies`. Wait for its effect in a bundle, or read the log.
- In the server inbox the asker is a sender that speaks for the server. A command that insists on a player fails there, as at the console. When such a command succeeds, the game may tell the operators and write a line to the log, as it does for a player's command: the rule `sendCommandFeedback` decides about the operators, `logAdminCommands` about the log.
- **Empty `replies` do not prove that a command said nothing.** With the game rule `sendCommandFeedback false`, what a command says through the game's own notice (`notifyCommandListener`) reaches no asker, in both inboxes.
- Write a name as you type it in chat. Some mods have names with a slash of their own: list `//wand` and send `//wand`.

### A paused game

**In single player a paused game reads nothing.** The game pauses when its window loses focus or a screen that pauses it is open (a book, the pause menu, many mods' own screens; not the inventory), and a paused single-player game runs no ticks, so a request written then gets no answer and no record until it resumes. `client.noPauseOnLostFocus` turns the focus pause off, but only together with `client.applyOnJoin=true`, and only from the next game launch if the first world join has already happened.

**The pause note (from 1.8.0).** While a screen pauses a single-player game, the client keeps `config/devtool/inbox/paused.json` with `schemaVersion`, `paused` (true), `screen` (the open screen's class), `sinceMillis` (wall-clock milliseconds) and `worldTick` (the last world tick the client saw). It is written when the pause starts or another screen takes over the pause, and removed when the game runs again, when the world is left, at every world entry and at launch, so a note from a game closed or crashed while paused does not outlive it. It is written only when the inbox folder already exists; from 1.14.0 also in `server-inbox/`, when that folder exists, since the pause stops the server inbox of a single-player world as well. A client of a dedicated server never writes it, since its game never pauses this way. So when a request has no answer, check `paused.json` first: its `screen` names what the person has to close, since no inbox request, `client close` included, runs until the game does. A focus pause shows as the pause menu's screen. The [client request channel](#the-client-request-channel) says the same in its `inWorld` refusal.


### The server inbox (from 1.12.0)

With `inbox.serverInbox=true` (`B:serverInbox=true` under `inbox`; false by default), a **dedicated** server opens a second inbox when it starts. It runs each request as the server, as if typed at the server console, so it works with no player online. Use it on a development or test server only. Whoever can write into its folder runs the inbox's lines as the server, and its `run` starts any bundle in the bundles folder with the server's full permissions, every command included, whatever `BUNDLE_START` says in `permissionLevel` (that is the level the toolkit itself checked, always 2).

- **When it opens.** Only on a dedicated server, once the server has started and loaded its worlds, writing `INBOX action=opened operator=server inbox=server`. The key is read then: turn it on, then restart the server. It needs neither `inbox.enabled` nor anyone typing `devtool inbox open`, and it never opens or closes the command inbox; both can be open at once. **On an integrated server (single player, opened to LAN or not) this key alone does nothing**: each world opening writes one `INBOX action=refused reason=integratedServer inbox=server` and opens nothing.
- **In single player (from 1.14.0)** it has a key of its own, `inbox.serverInboxSinglePlayer=true` (`B:serverInboxSinglePlayer=true` under `inbox`; false by default), read each time a world starts; it does nothing on a dedicated server. The world then opens the server inbox at its start, with `world=singlePlayer` on the `opened` record, and everything below holds. Its bundles run as the server, so they run while a mod cancels the host's commands, and while the host is dead. Address the host's client with `client for <player> <step>`. Opening the world to LAN closes it, `INBOX action=closed reason=openedToLan`, until a world is opened again; a run it started goes on. While the game is paused nothing is read: look for `paused.json` in its folder (see [A paused game](#a-paused-game)).
- **How long.** It stays open while the server runs, whoever joins or leaves (a single-player world's also closes at LAN, as above), and closes at the stop with `INBOX action=closed reason=serverStopped inbox=server`.
- **The folder** is `run/config/devtool/server-inbox/`, under the server's directory, beside `inbox/`. It has the command inbox's file rules: write `<id>.tmp`, rename it to `<id>.req`, wait for `<id>.result.json`; unique ids; one line; file-name order; requests already waiting when it opens are refused `placedBeforeOpen`. It is a local folder only: the toolkit opens no network port for it.
- **`status.json`** is there while it is open, as the command inbox's but with `operator` set to `server` and no `operatorUuid`. It is deleted at the stop, and a stale one is deleted at the next start when the server inbox does not open.
- **Records.** Every `INBOX` record about it has `inbox=server` and `operator=server`, with no `operatorUuid`; the command inbox's records have `inbox=player`.
- **What runs.** The command inbox's lines and nothing else (from 1.16.0 also [listed commands of other mods](#commands-of-other-mods-in-the-inbox-from-1160)): no vanilla or other command, so put a game rule change in a bundle and `run` it. Each line runs with the server as sender. A bundle it starts records `caller=Server channel=inbox` and has no operator: nothing is bound, and a step that needs an operator or a player fails as it does from the console. Its `BUNDLE_START` and `BUNDLE_END`, and its result file, add `inbox=server`, so its `requestId` is read against this folder rather than `inbox/`. Lines other than `run` run quietly. A failure line, also the late one of a `client for` step whose client refuses or fails it after the answer, goes to the server's log, never to that player's chat.
- **`screenshots <label> <delayTicks> <player> ...`** (from 1.15.0) names its players, so it runs.
- **`tour ... player=<name>`** (from 1.16.0) runs when it names its player; without one it fails with `devtool.tour.playerRequired`.
- **Lines that need a player** are refused at once, before anything runs, with `reason=badArguments` and `detail=needsPlayer`, on the `INBOX action=refused` record and in the result file: `screenshot` (its inbox form names no player) and every `client` line for the sender's own client (`client reconnect`, `respawn`, `close`, `quit`, the player actions, the input and screen steps, `client await`). `client for <player> <step>` names its player and runs.

**Example: a bundle while the host is dead, in single player.** Set `B:serverInboxSinglePlayer=true` under `inbox`, open the world, wait for `status.json` in `server-inbox/`, and write the request `run after_death` there. The bundle names the player, since `@s` is the server:

```json
"after_death": {
  "commands": [
    "kill Developer",
    { "command": "devtool inspect player Developer", "delayTicks": 40 },
    "devtool client for Developer respawn wait=done"
  ]
}
```

**Why not vanilla RCON.** In vanilla 1.12.2 each RCON connection handles one packet: every `continue` in `RConThreadClient.run` passes through a `finally` block that closes the socket and sets it to null, so the login is answered and the next read, of the command, fails on the null socket with a `NullPointerException`. The command is never read. Whether Cleanroom fixes this is not verified. `devtool run` also refuses a call from RCON's own thread. On a server with no player, use the server inbox or the server console.

## The client request channel

At the title screen no server runs, so neither the command inbox nor a client action can reach the game. The client request channel covers that: the client itself reads request files from a folder of its own and takes one of its steps. Create a single-player world, open a save (answering the questions it asks, when told to), connect to a server on this computer or the local network, or quit the game; and from 1.9.0 describe or picture the menu on screen, show a mod's entry in the Mods list, and, in a world, close a screen that pauses single player. From 1.11.0 it also holds the pointer over a point of the menu on show, parks it, clicks and types there, opens a mod's config screen, and quits from inside a world; while a screen pauses single player it does the same in that screen, except the config screen. From 1.15.0 it leaves a world to the title screen.

It is off unless the client's own `devtool.cfg` says `client.requestChannel=true` (`B:requestChannel=true` under `client`; false by default). With the key on it listens from game start, with no click. The key is read from the configuration the client holds, which changes at game start and, in single player, at every world opening and `devtool reload`. After changing it at the title screen, restart the game.

The steps call the functions the menus call; they do not press screens, and they are not gameplay. A world opened by a step behaves as one opened by hand: the server writes its `WORLD` and `RELOAD trigger=serverStart` records, the command inbox opens at a local join or when a person types it, client defaults apply at the first join of the launch, and a later `client reconnect` comes back to it.

### Writing a request

The folder is `run/config/devtool/client-inbox/`, under the **client's** game directory, beside the command inbox's folder. The file protocol is the command inbox's, so any program that writes command inbox requests can write these too, pointed at this folder:

1. Wait for `status.json` with `listening: true` and a `startedAtMillis` later than the moment you started the launch. Write the first request only then: a request written earlier, while the file is missing or still the previous launch's, is refused `placedBeforeStart` at the first read.
2. Write the request to `<id>.tmp`, then rename it to `<id>.req`.
3. Wait for `<id>.result.json`.

Rules:

- `<id>` is 1 to 64 letters, digits, `_`, `.` or `-`. Files named any other way are ignored.
- **Ids must be unique.** The client claims a request by renaming it to `<id>.claimed`. A new `<id>.req` whose `<id>.claimed` is still there is never run: it gets one `MENU_STEP action=refused reason=duplicateId` record, said once per launch for that id, and no result file, since one would overwrite the earlier answer. The `.req` stays in the folder. This holds for a reused id already waiting when the game starts as well: it is not refused `placedBeforeStart`, gets no result file, and is reported `duplicateId` once, at that first read. Since files are never deleted, the old `<id>.result.json` is still there, so a loop waiting for that file returns at once with the earlier answer. Put a counter or a timestamp in every id, unique across launches, not only within one.
- One request per file: one line of printable ASCII, at most 512 characters, in a file of at most 4096 bytes. A trailing line break is fine. The step word may be in any case; option names and values are written exactly as below.
- The client reads the folder every 10 client ticks, on the client thread, from the title screen on.
- **Requests already waiting at the first read of a launch were placed before it.** Each one with a new id is claimed and refused `placedBeforeStart`, with a result file; one with a reused id only gets its `duplicateId` record. The same happens when the key is turned back on during a launch.
- **One step at a time.** Requests waiting in one read are taken in file-name order, and once one starts a step, the rest of that read are refused `busy`. Write the next request after the previous one's result.
- The toolkit never deletes request, claim or result files.

**`status.json`** holds `schemaVersion`, `listening` (true) and `startedAtMillis`, the launch's start of listening in wall-clock milliseconds. It is written at the first read of each launch, after the leftover requests are refused, and again when the key is turned back on. It is deleted when the key is turned off, and by a `quit` through this channel. It is **not** deleted by `devtool client quit`, a crash or a closed window, so a file from an earlier launch may still be there until this launch's first read deletes and rewrites it. Wait for a `startedAtMillis` later than the moment you asked for the launch, or different from the one you saw before it. A request written against the old file is refused `placedBeforeStart`.

### When a step runs

A step begins only at a menu: no world, no integrated server, no connection, and a menu screen. The "Disconnected" screen counts as a menu, since it stays until someone clicks. The connecting and loading screens do not, and neither does Forge's old-save confirmation. While the client ticks, every request is claimed and answered at once:

- `inWorld` while a world is open, for every request but `close`, from 1.11.0 `quit`, from 1.15.0 `leave`, and from 1.11.0, while single player is paused, the screen steps (see [On a paused screen](#on-a-paused-screen-from-1110)). In a world, use the command inbox, `client reconnect` included. From 1.8.0 the refusal carries `detail` `paused=<true|false>`, followed by ` screen=<class>` when a screen is open, so a `paused=true` says why a command-inbox request is not being answered (see [A paused game](#a-paused-game)).
- `busy` while another step is under way, while a toolkit reconnect or quit is under way, or while the client is not at a menu: connecting, loading, or Forge's old-save confirmation waiting for a click (`screen` and `screenshot` are taken there too, since the game keeps drawing it). From 1.11.0 a `quit` in a world is also `busy` while a connecting, loading or terrain screen is open, as right after a join: send it again.

While one of Forge's startup questions or notices is on screen, the client does not tick at all, and nothing is read or answered until someone clicks. See [Forge's startup questions](#forges-startup-questions).

#### On a paused screen (from 1.11.0)

While a single-player world is open and a screen pauses it (the pause menu, Forge's config screen, a mod's screen that pauses, which the [pause note](#a-paused-game) names), no bundle step and no command inbox request runs, so the channel takes the screen steps on that screen: `screen`, `hover`, `pointer`, `type`, `click` and `screenshot`, with the same words, records and refusals as at a menu, through the same code. Their answers, and their `MENU_STEP` records, add `paused=true`. One step at a time, as at a menu: another request while one runs is `busy`. Every other request is still answered `inWorld` there (`create`, `open`, `connect`, `mods`, `config`), and `close` and `quit` work as they always do in a world. Without a pause, or on a dedicated server, whose game never pauses, the screen steps are answered `inWorld`: use the command inbox's `client` steps. A step that closes the pausing screen (Done, Esc typed, `click` on a button that closes it) lets the game run again, and the next request is answered `inWorld` unless another screen pauses it. A `click` on the pause menu's Save and Quit or Disconnect runs the game's own leave, not the toolkit's tracked one, with no `leftWorld` or `saved` in its answer: leave a world with the channel's `quit` or `client quit`.

### What a request may say

| Line | Does |
| --- | --- |
| `create <name> [option=value ...]` | Creates a single-player world with the settings the Create New World screen offers, and opens it |
| `open <folder>` | Opens an existing save in `saves/`, the way the world list does |
| `connect <host[:port]> [retries=<1-5>]` | Joins a server on this computer or the local network. From 1.16.0 `retries=` tries again, 2 seconds later and up to that many times more, but only when the login got no answer (a new server or client sometimes stays silent on the first join). A refused connection, a kick or a mod mismatch fails at once |
| `quit` | Writes its result and record, then closes the game; from 1.11.0 also in a world, which it leaves first |
| `leave` | From 1.15.0, only in a world: leaves it and shows the title screen, and the game stays open |
| `open <folder> onQuestion=report\|confirm\|cancel` | From 1.9.0: what to do when the world asks a question as it opens. See [Forge's startup questions](#forges-startup-questions) |
| `screen` | From 1.9.0: describes the screen on show, as `client screen` does, with the records carrying the request's `id` |
| `hover <x> <y> [option=value ...]` | From 1.11.0: holds the game's pointer over a point of the menu on show, as `client hover` does, with the records carrying the request's `id` |
| `pointer park\|release` | From 1.11.0: parks the game's pointer or gives it back, as `client pointer` does |
| `click slot\|button\|at ...` | From 1.11.0: clicks the menu on show, as `client click` does, with the same words, routes, records and refusals, without `delay`, `screenshot` or a wait |
| `type <text>` or `type key=<name> [times=<n>]` | From 1.11.0: types into the menu on show, as `client type` does, without `delay`, `screenshot` or a wait: a `wait=` or `waitTicks=` word is refused `badArguments` rather than typed |
| `config <modid>` | From 1.11.0: opens the mod's config screen over the menu on show, as `client config` does |
| `screenshot <label> [hide=chat\|hud\|toasts[,...]]` | From 1.9.0: saves a picture of the menu on show |
| `mods <modId> [screenshot=<label>] [hide=...]` | From 1.9.0, at the title screen: shows that mod's entry in the Mods list, pictures it when asked, and goes back to the title screen |
| `close <screen class>` | From 1.9.0, in a world, only while single player is paused: Esc on the open screen |

Nothing else: no other menu, button or screen, and no command text.

**`create`.** The name is 1 to 32 letters, digits, `_` or `-`, and is also the save folder, except a name Windows reserves for a device, such as `CON`, which becomes `_CON_` as the screen makes it. The request is refused `exists` when any entry of that folder name is in `saves/`, readable or not: a create never replaces a save, and never picks another folder for you. Options, each at most once:

| Option | Values | Default |
| --- | --- | --- |
| `seed` | Text up to 32 characters, no spaces. A whole number is the seed itself; other text is hashed as the screen does. `0` is random | random |
| `type` | `default`, `flat`, `largeBiomes`, `amplified` | `default` |
| `flat` | A flat-world layer string, only with `type=flat` | Classic Flat |
| `structures` | `true` or `false` | `true` |
| `cheats` | `true` or `false` | `true` |
| `mode` | `survival`, `creative`, `adventure`, `spectator` | `creative` |
| `bonusChest` | `true` or `false` | `false` |

The game falls back silently on a bad value, so every value is checked before anything happens. The `flat` string has the 1.12.2 shape `3;<layers>;<biome>;<features>`:

- layers, bottom first, comma separated, each `[count*]namespace:block[:meta]`, such as `2*minecraft:dirt`. Meta is 0 to 15, the total height at most 256, and every block must be known to the game.
- the biome, a numeric id the game knows; 1 is plains.
- features, comma separated, from the 1.12.2 set: `village`, `biome_1` (temples), `mineshaft`, `stronghold`, `oceanmonument`, `lake`, `lava_lake`, `dungeon`, `decoration`. Each takes at most one parameter, as `village(size=2)`, because the request line cannot hold the space vanilla puts between two. The features part may be empty.

For example `flat=3;minecraft:bedrock,3*minecraft:stone,minecraft:grass;1;decoration`. `type=flat` without `flat` is Classic Flat: bedrock, two dirt, grass, plains, villages. With `structures=false`, a flat world loses its structure features (`village`, `biome_1`, `mineshaft`, `stronghold`, `oceanmonument`) while lakes, dungeons and decoration stay; any other type generates no structures, as the screen's button does.

A bad option is refused `badArguments` before anything is created, with `detail` naming the problem: `notNameValue:<word>`, `unknownOption:<name>`, `repeatedOption:<name>`, `seedTooLong`, `unknownType:<value>`, `unknownMode:<value>`, `notBoolean:<name>`, `flatWithoutTypeFlat`, `flatShape`, `flatNoLayers`, `flatLayer:<layer>`, `flatTooHigh`, `flatBiome:<value>`, `flatFeature:<feature>`, `unknownBlock:<id>`, `unknownBiome:<id>`. A bad name is `badArguments` with the accepted form (`use: create <name ...>`) as its `detail`; before 1.16.0 it had none.

**`open`.** The folder is the rest of the line: letters, digits, `_` and `-`, with single spaces between words, as in `open New World`, at most 64 characters. The name must match the folder's exactly, case included, even on Windows: `open new world` is `notFound` for a folder `New World`. Refused `notFound` when `saves/` holds no loadable save of that name, `newerVersion` when the save is from a newer Minecraft version.

**`connect`.** `host`, `host:port` or `[v6]:port`; the port is 1 to 65535, default 25565. The host is resolved once, and every address it resolves to must be local: loopback, private IPv4 (`10/8`, `172.16/12`, `192.168/16`), link-local, or IPv6 unique-local (`fc00::/7`). Never `0.0.0.0`, `::`, `100.64.0.0/10` (carrier networks and Tailscale use it to reach other machines), Tailscale's `fd7a:115c:a1e0::/48`, multicast, or anything public: those are refused `notLocal`, and nothing connects. A name that does not resolve is `unknownHost`. The client then connects to the resolved number, so no later DNS or SRV lookup can change the target. The lookup runs on the client thread, so a slow name server holds the game while it runs; `localhost` or a number avoids that.

**`quit`.** Writes `MENU_STEP action=done` and the result file, deletes `status.json`, and closes the game. Requests after it in the same read stay unread, and the next launch refuses them `placedBeforeStart`. From 1.11.0 the answer has `leftWorld=false` at a menu.

**`leave` (from 1.15.0).** Leaves the open world or server the same way as a `quit` in a world, described below, about one second slower, and ends at the title screen with the game open: `MENU_STEP action=started`, then `done` with `leftWorld=true`, `saved`, `paused` and `screen`, the class of the screen now open. Then `open`, `create` or `connect` starts the next one, so one launch can test several worlds. `status.json` stays, with its `startedAtMillis`. Without a world it is refused `notInWorld`. It fails `leaveTimeout` as a `quit` does, and `leaveFailed` when a world is still loaded or no screen could be shown; the game stays open. An error after the world was gone is `done` with `saved=false` and `detail`.

From 1.11.0 `quit` is also taken while a world is open: `MENU_STEP action=started` (with `paused`), then the client leaves the world as `client quit` does (the same short wait, the connection no longer read and the packets already received handled; a remote server gets the quitting message, a single-player world is saved while its server stops, without the quitting message first). After the unload the title screen is shown, as the pause menu's Disconnect shows a menu, so the game is out of play. Only then is the answer written: `done` with `leftWorld`, `saved` and `paused`; then `status.json` is deleted and the game closes. `saved=true` proves only that the integrated server reports stopped after the unload: the game marks it stopped once its stop has run, also when the save inside it threw, so read the save's `level.dat` time or the server's log when the save itself matters. From single player, `saved=false` means the unload threw, with the exception in `detail` and an `ERROR` record; `leftWorld` then says whether the client still had a world loaded (`false`), and the game closes all the same, its own exit unloading what is left. From a remote server, whose world is the server's, `saved` is always `notApplicable`: with no `detail` when the unload went through, and with the exception in `detail` and an `ERROR` record when it threw. `saved=notApplicable` with no `detail` also when the world had already been left by another route. When the title screen itself throws after the unload, the answer still comes, with `menu:<exception>` added to `detail` and an `ERROR` record, and the game closes. `leftWorld=true` means the client had no world after the leave. When the stages before the world is unloaded (the wait, the reading stopped, the packets handled) have not finished within 60 seconds, the quit ends `failed reason=leaveTimeout` with `leftWorld=false` and `waitedMs`, and the game stays open. The unload itself is not bounded: it holds the client until the single-player server has stopped, and a hang there leaves no answer at all, so give up on a deadline of your own. While a world is being joined it is `busy` (see above); while the toolkit's own reconnect or `client quit` is under way, too. The other requests are still answered `inWorld` in a world.

**`screen`.** Writes `SCREEN_INFO`, `SCREEN_BUTTON` and `SCREEN_SLOT` as in [Screens](#screens-from-190), each with the request's `id` as `requestId` (from 1.14.0; a button's `id` is the button's own, which older versions overwrote with the request's), and answers `done` at once with `screen`, `container`, `buttons`, `slots` and `listed`. At the title screen it lists the main menu's buttons with their labels.

**`screenshot`.** The label follows the screenshot command's rules (1 to 48 letters, digits, `_` or `-`); `hide` takes the same set. The file is `screenshots/<label>-<millis>.png`, numbered by the wall clock at the request, since no world tick runs at a menu. The client writes its `SCREENSHOT side=CLIENT` record with `screen` and answers once the picture is saved: `done` with `file` and `screen`, or `failed` with the `SCREENSHOT` record's reason. While one of Forge's startup questions shows, the game draws no frame of it, and no client tick runs, so nothing is read: a `screenshot` written then waits unread until the question is answered, and is then taken like any other request (see [Forge's startup questions](#forges-startup-questions)). On the old-save confirmation, which the game keeps drawing, it is taken.

**`mods`.** Refused `notFound` when no loaded mod has exactly that id, before anything opens, and `notTitleScreen` anywhere but the title screen. It opens the Mods list as the title screen's button does, then works with the list that really opened: Forge's, or Cleanroom's own, which Cleanroom puts in its place (shown on Cleanroom 0.7.14: the toolkit's entry with its version and logo). It selects the mod's entry the way the list's own selection does, scrolls the entry into view, waits two frames so the details (name, version, logo) are drawn, takes the picture when `screenshot=` is given, and goes back to the title screen. It answers `done` with `modId`, `name` and `version` as the list shows them, `screen` (the list's class) and `file`. It fails `hidden` when the list does not show the entry, with `filter` naming why where it can be read (Cleanroom's kept search as `query:<text>` and its options such as `hideLibraries` or `favouritesOnly`, or `none`; on Forge's list `childOf:<parent>` for a mod listed under its parent, or `notListed`), `unsupportedList` (with `detail`) when the list is neither or its fields are not as expected, `listClosed` when the list was closed or replaced before the picture, and `timeout` when it is not finished within 60 seconds; on every failure it first goes back to the title screen when the list is still open, so the next request finds the title screen. It never changes the list's filters or favourites; Cleanroom itself writes its favourites file whenever its list opens.

**`close`.** Taken only in a world, and only while single player is paused (the [pause note](#a-paused-game) exists): the open screen's class, or one of its superclasses, must be the one named, and the toolkit types Esc into the screen's own key handler, as a person's key, then answers `done` with `screen` (before) and `showing` (after). Refused `notPaused` when the game is not paused or no world is open, with `detail` as for `inWorld`; `confirmScreen` for a screen that asks a person to decide (a yes-or-no screen and its subclasses, one of Forge's questions or notices, Forge's backup failure screen), which is left open; `screenMismatch` for another screen; `routeUnavailable` with `detail` when the screen's key handler cannot be found in the running game. In a world that is not paused, use the command inbox's `client close`.

### Reading the answer

Every claimed request gets exactly one `<id>.result.json`, written under a temporary name and then moved. Fields:

- `schemaVersion`, `id`, `request` (the line; absent when the file was unreadable or over 4096 bytes, cut to 80 characters for a `malformed` one), `step` (absent for `verbNotAllowed`, when the line named none of the steps above, and for `malformed`)
- `outcome`: `done`, `failed` or `refused`
- `reason` when not `done`, `detail` for a `create` refused over its options and, from 1.8.0, for an `inWorld` refusal, `folder` for `create` and `open` on `done` and `failed`
- from 1.9.0, as each request gives them: `question` and `text` (an `open` that met a question), `screen`, `showing`, `container`, `buttons`, `slots`, `listed`, `file`, `modId`, `name`, `version`, `filter`, `detail`
- from 1.11.0: for `quit`, `leftWorld`, `saved` and `paused`, and `waitedMs` on a `leaveTimeout`; for `hover`, `pointer`, `click` and `type`, `screen` (the screen open when the step began), `showing` (the screen open after it, when there is one) and the fields of the step's own record, such as `typed` and `fieldText` after a `type`; for `config`, `screen` (the screen it opened over, such as the title screen), `showing` (the config screen, or the screen a mod put in its place), `modid`, and `closedContainer` and `detail` when they apply. A `config` answer has no `parent`: the `CONFIG_SCREEN` record names the config screen's class as `screen` and the screen before it as `parent`
- from 1.13.0: a `click` refused `noButton` adds `present` and, when a button matched, `visible`, `enabled` and `matches`, as in a world; other refusals carry only `reason`, `detail` and `paused`.

Refusals, answered at once:

| `reason` | Meaning |
| --- | --- |
| `verbNotAllowed` | The first word is not one of the steps above |
| `badArguments` | The step is allowed but its arguments are not, such as `quit now`, a bad name, option, folder or address. From 1.16.0 its `detail` always says what was wrong or, as `use: <form>`, the accepted form |
| `malformed` | Empty, more than one line, not printable ASCII, over 512 characters, or a file over 4096 bytes |
| `placedBeforeStart` | Already waiting at the first read of this launch |
| `inWorld` | A world is open. From 1.8.0 with `detail` `paused=<true\|false>[ screen=<class>]` |
| `busy` | A step, a toolkit reconnect or a quit is under way, or the client is not at a menu; from 1.11.0 a `quit` in a world while a world is being joined |
| `noScreen`, `noMod`, `noConfigScreen`, `routeUnavailable`, `noSlot`, `itemNotFound`, `severalSlots`, `noButton`, `buttonDisabled`, `ambiguousButton`, `screenChanged` | From 1.11.0, `click`, `type` and `config`, as for `client click`, `client type` and `client config` |
| `exists` | `create`: an entry of that folder name is in `saves/` |
| `notFound`, `newerVersion` | `open`: no such save, or a save from a newer version |
| `notLocal`, `unknownHost` | `connect`: an address that is not local, or a name that does not resolve |
| `duplicateId` | The id was already claimed. Record only, once per launch per id, no result file |
| `notPaused`, `confirmScreen`, `screenMismatch` | `close`: the game is not paused, the screen asks a person, or another screen is open |
| `routeUnavailable` | `close`: the screen's key handler cannot be found in the running game, with `detail` |
| `notFound`, `notTitleScreen` | `mods`: no loaded mod of that id, or not at the title screen |

A step that started is answered `done` once the player is in the expected world: for `create` and `open`, the single-player world of that folder; for `connect`, the server it connected to. From 1.13.0 the client answers `done` only once it has a world and a player and no joining screen (connecting, downloading terrain) is open, within the step's own time limit (`timeout` below). Otherwise `failed`:

| `reason` | Meaning |
| --- | --- |
| `connectFailed`, `loadFailed` | The "Disconnected" screen appeared, for a connect or a world. From 1.10.0 the record and the result file add the screen's `disconnectTitle` and `disconnectMessage` (each left out when it cannot be read) and `waitedMs`, how long the step had waited. From 1.16.0 a `connectFailed` has `cause=noAnswer` when the login got no answer within the game's own 30 seconds, in every language of the game; no other failure has a `cause`. Try such a connect again, or give it `retries=`. From 1.16.0 every `connect` answer, `done` too, says `attempts` and, with more than one, `attemptsMs` (how long each took) and `lastReason` (why the last one that was tried again had ended); `waitedMs` then counts all of them |
| `connectAborted`, `loadAborted` | Back at a menu for 40 ticks with nothing starting: the connection was cancelled, the world never started, or a Forge startup question was answered with cancel. From 1.15.0 the answer's `detail` names `fml.queryResult` with its value when the game was started with it |
| `joinedElsewhere` | The player ended up in a different world |
| `timeout` | Not in the world within 60 seconds (for each attempt of a `connect` with `retries=`), plus 4 minutes while a single-player server exists; for `screenshot` and `mods`, not finished within 60 seconds (a `mods` step goes back to the title screen first). Counted only while the client ticks: see [Forge's startup questions](#forges-startup-questions) |
| `question` | `open` with `onQuestion=report` (the default) met a question, with `question` (its kind) and `text`; the screen stays for a person |
| `cancelled` | `open` with `onQuestion=cancel` answered a question no; the world does not open |
| `hidden`, `unsupportedList`, `listClosed` | `mods`: the entry is not shown, the list cannot be driven, or the list closed early |
| `noFile` or an exception name | `screenshot`, `mods`: the picture was not saved |
| `leaveTimeout` | From 1.11.0, `quit` in a world: the stages before the world is unloaded did not finish within 60 seconds; `leftWorld=false`, and the game stays open |
| `leaveFailed` | From 1.15.0, `leave`: a world is still loaded, or no screen could be shown; the game stays open |
| `notInWorld` | From 1.15.0, `leave` without an open world |
| `noTooltip`, `wrongItem`, `nextAction`, `noFreePoint`, `screenChanged`, `releaseNotQueued`, `queueFailed`, `openFailed`, `routeUnavailable`, or an exception name | From 1.11.0, `hover`, `pointer`, `click`, `type` and `config`: as for `client hover`, `client pointer`, `client click`, `client type` and `client config` |

**After a `timeout`, a world or a connection still under way may yet finish.** Read the client's state before the next step: a `WORLD` record or a command inbox `status.json` means a world opened after all.

**Records.** Every claim and answer writes a `MENU_STEP` record with `side=CLIENT`: `action=claimed`, then `refused` with `reason` and `detail`, or `started`, then `done` or `failed` with `reason`. `folder` is on `started`, `done` and `failed` of `create` and `open`. A `quit` at a menu writes `done` straight after `claimed`; from 1.11.0 a `quit` in a world writes `started`, then `done` once the world is left, or `failed reason=leaveTimeout`. A reused id writes only `refused reason=duplicateId` with its `id`, with no `claimed` before it. From 1.9.0 the records carry the answer's fields as well, and an `open` writes `action=question` with `question` and `text` when a question shows, and `action=answered` with `question` and `answer` (`confirm`, `cancel`, or `acknowledged` for a notice) when the toolkit answers it. They are in the client's log, which in single player is the one log.

### Forge's startup questions

Starting a single-player world can make Forge stop and ask first, and two kinds of screen behave differently.

**Startup questions and notices.** A yes/no question while the world starts, such as one about blocks or items that are missing or changed, or a notice such as "missing mods", holds the client thread inside the world's start until someone clicks. No client tick runs meanwhile: nothing in `client-inbox/` is claimed or answered, the step gets no `timeout` and later requests no `busy`, and no record is written. **Apply your own deadline**: a step with no answer long after its `started` record is most likely waiting on such a screen, and needs the owner. A `timeout` can appear only after the click, once ticks run again.

**Answering them, per request (from 1.9.0).** `open <folder> onQuestion=report|confirm|cancel` watches for these screens for that one `open`. The kinds are `oldSave` (the old-save confirmation below), `missingRegistries`, `missingEntries` (blocks or items of a mod no longer installed), `backupLevelDat` (the backup `level.dat` is in use), `notice` (a screen with only "OK", such as a save that cannot be loaded), and `other` (a yes/no question of Forge's whose text names none of these). Each writes `MENU_STEP action=question` with `question` and `text` (one line, at most 256 characters) as its screen opens.

- `report`, the default: the step fails at once, `reason=question` with `question` and `text`, written while the screen opens, so you do not wait for the deadline; the screen stays for a person, and the client stays held as described above until someone clicks.
- `confirm`: the toolkit answers yes as the screen's own button does, writes `action=answered`, and the step goes on to `done` when the world opens. **On `missingEntries`, yes makes Forge back the save up (a zip beside it in `saves/`) and then open the world with each missing block as an invisible stand-in that acts as air and reads as its old id (its tile entity data is not kept)**; on `oldSave`, yes saves a zip of the world into the game folder before converting it. Use it on copies of test saves only.
- `cancel`: the toolkit answers no; the step fails `reason=cancelled` with `question`, and the client goes back to a menu.

A notice is acknowledged under both `confirm` and `cancel`, as its one button does, and the step goes on (a notice about a save that cannot be loaded ends in `loadAborted`). The toolkit never sends Esc to these screens. Forge's questions are answered by a screen put in their place, which gives the answer when the loading screen first draws it, as a click would; the old-save question, an ordinary screen, is answered on the next tick without opening. Seen in Forge's code and Cleanroom 0.7.14's (the same screens), and in the development client: the old-save question answered `cancel`, the missing-blocks question answered `cancel` and `confirm`, and a missing-blocks question reported (an old-save `confirm` was not run).

Launch the game with the JVM argument `-Dfml.queryResult=cancel` to answer every yes/no question with cancel at once: the world does not open, and the step fails `loadAborted`. That property answers questions only. A "missing mods" notice still waits for a click, with the client thread held as above.

**The old-save confirmation.** A save from an old Forge version whose data needs converting makes the world list show a confirmation screen before the world starts. That is an ordinary screen, the property does not answer it, and the client keeps ticking: new requests are answered `busy`, and since no single-player server exists yet, the step fails `timeout` after 60 seconds unless someone clicks first.

## Configuration

`run/config/devtool/devtool.cfg` is a Forge configuration file. Keys are written here as `<category>.<key>`; in the file `inbox.enabled` is `B:enabled=true` inside `inbox { }`. Server-side keys take effect at the next reload or server start.

The table lists the keys this release added and the ones you need for the inbox, spawn logging, join automation and client defaults. The arena keys (`arena.defaultWidth`, `arena.defaultHeight`, `arena.defaultLength`, `arena.maxArenaDimension`, `arena.constructionBlock`, `arena.ceiling`, `arena.setRespawnPoint`) and `diagnostics.maxNbtOutputLength` are described by the comments in the file itself.

| Key | Default | Effect |
| --- | --- | --- |
| `inbox.enabled` | `false` | Allows `devtool inbox open`. For a development or test instance only |
| `inbox.localJoinOperator` | `false` | On a development dedicated server, with `inbox.enabled` and `inbox.openOnLocalJoin`: a proven local join of a player not in `ops.json` gets operator rights for that session, so the inbox opens with nothing typed; taken back at the leave, at an orderly stop, or at the next start after a crash. See [Operator rights at a proven local join](#opening-at-a-local-join) |
| `inbox.openOnLocalJoin` | `false` | On a server, together with `inbox.enabled`: opens the inbox without `devtool inbox open` at the owner's own join, the single-player host's or, on a dedicated server, an operator's whose client returns the local-join secret over loopback. A dedicated server reads it at start, so restart it after turning it on. See [Opening at a local join](#opening-at-a-local-join) |
| `inbox.serverInbox` | `false` | From 1.12.0: a dedicated server opens the [server inbox](#the-server-inbox-from-1120) at start, in `run/config/devtool/server-inbox/`, which runs requests as the server with no player. Read at server start; does nothing on an integrated server. For a development or test server only |
| `inbox.serverInboxSinglePlayer` | `false` | From 1.14.0: a single-player world opens the [server inbox](#the-server-inbox-from-1120) at its start. Read when a world starts; does nothing on a dedicated server. Closes when the world is opened to LAN. For test worlds only |
| `inbox.allowedCommands` | empty | From 1.16.0: names of other mods' commands that both inboxes may run, one on each line. Read at server start and at `devtool reload`. A listed command can do all that its mod lets it do. See [Commands of other mods](#commands-of-other-mods-in-the-inbox-from-1160) |
| `inbox.rejoinWindowSeconds` | `120` | How long, in wall-clock seconds, a suspended inbox waits for its operator to come back from a toolkit reconnect, 10 to 600. Keep it longer than the away time plus a world load |
| `client.allowActions` | `false` | On a client: lets a server ask this client for `devtool client` steps. Read by the client, sent to the server at every login. Unlike the other `client.` keys it does not need `applyOnJoin`. In single player, reopening a world picks up a change; a client joining a dedicated server reads it at game start, so restart the client after changing it |
| `client.requestChannel` | `false` | On a client: reads client request channel requests from `config/devtool/client-inbox/`, listening from game start with no click. It does not need `applyOnJoin`. The client's configuration changes at game start and, in single player, at a world opening or `devtool reload`, so restart the game after changing it at the title screen. See [The client request channel](#the-client-request-channel) |
| `client.dismissTutorial` | `false` | From 1.9.0, on a client: sets the tutorial to done at the first title screen of a launch, so its hints (move, look, punch a tree) never show over a test or in a picture. The game saves it in `options.txt`, as finishing the tutorial does, so it stays after you turn the key off. It does not need `applyOnJoin`. Writes the client `ENVIRONMENT` record `tutorialDismissed=true` with `tutorialWas`, only when the tutorial was not done yet |
| `client.hideChatHistory` | `false` | From 1.10.0, on a client: starts the game with the chat history hidden. See [Hiding the chat history](#hiding-the-chat-history-from-1100). Read at game start; the "Toggle chat history" key changes it until the game closes. It does not need `applyOnJoin` |
| `client.hudHeights` | `false` | From 1.12.0, on a client: records Forge's HUD heights (`HUD_HEIGHT`) from game start, when they change. `client hud on\|off` turns it on or off until the game closes. It does not need `applyOnJoin` |
| `client.leaveMouseAlone` | `false` | From 1.15.0, on a client, read at game start: the game does not move, hide or hold the person's mouse on its own, so the person can use the computer while a test runs. A person's click inside the window takes the mouse for play, and a screen that opens gives it back. Steps and records work as without it; every input record says `mouseHeld`, with the setting off too. One thing differs in a picture of an open screen: the game no longer puts the pointer in the middle when a screen opens, so a slot can be lit, with its tooltip, where the game last saw the person's mouse, even when the mouse is outside the window by now. Send `client pointer park` after the screen opens and before a picture you compare. It is about the mouse only: the window can still open in front, and the game still makes sound and uses the computer. Turn it off to test a mod that reads the real mouse itself (`Mouse.getDX`, `Mouse.isGrabbed`), and note that a mod which moves the mouse in its own screen still does. Tested on Windows; on macOS the game's own renderer can still take the mouse when the pointer leaves the window. `mouseHeld` stays `true` while a person who played is in another window. Only after such a click, the pointer can move twice: when the person changes to another window it can appear in another place, seen at the game window's edge, and when they come back the game holds it for a moment and puts it where it last was in the game. It does not need `applyOnJoin` |
| `client.lookKey` | `auto` | From 1.17.0, on a client: the key that marks what the person looks at, while the "Look at this" entry in Controls has none: `auto` (F9 when `client.requestChannel` is true, else no key), `none`, or a key's name such as `F7`. See [The "look at this" key](#the-look-at-this-key-from-1170) |
| `diagnostics.spawnIncludeItems` | `false` | `entity_spawn` also records dropped items and experience orbs; from 1.12.0 so do `entity_remove` and `entity_join_cancelled` |
| `diagnostics.removeIncludeUnloads` | `false` | From 1.12.0: `entity_remove` also records entities whose chunk unloaded (`reason=unloaded`). Off by default, because walking into new terrain unloads chunks by the dozen |
| `join.enabled`, `join.bundle` | `false`, empty | Run a bundle when an operator joins. Its `BUNDLE_START` says `channel=join` |
| `client.applyOnJoin` | `false` | Apply the client defaults below, once per launch at the first world join, and write the client `ENVIRONMENT` record. Every other `client.` key does nothing unless this is true. Ignored on a dedicated server |
| `client.brightness` | `1.0` | Gamma, 0 to 1. Always set to this value when `applyOnJoin` is on |
| `client.musicVolume` | `0.0` | Music volume, 0 to 1. Always set to this value when `applyOnJoin` is on, so the default mutes music |
| `client.masterVolume`, `client.weatherVolume`, `client.hostileVolume`, `client.friendlyVolume`, `client.ambientVolume` | `-1` | Volume of that sound category, 0 to 1. `-1`, or any negative value, leaves the category as it is. Friendly is vanilla's `neutral` category |
| `client.noPauseOnLostFocus` | `false` | When true, turns off vanilla's pause when the window loses focus. It only ever turns the pause off. Esc still opens the menu |

The volume keys and `client.noPauseOnLostFocus` act only when `client.applyOnJoin` is true. The client handles the first world join of each launch once, and marks it handled before it checks `applyOnJoin`, so a change to any `client.` key made after that join, `applyOnJoin` included, takes effect only after the game is restarted.

Every client default is saved to `options.txt`, as the game's own sliders are, so it stays after you turn the key back off. For the pause, F3+P in game turns it back on. The client `ENVIRONMENT` record names `brightness` and `music` every time, and `<name>Was`/`<name>Now` for the other categories and `pauseOnLostFocus` only when they were set, so an absent field always means "left as it was".

The toolkit records on the server. Install it on the client too only when you want screenshots, client defaults, client actions, the client request channel, or the inbox opening at a local join to a dedicated server; a client without it still joins a server that has it.

### The "look at this" key (from 1.17.0)

A person who sees something wrong in the game presses one key, and you find the exact place in the client's log. They need not describe it, and nothing has to run: no session, no bundle, no toolkit on the server.

- **The key** is F9 in a game whose client has `client.requestChannel=true`, as you set it in a test game. In any other game it has no key until the person sets "Look at this" under Controls, "Agent Test Toolkit"; a key set there is then the only one. `client.lookKey` names another key, or `none`. A key that another key binding uses is never taken: the log then says `CLIENT_OPTION option=lookKey value=none reason=keyInUse usedBy=<binding>`.
- **Each press** in a world, with no screen open, saves a picture without the HUD, writes one `LOOK` record, and shows "Mark 3 saved" on the screen for three seconds, which is in none of the toolkit's pictures (the game's own F2 can show it). It works with the HUD hidden too.
- **Read it** when the person says "look at my mark": the last `LOOK` lines of `logs/latest.log` on the client. `file` is the picture, `block` with `blockX/Y/Z` is the block in the middle of the person's view, up to 128 blocks away, with the state `inspect block` names (with `view=front` the picture looks back at the person, so that block is behind the camera), and `posX/Y/Z` with `yaw` and `pitch` take you to the same view with `tp`. Water and lava are looked through, as the crosshair does. The game does not draw the outermost row of the land it has, so a block there can be named although the picture does not show it; go nearer or raise the view distance.
- **Tell the person** about the key when you ask them to look at something: "Press F9 at anything that looks wrong."

```
[LOOK] side=CLIENT action=saved number=1 file=screenshots/look_1-1798593218344.png dimension=0 posX=100.500 posY=9.000 posZ=100.500 yaw=0.00 pitch=0.00 eyeX=100.500 eyeY=10.620 eyeZ=100.500 view=first block=minecraft:furnace blockX=100 blockY=10 blockZ=160 blockState=minecraft:furnace[facing=west] face=north distance=59.500 eyesInBlock=none viewCovered=false
```

They mean the furnace at 100 10 160. `tp <player> 100.5 9 100.5 0 0` shows you what they saw.

### Hiding the chat history (from 1.10.0)

A person watching an agent drive the game can keep the chat lines off the screen and still type. `client.hideChatHistory=true` starts the game with the history hidden; the key binding **"Toggle chat history"** (Controls, category "Agent Test Toolkit", unbound until the person sets a key, so it takes none a pack already uses) turns it off and on in play until the game closes. Nothing is saved: a game started without the option starts with the history shown.

While hidden: no chat lines are drawn in play or in the open chat screen, so a screenshot without `hide` has no chat in it; the chat screen still draws the line being typed, its box, and a list of several tab completions just above the box; hidden lines give no hover text and take no clicks; the chat screen opened with the command key keeps its `/`. Only the game's own chat screen is swapped, not the bed screen's chat or another mod's chat screen. Nothing is deleted: every line still reaches the chat and `latest.log`, and showing the history again shows the lines that came meanwhile. A quiet run's or quiet request's failure line is also shown in the [prompt panel](#bundles-and-self-reporting) for 10 seconds, when the server and the client both have the toolkit 1.10.0 or later.

Each change writes the client record `CLIENT_OPTION option=hideChatHistory value=true|false by=config|key` (`by=config` only when the option hides the history at game start). A HUD mod that draws the chat its own way may still draw it; check a picture. While the history is hidden, the bed screen's chat, another mod's chat screen, and the game's own chat screen when the toolkit could not read its opening text (an `ERROR` record says so) still give hidden lines their hover text and take clicks on them, though the lines are not drawn. While hidden, `screen=` in `CLIENT_ACTION`, `SCREEN_INFO` and the client request channel's records names `com.mahghuuuls.agenttesttoolkit.client.HistoryHiddenChat` for the open chat screen instead of `net.minecraft.client.gui.GuiChat`.

`-Pdev_runtime_baubles=true`, as in `./gradlew runClient -Pdev_runtime_baubles=true`, puts Baubles on the toolkit's own development runtime. It is for developing the toolkit. To test a mod with Baubles, install Baubles in that instance like any other mod.

## Record vocabulary

One line per record, never spanning lines:

```
[DevToolkit][BLOCK_PLACE] side=SERVER worldTick=1078 block=minecraft:stone posX=10 posY=64 posZ=-3 placedBy=Developer
```

Field names are camelCase. Field order is stable per type. A value containing whitespace is quoted. **An absent optional value is omitted entirely**, so you will never parse `field=`. Block coordinates are integers; entity positions and damage amounts have two decimals.

`side` leads every record, then `worldTick`, then `session` and `sessionTick` when a session is active. `worldTick` comes from the dimension where the event happened, and dimensions tick independently, so it is not comparable across dimensions.

**There are 108 record types and no others.** The vocabulary is closed: no near-synonyms, no renames between versions.

**Category-gated.** These eleven exist only while their category is on:

| Record | Key fields beyond the common ones |
| --- | --- |
| `BLOCK_PLACE` | `block` `meta` `blockState` `dimension` `posX/Y/Z` `placedBy` `placedById` `placedByUuid` |
| `BLOCK_BREAK` | `block` `meta` `blockState` `posX/Y/Z` |
| `ENTITY_SPAWN` | `entity` (left out for a player, which has no registry id) `entityId` `name` `posX/Y/Z`, `health` `maxHealth` for a living entity; from 1.12.0 after those `entityUuid`, for a dropped item `item` (the registry id, `empty`, or `unknown` for an item with no registry name) `itemCount` `itemMeta` and `itemHasNbt=true` when the stack has a tag (never the tag itself), for an experience orb `xp` |
| `ENTITY_DEATH` | `posX/Y/Z` `damageType` |
| `ENTITY_DAMAGE` | `target` `targetId` `targetUuid` `name` `dimension` `amountRaw` `amountPreMitigation` `amountFinal` `healthBefore` `healthAfter` `source` `outcome` `stoppedAt`; from 1.12.0 `immediateSource` and `trueSource` (each an entity type, `minecraft:player` for a player, with `immediateSourceUuid` or `trueSourceUuid`, or `none`; read when the hit is first seen), `owner=unknown` for a projectile or thrown potion whose shooter the game cannot name (a dispenser's arrow), and `projectile` `projectileUuid` when a projectile struck the target in that tick and neither source names it (a Wither skull's hit names the Wither); the impact is used by the first hit on that target after it, so a second hit in the same tick does not name it |
| `PLAYER_INTERACT` | `button` `hand` `block` `meta` `blockState` `posX/Y/Z` |
| `ENTITY_INTERACT` | `hand` `posX/Y/Z` and the target's id and name |
| `ITEM_USE` | `hand` `held` `heldMeta` `posX/Y/Z` |
| `ITEM_PICKUP` | `item_pickup` (from 1.8.0): `player` `playerId` `item` `meta` `count` (the amount that entered the inventory) `entityId` (the item entity's) and the item entity's `posX/Y/Z`. The pickup removes the item entity once the whole stack is in |
| `ENTITY_REMOVE` | `entity_remove` (from 1.12.0): a non-player entity left a server world: `entity` `entityId` `entityUuid` `name` `dimension` (the world it left) `posX/Y/Z` (for `reason=dimension`, where it left from) `ticksExisted` `reason` (`died`, `dimension`, `removedAlive`, `removed`, `unloaded`), and for an arrow, thrown entity, fireball or llama spit whose shooter is known `owner` (its type) `ownerUuid` |
| `ENTITY_JOIN_CANCELLED` | `entity_join_cancelled` (from 1.12.0): a listener cancelled a non-player entity's join to a world: `entity` `entityId` `entityUuid` `name` `dimension` `posX/Y/Z` (in the same order as `ENTITY_REMOVE`), a dropped item's or orb's fields as on `ENTITY_SPAWN`, `kind` (`newSpawn` or `chunkLoad`), `forced=true` when the world let a new spawn in anyway. It never names who cancelled the join |

**Command-driven.** No category gates these; if the command ran, the record exists:

| Record | Written by |
| --- | --- |
| `SESSION_START` / `SESSION_STOP` | `session start` / `stop`. `SESSION_STOP` also when a different save opens, then carrying `reason=worldChanged` |
| `MARK` | `mark`, carrying `label` |
| `OPERATOR` | `session operator`, a disconnect, or a session stop: `action` (`bound` or `unbound`), `name`, `uuid`, `replaced` when rebinding, `reason` when unbound (`disconnect`, `sessionStop`). From 1.12.0 also a bundle run from the inbox binding the inbox operator, with `by=inbox` |
| `BUNDLE_START` | a bundle beginning, with `bundle`, `hash`, `commands`, `caller` (the sender's name), `channel` and `permissionLevel` (the level the toolkit checked, always 2). `channel` is `chat`, `console`, `commandBlock`, `join` (join automation), `inbox`, `nested` (run by another bundle) or `other` (a sender wrapped by `/execute` or a function). From 1.6.0 also `requestId` when an inbox request started the run, or the run it is nested in. From 1.9.0 `quiet` (`true` or `false`). From 1.12.0 `inbox=server` when the [server inbox](#the-server-inbox-from-1120) started the run (it is also `channel=inbox`; a command inbox run has no `inbox` field) |
| `BUNDLE_END` | a bundle finishing, with `bundle` `hash` `executed` `failed` `tolerated` (from 1.10.0 also `toleratedBuiltIn` `toleratedDeclared`, which add up to it) `total` `stoppedEarly` `durationTicks`, plus `senderLost` if the caller disconnected, and from 1.11.0 `reason=operatorDied` when the operator died and the bundle stopped. A run cut off by a server stop writes it with `stoppedEarly=true discardedOnServerStop=true`. From 1.9.0 also `quiet` and `chatSuppressed` (chat lines the quiet run kept out of the chat: vanilla feedback to the sender and to other operators, and toolkit replies; 0 for a run that is not quiet). From 1.12.0 `inbox=server` for a run the [server inbox](#the-server-inbox-from-1120) started. From 1.15.0 `openScreen`, the class of the screen open on the operator's client when the run ended, `none`, or `unknown` for an older client or one that left; no such field on a run that acts as no player. An open screen does not fail the run; a run that is not quiet also says it in one chat line, `Bundle '<name>' ended with a screen open: <class>`, which a nested run never writes; from 1.16.0 `landAsleep` (`true`, `false`) when land was held or watched during the run |
| `TOLERATED` | one bundle command whose failure was tolerated, by a declared key or the built-in list of removal commands: `bundle` `hash` `index` `command` (after placeholder substitution) `key`, from 1.10.0 `source` (`builtIn` or `declared`), and from 1.14.0 `detail`, the text the failure would have had if it were not tolerated, when that says more than the key (such as why a waited client step was refused). Written as that command ends, so it sits between `BUNDLE_START` and the records of the commands after it. From 1.17.0 `failureText`, the failure as the chat says it |
| `RELOAD` | `reload`, and every server start: `bundles` loaded, `problems` found, `trigger` (`command` or `serverStart`). The `ERROR` record of each problem comes before it |
| `SAVE` | `save`: `worlds` saved, `dimensions` (their ids, comma separated; Forge unloads an empty Nether or End, so the count varies), `durationMs`; when a player ran it (the inbox operator through the inbox), from 1.7.0 also `playerFile` (`playerdata/<uuid>.dat` under the world folder), `playerFileSize`, `playerFileModifiedMillis`, and `hostDataInLevel=true` when that player is the single-player host whose name equals the owner's exactly, with case, so the game also keeps their data in `level.dat`. A missing file adds none of these |
| `OP` | operator rights given or taken back at a proven local join on a development server, from 1.7.0: `action` (`granted`, `kept`, `revoked`), `player`, `uuid`, `reason` (`localJoin`, `logout`, `serverStop`, `leftover`) |
| `WARNING` | something a test should know that is not a toolkit error, with `reason`. From 1.7.0: `reason=hostNameCase` with `player`, `owner` and `detail` at a single-player join whose name differs from the world owner's only in case. See [The join name's case](#the-join-names-case) |
| `INBOX` | the command inbox: `action` (`opened`, `closed`, `claimed`, `refused`, `dispatched`, `failed`, `suspended`, `resumed`), `id` and `request` for a request, `operator` (from 1.8.0 the current name after a reconnect) and from 1.8.0 `operatorUuid` whenever there is an operator, `reason` for closes, refusals, failures, suspensions and an opening at a local join (`localJoin`), `owner` for a `localJoinNotHost` refusal, and `resumeDeadlineMillis` for a suspension. From 1.12.0 every `INBOX` record has `inbox`: `player` for the command inbox, `server` for the [server inbox](#the-server-inbox-from-1120), whose records have `operator=server` and no `operatorUuid`, and whose refusals add `reason=integratedServer` (at the start of an integrated server with only `inbox.serverInbox` on) and `reason=badArguments detail=needsPlayer`; from 1.14.0 a single-player world's opening has `world=singlePlayer`, and opening that world to LAN closes it with `reason=openedToLan`. From 1.15.0 `action=ignored` with `file` and `reason=badName` says that a file ending in `.req` has a name that no request may have (only letters, digits, `_`, `.` and `-`, at most 64): it is never read. Each name is said once while the inbox is open, 100 names at most; the last has `limitReached=true`. From 1.16.0 the records of a request for a listed command of another mod have `allowedCommand=true`. From 1.17.0 `action=failed` has `failureText`, the failure as the chat says it |
| `SCREENSHOT` | `screenshot`. On the server `action=requested` with `label` `delayTicks` `target` `requestTick` `file`, from 1.8.0 `hide` when given, from 1.14.0 `options` (the other `key=value` words) when given, and from 1.16.0 `serverViewDistance`. On the client, from 1.16.0 for a picture in a world `viewDistance` `landChunks` `landExpected` `landPending`, `side=CLIENT` with `label` `requestTick`, from 1.8.0 `hide` when given (also for a player action's `screenshotHide`) and `screen` (the open screen's class) when a screen was open then, and `action=saved` with `file`, or `action=failed` with `reason` (`queueFull`, `disconnected`, from 1.14.0 `burstRunning`, `memoryLimit`, `sleeping`, `viewIsNotYourOwn`, `worldNotDrawn`, from 1.16.0 `landMissing`, `noFile` with the expected `file`, or an exception name). From 1.9.0 `hide` may be a comma list, `hideFailed=toasts` when the toasts could not be left out, and a picture asked through the client request channel always carries `screen`; its `requestTick` is then the wall-clock time in milliseconds. From 1.10.0 the server writes `side=SERVER` with `action=saved` or `action=failed`, `player` `label` `requestTick` `file` `frameClientTick` and on a failure `reason`, when a 1.10.0 client reports a picture `devtool screenshot` asked for; from 1.13.0 also when a 1.13.0 client reports to a 1.13.0 server the picture of a client step's `screenshot=` or a hover's picture in a world. From 1.14.0 `camera` and `cameraInBlock` for `camera=`; for a burst, `frame` `dueTick` `clientTick` `partialTick` `lateTicks` on each picture and at the end `action=burstEnded` with `asked` `saved` `failed` `maxLateTicks` and `reason`. See [Recording an animation](#recording-an-animation-a-burst-another-side-and-a-clip-from-1140). From 1.15.0 every picture a client took has `screen`, the class of the screen open in that frame or `none`, and the server's record has it too from a 1.15.0 client; a picture that failed before its frame, such as `queueFull`, has none. From 1.17.0 every picture a client took in a world also has `eyesInBlock` (the id of the block with the camera's point in it, or `none`) and `viewCovered` (whether the game drew that block over the whole view), on the server's record too from a 1.17.0 client; `refuseInBlock=true` adds the reason `inBlock` |
| `CLIENT_ACTION` | `client`. On the server `action=requested` with `player` `step` `awaySeconds` and `logout` (reconnect only) `slot` (select and tooltip) `input` and `ticks` (hold only) `all` (drop only) `advanced` `keys` `showTicks` (tooltip only) `delay` and `screenshot` `screenshotDelay` (when given) `screenshotHide` (when given, from 1.8.0) `requestTick`, then `action=reported` with `player` `step` `requestTick` and the client's `result` `reason` `screen` `showing` and its fields, and `action=returned` when a reconnect's client is back, with `player` `uuid` `requestId` `awayMs` `logout` `remote` `connection` `requestTick`. On the client, `side=CLIENT` with `step` `result` (`done`, `refused`, `failed`, `left`, and `started` for a hold going down) `reason` `screen` `showing` `requestTick`; `logout` on a reconnect's `left` and `done`, `awayMs` on its `done`; on a player action `slot`, `target` with its fields, `held` `heldCount`, `focus`; on a hold `input` `ticks`, then `heldTicks` `released`; on a drop `all`; on an inventory `showing`; on a tooltip `slot` `advanced` `keys` `keysSeen` `showTicks` `item` `count` `lines` `line1`... `closed`, and its `screenshot`; `delay` and `screenshot` when given. From 1.9.0 the input steps: `options` on `action=requested` (and for `face` `target` with `entityUuid` `entityType` or `targetX/Y/Z`; `action=refused reason=noTarget` with `matched`); on the client and in the report, for `key` `binding` `keyCode` `modifier` `context` `route` `ticks` `pressedTick` `releasedTick` `heldTicks` `released` `wasHeld` `taken` `countedOn` (with `reason=notCounted`), for a `hold` with `keepHold` the hold's fields, for a click by a route `route` `pressedTick` `releasedTick` `taken`, for `keys` `listed` `truncated`, for `look` and `face` `startYaw` `startPitch` `endYaw` `endPitch` `over` `turnTicks` `aimX` `aimY` `aimZ` `released`, for `view` `view` `viewWas`, for `focus` `emulated` `windowChanged`, and `detail` on a `routeUnavailable`; the screen steps: for `screen` `container` `buttons` `slots` `listed`, for `click` `target` `slot` `button` `label` `mouse` `x` `y` `route` `keys` `item` `count` `cursor` `cursorCount` (from 1.11.0 `route` is `queue` or `direct`, with `fallback` when the queue could not be used and `pressedTick` `releasedTick` on the queue route; a 1.10.0 client writes `route=screen`), for `scroll` `route` `notches`, for `tooltip container` the tooltip's fields and `route`, and `detail` (`noTooltipMethod`, `notDrawn`) when the lines are the screen's line list rather than the drawn ones. From 1.11.0 `action=requested` and `action=reported` of a step sent with `client for` carry `forwardedBy` (the sender's name, or `server`), and a 1.11.0 client's `side=CLIENT` record does too. From 1.10.0 `action=requested` and `action=reported` carry `playerUuid` and `connection`, and `action=requested` carries `wait` `waitTicks` for a waiting step and `expectUuid` `expectType` for one with `expect` (refused `reason=noTarget` or `reason=ambiguousTarget` with `matched`); the client's `target=entity` fields add `alive` and, for a living entity, `health`, and `face` names the `target` it faces after the turn. From 1.11.0 `action=requested` of a `look` or `face` carries `heldForTeleport` (ticks held for a pending teleport, `0`, or `unknown`), and a turn held too long writes `action=refused reason=teleportPending`. From 1.12.0 a `camera` step's report carries the `CAMERA` fields, and a `hud` step's `hudWas` and `hud`. From 1.13.0 (reported only to a 1.13.0 server) every input record that carries `focus` adds `gameFocus` and `forcedFocus`; a `noButton` click adds `present` and, when a button has that id or label, `visible` `enabled` `matches`; a button or point click with keys adds `keys` `keysSeen`; a step that asked a picture and was refused or failed before the picture was queued adds `picture=notAsked`; a `client await screen` answers `done`, or `failed reason=timeout`. See [Waiting for the client](#waiting-for-the-client-from-1100), [Client actions](#client-actions), [A reconnect and the logout](#a-reconnect-and-the-logout) and [Player actions](#player-actions). From 1.15.0 a step that ended running holds or a turn names them in `endedHold`, separated by commas (`key.forward,look`; `look` is the turn), on its first record and report; a long list is cut, with `+N` for the rest. From 1.15.0 every client record of an input step has `mouseHeld`, whether the game holds the person's mouse, with `client.leaveMouseAlone` on or off. On a 1.15.0 server a 1.15.0 client's hover has a record with `result=started`, `x` and `y` before its last one, once the pointer is in place. From 1.15.0 a reconnect that ends `loadAborted` has `detail=fml.queryResult=<value>` when the game was started with that setting. From 1.17.0 a `distance` step has `before` and `now` in chunks, and on the server's `action=reported` `serverViewDistance` and, when the server sends less land than the client shows, `limitedByServer=true` (neither for the owner of a single-player game); at the end of a test session the server asks the reset itself, with `reason=sessionStopped` on its `action=requested`. A change that no step asked is written by the client with `step=distance`, `before`, `now` and `action=restored` with `reason` `leftWorld` or `crash`, or `action=changedByPlayer` |
| `SCREEN_INFO` | `client screen` and the client request channel's `screen` (from 1.9.0), `side=CLIENT`: `screen` (`none` with none open), and with a screen `width` `height` `scale` `container` `buttons` `slots` `listed`, `truncated=true` past the caps; `requestTick` (a server's step), or `id` and from 1.14.0 `requestId` (a channel request). See [Screens](#screens-from-190) |
| `SCREEN_BUTTON` | after `SCREEN_INFO`, one per button, at most 100: `id` `label` `x` `y` `width` `height` `enabled` `visible`, and `requestTick` or, for a channel request, `requestId` (from 1.14.0; before, `id` was the request's id there) |
| `SCREEN_SLOT` | after `SCREEN_INFO`, one per slot of a container, at most 200: `slot` `index` `x` `y` `item` `count` `enabled`, and `requestTick`, or `id` and from 1.14.0 `requestId` |
| `CLIENT_OPTION` | from 1.10.0, `side=CLIENT`: a client option changed, with `option` (`hideChatHistory`), its new `value` (`true` or `false`) and `by` (`config` at game start, `key` for the key binding). See [Hiding the chat history](#hiding-the-chat-history-from-1100). From 1.17.0 also `option=lookKey by=config`, once a world is open and whenever it changes: `value` is the key that `client.lookKey` gives, or `none` with `reason` (`keyInUse` with `usedBy`, the key binding that has it, or `unknownKey`) and `asked` |
| `HOVER` | from 1.11.0, `side=CLIENT`: `client hover` and the channel's `hover`, with `screen` `x` `y` `ticks` `placed` `tooltip` (`drawn` or `notObserved`) `item` `lines` `line1`... `picture` (`saved`, `failed`, `notAsked`; from 1.13.0 only when `screenshot=` asked one) and `restored` or `parked` `parkX` `parkY`, `result`, `reason`, `expectItem` when given, from 1.12.0 `watched=forgeTooltipEvent` always and `probe=true` `matched` for a probe, from 1.13.0 `keys` `keysSeen` for a hover with `shift`, `ctrl` or `alt`, and `requestTick` or `id`. `watched` says what the hover can see: only a tooltip drawn through Forge's tooltip drawing. `tooltip=notObserved` is not "no tooltip", a mod's own tooltip box is not seen, and for a mod's own control the picture is what to judge. See [The game's pointer, hover, and queued screen clicks](#the-games-pointer-hover-and-queued-screen-clicks-from-1110) |
| `POINTER` | from 1.11.0, `side=CLIENT`: `client pointer` and the channel's `pointer`, with `action` (`parked`, `released`), `x` `y` `parked` for a park, `restored` `wasHeld` for a release, `reason=noFreePoint` when no corner is free, and `requestTick` or `id` |
| `TYPE` | from 1.11.0, `side=CLIENT`: `client type` and the channel's `type`, with `screen`, `result`, `reason`, `chars` (how many characters) or `key` and `times`, `route`, `fallback`, `typed`, `fieldText` for a focused vanilla text field (cut to 100), `detail`, and `requestTick` or `id`. See [The game's pointer, hover, and queued screen clicks](#the-games-pointer-hover-and-queued-screen-clicks-from-1110) |
| `CONFIG_SCREEN` | from 1.11.0, `side=CLIENT`: `client config` and the channel's `config`, with `modid`, the opened `screen`, `parent`, `showing`, `closedContainer=true` when an open container was closed first, and `requestTick` or `id` |
| `OPERATOR_DEATH` | from 1.11.0: the operator of a running bundle, or the session's operator, died: `player` `playerUuid` `pos` (`posX` `posY` `posZ`) `dimension` `damageType` `trueSource` `immediateSource` (each an entity type, `minecraft:player` for a player, with `trueSourceUuid` or `immediateSourceUuid`, or `none`) `deathMessage` `bundle` `step` (the running bundle and the index of its step, or `none`); written whatever logging is on. A death a totem prevents writes nothing |
| `CLIENT_HELLO` | from 1.11.0: a player's toolkit client said hello: `player` `playerUuid` `connection` `clientVersion` `allowActions` |
| `CAMERA` | from 1.12.0, `side=CLIENT` and as reported to the server: `client camera`, where the player looks, read without moving anything. The eye position (`eyeX/Y/Z`) is the current tick and the camera position (`cameraX/Y/Z`) is the last drawn frame, so the two can differ while the player moves. Fields: `screen` `dimension` `view` (`first`, `back`, `front`) `viewEntity` (`self`, `none`, or a type with `viewEntityUuid`) `eyeX/Y/Z` `cameraX/Y/Z` `yaw` `pitch` `fov` (the field-of-view setting, not the drawn field of view) `guiHidden`, the crosshair target's fields as on a player action, `hitX/Y/Z` and `distance` on a hit, and `requestTick`; the server's copy, written when the step is `done`, adds `player` `playerUuid` `connection`. See [Reading the camera and the HUD heights](#reading-the-camera-and-the-hud-heights-from-1120) |
| `FOCUS` | from 1.13.0, `side=CLIENT`: a forced game focus (`client focus gained force=true`) ended: `forced=false` with `reason` |
| `MOUSE_POLICY` | from 1.15.0, `side=CLIENT`, only with `client.leaveMouseAlone`: `action=installed` at game start; `notInstalled` or `replaced` with `by`, the class of another mod that handles the mouse itself, so the game may take the mouse again |
| `HUD_HEIGHT` | from 1.12.0, `side=CLIENT`: Forge's HUD heights `left` `right` at an `element`'s `phase` (`pre` or `post`), written on change, with `client.hudHeights` or after `client hud on`. Also `scaledWidth` `scaledHeight`, `cancelled=true` for a start that was cancelled, by another mod or by the toolkit itself (it cancels the `CHAT` element while the chat history is hidden and for a picture without chat), `clientTick`, and `suppressed=<n>` on the first record after the cap of 100 a second left `n` readings out. Only a change is written, so a cancelled start whose heights equal the last ones written for that element and phase writes nothing: a missing `cancelled=true` does not prove that no mod cancelled. |
| `WORLD_TICKS` | from 1.12.0: a bundle's world-time wait during which some chunk of the watched area got no random ticks: `bundle` `hash` `step` `wait` (`delayTicks`, `record`, `log`, `chunks`) `randomTicks=off` `reason` (`spectatorsOnly`, `playersFar`, `noPlayer`) `area` (`arena`, `operator`) `dimension` `chunksOff` `chunks` `offChecks` `checks`. A chunk gets random ticks only when forced or watched by a player who is not a spectator less than 128 blocks away; see [Holding, dimension moves and riding](#holding-dimension-moves-and-riding-from-1120). It never fails the bundle |
| `HOLD` | from 1.12.0: `hold`, a player held at a position: `action` (`started`, `ended`) `player` `playerUuid` `dimension`; `started` adds `x` `y` `z` `yaw` `pitch` `ticks`; `ended` adds `reason` (`done`, `released`, `replaced`, `died`, `left`, `dimensionChanged`, `riding`, `moved`, `sessionStopped`, `serverStopping`) `heldTicks` `ticks` `teleports` (placements, including the first) |
| `LAND` | from 1.16.0: `land`: `action` `name` `kind` (`hold`, `watch`) `dimension` `area`. `started` adds `chunks`, and `chunksWithBorder` for a hold or `notLoadedAtStart` for a watch; `ready` `chunks` `border` `generated` (chunks made new) `ticks` `slowestTickMs`; `unloaded` the first `chunk` that unloaded; `released` `reason` and `wasReady`; `watched` `reason` `unloaded` `notLoadedAtStart` `asleep`; `listed` `chunks` `ready` `unloaded`. `reason` is `released`, `replaced`, `sessionStopped`, `serverStopping`, `timeout`, `waitEnded` or `failed` |
| `BLOCK_SNAPSHOT` | from 1.16.0: `blocks snapshot`: `action=saved` `name` `dimension` `box` `blocks` `states` (different ones) `firstTick` `lastTick` `ticks` `slowestTickMs` `file` `bytes` |
| `BLOCK_COMPARE` | from 1.16.0: `blocks compare`: `name` `dimension` `box` `compared` `changed` `matched`, `from` `to` when given, `expected` and `outcome` (`passed`, `failed`) with `expect=`, `firstTick` `lastTick` `ticks` `slowestTickMs` `kinds` `listed` |
| `BLOCK_CHANGE` | from 1.16.0, after a `BLOCK_COMPARE`: `name` `from` `to` `line`: `kind` with `count`, `place` with `posX` `posY` `posZ`; or `line=rest` with `kinds` and `count` for the kinds left out |
| `BLOCK_COUNT` | from 1.16.0: `blocks count`: `dimension` `box` `by` (`block`, `state`) `blocks` `kinds` `chunksRead` `chunksSkipped` `complete` `firstTick` `lastTick` `ticks` `slowestTickMs` `file`; from 1.17.0 with a filter also `block` `blockLight` `skyLight` as asked, `lightUnfinished` and `blocksRead` |
| `BLOCK_TOTAL` | from 1.16.0, after a `BLOCK_COUNT`: `block` and `count`; the last one `restKinds` and `count` when there are more than 128 kinds; from 1.17.0 also the asked `blockLight` `skyLight` and `lightUnfinished` |
| `BLOCK_COUNT_PLACE` | from 1.17.0, after a `BLOCK_COUNT` with `positions=`: `block` (its state) `posX` `posY` `posZ` `blockLight` `skyLight` |
| `BLOCK_UPDATE` | from 1.16.0: `blocks update`: `block` `dimension` `box` `found` `updated` `ticks` `slowestTickMs` |
| `TICK_TIME` | from 1.16.0: `phase`: `action` (`started`, `ended`) `phase`. `ended` adds `ticks` `seconds` (real time) `avgMs` `medianMs` `p95Ms` `p99Ms` `maxMs` `maxTick` (its world tick) `over50Ms` `chunksLoaded` `chunksDecorated` `players` (the most online) `ownWork` `file`, and `endedBy` (`limit`, `serverStopping`) when no step ended it |
| `ITEM_SNAPSHOT` | from 1.16.0: `item snapshot`: `name` `player` `mainHand` `offHand` (the item names), and `mainHandError` or `offHandError` when a mod could not save its item |
| `ITEM_COMPARE` | from 1.16.0: `item compare`, one for each hand: `name` `player` `hand` (`mainHand`, `offHand`) `item` `itemBefore` (only for another item) `outcome` (`same`, `changed`, `unreadable`) `differences`, for the first one `path` `before` `after`; `unreadable` (`snapshot`, `now`) and `detail` for an item that could not be saved; `expected` with `expect=` |
| `LOOK` | from 1.17.0, always `side=CLIENT`, no session needed: the person pressed the "Look at this" key. `action` (`saved`, `failed` with `reason`) `number` (counts from 1 in each game start) `file` `dimension` `posX/Y/Z` `yaw` `pitch` (a `tp` with these gives the same view) `eyeX/Y/Z` `view` (`first`, `back`, `front`), the block looked at up to 128 blocks away as `block` `blockX/Y/Z` `blockState` `face` `distance`, or `block=none` for sky or a block farther away, or `block=failed:<error>` when a mod's block could not be read, and `eyesInBlock` `viewCovered` as on a picture. A `SCREENSHOT` record of the same picture comes before it |
| `DIMENSION_MOVE` | from 1.12.0: `dimension move`, a player moved to another dimension: `player` `playerUuid` `from` `to` `asked` (`position`, `spawn`), `askedX/Y/Z` with a position, `loadedDimension=true` when the dimension had to load, `wait=arrived` and `confirmed` (`true`, `unknown`) for a waited move, `arrivedX/Y/Z` `arrivedDimension` and `outcome` (`moved`, `cancelled`, `arrived`, `notArrived`); from 1.17.0 `teleported=true` when `same=teleport` moved a player inside the dimension |
| `RECORDING` | from 1.14.0, `side=CLIENT`: a `client record` recording: `action` (`started`, `ended`) `kind`, and `seconds` `requestTick` or `reason` `lines` `seconds` `omitted`. See [Recording on the client](#recording-on-the-client-from-1140) |
| `INPUT_TRACE` | from 1.14.0, `side=CLIENT`, while `input` records, one a tick: `events` `order` `frames` `yaw` `pitch` `turnYaw` `turnPitch` `omitted` |
| `INPUT_CLICK` | from 1.14.0, `side=CLIENT`, while `input` records: `binding` `target` (and its fields) `heldSlot` `item` `toolkit` |
| `SOUND` | from 1.14.0, `side=CLIENT`, while `sounds` records: `sound` `category` `volume` `pitch` `x` `y` `z` `distance` `attenuation` `repeats` `muted` `unreadable` |
| `PICTURE_COLOR` | from 1.14.0, `side=CLIENT`, for `find=` on `screenshot`: `label` `requestTick` `color` `tolerance` `count` `boxPx` `boxGui` `solid` `guiScale`, and `frame` in a burst. See [Measuring a picture](#measuring-a-picture-from-1140) |
| `PICTURE_REGION` | from 1.14.0, `side=CLIENT`, for `region=` on `screenshot`: `label` `requestTick` `gui` `pictureGui` `picturePx` `px` `guiScale` `average` `hash`, with `anchor=` also `anchor` `asked`; or `reason` instead of what was measured; and `frame` in a burst. When only `find=` was asked and nothing could be measured, `PICTURE_COLOR` has the `reason` |
| `CLIP` | from 1.14.0, `side=CLIENT`, for `clip=` on `screenshot`, one a file: `label` `requestTick` `format` `action=saved` `file` `frames` `missing` `seconds` `width` `height` `bytes`, from 1.17.0 `compressed=true` for an MP4, or `action=failed` `reason`. See [Recording an animation](#recording-an-animation-a-burst-another-side-and-a-clip-from-1140) |
| `BUNDLE_CHECK` | from 1.15.0, for `devtool bundle check`: one record a finding, with `kind` (`problem`, `possible` or `notChecked`), `bundle`, `index` (from 0), `command`, `reason`, `detail`, and `chain` for a nested bundle's command; then one with `kind=counts`: `bundle` `hash` `commands` `problems` `possible` `notChecked` `millis` |
| `SCREENSHOT_GROUP` | from 1.15.0, for `devtool screenshots`, when its wait ends: `label` `asked` `saved` `failed` `missing` `requestTick`, and `tickSpread`, the ticks between the first and the last saved frame. See [Pictures of several players](#pictures-of-several-players-from-1150) |
| `SCREENSHOT_GROUP_PLAYER` | from 1.15.0, one a player, right after its group: `group` `player` `label` `outcome` (`saved` `failed` `left` `late`), and `file` `frameClientTick` `reason` once the client reported |
| `PICTURE_TOUR` | from 1.16.0, when a `devtool tour` is over: `label` `player` `asked` `saved` `failed` `landMissing` `notReached` `returned` `endedBy` |
| `PICTURE_TOUR_STOP` | from 1.16.0, one a place, right after its tour: `tour` `place` (its number from 1) `label` `outcome` (`saved` `failed` `landMissing` `notReached`), `file` and `frameClientTick` when saved, `reason` when not, and `x` `y` `z` `yaw` `pitch` as asked; from 1.17.0 `eyesInBlock` and `viewCovered` as the picture's record has them |
| `WALK` | from 1.17.0, a tour that a person answers: `action` (`ready`, `started`, `ended`) `label` `player`; `ready` has `places` and `limitTicks`; `started` has `keys` (`arrows`, `numpad`) and `keysTaken=true` when another key binding has one of them; `ended` has `good` `wrong` `notAnswered` `endedBy` (`done` `player` `stop` `limit` `left` `died` `sessionStopped` `serverStopping`, or `error` with an `ERROR` record) `returned` |
| `WALK_ANSWER` | from 1.17.0, at each answer: `label` `player` `place` (its name) `index` (from 1) `answer` (`good`, `wrong`) `note` `file` (or `pictureReason`, why there is no picture), and where the person stood: `dimension` `posX/Y/Z` `yaw` `pitch`. A note comes in a second record; the last one of a place counts |
| `WALK_PLACE` | from 1.17.0, one a place, right before `WALK action=ended`: `label` `player` `place` `index` `answer` (`good`, `wrong`, `notAnswered`) `note` `file` `pictureReason`, and `x` `y` `z` `yaw` `pitch` as asked |
| `PARTICLES` | from 1.14.0, `side=CLIENT`, while `particles` records, one a tick: `asked` `box` `added` |
| `CAMERA_TRACE` | from 1.14.0, `side=CLIENT`, while `camera` records, one a tick: `frames` `yaw` `pitch` `roll` `drawnYaw` `drawnPitch` `drawnRoll` `rollMin` `rollMax` |
| `POSE` | from 1.14.0, `side=CLIENT`, for `client pose`: `player` `playerUuid`, six parts and their pivots, `rightArmPose` `leftArmPose` `swing` `sneaking` `riding` `mainHand` `offHand` `view` `requestTick`, from 1.15.0 `bodyYaw` `headYaw`. See [Reading a body pose](#reading-a-body-pose-from-1140) |
| `FRAME_TIME` | from 1.14.0, `side=CLIENT`, at the end of a `frames` recording: `frames` `seconds` `minMs` `avgMs` `maxMs` `p99Ms` `over50Ms` `over100Ms` `focus` `fpsLimit` `vsync` `paused` `pictures`; from 1.16.0 `playersMin` `playersMax` `selfDrawn` `playersTakenOver`, and with `players=` `playersAsked` `framesBelow` `sample` |
| `HELD_SLOT` | from 1.14.0: `heldslot`: `player` `from` `to` `item` |
| `HURT` | from 1.13.0: `hurt`, one hit with a named vanilla source, written whatever logging is on: `target` `targetUuid` `source` `amount` `resetCooldown` `accepted` (the game took the hit, not that health dropped) `healthBefore` `healthAfter`, and for a player `spawnProtectionTicks` read before the hit |
| `RIDE` | from 1.12.0: `ride`, a player mounted or dismounted: `action` (`mounted`, `dismounted`) `player` `playerUuid` `vehicle` (its type) `vehicleUuid`, `tame` and `saddled` for a horse, and `forced` on a mount |
| `KEY_BINDING` | `client keys` (from 1.9.0), `side=CLIENT`, one per binding listed: `binding` `category` `keyCode` `key` (the key's name) `modifier` `context` `requestTick`, and `duplicate=true` when another binding has the same name. See [Key bindings by name](#key-bindings-by-name-from-190) |
| `MENU_STEP` | the client request channel, `side=CLIENT`: `action` (`claimed`, `refused`, `started`, `done`, `failed`) with `id`, `step`, `request`, `reason`, `detail`, and `folder` for `create` and `open`. A reused id writes only `refused` with `id` and `reason=duplicateId`, once per launch. From 1.8.0 an `inWorld` refusal's `detail` is `paused=<true\|false>`, with ` screen=<class>` when a screen is open. From 1.9.0 `action=question` (`question`, `text`) and `action=answered` (`question`, `answer`) for an `open`, and the answer's fields (`screen`, `showing`, `file`, `modId`, `name`, `version`, `filter`, ...) on `done` and `failed`. From 1.10.0 `failed` with `reason=connectFailed` or `loadFailed` adds `disconnectTitle`, `disconnectMessage` and `waitedMs`. From 1.11.0 a `quit` in a world writes `started` with `paused`, then `done` with `leftWorld`, `saved` and `paused`, or `failed reason=leaveTimeout` with `waitedMs`; a `quit` at a menu says `leftWorld=false`; `hover`, `pointer`, `click`, `type` and `config` carry the fields of their answer. See [The client request channel](#the-client-request-channel) From 1.11.0 `paused=true` on the answers and records of the screen steps run on a screen that pauses single player (`screen`, `hover`, `pointer`, `type`, `click`, `screenshot`). From 1.15.0 `action=ignored` with `file` and `reason=badName` for a request file whose name is not allowed, as on `INBOX`, and `loadAborted` has `detail` `fml.queryResult=<value>` when the game was started with that setting From 1.16.0 every end of a `connect` adds `attempts`, with more than one `attemptsMs` and `lastReason`, and a `connectFailed` without an answer to the login `cause=noAnswer` |
| `BAUBLES` | `baubles set`: `action=set` `player` `slot` `slotType` `item` `count` `meta`, `replaced` when the slot held something, `outcome` (`set` or `rejected`). `baubles clear`: `action=clear` `player` `slots` (`all` or the index) `cleared` (how many held something) `outcome=cleared` |
| `BUNDLE_STEP` | one command of a bundle with `trace` on, just before it runs, with `bundle` `hash` `index` `command` `dueTick` `elapsedTicks` |
| `BUNDLE_SOURCE` | at load and reload: per file `source` `sha256` `bundles`; per bundle `bundle` `source` `hash`. The same `hash` is on that bundle's `BUNDLE_START` and `BUNDLE_END` |
| `AWAIT` | a wait ended: `condition` `outcome` (`satisfied` `timedOut` `cancelled` `pending`, and from 1.10.0 `failed` with `key`, the failure key, and `detail`) `reason` `waitedTicks` `timeoutTicks`; from 1.10.0 for `client` also `step` `requestTick` `mode` `input` `result` `released` `heldTicks` `expectUuid` `entityUuid` `alive`, and for `screenshot` `label` `requestTick` `saved` `file` `frameClientTick` and from 1.15.0 `screen`; from 1.11.0 every client and `screenshot` wait also `player` (the client waited on), `await client` `player` `online` `clientVersion`, a `wait=server` step `mode=server` with `clientYaw` `clientPitch` `serverYaw` `serverPitch` or `slot` `serverSlot` and `serverSeen`, a turn held for a teleport `heldForTeleport`, `await record` (`condition=record`) `waitedFor` `matchedType` `matchedTick`, `await log` (`condition=log`) `source` `waitedFor` `player` `matchedLine` `matchedTick` `clientTick` (and the client's own `AWAIT side=CLIENT condition=log`), `reason=operatorDied` when the operator's death ended the wait, and `reason=targetLost` when the player a `client for` step went to left; from 1.12.0 `hold` (`condition=hold`) `player` `ticks` `heldTicks` `teleports` (placements, including the first) `holdEnded`, failing with `key=devtool.hold.ended` when the hold ended for another reason than `done`, and `arrived` (`condition=arrived`) `player` `dimension`, cancelled with `reason=targetLost` or `reason=dimensionChanged`; and for `chunks` also `dimension` `chunks` `chunkCount` `loadedChunks` `firstUnloadedChunk`; from 1.8.0 with `populated` also `populated=true`, `populatedChunks` (chunks loaded and decorated), `populatedChecked` (the chunks checked: the rectangle and one chunk toward -X and -Z) and, when not all are, `firstUnpopulatedChunk` (`x,z` in chunk coordinates); from 1.9.0 a `chunks` timeout also carries `viewDistance`, the server's view distance in chunks (in single player it follows the client's render distance): chunks farther than that from every player are never loaded. From 1.13.0 `await client` also `toolkitClient` `hello` `allowActions` (`true`, `false`, `unknown`), with `clientVersion=none` before a hello; `client await screen` (`condition=client`, `step=screenWait`) `screen`, the screen the client found open in its answer (`none` before an answer or with no screen); a `screenshot` wait for a client step's picture fails at once with `key=devtool.screenshot.failed` and `detail` `step-<result>:<reason>`; and a `chunks ... populated` wait that passes at once keeps `populated` in its `command`. From 1.16.0 `condition=land` has `dimension` `area` `chunks` `loadedWithBorder` `chunksWithBorder`, and `condition=blocks` `dimension` `box` and the step's main numbers, each with `detail` on a failure |
| `CHECKPOINT` | `action` of `arm`, `cue` or `ack` with `label`. Arm: `armedTick`, `timeoutTicks`, `form` (from 1.9.0: `panel` or `title`), `operator`. Cue: `cueTick`, `form` (`chat`, `actionbar`, `title`, `panel`), `sound`, `operator`. Ack: `askedTick`, `ackTick`, `latencyTicks`, `answered` (`arm` or `cue`), and from 1.10.0 `quiet` (`true` when everything it answered was armed or cued by a quiet run, so no chat reply was sent; `false` otherwise). An armed checkpoint that ends also writes an `AWAIT` with `condition=checkpoint`, `label`, `armedTick`, and when acknowledged `ackTick` and `latencyTicks` |
| `ASSERT` | One declared comparison: `predicate`, the scope fields it used, `expected`, `observed`, `outcome` of `pass`, `fail` or `unloaded`, `dead=true` when an entity counted absent was dying, and `note` when the outcome needs one. A verdict says only whether the observation matched the declared value; it never says the mod is right or wrong. From 1.14.0 also `predicate=command.failure`, for a step with `expectFailure`: `bundle` `hash` `index` `command` `by` `key` `detail` or `note` |
| `FIXTURE` | `action` of `claim`, `list`, `clear` or `release` with `handle` and `uuid`. Claim: `entity`, `tag`, `dimension`, `pos`, `adopted=true` when the entity already carried the tag; from 1.12.0 a claim refused for a copied tag: `outcome=refused reason=copiedTag` with the claimed entity's `uuid`, `tag` (the copied one), `cachedHandle` (the handle that tag names), `cachedUuid`, `cachedState` (`confirmed`, `unloaded`, `stale`), `cachedDimension` and `cachedLastX/Y/Z` (the cached fixture's last place), `carrierUuid`, `carrierEntity`, `carrierDimension` and `carrierPosX/Y/Z`. List: `state` (`loaded`, `unloaded`, `absent`, `removing`, `untagged`, `duplicate` with `carriers`, `unknown`, from 1.12.0 `mismatch` with `carrierUuid`), `fixtures`, last place. Clear: `outcome` (`removed` with `confirmedTick`, and `unloadPending=true` when its world has stopped updating entities; `failed reason=stillAlive`; `alreadyRemoving`; `refused` with `reason=notOwned` and the entity's `tags`, or `duplicate`, or from 1.12.0 `mismatch` with `carrierUuid`; `notLoaded` with `state`; `unconfirmed reason=serverStopped`). The clear record is written a tick after the clear, once the removal is confirmed, so after a teardown that clears and stops in one tick it follows `SESSION_STOP` and `BUNDLE_END`. Release: `outcome` (`released`, `refused`, `notLoaded`, from 1.12.0 `forgotten` with `carrierUuid` and `untagged`, the number of loaded entities its tag was taken off, for a mismatch) |
| `SCENARIO` | `action` of `checkpoint`, `load` (with `state` of `present`, `absent` or `corrupt` and `enforced`), `resume` (with `restoredFixtures`), `refuse` (with `reason` of `wrongBundle` or `changedHash`), `completed` or `abandoned`; with `scenarioId`, `expectedBundle`, `expectedHash`, `offeredBundle`, `offeredHash`, `operator`, `expectedStop`, `fixtures` as they apply |
| `ARENA_CREATE` / `ARENA_RESET` / `ARENA_CLEAR` | the matching `arena` action |
| `PLAYER_INSPECT` | `inspect player`, with `openContainer`: `inventory`, or the class of another container the server has open for the player; from 1.12.0 `vehicle` (its type, or `none`) with `vehicleUuid`, and `passengers` (a count) with `passengerUuids` (comma separated) when there are any; from 1.13.0 `spawnProtectionTicks`, the ticks left of the game's protection after a login or respawn (left out, with one `ERROR`, when it cannot be read) |
| `ENTITY_INSPECT` | `inspect entity`; from 1.12.0 `vehicle` `vehicleUuid` `passengers` `passengerUuids` as on `PLAYER_INSPECT`, and for a living entity `hurtTime` `maxHurtTime` `hurtResistantTime`, `lastDamage` (the highest damage of the current invulnerability window, as the game keeps it, not the last hit's amount; left out, with one `ERROR` per launch, when it cannot be read) and, while the game keeps the last damage source (40 ticks, and only for damage that got through), `lastDamageType` and `lastDamageTrueSource` (an entity type with `lastDamageTrueSourceUuid`, or `none`) |
| `BLOCK_INSPECT` | `inspect block`: `block` `meta` `blockState` `dimension` `posX/Y/Z`, from 1.8.0 `blockLight` and `skyLight` (the stored values, 0 to 15: a solid block that gives no light reads 0, so read the air beside it; sky light before the time of day dims it), and `tileEntityClass` when there is one |
| `CHUNK_INSPECT` | `inspect chunk` (from 1.8.0): `dimension` `chunkX` `chunkZ` `loaded`, and when loaded `terrainPopulated` (decorated by the generator) `lightPopulated` `populated` (the game's own flags). Never loads the chunk |
| `BLOCK_FOUND` | `find block` (from 1.8.0), one per position found, up to the limit: `block` `dimension` `posX/Y/Z` `blockState` |
| `BLOCK_SEARCH` | `find block` (from 1.8.0), the summary after the `BLOCK_FOUND` records: `block` `state` (when given) `dimension` `from` `to` (the box as searched, `x,y,z`, its height clamped to 0 to 255) `found` `limit` `truncated` `chunksSearched` `chunksSkipped` (not loaded, not read) `chunksNotRead` (loaded, left unread once the limit was reached) `elapsedMillis`. See [Finding a block](#finding-a-block) |
| `INVENTORY_INSPECT` | `inspect inventory` and `inspect container`: `occupiedSlots`, `slot`, `item`, `count`, `meta`, `hasNbt` when the item has a tag. For a player also `section` (`main`, `armor`, `offhand`, `baubles`); a bauble slot adds `area=baubles` and `slotType`. A container with loot not yet rolled writes one record with `lootRolled=false` and `lootTable`, and no `occupiedSlots` |
| `ATTRIBUTE` | `inspect attributes`, one per attribute: `target` `targetUuid` `name` `base` `value` (the final value) `modifiers` (the count); from 1.13.0 `min` and `max` (the limits through the attribute's own clamp, so a cap another mod raised shows; `none` when there is no limit, a limit too small for two decimals written in full in `Double.toString` form, such as `1.401298464324817E-45`) and `ranged` (whether either limit is finite), all three left out, with one `ERROR` per attribute name, when the clamp fails on the probe. `inspect attributes <target> <name>` writes only that attribute (case ignored) |
| `ATTRIBUTE_MODIFIER` | `inspect attributes`, one per modifier, after its attribute: `target` `targetUuid` `attribute` `uuid` `name` `operation` `operationName` (`add`, `multiplyBase`, `multiplyTotal`) `amount` |
| `NBT` | `nbt`, carrying `truncated` always; for an entity also `lookup` (`selector`, `uuid`, `entityId`, `name`) and `dimension` |
| `NBT_VALUE` | `nbt ... path=`, from 1.10.0: the lookup fields of `NBT` (`target`, and `lookup` `entityId` `uuid` `dimension`, or `pos`, `hasTileEntity` `tileEntityClass`, or `item` `count` `meta`, or `empty`), `path`, `found`, then `type` `value` (`truncated`, and `valueLength` `limit` when cut, for a compound, list or array) or `missingAt` |
| `ENTITY_LIST` | `entities nearby`, including when nothing matched |
| `ENVIRONMENT` | `environment`. Also once per launch on the client when client defaults apply: `side=CLIENT clientDefaultsApplied=true` with `brightnessWas` `brightnessNow` `musicWas` `musicNow`, and `<name>Was` `<name>Now` only for each optional default that was set: `master`, `weather`, `hostile`, `friendly`, `ambient`, `pauseOnLostFocus`. From 1.9.0 also `side=CLIENT tutorialDismissed=true` with `tutorialWas` when `client.dismissTutorial` set the tutorial to done |
| `CAPABILITIES` | `capabilities`, and one per mod for `mods` |
| `LOG_CONFIG` | any change to enabled categories, and `log status` |
| `LOGGING` | from 1.10.0, a filter that stopped admitting by itself: `filter=paused reason=playerGone` with `category` `player` `playerUuid`, at the first event that finds the player a `radius <n> follow` filter follows gone, and again only after an event has found them back |

**Toolkit-internal:**

| Record | Written when |
| --- | --- |
| `STARTUP` | once per launch, with version and bundle load result |
| `WORLD` | every server start, when the overworld loads, before any other toolkit record of that world: `folder` (the save folder name), `seed`, and `sameAsSession` when a session was active |
| `ERROR` | anything that failed, with enough context to identify the cause. From 1.13.0 every `ERROR` leads with `side`, as every record does; an unknown `log` category's adds `valid`, every category name; an unknown attribute name in `inspect attributes` adds `target` `targetUuid`; a step that needs a test session says `A test session is needed; start one with devtool session start <name>` with the step as `detail`. A failed bundle command's record has `failureText` from 1.17.0, the failure as the chat says it |

### Three shapes that break naive parsers

- **`ENTITY_DAMAGE` collapses three game events into one record.** One hit is one line. `amountPreMitigation` and `amountFinal` are omitted when the damage was cancelled before reaching those stages, and `stoppedAt` tells you where it stopped. Do not expect three lines. A target's `ENTITY_DAMAGE` comes before its `ENTITY_DEATH` and before a `LOG_CONFIG` that turns the category off; a hit on the same target that stopped before the damage stage in that tick is still written at the tick end, after the death. Records of different targets may appear out of attack order; each carries its `worldTick`. An instant effect from `/effect` hurts at the target's next update, a tick after the command.
- **`INVENTORY_INSPECT` emits one record per occupied slot**, and still emits one carrying `occupiedSlots=0` for an empty inventory. Counting records is not counting items.
- **`devtool mods` emits `CAPABILITIES`**, one per mod, rather than a type of its own.

## Reading the log

### An excluded event and an event that never happened look identical

Nothing is written when a category is off or a filter excludes something. This is the single most common way to reach a wrong conclusion here.

You do not need to ask anyone. Every change to the enabled set writes a `LOG_CONFIG` carrying the **full** set:

```
[DevToolkit][LOG_CONFIG] side=SERVER worldTick=1204 action=enable category=entity_spawn filter="radius=32.0 at 10.5,64.0,-3.5 dim=0" enabledCount=2 enabledCategories=block_place,entity_spawn filters="entity_spawn=radius=32.0 at 10.5,64.0,-3.5 dim=0"
```

Search backwards from the gap to the nearest `LOG_CONFIG`. `action` is `enable`, `disable`, `disableAll` or `status`.

`enabledCategories` is comma separated. **`filters` is semicolon separated**, because a filter description contains commas of its own.

### Prove the transition, not the final value

> A successful-looking final value is not evidence unless the log also proves the tested transition occurred from the intended initial state.

A test expecting a resource to end at 20 and observing 20 has established nothing if the resource never left 20. Design the check so the log shows 20, then 5, then 20.

Before trusting a "done":

1. the intended build and environment actually started (`STARTUP`, `ENVIRONMENT`)
2. each setup command **took effect**, not merely that it was sent (`BUNDLE_END` with `failed=0`, plus the specific record: `ARENA_RESET`, `LOG_CONFIG`)
3. a mark proves the person reached the action
4. a positive record proves the action occurred at all
5. the records after that mark concern the same entity and side
6. the result distinguishes the real behaviour from bypass paths: creative mode, a cancelled event, a disabled config, the wrong hand, an insufficient resource
7. no relevant `ERROR` was recorded

**Point 6 is where checks usually fail.** A player in creative mode, or a config flag left off from an earlier run, produces a log that looks exactly like the feature working. `devtool inspect player` in your setup bundle costs one line and rules out the most common one.

### `latest.log` is not a stable identifier

Minecraft renames it to a dated `.gz` archive **every time a process starts**. If a restart happens and you then read `latest.log`, you are reading a different file from the one your test wrote to, and you will conclude nothing was recorded.

A client and a dedicated server started from the same directory share `run/logs/`, so the second to start archives the first one's log, and while both run they write into one file: a burst of records from one process can truncate or overwrite lines from the other, so a record you cannot find may have been lost on the way to disk rather than never written. Re-run the bundle rather than conclude from its absence.

**The combined file can also be corrupted.** Two processes writing one Log4j file, on Windows in particular, can leave **NUL bytes** in it. One reported session had 6,377 NUL bytes in 43,542 retained bytes. Standard tooling then treats the file as binary and declines to search it, which looks exactly like "there are no records" rather than "this file needs different handling".

Running two processes from one directory:

- Read with a binary-tolerant tool. `rg -a` finds records where plain `rg` reports nothing.
- Retain **both** the current log and the dated archive. Neither alone holds the whole session.
- Attribute lines by thread, `[Server thread]` against `[Client thread]`, since both streams interleave.
- Use **separate directories** for client and server where the build allows it. That avoids all of the above.

The toolkit cannot fix this. It writes through the game's own logger, which is precisely what puts its records on one timeline with Forge and the mod under test.

So: read the log **before** anything restarts, and copy it to a scenario-named path if it needs to outlive the session. Hashing a file that is later overwritten proves nothing unless the bytes were kept too.

### Which process writes what

Observation is server-side. In single player everything lands in the one log. With a dedicated server, event records are on the **server**; command replies a person sees in chat are on the **client**. Twenty-seven records are written by the client and carry `side=CLIENT`: `SCREENSHOT action=saved` or `failed`, the `ENVIRONMENT` records of the client defaults and the tutorial, `CLIENT_ACTION side=CLIENT`, `MENU_STEP`, `KEY_BINDING`, `SCREEN_INFO`, `SCREEN_BUTTON`, `SCREEN_SLOT`, `CLIENT_OPTION`, from 1.11.0 `HOVER`, `POINTER`, `TYPE`, `CONFIG_SCREEN` and `AWAIT side=CLIENT condition=log source=client` (the client's own watch of its log), from 1.12.0 `CAMERA` and `HUD_HEIGHT`, and from 1.14.0 `RECORDING`, `INPUT_TRACE`, `INPUT_CLICK`, `SOUND`, `PARTICLES`, `CAMERA_TRACE`, `FRAME_TIME`, `POSE`, `PICTURE_COLOR`, `PICTURE_REGION` and `CLIP`. With a dedicated server they are in the client's log; the server writes its own `CLIENT_ACTION action=reported` from the client's report. `MENU_STEP`, `KEY_BINDING`, the three screen records, `CLIENT_OPTION`, `HOVER`, `POINTER`, `TYPE`, `CONFIG_SCREEN`, `HUD_HEIGHT`, `POSE`, `CLIP`, the two `PICTURE_` records and the recordings' records have no server copy; the server's `AWAIT condition=log` is its own record of the wait, not a copy of the client's. `CAMERA` has one: the server writes its own `CAMERA` from the client's `done` report.

A client without the toolkit can still join a server that has it. Everything server-side works as usual for that player; only what needs the client fails: a screenshot to that player fails with `devtool.screenshot.noClient`, a client action with `devtool.client.noClient`, and client defaults are not applied.

### Worlds and sessions

Every server start writes one `WORLD` record with the save's `folder` and `seed`, before any other toolkit record of that world. It is how you tell which save a stretch of log belongs to.

A session never spans two saves. "The same save" means the same folder name and seed:

- **Same save reopened** in the same process: the session continues, and `WORLD` carries `sameAsSession=true`.
- **Different save opened**: `SESSION_STOP reason=worldChanged` is written first, after an `OPERATOR action=unbound reason=sessionStop` if an operator was bound, and then `WORLD sameAsSession=false` with no session. Nothing from the new save carries the old session's name. Fixtures are forgotten; their entities stay where they were.
- **No session active**: `WORLD` has no `sameAsSession`.

Two edge cases. A world deleted and recreated with the same name and seed counts as the same save. A brand-new world generates its spawn area before the `WORLD` record, so if `entity_spawn` is still on from the previous world, its first animals are recorded under the old session. Enabled logging categories are not tied to a save: they last for the process.

At every server start, after `WORLD`, the toolkit also re-reads bundles and configuration exactly as `devtool reload` does and writes `RELOAD trigger=serverStart`. On a dedicated server the load records (`BUNDLE_SOURCE`, and an `ERROR` for each load problem) therefore appear **twice** at start: once from the process starting, once from this reload, the second batch followed by the `RELOAD` record. Unless a file changed in between, the two batches are the same. In single player the first batch is at game start and the second when a world opens.

### What counts as a bundle failure

A command fails when the game raises an error: unknown command, bad syntax, missing permission, unparseable selector. **A removal command that finds nothing to remove (`kill`, `clear`, `effect <target> clear`, the two scoreboard removals) passes, with a `TOLERATED` record; from 1.10.0 any other command that matches nothing, `testfor` included, fails unless its step declares the key.**

Read `BUNDLE_END` rather than assuming. `executed`, `failed` and `stoppedEarly` are the fields that tell you whether your setup actually happened.

A client step reports its own failures (a refusal, `screenOpen`) only in its records, and the bundle goes on: the step was sent, which is all the command did. From 1.10.0, add `wait=done` (or `wait=started`, or `expect=`) when the next steps depend on the action, and the client's answer becomes the step's success or failure; from 1.11.0 `wait=server` on `look`, `face` and `select` also waits until the server sees the result.

From 1.11.0 the operator's death also stops a bundle with a failure (`devtool.bundle.operatorDied`, `BUNDLE_END stoppedEarly=true reason=operatorDied`), whatever `stopOnFailure` says, unless the bundle sets `"operatorMayDie": true`. See [Writing a bundle](#writing-a-bundle).

## Worked examples

### A. A block that should emit redstone when right-clicked

**Setup.** Arena, a known-good comparison, the block under test placed at a fixed offset, then logging armed last:

```json
{
  "feat_rsblock_setup": {
    "description": "One test block placed at a known position, interaction logging armed",
    "commands": [
      "devtool session start rsblock",
      "devtool arena reset",
      "gamerule doMobSpawning false",
      "setblock ~2 ~ ~ yourmod:redstone_block",
      "setblock ~2 ~-1 ~1 minecraft:redstone_lamp",
      "devtool inspect player",
      "devtool inspect block ~2 ~ ~",
      "devtool log player_interaction on arena",
      { "command": "devtool mark READY_RIGHT_CLICK", "delayTicks": 20 }
    ]
  }
}
```

**Ask a person for:** right-click the block at 2 blocks east of where the bundle put you. Nothing else.

**Then read back:**

- `PLAYER_INSPECT`. Is `gameMode` what you expected? Creative would invalidate the run.
- `BLOCK_INSPECT` before the mark. The block is there, and `blockState` shows its powered property in the **off** state. This is your initial state, and without it a lamp that was already lit proves nothing.
- `MARK label=READY_RIGHT_CLICK`
- `PLAYER_INTERACT` with `button` and `posX/Y/Z` matching the block. If this is missing, the click never reached the server and the rest of the test is void.

**Second pass to prove the transition:** ask for a second `devtool inspect block ~2 ~ ~` after the click, and compare `blockState`. You now have off → interact → on, from records, in order.

**What would fool you:** a lamp lit by daylight, an already-powered block from a previous run (which `arena reset` prevents), or a right-click that fired on the off-hand and did nothing. The toolkit suppresses the duplicate hand event, so one click is one `PLAYER_INTERACT`; two records means two clicks.

### B. An item that should deal damage on use

```json
{
  "feat_damage_item_setup": {
    "description": "One named, immobile target and a single test item",
    "commands": [
      "devtool session start damage_item",
      "devtool arena reset",
      "gamerule doMobSpawning false",
      "clear @p",
      "give @p yourmod:test_wand 1",
      "summon minecraft:zombie ~4 ~ ~ {CustomName:\"probe\",NoAI:1,PersistenceRequired:1}",
      "devtool inspect entity @e[name=probe]",
      "devtool log entity_damage on arena",
      "devtool log entity_death on arena",
      { "command": "devtool mark READY_STRIKE", "delayTicks": 20 }
    ]
  }
}
```

`NoAI:1` matters: a target that wanders leaves the arena filter and its damage stops being recorded. `clear @p` first means `nbt held` and the `ITEM_USE` `held` field cannot report a leftover item from an earlier run.

**Ask a person for:** hit the zombie named `probe` once with the item you were given.

**Then read back the single `ENTITY_DAMAGE`:**

```
[DevToolkit][ENTITY_DAMAGE] side=SERVER worldTick=... session=damage_item sessionTick=... target=minecraft:zombie targetId=... name=probe dimension=0 amountRaw=5.00 amountPreMitigation=5.00 amountFinal=3.00 healthBefore=20.00 healthAfter=17.00 source=player outcome=... stoppedAt=...
```

This is the record that repays reading carefully, because the three amounts localise the discrepancy for you:

- `amountRaw` differs from what you expected → **your mod's calculation** is wrong.
- `amountRaw` is right but `amountFinal` is lower → armour, resistance or another mitigation, not your code.
- `amountPreMitigation` and `amountFinal` are **absent** → the damage was cancelled before those stages; `stoppedAt` names where.
- `healthAfter` disagrees with `healthBefore - amountFinal` → something outside the three stages changed the health, which is itself worth knowing. `healthAfter` is read, not computed, precisely so it can disagree.

**What would fool you:** invulnerability ticks swallowing a second hit, a target already damaged from a previous run, or the item's damage coming from the vanilla attack rather than your feature. The `source` field distinguishes the last one.

### C. A mob with custom drops

```json
{
  "feat_mob_drops_setup": {
    "description": "One named mob, empty inventory, item spawn logging on",
    "commands": [
      "devtool session start mob_drops",
      "devtool arena reset",
      "gamerule doMobSpawning false",
      "gamerule doMobLoot true",
      "clear @p",
      "devtool inspect inventory",
      "summon yourmod:test_mob ~4 ~ ~ {CustomName:\"probe\",PersistenceRequired:1}",
      "devtool log entity_death on arena",
      "devtool log entity_spawn on arena",
      { "command": "devtool mark READY_KILL", "delayTicks": 20 }
    ]
  }
}
```

This one needs a configuration change: dropped items and experience orbs are **excluded from `entity_spawn` by default**, because one mob death produces a burst of both. Set `spawnIncludeItems` in `run/config/devtool/devtool.cfg` and have the person run `/devtool reload`. Drop timing is exactly the case that option exists for.

**Ask a person for:** kill the mob named `probe`, then stand still for five seconds.

**Then read back:**

- `INVENTORY_INSPECT` with `occupiedSlots=0` before the mark. This is the initial state, so a drop cannot be confused with something already carried.
- `ENTITY_DEATH` with `damageType`
- one `ENTITY_SPAWN` per dropped item, after the death
- a second `devtool inspect inventory` after pickup, to prove the items were real and reachable

**What would fool you:** `doMobLoot` left false, drops falling outside the arena filter, or a despawn before pickup. The standing-still instruction is not politeness; it is what separates "nothing dropped" from "it dropped and vanished".

### D. A wait instead of a guessed delay

You want to build something 600 blocks away. A `delayTicks` after the teleport is a guess about how long chunks take to load; a wait is a fact.

```json
{
  "feat_far_platform": {
    "description": "Teleport far away, wait for the region, build, come back",
    "trace": true,
    "commands": [
      "devtool session start far_platform",
      "devtool mark FAR_BEGIN",
      "tp @p ~600 80 ~",
      "devtool await chunks ~-24 ~-24 ~24 ~24 200",
      "fill ~-2 78 ~-2 ~2 78 ~2 minecraft:stone",
      { "command": "tp @p ~-600 100 ~", "delayTicks": 20 },
      "devtool mark FAR_END"
    ]
  }
}
```

**Ask a person for:** run it and stand still until the second marker appears in chat.

**Then read back:**

- `AWAIT condition=chunks outcome=satisfied waitedTicks=...`. Above zero means the wait did something a delay could not have known about.
- `BUNDLE_STEP` records, because `trace` is on: the `fill` ran on the tick the wait ended, not before.
- `BUNDLE_END failed=0`.

**What would fool you:** a return teleport written as `~-600 ~ ~`. The person fell while the wait ran, so "the same height" is now the ground 600 blocks away, which at the start point may be inside rock. Give the return an absolute height. And a wait on a region nobody is near never becomes ready: `outcome=timedOut` with `firstUnloadedChunk` is the wait telling you that, and the command fails with `devtool.wait.timeout` so the bundle stops there instead of filling nothing. Last, loaded does not mean decorated: 600 blocks out the terrain is new, and the generator can still place a tree or a lake into those chunks after a plain wait ends. When what you build or clear must stay exactly as you left it, write `devtool await chunks ~-24 ~-24 ~24 ~24 400 populated`, and read `populatedChunks` against `populatedChecked` on its `AWAIT`.

**A very far teleport of your own mod.** In single player the game can hang for good when a mod teleports the world's owner very far at the end of a server tick (seen at 1,000,000 blocks in x and in z). From 1.16.0 the toolkit prevents this for its own teleports, and it cannot tell them from yours. If your mod teleports players at the end of a server tick, try its farthest teleport once in a game without the toolkit.

### E. A checkpoint around an action only a person can perform

Your feature reacts to a key press. You need the records from after the press, and you need to know when the press happened.

```json
{
  "feat_keypress_probe": {
    "description": "Cue the person, arm a checkpoint, record what happens after they answer",
    "commands": [
      "devtool session start keypress",
      "devtool session operator @s",
      "devtool log item_use on radius 8",
      "devtool mark ARMED",
      "devtool checkpoint cue PRESS_H_NOW actionbar sound",
      "devtool checkpoint arm PRESS_H_THEN_ACK 600",
      "devtool inspect player ${operator.name}",
      "devtool mark AFTER_ACK"
    ]
  }
}
```

**Ask a person for:** when the label shows, press H once, then type `/devtool checkpoint ack`. Nothing else.

**Then read back:**

- `CHECKPOINT action=cue label=PRESS_H_NOW cueTick=...` and `CHECKPOINT action=arm label=PRESS_H_THEN_ACK armedTick=...`
- Your mod's own records, and any `ITEM_USE`, between `armedTick` and `ackTick`. That window is the whole point: everything inside it happened after the cue and before the person said they were done.
- `CHECKPOINT action=ack latencyTicks=...` and `AWAIT condition=checkpoint outcome=satisfied`.
- `PLAYER_INSPECT` after the ack, with whatever state the press should have changed.

**What would fool you:** a person who pressed the key before the label appeared. `armedTick` is the boundary; records before it belong to setup. A person who never answered: `outcome=timedOut`, the command fails with `devtool.wait.timeout`, and the marker `AFTER_ACK` is absent, which is what tells you no answer came rather than an answer with no effect. Only one checkpoint can be armed at a time; a second arm is refused with an `ERROR` record.

### F. An assertion, and a result file to read it from

You want a yes or no about a count, written by the toolkit, without grepping.

```json
{
  "feat_spawner_count": {
    "description": "One summon, then the count the feature should leave behind",
    "result": true,
    "commands": [
      "devtool session start spawner_count",
      "devtool session operator @s",
      "devtool mark BEGIN",
      "summon minecraft:pig ~3 ~1 ~ {CustomName:\"probe\",NoAI:1b,PersistenceRequired:1b}",
      "devtool assert entities count 1 within 12 name probe",
      "devtool assert player ${operator.name} gamemode creative",
      "devtool mark END"
    ]
  }
}
```

**Ask a person for:** run it.

**Then read back** `run/config/devtool/results/feat_spawner_count-<startTick>.json`: `assertions` holds one entry per `ASSERT` record with `predicate`, `expected`, `observed` and `outcome`, and `failed` is the bundle's own counter. The same records are in `latest.log`; the file is a convenience, and the log is the authority.

**What a verdict means.** `outcome=pass` says the observation matched the declared value, and `outcome=fail` says it did not. Neither says the mod is right. A count of one pig proves the summon worked; whether your feature should have left one is your judgement, made before you wrote the number down. A failing assertion stops the bundle, because `stopOnFailure` treats `devtool.assert.failed` like any other failure; tolerate that key on the command when a failure is an acceptable answer rather than a broken setup.

**Absent is not a verdict until the place is loaded.** `assert entity <uuid> absent` on an unloaded chunk reports `outcome=unloaded` and fails with `devtool.assert.unloaded`, never `pass`. Give it `at <x> <y> <z>`, or use a fixture, so the toolkit knows where to look.

### G. A fixture you can find again and remove exactly

You summon something, and later you need that one entity, not whatever else shares its name.

```json
{
  "feat_target_setup": {
    "description": "Summon one target and claim it as this session's fixture",
    "commands": [
      "devtool session start target",
      "devtool session operator @s",
      "summon minecraft:pig ~3 ~1 ~ {CustomName:\"target\",NoAI:1b,PersistenceRequired:1b}",
      "devtool fixture claim target @e[name=target]",
      "devtool nbt entity ${fixture.target.uuid}",
      "devtool fixture list",
      "devtool mark READY"
    ]
  },
  "feat_target_teardown": {
    "description": "Remove only what this session claimed",
    "stopOnFailure": false,
    "commands": [
      "devtool fixture clear all",
      "devtool session stop"
    ]
  }
}
```

**Then read back:**

- `FIXTURE action=claim handle=target uuid=... tag=devtool.fx.target.target`. The tag is a vanilla scoreboard tag on the entity, so `@e[tag=devtool.fx.target.target]` selects it from chat too.
- `NBT lookup=uuid`, found through the placeholder, in whichever dimension it stands.
- `FIXTURE action=list state=loaded`. After the person walks far away, `unloaded`; after the entity is gone from a loaded place, `absent`.
- On teardown, `FIXTURE action=clear outcome=removed` with the UUID, one per fixture.

**Handles are a cache; the tag is the truth.** Placeholders, tab completion and scenario checkpoints read the session's handle cache, and placeholders, from 1.8.0, also the UUIDs of handles cleared in the session. After a `session stop` and a new `session start` of the same name, a fixture known only by its tag is unbound in `${fixture.<handle>.uuid}` and missing from a checkpoint until a fixture command (`list`, `claim`) refills the cache. Session names that map to the same tag part (`my test`, `my_test`, `my.test`) share fixtures. From 1.12.0 a handle never moves to an entity with another UUID: if a copy of a fixture's tag turns up on another entity, `fixture list` reports `mismatch` with both UUIDs, `clear` refuses it, and `release` forgets the handle and takes its tag off every loaded carrier, removing no entity, so you can claim the entity you mean afresh. A carrier in an unloaded chunk keeps the tag: when its chunk loads, a fixture command finds the handle again on that entity, under its own UUID. Before 1.12.0 the handle followed the tag, and `clear` removed the new carrier. A 1.3.0 tag with a dotted handle, or from a session whose name had a dot, belongs to no session in 1.4.0: remove it with vanilla `kill` or `scoreboard players tag <entity> remove <tag>`. A 1.3.0 scenario checkpoint of a dotted session resumes its fixtures as `untagged`.

**What would fool you:** a fixture standing in the world's spawn chunks. A server never unloads those, so `unloaded` never appears there and an absence assertion there is a real verdict at once. Also: ownership is the tag, not the name. If something removed the tag, `clear` writes `outcome=refused reason=notOwned` and leaves the entity alone, and a second pig named `target` is never touched because it was never claimed. And `clear` removes without a death: expect no `ENTITY_DEATH`, no drops, and the `removed` record a tick after the clear.

### H. A scenario that survives a restart

Your feature does something at world load. You need a bundle before the stop, a bundle after the start, and a guarantee that the second one is the one that runs.

```json
{
  "feat_reload_setup": {
    "description": "Before the restart: claim the fixture, then declare what runs next",
    "commands": [
      "devtool session start reload",
      "devtool session operator @s",
      "summon minecraft:pig ~3 ~1 ~ {CustomName:\"kept\",NoAI:1b,PersistenceRequired:1b}",
      "devtool fixture claim kept @e[name=kept]",
      "devtool scenario checkpoint reload next feat_reload_resume clean",
      "devtool mark STOP_THE_SERVER_NOW"
    ]
  },
  "feat_reload_resume": {
    "description": "After the restart. Does not start a session; the checkpoint restores it",
    "commands": [
      "devtool mark RESUMED",
      "devtool fixture list",
      "devtool assert entity ${fixture.kept.uuid} present",
      "devtool scenario complete reload"
    ]
  }
}
```

**Ask a person for:** run the setup, stop the server, start it, join, run the resume.

**Then read back:**

- `SCENARIO action=checkpoint expectedBundle=feat_reload_resume expectedHash=... fixtures=1` before the stop.
- `SCENARIO action=load state=present enforced=true` right after the start, before anyone typed anything. On a different world it says `state=absent`; on unreadable data `state=corrupt enforced=false`, and nothing is refused.
- `SCENARIO action=resume restoredFixtures=1`, then the session's own records continue under the old session name with the operator bound again, then `FIXTURE action=list state=loaded` for an entity that existed before the restart.
- `SCENARIO action=completed`.

**What would fool you:** running any other bundle first. It is refused with `devtool.scenario.mismatch` and a `SCENARIO action=refuse reason=wrongBundle` naming both. Editing the resume bundle between stop and start is refused the same way with `reason=changedHash` and both hashes, because the checkpoint pins the text you declared, not the name. `devtool scenario abandon reload` clears it when you meant to change course. The resume bundle must not start a session of its own; the restore happens before its first command.

### I. An agent-run session through the inbox

You want to prepare a test, have the person act once, and inspect the result, without asking anyone to type anything after the first command.

**Once, by the owner:** `inbox.enabled` set to true, the world opened, `/devtool arena create` typed where the test should happen (once per world: the arena is stored in the save, and `arena reset` fails with "No arena in dimension N" without it), and `/devtool inbox open` typed in chat, or `inbox.openOnLocalJoin=true` set before the world opened, so the inbox opens at the owner's join (example K). In single player, if the owner will switch windows while you work, ask for `client.applyOnJoin=true` and `client.noPauseOnLostFocus=true` before the game is launched: the client defaults apply only at the first world join of a launch, and `applyOnJoin` also sets brightness and music to their configured values (1.0 and 0 by default).

**The bundle**, written before the world opened, or followed by a `reload` request if written after:

```json
{
  "feat_wand_inbox_setup": {
    "description": "Arena, one named target, damage logging armed; started through the inbox",
    "result": true,
    "commands": [
      "devtool session start wand_inbox",
      "devtool session operator @s",
      "devtool arena reset",
      "kill @e[name=probe]",
      "summon minecraft:zombie ~4 ~ ~ {CustomName:\"probe\",NoAI:1,PersistenceRequired:1}",
      "devtool log entity_damage on arena",
      "devtool checkpoint cue HIT_PROBE_ONCE actionbar sound",
      "devtool mark READY_STRIKE"
    ]
  }
}
```

Run through the inbox, `@s` is the inbox operator, so the operator binding works exactly as from chat. `arena reset` removes every non-player entity inside the arena, a probe from an earlier run included, so the `kill` after it matches nothing as long as no other entity named `probe` stands in a loaded chunk outside the arena. That is tolerated, and shows up as a `TOLERATED` record.

**Your steps:**

```
1. read    run/config/devtool/inbox/status.json          must exist, names the operator and world
2. write   run/config/devtool/inbox/w-001.tmp            run feat_wand_inbox_setup
   rename  w-001.tmp to w-001.req
3. wait    run/config/devtool/inbox/w-001.result.json
```

For example, in a shell:

```bash
cd run/config/devtool/inbox
printf 'run feat_wand_inbox_setup\n' > w-001.tmp && mv w-001.tmp w-001.req
```

The answer, once the bundle has ended:

```json
{
  "schemaVersion": 1,
  "id": "w-001",
  "request": "run feat_wand_inbox_setup",
  "verb": "run",
  "outcome": "done",
  "bundle": "feat_wand_inbox_setup",
  "hash": "...",
  "executed": 8,
  "failed": 0,
  "tolerated": 1,
  "total": 8,
  "stoppedEarly": false,
  "durationTicks": 1
}
```

**Ask a person for:** when the cue shows, hit the zombie named `probe` once, then say so.

**Then write two more requests**, each with a new id, each through `.tmp`:

```
w-002   inspect entity @e[name=probe]
w-003   screenshot after_strike
```

**Then read back:**

- `INBOX action=opened operator=...`, with `reason=localJoin` when it opened at the owner's join, then `INBOX action=claimed id=w-001`.
- `BUNDLE_START bundle=feat_wand_inbox_setup caller=<operator> channel=inbox permissionLevel=2`. This is what proves the run came through the inbox and as whom.
- `TOLERATED key=commands.generic.selector.notFound source=builtIn` for the `kill`, `MARK label=READY_STRIKE`, then `BUNDLE_END failed=0 tolerated=1` with the same counters as the result file.
- `ENTITY_DAMAGE` after the mark, read as in example B.
- `w-002.result.json` with `outcome=done`, and the `ENTITY_INSPECT` it caused.
- `SCREENSHOT action=requested label=after_strike`, then `SCREENSHOT side=CLIENT action=saved file=screenshots/after_strike-<tick>.png`, and the image itself in the client's `screenshots` folder.

**What would fool you:** reusing `w-001` for the second request. It is never run, and it gets only an `INBOX action=refused reason=duplicateId` record, no result file, so a loop waiting for that file waits forever: wait with a timeout, and look for that record when it runs out. A request written before the inbox opened, by typing or at a local join, is refused with `placedBeforeOpen`. A bundle edited after the world opened, with no `reload` request, runs the old text; the `hash` in the result file and on `BUNDLE_START` tells you which text ran. A missing answer in single player may only mean the game is paused. If nobody created the arena, `arena reset` fails, the bundle stops there, and the result says `outcome=failed reason=bundleFailed` with `firstFailure` naming the missing arena. And `outcome=done` says the setup ran, not that the strike happened: only the `ENTITY_DAMAGE` after the mark says that.

### J. A reconnect in the middle of a test

Your feature saves something when a player leaves and loads it when they come back. You need the leave and the return without asking anyone to click.

**Once, by the owner:** `client.allowActions=true` in the client's `devtool.cfg` (in single player that is the same file), set before the world is opened (the client reads it when a world opens; with a dedicated server, at game start), and the inbox open. In single player also `client.applyOnJoin=true` and `client.noPauseOnLostFocus=true` before the game is launched, as in example I: the world reopens during the test, and a paused game reads no requests.

```json
{
  "feat_rejoin_check": {
    "description": "Mark, leave and come back after three seconds",
    "result": true,
    "commands": [
      "devtool session start feat_rejoin",
      "devtool session operator @s",
      "devtool mark BEFORE_LEAVE",
      "devtool client reconnect 3"
    ]
  }
}
```

**Your steps:** write `run feat_rejoin_check`, then, once its result is `done`, write `inspect player`. It waits while the client is away and runs after it is back. For checks that use `${operator.*}` after the return, run a second bundle that binds the operator again before using it:

```json
{
  "feat_rejoin_after": {
    "description": "Bind the returned player again, then check them by name",
    "stopOnFailure": true,
    "result": true,
    "commands": [
      "devtool session operator @s",
      "devtool mark AFTER_RETURN",
      "devtool inspect player ${operator.name}",
      "devtool assert player ${operator.name} dimension 0"
    ]
  }
}
```

The operator binding ends when that player is logged out (`OPERATOR action=unbound reason=disconnect`): always on a dedicated server, and in single player only with `client reconnect 3 logout`. A single-player reconnect without `logout` does not log the player out, so the binding stays (see [A reconnect and the logout](#a-reconnect-and-the-logout)). Binding again after the return is the safe habit either way: when the binding ended, every `${operator.*}` without it fails with `devtool.placeholder.unbound`; when it did not, binding the same player again keeps that player bound and writes one more `OPERATOR action=bound`, with `replaced=<the same name>`. Run through the inbox, `@s` is the inbox operator, the player who came back. `session operator` needs an active session, which is why the first bundle starts one; the session survives a reconnect to the same world (`WORLD sameAsSession=true`), so the second bundle does not start it again (a second `session start` would replace the session and drop its fixture handles).

**Then read back:**

- `CLIENT_ACTION action=requested step=reconnect awaySeconds=3`, then `CLIENT_ACTION side=CLIENT result=left`.
- `INBOX action=suspended reason=reconnect`, the server's own records of the leave (and in single player its stop and start, with `WORLD sameAsSession=true` when a session was active), then `CLIENT_ACTION side=CLIENT result=done awayMs=...` and `INBOX action=resumed`.
- The `PLAYER_INSPECT` after the resume; for `feat_rejoin_after`, `OPERATOR action=bound` before its `MARK label=AFTER_RETURN`, and earlier, on a dedicated server or with `logout`, `OPERATOR action=unbound reason=disconnect` at the leave.

**What would fool you:** a `done` result file for the `run` says the bundle asked for the reconnect, not that the client came back; `INBOX action=resumed` says that. A reconnect refused by the client (`openToLan`, `realms`, `busy`) leaves the inbox listening and reports the reason. A client back after the deadline finds the inbox closed (`rejoinTimeout`). And `client.allowActions` lives on the client: on a dedicated server, set it in the client's configuration, not the server's.

### K. A whole launch group, with the owner only launching the game

You want a fresh world, a setup, a check, and the game closed again, with nobody typing or clicking anything.

**Once, by the owner, before the launch**, in `run/config/devtool/devtool.cfg` (in single player the client and the server read the same file): `client.requestChannel=true`, `inbox.enabled=true`, `inbox.openOnLocalJoin=true`, `client.allowActions=true` for the quit, and `client.applyOnJoin=true` with `client.noPauseOnLostFocus=true`, so the game keeps running while the owner works in another window. If the instance has ever shown Forge startup questions, also `-Dfml.queryResult=cancel` among the game's JVM arguments. Then the owner launches the game and does nothing else.

**The bundle**, written before the world opens, so the reload at the world's start reads it:

```json
{
  "feat_launch_check": {
    "description": "Fresh flat world: arena, one probe, two checks; started through the inbox",
    "result": true,
    "commands": [
      "devtool session start launch_check",
      "devtool session operator @s",
      "devtool arena create 9 4 9",
      "summon minecraft:pig ~3 ~ ~ {CustomName:\"probe\",NoAI:1b,PersistenceRequired:1b}",
      "devtool assert entities count 1 within 8 name probe",
      "devtool assert player ${operator.name} gamemode creative",
      "devtool mark CHECKED"
    ]
  }
}
```

**Your steps**, every request through `.tmp` and a rename. `<run>` is a timestamp you take once at the start, such as `1793700000000`, so every id is new on every run:

```
1. note    the moment you ask for the launch, and the startedAtMillis in
           run/config/devtool/client-inbox/status.json if a file is there
2. wait    client-inbox/status.json with a newer startedAtMillis
3. write   client-inbox/k-<run>-1.req      create test1 type=flat structures=false
4. wait    client-inbox/k-<run>-1.result.json    outcome done, folder test1
5. wait    run/config/devtool/inbox/status.json  world test1, the owner as operator
6. write   inbox/k-<run>-2.req             run feat_launch_check
7. wait    inbox/k-<run>-2.result.json           outcome done, failed 0
8. write   inbox/k-<run>-3.req             client quit
9. wait    inbox/k-<run>-3.result.json
10. wait   until the game process has exited, or latest.log holds
           CLIENT_ACTION side=CLIENT step=quit result=left; then read run/logs/latest.log
           before anyone launches again
```

**Why a timestamp in every id.** Neither folder is ever emptied by the toolkit. With a fixed id such as `k-001`, a second run's wait for `k-001.result.json` returns at once with the first run's answer, while the new request is never run and only refused `duplicateId`.

**Why step 10.** The `client quit` result is written when the command is dispatched. The client leaves at least 5 ticks and one second later, after up to 2 seconds more letting the connection drain, so a log read straight after the result file may not hold the quit yet.

The answer to step 3, once the player is in the new world:

```json
{
  "schemaVersion": 1,
  "id": "k-1793700000000-1",
  "request": "create test1 type=flat structures=false",
  "step": "create",
  "outcome": "done",
  "folder": "test1"
}
```

**Then read back:**

- `MENU_STEP side=CLIENT action=claimed id=k-<run>-1 step=create`, then `MENU_STEP action=started folder=test1`.
- `WORLD folder=test1` and `RELOAD trigger=serverStart`, then `INBOX action=opened operator=<owner> reason=localJoin` and `MENU_STEP action=done folder=test1`. Those last two come from different threads, the server's and the client's, so either may come first. Nobody typed `inbox open`; `reason=localJoin` says how it opened.
- `INBOX action=claimed id=k-<run>-2`, `BUNDLE_START bundle=feat_launch_check channel=inbox`, two `ASSERT outcome=pass`, the second proving `mode` defaulted to creative, then `BUNDLE_END failed=0`.
- `INBOX action=claimed id=k-<run>-3`, `CLIENT_ACTION action=requested step=quit`, `CLIENT_ACTION side=CLIENT step=quit result=left`, the inbox closing, and the end of the log. The world was saved as the game stopped.

**What would fool you:** a stale `status.json` in `client-inbox/`. The previous launch ended with `client quit`, which leaves the channel's file in place, so until this launch's first read the file is there with the old `startedAtMillis`, and a request written against it is refused `placedBeforeStart`. Compare the number, not the file's presence. A create refused `exists`: the second time you run this group, `test1` from the earlier run is still in `saves/`, nothing opens, and no inbox appears. Give each run a new name, or write `open test1` when reusing the world is what you mean. `cheats=false` on the create: the host may not run toolkit commands, so the inbox's opening is refused with `INBOX action=refused reason=localJoinNotOperator`, no inbox `status.json` appears, and nobody could type `inbox open` either. A paused game: without `noPauseOnLostFocus` applied at this launch, the game pauses when its window loses focus, so the create still answers (the channel runs at the menu, where nothing pauses) but the inbox requests wait unread until the game resumes. And a `quit` written to `client-inbox/` while the world is open is answered `inWorld` by a client older than 1.11.0: there, quit through the inbox; from 1.11.0 the channel leaves the world and then closes the game. A `done` for `k-<run>-3` says the client was asked; `result=left` says it began to leave. And a create that never answers, with no `MENU_STEP` after `started`: a Forge startup question or notice is holding the client, which then answers nothing, not even `timeout`. Give up on your own deadline and ask the owner to look at the screen.

### L. A right click with no person

The block of example A, clicked by the toolkit. You write the setup and the click; nobody touches the game.

**Once, by the owner:** `B:allowActions=true` under `client`, the inbox open (`B:enabled=true` under `inbox`, then typed, or by itself with `B:openOnLocalJoin=true`), and, for a window in the back, `B:applyOnJoin=true` with `B:noPauseOnLostFocus=true` under `client` before the launch.

```json
{
  "feat_rsblock_click": {
    "description": "The test block in front of the caller, looked at, right-clicked once by the toolkit, inspected before and after",
    "result": true,
    "commands": [
      "gamemode survival",
      "tp @s ~ ~ ~ -90 30",
      "setblock ~2 ~ ~ yourmod:redstone_block",
      "devtool log player_interaction on",
      { "command": "devtool inspect block ~2 ~ ~", "delayTicks": 5 },
      { "command": "devtool client use screenshot=rsblock_after", "delayTicks": 5 },
      { "command": "devtool inspect block ~2 ~ ~", "delayTicks": 10 },
      "devtool mark RSBLOCK_CLICKED"
    ]
  }
}
```

`tp @s ~ ~ ~ -90 30` turns you east and 30 degrees down, so the block two blocks east is under the crosshair (work out the angle for your own placement: the eye is 1.62 above the feet). Run it through the inbox: `run feat_rsblock_click`.

**Then read back:**

- `CLIENT_ACTION side=CLIENT step=use result=done target=block` with `targetX/Y/Z` equal to the block. If the target is another block, or `miss`, the aim is wrong and the rest proves nothing.
- `PLAYER_INTERACT` for the block: the server received the click.
- The two `BLOCK_INSPECT` records: off, then on.
- `SCREENSHOT side=CLIENT action=saved file=screenshots/rsblock_after-<tick>.png`: look at it for anything only a picture shows.
- `focus=false` on the click is normal when the game window is in the back; the click works the same.

**What would fool you:** a click refused `screenOpen` because a chat or menu was open (the record says so; close it with `client close`), a mob or an earlier block standing in the ray (the record's `target` names what was met), or a dying mob from an earlier run, which the client keeps for its 20-tick death animation and a click can still meet: wait 30 ticks after removing one.

### M. Waiting for the client instead of guessing a delay

From 1.10.0. Two holds that run together, each checked; a click on exactly the animal you meant; and a picture waited for rather than guessed.

```json
{
  "feat_waits": {
    "description": "Sneak and jump together, each hold checked; face and hit the probe pig and nothing else; picture it once saved",
    "stopOnFailure": true,
    "result": true,
    "commands": [
      "summon minecraft:pig ~2 ~ ~ {CustomName:\"probe\",NoAI:1b}",
      "devtool client key key.sneak hold 100 keepHold=true",
      "devtool client key key.jump hold 60 keepHold=true wait=done",
      "devtool client await key.sneak",
      "devtool client face @e[type=minecraft:pig,name=probe] wait=done",
      "devtool client attack expect=@e[type=minecraft:pig,name=probe]",
      "devtool screenshot after_hit 5",
      "devtool await screenshot after_hit",
      "devtool assert entity @e[type=minecraft:pig,name=probe] health 9",
      "devtool mark WAITS_DONE"
    ]
  }
}
```

**Then read back:**

- `AWAIT condition=client step=key mode=done result=done released=done heldTicks=60 outcome=satisfied` for the jump, then the same with `input=key.sneak heldTicks=100` for `client await key.sneak`: both holds ran their full time, together. The sneak had no `wait`, so the bundle went on while it ran, and `client await` came back for it.
- `CLIENT_ACTION action=requested step=attack expectUuid=<the pig> wait=done`, then `side=CLIENT step=attack result=done target=entity entityUuid=<the pig> alive=true health=10.00`, then `AWAIT condition=client expectUuid=<the pig> entityUuid=<the pig> outcome=satisfied`.
- `SCREENSHOT side=SERVER action=saved label=after_hit` before `AWAIT condition=screenshot outcome=satisfied`, and both before `MARK WAITS_DONE`: the file existed when the bundle went on.
- `ASSERT predicate=entity.health expected=9.00 observed=9.00 outcome=pass`: a bare hand does 1 damage to a pig, which has no armour. With a weapon, or a mob with armour, read `observed` once and use that.

**What would fool you:** a chat or menu left open, which fails the first waiting hold with `devtool.client.actionFailed` and `reason=screenOpen` and stops the bundle there (that is the point: without `wait=` the rest would have run against a player who never moved); a hold longer than its `waitTicks`, which times out while the client is still holding (give `waitTicks` above the hold's ticks); and a second pig named probe: the selectors have no `c=1` on purpose, so instead of picking the nearer pig the `face` is refused at once with `devtool.client.noTarget` (and an `expect=` alone would be refused with `devtool.client.ambiguousTarget`, the assert as `assert attribute` refuses several). With `c=1` each would quietly take the nearest pig. With a 1.9.0 client the waits and the attack's `expect` work, the records carry no `alive` or `health`, and `await screenshot` is refused `devtool.screenshot.noReport` (a `face ... expect=` would be refused `devtool.client.expectNeedsNewClient`; this example's `face` has no `expect`).

### N. Two clients, and one of them rejoins

From 1.10.0. A feature that shows one player something another player does. The operator, client A, drives the test through the inbox; client B is a second player on the same development server, who leaves and rejoins in the middle. The question each time is which client and which connection a result came from.

**Once, by the owner:** a dedicated development server and two development clients with toolkit 1.10.0, signed in with different names (here A is `Developer`, B is `Player2`), each launched from its own folder: two processes started from one folder write one `logs/latest.log` and one `screenshots` folder, as a client and a server do (see [Which process writes what](#which-process-writes-what)). B is a server operator too (`op Player2` at the server console), since every `devtool` command needs operator rights, and has `client.allowActions=true` in its own `devtool.cfg`. A opens the inbox, so A is the inbox operator.

```json
{
  "two_b_picture": {
    "description": "Ask client B for a picture and wait until B saved it",
    "stopOnFailure": true,
    "result": true,
    "commands": [
      "devtool mark B_PICTURE",
      "devtool screenshot b_view 5 Player2",
      "devtool await screenshot b_view"
    ]
  }
}
```

**Your steps:** write `run two_b_picture`. When its result is `done`, ask the person at B to type `/devtool client reconnect 3` in B's own chat. When B is back, write `run two_b_picture` again.

The picture goes in a bundle because the inbox's own `screenshot` line takes no player: it always pictures the inbox operator. A bundle the inbox starts runs as A, and `devtool screenshot <label> <delay> <player>` names B. The reconnect has to be typed at B: a `client` step always acts on its sender's own client, and everything the inbox runs has A as its sender, so `client reconnect` from the inbox, or from a bundle it starts, would send A away.

**Then read back** (all in the server's log):

Each record below is named by its type and the fields to check; other fields sit between them.

- The first run: a `SCREENSHOT` with `action=requested`, `label=b_view`, `target=Player2`, `requestTick=<T1>` and `file=screenshots/b_view-<T1>.png`; then a `SCREENSHOT` with `side=SERVER`, `action=saved`, `player=Player2`, `label=b_view` and `requestTick=<T1>`; then an `AWAIT` with `condition=screenshot`, `label=b_view`, `requestTick=<T1>` and `outcome=satisfied`. The file is in B's `screenshots` folder, not A's.
- B's reconnect: a `CLIENT_ACTION` with `action=requested`, `player=Player2`, `playerUuid=<B>`, `connection=<n>` and `step=reconnect`; a `CLIENT_ACTION` with `action=reported`, `playerUuid=<B>`, `connection=<n>` and `result=left`; after the return a `CLIENT_ACTION` with `action=reported`, `playerUuid=<B>`, `connection=<m>` and `result=done`, and a `CLIENT_ACTION` with `action=returned`, `uuid=<B>` and `connection=<m>`. `<m>` is a new number: the server numbers every connection at its hello.
- The second run: the same three records with `requestTick=<T2>`, later than `<T1>`.

**How each result is tied to its client and connection:** a `CLIENT_ACTION` by `playerUuid` (the client) and `connection` (which connection of it); A's records carry A's UUID, B's carry B's, and B's records after the rejoin carry the new number. A `SCREENSHOT` record carries neither: it names the client by `target` on the request and `player` on the saved record, and the request by `requestTick`, B's world tick when it was asked, which the saved record repeats. Two pictures under one label are told apart only by `requestTick`, so read the pair with the same tick.

**What would fool you:**

- An answer from client A. `devtool screenshot b_view 5` without the name, or the inbox's `screenshot b_view`, pictures the sender, A (`target=Developer`), and `${operator.*}` names A, never B. A `client` step written in the inbox or in a bundle it starts acts on A: its `CLIENT_ACTION` has A's `playerUuid`. Check `target`, `player` and `playerUuid` before reading a result as B's.
- A stale answer. A picture B had not taken when it left is failed on B's own client (`SCREENSHOT side=CLIENT action=failed reason=disconnected`, in B's log only) and never reaches the server, so no late `saved` appears for an old `requestTick`; a bundle still waiting on it ends `AWAIT outcome=cancelled reason=senderLost`. A respawn, close or quit B asked before leaving is forgotten at the logout, so an answer to it after the rejoin is dropped without a record. A `CLIENT_ACTION` with B's UUID and the old `connection` number therefore always comes from before the leave.
- The inbox closing. Only its own operator's leave affects it: a reconnect A asked suspends it until A is back, any other leave of A closes it (`reason=operatorLeft`). B leaving and rejoining does neither.

### O. A tooltip by hover, in a chest and in HEI's list

From 1.11.0. You want to check one item's tooltip where a person sees it: in a vanilla chest, and in HEI's ingredient list beside it. The tooltip view (`client tooltip`) draws a tooltip of your own inventory; a hover holds the game's pointer over a point of whatever screen is open, so that screen draws its own tooltip, HEI's included.

**Once, by the owner:** a 1.11.0 client with `B:allowActions=true` under `client`, the inbox open, and HEI installed for the second hover. A hover point is in the screen's GUI units, which follow the window size and the GUI scale, so keep both the same between the two bundles.

Two bundles: the first opens the chest and lists the screen, so you can read the points; the second hovers.

```json
{
  "feat_hover_open": {
    "description": "A chest with stone in its first slot, opened, listed and pictured",
    "stopOnFailure": true,
    "commands": [
      { "command": "setblock 0 4 2 minecraft:air", "toleratedFailures": ["commands.setblock.noChange"] },
      "setblock 0 4 2 minecraft:chest 0 replace {Items:[{Slot:0b,id:\"minecraft:stone\",Count:1b}]}",
      "tp @s 0.5 4 0.5 0 0",
      "devtool client face block 0 4 2 wait=server",
      "devtool client use wait=done",
      { "command": "devtool client screen wait=done", "delayTicks": 10 },
      "devtool screenshot chest_open 5",
      "devtool await screenshot chest_open"
    ]
  },
  "feat_hover_read": {
    "description": "The stone's tooltip in the chest and in HEI's list by hover, then a picture with the pointer parked",
    "stopOnFailure": true,
    "result": true,
    "commands": [
      "devtool client hover 168 77 item=minecraft:stone screenshot=hover_chest screenshotHide=toasts wait=done",
      "devtool client hover 343 36 item=minecraft:stone screenshot=hover_hei screenshotHide=toasts wait=done",
      "devtool client pointer park wait=done",
      "devtool screenshot chest_parked 2",
      "devtool await screenshot chest_parked",
      "devtool client pointer release wait=done",
      "devtool client close wait=done"
    ]
  }
}
```

**Your steps:** write `run feat_hover_open`. In the client's log, `SCREEN_INFO` gives the screen's `width`, `height` and `scale`, and `SCREEN_SLOT slot=0` the chest's first slot, whose `x` and `y` are its top left corner: its centre is 8 further each way. Say it reads `x=160 y=69`: the chest's point is 168, 77. HEI draws its list itself, so the list is not in the screen's records; read its point off the picture `chest_open` instead: a pixel of the picture divided by `scale` is a GUI unit, so at `scale=2` an item drawn around pixel 686, 72 is at 343, 36. Put your numbers in the second bundle, then write `run feat_hover_read`.

**Then read back** (the `HOVER` and `POINTER` records are the client's):

- `HOVER side=CLIENT x=168 y=77 placed=true tooltip=drawn item=minecraft:stone line1=Stone picture=saved restored=true`, then on the server `AWAIT condition=client step=hover outcome=satisfied`. The pointer was placed, a tooltip was drawn for stone, the picture was saved, and the pointer went back: four separate facts.
- The same for HEI's point. HEI adds the mod's name as a further line: `line2=Minecraft` in the toolkit's own check with HEI 4.38.1.
- `POINTER action=parked parked=true` with the corner's `x` and `y`, and the picture `chest_parked`: look at it for no tooltip and no highlighted slot. Then `POINTER action=released restored=true`.

**What would fool you:**

- `tooltip=notObserved` does not mean there was no tooltip: only a tooltip drawn through Forge's tooltip drawing is seen. Look at the picture before you conclude. With `item=`, such a hover fails `devtool.client.noTooltip`, and that failure is a question to answer from the picture, not a verdict.
- A point read at one window size and used at another. The GUI units move with the window and the GUI scale; list the screen again when either may have changed.
- A toast over the tooltip. In the toolkit's own check a recipe toast covered the first line of HEI's tooltip in the picture, while the record had the lines; `screenshotHide=toasts` leaves the toasts out.
- A hover without `wait=done`. Its `item=` check then only writes `result=failed reason=wrongItem` (or `noTooltip`) in the client's record, and the bundle goes on as if it had passed.

### P. A mod's config screen: a click and typing

From 1.11.0. You want to check that your mod's config screen takes a value typed into one of its fields, with nobody at the keyboard. In single player a config screen pauses the game, which holds every bundle step and command inbox request until it closes, so work on it through the client request channel: from the title screen as here, or in a single-player world while the screen pauses it, where the channel takes the same `screen`, `screenshot`, `click` and `type` (open it there with `client config yourmod` as a bundle's last step, since the channel's `config` is a menu step). On a dedicated server the same steps work in a world, in a bundle, on an entry that stays enabled in a world (see below): `client config yourmod`, `client click at ...`, `client type ...`.

**Once, by the owner:** a 1.11.0 client with `client.requestChannel=true` in its `devtool.cfg`, launched to the title screen.

**Your steps**, every request through `.tmp` and a rename, each written after the previous one's result, with a timestamp `<run>` in every id as in example K:

```
1. write  client-inbox/p-<run>-1.req   config yourmod
2. write  client-inbox/p-<run>-2.req   screen
3. write  client-inbox/p-<run>-3.req   screenshot cfg_before
4. write  client-inbox/p-<run>-4.req   click at 282 56
5. write  client-inbox/p-<run>-5.req   type key=end
6. write  client-inbox/p-<run>-6.req   type key=backspace times=5
7. write  client-inbox/p-<run>-7.req   type 9
8. write  client-inbox/p-<run>-8.req   screenshot cfg_typed
9. write  client-inbox/p-<run>-9.req   click button label=Done
```

A config screen keeps its entries outside its button list, so `screen` lists the Done button but not the fields. Read the field's point off `cfg_before`, a pixel divided by the `scale` that `screen`'s `SCREEN_INFO` record gives, as in example O; 282, 56 stands for your field's point. The click focuses the field; `key=end` puts the cursor at the end of its text, since the click leaves it where it landed; the backspaces clear up to five characters; then `9` is typed. Ctrl+A is not offered, so a field is cleared with editing keys.

**The answers:**

- 1: `done` with `modid=yourmod`, `screen=net.minecraft.client.gui.GuiMainMenu` (the screen it opened over, which its Done returns to) and `showing`, the config screen's class: Forge's `net.minecraftforge.fml.client.config.GuiConfig` for a mod whose config is built from `@Config` classes, or the mod's own screen. The client's `CONFIG_SCREEN` record says the same the other way round: the config screen's class as `screen`, and `parent=net.minecraft.client.gui.GuiMainMenu`. `noMod` means no mod has exactly that id; `noConfigScreen`, that its Config button in the Mods list is disabled.
- 4: `done` with `route=queue`: the click went through the mouse queue, as a person's does.
- 6 and 7: `done` with `typed` and `fieldText`, the focused field's text afterwards: after 7, `fieldText=9`. No `fieldText` means no vanilla text field had the focus, so the typing went elsewhere: click the field again.
- 9: `done` with `showing=net.minecraft.client.gui.GuiMainMenu`.

**Then read back** what the mod kept: its config file under `config/`, or its own log line, written when Done saved the value. The answers say what the screen showed; the file says what the mod accepted.

**What would fool you:**

- `fieldText=9` is the text in the field, not a value the mod took. In the toolkit's own check with Intrinsic Backpack's config screen, `9` typed into a field it was out of range for turned the entry's label red, and the answer still said `fieldText=9`.
- A typed letter on a screen with no focused field acts as that key would, since each character travels with the key a US keyboard layout types it with: in the toolkit's own check a typed `e` closed an open inventory.
- The same steps in a single-player world: `client config yourmod` opens the screen and the game pauses, so the bundle's later steps wait until it closes. Steps 2 to 9 then go through the channel, which takes them on the paused screen, each answer with `paused=true`; the channel's `config` itself is answered `inWorld` there. In a world, an entry that needs a restart is drawn disabled and takes no typing, so choose one that stays enabled; in the toolkit's own check no text or number entry of Intrinsic Backpack's screen stayed enabled in a world, so typing into a config field there was not shown. The last step's Done closes the screen, the game runs again, and the bundle goes on.

### Q. A turn after a teleport, checked on the server

From 1.11.0. You teleport the player, turn the view straight down, and place a torch on the floor, and the server must see the turn before the click. After a `tp`, the server ignores the client's rotation until the client confirms the teleport, and when the client then stands more than a quarter block from where the server expects it, the server sends the position again with the rotation it last had, which can undo a turn made in between. From 1.11.0 the server holds `look` and `face` until no teleport is pending, and every later client step of the same player waits behind them. The order to use: the `tp`, then the turn in the next step, with `wait=server` when the next step depends on where the server thinks you look.

```json
{
  "feat_torch_after_tp": {
    "description": "Teleport, look straight down, hold a torch, and place it on the floor, in that order on the server",
    "stopOnFailure": true,
    "result": true,
    "commands": [
      "replaceitem entity @s slot.hotbar.0 minecraft:torch 1",
      "tp @s 0.5 4 0.5 0 0",
      "devtool client look 0 90 wait=server",
      "devtool client select 0 wait=server",
      "devtool client use wait=done",
      { "command": "devtool inspect block 0 4 0", "delayTicks": 2 }
    ]
  }
}
```

**Then read back:**

- `CLIENT_ACTION action=requested step=look heldForTeleport=<ticks>`: the ticks the turn was held for the teleport (1 in the toolkit's own single-player check, after a `tp` of about half a block). `0` means nothing was pending.
- `AWAIT condition=client step=look mode=server serverPitch=90.00 outcome=satisfied`, with `clientPitch` beside it: the server saw the turn. Then `AWAIT ... step=select mode=server slot=0 serverSlot=0 outcome=satisfied`.
- `CLIENT_ACTION side=CLIENT step=use result=done target=block targetY=3 face=up held=minecraft:torch`, and `BLOCK_INSPECT block=minecraft:torch` at 0 4 0.

**What would fool you:**

- `wait=done` alone. It passes once the client has turned, also when the server's re-sent position undid the turn a tick later; `wait=server` passes only when the server sees it, and otherwise fails `devtool.client.serverMismatch` with the client's and the server's values side by side.
- A turn put before the `tp`, or a `delayTicks` guess after it. The hold applies to turns after the `tp`; one sent before it is undone by the teleport itself.
- A teleport that stays unconfirmed (a client that stops answering, a paused single player): the turn fails `devtool.client.teleportPending` after 40 ticks, and the steps held behind it fail with it. A paused single player also sends no held slot, so `select ... wait=server` waits there until the game runs.

### R. Waiting for a record or a log line

From 1.11.0. Wait on what the game wrote instead of a guessed delay: a toolkit record, a line in your client's log, and your mod's own line in the server's log.

```json
{
  "feat_wait_lines": {
    "description": "Wait for a saved picture's record, for the client's chat line of a second picture, and for the mod's own server line after a click",
    "stopOnFailure": true,
    "result": true,
    "commands": [
      "devtool screenshot shot1",
      "devtool await record SCREENSHOT action=saved label=shot1",
      "devtool screenshot shot2 5",
      "devtool await log client \"Saved screenshot\"",
      "devtool client use",
      "devtool await log server \"charge=100\" 200"
    ]
  }
}
```

The last step waits for a line your mod logs on the server when the right click charges its block, here the message `charge=100`. A log wait matches the logged message only: the time, the thread and the logger's name that the log file puts before it (`[yourmod]:`) are not part of it, so leave them out of the text. `200` after the text is the time limit. The quotes are not needed here, since only a last word that is all digits is read as the time limit and `charge=100` is not one; they would be needed for a text such as `charge 100`.

**Then read back:**

- `SCREENSHOT side=SERVER action=saved label=shot1`, then `AWAIT condition=record waitedFor="SCREENSHOT action=saved label=shot1" matchedType=SCREENSHOT matchedTick=<tick> outcome=satisfied`.
- `AWAIT condition=log source=client player=<you> waitedFor="Saved screenshot" matchedLine="[CHAT] Saved screenshot as shot2-<tick>.png" outcome=satisfied` (the line as the toolkit's own check saw it), and in the client's log its own `AWAIT side=CLIENT condition=log source=client outcome=satisfied`.
- `AWAIT condition=log source=server waitedFor=charge=100 matchedLine=... outcome=satisfied`, where `matchedLine` is your mod's message without the logger's name, then `BUNDLE_END failed=0`.

**What would fool you:**

- A line written before the wait started. Only lines and records written after the step starts count, so start the wait before the thing that writes them: the second picture has a 5-tick delay, and the `use` has no `wait=done`, because the server can log the mod's line before the client's report comes back, and a wait started after the report would never see it (`devtool.wait.timeout` with `waitedFor`).
- A record wait after a log wait for the same picture, or the other way round. The client logs "Saved screenshot" before the server writes `SCREENSHOT action=saved`, so wait for one of them. A picture with `hide=`, or at a menu, prints no chat line at all.
- A client record. `await record` sees only the server's records, so a `HOVER` or a `SCREEN_INFO` never answers it; wait for a client step with `wait=done`.
- Single player. Both sides write one log there, so `await log server` also sees the client's lines; on a dedicated server, `await log client` is the one that watches your client.

### S. Two clients in a race, and a trace that only looks like a pass

From 1.11.0. Your mod has an altar that holds one diamond: the first player who presses its Apply button gets the enchantment, and every later Apply is answered `stale`. The test needs two players at one altar, the second one's Apply released only once the first one's has been handled, and proof that the server handled both. The proof is the losing client's `stale` answer, not the inventories: a run where the second Apply never reached the server leaves the inventories exactly as a passing run does.

**Once, by the owner:** a dedicated development server and two development clients with toolkit 1.11.0, signed in with different names (here A is `Developer`, B is `Player2`), each launched from its own folder, so there are three logs: the server's `logs/latest.log` and each client's own. Both clients have `client.allowActions=true`; A opens the inbox, so A is the inbox operator. B needs no operator rights and types nothing: the bundle sends B's steps with `client for Player2`.

**Your mod's logging** for this test: on the server, `selection player=<name> valid=true` when a player has picked a valid enchantment in the altar's screen (its own ready state, more than "the screen is open"), and `apply player=<name> result=applied_ok|stale` for each Apply it handles; on each client, `answer=<result>` when the server's answer arrives. The altar is at 0 4 3, with a Select and an Apply button in its screen.

```json
{
  "duel_altar": {
    "description": "Two players, one altar, one diamond: B applies first, which releases A's apply; A must get the stale answer",
    "stopOnFailure": true,
    "result": true,
    "commands": [
      "devtool mark DUEL_START",
      "devtool await client Player2 600",
      "tp @s 0.5 4 1.5 0 0",
      "tp Player2 0.5 4 5.5 180 0",
      "devtool client face block 0 4 3 wait=server",
      "devtool client for Player2 face block 0 4 3 wait=server",
      "devtool client use wait=done",
      "devtool client for Player2 use wait=done",
      { "command": "devtool client click button label=Select", "delayTicks": 10 },
      "devtool await log server \"selection player=Developer valid=true\"",
      "devtool client for Player2 click button label=Select",
      "devtool await log server \"selection player=Player2 valid=true\"",
      "devtool mark BOTH_READY",
      "devtool client for Player2 click button label=Apply",
      "devtool await log server \"apply player=Player2 result=applied_ok\"",
      "devtool client click button label=Apply",
      "devtool await log client \"answer=stale\"",
      "devtool mark BOTH_ANSWERED"
    ]
  }
}
```

**Your steps:** write `run duel_altar`, and wait for its answer. Then write `inspect inventory Developer` and `inspect inventory Player2`, and read the three logs.

How the bundle coordinates the two clients:

- `await client Player2 600` is the ready signal for B's client: it passes once B is online with a toolkit client that said hello (`CLIENT_HELLO`), so a step sent to B is not refused only because B is still joining. Each `await log server ... valid=true` is the ready signal your mod defines.
- The two turns after the `tp` lines are held until each player's teleport is confirmed, B's forwarded one included (example Q).
- B's Apply is a forwarded step, and A's Apply is not sent until the server has handled B's: the release signal is your mod's own server line `apply player=Player2 result=applied_ok`, waited for with `await log server`, not the toolkit's `CLIENT_ACTION` report of B's click, which says only that the click reached B's screen. So the forwarded step, once the server has handled it, releases the other client's step. A's Apply is then the one that must be answered `stale`, and `await log client` waits for that answer in A's own log.
- The clicks carry no `wait=done`. The server can log the mod's line before the client's report of the click comes back, and a log wait counts only lines written after it starts (example R).

**A time limit names who or what is missing.** When B never joins, `await client` ends `AWAIT condition=client player=Player2 online=false outcome=timedOut`, and the run's failure is `devtool.wait.timeout` with the detail `player=Player2`, in the `ERROR` record and the inbox answer's `detail`. When B's selection never reaches the server, the failure names the event: `waitedFor=selection player=Player2 valid=true`. When B leaves during a wait on its step, the wait ends `reason=targetLost` with `devtool.wait.cancelled: player=Player2`.

**A passing run** (each record named by its type and the fields to check):

- Server log: `CLIENT_HELLO player=Player2` with its `playerUuid`, `connection`, `clientVersion=1.11.0` and `allowActions=true`; `AWAIT condition=client player=Player2 online=true outcome=satisfied`.
- Server log: for each of B's steps, `CLIENT_ACTION action=requested player=Player2 forwardedBy=Developer` and `action=reported player=Player2 forwardedBy=Developer`; A's own steps have `player=Developer` and no `forwardedBy`.
- Server log, in this order: `selection player=Developer valid=true`, `selection player=Player2 valid=true`, `MARK BOTH_READY`, `apply player=Player2 result=applied_ok`, `apply player=Developer result=stale`.
- A's log: `answer=stale` and its own `AWAIT side=CLIENT condition=log outcome=satisfied`.
- Server log: `AWAIT condition=log source=client player=Developer outcome=satisfied`, `MARK BOTH_ANSWERED` and `BUNDLE_END failed=0`.
- B's log: its own `CLIENT_ACTION side=CLIENT step=click result=done forwardedBy=Developer` records, and `answer=applied_ok`.
- Inventories: B's pickaxe enchanted, A's not, and the altar empty.

**An inconclusive run**, which the bundle stops instead of passing:

- The same up to `apply player=Player2 result=applied_ok`, and the server's `CLIENT_ACTION action=reported player=Developer step=click result=done`: A's click reached A's screen.
- No `apply player=Developer` line on the server and no `answer=stale` in A's log: the server never handled A's Apply (the click landed beside the button, or the screen had closed, or the mod dropped the request).
- `AWAIT condition=log source=client waitedFor=answer=stale outcome=timedOut`, `BUNDLE_END failed=1 stoppedEarly=true`, and the inbox answer's `firstFailure=devtool.wait.timeout`.
- Inventories: B's pickaxe enchanted, A's not, and the altar empty: the same as the passing run. Without the last wait the bundle would have ended `failed=0` here. Nothing in the inventories tells the two runs apart; only the second answer does.

**What would fool you:**

- A step meant for B sent to A. Without `client for Player2` a step acts on the bundle's own player, A. Check `player` and `forwardedBy` on every `CLIENT_ACTION` before reading it as B's.
- One log for three processes. Clients launched from one folder share one `latest.log` and one `screenshots` folder; launch each from its own, and read the `side=CLIENT` records of each client in its own log.
- B said hello without allowing actions. `CLIENT_HELLO` has `allowActions=false` then, and B's first step is refused `devtool.client.notAllowed`, naming Player2.
- A click reported `done`. It means the click reached the screen, not that the server handled what the button asks: the mod's own line on the server, and the answer in the client's log, are the evidence.

### T. Short recipes from 1.13.0

From 1.13.0. Six small pieces to put inside your own bundles. What each needs is said with it: the server is 1.13.0 in every one, and the client's version varies. The read-back lines are excerpts: the fields shown are in record order, and others are left out.

**Wait for the client's hello before the first client step.** Right after a join, the first client step can be refused only because the client has not said hello yet. Put this first:

```json
"devtool await client Developer 600"
```

Needs a 1.13.0 server for the new fields; any client with the toolkit at 1.4.0 or later passes it (an older one says no hello, so `toolkitClient=false`). Read back `AWAIT condition=client outcome=satisfied player=Developer online=true toolkitClient=true hello=true clientVersion=1.13.0 allowActions=true`. It passes with `allowActions=false` too, and then every client step is refused `devtool.client.notAllowed`, so read that field before going on. A timeout's detail carries the same fields, so `toolkitClient=false` (no toolkit) tells itself apart from `hello=false` (still joining).

**Hold one binding and press another.** A step without `keepHold=true` ends the running holds first (`released=nextAction`):

```json
"devtool client key key.sneak hold 60 wait=started",
"devtool client key key.jump press keepHold=true wait=done",
"devtool client await key.sneak"
```

Nothing here is new in 1.13.0: `keepHold=true` needs a 1.9.0 client, the waits a 1.10.0 server. Read back the sneak's `CLIENT_ACTION side=CLIENT step=key result=started binding=key.sneak`, the jump's `step=key result=done binding=key.jump` while the sneak is still down, and then `AWAIT condition=client outcome=satisfied input=key.sneak result=done released=done heldTicks=60`. Without `keepHold=true` on the jump, the sneak would end `released=nextAction` and `client await key.sneak` would fail with `devtool.client.releasedEarly`.

**A tooltip over the creative inventory's block icons, with a picture.** In creative the inventory key opens the creative tabs, whose slots draw 3D block icons:

```json
"gamemode 1 @s",
"devtool client inventory wait=done",
"devtool client screen wait=done",
"devtool client tooltip container 0 screenshot=creative_tip wait=done",
"devtool await screenshot creative_tip"
```

The tooltip and the screen read need a 1.9.0 client, a hover 1.11.0; waiting for the step's picture needs a 1.13.0 client and server. `SCREEN_INFO` names `net.minecraft.client.gui.inventory.GuiContainerCreative`, and its `SCREEN_SLOT` records give each slot's corner. The tooltip's `CLIENT_ACTION` has `line1`, the first item of the open tab, and `SCREENSHOT side=SERVER action=saved label=creative_tip` comes before the wait passes. To see it as a person's mouse would, hover instead at a slot's centre (its `x` + 8 and `y` + 8 from `SCREEN_SLOT`): `devtool client hover <x> <y> screenshot=creative_hover wait=done`, then `devtool await screenshot creative_hover`; judge the picture. When the step is refused before its picture (no screen open, a slot out of range), the wait fails at once with `devtool.screenshot.failed` and the detail `step-refused:<reason>` rather than timing out.

**Open a chest and wait for its screen.** The screen comes from the server a round trip after the click:

```json
"devtool client face block 0 4 2 wait=server",
"devtool client use wait=done",
"devtool client await screen net.minecraft.client.gui.inventory.GuiChest 100",
"devtool client screen"
```

`client await screen` needs a 1.13.0 client and server. Read back `AWAIT condition=client outcome=satisfied step=screenWait screen=net.minecraft.client.gui.inventory.GuiChest`, then `SCREEN_INFO screen=net.minecraft.client.gui.inventory.GuiChest container=true`. A modded chest whose screen is its own class fails `devtool.wait.timeout` after the 100 ticks with `reason=timeout`; name its class, or leave the class out to take any screen.

**A respawn as a single inbox request.** The request file holds one line:

```
client respawn wait=done
```

This needs a 1.13.0 server only: the client is sent a plain respawn. The answer comes when the respawn is reported, not at dispatch: `outcome=done` with `waited=true` and `durationTicks`, or `outcome=failed` with `reason=commandFailed`, the step's failure key in `key` (`devtool.client.actionFailed` when the client refused or failed it) and the client's reason in `detail`. A living player is refused at once with `devtool.client.notDead`, answered the same way. It runs as the one-step bundle `inbox-request-<id>`, which may run with the operator dead.

**Hurt a player after the protection.** For 60 ticks after a login or respawn the game refuses every source but `outOfWorld`:

```json
{
  "hurt_after_respawn": {
    "description": "A hit inside the respawn protection is refused; one after it lands",
    "operatorMayDie": true,
    "result": true,
    "commands": [
      "gamemode 0 @s",
      "kill @s",
      "devtool client respawn wait=done",
      "devtool inspect player",
      "devtool hurt @s 4",
      { "command": "devtool hurt @s 4", "delayTicks": 61 },
      "devtool mark HURT_DONE"
    ]
  }
}
```

`hurt` and `spawnProtectionTicks` need a 1.13.0 server only; a respawn's `wait=done` is the server's, from 1.11.0. Read back `PLAYER_INSPECT spawnProtectionTicks=<above 0>`, then `HURT source=generic amount=4.00 resetCooldown=false accepted=false healthBefore=20.00 healthAfter=20.00 spawnProtectionTicks=<above 0>`, then the second `HURT accepted=true healthBefore=20.00 healthAfter=16.00 spawnProtectionTicks=0` (`generic` passes armour points, and the respawned player wears none, so the full 4 lands). A player in creative refuses it too, by the game's own rule, hence the `gamemode 0`. A hit that kills the running bundle's operator writes `ENTITY_DAMAGE` first when `entity_damage` is on, then `OPERATOR_DEATH`, then `HURT`.

### U. Short recipes from 1.15.0

From 1.15.0. The read-back lines are excerpts: the fields shown are in record order, and others are left out.

**Let the person use the computer while a test runs.** In `run/config/devtool/devtool.cfg` of the test game, before it starts:

```
client {
    B:leaveMouseAlone=true
}
```

Read back `MOUSE_POLICY side=CLIENT action=installed` once at game start; without that line the setting is not on. Every input record then says `mouseHeld=false`, until the person clicks inside the window to play. The window itself can still open in front of the others. Leave the setting off when the mod under test reads the real mouse itself.

**One picture of what two players see.** Two clients with 1.15.0, `Alex` and `Bobby`, on one server. The first picture shows Alex from the front (`180`; `90` is Alex's left side), the second is what Bobby sees:

```json
{
  "duel_pictures": {
    "description": "Both players' clients take a picture in the same tick",
    "result": true,
    "commands": [
      "devtool await client Alex 600",
      "devtool await client Bobby 600",
      "devtool screenshots duel 10 Alex@180,0,4 Bobby hide=hud"
    ]
  }
}
```

The last command waits for both. Read back `SCREENSHOT_GROUP label=duel asked=2 saved=2 failed=0 missing=0 requestTick=1236 tickSpread=0`, then one `SCREENSHOT_GROUP_PLAYER` each with `outcome=saved` and its `file`, such as `screenshots/duel-Alex-1236.png`, in that client's own folder. `tickSpread` is how many ticks apart the two pictures are. A player who cannot take one is named before any picture is asked (`devtool.screenshots.refused`).

**Check a long bundle first.** Two requests in the inbox, the second only when the first is `done`:

```
check my_long_test
run my_long_test
```

A bundle whose command 138 is `devtool ride mount ...` and that starts no test session answers the check with `outcome=failed`, `reason=commandFailed`, `detail=devtool.bundle.problems`. Read back `BUNDLE_CHECK kind=problem bundle=my_long_test index=138 command="devtool ride mount ..." reason=noSession`, then `BUNDLE_CHECK kind=counts` with `problems=1`. Add `devtool session start <name>` before it, `reload`, and check again. The lines with `kind=notChecked` are the ones only the run can judge.

**Two worlds in one launch.** With the settings of worked example K, in the client request channel's folder, `client-inbox/`, and between them your bundle in the command inbox:

```
client-inbox/w-<run>-1.req    create world_a type=flat structures=false
inbox/w-<run>-2.req           run test_a
client-inbox/w-<run>-3.req    leave
client-inbox/w-<run>-4.req    create world_b type=flat structures=false
inbox/w-<run>-5.req           run test_b
client-inbox/w-<run>-6.req    quit
```

Take world names that are new for this launch: a name already in `saves/` is refused `exists`. Wait for each result before you write the next request, and for `inbox/status.json` to name the new world before each `run`. Read back for the `leave` `MENU_STEP action=done step=leave leftWorld=true saved=true screen=net.minecraft.client.gui.GuiMainMenu`. Opening another world stops the first one's test session (`SESSION_STOP reason=worldChanged`), so `test_b` starts its own.

## Limits

**It does not play the game.** The toolkit prepares, records, and reports. On a client that has allowed it, it takes four lifecycle steps (leaving and rejoining, Respawn on the death screen, closing the open screen, closing the game) and, from 1.7.0, small player actions: choose a hotbar slot, right or left click, hold one of those inputs for a time, drop the held item, open the inventory, show an item's tooltip (see [Player actions](#player-actions)); from 1.9.0 also keys by name, turning and facing, the camera view, emulated focus, and clicks, scrolls and tooltips in an open screen; from 1.11.0 also holding the pointer over a point of a screen, typing text and editing keys into a screen, and opening a mod's config screen, on its own client or, with `client for`, on another player's; from 1.13.0 also Shift, Ctrl or Alt held through a hover or a button or point click, a wait for a screen to open, and a forced game focus for a window in the back. With the client request channel on, it takes fourteen requests: at a menu, create a world, open a save (reporting or answering the question it asks as it opens), connect to a local server, quit, list or picture the screen on show, picture a mod's entry in the Mods list, and from 1.11.0 hover, park the pointer, click, type, and open a mod's config screen; in a world, close a screen that pauses single player, from 1.11.0 quit, and from 1.15.0 leave to the title screen. It chooses nothing else in a menu; dragging items across slots, Ctrl key combinations, input it has no step for, and anything a test needs judged by eye, stay a person's.

**It can close the game, but not start it.** `client quit` and the channel's `quit` end the game process. Starting the game again is the owner's, since no toolkit runs until it has started.

**It does not know about your mod.** Every record is generic: blocks placed, entities damaged, items used. A modded tile entity's class is named; its contents are not interpreted, because interpreting them would require knowing how that mod works.

**It is not a substitute for your mod's own logging.** It can tell you 3 damage was dealt, by whom, to what, and when. It cannot tell you which branch of your damage calculation ran. **Most of what you need to establish about your own feature is a decision your code made, and only your code can record that.** Add logging to the mod under test and read both in the same file; that colocation is the point.

**It does not judge your mod.** Records are facts. An assertion compares one observation with one value you declared, and its verdict says only that the observation matched or did not match that value. It never says the mod is right or wrong, and it cannot know what the value should have been. Deciding is your job.

**A dense log is not discriminating evidence.** If you design a test around the facts this toolkit happens to record, rather than around the facts that would separate a pass from the ways a failure can look like a pass, you will get a long log that proves nothing.
