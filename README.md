<p align="center">
  <img src="common/src/main/resources/lexiscope.png" alt="Lexiscope" width="160">
</p>

<h1 align="center">Lexiscope – Boss &amp; Mob Codex</h1>

<p align="center">
  <img alt="Minecraft 1.21.1" src="https://img.shields.io/badge/Minecraft-1.21.1-5b8731">
  <img alt="NeoForge" src="https://img.shields.io/badge/NeoForge-21.1-e68c37">
  <img alt="License MIT" src="https://img.shields.io/badge/License-MIT-blue">
</p>

> **Work in progress.** Everything for the mobs of Minecraft itself is done: lists, a model, strength, location, drops and your own progress. Mobs of other mods show up as well, with the right strength and the loot of the mods named below. With Journeyscope there is a button to the map, and players can unlock bosses with its scanners. With Gearscope both screens share one style. With FTB Quests every boss shows its quest. Everything marked as *planned* below describes where I am taking it, not what it does today.

Lexiscope is a NeoForge mod for Minecraft 1.21.1 (Java 21). The goal: an in-game codex for every boss and mob. One screen shows how strong they are, where to find them, what they drop and how far you have come, and modded mobs show up on their own.

> **Client & Server.** The screen is on the client, but the values, drops and your progress come from the server, so Lexiscope belongs on the server and on every client. In singleplayer, one installation is enough.
>
> **Joining always works**, also if only the server or only the client has Lexiscope. If the server doesn't have it, the screen tells you instead of staying empty.

## Screenshots

<!-- Screenshots will be added later. -->

## How it works

- **Found automatically:** Lexiscope goes through every mob in the game, including those from other mods. There is no fixed list of supported mods. A mob is a boss if it has a tag (`c:bosses` or one of Lexiscope), if its class has a boss bar, or if its boss bar shows up in a fight. A class that more than 5 kinds of mobs share doesn't count, because some mods give every mob a boss bar. All other mobs are sorted into hostile, animals and water, and tags can change that.
- **Real values:** the server creates a mob in memory only, reads its health, armor and damage, and throws it away again. It never appears in your world. Bosses are read at the start and after `/reload`, a normal mob when somebody asks for it, for the place they are in.
- **Ranges instead of wrong numbers:** some values are only rolled when a mob appears, like the size of a slime or the health of a horse. Lexiscope ships small files for these vanilla mobs and shows a range. Mobs that don't use their attack damage, like creepers or skeletons, show how they fight instead. Mobs that do both, like blazes, show both.
- **Drops for the place you are in:** loot tables can ask for a dimension, a biome, a structure or a height. For normal mobs Lexiscope answers that for the spot you are standing on, every time you open an entry. What doesn't drop there stays visible in gray, with the reason. Time and weather are not counted in, such drops show without a number.
- **Sizes and colors:** slimes, magma cubes and sheep drop different things depending on their size or color. All of them are calculated, and a drop that only some of them have says so.
- **Knows what other mods add:** Dynamic Difficulty (mob level), Dungeon Difficulty (dungeons and number of players) and Apotheosis (World Tier) are counted in for the spot you are standing on and for your own World Tier. A boss is calculated for the place where it lives. Hover over a value to see where it comes from, one line for each mod.
- **Learns from real fights:** other mods can still make a mob stronger at the moment it appears. When you fight it, Lexiscope compares the real mob with its calculation and remembers the ratio. Bonuses it already knows, potion effects, enchantments and worn armor don't count. A boss is adjusted after one meeting, a normal mob only if three of them agree. With other mods, data packs or settings the values are learned again.
- **Where to find them:** first the files of data packs, then those of Lexiscope for vanilla mobs that appear by code, then the spawn lists of biomes and structures and the building parts of structures. A few places that only the code of the game knows, like the cave spiders of a mineshaft, are in the files of Lexiscope too. If nobody knows where a boss lives, the structure it stands in at the first meeting is remembered for the whole world. The building parts are searched in the background and the result is kept until mods or data packs change, so neither the start nor the game has to wait.
- **Your progress:** for a boss, everybody who has hurt it gets the victory, also through a companion. Deaths in a fight count even if you fall, and your best attempt is the smallest share of health the boss had left. For normal mobs every kill counts that the game credits to you, and existing worlds start with the statistics of Minecraft.
- **Always fits:** the screen is 480 x 270 GUI pixels large. If that doesn't fit into your window, the GUI scale is lowered while it is open and goes back afterwards. It has its own pixel font, in a fitting size for every GUI scale, so the text stays small and sharp. Letters the font doesn't have, like Cyrillic or Chinese, come from the font of the game.
- **Real drops:** the chance and the amount of every item are calculated from the loaded loot tables, with weights, several rolls, nested tables, tags and tables added by NeoForge's `add_table`. No kills or drops are simulated. The numbers are for a kill by a player without Looting. If a table has a condition Lexiscope doesn't surely understand, the item shows without a number instead of a guess. The server reads all tables a little in every tick, so it never has to wait, and a client only gets the drops of a boss or mob when somebody opens them.

- **Equipment:** what a mob wears or holds is in no loot table, so Lexiscope asks the mob in memory. If every one of them has it, like the bow of a skeleton, the chance is exact. If only some have it, like the armor of a zombie, it shows as "If it wears it" without a number, because that depends on the place, the difficulty and the time. For the mobs of Minecraft whose chance is fixed, like the trident of a drowned, the files of Lexiscope name it. Mobs of other mods work the same way if they use the usual method of the game for it.
- **Your world is safe:** Lexiscope never changes mobs, drops or loot tables. Its own files in the world have a format number. A newer one is never overwritten, and one that can't be read is kept as `.broken-1` beside the new one.

## Installation

1. Install NeoForge `21.1.265` or newer for Minecraft `1.21.1`.
2. Put `lexiscope-neoforge-<version>+1.21.1.jar` into the `mods` folder of the **server and of every client**.

Lexiscope needs no other mods.

## What it does

Press **N** or click the bookmark at the left edge of the inventory to open the codex. With Gearscope, its window has a button for it instead. Above the list you switch between **Bosses** and **Mobs**. Each of them keeps its filter, its search, its place in the list and its selected entry.

- **Bosses:** sorted by tier, level and name, with a check mark for every boss you have defeated and a small turquoise dot for new bosses you have not looked at yet. You can filter by tier (or by dimension if no boss has a tier), search for bosses and mods, and hide the ones you have already defeated.
- **Mobs:** all other mobs by name, with a filter for hostile mobs, animals, water and special entries. Special entries stand for several mobs at once, like all elites of a mod. They come from data packs and have a counter of their own.
- **Model:** turns slowly, or the way you drag it. It never enters the world, never ticks and makes no sound.
- **Info:** health, armor and damage at your difficulty, how the boss fights, and where to find it. There are short tips for the four vanilla bosses, and a resource pack can add more.
- **Drops of a mob:** everything it drops itself, with its chance and how many items you can make of it, and below it the lines of your pack. Items with the same name that only come one at a time share a line, like the twelve music discs of a creeper: "1 of 12", and a click shows them. Small chances read like "1 in 12,500". If something depends on the place, a line says where you are.
- **Drops of a boss:** first what you only get from this boss, with its chance and how many items you can make of it. Blocks that turn into ingots and back count as well. A click shows these items. A pack can add lines like "Upgrade crystal" with a chance for the whole group, then a click shows all items that can come, with filters. Everyday drops come last. Every item has its real hover text from the game.
- **Equipment:** marked as such. Everything a zombie may wear is one line, "Armor, 20 items", and a click shows all of it. Heads that only drop if a charged creeper kills the mob are there as well.
- **Map:** with Journeyscope, a pin in the list marks every boss whose structure you have found, and "Show on map" on the page of a boss or mob opens the map right there. With several structures the nearest one you have not marked as done comes first, and every click shows the next one. Esc on the map leads back to the same page. If you have only found it in another dimension, the button says where to travel.
- **Quest:** with FTB Quests, a third tab shows the quest about a boss or mob: its chapter, whether it is open, locked, done or has a reward waiting, its tasks with the progress of your team, and its rewards with their icons. The button opens exactly this quest in the quest book, and Esc leads back to the same page. Rewards are only claimed there. If several quests ask for the same mob, "Quest 1 of 3" shows the next one with every click. Bosses with a tier also say how many quests of their tier are done. An orange dot on the tab means that a reward is waiting.
- **Loot tables:** operators and players in creative mode get a small button with a chest. It shows which loot table everything comes from, with ids, weights, chances and mistakes. A click on an id copies it. The server never sends this to anybody else.
- **Your progress:** kills, deaths and how much health the boss had left in your best attempt.
- **Four styles:** Original (wood, leather and parchment), Hudscope (dark stone and copper), Vanilla (gray like the containers of Minecraft) and Ashen (inspired by the resource pack Ashen 16x). They only change the picture and the colors, everything stays at its place. The small button with the palette next to the model opens the settings with the choice, a right click on it takes the next one. Resource packs can add more. With Gearscope its style counts for both, and a change there is valid here at once.

Arrow keys walk through the list. Esc goes back to the list if something else is open there, otherwise Esc, N or the inventory key close the screen. If you came from Gearscope, they lead back to it. It opens with the page you looked at last.

Commands for operators (permission level 2):

| Command | What it shows |
|---|---|
| `/lexiscope list [bosses\|mobs]` | How many there are and the list. A long list also goes into a file with all values in the folder `lexiscope/` of the game or server directory |
| `/lexiscope info <mob>` | Boss or group and how Lexiscope found out, tier, mod, values and where they come from, where to find it and your own progress |
| `/lexiscope check` | Looks for mistakes in the drops of all bosses at once: missing, broken or empty loot tables, items and tags, bosses without a table, broken files, loot modifiers for tables that don't exist, and mobs with so much health that they may be bosses. With FTB Quests also bosses without a quest and quests that are not in the book. The chat shows how many of each, the file `lexiscope/check.txt` names them |
| `/lexiscope progress reset <player> [mob]` | Sets the progress of a player back to zero, for one mob or for everything |
| `/lexiscope progress set <player> <mob> <kills>` | Sets the counter of a mob or special entry, to see what players see after so many kills |
| `/lexiscope unlocking` | Shows whether bosses and mobs are open or have to be unlocked |
| `/lexiscope unlocking mobs <open\|kills>` | Changes it for normal mobs |
| `/lexiscope unlocking bosses <open\|scanner>` | Changes it for bosses |

### Unlocking mobs by kills

By default everything is there right away. If you prefer to discover it, switch `unlocking.mobs` to `KILLS` in the server config. Every player then unlocks normal mobs alone. Name, model, mod, kind and location are always visible, the rest comes with kills:

| | Strength | Own drops | Common lines | Rare lines, "Mastered" |
|---|---|---|---|---|
| Hostile mobs | 1 | 20 | 50 | 100 |
| Special entries | 1 | 2 | 5 | 10 |
| Animals, water | 1 | 5 | 5 | 5 |

What is hidden shows as "???" with the number of kills it needs, and the server doesn't even send it. Real drops never change. In creative mode, and for operators with the view of loot tables, everything is open.

With the scanners of Journeyscope turned on, a mob in range of a danger scanner counts like the first kill: you see its strength, its counter stays the same. What is still hidden then says "after 1 kill or a scan".

### Unlocking bosses with scanners

This needs Journeyscope 0.3.0 or newer with its scanners turned on, and `unlocking.bosses` set to `SCANNER` in the server config. Every player then starts with a list of "????????" that only says the tier of each boss, and finds out more with the scanners:

| What you use | What it shows |
|---|---|
| Structure scanner, any tier, on a structure of the boss | Name, picture, mod, structure, the button to the map and the quest |
| Danger Scanner 1 | Level, health, armor, attack |
| Danger Scanner 2 | How to fight it, and what more players change |
| Danger Scanner 3 | Everything it drops, with "???" instead of chances and amounts |
| Danger Scanner 4 (Grand Scanner) | The exact chances and amounts |

- If a boss has several structures, the best scanner you have used on any of them counts. What you have unlocked stays.
- A victory shows everything, also one from before you turned this on.
- A boss without a structure, or one that was summoned somewhere else, shows up if it is in range of your danger scanner when you meet it. Just meeting it is not enough.
- Below ground and in the Nether only Danger Scanner 3 and better work, unless you have changed that in the config of Journeyscope. Where it matters, the page names the right one.
- The search doesn't find bosses you don't know, and the server doesn't even send their names. Real drops never change. In creative mode, and for operators with the view of loot tables, everything is open.
- `/journeyscope reset` takes back what came from scanners, victories stay.

A short line above the hotbar tells you when you have unlocked something. Every player can turn it off.

<!-- Later: structures as a third section. Will be described once they are settled. -->

## Configuration

In the game: **Mods, Lexiscope, Config**, or the small button with the palette on the screen. Every value of both config files is there: the styles with a small picture of each, the screen, the bookmark with a preview, and what players have to unlock. A change is valid right away. *Done* keeps it, *Cancel* and Esc take it back, *Defaults* resets the page you see. What you can't change right now is gray and says why: the options of the server can only be changed in your own world while it is not open to LAN, and with Gearscope the style, the GUI scale and the button come from there. Your own choice stays for the time without it.

**The bookmark** sits at the left edge of the inventory, also in creative mode. Below the mouse it slides out and shows its name. It is gone while the recipe book is open, it goes below small buttons and bookmarks of other mods, and JEI, EMI and REI keep their lists off it. If such a list leaves little room, only a part of the name slides out.

The same values are in `config/lexiscope-client.toml`, so modpacks can ship them:

| Option | Default | Meaning |
|---|---|---|
| `screen.autoScale` | `true` | Lower the GUI scale while Lexiscope is open if it doesn't fit into the window |
| `screen.style` | `lexiscope:original` | The style: `lexiscope:original`, `lexiscope:hudscope`, `lexiscope:vanilla`, `lexiscope:ashen` or one of a resource pack. If it is missing, the original one is used and the value stays |
| `screen.showStyleButton` | `true` | Show the small button for the styles on the screen |
| `screen.unlockMessages` | `true` | Show a short line when a kill or a scanner has unlocked something |
| `bookmark.show` | `true` | Show the bookmark at the inventory |
| `bookmark.height` | `7` | How far it is below the upper edge of the inventory, 0 to 138 |

The key is in the controls of the game.

The server has two options, in `config/lexiscope-server.toml`. Changes are valid within a second, also while the server runs:

| Option | Default | Meaning |
|---|---|---|
| `unlocking.mobs` | `OPEN` | `OPEN` shows everything about normal mobs right away, `KILLS` lets players unlock it |
| `unlocking.bosses` | `OPEN` | `OPEN` shows everything about bosses right away, `SCANNER` lets players unlock them with the scanners of Journeyscope. Without Journeyscope or with its scanners turned off it is the same as `OPEN`, and the log says so |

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
| `lexiscope:hostile`, `lexiscope:animals`, `lexiscope:water` | Moves a normal mob into this group. With several, the first one counts |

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
| `location`, `locations` | Where it is, instead of what Lexiscope finds: one place or a list of them: `structure` and `biome` with an `id`, `natural` or `summoned`, each with an optional `dimension`. An empty list means that the mob never appears by itself |
| `more_locations` | The same as a list, but in addition to what Lexiscope finds. For structures whose spawners are built by code |
| `base_attributes` | Values the mob only gets when it appears, as a number or as `min` and `max`. Any attribute id works, `max_health` is short for `minecraft:generic.max_health` |
| `by_difficulty` | For mobs whose values depend on the difficulty of the world when they appear: factors for `easy`, `normal` and `hard`, for example `{ "normal": { "max_health": 1.25 }, "hard": { "max_health": 1.5 } }` |
| `hits` | For mobs whose hits are not simply their attack damage, a list with one entry for every kind of hit: `times` the attack damage and `plus` something (numbers, or `min` and `max`). `attack_damage` is the attack damage of a small or young one, `"whole": true` cuts off the decimals. With `"times": 0` the damage is fixed. Unlike `attack_damage` in `base_attributes`, bonuses of other mods are counted in correctly |
| `hidden` | `true` leaves the mob out |
| `loot_tables` | More tables that belong to the boss, for example the chest it leaves behind. They add to its own table |
| `only_own_loot` | `true` for a mob that rolls its table by itself without the game noticing. It then drops nothing it wears and nothing that scripts add to dying mobs |
| `scripted_loot` | `true` if a script of your pack has found a way to a mob with `only_own_loot`. What `drop_sources` give and the Power Level then count anyway |
| `late_loot` | `true` if the loot only comes long after the death. The game then no longer knows who it was, so what needs a killer does not count |
| `extra_drops` | Items that are in no table because code gives them, like the nether star: a list of `item`, `chance` (1 if missing), `count` (a number or `min` and `max`), `note`, a few words or a translation key, and `equipment`. With the chance 0 it shows without a number, for what never comes in a usual kill. `"equipment": "always"` or `"sometimes"` marks what the mob wears or holds, the chance is then the one in a kill. It replaces what Lexiscope finds itself for this item |
| `accepted` | What `/lexiscope check` should not complain about, for example `["empty_table"]`. The words are in its file |
| `model` | Corrects the picture: `scale` (1 is normal), `offset` as `[right, up]` in blocks, and `rotation` in degrees |

This one puts a boss into a structure and names two items that only its code gives:

```json
{
  "entity": "mymod:sky_knight",
  "tier": 3,
  "dimension": "minecraft:the_end",
  "location": { "type": "structure", "id": "mymod:sky_castle" },
  "base_attributes": { "max_health": 450 },
  "loot_tables": ["mymod:chests/sky_castle_treasure"],
  "extra_drops": [
    { "item": "mymod:sky_sword", "chance": 0.085, "equipment": "always" },
    { "item": "mymod:sky_gem", "count": { "min": 1, "max": 3 }, "note": "Only on hard" }
  ],
  "model": { "scale": 0.8, "offset": [0, 0.5] }
}
```

`quests` is only needed for the few quests Lexiscope can't find by itself, see [Quests](#quests). Boss files of Boss Checklist Additions work without changes in the new folder.

Tags look like all tags of the game, for example `data/lexiscope/tags/entity_type/tier_3.json`:

```json
{ "values": ["minecraft:warden", { "id": "mymod:sky_knight", "required": false }] }
```

**Resource packs** can change texts and looks. Texts belong in `assets/lexiscope/lang/<language>.json` of the pack, only there they also replace the ones Lexiscope already has:

| What | Where |
|---|---|
| "How to fight it" | language key `lexiscope.fight.<namespace>.<mob>`, for example `lexiscope.fight.minecraft.wither` |
| Names of structures and dimensions | `lexiscope.structure.<namespace>.<name>` or `structure.<namespace>.<name>`, `lexiscope.dimension.<namespace>.<name>` |
| Pictures of the dimensions in the filter | `assets/<namespace>/lexiscope/dimension_icons.json`, for example `{ "minecraft:the_end": "minecraft:end_stone" }` |
| Styles of the screen: background, colors, fonts and places | `assets/<namespace>/lexiscope/styles/<name>.json`, see below |

**A style of your own** shows up in the choice on its own. This one is `assets/mypack/lexiscope/styles/night.json`:

```json
{
  "name": "Night",
  "description": "Dark blue buttons",
  "order": 50,
  "background": { "texture": "mypack:textures/gui/night.png", "width": 1440, "height": 810, "filter": "linear" },
  "areas": { "numbers": [760, 66, 82, 344] },
  "colors": { "button_fill": "#102030", "button_border": "#4060A0", "selected_fill": "#80B0FF" }
}
```

- Whatever is missing or wrong comes from the original style, the log names what is wrong. All keys are in [`original.json`](common/src/main/resources/assets/lexiscope/lexiscope/styles/original.json). `name` and `description` can be translation keys.
- The picture always fills 480 x 270 GUI pixels. `areas` (`[left, top, width, height]`) and `pedestal` (`[x, y]`, where the feet of the model stand) are counted in pixels of the picture. `"filter": "nearest"` keeps pixel art sharp, `"linear"` is for painted pictures.
- Colors are `#RRGGBB` or `#AARRGGBB`. Text straight on the background (`panel_`, `leather_`, `page_`) and text in buttons have colors of their own, so a bright background works as well.
- A file with the name of a built-in style, like `assets/lexiscope/lexiscope/styles/hudscope.json`, only changes what it contains.
- A file that is broken is left out. If the chosen style is gone, the original one is used until it is back.

**Lines for "Chance per kill":** they are up to your pack. Lexiscope only brings its own ones for the loot of other mods, see [Mod compatibility](#mod-compatibility). One file per line in `data/<namespace>/lexiscope/drop_rows/`. The line shows for every boss or mob that rolls this table, and the chance comes from there, so you never write it twice.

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

`name`, `note` and the names of filters can be translation keys or plain text. `name` is required, and either `table` or `items`, a list of ids and tags: then the line collects every pool that only has such items. With `"rare": true` the line belongs to the last step if players unlock mobs by kills. Seven lines fit on the page, a click on "+3 more" shows the rest. `"needs_mod": "somemod"` works in all of these files and skips them without this mod.

**Loot for several bosses**, for example a whole tier: `data/<namespace>/lexiscope/drop_sources/<name>.json`. Lexiscope only shows this table, rolling it is up to your pack.

```json
{
  "entities": "#lexiscope:tier_3",
  "table": "mypack:boss/tier_3",
  "miniboss_table": "mypack:boss/tier_3_mini"
}
```

**Special entries** stand for several mobs, for example for all elites of a mod: `data/<namespace>/lexiscope/groups/<name>.json`.

```json
{
  "name": "Elite mobs",
  "mod": "My Pack",
  "model": "minecraft:wither_skeleton",
  "members": "#minecraft:undead",
  "marker": { "persistent_data": "mymod.elite" },
  "about": "They appear instead of a normal undead mob.",
  "own_drops": "Whatever the mob itself drops, plus the gear it wears.",
  "rule_source": "elite",
  "steps": [1, 2, 5, 10]
}
```

`model` is the mob that is shown. `members` are ids or tags, and `marker` tells which of them count: `persistent_data` is a name in the data mods keep on a mob, `tag` one from `/tag`, `saved_data` a name in everything the game saves about it. Either `members` or `marker` is required. All texts can be translation keys. A kill counts for the mob itself and for the special entry.

**Rules for loot that a script gives to all hostile mobs:** `data/<namespace>/lexiscope/drop_rules/<name>.json`. Lexiscope only shows them, one line for each row.

```json
{
  "rows": [
    { "id": "gear", "name": "RPG gear", "icon": "minecraft:golden_axe", "order": 10, "chance": { "normal": 0.005, "elite": 0.01 }, "pools": [{ "tag": "mypack:gear" }] },
    { "id": "crystal", "name": "Crystal", "order": 20, "rare": true, "chance": { "normal": 0.00008 }, "from_level": 50, "table": "mypack:crystal" },
    { "id": "flask", "name": "Flask", "order": 30, "places": [{ "dimension": "minecraft:the_nether", "table": "mypack:flask", "chance": 0.1 }] },
    { "id": "dungeon", "name": "Dungeon loot", "order": 40, "where": "only in dungeons" }
  ],
  "dungeon": [
    { "structures": "#mypack:hard_dungeons", "table": "mypack:hard", "chance": 0.02 }
  ]
}
```

| Field | Meaning |
|---|---|
| `chance` | For every source: `normal` is every hostile mob that is no boss, `boss` and `miniboss` are bosses, the others are the `rule_source` of special entries. `chance_of` takes the chances of another row |
| `table` or `pools` | What can come: a loot table, or tags whose items are equally likely. With several pools, `"pick": "item"` means that all items of all of them are equally likely, `"pick": "pool"` that first a pool is chosen by its `weight`. `without` leaves items out |
| `kinds` | Like `pools` with `"pick": "pool"`, for example weapons, armor and jewelry, each with `tag`, `weight` and `max`, the best stage there is of it |
| `stage` | What `%s` in the names of tables and tags stands for: `by_level` like `{ "1": 1, "25": 2 }`, `by_world_tier` like `[1, 1, 2, 3]` from no World Tier on, the better one counts. `one_lower` is the chance for one stage less |
| `world_tier` | `true` multiplies the chance with the number for the World Tier in `world_tier_factor` of the file, like `[1, 1, 1.25, 1.5, 2, 2.5]` |
| `one_of_chest` | `true` if the script opens the table like a chest and takes one stack of it |
| `places` | Only there, each with `structures`, `biomes` or `dimension`, a `table` and a `chance`. The first one that fits counts. `sources` says who has the row, `normal` if it is missing |
| `where` | A few words for everybody who is somewhere else. Without them Lexiscope names the place itself |
| `from_level`, `or_world_tier` | Only from this level of the mob on (Dynamic Difficulty), or from this World Tier on (Apotheosis, 1 is Haven and 5 is Pinnacle). Without these mods such rows show as "not here" |
| `name`, `icon`, `order`, `note`, `filters`, `rare` | As in `drop_rows`. Without a name the key `lexiscope.row.<namespace>.<id>` is used |

A row that can't be used only loses itself, and `/lexiscope check` names it. What the check finds can be accepted in such a file as well, for all mobs and for everything that belongs to none, for example `"accepted": ["too_many_rows", "unknown_modifier somemod:name"]`.

**The Power Level** of Dungeon Difficulty, if a script of your pack sets it on everything that drops. The highest number counts, and it shows next to the tier of a boss or behind "Here:" for other mobs:

```json
{
  "power_level": {
    "by_level": { "1": 1, "20": 2, "40": 3 },
    "at_least": ["world_tier", "zone"],
    "bosses": { "by_tier": { "3": 4, "6": { "min": 7, "max": 8 } }, "at_least": [{ "of": "world_tier", "plus": 1 }] }
  }
}
```

The same file can tell Lexiscope that a script gives bosses more health for every player on the server: `"boss_health": { "per_player": 0.05, "most_players": 5, "modifier": "mypack:boss_health" }`. `modifier` is the id of the attribute modifier the script uses, so the bonus is not counted twice. Lexiscope only shows it, the script has to do it.

**Steps for unlocking by kills:** `data/<namespace>/lexiscope/steps/<name>.json`, for example `{ "hostile": [1, 20, 50, 100], "animals": [1, 5] }`. The groups are `hostile`, `animals`, `water` and `special`. The numbers stand for strength, own drops, common lines and rare lines. With fewer than four, the last one counts for the rest.

**Steps for unlocking by scanners** are in the same files, under `bosses`. These are the usual ones, and a file only needs the numbers it changes:

```json
{
  "bosses": { "appears": 1, "strength": 1, "more_players": 2, "fight": 2, "drops": 3, "chances": 4 }
}
```

`appears` is the tier of the structure scanner (1 to 4), everything else the one of the danger scanner. With 0 it is there as soon as the boss is. Which danger scanners work below ground and in the Nether comes from the config of Journeyscope. Which structures and biomes are below ground is in the tags `lexiscope:below_ground` (`data/lexiscope/tags/worldgen/structure/` and `biome/`).

## Mod compatibility

All of them are optional. If one is missing or its version doesn't fit, only this part is missing, the log says so in one line, and the game starts as usual.

| Mod | Tested version | What Lexiscope shows |
|---|---|---|
| Dynamic Difficulty | 1.3.8 | The level of a mob or boss and what it adds to health, armor and damage |
| Dungeon Difficulty | 3.9.2 | The bonus of dungeons and dimensions and the one for more players. Also works with Dungeon Difficulty Addition 2.6.0 |
| Apotheosis | 8.9.1 | The bonus of your World Tier, and what elites and invaders have at least. Gems, gear with affixes, and what elites and invaders drop |
| Loot Integrations | 4.9 | How many items come from which pool, and everything that can be in it |
| RPG Series (Spell Engine) | 1.10.9 | Its weapons, armor and jewelry as one line |
| Flaskborne | 0.3.1 | Flasks, shards and affix templates |
| Brutal Bosses, Renegades | 8.7, 0.1.0 | Entries of their own with everything they can wear |
| Bosses of Mass Destruction | 1.3.3 | The death chests of Gauntlet and Obsidilith, and the Soul Star |
| Advanced Loot Info | 3.1.0 | JEI also names the bosses that get an item from the files of a data pack |
| Journeyscope | 0.3.0 | The button to the map, and unlocking bosses and mobs with its scanners |
| Gearscope | 0.7.0 | A button in its window opens Lexiscope, Esc leads back. Its style and its "Fit to Window" count for both, and nothing jumps in between |
| FTB Quests | 2101.1.42 | The tab with the quest of a boss or mob, and a button that opens it in the quest book |
| JEI | 19.76 | A click on an item opens its recipes, and the keys of JEI work on it. Esc leads back to the same place. Its lists stay off the bookmark at the inventory |
| EMI, REI | 1.1.24, 16.0.799 | Their lists stay off the bookmark as well |

Elites, Invaders, Brutal Bosses and Renegades have special entries that only show if the mod is there. Loot modifiers of NeoForge are read as well (`neoforge:add_table`). If a mod has a kind of its own, Lexiscope shows the item or table it names without a number, and never guesses one. Dynamic Difficulty adds its level-up items to the drops.

Lexiscope has files with the place, the way to summon or wake them, and short tips for the bosses of these mods: L_Ender's Cataclysm, Mowzie's Mobs, Bosses of Mass Destruction, Alex's Mobs, Remnant Bosses, Loot & Explore, Deeper and Darker, and Friends & Foes. They have no tier, because that is up to your pack. A data pack always wins over them.

With Apothic Attributes, about five of a hundred hits of a mob are critical. Lexiscope shows the damage without that.

### Quests

With FTB Quests you have nothing to set up: a quest with a kill task for exactly this boss or mob belongs to it. Tasks for a whole entity tag, like "any tier 1 boss", don't count. For a quest that asks for something else, for example to pass a trial of the boss, put its id into the file of the mob:

```json
{ "entity": "mowziesmobs:sculptor", "quests": ["05E56AB034E9FAA1"] }
```

- If the quest book has one of these ids, only they count for this mob. To see the id of a quest, hold Ctrl and Shift over it in the quest book.
- With several quests, an open one that can't be repeated comes first, otherwise the first one of the book.
- Hidden quests only show once the quest book shows them, and until then they don't count in "1 of 7 quests done" either. If the book keeps tasks and rewards secret until a quest can start, Lexiscope does as well.
- Changes in the quest book are there right away, also while the screen is open. Without FTB Quests, on a server without it, with an empty book, and while the book is locked or its window is turned off, there is no tab.
- While bosses have to be found with scanners, the page of an unknown boss says what is missing instead of its quest, and nothing gives away which boss it is.

### For other mods

Two small classes in `com.drehverschluss.lexiscope.api`, both only for the client:

- `LexiscopeModButtons.register(...)` adds a small button next to the model, below the palette. You say when it is there, draw its icon, and get the click. Without any there is nothing to see.
- `LexiscopeClientApi.openPage(EntityType)` opens the page of a mob or boss, and Esc leads back to your screen. `hasPage` tells before if there is one. Both answer `false` for a boss the player has not found yet, exactly like for a mob without a page, so your mod can't give anything away by accident.

## Project layout

The project uses the MultiLoader layout: shared code in `common`, loader-specific code in one module per loader. For now there is only a NeoForge module.

| Module | Content |
|---|---|
| `common` | Shared code and all resources (language files, icon, tags and files for vanilla mobs). Compiles against vanilla Minecraft only, no loader classes. `data/` reads the files, `codex/` finds bosses and mobs, `strength/` calculates values, `places/` knows where to find them, `progress/` counts kills and fights, `learn/` watches real fights, `network/` has the packets, `server/` and `client/` keep what each side knows, `scan/` is the way to a mod with scanners and a map, `drops/` calculates drops and checks loot tables, `client/screen/` draws the screen, `client/ui/` has its parts that know nothing about bosses and mobs, `client/style/` reads the styles, `client/config/` is the settings screen all my mods share, `api/` is for other mods, `platform/` holds the service interfaces for everything that differs between loaders |
| `neoforge` | The `@Mod` entry points (`LexiscopeNeoForge`, `LexiscopeNeoForgeClient`), the NeoForge implementations of the services and `neoforge.mods.toml`. `src/gametest` has the fixed tests, they are never part of the jar |
| `buildSrc` | Shared Gradle setup of the modules (`multiloader-common`, `multiloader-loader`) |

## Development

Requires Java 21. Gradle 9.2.1 (wrapper), ModDevGradle, NeoForge 21.1.

- No local jars are needed to build or run.
- For the dev runs, every jar in `libs/test/` (git-ignored) is added via `localRuntime`. Put the mod jars you want to test with there.
- The mods Lexiscope connects with are only needed to compile (`compileOnly`) and come from their Maven repositories. They are never part of the jar. Journeyscope and Gearscope come from their projects next to this one, and without these `neoforge/src/journeyscope` and `neoforge/src/gearscope` have the outside of their classes. Each of them has one class in `neoforge/.../compat/`, and `Connections` is the only place that loads them.

```
./gradlew build                  # jar in neoforge/build/libs (lexiscope-neoforge-<version>+1.21.1.jar)
./gradlew :neoforge:runClient    # dev client (game directory run/)
./gradlew :neoforge:runServer    # dev dedicated server (game directory run/, accept the EULA in run/eula.txt)
```

### Testing

1. `./gradlew :neoforge:runGameTestServer` runs all fixed tests without a window (about 30 seconds). One of them lets every vanilla mob really appear 60 times and compares health, armor and damage with what Lexiscope shows. Another one rolls the loot table of every mob in all its sizes and colors 20,000 times and compares it with the calculated chances. A third one lets every vanilla mob appear and really die, and compares everything it drops, also its equipment. The contrast of every text in all four styles is calculated as well, at the worst spot of the picture behind it. `-Plexiscope.kills=20000` lets them die more often, `-Plexiscope.only=drops` only runs the tests whose name begins like that, and `-Plexiscope.files=<folder>` also reads all boss files of Boss Checklist Additions in that folder. With `-Plexiscope.mods=<folders>` the jars of these folders in `libs/` are loaded as well, then `-Plexiscope.only=compat` compares the calculated values with real mobs in the Overworld, the Nether and dungeons, for several World Tiers and for one and two players. With loot mods, `-Plexiscope.only=loot` compares the drops of mobs and bosses, `groups` the special entries, and `world` lets bosses die in the world with their animations and chests. All other tests expect plain Minecraft.
2. `runServer` starts up to "Done", the log says how many bosses and mobs were found. Then try `/lexiscope list`.
3. `runClient`: open a world and press N.

## License and credits

MIT, see [LICENSE](LICENSE).

- The project is based on the [MultiLoader Template](https://github.com/jaredlll08/MultiLoader-Template) by Jared (CC0-1.0).
- The screen uses the pixel font [Jersey](https://github.com/scfried/soft-type-jersey) by the Soft Type Project Authors, under the SIL Open Font License 1.1. I only adjusted the files so that every dot is exactly one pixel in the game. The license is in the jar (`licenses/Jersey-OFL.txt`).
- The pictures of the styles are my own work, they belong to the ones of my mod [Gearscope](https://github.com/Drehverschluss/Gearscope). The painted parts (stone niche, the scroll of Ashen) were made with Dream Lab. The Ashen style is inspired by the resource pack Ashen 16x by Aim__Boot: only its colors and the way its containers are built served as a model, no file of it is used.
- Everything else, also for the files about bosses of other mods: [CREDITS.md](CREDITS.md).
- Bug reports and suggestions: [issue tracker](https://github.com/Drehverschluss/Lexiscope/issues).
