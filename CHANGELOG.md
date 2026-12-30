# Changelog

## 1.17.0

### Added

- **Why a command failed, in words.** Failed and tolerated commands have `failureText` in the log, in result files and in inbox answers: the text the chat shows, with its values.
- **Keys with spaces in the name.** `client key "Open Skill GUI" press` works, also in `client keys` and `client await`. A name that is not found gets up to three near names.
- **Pictures from inside a block.** Every picture's record says in which block the camera stood and whether it covered the view. With `refuseInBlock=true`, `devtool screenshot` and `devtool tour` save no picture whose view a solid block hides.
- **Set the view distance.** `client distance <2-32>` sets how far your client shows the land. The player's own value always comes back, also after a crash.
- **Videos that are small enough to share.** `clip=mp4` now compresses its pictures: a video that took 44 MB takes about 3 MB. The single pictures stay exact. Give `await screenshot` 4 more ticks for each picture with `clip=mp4`; an old timeout can be too short.
- **A "look at this" key.** One press saves a picture without the HUD and writes the exact place and the block you look at into the log, so an agent can find it. It is F9 when `client.requestChannel` is on and no other key binding uses F9; otherwise you set it under Controls. `client.lookKey` names another key or `none`.
- **A tour that you answer.** An agent lists up to 64 places with a question each. You start the tour with a key, walk and fly freely at each place, and answer with the arrow keys: good, looks wrong with a picture and a note, on, or back. Then you are back where you were. `devtool walk` starts it, and the answers are in the log.
- **Count blocks by their light.** `devtool blocks count` takes `block=`, `blockLight=<min>-<max>` and `skyLight=<min>-<max>`, for example to find dark lava, and `positions=<0-64>` writes the first places.
- **Why a wait for land did not end.** When a chunk is farther from every player than the server sends land, the timeout of `devtool await chunks` says `cause=beyondViewDistance` and the `reach`.
- **A move to a place in the same dimension.** `devtool dimension move ... same=teleport` teleports a player who is there already, so one step brings a player to a place from anywhere.
- **A slot by its item.** `client click slot item=<id>` and `client tooltip container item=<id>` find the slot, with `in=container|player` and `nth=<n>`. When several slots have the item, the refusal names them. In a screen that gives two slots the same number, such as the creative inventory's own tab, slots are now numbered by their place.
- **Five new record types**, `LOOK`, `WALK`, `WALK_PLACE`, `WALK_ANSWER` and `BLOCK_COUNT_PLACE`, for 108 in total.

### Fixed

- **Answers that got lost.** When another program, such as a virus scanner, held an answer, status, result, snapshot or clip file for a moment, the file was never written. The toolkit now tries again for up to 10 seconds while the game goes on, and at a normal close for up to 2 seconds.
- **Held keys that some mods did not see.** A key held with `raw=true`, and Shift, Ctrl or Alt held by a step, read as up on standard Forge for mods that loaded before the toolkit. It is now set before almost all other mods run. `downTicks` and `listenersBefore` in the record say how long it was down and how many listeners still ran earlier.
- **A refused picture tour said "No hold".** `devtool tour` said "No hold" for a player who is dead or rides something, although no hold was asked for. It now says "Refused". `devtool hold` says the same; the keys did not change.

### Compatibility

- **An older client on a 1.17.0 server** keeps working. `walk start`, `client distance`, `refuseInBlock=true`, `slot item=` and key names with spaces need a 1.17.0 client and are refused at once for an older one.
- **A 1.17.0 client on an older server** keeps working.
- An inbox request that runs a bundle is now answered after the run's result file is written.
- No command, key, record type or reason was removed or renamed.

## 1.16.0

### Added

- **Land that works without a player.** `devtool land hold` keeps an area loaded and working in any dimension while a test session runs, within Forge's own limits, and waits until it is generated. `devtool land watch` says whether tested land unloaded, and `BUNDLE_END` has `landAsleep=true` when it did, or was not loaded at the start.
- **Compare a box of blocks.** `devtool blocks snapshot` remembers a box and `devtool blocks compare` says what changed, by kind and place, with `from=`, `to=` and `expect=`.
- **Count and update blocks.** `devtool blocks count` counts an area by block or state. `devtool blocks update` gives each block of one kind one update, so generated lava starts to flow if it can.
- **Server speed.** `devtool phase start` and `phase stop` measure every server tick between them: the longest tick by its number, the 95 and 99 percent times, new chunks, and a file with every tick.
- **Did an item change?** `devtool item snapshot` and `devtool item compare` compare everything that is saved of the items in both hands, mod data included, and name the first difference.
- **Land in pictures.** Every picture's record says how much land the client had. `devtool screenshot ... land=<x>,<z>[,<x2>,<z2>]` waits for that land and for it to be drawn, and makes no picture when it does not come.
- **Pictures from fixed places.** `devtool tour <label> <place> ...` takes one picture from each of up to 64 places and brings the player back, also after a failure or a stop. One `PICTURE_TOUR` record says how it went, and an inbox line may now have 2,048 characters, so a list fits.
- **How many players were drawn.** A `frames` recording says how many other players its frames drew, and `players=<n>` starts it only when that many are drawn.
- **Commands of other mods from the inbox.** Put a command's name on `inbox.allowedCommands`, and both inboxes run it and answer with the lines it said. The list is empty until you fill it, and commands of the game never run this way.
- **A second try for `connect`.** `connect <host> retries=<1-5>` on the client request channel tries again when the server gave no answer to the login. The answer says how many attempts it took.
- **Why a `connect` failed.** When the login got no answer, the answer says `cause=noAnswer`, in every language of the game and also without `retries`.
- **A wrong request says the right form.** Every request refused `badArguments` now has a `detail`: what was wrong, or `use: ` with the accepted form.
- **Twelve new record types**, `LAND`, `BLOCK_SNAPSHOT`, `BLOCK_COMPARE`, `BLOCK_CHANGE`, `BLOCK_COUNT`, `BLOCK_TOTAL`, `BLOCK_UPDATE`, `TICK_TIME`, `PICTURE_TOUR`, `PICTURE_TOUR_STOP`, `ITEM_SNAPSHOT` and `ITEM_COMPARE`, for 103 in total.

### Fixed

- **Answers of two clients at the same moment.** With two or more clients, an answer such as "picture saved" could count for the other player when both arrived together, so a group picture could say `late` although every file was there. Every answer now counts for the player who sent it.
- **`await client` during a reconnect.** After `client reconnect`, `devtool await client <player>` could pass on the connection the client was about to leave. It now waits until the client is back, and says `reconnecting` in its record and its timeout.
- **An error line at a reconnect or a leave.** When the server was busy at that moment, the client could log `Error executing task` after it left the world.
- **A server that did not close.** Stopping a dedicated server while a bundle that the server itself had started still waited ended in an error of the toolkit, and the server could hang. In single player with `serverInboxSinglePlayer=true`, leaving the world at such a moment froze the game. Both now close normally, and the run is recorded as ended.
- **A very far teleport no longer stops a single-player game.** After a `tp` in a bundle, or a `devtool hold`, over a very long way (seen at 1,000,000 blocks in x and in z; 10,000 was fine), the game could hang for good. For other players, a teleport by a bundle, a hold or the inbox no longer writes `moved too quickly!`, and the position is no longer sent a second time for that reason. This also covers a teleport that another mod makes at the end of a server tick, so test such a mod once without the toolkit.
- **A hold in the air no longer ends by itself.** When the server stood still for a moment, a held player who was not flying fell more than 2 blocks, and `devtool hold` ended with `reason=moved` although nothing had moved them. Now the player is put back and the hold goes on.

### Compatibility

- **An older client on a 1.16.0 server** keeps working. `tour`, `screenshot ... land=` and a `frames` recording with `players=` need a 1.16.0 client and are refused at once for an older one. The land and player counts in the records come from a 1.16.0 client only.
- **A 1.16.0 client on an older server** keeps working.
- No command, key, record type or reason was removed or renamed.

## 1.15.0

### Added

- **A test game that leaves your mouse alone.** With `B:leaveMouseAlone=true` under `client`, the game does not move, hide or hold your mouse on its own, so you can use the computer while a test runs. Click inside the game window to play by hand. It is off by default and read at game start. Tested on Windows; on macOS the game can still take the mouse. A picture of an open screen can differ with it on: send `client pointer park` before the picture, with the screen open. The new `MOUSE_POLICY` record says it is on, and every input record says `mouseHeld`.
- **Wait for a picture from the inbox.** `screenshot <label> wait=done` is answered when the picture is saved, with its `file` and the open `screen`.
- **Which screen was open.** Every picture's record says `screen`, and `BUNDLE_END` and the result file say `openScreen`, the screen a run left open. A run that is not quiet also says it in one chat line.
- **Pictures of several players with one command.** `devtool screenshots <label> <delayTicks> <player>[@<yaw>,<pitch>,<distance>] ...` asks up to 8 players' clients in the same tick. In a bundle or the inbox it waits for all of them and writes one `SCREENSHOT_GROUP` record that says which were saved, failed, left or late.
- **Turn a player's body.** `devtool client body <yaw> [of=<player>]` sets the direction your client draws a body in, at once, and `POSE` says `bodyYaw` and `headYaw`.
- **Press a key that has no button.** `client key` presses and holds a mod's binding that has no key, and never gives it one, so your controls stay as they are.
- **Check a bundle before you run it.** `devtool bundle check <name>` reads a bundle and the bundles it runs, without running anything, and writes a `BUNDLE_CHECK` record for each command that would fail as written, may fail, or was not checked. A missing session at command 138 is found before the first command runs.
- **Go back to the title screen.** `leave` on the client request channel leaves the world and keeps the game open, so one launch can test several worlds.
- **Clearer answers.** A client step nobody waited for is answered with `clientReport=notWaited`; a step names the holds it ended in `endedHold`; a request file with a name that is not allowed leaves one record with `reason=badName`; `loadAborted` names `fml.queryResult` when the game was started with it.
- **Four new record types**, `MOUSE_POLICY`, `SCREENSHOT_GROUP`, `SCREENSHOT_GROUP_PLAYER` and `BUNDLE_CHECK`, for 91 in total.

### Changed

- **`client hover ... wait=started` goes on as soon as the pointer is in place**, so the next step can act during the hover. Before, it waited for the hover's end. A bundle that judges a tooltip with `item=` must use `wait=done`: with `wait=started` it now goes on before the tooltip is judged, and a wrong or missing one is only in the `HOVER` record. Use `wait=done` with `screenshot=` too: the picture is taken at the hover's end, and a next step that moves the pointer or changes the screen ends the hover before it.
- **A new icon**: a red toolbox with a check mark.

### Fixed

- **The delay after a nested run counts from its end.** `delayTicks` on the command after `devtool run` counted from the nested run's start, so after a long one the command ran at once. A bundle that relied on this now takes longer.
- **The guide says when a bundle's commands run**: at the end of a server tick, after the worlds have ticked.
- **A held attack keeps digging when the window comes to the front.** On standard Forge, with a forced focus (`client focus gained force=true`), the game stopped digging at that moment, and the hold still said `released=done`.
- **The comment on `client.allowActions`** also names recordings and the body's pose, and the one on `client.requestChannel` names all that the channel does in a world.

### Compatibility

- **An older client on a 1.15.0 server** keeps working. `client body` needs a 1.15.0 client and is refused at once for an older one. A 1.14.0 client refuses a key without a button as before (`unbound`), and a `hover ... wait=started` waits for its end. `screenshots` works with a client that reports its pictures, from 1.10.0, and needs 1.14.0 for a camera.
- **A 1.15.0 client on an older server** keeps working; `openScreen` and the other new answers are written by a 1.15.0 server only.
- No key, record type or reason was removed or renamed.

## 1.14.0

### Fixed

- **A button keeps its id.** A `screen` request of the client request channel wrote the request's id over each `SCREEN_BUTTON`'s own `id`. Now `id` is the button's, and the three screen records carry the request's id in the new field `requestId`.
- **A tolerated failure says why.** `TOLERATED`, and the result file's `toleratedSteps`, have `detail` when the failure says more than its key, such as `step-refused:screenOpen`.
- **A refused `await log client` has its `AWAIT` record**, with `outcome=failed` and the key, as other failed waits have.
- **`routeUnavailable` names what is missing.** Its `detail` now gives the class, field or method that the game's input library does not have, beside the exception; two failures in it are parted by `; `, not by a comma.
- **A command refused by another mod has its key.** When a mod refuses a command through Forge's command event with a command error, the failure now has `key`, the error's own, in a waited inbox answer and for `expectFailure`.
- **Queued keys on Cleanroom 0.7.16 and later carry the held modifier keys**, so `Keyboard.getModifiers()` returns them during the event.

### Added

- **The server inbox in single player.** `B:serverInboxSinglePlayer=true` under `inbox` opens it when a world starts, so a bundle can run while a mod cancels the host's commands or the host is dead. Opening the world to LAN closes it. A paused game writes `paused.json` in its folder too.
- **Recordings on the client.** `client record input on` writes a person's key and mouse events in order, with times, and the target of each attack and use; what a person types is never recorded, and the player sees a chat line. `client record sounds on` writes a `SOUND` line for each sound about to play, also on a muted client; `client record frames on` writes one `FRAME_TIME` record at its end with the average, longest and 99 percent frame time. A recording ends with `off`, after its `seconds`, after 20,000 lines, or when the world is left, and only reads. `client record particles on` counts the particles of each tick, as asked and as really added, and `client record camera on` writes the camera's angles, as mods left them and as drawn.
- **Measuring a picture.** `devtool screenshot ... find=#RRGGBB` counts the pixels of a colour and gives the box around them, and `region=x,y,width,height` gives a part's mean colour and a hash. `devtool assert picture` compares the count with a number, or two pictures' regions with each other, so a HUD can be tested without looking at it. `anchor=bottom_center` and eight other points count the region from an edge or the center, so one test fits every window size.
- **A step that must fail.** `"expectFailure": { "detail": "Vanilla XP is disabled." }`, or `{ "key": "..." }`, on a bundle command passes only when the command fails with exactly that. A success or another failure fails the step. It is written as an `ASSERT` record with the real failure in it, and the bundle goes on.
- **Recording an animation.** `devtool screenshot <label> burst=14 every=1` takes a row of pictures, `camera=90,0,4` takes them from the player's side, and `clip=mp4,gif,sheet` makes a video, a GIF and one image with all pictures side by side. `slow=10` plays it ten times slower.
- **`devtool client pose [player]`** writes the angles of the head, body, arms and legs a player was drawn with, to check an animation by number.
- **`devtool heldslot <player> <0-8>`** sets the held hotbar slot from the server, whatever screen is open.
- **Twelve new record types**, `HELD_SLOT`, `RECORDING`, `INPUT_TRACE`, `INPUT_CLICK`, `SOUND`, `PARTICLES`, `CAMERA_TRACE`, `FRAME_TIME`, `POSE`, `PICTURE_COLOR`, `PICTURE_REGION` and `CLIP`, for 87 in total.

### Compatibility

- **An older client on a 1.14.0 server** keeps working. `client record`, `client pose` and the new options of `devtool screenshot` need a 1.14.0 client and are refused at once for an older one, with `devtool.client.noClient` or `devtool.screenshot.noClient`. `heldslot`, `expectFailure` and the server inbox in single player need nothing from the client.
- **A bundle with `expectFailure` on an older toolkit** fails at that step, since the older toolkit does not know the word.
- **A log reader that finds a `SCREEN_BUTTON` of a channel request by `id`** must use `requestId` now. `SCREEN_INFO` and `SCREEN_SLOT` still have the request's id in `id` too.
- No key, record type or reason was removed or renamed.

## 1.13.0

The theme is fewer guesses: a test can hurt an entity with a named source, read an attribute's limits, wait for a screen, a step's picture and a ready client, hold Shift, Ctrl or Alt through a hover or a click, and give a window in the back the game's focus. It also fixes queued keys on Cleanroom 0.7.16 and later. The items came from other projects' test sessions with the toolkit.

### Fixed

- **Queued keys work on Cleanroom 0.7.16 and later.** A Cleanroom version after 0.7.14 (seen in 0.7.16 to 0.7.20) changed the method of its input queue that takes a key, and the toolkit no longer found it. So on those versions every queued key (`client key ... press|hold route=queue`) was refused `routeUnavailable`, from 1.9.0 to 1.12.0, and `client type` (from 1.11.0) and a slot click with a hotbar number key (`key=<n>`) fell back to the direct route with `fallback=noKeyQueue`. The toolkit now finds both forms of the method. A queued key press, a queued hold, typing and a slot click with a number key were shown going through the queue on Cleanroom 0.7.20-alpha.
- **An `await screenshot` refused for a client older than 1.10.0 names the version needed in its `ERROR` record.** The record now says, for example, `Developer (client toolkit 1.9.0, reporting a picture needs 1.10.0)`. Before, it named only the client's version, and only the command's text named 1.10.0, which a quiet bundle never shows. The new wait for a client step's picture writes its record the same way, naming 1.13.0.

### Added

- **Hurting an entity.** `devtool hurt <target> <amount> [source=<name>] [resetCooldown]` hits one living entity once through the game's own damage call, with one of 20 vanilla damage sources (`generic` by default, `magic`, `lava`, `fall`, `outOfWorld` and others). `resetCooldown` clears the hurt cooldown first. The new `HURT` record says whether the game took the hit and the health before and after, and is written whatever logging is on. It needs no session and no client.
- **The protection after a join or respawn.** `inspect player` and `HURT` add `spawnProtectionTicks`, the ticks left of the game's 60-tick protection, during which every source but `outOfWorld` is refused (`fall` too gets through on a dedicated server with PvP on).
- **Attribute limits.** Each `ATTRIBUTE` record adds `min`, `max` and `ranged`, read through the attribute's own clamp. A limit with no bound is `none`; a limit a mod set to `Double.MAX_VALUE` prints in full. `inspect attributes <target> <attributeName>` reads one attribute; a name the target lacks fails, with `target` and `targetUuid` on the `ERROR`.
- **A wait for a screen.** `devtool client await screen [class] [timeoutTicks]` pauses a bundle until a screen of that class, or any screen, is open on the client. `AWAIT` names the `screen` found; no screen in time is `devtool.wait.timeout`.
- **Waiting for a step's picture.** `await screenshot <label>` also waits for a picture a client step asked with `screenshot=`, such as a `tooltip`'s. A step that answers without taking it (`picture=notAsked` or `picture=failed`) fails the wait at once with `devtool.screenshot.failed` and the detail `step-<result>:<reason>`. A label asked twice of one player in one tick is refused with the new key `devtool.screenshot.labelInUse`.
- **Keys during a hover.** `client hover <x> <y> [shift] [ctrl] [alt]` holds those keys for the whole hover. `HOVER` adds `keys` and `keysSeen`. A hover started in a window in the back keeps its keys until `client focus lost` or its end.
- **Keys on a button or point click.** `client click button [shift] [ctrl] [alt] <id|label=<text>>` (or the keys after an id) and `client click at <x> <y> [left|right] [shift] [ctrl] [alt]` hold the keys while the screen handles the click, with `keys` and `keysSeen` in the record. They go up right after it, and before the old screen's `onGuiClosed` runs when the click opens or closes a screen. A label click takes keys only before `label=`.
- **A clearer refusal for `shift=true`.** On the tooltips, the hover and the button and point clicks, `shift=true`, `ctrl=...` or `alt=...` is refused `badArguments` with `detail=bareWord:<key>`.
- **A missing button described.** A `noButton` refusal adds `present` and, when a button with that id or label exists but is hidden, `visible`, `enabled` and `matches`.
- **The game's own focus.** Every input record that says `focus` adds `gameFocus` and `forcedFocus`. A held attack digs only with the game's own focus, which `gameFocus` now shows.
- **Forced focus for a window in the back.** `client focus gained force=true`, for tests, sets the game's focus without touching the window. It is refused `noWorld`, `screenOpen` or `pauseOnLostFocus`, does nothing when the game already has focus, and ends at `client focus lost`, a screen opening, leaving the world, the focus cleared elsewhere, or the window gaining focus; the new `FOCUS` record names the reason (`focusLost`, `screenOpened`, `leftWorld`, `focusCleared`, `windowFocused`). While forced, a held attack really mines blocks.
- **Waited inbox requests.** A single command-inbox or server-inbox request with `wait=started` or `wait=done`, such as `client respawn wait=done`, runs as a one-step run `inbox-request-<id>` and is answered when its wait ends, with `waited=true`, `durationTicks`, and on a failure the step's `key` and `detail`. It may run with the operator dead.
- **`session end`**, the same as `session stop`.
- **Two new record types**, `HURT` and `FOCUS`, for 75 in total.

### Changed

- **`connect`, `open` and `create` answer later.** The client request channel answers `done` only once the client has a world and a player and no joining screen is open. A different world joined is still said at once.
- **Step pictures reach a 1.13.0 server.** A 1.13.0 client now reports the picture of a client step's `screenshot=` and a hover's picture in a world, so a 1.13.0 server writes `SCREENSHOT side=SERVER` for them too, where 1.12.0 wrote none.
- **`await client` records more.** `AWAIT condition=client` from `await client` adds `toolkitClient` and `hello` between `online` and `clientVersion`, and `allowActions` after it (`true`, `false`, or `unknown` before a hello); `clientVersion` is now always written, `none` before a hello. Its timeout detail carries the same fields after `player=<name>`. It still passes when actions are not allowed.
- **`inspect attributes` reads its second word.** Up to 1.12.0 words after the target were ignored. Now a second word is an attribute name, and the command fails when the target has no attribute of that name; a third word is a usage error.
- **One screenshot label per player per tick in a run.** A second `devtool screenshot` (or client step `screenshot=`) with the same label for the same player in the same tick, while a bundle run keeps the first for `await screenshot`, is refused `devtool.screenshot.labelInUse` before it is sent. Up to 1.12.0 both were sent and shared one file name.
- **A hover without a picture writes no `picture` field.** Up to 1.12.0 it wrote `picture=notAsked`.
- **A refused step that asked a picture says so.** A 1.13.0 client adds `picture=notAsked` to a refused or failed answer whose picture was never queued (reported only to a 1.13.0 server).
- **The session-needed refusal's text.** The `ERROR` of `devtool.session.none` now says `A test session is needed; start one with devtool session start <name>`, with the step as `detail`.
- **An unknown log category lists the valid ones.** The message is `Unknown logging category: <name>. Valid categories: ...` instead of pointing at `devtool log status`, and the `ERROR` adds `valid`.
- **Every `ERROR` leads with `side`**, as every other record does.
- **`await screenshot` with no picture under its label** says the wait tracks pictures asked with `devtool screenshot` and with a client step's `screenshot=`.
- **`await chunks ... populated`** that passes at once keeps `populated` in its record's `command`.
- **Documentation correction: Shift, Ctrl and Alt on Cleanroom.** The code did not change here. The 1.7.0 notes said the tooltip's keys are refused `modifierUnavailable` on Cleanroom; that was wrong. They are written in the same raw key state as `raw=true`, which the toolkit finds on Cleanroom too, and are refused only where it finds none or a key does not read back. On Cleanroom 0.7.20-alpha, a tooltip and a hover with `shift` wrote `keysSeen=shift`, in single player and on its dedicated server. The checks used no item with a Shift-only line, so the line itself was not seen.
- **Inbox `wait=` requests are no longer refused.** Up to 1.12.0 a single request with `wait=started` or `wait=done` failed `devtool.client.waitOutsideBundle`; now it is answered when its wait ends. A request with only `wait=server` or `expect=` (no `wait=started` or `wait=done`), and `client await`, are still refused.

### Compatibility

- **An older client on a 1.13.0 server** keeps working, and every server-side part works with it: `hurt`, the attribute limits, `spawnProtectionTicks`, the `await client` fields, the waited inbox requests and the record fixes. `client await screen`, `focus gained force=true`, and keys on a hover or a button or point click are refused at once with `devtool.client.noClient`, the message naming its version and 1.13.0. `await screenshot` of a client step's picture is refused `devtool.screenshot.noReport` for a client older than 1.13.0; the message and the `ERROR` record name the client's version and 1.13.0.
- **A 1.13.0 client on an older server** sends none of the new report fields (`gameFocus`, `forcedFocus`, `present`, `visible`, `enabled`, `matches`, button and point click `keys`, `picture=notAsked`) and no step picture reports.
- No existing field, key, record type, category or reason was removed or renamed. The hover's `picture=notAsked` without a picture is left out, as above.

## 1.12.0

The theme is evidence you can scope: a hover says what it can see and can probe without failing, a wait warns when its world cannot change, the server can hold, move and mount a player, a hit names its sources, an entity's removal and a cancelled join are recorded, and a dedicated server can run requests with no player online. The items came from other projects' test sessions with the toolkit.

### Added

- **A hover that probes.** `devtool client hover ... item=<item id> probe=true` compares what it saw with `item=` but never fails on it: it ends `done`, and `HOVER` adds `probe=true` and `matched=true|false`, so a bundle can check several points and go on. `probe=true` without `item=` is refused `badArguments` with `detail=probeNeedsItem`.
- **What a hover watched.** Every `HOVER` from a 1.12.0 client says `watched=forgeTooltipEvent`: a hover sees only a tooltip drawn through Forge's tooltip drawing. `tooltip=notObserved` is not "no tooltip", and a mod that draws its own tooltip box is not seen. The manual says so beside the step, in the record table and by the two failure keys, with an example.
- **Reading the camera.** `devtool client camera` reads where the player looks without moving anything: the view, the entity watched, the eye and camera positions, the angles, the field-of-view setting, whether the HUD is hidden, the open screen and the crosshair's target with the hit point and distance. The new `CAMERA` record is written on the client and, once done, on the server.
- **Forge's HUD heights.** With `client.hudHeights` or after `devtool client hud on`, the client writes the new `HUD_HEIGHT` record when Forge's left or right HUD height changes at an element's start or end, at most 100 a second (`suppressed` counts the rest), with `cancelled=true` for a start that was cancelled, by another mod or by the toolkit's own chat hiding.
- **A warning when a wait's world cannot change.** During a bundle's world-time waits the server checks once a second whether the arena, or the operator's chunk, gets random ticks: only when forced, or watched by a player who is not a spectator less than 128 blocks away. When some chunk did not, the new `WORLD_TICKS` record says why (`spectatorsOnly`, `playersFar`, `noPlayer`). It never fails the bundle.
- **Holding a player in place.** `devtool hold <player> <x> <y> <z> [<yaw> <pitch>] ticks=<1-1200> [wait=done]` keeps an online player at a place, putting them back when they drift and clearing their fall distance; `devtool hold release <player>` ends it. The new `HOLD` record says how it ended. While it runs, `client look`, `client face` and `ride mount` of that player are refused `devtool.hold.active`, and block clicks may do nothing. To keep a player on a ladder, hold the sneak key instead.
- **Moving a player to another dimension.** `devtool dimension move <player> <dimension> [<x> <y> <z> [<yaw> <pitch>]] [wait=arrived]`, in a test session, moves a player without a portal through the game's own dimension change, with no End credits. Every dimension but 0 needs a position. The new `DIMENSION_MOVE` record has the asked and arrived positions and the outcome.
- **Riding.** `devtool ride mount <player> <selector|uuid> [force=true]` and `devtool ride dismount <player>`, in a test session, mount and dismount through the game's own riding calls; the new `RIDE` record names the vehicle. `inspect player` and `inspect entity` add `vehicle`, `vehicleUuid`, `passengers` and `passengerUuids`, and `devtool assert player <name> riding <uuid|none>`, `assert entity ... passengers <n>` and `passenger <uuid>` check them.
- **The sources of a hit.** `ENTITY_DAMAGE` names `immediateSource` and `trueSource` with their UUIDs, `owner=unknown` for a projectile whose shooter the game cannot name, and `projectile` when a projectile struck the target in that tick and neither source names it. Only the first hit on that target after the impact gets it.
- **Hurt details.** `ENTITY_INSPECT` of a living entity adds `hurtTime`, `maxHurtTime`, `hurtResistantTime`, `lastDamage` and, while the game keeps it, `lastDamageType` and `lastDamageTrueSource`.
- **Identity on a spawn.** `ENTITY_SPAWN` adds `entityUuid`, and for a dropped item `item`, `itemCount`, `itemMeta` and `itemHasNbt`, for an orb `xp`.
- **Removals and cancelled joins.** Two new logging categories, `entity_remove` and `entity_join_cancelled`, write the new `ENTITY_REMOVE` (with why: `died`, `dimension`, `removedAlive`, `removed`, `unloaded`) and `ENTITY_JOIN_CANCELLED` records, each with position filters of its own. A removal after a dimension trip says where the entity left from. Chunk unloads are recorded only with `diagnostics.removeIncludeUnloads`, and `diagnostics.spawnIncludeItems` now also applies to the two new categories.
- **The inbox opener as operator.** When a bundle the command inbox started begins, or after any of its steps starts a session (such as `session start`), while a session is active and nobody is bound, the inbox operator becomes the session's operator (`OPERATOR action=bound by=inbox`).
- **The server inbox.** With `inbox.serverInbox=true` (off by default), a dedicated server opens a second inbox at start in `config/devtool/server-inbox/`, which runs request lines as the server, so it works with no player online. `screenshot` and the server's own `client` steps are refused `badArguments` with `detail=needsPlayer`; `client for <player>` runs. A late failure goes to the server's log. In single player the key does nothing and writes one `INBOX action=refused reason=integratedServer`. `INBOX` records now say `inbox=player` or `inbox=server`, and a server inbox run's records and result file say `inbox=server`. The manual explains why vanilla RCON cannot run a command in 1.12.2.
- **New failure keys** for the hold, the dimension move and riding, such as `devtool.hold.active`, `devtool.dimension.positionRequired` and `devtool.ride.tooFar`, and `devtool.session.none`. The full list is in `docs/bundles.md`.
- **Eight new record types**, `ENTITY_REMOVE`, `ENTITY_JOIN_CANCELLED`, `CAMERA`, `HUD_HEIGHT`, `WORLD_TICKS`, `HOLD`, `DIMENSION_MOVE` and `RIDE`, for 73 in total.

### Changed

- **A fixture handle never moves to a copy of its entity.** Up to 1.11.0, when another entity carried a fixture's tag, as a copy made from the fixture's NBT does, the handle could follow the tag to the copy. Now a claim adopts a tagged entity only when it is the handle's cached entity or nothing is cached. A claim that meets a copy is refused with `reason=copiedTag`, a `FIXTURE outcome=refused` record naming the cached fixture (`cachedHandle`, `cachedUuid`, `cachedState`) and the carrier, and an `ERROR` whose message gives the steps that let the claim succeed in the state found. When the handle asked for already belongs to another entity, the claim is refused as a taken handle first, and the copy is reported only on the next claim. A dying entity that carries a copy is refused with no steps: claim a living entity. `fixture list`, `clear` and `release` no longer move a handle to a copy: `list` reports `state=mismatch` with both UUIDs, `clear` refuses a mismatch and removes nothing, and `release` of a mismatch forgets the handle and takes its tag off every loaded carrier (`outcome=forgotten`, `untagged`), removing no entity; its reply can say "N forgotten". A fixture that changed dimension keeps its UUID and is not a mismatch. **What an existing bundle may see:** a claim, list, clear or release that used to quietly take over a copied entity now refuses or forgets instead, and a `stopOnFailure` bundle stops at that claim. A bundle that never copies a fixture's NBT is not expected to change.
- **A bundle the command inbox runs can now have an operator.** When it begins, or after any of its steps starts a session (such as `session start`), while a session is active and nobody is bound, the inbox operator is bound as the session's operator (`OPERATOR action=bound by=inbox`). Up to 1.11.0 such a run had no operator. **What an existing bundle may see:** a step that needs an operator, such as `${operator.name}`, now runs instead of failing with `devtool.placeholder.unbound`, and a bundle that relied on having no operator in an inbox run may behave differently: one written to stop at that failure now goes on past it. A run typed in chat, at the console or by join automation is unchanged, and so is a run from the server inbox, which has no operator to bind.

### Compatibility

- **An older client on a 1.12.0 server** keeps working, and every server-side part works with it: the random-tick warning, the hold, the dimension move, riding, the damage, removal, join and spawn fields, the fixture change, the inbox operator and the server inbox. `client camera`, `client hud` and a hover with `probe=true` are refused at once with `devtool.client.noClient`, the message naming its version and 1.12.0. Its `HOVER` records have no `watched`.
- No existing field, key, record type, category or reason was removed or renamed. The command inbox's `INBOX` records gained `inbox=player`.

## 1.11.0

The theme is screens and clients: a test can hover over a screen, type into it and open a mod's config screen, a click in a screen reaches the mods that listen for a person's click, and a bundle can drive a second player's client. A bundle can also wait for a record, a log line or the server's own view instead of a guessed delay, and it stops when its operator dies. The items came from other projects' test sessions with the toolkit.

### Added

- **Hover.** `devtool client hover <x> <y> [ticks=<1-200>] [expect=<screen class>] [item=<item id>|item=none] [screenshot=<label>] [park=true]` holds the game's pointer over a point of the open screen for a time, so the screen and other mods draw what they draw under a held mouse, such as a tooltip in another mod's screen. The real cursor does not move. The new `HOVER` record keeps four outcomes apart: whether the pointer was placed, whether a tooltip was seen (`tooltip=drawn` with its item and lines, or `notObserved`), the picture, and whether the pointer went back. With `item=`, a waiting hover fails `devtool.client.noTooltip` or `devtool.client.wrongItem`. Seen on Cleanroom over a vanilla inventory slot, HEI's ingredient list and Inventory Button Bar's button.
- **Parking the pointer.** `devtool client pointer park|release` keeps the game's pointer in a free corner of the screen, so a picture shows no tooltip and no highlighted slot, and gives it back. Each writes the new `POINTER` record.
- **Typing.** `devtool client type <text>` and `devtool client type key=<backspace|delete|enter|escape|tab|left|right|up|down|home|end> [times=<1-100>]` type into the open screen as a person's keys, through the keyboard queue, one character a tick, so a mod's own field gets the text: HEI's search filtered its list (on Cleanroom). Each character goes in with the key a US keyboard layout types it with, so a typed letter that is also a key binding acts as a person's key would. Shift is not held, and Ctrl combinations are not offered. `route=direct` hands the keys to the screen's own key handling only. The new `TYPE` record has the focused vanilla text field's text afterwards (`fieldText`).
- **A mod's config screen.** `devtool client config <modid>` opens the screen the mod's Config button in the Mods list opens, and writes the new `CONFIG_SCREEN` record; a mod that is not loaded is refused `noMod`, one without a config screen `noConfigScreen`.
- **More client request channel steps at a menu:** `hover`, `pointer`, `click`, `type` and `config`, so a mod's config screen can be opened, clicked, typed into and saved from the title screen, with nobody at the keyboard.
- **Another player's client.** `devtool client for <player> <step>` sends one client step to a named online player's client instead of your own. Its refusals and waits name that player, a player who is not online is refused `devtool.client.noPlayer`, and the server's `CLIENT_ACTION` records add `forwardedBy`. The console may send it.
- **A ready signal for a client.** The server writes the new `CLIENT_HELLO` record when a player's toolkit client says hello, and `devtool await client <player> [timeoutTicks]` pauses a bundle until that player is online with a toolkit client; a timeout names the player.
- **The operator's death on record.** The new `OPERATOR_DEATH` record names the operator of a running bundle (or the session's operator) who died, the damage type, its sources, the death message, and the running bundle and step, whatever logging is on.
- **Waiting for a record or a log line.** In a bundle, `devtool await record <TYPE> [<field>=<value> ...] [timeoutTicks]` waits until the server writes a toolkit record with those field values, and `devtool await log server|client <text> [timeoutTicks]` until a line containing the text is logged on the server or by your own client (a 1.11.0 client; an older one is refused `devtool.await.noClientReport`). A timeout fails with `devtool.wait.timeout` and names what was waited for.
- **`wait=server`** on `look`, `face` and `select` waits until the server sees the new rotation or held slot, and fails `devtool.client.serverMismatch`, with both sides' values, when it does not in time.
- **`wait=` on `respawn` and `close`**, so in a bundle that sets `"operatorMayDie": true`, `kill @s` and then `client respawn wait=done` brings the operator back before the next step. Without `operatorMayDie` the bundle stops at the kill.
- **Five worked examples** in `AGENTS.md`: a hover in a chest and in HEI's list, a config screen with a click and typing, a turn after a teleport, waits for a record and a log line, and two clients in a race with a passing trace beside an inconclusive one.
- **`stopKey` in the inbox `run` answer**: `devtool.bundle.operatorDied` when the operator died and the bundle stopped.
- **Six new record types**, `HOVER`, `POINTER`, `TYPE`, `CONFIG_SCREEN`, `OPERATOR_DEATH` and `CLIENT_HELLO`, for 65 in total.

### Changed

- **Screen clicks go through the input queue by default.** `devtool client click slot|button|at` now holds the game's pointer at the click point and puts a real button press and release into the mouse queue, so mods that act on Forge's screen mouse events receive the click as from a person: Inventory Button Bar's button opened Intrinsic Backpack's screen through the queue and not through the direct call (on Cleanroom). `route=direct` keeps the 1.10.0 call into the screen's own click handling. A direct click now records `route=direct` where 1.10.0 wrote `route=screen` (a 1.10.0 client still writes `route=screen`), so a reader that matched `route=screen` on clicks must also accept `direct`. An explicit `route=` on a click needs a 1.11.0 client: an older one is refused at once with `devtool.client.noClient`, while a click without `route=` still runs on it as in 1.10.0. Where the queue cannot be used, the click goes the direct way and its record says `fallback`.
- **A queued click lands a tick or two later.** Its press goes in at the next tick start and its release a tick after, so a server read right after a click without a wait (`inspect`, `assert`) can see the state from before it: give the click `wait=done`. A `screen` or `tooltip container` asked right after it now waits for it on the client and is taken after it, in order, so it reads the screen the click left on the client (a screen the server opens in answer, such as a backpack's, can come a few ticks later); so do a click, scroll, hover, pointer, type or config step. Once 16 steps wait, the next is refused `busy`.
- **A bundle stops when its operator dies**, whatever `stopOnFailure` says: the run fails with `devtool.bundle.operatorDied`, `BUNDLE_END` says `stoppedEarly=true reason=operatorDied`, and a bundle started while its operator is dead fails at its start. Up to 1.10.0 a bundle went on. A bundle that kills or may kill its operator on purpose sets `"operatorMayDie": true` and runs on.
- **`look` and `face` wait for a pending teleport.** After a `tp`, a turn is held on the server until the client has confirmed the teleport, at most 40 ticks (then `devtool.client.teleportPending`), so the position the server sends again cannot undo it; the record says `heldForTeleport`. Later client steps of the same player, from a bundle, a typed command or a single inbox request, wait behind the held turn and are sent after it in order, at most 16 in one tick. Put the turn right after the `tp`.
- **The client request channel works on a paused single-player screen.** While a single-player world is paused by an open screen (Forge's config screen, the pause menu), the channel now takes `screen`, `hover`, `pointer`, `type`, `click` and `screenshot` on that screen, with `paused=true` in their answers and `MENU_STEP` records. In 1.10.0 its `screen` and `screenshot` were answered `inWorld` there, with `paused=true screen=<class>` in `detail`; now they run. A bundle and the command inbox still wait while single player is paused, so a config screen opened in a single-player world is worked on through the channel. Every other channel request is still answered `inWorld` in a world, and without a pause or on a dedicated server so are these. A `click` on the pause menu's Save and Quit or Disconnect runs the game's own leave, not the toolkit's; leave a world with the channel's `quit` or `client quit`.
- **The client request channel's `quit` works in a world.** It leaves the world as `client quit` does, answers `done` with `leftWorld` and `saved`, then closes the game; in 1.10.0 it was answered `inWorld`. While a world is still being joined it is answered `busy`, and at a menu its answer adds `leftWorld=false`.
- **A second `respawn` or `close` for the same player** while one still waits for its answer is refused `devtool.client.busy` by the server, since the two answers could not be told apart.
- **A reconnect's late inbox failure line is now said.** A `client reconnect` sent by a single inbox request that its client reports refused or failed shows the red failure line, as the other client steps do. In 1.10.0 that report was never matched to its request, so no line showed.
- **A forwarded target leaving ends a wait `targetLost`.** A wait on a step sent with `client for`, or on a picture asked of another player named on `devtool screenshot` (which 1.10.0 ended `senderLost`), ends `AWAIT outcome=cancelled reason=targetLost` when that player leaves. Your own client leaving still ends `senderLost`.
- **A client wait's failure names the player.** The `detail` of a client or picture wait's timeout or cancel adds the player waited on after the key (`devtool.wait.timeout: player=Player2`), in the `ERROR` record and the inbox answer, and every client wait's `AWAIT` record has `player`.

### Compatibility

- **A 1.10.0 client on a 1.11.0 server** keeps working, and the server's own new parts work with it: the operator's death record and stop, `wait=server`, the hold for a pending teleport, `await record`, `await log server`, `await client`, `CLIENT_HELLO`, and `client for` with the steps that client knows. `hover`, `pointer`, `type`, `config` and a click with `route=` are refused at once with `devtool.client.noClient`, the message naming its version and 1.11.0, and `await log client` with `devtool.await.noClientReport`. Its clicks run as in 1.10.0 and say `route=screen`.
- **A 1.11.0 client on a 1.10.0 server** stays connected. Its reports leave out the 1.11.0 fields a 1.10.0 server does not read (such as a click's `fallback`), and its own `side=CLIENT` records keep them all. It reports a watched log line only to a 1.11.0 server, which is the only one that asks. The client chooses a click's route, so a screen click a 1.10.0 server sends goes through the mouse queue there too, and says `route=queue` or `route=direct`.

## 1.10.0

The theme is results you can trust: a check that matches nothing now fails, a bundle can wait for the client's answer and name the entity a click should hit, and it can read and check one NBT value. It also fixes the Baubles commands on Bubbles, adds an option and a key to hide the chat history, and keeps routine inbox replies out of the chat. The items came from other projects' test sessions with the toolkit and from the developer.

### Fixed

- **The Baubles commands work with Bubbles.** `devtool baubles set`, `baubles clear` and the bauble part of `inspect inventory` failed with Bubbles 2.4.10, a reimplementation of Baubles. The toolkit now calls only the Baubles methods the installed provider has, calls the item's equip and unequip code exactly once per change, and names slot types (`slotType=ring`) on both providers. A provider it cannot drive fails the command with `devtool.baubles.unsupported`.

### Added

- **Waiting for the client.** In a bundle, the player actions (`select`, `use`, `attack`, `hold`, `drop`, `inventory`, `tooltip`), `client key ... press|hold`, `look`, `face`, `view` and the screen steps (`screen`, `click`, `scroll`, `tooltip container`) take `wait=started|done` and `waitTicks=<1-1200>`; `reconnect`, `respawn`, `close`, `quit` and `focus` do not. The bundle pauses until the client answers, and a refused or failed step fails with `devtool.client.actionFailed` and the client's reason; a hold cut short fails with `devtool.client.releasedEarly`; no answer in time fails with `devtool.wait.timeout`. `devtool client await <use|attack|binding>` waits for a running hold. The wait writes `AWAIT condition=client`. A waited step means the client has finished it, not that the server already sees its effect: after `client select 1 wait=done` the new held slot reaches the server a few ticks later, so give a server read right after it a few ticks of `delayTicks`.
- **The expected target.** `client attack`, `use`, `hold` and `face` take `expect=<selector|uuid>`. A click on another entity fails with `devtool.client.wrongTarget`, on a dying one with `devtool.client.targetDead`; none or several matches are refused at once (`devtool.client.noTarget`, `devtool.client.ambiguousTarget`). Entity targets in the client records add `alive` and `health`.
- **`devtool assert entity <selector|uuid> health <n>`** checks any living entity's health at two decimals.
- **Picture reports.** A 1.10.0 client reports every picture asked with `devtool screenshot`, and the server writes `SCREENSHOT side=SERVER action=saved` or `action=failed` for each. A picture taken through a client step's `screenshot=` is not reported. `devtool await screenshot <label> [timeoutTicks]` pauses a bundle until the picture is saved, or fails with `devtool.screenshot.failed`. An older client is refused at once with `devtool.screenshot.noReport`.
- **Hiding the chat history.** The client option `client.hideChatHistory` and the key binding "Toggle chat history" (unbound by default) hide the chat lines in play and in the chat screen while the typed line still shows. The option is read at game start, and the key changes it until the game closes. The lines still reach `latest.log`, and showing the history again shows the lines that arrived while it was hidden. Each change writes `CLIENT_OPTION`. While hidden, a toolkit failure line also shows in the prompt panel.
- **A late failure line.** A client step a single inbox request sent, which its client reports refused or failed after the request was answered, shows one red chat line when the report arrives.
- **One NBT value by path.** `devtool nbt entity|block|held ... path=<path>` writes one value as the new `NBT_VALUE` record, with paths such as `tag.ench[0].lvl` or `ForgeCaps."modid:cap".value`; for the held item the path reads the whole saved stack. `devtool assert nbt entity|block|held ... <path> <value>` compares it: as numbers at two decimals when both are numbers, otherwise as exact text.
- **A radius filter that follows.** `devtool log <category> on radius <n> follow` centres the filter on the player who turned it on, wherever they are at each event. While that player is offline nothing is recorded, and the new `LOGGING filter=paused reason=playerGone` record says so.
- **Why a connect or an open failed.** A client request channel `connect` or `open` that ends on the Disconnected screen (`connectFailed`, `loadFailed`) records the screen's `disconnectTitle` and `disconnectMessage` and `waitedMs`.
- **Which client answered.** The server's `CLIENT_ACTION action=requested` and `action=reported` records carry `playerUuid` and `connection`, so two clients, or one client before and after a rejoin, are told apart.
- **Tolerance records say where a tolerance came from.** `TOLERATED` carries `source=builtIn` or `source=declared`; `BUNDLE_END`, the result file and the inbox answer add `toleratedBuiltIn` and `toleratedDeclared` beside `tolerated`.
- **Three new record types**, `CLIENT_OPTION`, `NBT_VALUE` and `LOGGING`, for 59 in total.

### Changed

- **Only five commands pass on "nothing matched" without a declaration.** In 1.9.0 a failure that only said no entity or player was found, or nothing was there to clear, was tolerated for every command. Now such a failure is tolerated only for `kill`, `clear`, `effect <target> clear`, `scoreboard players reset` and `scoreboard players tag <target> remove`. `testfor`, `execute`, `tp`, `teleport`, `give` and every other command now fail on it unless the step declares the key in `toleratedFailures`.
- **Raw `nbt` and `log ... radius <n>` refuse extra words.** 1.9.0 ignored words after the target or the radius, so a mistyped `path=` or `follow` gave an answer nobody asked for. Both are now refused, inbox requests included.
- **`face` records name the target after the turn**, as the client sees it then.
- **Quiet single inbox requests.** A successful inbox request other than `run` no longer sends a chat reply; its answer file and the log carry the result. `devtool checkpoint ack` sends no reply when every checkpoint it answers came from a quiet run. Failures still show one red line.
- **A logout forgets unanswered lifecycle steps.** A respawn, close or quit that a player's client had not answered when the player logged out is forgotten, so an answer after a rejoin is dropped rather than taken. A reconnect's own request is still kept across the logout it causes.
- **An equal bauble is not equipped again.** Setting a bauble slot to a stack equal to the one already there no longer calls the item's unequip and equip code, with official Baubles and with Bubbles.
- **`effect <target> clear` passes when there is nothing to clear.** Its `commands.effect.failure.notActive` and `notActive.all` failures are now tolerated without a declaration, as the other removal commands' are.
- **A wait can fail with a key.** `AWAIT` gains `outcome=failed` with `key`: a client step's wait adds `detail`, and a picture's wait adds `label`, `requestTick` and `saved`.
- **The `devtool.client.noTarget` message** now reads "No step: ... has no single loaded target for face or expect", since `expect=` uses it too. The key is unchanged.

### Compatibility

- **A 1.9.0 client on a 1.10.0 server** works as before, and `wait=`, `client await` and `expect=` on `attack`, `use` and `hold` work with it. Its records carry no `alive` or `health`; `face ... expect=` is refused at once with `devtool.client.expectNeedsNewClient`, and `await screenshot` with `devtool.screenshot.noReport`.
- **A 1.10.0 client on a 1.9.0 server** stays connected, and its steps and screenshots work there; the server's records carry none of the new fields.
- **Baubles and Bubbles.** The bauble commands were checked with official Baubles 1.5.2 and with Bubbles 2.4.10, on Cleanroom.
- **Beside chat mods** (seen on Cleanroom): with Gnetum 1.4.3 and Universal Tweaks 1.21.0 installed, the hidden chat history shows no line in play and only the typed line in the open chat screen. With Gnetum, a screenshot's `hide=chat` still leaves the chat in the picture, as in 1.9.0; the hidden history does not.

## 1.9.0

The theme is fewer steps for the person at the keyboard: keys by name, turning the view, clicks that other mods hear, and work inside open screens and menus, so more of a test runs while the person only launches the game. It also fixes a reconnect that could freeze single player, keeps bundle output out of the chat, and shows the toolkit's prompts where the chat cannot cover them. The items came from other projects' test sessions with the toolkit and from the developer.

### Fixed

- **The logout reconnect no longer freezes single player.** In 1.8.0, `devtool client reconnect [awaySeconds] logout` could let the integrated server stop on its own while the client waited for it forever. The client now pauses the game first, with its own "Leaving..." screen, waits until the integrated server proves the pause, and then leaves in one tick as Save and Quit does: the player is logged out once and the reconnect comes back as before. The records add `leave=paused` and `leaveWaitMs`. When the pause is not proven within 10 seconds, the player stays in the world and the reconnect ends `failed reason=leaveTimeout`; another screen over the pause screen, or a leave by the player, ends it `failed reason=leaveInterrupted` before anything is sent. Without `logout`, and on a dedicated server, the reconnect is as before.

### Added

- **Keys by name.** `devtool client key <binding> press|hold <1-1200>|release` acts on one key binding of your own client, named as in `options.txt` without `key_`: `key.forward`, `key.jump`, `key.sneak`, or a mod's own. A bundle can now walk, jump, sneak off a mount or press a mod's key. The record names the binding, its key, modifier and context, the route, and the client tick the key went down and up (`pressedTick`, `releasedTick`). Refused `unknownKey`, `ambiguousKey` or `unbound`; a press the game counted on another binding fails `notCounted` and names it in `countedOn`.

- **Key routes.** By default a key is set through its binding (`route=binding`). `raw=true` also holds it in the keyboard library's own key state, for code that reads the keyboard directly. `route=queue` puts a real key event into the game's input queue, so the game runs its whole key path and posts Forge's `KeyInputEvent` itself, which a mod that listens only to that event needs: Hwyla's configuration key opens its screen through `route=queue` and not through the default route. Where the running game's input library offers no such state or queue, the step is refused `routeUnavailable`.

- **`devtool client keys [prefix]`** lists the key bindings, one `KEY_BINDING` record each, with `duplicate=true` for a name two bindings share. It changes nothing.

- **Several holds at once.** Holds are kept per key. `keepHold=true` on `use`, `attack`, `hold`, `key ... press` and `key ... hold` leaves the running holds, and a running turn, going: walk and sneak together, or keep a shield raised and attack. Any other step still ends them first (`released=nextAction`), and `key <binding> release` ends only that binding's hold. A press of the attack, use or pick-block binding while an item is in use says whether the game took it (`taken=true` or `false`).

- **Click routes.** `client use` and `client attack` take `route=binding|event|queue`. `binding`, the default, is the 1.8.0 click. `event` also posts Forge's `InputEvent.MouseInputEvent` right after the press; `queue` puts a real mouse-button press and release into the game's input queue, so the game's whole click path runs, Forge's `MouseEvent` included. Spartan Shields' shield bash answered `route=event` (shield raised with `client hold use 40`, then `client attack route=event keepHold=true`) and not the default click. RLCombat's own attack handling (its off-hand attack, a swing through a cobweb) answered only `route=queue` (tested on Cleanroom; see Known Issues); RLCombat ignores clicks while an item is in use, so a queued click during a held use does nothing there.

- **Turning, facing and the camera.** `client look <yaw> <pitch> [over=<ticks>]` turns your view as the mouse does, at once or evenly over up to 200 ticks. `client face <selector|uuid>` turns it to an entity's eyes, `client face block <x> <y> <z> [face]` to a block's centre or one of its faces; a target that is not loaded is refused with `devtool.client.noTarget`. The rotation reaches the server as your own. `client view first|back|front` sets the camera as F5 does. An `attack` after `face` hits only within the game's own reach (3 blocks in survival), so put the target close.

- **Focus, emulated.** `client focus lost|gained` does what the game does when its window loses or regains focus, without touching the window: keys are let go, holds and turns end `released=focusLost`, and the pause menu opens when the game pauses on lost focus. The records say `emulated=true windowChanged=false`.

- **Screens.** `client screen` writes the open screen's class, size and scale, its buttons and, for a container, its slots (`SCREEN_INFO`, `SCREEN_BUTTON`, `SCREEN_SLOT`). `client click slot <n> [left|right|shift|key=<1-9>]`, `client click button <id>` or `button label=<text>`, `client click at <x> <y> [left|right]` and `client scroll <amount>` act on the open screen through its own handling, as a person's click does; `expect=<screen class>` refuses a click on the wrong screen (`screenChanged`). Inventory Tweaks' sort button, named by its label, sorted a chest. Controls a screen keeps outside its button list (Hwyla's configuration screen, for one) are not listed. Dragging across slots is not offered.

- **A container slot's tooltip as drawn.** `client tooltip container <slot> [advanced] [shift] [ctrl] [alt]` draws the tooltip of a slot in the open container through the screen's own drawing and writes its lines, including a line the screen adds only while drawing, such as the creative search tab's category. `screenshot=<label>` takes a picture with it.

- **More client request channel steps.**
  - `close <screen class>`, in a world, only while single player is paused: Esc on the open screen, so a book or a mod's screen that pauses the game no longer leaves the inbox waiting for a person. A screen that asks a person to decide is refused `confirmScreen`.
  - `open <folder> onQuestion=report|confirm|cancel`: when a world asks a question as it opens (an old save, blocks or items of a mod no longer installed), `report`, the default, ends the step at once with `failed reason=question`, the kind and the text, instead of after the 60-second deadline; the screen stays for a person. `confirm` and `cancel` answer it as its buttons do. `confirm` on missing blocks makes Forge back the save up, then open it with each missing block kept as an invisible stand-in that acts as air; use it on copies of test saves.
  - `screen` and `screenshot <label> [hide=...]` at a menu: list the menu's buttons, or picture the title screen, another menu, or the screen of a lost connection.
  - `mods <modId> [screenshot=<label>]` at the title screen: opens the Mods list (Forge's, or Cleanroom's own), selects the mod, waits until its name, version and logo are drawn, takes the picture, and goes back.

- **`hide=toasts`, and lists.** A screenshot (the command, a player action's `screenshotHide`, a channel request) can leave the toasts out, and `hide` takes a comma list such as `hide=chat,toasts`. The toasts come back in order right after the picture.

- **`client.dismissTutorial`** (off by default) sets the tutorial to done at game start, so its hints never cover a test or a picture.

- **The prompt panel.** For a client with toolkit 1.9.0, `checkpoint arm` and `checkpoint cue` show in the toolkit's own panel on the right of the screen, with the acknowledgement command for an arm: below the toasts and the effect icons, above the subtitles, clear of a scoreboard sidebar and of the chat. It goes at the acknowledgement, at the timeout, or when the player leaves; F1 and `hide=hud` leave it out. `CHECKPOINT` records the `form`.

- **Quiet bundles.** While a quiet run's command executes, vanilla command feedback and the toolkit's own replies reach nobody's chat; the server log keeps the vanilla line, and a failed command still shows one line naming the bundle, the command and the key. `devtool run <name> quiet=true|false`, the new alias `devtool bundle run <name>`, or `"quiet"` in the bundle file decide it, and a nested run follows its parent. Chat a command sends by itself, such as `list`, `say` or `tellraw`, is not stopped. `BUNDLE_START` and `BUNDLE_END` carry `quiet`, and `BUNDLE_END` counts the kept-back lines in `chatSuppressed`.

- **`devtool fixture clear <handle|all> strict`** fails with `devtool.fixture.notLoaded` when a fixture is not loaded, so `stopOnFailure` stops the bundle; the handle is kept. Without `strict`, as before.

- **`viewDistance`** on the record of an `await chunks` timeout.

- **Four new record types**, `KEY_BINDING`, `SCREEN_INFO`, `SCREEN_BUTTON` and `SCREEN_SLOT`, for 56 in total. `MENU_STEP` gains `action=question` and `action=answered`.

### Changed

- **Bundles the inbox starts are quiet by default.** Their command output no longer reaches the chat. Write `run <bundle> quiet=false` in the inbox request, or `"quiet": false` in the bundle, for the 1.8.0 behaviour. A bundle typed in chat, at the console, by a command block or by join automation shows its chat as before.

- **Checkpoint prompts default to the panel** for a client with toolkit 1.9.0. In 1.8.0 an `arm` showed as a title and a `cue` in the action bar; `cue <label> chat|actionbar|title` still picks a form.

- **An unbound placeholder says what to run first**: `devtool session start <name>`, `devtool session operator <player>` or `devtool fixture claim <handle> ...`. The hint is also in the failure's `ERROR` `detail` and in the `detail` of the inbox answer, so an agent that reads only files sees it. The key stays `devtool.placeholder.unbound`. A fixture command without a session names `devtool session start <name>`.

- **A client too old for a step is told which versions.** The refusal keeps its key (`devtool.client.noClient`, `devtool.screenshot.noClient`) and now names the client's version and the one needed, such as `Developer (client toolkit 1.8.0, this step needs 1.9.0)`, in the server's `ERROR` record and the client's chat. The inbox answer's `detail` is the key.

- **Documentation** adds: `hide=hud` also hides the first-person hand; a server teleport can read the player as not on ground for up to 20 ticks; forcing an attribute with a held item; when to write the first client channel request after a launch; and `toleratedFailures` for vanilla commands expected to fail. The descriptions a new `devtool.cfg` gives for `client.allowActions` and `client.requestChannel` now name the 1.9.0 steps; keys and defaults are unchanged.

### Compatibility

- **A client older than 1.9.0** on a 1.9.0 server is refused every new step at once, with nothing sent; the 1.7.0 and 1.8.0 player actions work for it as before. Its cues show in the action bar, where chat lines can cover them.

- **Beside other mods** (seen on Cleanroom): clicks inside a chest gave the same results with Inventory Tweaks, Mouse Tweaks and Scaling GUIs installed, and the key steps and the prompt panel the same with ModifierKeyFix and Gnetum installed. The toolkit adds no integration with any of these mods and changes none of their settings.

- **Input on both runtimes.** The raw key state and the input queue (keys, clicks, scroll) work on the Forge development client and on Cleanroom.
  - Note added with 1.13.0: the Cleanroom here was 0.7.14. On Cleanroom 0.7.16 and later, queued keys were refused `routeUnavailable` from 1.9.0 to 1.12.0; 1.13.0 fixes that (see its Fixed).

### Known Issues

- **RLCombat 2.2.6 in a Forge development client** crashed the game at world start in RLCombat's own code (a `ClassCastException` in its client tick), before any toolkit input step ran. The same RLCombat runs on Cleanroom, where `route=queue` reached it. The cause was not confirmed.

- **With Gnetum installed**, chat cannot be hidden from screenshots (`hide=chat` still leaves it in the picture), as in 1.8.0; hiding the whole HUD (`hide=hud`) still works.

## 1.8.0

Small additions that save a person a step during a test: the screenshot without chat, the light level without F3, the reason a request waits, and checks a bundle could not make before. They came from another project's test sessions with the toolkit.

### Added

- **A screenshot without chat or the HUD.** `devtool screenshot <label> [delayTicks] [player] hide=chat|hud` leaves the chat lines, or the whole HUD as F1 does, out of that one picture; the player's own chat and F1 settings are unchanged after it. A player action takes the same choice as `screenshotHide=chat|hud`. With `hide`, the client prints no "Saved screenshot" chat line.

- **Light in the block inspection.** `BLOCK_INSPECT` carries `blockLight` and `skyLight`.

- **A health assert.** `devtool assert player <name> health <n>` compares the player's current health at two decimals.

- **A note while single player is paused.** While a screen such as a book pauses a single-player game, the client keeps `config/devtool/inbox/paused.json`, naming the open screen, and removes it when the game runs again. A title-screen request refused `inWorld` says `paused=` and the screen.

- **Waiting for decorated chunks.** `devtool await chunks ... populated` waits until the chunks are loaded and decorated (trees, ores, lakes), one chunk further toward -X and -Z, because decorating a chunk writes into its neighbours. A plain wait ends once the chunks are loaded.

- **`devtool inspect chunk [<x> <z>]`** says whether a chunk is loaded and, when it is, whether it is decorated (`CHUNK_INSPECT`).

- **`devtool find block <block> [<property=value,...>] <x1> <y1> <z1> <x2> <y2> <z2> [limit <n>]`** lists where a block is in a box, in loaded chunks only, without loading any (`BLOCK_FOUND`, then a `BLOCK_SEARCH` summary that counts the chunks it skipped). The inbox takes it as `find block ...`.

- **Item pickups in the log.** The `item_pickup` logging category writes `ITEM_PICKUP` with the item and the count that entered the inventory.

- **A cleared fixture can still be named.** After `devtool fixture clear`, `${fixture.<handle>.uuid}` still gives the cleared entity's UUID for the rest of the session, so a bundle can assert it is gone.

- **The operator's UUID on inbox records.** Every `INBOX` record and `status.json` carry `operatorUuid`; after a reconnect they show the name the player came back with.

- **Four new record types**, `CHUNK_INSPECT`, `BLOCK_FOUND`, `BLOCK_SEARCH` and `ITEM_PICKUP`, for 52 in total.

### Compatibility

- **A client with an older toolkit** is refused a screenshot or a player action with `hide` at once (`devtool.screenshot.noClient`, `devtool.client.noClient`); nothing is sent to it. Without `hide`, everything works as in 1.7.0.

### Known Issues

- **With Gnetum installed**, `hide=chat` leaves the chat in the picture, though the record says `hide=chat`. Use `hide=hud` there.

## 1.7.0

The theme is a test your assistant can run with small player input: a click, a held button, a dropped item, the inventory or a tooltip, without a person doing them. Tests that need aiming, walking or work in other screens still need a person. The items came from other projects' test sessions with the toolkit and from the developer.

### Added

- **Player actions.** `devtool client select <0-8>`, `use` (one right click), `attack` (one left click), `hold use|attack <1-1200>` (a button kept down for that many ticks, such as drawing a bow), `drop [all]` and `inventory` (open the player's own inventory as its key does). Each acts on the client of whoever asked, from chat, a bundle or the inbox (`client ...`), through the game's key bindings, so the game handles it as a player's input; the toolkit never aims or moves the player. They need the toolkit 1.7.0 on the client and `client.allowActions`. Every record says what was targeted, what was held and whether the window had focus. A hold is always released, and says why: its time ran out, the player left or died, a screen opened, the window lost focus, or the next action came.

- **Waits and screenshots with an action.** `delay=<ticks>` before any player action, and `screenshot=<label>` (with `screenshotDelay=<ticks>`) for a picture after it.

- **An item's tooltip.** `devtool client tooltip <0-40> [advanced] [shift] [ctrl] [alt]` shows the player's inventory with that slot's tooltip for a time (`showTicks`), then writes every line, including those other mods add, as text: up to 200 in the client's record, the first 20 in the server's. Nothing in that view can be moved. Shift, Ctrl and Alt are held only while the lines are read; where the game's input does not allow it (Cleanroom), the step is refused `modifierUnavailable`.

- **A reconnect that logs out.** `devtool client reconnect [awaySeconds] logout` leaves single player as Save and Quit does, so the server logs the player out; without the word a single-player reconnect still does not. When the client is back, the server writes one `CLIENT_ACTION action=returned` with the player, the request id, the time away and the connection.

- **Operator rights at a local join on a development server.** With `inbox.localJoinOperator` (off by default), a dedicated server gives a player who passes the local-join proof operator rights for the session, so the inbox opens at the first join, and takes them back at the leave, at an orderly stop, or at the next start after a crash. A player already in `ops.json` is left as is. Each step writes an `OP` record.

- **`SAVE` names the player file** (`playerFile`, its size and time after the flush), and says when the single-player host's data lives in `level.dat`.

- **A warning when a single-player join name differs from the world owner's only in case** (`WARNING reason=hostNameCase`), since the game then reads the host's data from `playerdata` instead of `level.dat`.

- **A refusal that names the accepted form.** An inbox line starting with `devtool` is refused with a `detail` giving the line without it, such as `use:client respawn`.

- **Two new record types**, `WARNING` and `OP`, for 48 in total.

### Fixed

- **A hold or a tooltip view ended by the player's death now reports `died`.** The death screen opens before the client's health reaches 0, so the end read as a screen opening.

### Compatibility

- **A client with an older toolkit** on a 1.7.0 server is refused every player action, and a reconnect with `logout`, at once with `devtool.client.noClient`; nothing is sent to it.

## 1.6.0

Small fixes and polish after 1.5.0. The first item came from another project's test sessions with the toolkit; the rest from the developer's own review of the 1.5.0 release.

### Fixed

- **The inbox opens at your own join whatever the case of the launch name.** 1.5.0 compared the player's name with the world's owner with case, so a development launch as `mahghuuuls` joining with the account name `Mahghuuuls` never got the inbox, and nothing in the log said why. The host is now recognised ignoring case, as vanilla decides who has cheats, both at the join and when the world stops for a toolkit reconnect. A player on the in-process connection who still is not taken for the host gets `INBOX action=refused reason=localJoinNotHost` with `owner`, instead of silence.

### Added

- **A bundle result file says which run it is.** `channel` and `caller`, `requestId` for a run an inbox request started (or a bundle nested in one), `startedAtMillis` and `world`. `BUNDLE_START` carries `requestId` too, and the inbox answer of a `run` names the file as `resultFile`. Every earlier field is unchanged.

- **Tips for test mobs in `AGENTS.md` and `docs/`**: keeping a summoned undead mob from burning (an unbreakable helmet, Fire Resistance, night), keeping the test player alive (Resistance), and clearing a fresh world, including the slimes a flat world spawns.

### Changed

- **The documentation coverage test also checks every refusal and failure reason** the source writes, so a new reason cannot ship undocumented. It found one older reason, `noHandler`, that the manual did not name; it is documented now.

## 1.5.0

The theme is a test that starts at the title screen and ends with the game closed, while the person at the keyboard only launches the game. The items came from the developer's own test sessions with an AI assistant.

### Added

- **`devtool client quit`** closes the game of whoever ran it, from chat, a bundle or the inbox, after the run or request that asked has its answer. In single player the world is saved first; on a server the player leaves as from the pause menu. It needs the toolkit 1.5.0 on the client and `client.allowActions`, as the other client actions do. The server refuses at once, with a key a bundle can tolerate, a client without the toolkit 1.5.0 (`devtool.client.noClient`), one that does not allow it (`devtool.client.notAllowed`) and one still busy with another client action (`devtool.client.busy`).

- **A client request channel.** At the title screen no server runs, so nothing can reach the game through the inbox. With `client.requestChannel` true in the client's own configuration, the client reads small request files from `config/devtool/client-inbox/` and takes one of four menu steps: `create <name> [option=value ...]` makes a single-player world with the settings of the Create New World screen (seed, type `default`, `flat`, `largeBiomes` or `amplified`, a flat layer string, structures, cheats, game mode, bonus chest; creative with cheats on by default) and opens it; `open <save folder>` opens a save; `connect <host[:port]>` joins a server on this computer or the local network only; `quit` closes the game. A create never replaces an existing save. Every value is checked before anything happens, and a request is refused with a reason (`exists`, `notFound`, `notLocal`, `inWorld`, `busy`, `badArguments` with a detail, and others), each with its own result file. Requests left from an earlier launch are refused `placedBeforeStart`. `status.json` says when the channel listens. Off by default; with it on, it listens from game start with no click.

- **The inbox opens by itself at your own join.** With `inbox.openOnLocalJoin` true as well as `inbox.enabled`, the command inbox opens without `devtool inbox open` when you join from your own computer: as the single-player host with cheats on, or as an operator on a development server whose folder your client shares and which you join through `localhost`. The server proves the second case with a secret file, `config/devtool/local-join.secret`, written at its start and removed at its stop, which only a client reading that folder can send back. A join from anywhere else opens nothing. Off by default.

- **One new record type**, `MENU_STEP`, for 46 in total.

### Compatibility

- **Forge's startup questions.** A yes/no question while a world starts, such as one about missing blocks or items, holds the game until someone clicks, and a menu step gets no answer meanwhile. Launch the game with the JVM argument `-Dfml.queryResult=cancel` to answer every such question with cancel at once: the world does not open, and the step fails `loadAborted`. A "missing mods" notice still waits for a click.

## 1.4.0

The theme is a test session that runs without anyone at the keyboard between its steps. Most items came from the developer's own test sessions with an AI assistant.

### Added

- **Client actions.** `devtool client reconnect [awaySeconds]`, `devtool client respawn` and `devtool client close` ask your own client to leave and come back to the same world or server, to press Respawn on the death screen, or to close the open screen. They always act on the client of whoever ran them, from chat, a bundle or the inbox, and never on another player's. Off unless the client allows it: `client.allowActions` in the client's own configuration, false by default. The server refuses at once, with a key a bundle can tolerate, what it already knows: `devtool.client.noClient` for a client without the toolkit 1.4.0, `devtool.client.notAllowed`, `devtool.client.notDead` and `devtool.client.busy`. The client refuses, with a reason, what only it can know, such as closing the death screen or reconnecting a world open to LAN. Every step writes `CLIENT_ACTION` records on both sides.

- **The inbox waits for a reconnect.** When the inbox operator's own `client reconnect` takes their client away, the inbox is suspended instead of closed, and resumes when that same client is back, so requests written meanwhile run after the return without anyone typing `inbox open` again. Any other way back, or the deadline `inbox.rejoinWindowSeconds` (120 seconds by default), closes it. `status.json` says when it is suspended.

- **`devtool fixture release <handle|all>`** takes a fixture's tag off and leaves the entity in the world.

- **`inspect player` names the open container**, as `openContainer`.

- **An icon** in the mod list.

- **One new record type**, `CLIENT_ACTION`, for 45 in total.

### Changed

- **Fixture ownership is the tag.** A fixture belongs to the session whose tag it carries, so a new session of the same name adopts its fixtures again after a `session stop`, and `fixture list` reports a fixture as `removing`, `untagged` or `duplicate` when that is what it is. A handle can no longer contain a dot, and a dot in a session name becomes `_` in the tag. A 1.3.0 tag with a dot in its handle or session belongs to no session in 1.4.0.

- **`fixture clear` removes without a death.** No loot, no experience, no death events. Its `FIXTURE outcome=removed` record is written a tick later, once the removal is confirmed, with `confirmedTick`.

- **`assert entity ... absent` counts a dying entity as absent**, with `dead=true` on the record.

- **Damage records come first.** A target's `ENTITY_DAMAGE` is now written before its `ENTITY_DEATH`, and before a `LOG_CONFIG` that changes the logging. In 1.3.0 a hit's record was written at the end of its tick, so the last hit of a kill appeared after the death, and a hit just before a logging change appeared after that change.

## 1.3.0

Most items in this release came from AI assistants that used 1.2.0 to test other mods, and from the developer's own test sessions. The theme is letting an assistant run a test session itself, from start to finish, while the person at the keyboard only opens the door.

### Added

- **A command inbox.** `devtool inbox open`, typed by a person once each time a world opens, lets an assistant write small request files into `config/devtool/inbox/` and read one result file per request: `run <bundle>`, `reload`, `save`, `mark`, the read-only `inspect`, `entities` and `nbt` commands, and `screenshot`. Requests run as the player who opened it, with that player's permissions. Nothing else is accepted, and no vanilla command. Off by default: the configuration key `inbox.enabled` must be true as well, and a bundle can never open it. It closes when that player leaves or the server stops, and `status.json` is present exactly while it is open. Every claim, refusal and result writes an `INBOX` record.

- **Who started a run.** `BUNDLE_START` now says who started the run and through which channel: chat, console, command block, join, inbox, or another bundle.

- **`devtool save`.** Saves player data and every loaded world, in single player and on a dedicated server, and leaves a `save-off` typed earlier in place. Writes `SAVE` with the dimensions saved. A failure fails with `devtool.save.failed`.

- **Screenshots on request.** `devtool screenshot <label> [delayTicks] [player]` asks a player's client to save a labelled screenshot after a delay, named after the label and the tick it was asked for. The client needs the toolkit installed; a player without it fails with `devtool.screenshot.noClient`, and can still join.

- **Attributes.** `devtool inspect attributes` lists a living entity's attributes with every modifier. `devtool assert attribute <target> <attribute> value <n>` checks the final value, and `... modifier <uuid|name> [amount <n>]` one modifier. A name matching several modifiers fails with `devtool.assert.ambiguous`.

- **Optional Baubles support.** With Baubles installed, `inspect inventory` includes the bauble slots with their slot type, and `devtool baubles set` and `clear` fill and empty them through Baubles' own handler, calling the bauble's equip and unequip hooks. Without Baubles, `devtool baubles` fails with `devtool.baubles.absent` and nothing else changes. Baubles is never required.

- **A session belongs to one world.** Every world start writes a `WORLD` record with the save folder and seed. Opening a different save ends the active session first, with `SESSION_STOP reason=worldChanged`.

- **Reload at every world start.** Bundles and configuration are read again whenever a world starts, writing `RELOAD trigger=serverStart`, so a file edited at the title screen is used without typing `devtool reload`. `devtool reload` now writes `RELOAD trigger=command` too.

- **Quieter, steadier test clients.** The opt-in client defaults can now also set master, weather, hostile, friendly and ambient volume, each left alone unless given a value, and `client.noPauseOnLostFocus` keeps the game running when its window loses focus. All only when `client.applyOnJoin` is on.

- **Nine new record types**, for 44 in total: `TOLERATED`, `RELOAD`, `INBOX`, `SAVE`, `WORLD`, `ATTRIBUTE`, `ATTRIBUTE_MODIFIER`, `SCREENSHOT`, `BAUBLES`.

### Changed

- **Inspection never loads a chunk.** `inspect block`, `inspect container` and `nbt block` refuse a position whose chunk is not loaded, with `devtool.inspect.notLoaded`, instead of making the game load or generate it.

- **Inspecting a container never rolls its loot.** A chest whose loot table has not rolled yet is reported as `lootRolled=false` with the table name, and stays unrolled.

- **An unknown subcommand names the closest real one** in the chat reply: `devtool logging` answers "Did you mean log?".

### Fixed

- **A tolerated failure now leaves a record.** 1.1.0 promised that a tolerated step would carry a note saying so; that note was never written. Each tolerated step now writes a `TOLERATED` record naming the key, and `BUNDLE_END` counts them as `tolerated`.

### Documentation

- `AGENTS.md` gains a worked example of a whole test run through the inbox, the full inbox reference, and every new command, record and failure key. A build check now fails if a record type or a `devtool.` failure key is missing from it.
- Every subcommand needs permission level 2, typed or inside a bundle.
- Arena commands roll and drop the loot of a loot chest they replace.
- On a dedicated server the bundle load records appear twice at start, once for the load and once for the start-up reload.

### Notes

- Bundles written for 1.2.0 work unchanged, except one that inspects a position whose chunk is not loaded: it now fails with `devtool.inspect.notLoaded` instead of loading the chunk. No command was removed.
- The client defaults and screenshots are the only parts that act on a client. Everything else still needs the toolkit on the server only.

## 1.2.0

Every item in this release came from one report written by an AI assistant that used 1.1.0 to test another mod. Ten items, ten answers.

### Added

- **A bundle can wait for something to be true.** `devtool await chunks x1 z1 x2 z2 [timeoutTicks]` parks the bundle until every chunk touching that rectangle is loaded, then continues. It never loads a chunk. A timeout fails the command with `devtool.wait.timeout`, a dimension change with `devtool.wait.cancelled`, and both honour `stopOnFailure` and `toleratedFailures`. Every wait writes an `AWAIT` record with how long it waited and, on a timeout, the first chunk that was not there.

- **A checkpoint for the person at the keyboard.** `devtool checkpoint arm <label> [timeoutTicks]` shows the label on screen and parks the bundle until they type `devtool checkpoint ack`, recording the tick asked, the tick answered and the latency. `devtool checkpoint cue <label> [chat|actionbar|title] [sound]` shows a label without pausing. Records between `armedTick` and `ackTick` are the ones that happened while the person acted.

- **An operator, and placeholders that name them.** `devtool session operator @s` binds one online player to the session with an `OPERATOR` record; disconnect and session stop unbind with a record. Bundle commands may then say `${operator.name}`, `${operator.uuid}` and `${operator.selector}`, filled in when the command runs. An unbound value fails the command with `devtool.placeholder.unbound`; a value that could break the command, with `devtool.placeholder.unsafe`.

- **Assertions.** `devtool assert entities count`, `assert entity <uuid> present|absent|dimension|within`, and `assert player <name> dimension|gamemode` write an `ASSERT` record with `predicate`, `expected`, `observed` and `outcome`. A mismatch fails the command with `devtool.assert.failed`; an absence that cannot be judged because the place is not loaded is `outcome=unloaded` with `devtool.assert.unloaded`, never a pass. A verdict says only that an observation matched or did not match a declared value. It never says the mod is right.

- **A result file per run.** `"result": true` on a bundle writes `results/<bundle>-<startTick>.json` beside the configuration: assertions, failures, markers, checkpoints and waits, copied from the log records, plus the bundle's identity, hash, session, operator and counters. Nothing is in the file that is not in the log.

- **Fixtures.** `devtool fixture claim <handle> <selector|uuid|entityId>` tags exactly one non-player entity as the session's own, `fixture list` says whether each is `loaded`, `unloaded` or `absent`, and `fixture clear <handle|all>` removes only entities that still carry the tag, logging every UUID. `${fixture.<handle>.uuid}` names a claimed entity in any later command. Ownership is the tag, never the name.

- **Scenario checkpoints across a restart.** `devtool scenario checkpoint <id> next <bundle> [clean|fatal]` stores, inside the world save, which bundle must run next, with its hash, the session, its operator and its fixtures. After the restart a `SCENARIO` record at world load reports it, running anything else is refused with `devtool.scenario.mismatch`, and running the expected bundle restores the session, the operator and the fixtures first. `complete` and `abandon` clear it. Unreadable stored data is reported as `corrupt` and refuses nothing.

- **Provenance.** Every load and reload writes a `BUNDLE_SOURCE` record per file with its SHA-256, and one per bundle with a normalized hash of what the bundle would do. `BUNDLE_START` and `BUNDLE_END` carry that hash, so a log line proves which text a run came from.

- **Trace records.** `"trace": true` on a bundle writes a `BUNDLE_STEP` before each command with the tick it became due and the tick it ran on, for when a delay is not doing what you expected.

- **Direct entity lookup.** `devtool nbt entity` accepts a UUID or an entity ID as well as a selector, finds the entity in any loaded dimension without the selector engine, and records which dimension and which lookup form. A miss lists the dimensions that were searched. A selector that matches nothing now writes an `ERROR` record with what the engine had to work with: `selectorPermission`, `dimensionCount`, `dimensionIds`, `senderDimension` and `liveEntities`.

### Changed

- **The marker chat reply names the label.** `devtool mark PRESS_H_NOW` answers `Marker written to log: PRESS_H_NOW`, so a person can tell which marker fired. The `MARK` record is unchanged.

- **An unknown `${...}` in a bundle command refuses the file at reload.** In earlier versions the text reached the game unchanged. Only the placeholder forms above are accepted; anything else inside `${` and `}` is a load error naming the file, the bundle and the placeholder. A bundle that relied on passing such text through literally must be rewritten.

- **Long checkpoint labels fit on screen.** A label over twelve characters is drawn on the subtitle line under a short heading rather than at title size.

- **Eight new record types**, for 35 in total: `BUNDLE_STEP`, `BUNDLE_SOURCE`, `AWAIT`, `CHECKPOINT`, `OPERATOR`, `ASSERT`, `FIXTURE`, `SCENARIO`. No existing record changed shape, except that `BUNDLE_START` and `BUNDLE_END` gained `hash`, and `NBT` for an entity gained `lookup` and `dimension`.

### Documentation

- `delayTicks` is now described as "wait, then run this command", with the pattern that puts the delay on the command that must follow the wait. A reader had reasonably taken it the other way round.
- Five new worked examples in `AGENTS.md`: a wait, a checkpoint, an assertion with a result file, a fixture claim and clear, and a scenario across a restart.
- The public copy states what a verdict means.

### Notes

- A report that a selector matched nothing on a dedicated server, right after `entities nearby` had listed the entity, could not be reproduced on 1.1.0 or on this build. The zero-match record now carries what the selector engine saw, so the next such report can be read from the log.
- Bundles written for 1.1.0 work unchanged unless they contain `${` text, see above. The command surface only grew; no command changed meaning.

## 1.1.0

### Added

- **A bundle command can declare failures it expects.** An idempotent reset such as `effect @s clear` fails when there is nothing to clear, and that halted the whole bundle. Declare the failure on that command and it is tolerated:

  ```json
  { "command": "effect @s clear", "toleratedFailures": ["commands.effect.failure.notActive.all"] }
  ```

  It tolerates **that key only**. A typo in the same command still fails the bundle, which turning off `stopOnFailure` would not have given you. The key is the `detail` field of the `ERROR` record, and a tolerated failure is recorded as a success carrying a note that names it, so it never reads as a command that simply worked.

- **`devtool inspect container <x> <y> <z>`** reports a container's occupied slots as one record each, with slot index, item, count, metadata and whether item NBT exists. Works with vanilla containers and modded blocks that expose Forge's item handler. Output is bounded, and truncation is reported on every record rather than silently.

### Fixed

- No more `Missing English translation for agenttesttoolkit` on startup. The mod has no translated strings, but a tool whose purpose is a clean log should not add noise about itself.

### Documentation

- **Block inspection does not report container contents, and now says so.** `inspect block` answers what a block is. For what is inside it, use `nbt block`, which has always written the full tile entity NBT including every slot. Neither command pointed at the other, and a project using the toolkit built a workaround for a problem that did not exist.

  Related: a container whose loot table has not yet rolled writes a `LootTable` reference instead of items, so `nbt block` distinguishes "loot not generated yet" from the generated contents.

- **Running a client and a dedicated server from one directory can corrupt the shared log.** The combined file can contain NUL bytes, and standard search tools then report no matches rather than saying the file is unreadable. Documented along with the practice that works: binary-tolerant reading, retaining both the current and rotated logs, and separate directories where the build allows.

### Notes

- No change to existing behaviour. Bundles written for 1.0.1 work unchanged, and a command without `toleratedFailures` behaves exactly as before.

## 1.0.1

### Fixed

- **A bundle command that leaves out its player argument now works.** `gamemode creative` inside a bundle failed in 1.0.0 with "You must specify which player you wish to perform this action on", even when a player ran the bundle. The same fault affected `clear`, `kill`, `scoreboard`, `setworldspawn`, `spawnpoint`, `tp` and `xp` whenever their player argument was omitted. Passing an explicit selector such as `@p` was the workaround and still works.

  The cause was that bundle commands were run through a stand-in sender rather than your own, so vanilla commands that check who is running them saw the wrong thing. Bundle commands now run as the caller's own sender, which is what the documentation always claimed. Reported by a project using the toolkit during its own development.

### Changed

- Failure classification reads the error the game raises rather than the message it prints. Behaviour is unchanged: a command that runs and affects nothing still counts as success, and a raised error still counts as failure. The mechanism no longer depends on rendered text.
- The repository documentation now explains where to download a release and how to check its SHA-256. A version tag on its own is not a release, and 1.0.0's jar is published retroactively for anyone who needs that version.

### Notes

- Commands the caller could not type themselves still fail exactly as they would if typed. The correction restored who a command runs as; it grants nothing. A bundle run from the server console is still refused for commands that need a player.
- No change to the bundle file format, the command surface, the record vocabulary, or configuration. Bundles written for 1.0.0 work unchanged.

## 1.0.0

First release.

### Added

- **Command bundles.** Ordered lists of commands in JSON, run with one command. Per command tick delays, stop on first failure, and nesting with cycle detection. Bundles live in the config folder rather than a world save, so they survive making a fresh test world, and they mark their own start and end in the log. A command that runs and changes nothing counts as a success, so teardown bundles stay re-runnable.
- **Test arenas.** An enclosed, lit, empty box with deterministic bounds, one per dimension, stored in the world save. Reset repairs the structure and clears the interior, and is safe to run repeatedly. Creating an arena moves your respawn point into it.
- **Event logging.** Eight categories of generic game event, all disabled by default: block placement and breaking, entity spawn, death and damage, player and entity interaction, and item use. Each can be narrowed to an arena or a radius. Every change to what is being recorded is itself written to the log, so an absent event can be told apart from a category that was never on.
- **Inspection.** Player, entity, block, inventory, nearby entity listing, and raw NBT, reported as structured records. NBT output is bounded and truncation is always reported.
- **Sessions and markers.** A session names and timestamps a run of records. A marker is a labelled bookmark placed before the action being tested.
- **Self reporting.** Environment, loaded mod list, and a capability report read from the running build rather than from documentation.
- **Join automation.** Optionally run a bundle when an operator joins. Disabled by default, and the bundle name is empty by default.
- **Client defaults.** Optionally set brightness and music volume on joining a world. Disabled by default.
- **Example bundles.** Written to the config folder on first run only, never overwritten afterwards. Includes a lit nether portal and a ready end portal, both of which are ordinary commands rather than mod features.

### Notes

- Requires Forge for Minecraft 1.12.2. Everything it records happens on the server, so that is where it installs. In singleplayer that just means installing it.
- Arena creation and reset are destructive, immediate, and cannot be undone. Use a disposable world.
- Everything that could change your world or your settings without being asked is off by default.
