A development tool for people who write Minecraft mods, and for the AI coding assistants that help them. It is not a gameplay mod: it adds no items, blocks or recipes. In the game's mod list it appears as Agent Test Toolkit.

Once it is set up (see Installation and settings), your assistant prepares a test world, makes your game press keys, click and type, and reads in the log what happened. You only launch the game. A test that needs your own judgment, or input the toolkit cannot make, such as dragging items between slots, still needs you. For those, the toolkit sets up the world, shows you what to do in a prompt panel on the right of the screen, and the log records what happened.
<br>

<span style="color:#d6a100">**AI usage disclaimer:** This mod was developed with AI-agent assistance using [this agent workflow](https://github.com/mahghuuuls/minecraft-1.12.2-mod-agent-workflow). The project owner reviewed the work during development.</span>

**Use a test world.** Arena commands replace blocks and remove entities immediately, without asking and without undo. Do not add this mod to a pack meant for play; a test copy of a pack is fine.

## What it does

You use it through commands, bundle files, request files and the log. It has no Java API, and your mod does not depend on it. It sees only what Minecraft and Forge show, so your mod still logs its own decisions.

* **Command bundles.** A bundle is a named list of commands in a JSON file in `config/devtool/bundles/`, run with `/devtool run <name>`. One bundle can build an arena (an enclosed, lit, empty space that one command resets between attempts), set game rules, give items, turn on logging and wait for the area to load. It can also hit an entity once with a set amount of damage and a named source, such as lava or a fall, and log whether the game took the hit. It stops at the first failed step, and when its player dies. Before a long test, `/devtool bundle check <name>` reads the bundle without running it and lists the steps that would fail or may fail, and the ones it does not check, such as assertions, vanilla commands and other mods' commands.
* **The log.** It can record block placing and breaking, spawns, deaths, damage, removed entities, interactions, item use and item pickups. Each category is off until you turn it on, and each can be limited to an arena or a radius. On request it also logs a player, entity, block, chunk or inventory, an entity's attributes with their lower and upper limits, or one NBT value by its path, such as a value your mod's capability saves. Each record is one line a program can read, in `latest.log` next to your mod's output.
* **Land, blocks and server speed.** In a test session (`/devtool session start <name>`), a bundle can keep an area of any dimension loaded and working with no player there, within Forge's own limits. It can remember a box of blocks and later say which blocks changed. It can count the blocks in an area by kind or by light, for example your generated ore, or lava that does not glow. It can also measure how long every server tick takes between two moments, as `/forge tps` counts it.
* **A tour that you answer.** Your assistant lists up to 64 places, each with a question such as "Is this gate too small?". Press a key to start. Walk or fly around at each place, then press the up arrow for good or the down arrow for looks wrong. The down arrow also saves a picture, and you can type a note. A panel shows the question and the keys; if your game already uses the arrows, it shows the number pad instead. After the last place you are back where you were, and your answers are in the log. Monsters can still hurt you, so use creative or peaceful.
* **A "look at this" key.** When something looks wrong while you play, press this key (F9 with the settings below). It saves a picture without the HUD and logs the exact place and the block you look at. Then ask your assistant to find it in the log.
* **Recordings.** For a limited time, your game can log each sound it is about to play, the particles it is asked to show, the camera's angles, or the frame times and how many other players were drawn. It can also log your own keys and mouse, and the target of each attack or use, for a test you play by hand. What you type in a screen is never recorded, and a chat line tells you when an input recording starts and ends.
* **Pictures and animations.** A screenshot can be taken with or without the HUD, and can show your player from any side. A row of them can become a video (MP4) or a GIF, slowed down if you want, or one image with the steps side by side, so your assistant can look at a sword swing step by step. One command can take pictures from up to 64 places in the world and bring the player back, and a picture can wait until your game has the land it should show. A test can also change your render distance; your own setting comes back afterwards. The toolkit can also log the angles of a player's head, body, arms and legs. And it can measure a screenshot: how many pixels have a given colour, or whether a part of the screen changed. So a test can check a HUD without a person looking.
* **Player input.** It can make your game pick a hotbar slot, click, hold a mouse button (to draw a bow, for example), press or hold any key binding by name (another mod's keys too, even one with no key assigned), and turn to face a block or entity. For a mod that listens to Forge's input events instead, a key or click can be sent through those events: [Spartan Shields](https://www.curseforge.com/minecraft/mc-mods/spartan-shields)' shield bash responds to a click sent this way. A test can also give the game focus while its window stays in the background, so input that needs focus, such as mining with a held attack, still works.
* **Checks.** A step sent to your game can wait until the game reports it finished, and an attack or use can name the entity it expects under the crosshair. If the step did not happen, the bundle fails. A bundle can also require a command to fail, to prove that your mod refuses it. `devtool assert` compares a value, such as an entity count, a health, a player's dimension or a saved NBT value, with the value you write; a mismatch fails the step. Instead of a guessed delay, a bundle can wait for a screen to open or for a log line, including one your own mod writes. It can also say whether a step changed the items in a player's hands, including the data mods save on them. With `"result": true`, a bundle writes one JSON file per run with its assertions and failures.
* **Open screens.** It lists a screen's buttons and slots, clicks them (a slot also by the item in it), types into a text field and opens a mod's config screen. It can hover over an item to read its tooltip, for example in [HEI](https://www.curseforge.com/minecraft/mc-mods/had-enough-items)'s list; a mod that draws its own tooltip box is not seen. Clicks go through the game's mouse input, so other mods' screens react as they do to a person. A hover, or a click on a button or a point, can hold Shift, Ctrl or Alt; a slot click can hold Shift.
* **Players and places.** A bundle can hold a player in place for up to a minute, move a player to another dimension without a portal, and put a player on a mount or take them off. It can also make your game press Respawn, leave the world and come back, or close the game.
* **Other players' games.** In a test with two games joined to one server, a step can go to the other player's game. That game needs the toolkit, with `allowActions` on in its own settings. One command can also take a picture in up to 8 players' games at once (each needs the toolkit), each from its own side, to compare what they see.
* **Request files.** With the command inbox open, your assistant starts bundles, input and read-only inspections by writing small files into `config/devtool/inbox/`, and reads the results from files next to them. The inbox takes no vanilla command, no toolkit command that changes the world and no `devtool assert`: those have to be in a bundle. It runs a command of another mod, such as the one you are writing, only when you list its name in the settings. With the client request channel, it can also work from the title screen: create a test world, open a save, join a server on your own computer or local network, and click, hover and type at the menus. It can also leave a world and keep the game open, so one launch can test several worlds.
* **Baubles.** With [Baubles](https://www.curseforge.com/minecraft/mc-mods/baubles) or [Bubbles](https://www.curseforge.com/minecraft/mc-mods/bubbles-a-baubles-fork) installed, inventory inspection includes the bauble slots, and a bundle can fill and empty them.

## Installation and settings

Install it on the server. In single player, install it like any other mod. In a development setup, add it to the game's runtime only, as your build adds other runtime mods (the README shows how), and never to what your mod ships. Everything that happens in a player's game, such as input, screenshots, the tour and the prompt panel, also needs it in that game. Use the same version as the server: an older client still works, but steps that need a newer client are refused. A client without it can still join. Commands need op rights (cheats on in single player); start with `/devtool help`.

Out of the box it only runs commands you type. For hands-off tests, your assistant needs to read and write the game folder (in a development setup, the `run` folder). After the first launch, set these values in `config/devtool/devtool.cfg` (each key is already there; change its value) and launch again:

```
client {
    B:allowActions=true
    B:applyOnJoin=true
    B:dismissTutorial=true
    B:leaveMouseAlone=true
    B:noPauseOnLostFocus=true
    B:requestChannel=true
}

inbox {
    B:enabled=true
    B:openOnLocalJoin=true
}
```

* `allowActions` lets your assistant drive player input, change the render distance and start recordings, your own input included. You need it too when you test by hand and want a recording.
* `leaveMouseAlone` keeps the game from moving, hiding or holding your mouse on its own, so you can use your computer while a test runs. The game window can still open in front of your other windows. If you switch away from it while a test holds a key or button, that hold ends early. On macOS, or with a mod that replaces the game's mouse handling, the game can still take the mouse. To play by hand, click inside the game window. Turn it off to test a mod that reads the mouse itself.
* `requestChannel` opens the client request channel. It also puts the "look at this" key on F9. With the channel off, or when another key binding uses F9, set the key under Controls, "Agent Test Toolkit".
* `enabled` and `openOnLocalJoin` open the command inbox when you join from your own computer (in single player, the world needs cheats on). Without `openOnLocalJoin`, type `/devtool inbox open`.
* `applyOnJoin` sets full brightness and mutes the music. `noPauseOnLostFocus` works only with it, and keeps the game running while its window is not in focus.
* `dismissTutorial` keeps the tutorial's hints out of tests and screenshots.

Brightness, music, the focus pause and the tutorial are saved in `options.txt` and stay after you turn the keys off. Every other setting, such as hiding the chat history, is described in `devtool.cfg`.

To let the inbox run commands of your own mod or another one, put their names in `allowedCommands` under `inbox`, one on each line between the `<` and the `>`. The list is empty at first. A listed command can do everything its mod allows, so list only what your test needs.

In single player, the client and the server read the same `devtool.cfg`. With a dedicated server, the `inbox` keys go in the server's `devtool.cfg`; unless your game runs from the server's folder and joins through `localhost`, type `/devtool inbox open` after you join.

There is also a server inbox, which reads `config/devtool/server-inbox/` and runs requests, listed commands included, as the server. On a dedicated server it works with no player online; turn on `inbox.serverInbox`. In single player it works while a mod blocks your own commands, or while you are dead; turn on `inbox.serverInboxSinglePlayer`. Both settings are off by default. Use the server inbox only for tests, because anyone who can write into its folder runs commands as the server.

## Documentation

Point your assistant at [`AGENTS.md`](https://github.com/mahghuuuls/agent-test-toolkit/blob/main/AGENTS.md): it lists every command and log line, with worked examples. For a person, start with [`README.md`](https://github.com/mahghuuuls/agent-test-toolkit/blob/main/README.md). Then read [`docs/commands.md`](https://github.com/mahghuuuls/agent-test-toolkit/blob/main/docs/commands.md) for commands, settings and the request files, [`docs/bundles.md`](https://github.com/mahghuuuls/agent-test-toolkit/blob/main/docs/bundles.md) for the bundle format and [`docs/logging.md`](https://github.com/mahghuuuls/agent-test-toolkit/blob/main/docs/logging.md) for the log lines. [`CHANGELOG.md`](https://github.com/mahghuuuls/agent-test-toolkit/blob/main/CHANGELOG.md) lists each release's changes. Example bundles are written to `config/devtool/bundles/` on first run.
