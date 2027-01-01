# Credits

## Lexiscope

Lexiscope by Drehverschluss, licensed under the [MIT License](LICENSE).

## Files for the bosses of other mods

- The boss files of [Boss Checklist](https://www.curseforge.com/minecraft/mc-mods/boss-checklist) by yori3o (MIT) and of its addon Boss Checklist Additions were my starting point for which bosses to cover and what to look up. Every place and every way to summon a boss was then checked in the mod itself.
- All texts about bosses and how to fight them are written by me. No text, picture, model or other file of these mods is part of Lexiscope, only the ids of their mobs, structures and biomes.

## Mods Lexiscope works with (not bundled)

All of them are optional and only touched when they are installed. No code of these mods is copied or bundled, and Lexiscope is not made by or affiliated with their authors.

| Mod | What Lexiscope uses |
|---|---|
| Dynamic Difficulty | reads the level and the bonuses of a mob (`compileOnly`) |
| Dungeon Difficulty | asks it for the bonuses of a place (`compileOnly`) |
| Apotheosis, Apothic Attributes, Placebo | reads the World Tier of a player and its bonuses, and its loaded gems, affix gear, elites and invaders (`compileOnly`) |
| Loot Integrations, Spell Engine (RPG Series) | reads their data files |
| Flaskborne, Brutal Bosses, Renegades, Bosses of Mass Destruction | reads their loaded rules and equipment by name |
| Advanced Loot Info | gives it the loot tables of bosses (`compileOnly`, only its API) |
| JEI | opens its recipe window (`compileOnly`, only its API) |
| Fzzy Config, Tiny Config | only needed to compile against the mods above |

## Assets

- The screen uses the pixel font [Jersey](https://github.com/scfried/soft-type-jersey) by the Soft Type Project Authors, under the SIL Open Font License 1.1. The license is in the jar (`licenses/Jersey-OFL.txt`).
- The pictures of the styles are my own work. The painted parts were made with Dream Lab. The Ashen style is inspired by the resource pack Ashen 16x by Aim__Boot, no file of it is used.

## Project template

The project is based on the [MultiLoader Template](https://github.com/jaredlll08/MultiLoader-Template) by Jared (CC0-1.0).
