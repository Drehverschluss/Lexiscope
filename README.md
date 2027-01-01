<p align="center">
  <img src="common/src/main/resources/lexiscope.png" alt="Lexiscope" width="160">
</p>

<h1 align="center">Lexiscope – Boss &amp; Mob Codex</h1>

<p align="center">
  <img alt="Minecraft 1.21.1" src="https://img.shields.io/badge/Minecraft-1.21.1-5b8731">
  <img alt="NeoForge" src="https://img.shields.io/badge/NeoForge-21.1-e68c37">
  <img alt="License MIT" src="https://img.shields.io/badge/License-MIT-blue">
</p>

> **Work in progress.** Lexiscope is in early development. The screen for bosses works, with a list, a model, strength, location, tips, drops and your own progress. Normal mobs and more looks are still missing. Everything marked as *planned* below describes where I am taking it, not what it does today.

Lexiscope is a NeoForge mod for Minecraft 1.21.1 (Java 21). The goal: an in-game codex for every boss and mob. One screen shows how strong they are, where to find them, what they drop and how far you have come, and modded mobs show up on their own.

> **Client & Server.** The screen is on the client, but the values, drops and your progress come from the server, so Lexiscope belongs on the server and on every client. In singleplayer, one installation is enough.
>
> **Joining always works**, also if only the server or only the client has Lexiscope. If the server doesn't have it, the screen tells you instead of staying empty.

## Screenshots

<!-- Screenshots will be added later. -->

## How it works

- **Found automatically:** Lexiscope goes through every mob in the game, including those from other mods. There is no fixed list of supported mods. A mob is a boss if it has a tag (`c:bosses` or one of Lexiscope) if its class has a boss bar, or if its boss bar shows up in a fight. A class that more than 5 kinds of mobs share doesn't count, because some mods give every mob a boss bar. All other mobs are sorted into hostile, animals and water.
- **Real values:** the server creates a mob in memory only, reads its health, armor and damage, and throws it away again. It never appears in your world. Bosses are read at the start and after `/reload`, a normal mob when somebody asks for it, for the place they are in.
- **Ranges instead of wrong numbers:** some values are only rolled when a mob appears, like the size of a slime or the health of a horse. Lexiscope ships small files for these vanilla mobs and shows a range. Mobs that don't use their attack damage, like creepers or skeletons, show how they fight instead. Mobs that do both, like blazes, show both.
- **Learns from real fights:** other mods can make a mob stronger at the moment it appears. When you fight it, Lexiscope compares the real mob with its calculation and remembers the ratio. Potion effects, enchantments and worn armor don't count. A boss is adjusted after one meeting, a normal mob only if three of them agree. With other mods or data packs the values are learned again.
- **Where to find them:** first the files of data packs, then those of Lexiscope for vanilla mobs that appear by code, then the spawn lists of biomes and structures and the building parts of structures. If nobody knows where a boss lives, the structure it stands in at the first meeting is remembered for the whole world. The building parts are searched in the background and the result is kept until mods or data packs change, so neither the start nor the game has to wait.
- **Your progress:** for a boss, everybody who has hurt it gets the victory, also through a companion. Deaths in a fight count even if you fall, and your best attempt is the smallest share of health the boss had left. For normal mobs every kill counts that the game credits to you, and existing worlds start with the statistics of Minecraft.
- **Always fits:** the screen is 480 x 270 GUI pixels large. If that doesn't fit into your window, the GUI scale is lowered while it is open and goes back afterwards. It has its own pixel font, in a fitting size for every GUI scale, so the text stays small and sharp. Letters the font doesn't have, like Cyrillic or Chinese, come from the font of the game.
- **Real drops:** the chance and the amount of every item are calculated from the loaded loot tables, with weights, several rolls, nested tables, tags and tables added by NeoForge's `add_table`. No kills or drops are simulated. The numbers are for a kill by a player without Looting. If a table has a condition Lexiscope doesn't surely understand, the item shows without a number instead of a guess. The server reads all tables a little in every tick, so it never has to wait, and a client only gets the drops of a boss when somebody opens them.

## Installation

1. Install NeoForge `21.1.265` or newer for Minecraft `1.21.1`.
2. Put `lexiscope-neoforge-<version>+1.21.1.jar` into the `mods` folder of the **server and of every client**.

Lexiscope needs no other mods.

## What it does

Press **N** or the button in the inventory to open the codex. For now it shows the bosses:

- **List:** sorted by tier, level and name, with a check mark for every boss you have defeated and a small turquoise dot for new bosses you have not looked at yet. You can filter by tier (or by dimension if no boss has a tier), search for bosses and mods, and hide the ones you have already defeated.
- **Model:** turns slowly, or the way you drag it. It never enters the world, never ticks and makes no sound.
- **Info:** health, armor and damage at your difficulty, how the boss fights, and where to find it. There are short tips for the four vanilla bosses, and a resource pack can add more.
- **Drops:** first what you only get from this boss, with its chance and how many items you can make of it. Blocks that turn into ingots and back count as well. A click shows these items. A pack can add lines like "Upgrade crystal" with a chance for the whole group, then a click shows all items that can come, with filters. Everyday drops come last. Every item has its real hover text from the game.
- **Loot tables:** operators and players in creative mode get a small button with a chest. It shows which loot table everything comes from, with ids, weights, chances and mistakes. A click on an id copies it. The server never sends this to anybody else.
- **Your progress:** kills, deaths and how much health the boss had left in your best attempt.

Arrow keys walk through the list. Esc goes back to the list if something else is open there, otherwise Esc, N or the inventory key close the screen. It opens with the boss you looked at last.

Commands for operators (permission level 2):

| Command | What it shows |
|---|---|
| `/lexiscope list [bosses\|mobs]` | How many there are and the list. A long list also goes into a file with all values in the folder `lexiscope/` of the game or server directory |
| `/lexiscope info <mob>` | Boss or group and how Lexiscope found out, tier, mod, values and where they come from, where to find it and your own progress |
| `/lexiscope check` | Looks for mistakes in the drops of all bosses at once: missing, broken or empty loot tables, items and tags, bosses without a table, broken files, loot modifiers for tables that don't exist, and mobs with so much health that they may be bosses. The chat shows how many of each, the file `lexiscope/check.txt` names them |
| `/lexiscope progress reset <player> [mob]` | Sets the progress of a player back to zero, for one mob or for everything |

Planned building blocks:

- **Mobs** (*planned*): the same for normal mobs, with values and drops for the place you are in.
- **Everything visible or unlocked step by step** (*planned*): by default every entry is open right away. If you prefer, entries can be unlocked by playing instead.
- **Styles** (*planned*): four built-in looks for the screen.

<!-- Later: structures as a third section, map button, quests. Will be described once they are settled. -->

## Configuration

In the game: **Mods, Lexiscope, Config**. There you can move the button in the inventory (with a small preview), switch it off, or reset it. Everything is valid right away.

The same values are in `config/lexiscope-client.toml`, so modpacks can ship them:

| Option | Default | Meaning |
|---|---|---|
| `screen.autoScale` | `true` | Lower the GUI scale while Lexiscope is open if it doesn't fit into the window |
| `inventoryButton.show` | `true` | Show the button in the normal inventory |
| `inventoryButton.x`, `y` | `126`, `61` | Its place, from the upper left corner of the inventory window. Negative numbers put it beside the window, it never leaves the screen |
| `inventoryButton.creativeX`, `creativeY` | `140`, `19` | The same for the inventory tab in creative mode |

The key is in the controls of the game.

## Data-driven customization

Everything Lexiscope finds on its own can be changed with a data pack. `/reload` is enough, no restart needed.

**Tags** for entity types (`data/lexiscope/tags/entity_type/`). A tag always wins over a file.

| Tag | Effect |
|---|---|
| `lexiscope:tier_1` to `lexiscope:tier_6` | A boss of this tier |
| `lexiscope:miniboss` | A miniboss, usually together with a tier |
| `lexiscope:boss` | A boss without a tier |
| `lexiscope:not_boss` | Never a boss, whatever else says so |
| `lexiscope:hidden` | Not in the codex at all |

**Files** for a single boss or mob: `data/<namespace>/lexiscope/entries/<name>.json`. Only `entity` is required, and a file only replaces the fields it has. If several files are about the same mob, the later data pack wins field by field. A file for a mod that isn't installed is skipped, and a broken file only loses itself: the log names the file, the field and the reason.

```json
{
  "entity": "minecraft:slime",
  "dimension": "minecraft:overworld",
  "tier": 1,
  "attack": "melee",
  "base_attributes": { "max_health": { "min": 1, "max": 16 }, "armor": 0 },
  "hidden": false
}
```

| Field | Meaning |
|---|---|
| `dimension` | Where the mob belongs |
| `tier` | 1 to 6, makes the mob a boss. A tier tag wins |
| `attack` | `melee`, `ranged`, `explosion`, `magic` or `none`, or a list like `["melee", "ranged"]`. Without `melee`, the damage only shows if the file also gives `attack_damage`. In a list with `melee`, it is the damage up close |
| `location`, `locations` | One place or a list of them: `structure` and `biome` with an `id`, `natural` or `summoned`, each with an optional `dimension`. An empty list means that the mob never appears by itself |
| `base_attributes` | Values the mob only gets when it appears, as a number or as `min` and `max`. Any attribute id works, `max_health` is short for `minecraft:generic.max_health` |
| `hidden` | `true` leaves the mob out |
| `loot_tables` | More tables that belong to the boss, for example the chest it leaves behind. They add to its own table |
| `extra_drops` | Items that are in no table because code gives them, like the nether star: a list of `item`, `chance` (1 if missing), `count` (a number or `min` and `max`) and `note`, a few words or a translation key |
| `accepted` | What `/lexiscope check` should not complain about, for example `["empty_table"]`. The words are in its file |
| `model` | Corrects the picture: `scale` (1 is normal), `offset` as `[right, up]` in blocks, and `rotation` in degrees |

The field `quests` is already read and checked, but nothing uses it yet (*planned*). Boss files of Boss Checklist Additions work without changes in the new folder.

**Resource packs** can change texts and looks:

| What | Where |
|---|---|
| "How to fight it" | language key `lexiscope.fight.<namespace>.<mob>`, for example `lexiscope.fight.minecraft.wither` |
| Names of structures and dimensions | `lexiscope.structure.<namespace>.<name>` or `structure.<namespace>.<name>`, `lexiscope.dimension.<namespace>.<name>` |
| Pictures of the dimensions in the filter | `assets/<namespace>/lexiscope/dimension_icons.json`, for example `{ "minecraft:the_end": "minecraft:end_stone" }` |
| Background, colors, fonts and places of the screen | `assets/lexiscope/lexiscope/styles/original.json`. A file only has to contain what is different |

**Lines for "Chance per kill":** Lexiscope has none of its own, they are up to your pack. One file per line in `data/<namespace>/lexiscope/drop_rows/`. The line shows for every boss that rolls this table, and the chance comes from there, so you never write it twice.

```json
{
  "name": "Unique item",
  "icon": "minecraft:trident",
  "table": "mypack:boss/unique",
  "order": 30,
  "note": "stage 4",
  "filters": [{ "name": "Weapons", "items": "#mypack:weapons" }]
}
```

`name`, `note` and the names of filters can be translation keys or plain text. Only `name` and `table` are required. A boss shows at most 7 lines.

**Loot for several bosses**, for example a whole tier: `data/<namespace>/lexiscope/drop_sources/<name>.json`. Lexiscope only shows this table, rolling it is up to your pack.

```json
{
  "entities": "#lexiscope:tier_3",
  "table": "mypack:boss/tier_3",
  "miniboss_table": "mypack:boss/tier_3_mini"
}
```

## Mod compatibility

<!-- Tested mods and versions will be added later. -->

There are no integrations yet. Other mods will always be optional.

## Project layout

The project uses the MultiLoader layout: shared code in `common`, loader-specific code in one module per loader. For now there is only a NeoForge module.

| Module | Content |
|---|---|
| `common` | Shared code and all resources (language files, icon, tags and files for vanilla mobs). Compiles against vanilla Minecraft only, no loader classes. `data/` reads the files, `codex/` finds bosses and mobs, `strength/` calculates values, `places/` knows where to find them, `progress/` counts kills and fights, `learn/` watches real fights, `network/` has the packets, `server/` and `client/` keep what each side knows, `drops/` calculates drops and checks loot tables, `client/screen/` draws the screen, `client/ui/` has its parts that know nothing about bosses, `client/style/` reads how it looks, `platform/` holds the service interfaces for everything that differs between loaders |
| `neoforge` | The `@Mod` entry points (`LexiscopeNeoForge`, `LexiscopeNeoForgeClient`), the NeoForge implementations of the services and `neoforge.mods.toml`. `src/gametest` has the fixed tests, they are never part of the jar |
| `buildSrc` | Shared Gradle setup of the modules (`multiloader-common`, `multiloader-loader`) |

## Development

Requires Java 21. Gradle 9.2.1 (wrapper), ModDevGradle, NeoForge 21.1.

- No local jars are needed to build or run.
- For the dev runs, every jar in `libs/test/` (git-ignored) is added via `localRuntime`. Put the mod jars you want to test with there.

```
./gradlew build                  # jar in neoforge/build/libs (lexiscope-neoforge-<version>+1.21.1.jar)
./gradlew :neoforge:runClient    # dev client (game directory run/)
./gradlew :neoforge:runServer    # dev dedicated server (game directory run/, accept the EULA in run/eula.txt)
```

### Testing

1. `./gradlew :neoforge:runGameTestServer` runs all fixed tests without a window (about 20 seconds). One of them lets every vanilla mob really appear 60 times and compares health, armor and damage with what Lexiscope shows. Another one rolls the loot table of every mob 20,000 times and compares it with the calculated chances. `-Plexiscope.files=<folder>` also reads all boss files of Boss Checklist Additions in that folder.
2. `runServer` starts up to "Done", the log says how many bosses and mobs were found. Then try `/lexiscope list`.
3. `runClient`: open a world and press N.

## License and credits

MIT, see [LICENSE](LICENSE).

- The project is based on the [MultiLoader Template](https://github.com/jaredlll08/MultiLoader-Template) by Jared (CC0-1.0).
- The screen uses the pixel font [Jersey](https://github.com/scfried/soft-type-jersey) by the Soft Type Project Authors, under the SIL Open Font License 1.1. I only adjusted the files so that every dot is exactly one pixel in the game. The license is in the jar (`licenses/Jersey-OFL.txt`).
- Bug reports and suggestions: [issue tracker](https://github.com/Drehverschluss/Lexiscope/issues).
