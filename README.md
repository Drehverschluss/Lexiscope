<p align="center">
  <img src="common/src/main/resources/lexiscope.png" alt="Lexiscope" width="160">
</p>

<h1 align="center">Lexiscope – Boss &amp; Mob Codex</h1>

<p align="center">
  <img alt="Minecraft 1.21.1" src="https://img.shields.io/badge/Minecraft-1.21.1-5b8731">
  <img alt="NeoForge" src="https://img.shields.io/badge/NeoForge-21.1-e68c37">
  <img alt="License MIT" src="https://img.shields.io/badge/License-MIT-blue">
</p>

> **Work in progress.** Lexiscope is in early development. The screen for bosses works, with a list, a model, strength, location, tips and your own progress. Drops, normal mobs and more looks are still missing. Everything marked as *planned* below describes where I am taking it, not what it does today.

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
- **Real drops** (*planned*): chances are read from the loot tables. No kills or drops are simulated.

<!-- Technical details (drops) will be added later. -->

## Installation

1. Install NeoForge `21.1.265` or newer for Minecraft `1.21.1`.
2. Put `lexiscope-neoforge-<version>+1.21.1.jar` into the `mods` folder of the **server and of every client**.

Lexiscope needs no other mods.

## What it does

Press **N** or the button in the inventory to open the codex. For now it shows the bosses:

- **List:** sorted by tier, level and name, with a check mark for every boss you have defeated and "New" for bosses that were not there before. You can filter by tier (or by dimension if no boss has a tier), search for bosses and mods, and hide the ones you have already defeated.
- **Model:** turns slowly, or the way you drag it. It never enters the world, never ticks and makes no sound.
- **Info:** health, armor and damage at your difficulty, how the boss fights, and where to find it. There are short tips for the four vanilla bosses, and a resource pack can add more.
- **Your progress:** kills, deaths and how much health the boss had left in your best attempt.

Arrow keys walk through the list. Esc, N or the inventory key close the screen. It opens with the boss you looked at last.

Commands for operators (permission level 2):

| Command | What it shows |
|---|---|
| `/lexiscope list [bosses\|mobs]` | How many there are and the list. A long list also goes into a file with all values in the folder `lexiscope/` of the game or server directory |
| `/lexiscope info <mob>` | Boss or group and how Lexiscope found out, tier, mod, values and where they come from, where to find it and your own progress |
| `/lexiscope progress reset <player> [mob]` | Sets the progress of a player back to zero, for one mob or for everything |

Planned building blocks:

- **Mobs** (*planned*): the same for normal mobs, with values and drops for the place you are in.
- **Drops** (*planned*): see at a glance why a boss is worth fighting.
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
| `model` | Corrects the picture: `scale` (1 is normal), `offset` as `[right, up]` in blocks, and `rotation` in degrees |

The fields `loot_tables`, `extra_drops`, `quests` and `accepted` are already read and checked, but nothing uses them yet (*planned*). Boss files of Boss Checklist Additions work without changes in the new folder.

**Resource packs** can change texts and looks:

| What | Where |
|---|---|
| "How to fight it" | language key `lexiscope.fight.<namespace>.<mob>`, for example `lexiscope.fight.minecraft.wither` |
| Names of structures and dimensions | `lexiscope.structure.<namespace>.<name>` or `structure.<namespace>.<name>`, `lexiscope.dimension.<namespace>.<name>` |
| Pictures of the dimensions in the filter | `assets/<namespace>/lexiscope/dimension_icons.json`, for example `{ "minecraft:the_end": "minecraft:end_stone" }` |
| Background, colors, fonts and places of the screen | `assets/lexiscope/lexiscope/styles/original.json`. A file only has to contain what is different |

## Mod compatibility

<!-- Tested mods and versions will be added later. -->

There are no integrations yet. Other mods will always be optional.

## Project layout

The project uses the MultiLoader layout: shared code in `common`, loader-specific code in one module per loader. For now there is only a NeoForge module.

| Module | Content |
|---|---|
| `common` | Shared code and all resources (language files, icon, tags and files for vanilla mobs). Compiles against vanilla Minecraft only, no loader classes. `data/` reads the files, `codex/` finds bosses and mobs, `strength/` calculates values, `places/` knows where to find them, `progress/` counts kills and fights, `learn/` watches real fights, `network/` has the packets, `server/` and `client/` keep what each side knows, `client/screen/` draws the screen, `client/style/` reads how it looks, `platform/` holds the service interfaces for everything that differs between loaders |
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

1. `./gradlew :neoforge:runGameTestServer` runs all fixed tests without a window (about 20 seconds). One of them lets every vanilla mob really appear 60 times and compares health, armor and damage with what Lexiscope shows. `-Plexiscope.files=<folder>` also reads all boss files of Boss Checklist Additions in that folder.
2. `runServer` starts up to "Done", the log says how many bosses and mobs were found. Then try `/lexiscope list`.
3. `runClient`: open a world and press N.

## License and credits

MIT, see [LICENSE](LICENSE).

- The project is based on the [MultiLoader Template](https://github.com/jaredlll08/MultiLoader-Template) by Jared (CC0-1.0).
- The screen uses the pixel font [Jersey](https://github.com/scfried/soft-type-jersey) by the Soft Type Project Authors, under the SIL Open Font License 1.1. I only adjusted the files so that every dot is exactly one pixel in the game. The license is in the jar (`licenses/Jersey-OFL.txt`).
- Bug reports and suggestions: [issue tracker](https://github.com/Drehverschluss/Lexiscope/issues).
