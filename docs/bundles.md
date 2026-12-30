# Bundle file format

Bundles live in `config/devtool/bundles/`, outside any world save. The directory is scanned recursively, so subdirectories are fine.

## Shape

A file is a JSON object mapping bundle names to definitions.

```json
{
  "spell_damage_setup": {
    "description": "Prepare one target for manual spell damage testing",
    "stopOnFailure": true,
    "commands": [
      "gamemode creative @p",
      "devtool arena reset",
      "summon minecraft:zombie ~3 ~ ~ {CustomName:\"target\",NoAI:1}",
      { "command": "devtool mark SETUP_COMPLETE", "delayTicks": 20 }
    ]
  }
}
```

- `description` is optional.
- `stopOnFailure` defaults to **true**. Setup bundles build on each other, so continuing past a failure usually produces a half prepared environment.
- `commands` is required. Each entry is either a bare string or an object with `command` and an optional `delayTicks` and `toleratedFailures`, or from 1.14.0 `expectFailure`: the failure the command must end with to pass.
- `operatorMayDie` is optional and defaults to `false` (from 1.11.0). See [When the operator dies](#when-the-operator-dies).
- `trace` is optional and defaults to `false`. When `true`, a `BUNDLE_STEP` record is written just before each command runs, carrying the tick it became due and the tick it ran on. Turn it on when a delay is not doing what you expected.
- `result` is optional and defaults to `false`. When `true`, a JSON file is written when the run ends, under `results` beside the toolkit configuration, named `<bundle>-<startTick>.json`. It lists the run's assertions, failures, markers, checkpoints, waits and tolerated steps, copied from the same records the log received. The log stays complete without it.

## Expected failures

An idempotent reset fails when there is nothing to reset. `effect @s clear` reports `commands.effect.failure.notActive.all` when no effect is active, and under the default `stopOnFailure` that halts the bundle before the real setup runs.

Declare the failure you expect:

```json
{
  "command": "effect @s clear",
  "toleratedFailures": ["commands.effect.failure.notActive.all"]
}
```

That command may now fail **with that key only**. Any other failure, including a typo in the same command, still fails the bundle. Turning `stopOnFailure` off would have hidden those too, which is why this is per command and per key rather than a switch.

**Finding the key.** Run the command once and read the `ERROR` record. Its `detail` field is the key.

**A tolerated failure is not a silent success.** The outcome is recorded as successful, with a note naming the tolerated key, so a reader can still tell that the command did nothing. Each tolerated command also writes one `TOLERATED` record with the bundle, its hash, the command's index, its text after placeholder substitution, the `key`, and from 1.10.0 its `source`: `declared` when the step declared the key, `builtIn` for the list below. `BUNDLE_END` counts them in `tolerated`, and from 1.10.0 splits the count into `toleratedBuiltIn` and `toleratedDeclared`. A declared key is counted as declared even when the list also covers it. `executed` and `failed` keep their meaning: a tolerated command is executed and not failed.

| Command | Tolerated without a declaration when it fails with |
| --- | --- |
| `kill` | any of the keys below |
| `clear` | any of the keys below |
| `effect <target> clear` | any of the keys below |
| `scoreboard players reset` | any of the keys below |
| `scoreboard players tag <target> remove` | any of the keys below |

The keys: `commands.generic.selector.notFound`, `commands.generic.entity.notFound`, `commands.generic.player.notFound`, `commands.clear.failure`, `commands.effect.failure.notActive`, `commands.effect.failure.notActive.all`. Each means only that nothing matched or there was nothing to remove. These commands remove something, so a teardown run twice is already where it wanted to be; they still write a `TOLERATED` record, with `source=builtIn`.

Every other command that matches nothing fails unless its step declares the key: `testfor`, `execute`, `tp`, `teleport`, `give`, and any command not in the table, another mod's included. A check that matches nothing has given its answer, and it is reported. Changed in 1.10.0: up to 1.9.0 the first three keys and `commands.clear.failure` were tolerated for every command, so a `testfor` or an `execute` that matched nothing passed. A bundle that relied on that declares the key on the step: `{ "command": "tp @e[tag=probe] 0 64 0", "toleratedFailures": ["commands.generic.selector.notFound"] }`.

Two vanilla keys you will often want to declare, because they are the second run of an idempotent setup:

- `commands.fill.failed`: `fill` changed no block, because the region already is the block you asked for.
- `commands.setblock.noChange`: `setblock` found the block already there.

Neither is tolerated unless you declare it, per command: `{ "command": "fill -2 99 -1 2 99 4 minecraft:stone", "toleratedFailures": ["commands.fill.failed"] }`. A setup run twice then ends `failed=0 tolerated=1`, and its inbox `run` answers `done`, instead of reporting a failure on every run after the first.

The toolkit's own failure keys are tolerated the same way, by declaring them:

| Key | When |
| --- | --- |
| `devtool.wait.timeout` | A wait or an armed checkpoint ran out of time |
| `devtool.wait.cancelled` | A wait became impossible, for example the caller changed dimension |
| `devtool.client.actionFailed` | From 1.10.0, a step waiting on its client: the client refused, failed or left the action |
| `devtool.client.releasedEarly` | From 1.10.0, a waiting hold or turn ended before its ticks ran out |
| `devtool.client.wrongTarget` | From 1.10.0, a step with `expect=`: the client reported another entity under the crosshair, or none |
| `devtool.client.targetDead` | From 1.10.0, a step with `expect=`: the client reported the expected entity dying or dead |
| `devtool.client.ambiguousTarget` | From 1.10.0, an `expect=` matches several entities |
| `devtool.client.expectNeedsNewClient` | From 1.10.0, `face ... expect=` asked of a client older than 1.10.0 |
| `devtool.client.waitOutsideBundle` | From 1.10.0, `wait=`, `expect=`, `client await` or an `await` of a picture, a client, a record or a log line typed outside a bundle; from 1.12.0 also `hold ... wait=done` and `dimension move ... wait=arrived`; from 1.13.0 also `client await screen`. From 1.13.0 a single inbox request with `wait=started` or `wait=done` is not refused: it is answered when its wait ends |
| `devtool.screenshot.noReport` | From 1.10.0, `await screenshot` for a client older than 1.10.0, which does not report its pictures; from 1.13.0, for a picture a client step asked with `screenshot=`, a client older than 1.13.0 |
| `devtool.screenshots.refused` | From 1.15.0, a player named in `devtool screenshots` is not online, has no toolkit, or has one too old for the picture. None was asked |
| `devtool.screenshots.incomplete` | From 1.15.0, not every picture of a `devtool screenshots` was saved; the detail names each player with `failed`, `left` or `late` |
| `devtool.tour.incomplete` | From 1.16.0, a `devtool tour` did not save every picture, or its player is not back; the detail says how many, `endedBy`, and why for each place |
| `devtool.tour.active` | From 1.16.0, a `tour`, `hold`, `hold release`, `ride mount`, `client look` or `client face` for a player who is on a tour |
| `devtool.tour.playerRequired` | From 1.16.0, the console or the server's inbox asked a `tour` without `player=` |
| `devtool.walk.incomplete` | From 1.17.0, a `walk start ... wait=done` ended by something else than the person's own key; the detail says `endedBy` |
| `devtool.walk.active` | From 1.17.0, a `walk start`, `tour` or `hold` for a player who is on a walk |
| `devtool.walk.noPlaces` | From 1.17.0, a `walk start` for a label without a `walk add`; a start takes the places, and a session's stop forgets them |
| `devtool.walk.full` | From 1.17.0, a `walk add` for a label that has 64 places |
| `devtool.walk.playerRequired` | From 1.17.0, the console or the server's inbox asked a `walk` without `player=` |
| `devtool.screenshot.labelInUse` | From 1.13.0, a picture asked of a player under a label already asked of them in the same tick, with `devtool screenshot` or a client step's `screenshot=`, while a bundle run still keeps the first picture (outside a run nothing is refused); refused before it is sent, since both would share one file and one report |
| `devtool.client.noTooltip` | From 1.11.0, a hover with `item=` and `wait=done` saw no tooltip. A hover sees only a tooltip drawn through Forge's tooltip drawing (`watched=forgeTooltipEvent`), so this can also mean a tooltip a mod drew its own way. Use `item=` only for an item's tooltip; judge a mod's own control by the picture. With `probe=true` (1.12.0) the hover passes and says `matched=false` instead |
| `devtool.client.wrongItem` | From 1.11.0, a hover with `item=` and `wait=done` saw another item's tooltip. It judges only a tooltip drawn through Forge's tooltip drawing, as `noTooltip` does. With `probe=true` (1.12.0) the hover passes and says `matched=false` instead |
| `devtool.client.noPlayer` | From 1.11.0, `client for <player>` names a player who is not online |
| `devtool.bundle.operatorDied` | From 1.11.0, the bundle stopped, or failed at its start, because its operator died. See [When the operator dies](#when-the-operator-dies) |
| `devtool.screenshot.failed` | From 1.10.0, a picture waited on with `await screenshot` could not be saved; from 1.13.0 also a client step's picture that the step's answer says was never taken (`picture=notAsked` or `picture=failed`), with the detail `step-<result>:<reason>` |
| `devtool.screenshot.inBlock` | From 1.17.0, a picture asked with `refuseInBlock=true` was not saved, since a block hid its view |
| `devtool.await.noClientReport` | From 1.11.0, `await log client` asked of a client older than 1.11.0, which cannot watch its log |
| `devtool.client.serverMismatch` | From 1.11.0, a `wait=server` step was reported done, but the server did not see its result in time |
| `devtool.client.teleportPending` | From 1.11.0, a `look` or `face` was held 40 ticks for a teleport that stayed unconfirmed |
| `devtool.placeholder.unbound` | A placeholder has no value yet |
| `devtool.placeholder.unsafe` | A placeholder's value could break the command |
| `devtool.assert.failed` | An assertion did not match |
| `devtool.assert.unloaded` | An absence could not be judged because the place is not loaded |
| `devtool.assert.notMeasured` | The bundle has no such measurement of that picture, or not yet |
| `devtool.assert.ambiguous` | A modifier name matches several modifiers |
| `devtool.scenario.mismatch` | A scenario checkpoint expects a different bundle, or different text |
| `devtool.inspect.notLoaded` | An inspection names a position whose chunk is not loaded |
| `devtool.fixture.notLoaded` | A `fixture clear ... strict` found a fixture not loaded (from 1.9.0); its handle is kept |
| `devtool.save.failed` | `devtool save` could not save a world |
| `devtool.screenshot.noClient` | The screenshot target's client does not have the toolkit; from 1.8.0, for a screenshot with `hide`, also one older than 1.8.0 |
| `devtool.client.noClient` | Your own client does not have the toolkit, or has one older than 1.4.0, for a `devtool client` step. For `devtool walk start`, a client older than 1.17.0. For `quit`, also a client that allows actions but is older than 1.5.0; for a player action or a reconnect's `logout`, a client older than 1.7.0, whatever it allows; from 1.8.0, for a player action with `screenshotHide`, a client older than 1.8.0; from 1.9.0, for an input or screen step, a client older than 1.9.0; from 1.11.0, for `hover`, `pointer`, `type`, `config` or a click with `route=`, a client older than 1.11.0; from 1.12.0, for `camera`, `hud` or a hover with `probe=true`, a client older than 1.12.0; from 1.13.0, for `client await screen`, `focus gained force=true`, or bare `shift`, `ctrl` or `alt` on a hover or a button or point click, a client older than 1.13.0; the message names the client's version and the one needed |
| `devtool.client.notAllowed` | Your client has not allowed client actions |
| `devtool.client.notDead` | A respawn was asked of a living player |
| `devtool.client.dead` | A click, hold, drop or tooltip was asked of a dead player (1.7.0); from 1.11.0 also `type` or `config` |
| `devtool.client.busy` | Your client is on a reconnect, from the request until it is back and reported; from 1.11.0 also a second `respawn` or `close` of the same player while one of its kind waits for its answer |
| `devtool.client.noTarget` | `client face` found no single loaded entity in your dimension, or the block is not loaded (1.9.0) |
| `devtool.bundle.problems` | `devtool bundle check` found commands that fail as written (1.15.0) |
| `devtool.baubles.absent` | Baubles is not installed |
| `devtool.baubles.rejected` | A bauble slot refused the item |
| `devtool.baubles.unsupported` | The installed Baubles provider cannot be driven: one of its methods failed, named in the message and in an `ERROR` record's `detail` (1.10.0) |
| `devtool.find.unknownBlock` | `devtool find block` names no block the game knows (1.8.0) |
| `devtool.find.badState` | `devtool find block` asks a state the block cannot have: a property it lacks, a value it cannot take, or a property the world does not store, such as a fence's sides (1.8.0) |
| `devtool.find.tooLarge` | The `devtool find block` box covers more than 1024 chunks (1.8.0) |
| `devtool.session.none` | From 1.12.0, `dimension move` or `ride` (from 1.16.0 also `land`) outside a test session; from 1.13.0 its `ERROR` says `A test session is needed; start one with devtool session start <name>` |
| `devtool.hold.notOnline` | From 1.12.0, `hold` or `hold release` names a player who is not online |
| `devtool.hold.riding` | From 1.12.0, `hold` names a riding player |
| `devtool.hold.dead` | From 1.12.0, `hold` names a dead player |
| `devtool.hold.active` | From 1.12.0, a `look`, `face` or `ride mount` asked of a held player |
| `devtool.hold.ended` | From 1.12.0, a `hold ... wait=done` ended for another reason than `done` |
| `devtool.land.limit` | From 1.16.0, Forge's limits do not allow the area of a `land hold`, or a `land watch` is too large |
| `devtool.land.unknown` | From 1.16.0, `land release` of a name nothing has |
| `devtool.land.ended` | From 1.16.0, a `land hold` ended before its land was ready |
| `devtool.phase.unknown` | From 1.16.0, no phase of this name runs; it may have ended at its limit |
| `devtool.phase.running` | From 1.16.0, a phase of this name already runs |
| `devtool.phase.tooMany` | From 1.16.0, 8 phases already run |
| `devtool.item.unknown` | From 1.16.0, no items were remembered under this name for this player |
| `devtool.item.tooMany` | From 1.16.0, 16 names are already in use for this player |
| `devtool.blocks.unknown` | From 1.16.0, no snapshot of blocks has this name |
| `devtool.blocks.otherWorld` | From 1.16.0, the snapshot is of another world |
| `devtool.blocks.busy` | From 1.16.0, another step still works on the snapshot of this name |
| `devtool.blocks.tooLarge` | From 1.16.0, a box of more than 16,777,216 blocks, or a count of more than 4,096 chunks |
| `devtool.blocks.failed` | From 1.16.0, a snapshot's file could not be read or written, or the work was stopped |
| `devtool.dimension.unknown` | From 1.12.0, `dimension move` names no registered dimension |
| `devtool.dimension.same` | From 1.12.0, the player is already in that dimension. From 1.17.0 not with `same=teleport` |
| `devtool.dimension.riding` | From 1.12.0, the player rides something or is ridden |
| `devtool.dimension.dead` | From 1.12.0, the player is dead |
| `devtool.dimension.positionRequired` | From 1.12.0, a dimension other than 0, the End included, asked without a position |
| `devtool.dimension.cancelled` | From 1.12.0, a listener kept the player in their dimension |
| `devtool.ride.otherDimension` | From 1.12.0, the vehicle is in another dimension |
| `devtool.ride.loop` | From 1.12.0, the mount would make the player ride itself |
| `devtool.ride.tooFar` | From 1.12.0, the vehicle is more than 16 blocks away |
| `devtool.ride.full` | From 1.12.0, the vehicle has no room, without `force=true` |
| `devtool.ride.cancelled` | From 1.12.0, the game or a listener refused the mount |
| `devtool.ride.notRiding` | From 1.12.0, `ride dismount` of a player who rides nothing |

A screenshot label with a forbidden character fails with a message, not a key, so it cannot be tolerated.

### A command that must fail

From 1.14.0. A tolerated failure may happen. To prove that a mod refuses something, the failure has to happen:

```json
{
  "command": "xp 14L @s",
  "expectFailure": { "detail": "Vanilla XP is disabled." }
}
```

- The command fails with exactly this: the step passes, and the bundle goes on.
- The command succeeds, or fails for another reason: the step fails with `devtool.assert.failed`.

Give either `key` or `detail`, the failure's whole text. To learn them, run the step once with any `key` and copy `key` or `detail` from the `ASSERT` record of that try. The key is the better choice: a mod that refuses through Forge's command event has `CommandException: ` before its text in `detail`, and its plain text as `key`. Both are compared as written, without a pattern and without placeholders. `expectFailure` and `toleratedFailures` cannot stand on one command.

It also judges a wait (`devtool.wait.timeout` proves that something did not happen), a placeholder without a value, and a nested `devtool run`, by that run's first failure.

Each such step writes one `ASSERT` record with `predicate=command.failure` and the real failure's `key` and `detail`, and a result file lists it among the assertions. Only a step cut off before it ended, by the operator's death or leaving or a server stop, writes none. An expected failure is counted neither as failed nor as tolerated. A command that another mod cancels without an error counts as a success, as in the game itself, and the record says `note="handled by another mod"`. A toolkit older than 1.14.0 does not know the word, so there the failing command fails the bundle.

## You cannot comment a bundle file

JSON has no comments, and a `"_comment"` key at the top level fails the **entire file**, because every top level entry must be a bundle definition. Use the `description` field instead.

This is strict on purpose. Silently ignoring unrecognised top level keys would let a mistyped bundle name disappear without a word.

## Checking a bundle (1.15.0)

`devtool bundle check <name>`, or `check <name>` in the inbox, reads a loaded bundle and the bundles it runs, in the order they would run, and says what would fail as written. It runs nothing and changes nothing. It starts from the session, the fixtures and the clients there are now.

A finding is one of three kinds:

- **`problem`**: the command fails as written. Reasons: `wrongWords` (the command does not take these words; `detail` is its answer), `unknownBundle`, `nestingRefused` (a bundle that would run itself, or too deep), `noSession`, `fixtureNotClaimed` for a `${fixture...}` placeholder, `clientTooOld` for a player who is online and named in plain words, not by a placeholder or a selector.
- **`possible`**: it depends on the run, so nobody can say it beforehand. The same reasons, and `operatorNotBound`, said once, at the first command that needs one: a run from the inbox binds the player who opened it by itself. A step with `toleratedFailures` or `expectFailure` is at most `possible`; so is a bundle that is not loaded, named after a `devtool reload`, and a name made with a placeholder, as in `devtool run setup_${operator.name}`. After `execute`, `function`, or a nested bundle that is not known, a finding about a session or a fixture is at most `possible` until the bundle starts or stops a session itself, and one about a bundle or a client to the end. Everything in a nested bundle run after it is at most `possible` too, and that nested bundle makes the session and the fixtures uncertain again. So put an `execute` as late as you can. Commands in a bundle run after a `devtool reload` are also at most `possible`, and that bundle too makes the session and the fixtures uncertain. After a nested bundle that may stop early, a finding about what that bundle may have changed is at most `possible`.
- **`notChecked`**: nothing is said about it. `notToolkit` is a command of the game or of another mod. `wordsNotRead` is a toolkit command whose words only its run reads: `checkpoint`, `assert`, `inspect`, `nbt`, `find`, `log`, `arena`, `baubles`, `scenario`, and wrong-looking words with a `~`. `tooManyCommands` is where a check stops, after 10000 commands.

Each finding is one `BUNDLE_CHECK` record with `kind`, `bundle`, `index` (from 0), `command`, `reason`, `detail` (what is missing or wrong, when the reason does not say it all) and, for a nested bundle's command, `chain`, the bundles from the checked one down to it. The last record has `kind=counts`: the `hash` of the checked bundle, as `BUNDLE_START` has it, how many `commands` were read (a nested one each time it would run), the number of `problems`, `possible` and `notChecked`, and `millis`, the time the check took. With a `problem` the command fails with `devtool.bundle.problems`. No problem found does not mean that the run passes. Of the commands that start other commands the check knows only `execute` and `function`: when another one starts or stops your session, a `problem` after it can be wrong.

## Delays

`delayTicks` means: **wait this many ticks, then run this command.** The wait starts when the preceding command completes, not at the start of the bundle. For `devtool run` that is the end of the nested run (before 1.15.0 the delay counted from its start). A bundle's commands run at the end of a server tick, after the worlds have ticked, so what a command changes is ticked for the first time in the next tick. Two commands each with `delayTicks: 20` put the second 40 ticks after the first. Relative timing composes: inserting a command shifts everything after it, which is what editing a list should do.

The delay belongs on the command that must run **after** the wait. To let chunks load after a teleport, keep the teleport immediate and put the delay on the command that follows it:

```json
"tp @p 1000 70 1000",
{ "command": "fill 990 60 990 1010 62 1010 minecraft:stone", "delayTicks": 40 }
```

Putting the delay on the teleport itself would wait first and then teleport, and the fill would run on the very next tick into chunks that are not there yet. If you are unsure where a delay landed, set `"trace": true` and read the `BUNDLE_STEP` records.

There are 20 ticks per second.

`BUNDLE_END` is written after the last delayed command completes, not when the last command is dispatched.

### Random ticks during a delay (1.12.0)

A delay of 20 ticks or more is a wait on world time, and so are `await record`, `await log server` and `await chunks`. Crops, saplings, leaves and ice change only in chunks that get random ticks. The game gives them to a chunk that is forced, or that a player who is not a spectator watches from less than 128 blocks away, measured horizontally from the chunk's centre. **A spectator does not count.** A test whose only player watches in spectator mode sees nothing grow.

So during these waits the server checks once a second the arena's chunks, or with no arena in the dimension of whoever ran the bundle, the chunk its operator stands in, when the operator is online and in that dimension; otherwise nothing is checked. When some chunk got no random ticks, the wait's end writes one `WORLD_TICKS` record with `reason=spectatorsOnly`, `playersFar` or `noPlayer`. It never fails the bundle and changes nothing; read it before you read a missing growth as a bug. Its fields are in [logging.md](logging.md).

## Waits

A bundle can pause until something is true. `devtool await chunks x1 z1 x2 z2 [timeoutTicks]` pauses the bundle until every chunk touching that rectangle, in the caller's current dimension, is loaded. It never loads or generates a chunk; it only looks. A region nobody is near never becomes ready, and the timeout is what catches that. From 1.17.0 a timeout says `cause=beyondViewDistance` and `reach=<chunks>`, in its record and its text, when a missing chunk is farther from every player than the server sends land (one chunk less with `populated`): more time does not help, so move a player nearer or use `land hold`.

```json
"tp @p 1000 70 1000",
"devtool await chunks 990 990 1010 1010 200",
"fill 990 60 990 1010 62 1010 minecraft:stone"
```

Every wait has a finite timeout: 200 ticks unless you say otherwise, never more than 12000. A wait ends in exactly one of four ways, and each writes an `AWAIT` record:

- **satisfied**: the bundle continues.
- **timedOut**: the wait command fails with the key `devtool.wait.timeout`. `stopOnFailure` applies, and you can tolerate the key on that command if a timeout is acceptable.
- **cancelled**: the wait became impossible, for example the caller changed dimension. The key is `devtool.wait.cancelled`.
- **failed** (from 1.10.0): the awaited thing answered, and the answer fails the step with its own key, named as `key` in the record with a `detail`: a client that refused the action, a picture that was not saved. Tolerate that key on the command when the answer is acceptable.

### Waiting for the client (from 1.10.0)

A client step returns once it is sent. Add `wait=done` (or `wait=started`) and the bundle pauses until the client answers, and the answer becomes the step's success or failure; `expect=<selector|uuid>` on a click, a hold or a `face` also checks that the client hit that entity. `devtool client await <input>` comes back for a hold started earlier without a wait, and `devtool await screenshot <label>` waits until a picture the bundle asked for is saved:

```json
"devtool client key key.sneak hold 100 keepHold=true",
"devtool client key key.forward hold 60 keepHold=true wait=done",
"devtool client await key.sneak",
"devtool client attack expect=@e[type=minecraft:zombie,c=1]",
"devtool screenshot after 5",
"devtool await screenshot after"
```

`waitTicks=<1-1200>` (default 200) counts from the request, so give a hold's ticks plus its `delay` and some margin. Outside a bundle these are refused with `devtool.client.waitOutsideBundle`. Every option, key and field is in `AGENTS.md`, Waiting for the client.

From 1.11.0, `wait=server` on `look`, `face` and `select` also waits until the server sees the result (the rotation or the held slot), and fails with `devtool.client.serverMismatch` when it does not in time. A `look` or `face` asked while a teleport of its player is unconfirmed is held until it is settled, and pauses the bundle meanwhile even without `wait=`; any other client step of that player asked meanwhile is held behind it. Put the turn right after the `tp`:

```json
"tp @s 0.5 4 0.5 0 0",
"devtool client look 0 -90 wait=server",
"devtool client use route=queue wait=done"
```

From 1.13.0, with a 1.13.0 client and server:

- `devtool client await screen [class] [timeoutTicks]` waits until a screen of that class (or a subclass), or any screen without a class, is open on the client, for a screen the server opens a round trip after a click. A timeout fails with `devtool.wait.timeout`. The `AWAIT` record names the `screen` the client found.
- `await screenshot` also waits for a picture a client step asked with `screenshot=` in this run, such as a `tooltip`'s. When the step's answer says it took none, the wait fails at once with `devtool.screenshot.failed` and the detail `step-<result>:<reason>`, rather than running out of time.
- `devtool await client <player>` says more of the client: `toolkitClient`, `hello`, `clientVersion` (`none` before a hello) and `allowActions`; from 1.16.0 also `reconnecting`, and it waits until a reconnect the toolkit asked for is finished.

```json
"devtool client use wait=done",
"devtool client await screen net.minecraft.client.gui.inventory.GuiChest 100",
"devtool client tooltip container 0 screenshot=chest_tip wait=done",
"devtool await screenshot chest_tip"
```

A single inbox request with `wait=started` or `wait=done`, such as `client respawn wait=done`, is no longer refused: the inbox runs it as a one-step bundle named `inbox-request-<id>`, which may go on with the operator dead, and answers when the wait ends.

### Waiting for a record or a log line (from 1.11.0)

`devtool await record <TYPE> [<field>=<value> ...] [timeoutTicks]` pauses until the server writes a toolkit record of that type whose named fields have exactly those values (a value is one word, without spaces); `devtool await log server|client <text> [timeoutTicks]` until a log line that is not the toolkit's own contains the text, in the server's log or your client's (a 1.11.0 client). Only what is written after the step starts counts; the text is plain and case-sensitive; quote it when its last word is a number. Default 200 ticks, at most 6000; a timeout fails with `devtool.wait.timeout` and `waitedFor`. Single player writes one log, so `await log server` there also sees the client's lines.

```json
"devtool screenshot shot1",
"devtool await record SCREENSHOT action=saved label=shot1"
```

Or wait for the client's own chat line instead, armed before the picture is taken (here 5 ticks after the request):

```json
"devtool screenshot shot2 5",
"devtool await log client \"Saved screenshot\""
```

Use one or the other: the client prints "Saved screenshot" before the server writes `SCREENSHOT action=saved`, so a log wait after the record wait starts too late and times out. A picture taken with `hide=`, or at a menu, prints no chat line at all. A line carrying `[DevToolkit]` (the toolkit's records and replies) never answers a log wait.

A `delayTicks` on the command after a wait counts from the end of the wait. Outside a bundle, typed by hand, the command checks once, reports, and does not wait.

### Loaded is not decorated

A loaded chunk is not necessarily finished. The world generator decorates a chunk, with its trees, ores and lakes, only once its +X, +Z and +X+Z neighbours are loaded too, and that decoration writes into those neighbours. So in fresh terrain a chunk can be loaded while decoration is still to come into it, and a `fill` right after a plain wait can be partly overwritten a moment later.

From 1.8.0, add `populated` as the last word to wait for that as well:

```json
"tp @p 1000 70 1000",
"devtool await chunks 990 990 1010 1010 400 populated",
"fill 990 60 990 1010 75 1010 minecraft:air"
```

With `populated` the wait ends only when every chunk touching the rectangle, and every chunk one chunk toward -X and -Z of it, is loaded and decorated (the game's `TerrainPopulated` flag). The `AWAIT` record then also carries `populated=true`, `populatedChunks` (how many of those are loaded and decorated), `populatedChecked` (how many were checked) and, while one is not, `firstUnpopulatedChunk` in chunk coordinates. It still never loads or generates a chunk. `devtool inspect chunk` reports one chunk's flags.

## Placeholders

A command may name a value the toolkit fills in when the command runs. Exactly four forms exist:

| Placeholder | Value |
| --- | --- |
| `${operator.name}` | The bound operator's name |
| `${operator.uuid}` | Their UUID |
| `${operator.selector}` | `@p[name=<their name>]` |
| `${fixture.<handle>.uuid}` | The UUID of the fixture claimed under that handle in this session; from 1.8.0 also of the fixture `devtool fixture clear` removed under it, until the session ends |

From 1.9.0 the message of `devtool.placeholder.unbound` names what to run first: `devtool session start <name>`, `devtool session operator <player>`, or `devtool fixture claim <handle> ...`. The key does not change, so `toleratedFailures` written for it still match. The failure's `ERROR` record carries the same step in `detail`, after the key (`devtool.placeholder.unbound: run devtool session start <name> first`), and so does the `detail` of an inbox `run` answer whose first failure it is, so an agent reading only the files sees it.


Bind the operator first, inside the session:

```json
"devtool session start my_test",
"devtool session operator @s",
"gamemode creative ${operator.name}",
"summon minecraft:pig ~ ~ ~ {CustomName:\"${operator.name}\"}"
```

Rules that keep this a lookup and not a language:

- Anything else inside `${...}` is a parse error, and the whole file is refused at reload with the placeholder named.
- Values are filled in when the command runs, never when the file loads. A placeholder whose value is missing at that moment fails the command with `devtool.placeholder.unbound`. Tolerate that key on the command if you mean it.
- A value containing whitespace, a quote or a brace is never substituted; the command fails with `devtool.placeholder.unsafe`. Names, UUIDs and selectors never contain those, so this only ever catches something wrong.
- `BUNDLE_STEP` and `ERROR` records show the substituted text, so the log says what actually ran.
- `${fixture.<handle>.uuid}` reads the session's handles, not the tags. After a `session stop` and a new `session start` of the same name, a fixture known only by its tag is unbound until `devtool fixture list` or `devtool fixture claim` fills the handles again.
- From 1.8.0 a cleared fixture can still be named. After `devtool fixture clear <handle>`, `${fixture.<handle>.uuid}` still gives the removed entity's UUID until the session ends, so `devtool assert entity ${fixture.<handle>.uuid} absent` checks that it is gone. The handle itself is free: every fixture action treats it as unknown, and a new `claim` under it replaces the cleared UUID. A released handle is not kept, since its entity is still alive: its placeholder is unbound.

## Result files

A bundle with `"result": true` leaves one JSON file per run: `run/config/devtool/results/<bundle>-<startTick>.json`. It has a `schemaVersion`, the bundle name and hash, the session and operator, start and end ticks, the `BUNDLE_END` counters including `tolerated` (from 1.10.0 also `toleratedBuiltIn` and `toleratedDeclared`), and arrays `assertions`, `failures`, `markers`, `checkpoints`, `awaits`, `toleratedSteps` (one entry per `TOLERATED` record), and `steps` when traced. From 1.6.0 it also says which run it is: `channel` and `caller` from `BUNDLE_START`, `requestId` when an inbox request started the run (or the run it is nested in), and `startedAtMillis` (wall-clock milliseconds, a number) and `world` (the save folder, left out when there is none), noted when the run started. From 1.12.0 a run the server inbox started also has `inbox=server`, from `BUNDLE_START`, so its `requestId` is read against that inbox's folder; any other run's file has no `inbox`. Two runs of a bundle at the same tick share a file name and the later overwrites the earlier; these fields say which run the file is. Every entry is the fields of one log record, copied as strings. Apart from `startedAtMillis`, `world` and the operator bound at the start, which no record of this run carries, nothing in the file is not also in `latest.log`; it exists so tooling can read a run without scraping prose, and the log remains the authority. From 1.15.0 it has `openScreen`: the screen the run left open on the operator's client, `none`, or `unknown`. From 1.17.0 a failed or tolerated command also has `failureText`: the failure as a person reads it in the chat, its values filled in, on one line of at most 500 characters. It depends on the game's language, so compare the key in a check and keep the text for people. From 1.17.0 a result file that another program holds is tried again for up to 10 seconds.

A file that cannot be written is an `ERROR` record and nothing more. It never changes the bundle's outcome.

## Names are global

Bundle names share one namespace across every file. A name defined in two files loads from **neither**, and the error names both files.

Picking a winner by file order would be deterministic but wrong: the two definitions differ, so running either is a coin flip on which one the author meant.

Names shipped with the toolkit are prefixed `example_` so they can never collide with yours.

## What counts as a failure

A command fails when it raises an error: an unknown command, bad syntax, a missing permission, a selector that cannot be parsed.

A removal command that finds nothing to remove has **succeeded** (the table under tolerated failures lists them; any other command that matches nothing fails from 1.10.0). That distinction matters most in teardown bundles, which are meant to be re-runnable:

```
kill @e[name=test_dummy]
clear @p
```

Neither halts a bundle on its second run when there is nothing left to kill or clear. Both are recorded with a note saying so, rather than passing silently, so a bundle that "worked" but changed nothing is still visible in the log.

## When the operator dies

The operator of a bundle is the player it runs as: whoever ran it, or the inbox operator for an inbox run. From 1.11.0, when that player dies the bundle stops at once, whatever `stopOnFailure` says:

- a step already running finishes, and no further step runs;
- a wait that is running ends `AWAIT outcome=cancelled reason=operatorDied`;
- `BUNDLE_END` has `stoppedEarly=true` and `reason=operatorDied`, and the run counts one failure with the key `devtool.bundle.operatorDied`: an `ERROR` record with that `key`, listed in the result file's `failures`, and in the inbox answer's `firstFailure` and `stopKey`;
- a bundle started while its operator is dead fails the same way at its start, runs no step and restores no scenario checkpoint; its failure line is `[DevToolkit] Bundle '<name>' at its start failed: devtool.bundle.operatorDied`;
- a nested bundle follows the bundle that started it, so the two stop together, the nested one first (its `AWAIT` and `BUNDLE_END` come before the parent's `BUNDLE_END`).

The server writes `OPERATOR_DEATH` (see [logging.md](logging.md)) whether or not the bundle stops. Another player's death never stops a bundle. Up to 1.10.0 a bundle went on after its operator died.

A bundle that kills or may kill its operator on purpose says so:

```json
{
  "feat_death_drops": {
    "operatorMayDie": true,
    "commands": [
      "kill @s",
      "devtool client respawn wait=done",
      "say after"
    ]
  }
}
```

With `"operatorMayDie": true` the bundle runs on, and a later step can bring the operator back with `client respawn`. A nested bundle's own `operatorMayDie` counts only when it runs on its own. The option is part of the bundle's `hash` only when it is true.

From 1.13.0 a single inbox request with `wait=done` or `wait=started`, such as `client respawn wait=done`, runs as a one-step run that may go on with its operator dead, so it can bring a dead operator back without a bundle. From 1.13.0 `devtool hurt` can kill too: on a fatal hit the records are `ENTITY_DAMAGE` (only with the `entity_damage` category on), then `OPERATOR_DEATH`, then `HURT`; give a bundle whose `hurt` may kill its operator `"operatorMayDie": true`.

## Nesting

A bundle command may be `devtool run other_bundle`. The parent waits for the child to finish, then counts the child's outcome as the result of that single command. A child that fails contributes exactly one failure to its parent.

`stopOnFailure` is per bundle and never inherited. A parent that continues past failures can invoke a child that stops on them.

Cycles are refused before the child starts, and the error names the whole route, for example `a -> b -> a`. Nesting deeper than 10 is refused the same way. Nothing recurses and nothing hangs.

## Quiet runs

From 1.9.0 a run can keep its chat to itself, so a person watching the screen while an agent drives the game is not buried in "Teleported ..." lines. A run started through the command inbox is quiet; a run typed in chat, at the console, by a command block or by join automation is not. `devtool run <name> quiet=true` or `quiet=false` (also `devtool bundle run`), or `"quiet": true` / `false` in the bundle file, decide it instead, the command's word first. A nested run follows its parent unless its own `quiet=` word or its file says otherwise.

In a quiet run, vanilla command feedback goes to no chat: not the sender's, not the grey copy other operators see. The server log keeps it when the `logAdminCommands` rule is on. The toolkit's own replies are dropped as well. A failed command still shows one line, `[DevToolkit] Bundle '<name>' command <index> failed: <key>`. `BUNDLE_START` and `BUNDLE_END` say `quiet`, and `BUNDLE_END` counts the lines kept back in `chatSuppressed`.

Not stopped: chat a command sends by itself rather than as feedback, such as `list`, `help`, `say`, `tellraw`, `msg` or a `gamerule` query, messages from other mods, the failure message of a command run inside `/execute`, which vanilla sends to the sender directly (with the `commandBlockOutput` rule on), titles and the action bar, and a checkpoint cue asked for in `chat`. `quiet` does not change the bundle's `hash`.

### What quiet mode keeps out of the chat (1.10.0)

Kept out: in a quiet run, vanilla command feedback and the toolkit's replies; for every command inbox request other than `run`, its replies and feedback too ("Reloaded", "Asked your client to close"), since the result file and the log carry its result; and the reply to `devtool checkpoint ack` when everything it answers was armed or cued by a quiet run. The panel closing is then the confirmation, and the `CHECKPOINT action=ack` record says `quiet=true`.

Not kept out: the one red failure line (`[DevToolkit] Bundle '<name>' command <index> failed: <key>` for a run, `[DevToolkit] Inbox request '<verb>' failed: <key>` for a single request, a `client` request named with its step, as `'client close'`), a refused acknowledgement's error, the lines listed above, vanilla's and other mods' own messages, and your own typed commands and their replies other than the acknowledgement. A `client` step that its client reports refused or failed after the request was answered, such as `client close` with nothing open, shows the same kind of line, `[DevToolkit] Inbox request 'client close' failed: noScreen`, when the report arrives; a step a bundle sent follows the bundle's rules.

## What bundles deliberately are not

No variables, no conditionals, no loops, no arithmetic. The four placeholder forms above are lookups the toolkit fills in; they are the whole list, and anything else inside `${...}` refuses the file at reload rather than reaching the game. Every other character of a command string reaches the game unchanged.

This boundary is a project identity decision, not a simplification waiting to be revisited.

## Permissions

A bundle runs as whoever ran it. Commands the caller could not type themselves fail exactly as if they had typed them. A bundle is a convenience for typing, never a way to widen what the caller can do.

Every `devtool` subcommand needs permission level 2, inside a bundle or not. A caller below level 2 cannot run any of them from a bundle either.

This covers identity as well as permission. The command receives the caller's own sender object, so a command that acts on "the player who sent this" works with the argument omitted:

```
gamemode creative
```

**This changed in 1.0.1.** In 1.0.0 the sender was substituted for a wrapper in order to read failure messages, and the eight vanilla commands that check their sender's concrete type failed with `commands.generic.player.unspecified` whenever their player argument was left out: `clear`, `gamemode`, `kill`, `scoreboard`, `setworldspawn`, `spawnpoint`, `tp`, `xp`. An explicit selector was the workaround and still works.

`devtool client reconnect`, `respawn`, `close` and `quit` act on the caller's own client, and have no player argument. A bundle can run them, and the target is whoever ran the bundle. The console, a command block and `/execute` are refused, with no key, so that refusal cannot be tolerated. From 1.11.0 `devtool client for <player> <step>` sends a step to another online player's client instead, and the console may send that. See [commands.md](commands.md#client-actions).

**Put `client reconnect` and `client quit` last in a bundle.** The client leaves about a second after the request, and the bundle's later steps are lost with it: on a dedicated server they end with `senderLost`, and in single player the run is discarded when the integrated server stops. Do the work after the return in a second bundle or inbox request. After a quit there is no return: the game is closed.

## Where a run came from

`BUNDLE_START` records who started the run and how: `caller`, the sender's name; `channel`; and `permissionLevel`, the level the toolkit checked, which is always 2. The channels are:

| `channel` | Started by |
| --- | --- |
| `chat` | A player typing it |
| `console` | The server console |
| `commandBlock` | A command block or command block minecart |
| `join` | Join automation, when an operator joins |
| `inbox` | A request in the command inbox, run as the inbox operator; from 1.12.0 also a request in the server inbox, run as the server, whose `BUNDLE_START` and `BUNDLE_END` add `inbox=server` |
| `nested` | Another bundle |
| `other` | A sender none of these describes, such as one wrapped by `/execute` or a function |

`devtool run` refuses a call that does not come from the server thread. RCON runs its commands on its own thread, so RCON cannot start a bundle. Use the console or the inbox. On a dedicated server with no player, from 1.12.0 the server inbox runs bundles as the server; vanilla RCON could not do it anyway, since in 1.12.2 each RCON connection closes its socket after the login, before the command is read. The inbox is described in [commands.md](commands.md#command-inbox).

## When files are read

Bundle files and configuration are read when the game starts, on `devtool reload`, and again at every server start, which in single player is every time a world opens. That last reload is the same as a typed one and writes `RELOAD trigger=serverStart`, so a file edited while no world was open is used as it is on disk. After editing a file while a world is open, run `devtool reload`; its record says `trigger=command`.

None of these touches an active session, its operator, fixtures, enabled logging categories, or a bundle already running.

## Provenance

Every load and reload writes one `BUNDLE_SOURCE` record per file, with the file's relative name and the SHA-256 of its bytes, and one per loaded bundle, with the bundle's **normalized hash**. Every `BUNDLE_START` and `BUNDLE_END` carries that same `hash`, so a log line proves which text a run came from.

The raw file hash changes when anything in the file changes, including whitespace and descriptions. The normalized hash changes only when the bundle would behave differently: a command, a delay, a tolerated key, `stopOnFailure`, or `trace`. Editing a `description` does not change it.

Normalization version 1 renders a bundle as: a version line; the name; `stopOnFailure`; `trace`; the command count; then for each command its text, its delay, its tolerated-key count, and each key. Every string is length-prefixed. The rendering is hashed with SHA-256. The version is part of the hashed text, so a future change to the rendering cannot collide with an old hash.

Absolute paths never appear in these records.
