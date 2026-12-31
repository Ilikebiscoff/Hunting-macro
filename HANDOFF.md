# Handoff for a new Claude session (read this first)

Owner: Nablzz (Ilikebiscoff). Project: **Nablzz Addons**, a client-side Fabric mod with several Hypixel SkyBlock macros and tools and one GUI.
Stack: Minecraft Java 26.3, Java 25, Fabric Loader 0.20.1, Fabric API 0.169.0+26.3, Mojang mappings, Loom 1.19.7, Gradle 9.8.
Branch: `claude/wizardly-franklin-t55462` (PR #1). Sources: `src/main/java/com/nablzz/addons/`. See README.md ("Adding a new feature").

## Version 3.0
3.0 merges three other mods of the owner into this one: Flint Macro, Book Combiner and Hollows Waypoints. **Their jars (`flint-macro`, `book-combiner`, `hollows-waypoints`) must be removed from `mods`**; `fabric.mod.json` lists them under `breaks`, so the game refuses to start with them. Settings files keep their names.
Nothing in 3.0 has been played on Hypixel by us; only say what CI showed.

- Macros: `minerzombie/`, `mushroom/`, `flint/`, `mudworm/`, `fusion/`, `book/`. Tools: `planner/`, `flipper/`, `stats/`, `AvoidModule`, `safety/SafetyModule`. Visuals: `hollows/` (the menu page) with its code in `dev/hollows*`. Hidden: `arcade/`.
- All implement `Feature` and register in `NablzzAddons`, after `Safety.init()` and `Movement.init()`. The `/nablzz <id> [start|stop]` commands are made from that list.
- `Features.starting` and `Features.stopAll` leave the category "Visuals" alone.
- **Screen** (`NablzzScreen`): module 0 is the start page (`drawHome`), then one module per feature, then General. Features only use its `Builder`. `Island` says where the player is (tab list "Area:", else the sidebar). Grouping and folded groups are in `Prefs`.
- **Safety** (`safety/`, `mixin/`): one global section. Detect an event, stop ALL macros, alert the player, panic key. Macros announce their own warps and menus with `expectTeleport` / `expectScreen`, and report giving up with `trigger(MACRO_PROBLEM, ..)`. Scope limit: never anything that imitates a human to fool staff or anti-cheat (no auto replies, fake reactions, "human" breaks).
- **Movement** (`movement/`): one setting per macro, walk / etherwarp / instant transmission / mix. `Mover` does the teleports and says WALK, BUSY or MOVED each tick. Defaults: etherwarp for minerzombie and mudworm, walk for mushroom and flint.
- Tests: `gradle build` runs the unit tests, `gradle runClientGameTest` opens the pages in a real client (CI does both).

## Rules the user set
- Never claim success before CI/local build is green; say honestly that nothing has been tested in-game unless it was.
- Warn that macros on Hypixel risk a ban. NEVER run macros on Hypixel yourself; singleplayer/main menu only.
- Updating the mod in-game: automatic on the first world join (Prefs.autoUpdate, on by default) or `/nablzz update`, then restart (Modrinth App: Stop then Play). Game launcher is the Modrinth App, instance "Fabulously Optimized" (Fabric 26.3).
- When delivering a jar, give only the newest passing jar. CI (`.github/workflows/build.yml`) publishes prerelease `latest-build` with `nablzz-addons-<VERSION>.<run>.jar` + sha256 digest.
- Commit messages end with: `Co-Authored-By: Claude <noreply@anthropic.com>`. Don't open PRs unless asked.
- The earlier cloud chat is at https://claude.ai/code/session_01FvZzfk8K7ApNNPzkmBdHyr if more history is needed.

## Local build
`./gradlew build` (gradlew.bat on Windows); jar in `build/libs/`. The cloud sandbox could not reach maven.fabricmc.net, so CI was the only builder there; locally this should just work.


VERSIONING RULE (user request): version = MAJOR.MINOR.PATCH. `VERSION` holds MAJOR.MINOR (now `3.1`), `BUILD_BASE` holds a CI run number, and CI builds `<VERSION>.<run number - BUILD_BASE>`, so PATCH counts the builds since the last bump. When the MAJOR number goes up, MINOR and PATCH start again at 0; when MINOR goes up (every NEW FEATURE: 2.2, 2.3 ...), PATCH starts again at 0. Fixes only raise PATCH. To bump: in ONE commit set `VERSION` (e.g. `2.2` or `3.0`) and set `BUILD_BASE` to the number the NEXT CI run will get (= number of the latest run + 1; look it up with the Actions API/tool), so that this build is x.y.0. The updater compares the whole version (major, then minor, then patch), so a bump is always seen as newer, and the patch dropping back to 0 is fine.
