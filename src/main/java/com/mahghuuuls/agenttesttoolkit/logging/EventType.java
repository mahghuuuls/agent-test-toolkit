package com.mahghuuuls.agenttesttoolkit.logging;

/**
 * The complete, closed set of toolkit event type names.
 *
 * <p>This vocabulary is closed. Near-synonyms for an existing concept are forbidden: there is
 * one name for one event, and it does not change. An agent parses these names, so stability
 * matters more than expressiveness.
 *
 * <p>Most values are unused until later issues add the features that emit them. They are
 * declared here so the vocabulary exists in one place from the start, rather than growing
 * ad hoc as each feature lands.
 */
public enum EventType {

    BLOCK_PLACE,
    BLOCK_BREAK,
    ENTITY_SPAWN,
    ENTITY_DEATH,
    ENTITY_DAMAGE,
    PLAYER_INTERACT,
    ENTITY_INTERACT,
    ITEM_USE,
    /** A player picked an item up. From 1.8.0. */
    ITEM_PICKUP,

    SESSION_START,
    SESSION_STOP,
    MARK,

    /**
     * The session's operator was bound or unbound. Carries the player's name and UUID and,
     * when unbound, why: the player left, the session stopped, or a command cleared it.
     */
    OPERATOR,

    BUNDLE_START,
    BUNDLE_END,

    /**
     * One command of a traced bundle, written just before it runs.
     *
     * <p>Carries the tick the command became due and the tick it actually ran, so a reader
     * can see where a delay sat rather than infer it from when effects appeared. Off unless
     * the bundle asks for it, since a record per command doubles a bundle in the log.
     */
    BUNDLE_STEP,

    /**
     * One bundle command that failed with a key the toolkit tolerates, built in or declared,
     * so the bundle went on. Carries the bundle, its hash, the command index and text, and the
     * key. Counted on {@code BUNDLE_END} as {@code tolerated}.
     */
    TOLERATED,

    /** {@code devtool reload} finished: the bundles loaded and the problems found. */
    RELOAD,

    /**
     * Where a bundle came from, written at every load and reload: one record per file with the
     * raw hash of its bytes, one per loaded bundle with its normalized hash. The same hash
     * reappears on the start and end records of every run, which is what ties evidence to text.
     */
    BUNDLE_SOURCE,

    /**
     * A wait ended, or a single check outside a bundle answered. Carries the condition kind,
     * the outcome, how long was waited against what timeout, and the condition's own fields,
     * such as the first chunk that was still missing.
     */
    AWAIT,

    /**
     * The operator was asked or answered: a checkpoint armed, cued, or acknowledged, with the
     * ticks of each so the latency of a human action can be read rather than guessed.
     */
    CHECKPOINT,

    /**
     * One declared comparison and its outcome: pass, fail, or unloaded. Always carries the
     * expected and the observed value, so a reader can check the comparison rather than
     * trust it. Fail means "not the declared value", never a judgement about the mod.
     */
    ASSERT,

    /**
     * A fixture claimed, listed, or cleared. Ownership is the tag on the entity, and a clear
     * that finds no tag is written as refused rather than done.
     */
    FIXTURE,

    /**
     * The scenario checkpoint: written, reported at world load as present, absent or corrupt,
     * consulted before a run as resume or refuse, and cleared as completed or abandoned.
     */
    SCENARIO,

    /**
     * The command inbox: opened, closed, a request claimed, refused, dispatched or failed.
     * Carries {@code action}, the request id and line where there is one, the opener, and
     * {@code reason} for closes and refusals.
     */
    INBOX,

    /** {@code devtool save}: player data and every loaded world saved, with {@code worlds} and {@code durationMs}. */
    SAVE,

    /**
     * Something a test should know that is not an error of the toolkit, with {@code reason}: such
     * as a single-player join whose name differs from the world owner's only in case.
     */
    WARNING,

    /**
     * Operator rights the toolkit gave or took back at a proven local join on a development
     * server: {@code action} {@code granted}, {@code kept} (already an operator) or
     * {@code revoked}, with the player, its UUID and {@code reason}.
     */
    OP,

    /**
     * The overworld of a server loaded: {@code folder}, {@code seed}, and {@code sameAsSession} when
     * a session was active. Written before any other toolkit record of that world.
     */
    WORLD,

    /** {@code inspect attributes}: one attribute with {@code name}, {@code base}, {@code value} and {@code modifiers}. */
    ATTRIBUTE,

    /** {@code inspect attributes}: one modifier of an attribute, with {@code uuid}, {@code name}, {@code operation} and {@code amount}. */
    ATTRIBUTE_MODIFIER,

    /**
     * A screenshot: {@code action=requested} on the server with the target and file, then
     * {@code action=saved} or {@code failed} with {@code side=CLIENT} from the client that took it.
     */
    SCREENSHOT,

    /**
     * A client lifecycle step: {@code action=requested} on the server, then {@code action=reported}
     * with the client's result; {@code side=CLIENT} from the client that took it.
     */
    CLIENT_ACTION,

    /**
     * The client request channel, {@code side=CLIENT}: a request {@code claimed}, {@code refused},
     * {@code started}, {@code done} or {@code failed}, with the menu step and the save folder.
     */
    MENU_STEP,

    /**
     * {@code client keys}, {@code side=CLIENT}: one registered key binding with its name, category,
     * key code and key name, modifier and context, and {@code duplicate=true} when another binding
     * has the same name. From 1.9.0.
     */
    KEY_BINDING,

    /**
     * {@code client screen} and the client request channel's {@code screen}, {@code side=CLIENT}:
     * the open screen's class, size, scale, whether it is a container, and how many buttons and
     * slots it has, with {@code listed} naming what was read. From 1.9.0.
     */
    SCREEN_INFO,

    /** After {@code SCREEN_INFO}: one button of the open screen, with its id, label, place, size and state. From 1.9.0. */
    SCREEN_BUTTON,

    /** After {@code SCREEN_INFO}: one slot of an open container, with its number, index, place and item. From 1.9.0. */
    SCREEN_SLOT,

    /**
     * A client option changed, {@code side=CLIENT}: {@code option}, its new {@code value}, and
     * {@code by} ({@code config} at game start, {@code key} for the key binding). From 1.10.0,
     * for {@code hideChatHistory}.
     */
    CLIENT_OPTION,

    /**
     * {@code client hover} and the client request channel's {@code hover}, {@code side=CLIENT}:
     * the point the game's pointer was held at, whether it was placed, whether a tooltip was seen
     * drawn and with which item and lines, the picture, and whether the pointer was put back or
     * parked. From 1.11.0.
     */
    HOVER,

    /** {@code client pointer park|release}, {@code side=CLIENT}: the pointer parked at a point, or let go. From 1.11.0. */
    POINTER,

    /** {@code client type}, {@code side=CLIENT}: the text or key sent to the open screen and the route it took. From 1.11.0. */
    TYPE,

    /** {@code client config}, {@code side=CLIENT}: a mod's config screen opened, with the mod and the screen. From 1.11.0. */
    CONFIG_SCREEN,

    /**
     * The operator of a running bundle, or the session's operator, died: where, from what, the
     * death message, and the running bundle and step. Written whatever logging is on. From 1.11.0.
     */
    OPERATOR_DEATH,

    /** A player's toolkit client said hello: its version and whether it allows actions. From 1.11.0. */
    CLIENT_HELLO,

    /** {@code devtool baubles}: a slot set (or refused) or slots cleared, with the player and slot. */
    BAUBLES,

    /**
     * At the end of a bundle's world-time wait during which some chunk of the watched area got no
     * random ticks: {@code randomTicks=off}, why ({@code spectatorsOnly}, {@code playersFar} or
     * {@code noPlayer}), the area and how much of it. Never fails the bundle. From 1.12.0.
     */
    WORLD_TICKS,

    /** {@code devtool hold}: a player held at a position, {@code action=started} or {@code ended} with why. From 1.12.0. */
    HOLD,

    /** {@code devtool dimension move}: a player moved to another dimension, with the asked and arrived positions. From 1.12.0. */
    DIMENSION_MOVE,

    /** {@code devtool ride}: a player mounted on an entity or dismounted, with the vehicle. From 1.12.0. */
    RIDE,

    /**
     * {@code client camera}, {@code side=CLIENT} and as reported to the server: where the player
     * looks, read without moving anything (the view, the view entity, the eye and camera
     * positions, the angles, the crosshair target and its hit point). From 1.12.0.
     */
    CAMERA,

    /** An entity removed from a world, with why, in the {@code entity_remove} category. From 1.12.0. */
    ENTITY_REMOVE,

    /** An entity's join to a world that a listener cancelled, in the {@code entity_join_cancelled} category. From 1.12.0. */
    ENTITY_JOIN_CANCELLED,

    /**
     * {@code side=CLIENT}: Forge's HUD column heights ({@code left}, {@code right}) at one HUD
     * element's start or end, written only when they change for that element and phase. From 1.12.0.
     */
    HUD_HEIGHT,

    /**
     * {@code devtool hurt}: one hit through the game's own damage call with a named vanilla source,
     * with the target, the source, the amount, whether the hurt cooldown was reset, whether the game
     * accepted the hit, and the health before and after. Written whatever logging is on. From 1.13.0.
     */
    HURT,

    /** {@code devtool heldslot}: the hotbar slot the server made a player hold, and the one before. From 1.14.0. */
    HELD_SLOT,

    /**
     * {@code side=CLIENT}: a recording of {@code client record} started or ended, with its kind,
     * why it ended, its lines, seconds and what the limits left out. From 1.14.0.
     */
    RECORDING,

    /**
     * {@code side=CLIENT}: the key and mouse events of one client tick, in order, and the view's
     * turn, while {@code input} records. From 1.14.0.
     */
    INPUT_TRACE,

    /** {@code side=CLIENT}: what a press of attack or use met, while {@code input} records. From 1.14.0. */
    INPUT_CLICK,

    /** {@code side=CLIENT}: one sound the client was about to play, while {@code sounds} records. From 1.14.0. */
    SOUND,

    /**
     * {@code side=CLIENT}: the particles asked of the world and those really added in one client
     * tick, while {@code particles} records. From 1.14.0.
     */
    PARTICLES,

    /** {@code side=CLIENT}: the camera's angles in one client tick, while {@code camera} records. From 1.14.0. */
    CAMERA_TRACE,

    /** {@code side=CLIENT}: how often one colour is in a saved picture, and where. From 1.14.0. */
    PICTURE_COLOR,

    /** {@code side=CLIENT}: the mean colour and the hash of one region of a saved picture. From 1.14.0. */
    PICTURE_REGION,

    /** {@code side=CLIENT}: a video, GIF or sheet made of a burst of pictures, or why it was not. From 1.14.0. */
    CLIP,

    /** {@code devtool bundle check}: one a finding, then one with the counts ({@code kind=counts}). From 1.15.0. */
    BUNDLE_CHECK,

    /** The pictures of one {@code devtool screenshots}: how many were asked, saved, failed and are missing. From 1.15.0. */
    SCREENSHOT_GROUP,

    /** One player's picture of a {@code devtool screenshots}, after its {@code SCREENSHOT_GROUP}. From 1.15.0. */
    SCREENSHOT_GROUP_PLAYER,

    /** {@code side=CLIENT}: the angles a player's model was drawn with, for {@code client pose}. From 1.14.0. */
    POSE,

    /** {@code side=CLIENT}: the frame times of a {@code frames} recording, once at its end. From 1.14.0. */
    FRAME_TIME,

    /**
     * {@code side=CLIENT}: the forced game focus of {@code client focus gained force=true} ended,
     * {@code forced=false} with why. From 1.13.0.
     */
    FOCUS,

    /**
     * On a client that leaves the person's mouse alone: {@code action=installed} at game start,
     * {@code notInstalled} when another mod had already replaced the game's mouse handling, or
     * {@code replaced} when one does later, with {@code by} naming its class. In the last two the
     * game may take the mouse again. From 1.15.0.
     */
    MOUSE_POLICY,

    ARENA_CREATE,
    ARENA_RESET,
    ARENA_CLEAR,

    PLAYER_INSPECT,
    ENTITY_INSPECT,
    BLOCK_INSPECT,
    /** A chunk's game flags: loaded, decorated, lit, ticked. From 1.8.0. */
    CHUNK_INSPECT,
    /** One position a block search found. From 1.8.0. */
    BLOCK_FOUND,
    /** The summary of a block search: what was found, and what could not be searched. From 1.8.0. */
    BLOCK_SEARCH,
    INVENTORY_INSPECT,
    NBT,
    /**
     * {@code nbt ... path=}: one value read by path, with the lookup fields of {@code NBT},
     * {@code path}, {@code found}, and {@code type} and {@code value} or {@code missingAt}. From 1.10.0.
     */
    NBT_VALUE,
    ENTITY_LIST,

    ENVIRONMENT,
    CAPABILITIES,

    /**
     * A change to which categories are recorded, or a report of the current set.
     *
     * <p>Added because the log could not answer its own most important question. Enabling a
     * category left no trace, so a reader could not tell whether an absent event did not happen
     * or was never being watched for. {@code log status} answered that to chat, where the
     * reader of a log file cannot see it.
     */
    LOG_CONFIG,

    /**
     * The toolkit's own note that a category's filter is admitting nothing for now, though nobody
     * changed it: {@code filter=paused reason=playerGone} when the player a following radius
     * filter follows is not online. From 1.10.0.
     *
     * <p>Not a near-synonym of {@code LOG_CONFIG}: that record is a change someone made to what is
     * logged (a command enabled, disabled or narrowed a category), and the enabled set and filters
     * it states stay true. This one changes no setting; it explains why a category that is on and
     * unchanged records nothing for a while.
     */
    LOGGING,

    /**
     * {@code devtool land}: land held without a player or watched for unloads, from its start to its
     * end. The {@code action} says which moment: {@code started}, {@code ready}, {@code unloaded},
     * {@code released}, {@code watched} or {@code listed}. From 1.16.0.
     */
    LAND,

    /** {@code devtool blocks snapshot}: a box of blocks remembered in a file. From 1.16.0. */
    BLOCK_SNAPSHOT,

    /** {@code devtool blocks compare}: how many blocks of a remembered box changed. From 1.16.0. */
    BLOCK_COMPARE,

    /**
     * One line of a {@code BLOCK_COMPARE}: {@code line=kind} is one kind of change with its count,
     * {@code line=rest} the kinds left out, {@code line=place} one changed position. From 1.16.0.
     */
    BLOCK_CHANGE,

    /** {@code devtool blocks count}: the blocks of an area counted, and whether all of it was loaded. From 1.16.0. */
    BLOCK_COUNT,

    /** One kind of block of a {@code BLOCK_COUNT} with its number, or the sum of the kinds left out. From 1.16.0. */
    BLOCK_TOTAL,

    /** One place of a {@code BLOCK_COUNT} that was asked for places, with its stored light. From 1.17.0. */
    BLOCK_COUNT_PLACE,

    /** {@code devtool blocks update}: the blocks of one kind that got an update. From 1.16.0. */
    BLOCK_UPDATE,

    /** {@code devtool phase}: a phase started, or ended with the times of its server ticks. From 1.16.0. */
    TICK_TIME,

    /** {@code devtool tour}: a list of pictures from fixed places ended, with the player's way back. From 1.16.0. */
    PICTURE_TOUR,

    /** One place of a tour, and what became of its picture. From 1.16.0. */
    PICTURE_TOUR_STOP,

    /** {@code devtool item snapshot}: the items in both hands were remembered. From 1.16.0. */
    ITEM_SNAPSHOT,

    /** {@code devtool item compare}: whether the item in one hand is still the same. From 1.16.0. */
    ITEM_COMPARE,

    /** A tour that a person walks and answers: ready, started, ended. From 1.17.0. */
    WALK,

    /** One place of such a tour with its last answer, at the end. From 1.17.0. */
    WALK_PLACE,

    /** One answer, when it is given. From 1.17.0. */
    WALK_ANSWER,

    /** The person's "look at this" key: a picture, and the place and block they looked at. Client only. From 1.17.0. */
    LOOK,

    STARTUP,
    ERROR
}
