# Nablzz Addons 3.0

One client-side Fabric mod (Minecraft Java 26.3, Java 25) with macros and tools for Hypixel SkyBlock, and one screen for all of it.

> **Macros are against Hypixel's rules and can get your account banned.** Nothing in this mod changes that. Use at your own risk.

## What is in it

| Feature | Id | Island | What it does |
| --- | --- | --- | --- |
| Miner Zombie Hunting | `minerzombie` | Deep Caverns | Hunts miner zombies in the Diamond Reserve (details below) |
| Glowing Mushrooms | `mushroom` | The Farming Islands | Mines glowing mushrooms along a recorded route |
| Flint Macro | `flint` | Spider's Den | Mines flint in the Gravel Mines |
| Galatea Mudworm | `mudworm` | Galatea | Finds mudworm spots and breaks them |
| Fusion Machine | `fusion` | Anywhere | Repeats the last fusion in the Fusion Box |
| Book Combiner | `book` | Anywhere | Combines enchanted books at an anvil |
| Hollows Waypoints | `hollows` | Crystal Hollows | Marks bosses and places where they may spawn; it only shows things |
| Profit Planner | `planner` | Anywhere | What farmed items and fusions earn at live Bazaar prices |
| Bazaar Flipper | `flipper` | Anywhere | Crafts and orders that make money on the Bazaar |
| Statistics | `stats` | Anywhere | Every run of every macro |
| Avoid list | `avoid` | Anywhere | Players you do not want to share a lobby with |
| Safety | `safety` | Anywhere | The safety section of all macros |

## Install

1. Put `nablzz-addons-<version>.jar` in your `mods` folder, next to Fabric API for 26.3.
2. **Remove these jars from `mods`; they are part of this mod now:** `flint-macro-*.jar`, `book-combiner-*.jar`, `hollows-waypoints-*.jar`.
   The game does not start while one of them is still there. Very old `hunting-macro-*.jar` and `glowing-mushroom-auto-*.jar` have to go too.

Your settings carry over: every feature keeps its own files in `config/`.

## The screen

**Right Shift** (change it in Options > Controls > Key Binds) or `/nablzz` opens the start page:

- **Group by** Islands or Categories. Click a group to fold it up; the mod remembers it. The island you are on is at the top and open.
- Every feature is a card: a green dot is running, a red dot is stopped. Start or stop it there; the gear or the card itself opens its settings.
- **Search:** just type. It finds features and single settings; a click on a setting jumps to it. Enter takes the first result, Esc clears the search.

The bar on the left goes to every feature and to General (overview, colours, report, updates). A running macro waits while the screen is open.

| Command | |
| --- | --- |
| `/nablzz` | Start page |
| `/nablzz <id>` | Settings of a feature |
| `/nablzz <id> start`, `/nablzz <id> stop` | For features with a Start button |
| `/nablzz stop` | Stops every macro |
| `/nablzz panic` | Stops every macro and lets go of all keys |
| `/nablzz report` | Copies a report for finding problems |
| `/nablzz version`, `/nablzz update [check]` | Updates |
| `/nablzz help` | This list |

The commands of the features still work: `/hunt`, `/glowing`, `/flint`, `/mudworm`, `/fusion`, `/book`, `/profit`. Only one macro runs at a time: starting one stops the other. Waypoints stay on.

## Safety (all macros)

One section for every macro, in place of the separate settings each one had. When something unexpected happens, **all macros stop** and you get a line in chat, a sound and a banner. It never answers, moves or reacts for you.

- **Detections**, each with its own switch: teleported, camera turned, hotbar slot changed, menu opened, world changed, low health, died, inventory full, disconnected, your name in chat, a player from your avoid list, a macro that gives up. World changed and died are off by default, because the macros find their way back themselves.
- **Sensitivity:** distance of a teleport, size of a camera turn, health limit.
- **Panic key** (P by default): stops everything and lets go of all keys. It does not work while you type; on the start page letters go to the search. General > Overview has a button for it.
- **Reconnect:** joins again after a plain lost connection and starts the macro that was running. Never after a kick or a ban.

## Movement (every macro that moves)

Miner Zombie Hunting, Glowing Mushrooms, Flint and Galatea Mudworm each have a **Movement** section with the same choice:

| Move by | |
| --- | --- |
| Walk | Never teleports. Default for Glowing Mushrooms and Flint |
| Etherwarp | Etherwarps where it can. Default for Miner Zombie Hunting and Galatea Mudworm |
| Instant Transmission | Short teleports in the direction of the way |
| Mix of all | Picks between them |

Teleports need an Aspect of the Void or Aspect of the End in the hotbar. Where one is not possible (no item, no mana, no clear line, too close) the macro walks.

## Adding a new feature

1. Make a package `com.nablzz.addons.<name>` with a class that `implements Feature` (see `Feature.java`): id, name, description, island, category, `init()` (events, commands, HUD), start/stop/isRunning/status, `saveSettings()` and `buildScreen(ui)`.
2. `buildScreen` describes the tabs with the `NablzzScreen.Builder`: `ui.tab(..)`, `ui.section(..)`, then `ui.toggle / text / islider / dslider / choice / nums / button / confirmButton / info / bar / note / add / hero / tiles / table`.
3. Register it in `NablzzAddons.onInitializeClient()` with `Features.register(new MyFeature())`.

It then has its card, its page, `/nablzz <id>` and its settings in the search. A macro also:
- calls `Features.starting("<id>", mc)` at the top of its start (stops the other macros);
- calls `Safety.expectTeleport(ms)` before a warp or lobby command, `Safety.expectScreen(ms)` before it opens a menu, and `Safety.trigger(Event.MACRO_PROBLEM, reason)` when it gives up;
- if it moves: overrides `moves()`, sets its default with `Movement.defaultMode(..)`, shows `Movement.addSection(ui, id)` and asks a `Mover` every tick before it steers.

## Build

GitHub Actions builds the jar on every push. Release branches write the `latest-build` prerelease, which the updater reads; other branches write `preview`.

---

# Miner Zombie Hunting

Hunts the Diamond Reserve miner zombies on Hypixel SkyBlock:

1. pathfinds to the nearest zombie (background A*/Dijkstra planner, speed-scaled path follower, human-like camera)
2. hits it **twice** with the prime hunt axe (3 ticks apart; `/hunt hits <n>`)
3. (optional, off by default) golden axe step: `/hunt golden use|hit`
4. right-clicks the Medium Pocket Black Hole in the air (no aiming), once per hit by default (`/hunt hole count`) until it vanishes from the hotbar, then swaps back to the Prime Huntaxe
5. keeps walking to the next zombie; a background timer (starts at 5 s and **learns the real time automatically** from how long each hole takes to suck its zombie in, and after every hit it also learns hit->hole, how fast the hole registers, its cooldown and the hit lead, saved in `config/huntingmacro.properties`; `/hunt hole auto on|off|reset`, or set it by hand with `/hunt hole time`) knows when the hole is done, and the next zombie is hit `/hunt hole lead` (0.5 s) before that, then the next hole goes down

Needs in the **hotbar**: the Prime Huntaxe and the Medium Pocket Black Hole (equip the wither skeleton pet: its double hit is passive).

## Commands
`/hunt start | stop | status`, `/hunt scan` (shows zombie/name-tag text around you),
`/hunt mob <text|any>` (optional name filter, default: every zombie in the scan box is hunted), `/hunt axe <text>` (default `Prime Huntaxe`),
`/hunt golden use|hit|off`, `/hunt hole name`, `/hunt range <blocks>`,
`/hunt warp <command|off>`, `/hunt path`, `/hunt highlight`, `/hunt parkour on|off`.

Every 5 kills the greyed-out zombies (already hit) are reset so they can be hit again (`/hunt refresh <n>`). Hits are fast: it aims with a stiff spring and swings the moment the crosshair is on the zombie.

A new black hole is only placed after the previous one has printed its "You caught a Miner Zombie Shard!" chat line (any count: "a", x2, x3) (`/hunt caught`); that line also gives the exact hole time, so the timer is learned from it.

The black hole item is right-clicked once, not spammed: if the game prints "This ability is on cooldown for Ns" the macro waits that long first, and it retries at most once after a second of no result.

The black hole is only used right after a hit has landed (short swap pause, 4 ticks by default - /hunt swap - then one click). The lift trip prints what it is doing ("Lift: found the NPC", "clicked", "menu is open", the menu's slots) and walks up to the NPC before clicking it, so a failure shows where it stops.

Order per zombie: wait until the last black hole is (almost) done and its ability is ready, hit twice, swap to the black hole in the same tick, click it once a few ticks later (/hunt swap, default 4) while standing still, then walk to the next zombie. The next hit never starts before the hole is ready, so the hole is always placed right after the hit and never spams the cooldown message.

The lift trip always runs in full (warp, walk, click the Lift Operator, click the diamond) before the macro looks at where it is; the Diamond Reserve zone and scan-area checks only apply once it is hunting again.

`/hunt scan` (once) and `/hunt debug` (every 4 s) report what the scan and the pathfinder see: entities in the box by type, zombies inside/outside the area, targets, the nearest target, the path map and the planner's status. If the planner finds no route, the macro walks straight at the nearest zombie when the line is safe ground.

Lava caves: cells right beside lava are no longer forbidden for the pathfinder (stone ridges in a lava cave are all like that); they cost extra, the follower creeps there instead of sprinting, and standing spots near lava are allowed. Only cells that touch lava (in the cell, the floor or at head height) are never used. If the cell under you doesn't classify as standable, planning starts from your own cell, and the failure message says what the cell looked like.

Each zombie gets 2 hits (`/hunt hits <n> [gapTicks]`), then the black hole.

## Updating
The first time you join a world after starting the game, the mod checks the `latest-build` release and downloads a newer jar into your mods folder (SHA-256 checked against the release). General > Updates > "Update automatically" switches that off; it then only tells you, and `/nablzz update` (or `/hunt update`) does the download. Either way the old jar is removed when the game closes; restart the game to run the new code. `/nablzz version` shows what you have. If the old jar is still in the mods folder after closing, delete it by hand.

## Caveats
- **Macros are against Hypixel's rules and can get your account banned. Use at your own risk.**
- Lava: if you end up in lava it swims up and walks to the nearest dry spot. After more than 3 lava incidents it runs `/warp deep`, walks to 45 150 15, clicks the Lift Operator and then the diamond (`/hunt lava`, `/hunt lift`). `/hunt lift go [warp]` runs just the lift trip so you can test it without lava; if the lift is far away it walks there in hops and prints progress.
- Untested in-game: item names, mob name tags, black hole radius/duration and the golden-axe behaviour are
  assumptions with sensible defaults; use `/hunt scan`, `/hunt mob`, `/hunt axe`, `/hunt hole ...` to match them.
