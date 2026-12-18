# Logging

Records go to `latest.log`, alongside Forge output and the output of the mod under test. That colocation is the point: one timeline rather than several files to correlate.

## Record format

```
[DevToolkit][BLOCK_PLACE] side=SERVER worldTick=1078 block=minecraft:stone posX=10 posY=64 posZ=-3 placedBy=Developer
```

- One line per record. A record never spans lines.
- Field names are camelCase.
- Field order is stable per event type.
- A value containing whitespace is quoted, and quotes inside it are escaped.
- An absent optional value is **omitted entirely**, never rendered as a placeholder or an empty value. You will not see `field=`.
- Block coordinates are integers. Entity positions and damage amounts are given to two decimal places.

`side` is always reported. Observation is server side only, so nearly every record says `SERVER` (from 1.10.0 a client's picture report gives `SCREENSHOT side=SERVER action=saved|failed` too). Sixteen records are written by the client and say `CLIENT`: `SCREENSHOT` with `action=saved` or `failed`, the `ENVIRONMENT` records of the client defaults and the tutorial, `CLIENT_ACTION side=CLIENT`, `MENU_STEP`, `KEY_BINDING`, `SCREEN_INFO`, `SCREEN_BUTTON`, `SCREEN_SLOT`, `CLIENT_OPTION`, from 1.11.0 `HOVER`, `POINTER`, `TYPE`, `CONFIG_SCREEN` and `AWAIT side=CLIENT condition=log source=client` (the client's own watch of its log), and from 1.12.0 `CAMERA` and `HUD_HEIGHT`. With a dedicated server those are in the client's log, not the server's; the server writes its own `CLIENT_ACTION action=reported` from the client's report. `MENU_STEP`, `KEY_BINDING`, the three screen records, `CLIENT_OPTION`, `HOVER`, `POINTER`, `TYPE`, `CONFIG_SCREEN` and `HUD_HEIGHT` have no server copy; the server's `AWAIT condition=log` is its own record of the wait, not a copy of the client's. `CAMERA` has one: the server writes its own `CAMERA` from the client's `done` report.

`worldTick` comes from the dimension in which the event occurred. Dimensions keep independent tick counts, so records from different dimensions are not comparable on this field.

## Every record type

76 in total. The name in brackets is the whole vocabulary: nothing else appears, and these names do not change.

**Written only when their category is enabled.** These are the observed game events, and they are the only ones you can turn off.

| Record | Written when |
| --- | --- |
| `BLOCK_PLACE` | A block is placed |
| `BLOCK_BREAK` | A block is broken |
| `ENTITY_SPAWN` | An entity genuinely spawns. Chunk loading does not count. From 1.12.0 it carries `entityUuid`, for a dropped item `item` (the registry id, `empty`, or `unknown` for an item with no registry name), `itemCount`, `itemMeta` and `itemHasNbt=true` when the stack has a tag (never the tag itself), and for an experience orb `xp` |
| `ENTITY_DEATH` | An entity dies |
| `ENTITY_DAMAGE` | One damage attempt, with all three stages correlated into a single record. From 1.12.0 it names `immediateSource` and `trueSource` as `OPERATOR_DEATH` does (an entity type with `immediateSourceUuid` or `trueSourceUuid`, or `none`), read when the hit is first seen; `owner=unknown` for a projectile or thrown potion whose shooter the game cannot name (a dispenser's arrow); and `projectile`, `projectileUuid` when a projectile struck the target in that tick and neither source names it (a Wither skull's hit names the Wither). The impact is used by the first hit on that target after it, so a second hit in the same tick does not name it |
| `PLAYER_INTERACT` | A block is right or left clicked |
| `ENTITY_INTERACT` | An entity is right clicked |
| `ITEM_USE` | An item is used while targeting nothing |
| `ITEM_PICKUP` | From 1.8.0: a player picks an item up. Carries `player`, `playerId`, `item`, `meta`, `count` (the amount that entered the inventory), `entityId` and the position of the item entity |
| `ENTITY_REMOVE` | From 1.12.0, with `entity_remove` on: a non-player entity leaves a server world. Carries `entity`, `entityId`, `entityUuid`, `name`, `dimension` (the world it left), the position (for a dimension trip, where it left from, which is also where the filter judges it), `ticksExisted`, `reason`, and for an arrow, thrown entity, fireball or llama spit whose shooter is known `owner` and `ownerUuid`. `reason` is what the toolkit saw, not who did it: `died` (a living entity at zero health), `dimension` (it travelled to another dimension), `removedAlive` (a living entity removed with health left: a despawn or a mod), `removed` (any other entity) or `unloaded` (its chunk unloaded; only with `diagnostics.removeIncludeUnloads`) |
| `ENTITY_JOIN_CANCELLED` | From 1.12.0, with `entity_join_cancelled` on: a listener cancelled a non-player entity's join to a world. Carries `entity`, `entityId`, `entityUuid`, `name`, `dimension`, the position (in the same order as `ENTITY_REMOVE`), a dropped item's or orb's fields as on `ENTITY_SPAWN`, `kind` (`newSpawn` or `chunkLoad`) and `forced=true` when the world let a new spawn in anyway. It never names who cancelled the join: Forge's event does not carry that. Forge itself cancels the join of a dropped item whose item has its own entity class and spawns that entity instead, so with dropped items included this shows as an `ENTITY_JOIN_CANCELLED` of the `minecraft:item` followed by an `ENTITY_SPAWN` of a different entity |

A target's `ENTITY_DAMAGE` comes before its `ENTITY_DEATH`, and before a `LOG_CONFIG` that turns the category off. A hit on the same target that stopped before the damage stage in that tick is still written at the tick end, after the death. Records of different targets may appear out of attack order; each carries its `worldTick`. An instant effect from `/effect` hurts at the target's next update, a tick after the command.

**Written whenever the command runs.** No category gates these; if you ran the command, the record exists.

| Record | Written when |
| --- | --- |
| `SESSION_START` / `SESSION_STOP` | `devtool session start` / `stop`. `SESSION_STOP` is also written when a different save opens, with `reason=worldChanged` |
| `OPERATOR` | `devtool session operator`, a disconnect, or a session stop. `action` is `bound` or `unbound`, with `name`, `uuid`, `replaced` when rebinding, and `reason` (`disconnect`, `sessionStop`) when unbound. From 1.12.0 also a bundle run from the command inbox binding the inbox operator, with `by=inbox` |
| `MARK` | `devtool mark` |
| `BUNDLE_START` / `BUNDLE_END` | A bundle begins and finishes. Both carry `bundle` and `hash`. `BUNDLE_START` also carries `commands`, `caller` (the sender's name), `channel` (`chat`, `console`, `commandBlock`, `join`, `inbox`, `nested` or `other`), `permissionLevel` (always 2), and from 1.6.0 `requestId` when an inbox request started the run or the run it is nested in. `BUNDLE_END` also carries `executed`, `failed`, `tolerated` (from 1.10.0 split into `toleratedBuiltIn` and `toleratedDeclared`), `total`, `stoppedEarly`, `durationTicks`, `senderLost` when the caller disconnected, from 1.11.0 `reason=operatorDied` when the operator died and the bundle stopped, and `discardedOnServerStop` when the server stopped mid-run. From 1.9.0 both carry `quiet`, and `BUNDLE_END` carries `chatSuppressed`: the chat lines a quiet run kept out of the chat (vanilla feedback and toolkit replies; the server log still has the vanilla lines). From 1.12.0 both carry `inbox=server` when the server inbox started the run (it is also `channel=inbox`; a command inbox run has no `inbox` field) |
| `TOLERATED` | One bundle command whose failure was tolerated, by a declared key or the built-in list of removal commands. Carries `bundle`, `hash`, `index`, `command` after placeholder substitution, `key`, from 1.10.0 `source` (`builtIn` or `declared`), and from 1.14.0 `detail`, what the failure would have said untolerated, when that is more than the key |
| `RELOAD` | `devtool reload`, and the same reload at every server start. Carries `bundles` loaded, `problems` found, and `trigger` (`command` or `serverStart`). Each problem's `ERROR` comes before it |
| `SAVE` | `devtool save`. Carries `worlds` saved, `dimensions` (their ids, comma separated), and `durationMs`. From 1.7.0, when a player ran it, also `playerFile` (`playerdata/<uuid>.dat`), `playerFileSize`, `playerFileModifiedMillis`, and `hostDataInLevel=true` for a single-player host whose name equals the owner's exactly |
| `WARNING` | From 1.7.0: something a test should know that is not a toolkit error. `reason=hostNameCase` with `player`, `owner` and `detail`, at a single-player join whose name differs from the owner's only in case (see Commands, Reconnect and logout) |
| `OP` | From 1.7.0: operator rights given or taken back at a proven local join on a development server. `action` (`granted`, `kept`, `revoked`), `player`, `uuid`, `reason` (`localJoin`, `logout`, `serverStop`, `leftover`) |
| `INBOX` | The command inbox. `action` is `opened`, `closed`, `claimed`, `refused`, `dispatched`, `failed`, `suspended` or `resumed`, with `id` and `request` for a request, `operator` and, from 1.8.0, `operatorUuid` whenever there is an operator, `reason` for closes, refusals, failures, suspensions and an opening at a local join (`localJoin`), `owner` for a `localJoinNotHost` refusal, and `resumeDeadlineMillis` for a suspension. A local join that cannot open it is `refused` with `localJoinNotOperator`, `localJoinNotProven` or, from 1.6.0, `localJoinNotHost`. See [commands.md](commands.md#opening-at-a-local-join). From 1.7.0 a refusal can carry `detail` (a line written with the `devtool` root: the same line without it), and `localJoinOnlineMode` is a refusal reason. From 1.8.0, after a reconnect, `operator` is the name the player came back with, which can differ in case from the one the inbox opened with. From 1.12.0 every `INBOX` record has `inbox`, `player` for the command inbox or `server` for the [server inbox](commands.md#the-server-inbox-1120); the server inbox's records have `operator=server` and no `operatorUuid`, it is refused `integratedServer` at the start of an integrated server with only `inbox.serverInbox` on, and it refuses a line that needs a player with `badArguments` and `detail=needsPlayer`. From 1.14.0 a single-player world's opening has `world=singlePlayer`, and opening that world to LAN closes it with `reason=openedToLan` |
| `SCREENSHOT` | `devtool screenshot`. On the server, `action=requested` with `label`, `delayTicks`, `target`, `requestTick` and `file`, and from 1.8.0 `hide` when given. On the client, `side=CLIENT` with `label`, `requestTick`, from 1.8.0 `hide` when given and `screen` (the open screen's class) when a screen was open then, and `action=saved` with `file`, or `action=failed` with `reason`, plus the expected `file` when the reason is `noFile`. From 1.9.0 `hide` may be a comma list, `hideFailed=toasts` says the toasts could not be left out, and a picture asked through the client request channel carries `screen`, with the wall-clock milliseconds as its `requestTick`. From 1.10.0 the server also writes `side=SERVER` with `action=saved` or `action=failed`, `player`, `label`, `requestTick`, `file`, `frameClientTick` (the client world's tick of the captured frame) and on a failure the client's `reason` when a 1.10.0 client reports a picture `devtool screenshot` asked for. From 1.13.0 also when a 1.13.0 client reports to a 1.13.0 server the picture of a client step's `screenshot=` or a hover's picture in a world |
| `CLIENT_ACTION` | `devtool client`. From 1.11.0 a step sent with `client for <player>` names the target as `player` and adds `forwardedBy` (the sender's name, or `server`) on the server's `action=requested` and `action=reported`, and on a 1.11.0 client's `side=CLIENT` record. On the server, `action=requested` with `player`, `step`, `awaySeconds` for a reconnect, and `requestTick`, then `action=reported` with `player`, `step`, `requestTick` and the client's `result`, `reason`, `screen` and `showing`. On the client, `side=CLIENT` with `step`, `result` (`done`, `refused`, `failed`, or `left` for a reconnect or a quit leaving), `reason`, `screen` (the screen's class), `showing` (what is open a tick after a close) and `requestTick`, plus `awayMs` on a reconnect's `done` and `folder` on a `failed` in single player. A quit has no `done`: `left` is its last record. See [commands.md](commands.md#client-actions). From 1.7.0: the player actions (`select`, `use`, `attack`, `hold`, `drop`, `inventory`, `tooltip`) with their fields (the target, the held item, `focus`, a hold's `input`, `heldTicks` and `released`, a tooltip's lines), the result `started` for a hold going down, `logout` on a reconnect, and `action=returned` on the server when a reconnect's client is back. From 1.8.0 the server's `action=requested` carries `screenshotHide` when given. From 1.9.0 the single-player logout leave adds `leave=paused` (or `notPaused` on a failure before the game read as paused) and `leaveWaitMs`, with the reasons `leaveTimeout` and `leaveInterrupted`, and the input and screen steps carry `options` on `action=requested`; the input steps add their binding (`binding`, `keyCode`, `modifier`, `context`), the `route` they drove, `pressedTick` and `releasedTick`, `taken` for an attack, use or pick-block press while a hand is active, `countedOn` with `reason=notCounted` when the game counted a press on another binding, a turn's `startYaw`, `startPitch`, `endYaw`, `endPitch`, `turnTicks` and `aimX/Y/Z`, the camera's `view` and `viewWas`, an emulated focus's `emulated=true windowChanged=false`, and `detail` on a `routeUnavailable`; the screen steps add `container`, `buttons`, `slots`, `listed`, a click's `target`, `slot`, `button`, `label`, `mouse`, `x`, `y`, `route`, `item`, `count`, `cursor`, `cursorCount`, a scroll's `notches`, and a container tooltip's lines with `route=screen`. From 1.10.0 `action=requested` adds `wait` and `waitTicks` for a step that waits in its bundle and `expectUuid` and `expectType` for one with `expect=` (refused with `reason=noTarget` or `reason=ambiguousTarget` and `matched`); an entity target adds `alive` and, for a living one, `health`, and `face` names its `target` after the turn; the server's `action=requested` and `action=reported` add `playerUuid` and `connection` (the number of that client's connection, from its hello), so two clients, or one before and after a rejoin, are told apart. From 1.11.0 `action=requested` of a `look` or `face` adds `heldForTeleport` (ticks held for an unconfirmed teleport, `0`, or `unknown`), and one held 40 ticks writes `action=refused reason=teleportPending`. From 1.12.0 a `camera` step's report carries the `CAMERA` fields, and a `hud` step's `hudWas` and `hud`. From 1.13.0 (reported only to a 1.13.0 server) every input record with `focus` adds `gameFocus` and `forcedFocus`; a `noButton` click adds `present` and, when a button has that id or label, `visible`, `enabled`, `matches`; a button or point click with keys adds `keys` and `keysSeen`; a step that asked a picture and was refused or failed before it was queued adds `picture=notAsked`. See `AGENTS.md` for every field |
| `SCREEN_INFO` | `devtool client screen` and the client request channel's `screen` (1.9.0), `side=CLIENT`: `screen` (`none` with none open), and with a screen `width`, `height`, `scale`, `container`, `buttons`, `slots`, `listed`, `truncated=true` past the caps, and `requestTick`, or the request's `id` and from 1.14.0 `requestId`. See [commands.md](commands.md#input-and-screen-steps-190) |
| `SCREEN_BUTTON` | After `SCREEN_INFO` (1.9.0), one per button, at most 100: `id`, `label`, `x`, `y`, `width`, `height`, `enabled`, `visible`, and `requestTick` or, for a channel request, `requestId` (from 1.14.0; before, the request's id stood in `id` there) |
| `SCREEN_SLOT` | After `SCREEN_INFO` (1.9.0), one per container slot, at most 200: `slot`, `index`, `x`, `y`, `item`, `count`, `enabled`, and the request's fields as `SCREEN_INFO` has them |
| `CLIENT_OPTION` | From 1.10.0, always `side=CLIENT`: a client option changed, with `option` (`hideChatHistory`), its new `value` (`true` or `false`) and `by`: `by=config` when `client.hideChatHistory` hid the history at game start, `by=key` for each press of the Toggle chat history key. See [commands.md](commands.md#hiding-the-chat-history-1100) |
| `HOVER` | From 1.11.0, always `side=CLIENT`: `client hover` and the channel's `hover`, with `screen`, `x`, `y`, `ticks`, `placed`, `tooltip` (`drawn` or `notObserved`), `item`, `lines` and `line1`..., `picture`, and `restored` or `parked`. From 1.12.0 also `watched=forgeTooltipEvent` always, and `probe=true` with `matched` for a probe. From 1.13.0 `keys` and `keysSeen` for a hover with `shift`, `ctrl` or `alt`, and no `picture` field without `screenshot=` (it was `picture=notAsked`). `watched` says what a hover can see: only a tooltip drawn through Forge's tooltip drawing. `tooltip=notObserved` is not "no tooltip", a mod that draws its own tooltip box is not seen, and for a mod's own control the picture is what to judge; `item` and the lines are for an item's tooltip |
| `POINTER` | From 1.11.0, always `side=CLIENT`: `client pointer park\|release`, with `action` (`parked` or `released`), `x`, `y`, `parked`, `restored` |
| `TYPE` | From 1.11.0, always `side=CLIENT`: `client type` and the channel's `type`, with `screen`, `result`, `reason`, the text's `chars` (how many characters) or the `key` and `times`, `route`, `fallback`, `typed`, and `fieldText` for a focused vanilla text field (cut to 100) |
| `CONFIG_SCREEN` | From 1.11.0, always `side=CLIENT`: `client config` and the channel's `config`, with `modid`, the opened `screen`, `parent`, `showing`, and `closedContainer=true` when an open container was closed first |
| `OPERATOR_DEATH` | From 1.11.0 (each source an entity type, `minecraft:player` for a player, with `trueSourceUuid` or `immediateSourceUuid`, or `none`; `pos` as `posX`, `posY`, `posZ`; `bundle` and `step` are `none` when no bundle runs; a death a totem prevents writes nothing): the operator of a running bundle, or the session's operator, died, with `player`, `playerUuid`, `pos`, `dimension`, `damageType`, `trueSource`, `immediateSource`, `deathMessage`, `bundle` and `step`; written whatever logging is on |
| `CLIENT_HELLO` | From 1.11.0: a player's toolkit client said hello, with `player`, `playerUuid`, `connection`, `clientVersion`, `allowActions` |
| `CAMERA` | From 1.12.0, `side=CLIENT` and as reported to the server: `devtool client camera`, where the player looks, read without moving anything. `screen`, `dimension`, `view` (`first`, `back`, `front`), `viewEntity` (`self`, `none`, or a type with `viewEntityUuid`), `eyeX/Y/Z` (the eyes, this tick), `cameraX/Y/Z` (the camera of the last drawn frame; in first person 0.1 block in front of the eyes), `yaw`, `pitch`, `fov` (the field-of-view setting, not the drawn field of view), `guiHidden`, the crosshair target's fields as on a player action, `hitX/Y/Z` and `distance` on a hit, and `requestTick`. The server's copy, written when the step is `done`, adds `player`, `playerUuid` and `connection` |
| `FOCUS` | From 1.13.0, always `side=CLIENT`: a forced game focus ended, `forced=false` with `reason` |
| `HUD_HEIGHT` | From 1.12.0, always `side=CLIENT`: Forge's HUD heights `left` and `right` at an `element`'s `phase` (`pre` at its start, `post` at its end), written when they change, with `client.hudHeights` or after `devtool client hud on`. Also `scaledWidth`, `scaledHeight`, `cancelled=true` for a start that was cancelled, by another mod or by the toolkit itself (it cancels the `CHAT` element while the chat history is hidden and for a picture without chat), and `clientTick`. At most 100 are written a second; the first record after the cap says `suppressed=<n>`, the readings left out. Only a change is written, so a cancelled start whose heights equal the last ones written for that element and phase writes nothing: a missing `cancelled=true` does not prove that no mod cancelled. |
| `WORLD_TICKS` | From 1.12.0: a bundle's world-time wait during which some chunk of the watched area got no random ticks. `bundle`, `hash`, `step`, `wait` (`delayTicks`, `record`, `log`, `chunks`), `randomTicks=off`, `reason` (`spectatorsOnly`: only spectators are near; `playersFar`: a player who is not a spectator watches it from 128 blocks or more; `noPlayer`: nobody watches it), `area` (`arena`, or `operator` for the operator's chunk), `dimension`, `chunksOff` and `chunks` at the worst check, `offChecks` and `checks`. A spectator never gives a chunk random ticks. It never fails the bundle |
| `HOLD` | From 1.12.0: `devtool hold`, a player held at a position. `action` (`started`, `ended`), `player`, `playerUuid`, `dimension`; `started` adds `x`, `y`, `z`, `yaw`, `pitch`, `ticks`; `ended` adds `reason` (`done`, `released`, `replaced`, `died`, `left`, `dimensionChanged`, `riding`, `moved`, `sessionStopped`, `serverStopping`), `heldTicks`, `ticks` and `teleports` (how many times it placed the player, including the first placement) |
| `DIMENSION_MOVE` | From 1.12.0: `devtool dimension move`, a player moved to another dimension. `player`, `playerUuid`, `from`, `to`, `asked` (`position` or `spawn`), `askedX/Y/Z` when a position was given (a whole-number `x` or `z` already moved to the block's centre), `loadedDimension=true` when the dimension had to load, `wait=arrived` and `confirmed` (`true`, or `unknown` when the server could not tell) for a waited move, then `arrivedX/Y/Z`, `arrivedDimension` and `outcome` (`moved`, `cancelled`, `arrived`, `notArrived`) |
| `HELD_SLOT` | From 1.14.0: `devtool heldslot`, with `player`, `from`, `to` and `item` |
| `HURT` | From 1.13.0: `devtool hurt`, one hit with a named vanilla damage source, written whatever logging is on: `target`, `targetUuid`, `source`, `amount`, `resetCooldown`, `accepted` (the game took the hit, not that health dropped), `healthBefore`, `healthAfter`, and for a player `spawnProtectionTicks` |
| `RIDE` | From 1.12.0: `devtool ride`, a player mounted or dismounted. `action` (`mounted`, `dismounted`), `player`, `playerUuid`, `vehicle` (its type), `vehicleUuid`, for a horse `tame` and `saddled`, and on a mount `forced` |
| `KEY_BINDING` | `devtool client keys` (1.9.0), always `side=CLIENT`, one per key binding listed: `binding`, `category`, `keyCode`, `key` (the key's name), `modifier`, `context`, `requestTick`, and `duplicate=true` when another binding has the same name. See [commands.md](commands.md#input-and-screen-steps-190) |
| `MENU_STEP` | The client request channel, always `side=CLIENT`. `action` is `claimed`, then `refused` with `reason` and `detail`, or `started`, then `done` or `failed` with `reason`; with `id`, `step` and `request`, and `folder` on `started`, `done` and `failed` of a `create` or an `open`. A `quit` at a menu writes `done` straight after `claimed`; from 1.11.0 a `quit` in a world writes `started`, then `done` with `leftWorld` and `saved` (`true` when the integrated server reports stopped, which the game also says when its save threw; `false` with `detail` when a single-player unload threw; `notApplicable` on a remote server, with `detail` when its unload threw, or when the world was already left; `detail` also names `menu:<exception>` when the title screen threw) once the world is left, or `failed reason=leaveTimeout` when the stages before the unload ran out of time. A reused id writes only `refused` with `id` and `reason=duplicateId`, once per launch, with no `claimed` before it. From 1.8.0 an `inWorld` refusal's `detail` is `paused=<true\|false>`, followed by ` screen=<class>` when a screen is open. From 1.9.0 an `open` writes `action=question` with `question` and `text`, and `action=answered` with `question` and `answer`, and the new requests carry their answer's fields. From 1.10.0 a `failed` with `reason=connectFailed` or `loadFailed` adds the Disconnected screen's `disconnectTitle` and `disconnectMessage` (each left out when it cannot be read) and `waitedMs`. See [commands.md](commands.md#the-client-request-channel) From 1.11.0 `paused=true` on the answers and records of the screen steps run on a screen that pauses single player (`screen`, `hover`, `pointer`, `type`, `click`, `screenshot`). |
| `BAUBLES` | `devtool baubles`. A set carries `action=set`, `player`, `slot`, `slotType`, `item`, `count`, `meta`, `replaced` when the slot held something, and `outcome` (`set` or `rejected`). A clear carries `action=clear`, `player`, `slots`, `cleared` and `outcome=cleared` |
| `BUNDLE_STEP` | One command of a bundle that set `trace`, written just before it runs. Carries `bundle`, `hash`, `index`, `command`, `dueTick`, and `elapsedTicks`, both counted from submission like `durationTicks`; the stamped `worldTick` is the absolute moment |
| `BUNDLE_SOURCE` | Written at every load and reload. Per file: `source` and `sha256` of the bytes, and `bundles` loaded from it. Per bundle: `bundle`, `source`, and the normalized `hash`. `BUNDLE_START` and `BUNDLE_END` carry the same `hash` |
| `AWAIT` | A wait ended, or a single check outside a bundle answered. `command`, `condition`, `outcome` of `satisfied`, `timedOut`, `cancelled` or `pending`, `reason` when cancelled, `waitedTicks`, `timeoutTicks`, plus the condition's own fields (from 1.11.0: `condition=record` with `waitedFor`, `matchedType`, `matchedTick`; `condition=log` with `source`, `waitedFor`, `player`, `matchedLine`, `matchedTick`, `clientTick`, and the client's own `AWAIT side=CLIENT condition=log` when its watch ends; a `wait=server` step `mode=server` with `clientYaw`, `clientPitch`, `serverYaw`, `serverPitch` or `slot`, `serverSlot`, and `serverSeen`; a turn held for a teleport `heldForTeleport`): for `chunks`, `dimension`, `chunks` bounds, `chunkCount`, `loadedChunks`, and `firstUnloadedChunk` when any; from 1.8.0, with `populated`, also `populated=true`, `populatedChunks` (loaded and decorated), `populatedChecked` (the rectangle and one chunk toward -X and -Z) and `firstUnpopulatedChunk` while one is not; from 1.9.0 a `chunks` timeout also `viewDistance`, the server's view distance in chunks. From 1.10.0 `outcome=failed` with `key` (the failure key) and `detail`, when a condition resolved with an answer the step must not pass; for `client`, `step`, `requestTick`, `mode`, `input`, `result`, `released`, `heldTicks`, `expectUuid`, `entityUuid` and `alive`; for `screenshot`, `label`, `requestTick`, and once reported `saved`, `file` and `frameClientTick`. From 1.11.0 every `client` and `screenshot` wait also `player`, the client waited on; `await client` `player`, `online` and `clientVersion`; `reason=operatorDied` when the operator's death ended the wait, and `reason=targetLost` when the player a `client for` step went to left. From 1.12.0 `condition=hold` with `player`, `ticks`, `heldTicks`, `teleports` (placements, including the first) and `holdEnded` (failing with `key=devtool.hold.ended` when the hold ended for another reason than `done`), and `condition=arrived` with `player` and `dimension` (cancelled with `reason=targetLost` or `reason=dimensionChanged`). From 1.13.0 `await client` adds `toolkitClient`, `hello` and `allowActions` (`true`, `false`, `unknown`), with `clientVersion=none` before a hello; `client await screen` (`step=screenWait`) adds `screen`, the screen the client found; a `screenshot` wait for a client step's picture can fail at once with `key=devtool.screenshot.failed` and `detail=step-<result>:<reason>`; and a `chunks ... populated` wait that passes at once keeps `populated` in its `command`. Inside a bundle also `bundle`, `hash`, `index` |
| `CHECKPOINT` | `action` of `arm`, `cue` or `ack` with `label`. Arm: `armedTick`, `timeoutTicks`, `form` (from 1.9.0, `panel` for a client with toolkit 1.9.0 or later, else `title`), `operator`. Cue: `cueTick`, `form` (`chat`, `actionbar`, `title` or `panel`), `sound`, `operator`. Ack: `askedTick`, `ackTick`, `latencyTicks`, `answered` (`arm` or `cue`), and from 1.10.0 `quiet` (`true` when everything it answered was armed or cued by a quiet run, so no chat reply was sent; `false` otherwise). An armed checkpoint that ends also writes an `AWAIT` with `condition=checkpoint`, `label`, `armedTick`, and when acknowledged `ackTick` and `latencyTicks` |
| `ASSERT` | One declared comparison: `predicate`, the scope fields it used, `expected`, `observed`, `outcome` of `pass`, `fail` or `unloaded`, `dead=true` when an entity counted absent was dying, and `note` when the outcome needs one. From 1.12.0 `predicate=player.riding` adds `vehicle` when the player rides something, and a player who is not online is observed `offline`; `predicate=entity.passengers` and `entity.passenger` add `targetUuid` and `entity`. A verdict says only whether the observation matched the declared value; it never says the mod is right or wrong |
| `FIXTURE` | `action` of `claim`, `list`, `clear` or `release` with `handle` and `uuid`. Claim: `entity`, `tag`, `dimension`, `pos`, and `adopted=true` when the entity already carried the tag; from 1.12.0 a claim refused for a copied tag carries `outcome=refused`, `reason=copiedTag`, the claimed entity's `uuid`, the copied `tag`, `cachedHandle` (the handle that tag names), `cachedUuid`, `cachedState`, `cachedDimension` and `cachedLastX/Y/Z`, `carrierUuid`, `carrierEntity`, `carrierDimension` and `carrierPosX/Y/Z`. List: `state` (`loaded`, `unloaded`, `absent`, `removing`, `untagged`, `duplicate` with `carriers`, `unknown`, from 1.12.0 `mismatch` with `carrierUuid`), `fixtures`, last place. Clear: `outcome` of `removed` with `confirmedTick`, plus `unloadPending=true` when its world has stopped updating entities; `failed reason=stillAlive`; `alreadyRemoving`; `refused` with `reason=notOwned` and the entity's `tags`, or `reason=duplicate`, or from 1.12.0 `reason=mismatch` with `carrierUuid`; `notLoaded` with `state`; or `unconfirmed reason=serverStopped`. Release: `outcome` of `released`, `refused` or `notLoaded`, or from 1.12.0 `forgotten` with `carrierUuid` and `untagged` (how many loaded entities its tag was taken off) for a mismatch. The clear record is written a tick after the clear, once the removal is confirmed, so after a teardown that clears and stops in one tick it follows `SESSION_STOP` and `BUNDLE_END` |
| `SCENARIO` | `action` of `checkpoint`, `load` (with `state` of `present`, `absent` or `corrupt` and `enforced`), `resume` (with `restoredFixtures`), `refuse` (with `reason` of `wrongBundle` or `changedHash`), `completed` or `abandoned`; with `scenarioId`, `expectedBundle`, `expectedHash`, `offeredBundle`, `offeredHash`, `operator`, `expectedStop`, `fixtures` as they apply |
| `ARENA_CREATE` / `ARENA_RESET` / `ARENA_CLEAR` | The corresponding `devtool arena` action |
| `PLAYER_INSPECT` | `devtool inspect player`. Carries `openContainer`: `inventory`, or the class of another container the server has open for the player. The server cannot tell the player's own inventory screen from no screen: both are `inventory`. From 1.12.0 also `vehicle` (its type, or `none`) with `vehicleUuid`, and `passengers` (a count) with `passengerUuids` (comma separated) when there are any. From 1.13.0 also `spawnProtectionTicks`, the ticks left of the game's protection after a login or respawn, during which it refuses every damage source but `outOfWorld`, and on a dedicated server with PvP on also lets `fall` through (left out, with one `ERROR` per launch, when it cannot be read) |
| `ENTITY_INSPECT` | `devtool inspect entity`. From 1.12.0 `vehicle`, `vehicleUuid`, `passengers` and `passengerUuids` as on `PLAYER_INSPECT`, and for a living entity `hurtTime`, `maxHurtTime`, `hurtResistantTime`, `lastDamage` (the highest damage of the current invulnerability window, as the game keeps it; left out, with one `ERROR` per launch, when it cannot be read) and, while the game keeps the last damage source (40 ticks, only for damage that got through), `lastDamageType` and `lastDamageTrueSource` (with `lastDamageTrueSourceUuid`, or `none`) |
| `BLOCK_INSPECT` | `devtool inspect block`. Carries `block`, `meta`, `blockState`, `dimension`, the position, `tileEntityClass` when there is one, and from 1.8.0 `blockLight` and `skyLight`: the stored light values, 0 to 15. A solid block that gives no light reads 0, so read the air beside it; `skyLight` is before the time of day dims it |
| `CHUNK_INSPECT` | From 1.8.0: `devtool inspect chunk`. Carries `dimension`, `chunkX`, `chunkZ`, `loaded`, and when loaded the game's flags `terrainPopulated` (decorated), `lightPopulated` and `populated`. An unloaded chunk is `loaded=false`, and is not loaded |
| `BLOCK_FOUND` | From 1.8.0: `devtool find block`, one per position found, up to the limit. Carries `block`, `dimension`, the position and `blockState` |
| `BLOCK_SEARCH` | From 1.8.0: `devtool find block`, the summary after the `BLOCK_FOUND` records. Carries `block`, `state` when given, `dimension`, `from` and `to` (the box as searched, its height clamped to 0 to 255), `found`, `limit`, `truncated`, `chunksSearched`, `chunksSkipped` (not loaded, so not read), `chunksNotRead` (loaded, left unread once the limit was reached) and `elapsedMillis` |
| `INVENTORY_INSPECT` | `devtool inspect inventory` and `devtool inspect container`. One record per occupied slot, plus `occupiedSlots` even when zero. A bauble slot carries `section=baubles`, `area=baubles` and `slotType`. A container whose loot has not rolled writes one record with `lootRolled=false` and `lootTable`, and no `occupiedSlots` |
| `ATTRIBUTE` | `devtool inspect attributes`, one per attribute: `target`, `targetUuid`, `name`, `base`, `value` (the final value) and `modifiers` (the count); from 1.13.0 `min`, `max` (the limits through the attribute's clamp: `none` for no limit, a limit under 0.005 in full in Java's `Double.toString` form such as `1.401298464324817E-45`, any other with two decimals) and `ranged`, left out with one `ERROR` when the clamp fails. With an attribute name after the target, only that attribute |
| `ATTRIBUTE_MODIFIER` | `devtool inspect attributes`, one per modifier, after its attribute: `target`, `targetUuid`, `attribute`, `uuid`, `name`, `operation`, `operationName` (`add`, `multiplyBase` or `multiplyTotal`) and `amount` |
| `NBT` | `devtool nbt`. Carries `truncated` always, not only when true |
| `NBT_VALUE` | `devtool nbt ... path=`, from 1.10.0: one value by path, with the lookup fields of `NBT`, `path`, `found`, and `type` and `value` (a number as stored, a string's text, or a compound's or list's NBT text with `truncated`), or `missingAt` where the path stopped. See [commands.md](commands.md#one-nbt-value-by-path) |
| `ENTITY_LIST` | `devtool entities nearby`, including when nothing matched |
| `ENVIRONMENT` | `devtool environment`. Also written once per launch by the client when client defaults apply, with `side=CLIENT` and the values before and after each setting it applied, and from 1.9.0 with `tutorialDismissed=true` and `tutorialWas` when `client.dismissTutorial` set the tutorial to done |
| `CAPABILITIES` | `devtool capabilities`, and one per mod for `devtool mods` |
| `LOG_CONFIG` | Any change to the enabled categories, and `devtool log status` |
| `LOGGING` | From 1.10.0, a filter that stopped recording by itself: `filter=paused reason=playerGone` with `category`, `player` and `playerUuid`, at the first event that finds the player a following radius filter follows gone, and again only after an event has found them back |

**Written by the toolkit itself.**

| Record | Written when |
| --- | --- |
| `STARTUP` | Once per launch. Carries the version and the bundle load result |
| `WORLD` | Every server start, when the overworld loads, before any other toolkit record of that world. Carries `folder` (the save folder name), `seed`, and `sameAsSession` when a session was active |
| `ERROR` | Anything that failed. Never silent, always with enough context to identify the cause. From 1.13.0 it leads with `side`, as every record does; an unknown `log` category's adds `valid`, every category name; an unknown attribute in `inspect attributes` adds `target` and `targetUuid`; a step that needs a test session says `A test session is needed; start one with devtool session start <name>` |

## Categories

All off by default.

| Category | Records |
| --- | --- |
| `block_place` | A block being placed |
| `block_break` | A block being broken |
| `entity_spawn` | An entity entering the world |
| `entity_death` | An entity dying |
| `entity_damage` | Damage dealt, with the outcome |
| `player_interaction` | Right or left clicking a block |
| `entity_interaction` | Right clicking an entity |
| `item_use` | Using an item while targeting nothing |
| `item_pickup` | A player picking an item up (1.8.0) |
| `entity_remove` | A non-player entity leaving a server world, with why (1.12.0). Chunk unloads only with `diagnostics.removeIncludeUnloads` |
| `entity_join_cancelled` | A non-player entity's join to a world that a listener cancelled (1.12.0) |

A pickup removes the item entity once the whole stack is in the inventory, so an entity count or `devtool entities nearby` right after it no longer finds the item: the `ITEM_PICKUP` record is the evidence. Its `count` is the amount that went in; a stack that only partly fits writes the part taken, and the rest gets its own record when it is picked up later. A filter is judged at the item entity's position.

```
devtool log block_place on
devtool log block_place off
devtool log all off
devtool log status
```

A category name not in the table fails the command. From 1.13.0 its message lists the valid names (`Unknown logging category: <name>. Valid categories: block_place, ...`; before, it pointed at `devtool log status`), and its `ERROR` record carries them as `valid`.

## Filters

A category can be narrowed to the dimension's arena or to a radius around you.

```
devtool log entity_spawn on arena
devtool log entity_spawn on radius 32
devtool log entity_damage on radius 16 follow
```

One filter per category, replacing any previous one. Filters do not compose into expressions, deliberately: the question "why is this event missing from my log?" should not require reasoning about a boolean expression.

A radius filter is anchored where you stood when you applied it, and does not follow you. A filter that moved would make whether an event was recorded depend on where you happened to be standing.

From 1.10.0, `radius <n> follow` is the exception you ask for by name: the centre is the player who turned it on, wherever that player is at each event, in their current dimension, so a test that teleports you 3000 blocks away still records what happens next to you. `log status` names it `radius=<n> follow player=<name>`. While that player is not online nothing is recorded, and the first event that finds the player gone writes one `LOGGING filter=paused reason=playerGone` record, so an empty stretch of log says why. The filter learns the player is back only from an event of its category, so the record comes again only after such an event has found them online.

Applying an arena filter in a dimension with no arena fails, and changes nothing.

### Filters and silence

An excluded event and an event that never happened are identical in the log. Before concluding the game did not do something, check what was actually being watched.

The log answers that on its own. Every change to the enabled set writes a `LOG_CONFIG` record, and so does `devtool log status`:

```
[DevToolkit][LOG_CONFIG] side=SERVER worldTick=1204 action=enable category=entity_spawn filter="radius=32.0 at 10.5,64.0,-3.5 dim=0" enabledCount=2 enabledCategories=block_place,entity_spawn filters="entity_spawn=radius=32.0 at 10.5,64.0,-3.5 dim=0"
```

`action` is one of `enable`, `disable`, `disableAll` or `status`.

`enabledCategories` is comma separated. `filters` is **semicolon** separated, because a filter description contains commas of its own.

The full enabled set is repeated on every one of these, so any single line tells you what was being recorded at that moment. You do not have to accumulate state across the file, and you do not need chat.

## entity_spawn will flood if you let it

Generating fresh terrain genuinely spawns hundreds of entities, and they are all real spawns, so they are all recorded. This is correct behaviour and it will still make your log unusable.

Filter it. Dropped items and experience orbs are excluded by default for the same reason, since one mob death produces a burst of both; `spawnIncludeItems` in the config turns them back on when item drop timing is what you are testing. From 1.12.0 the same key applies to `entity_remove` and `entity_join_cancelled`. Their filters are their own: each category takes its own `devtool log <category> on ...`, and `entity_spawn`'s filter does not narrow them.

Entities arriving because a chunk loaded are **not** recorded. Only genuine spawns are.

A spawn egg names its entity after the `ENTITY_SPAWN` record is written. Minecraft spawns the entity first and applies the egg's custom name afterwards, so the spawn record of an entity from a named egg has no `name`.

## Sessions

```
devtool session start spell_damage
devtool session stop
```

While a session is active, every record carries `session` and `sessionTick`, the latter counted from the session's start. A session lives in memory. It survives returning to the title screen and reopening the same save. Opening a different save ends it, as described below. A full restart of the game or the server ends it too; only a scenario checkpoint restores one.

`session stop` forgets the session's fixture handles, but the tags stay on the entities, so a new session of the same name finds and adopts them again on its first `devtool fixture list` or `devtool fixture claim`. Nothing is adopted by itself.

## Worlds

Every server start writes a `WORLD` record with the save's `folder` and `seed`, before any other toolkit record of that world. In single player a server starts each time a world opens, by hand or by a `create` or `open` of the client request channel alike.

A session never spans two saves. Two saves are the same when their folder name and seed match.

- Reopening the same save keeps the session, and `WORLD` carries `sameAsSession=true`.
- Opening a different save writes `SESSION_STOP reason=worldChanged` first, after an `OPERATOR action=unbound` if an operator was bound, and then `WORLD sameAsSession=false` with no session. Nothing from the new save carries the old session's name. The session's fixtures are forgotten; the entities themselves stay.
- With no session active, `WORLD` carries no `sameAsSession`.

A world deleted and recreated with the same name and seed counts as the same save. A brand new world generates its spawn area before the `WORLD` record, so with `entity_spawn` still on from the previous world, its first animals are recorded under the old session.

Enabled logging categories are not tied to a save. They last until the game closes.

After `WORLD`, and before the first tick, the server start also reloads bundles and configuration, exactly as `devtool reload` does, and writes `RELOAD trigger=serverStart`. On a dedicated server the load records, `BUNDLE_SOURCE` and an `ERROR` for each load problem, therefore appear twice at start: once from the process starting and once from this reload, the second batch followed by the `RELOAD` record. In single player the first batch is at game start and the second when a world opens.

## Marks

```
devtool mark ABOUT_TO_CAST
```

A marker record with a label and nothing else. It asserts nothing and carries no verdict. Use it to find the interesting part of a long log, and put one before each step when a human is performing a sequence, so that a missing record can be told apart from a step that was never reached.
