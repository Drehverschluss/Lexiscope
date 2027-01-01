# Changelog

## 0.1.0 (unreleased)

### Added
- Finds all bosses and mobs on its own, also those of other mods. Bosses are recognized by tags or by their boss bar, all other mobs are sorted into hostile, animals and water.
- Reads health, armor, armor toughness and attack damage from a mob that only exists in memory. Values that are rolled when a mob appears show as a range, and mobs without a real attack value show how they fight.
- Tags and data pack files to change every boss and mob: tier, miniboss, hidden, dimension, values and kind of attack. Boss files of Boss Checklist Additions can be read without changes.
- Files for the vanilla mobs whose values are rolled or whose attack is not close combat.
- The server sends the list to every client that has Lexiscope, details only on request. Joining works even if only one side has it.
- Knows where to find mobs: from data packs, from its own files, from the spawn lists of biomes and structures, and from the building parts of structures. The search runs in the background and its result is kept with the world. The structure of a boss nobody knows a place for is learned at the first meeting.
- A screen for bosses, opened with N or a button in the inventory: a list with search and filters, a turning 3D model, strength, where to find the boss, how to fight it, and your kills, deaths and best attempt. It has its own small pixel font that is sharp at every GUI scale, and it lowers the scale for as long as it is open if the window is too small.
- Short tips for the four vanilla bosses. Resource packs can add texts for others.
- The button in the inventory can be moved or switched off in the game, with a preview, or in `config/lexiscope-client.toml`.
- Four styles for the screen: Original, Hudscope, Vanilla and Ashen. Switched with a small button on the screen or in the settings, valid right away, and the button can be hidden. Resource packs can change them or add their own.
- Icons for dimensions that resource packs can change.
- Counts the progress of every player in the world: kills, deaths, and for bosses victories and the best attempt. Everybody who has hurt a boss gets the victory, also through a companion. Existing worlds start with the statistics of Minecraft.
- Recognizes a boss by its boss bar in a fight, for the whole world from then on.
- Notices when another mod makes a mob stronger or weaker when it appears, and adjusts the values after the meeting. Bonuses Lexiscope already knows are not counted twice.
- Mobs that fight up close and in another way, like blazes, show both.
- Drops: the chance and amount of every item, calculated from the loot tables without simulating anything. What only this boss has comes first, with the items that can be made of it. Items show without a number if a condition is not surely understood.
- Data packs can add lines like "Upgrade crystal" with the chance for a whole group of items, give loot tables to several bosses at once, and name drops that are in no table. The nether star and the dragon egg are built in.
- A view of the loot tables behind all drops for operators and players in creative mode, with ids, weights, chances and mistakes.
- `/lexiscope check` looks for mistakes in the drops of all bosses and writes them into a file.
- A second list for all normal mobs, with a filter for hostile mobs, animals, water and special entries. It remembers its filter, search, place and selected entry, and the screen opens with the list you used last.
- Drops of normal mobs for the place you are in. What doesn't drop there stays in gray, with the reason, like "Only in The Nether". Other known conditions are written out as well, like "If a skeleton kills it".
- Items with the same name that only come one at a time share a line, like the music discs of a creeper.
- Drops that depend on the size or color of a mob: slimes, magma cubes and sheep.
- Equipment: what a mob wears or holds shows with its drops, with the exact chance if every one of them has it, and with a note if only some do. Also heads by charged creepers and other items only the code of the game gives.
- `more_locations` in data pack files adds places to the ones Lexiscope finds.
- A file of Lexiscope in the world that can't be read is kept instead of being overwritten.
- Special entries that stand for several mobs, with a counter of their own, from data packs.
- Rules in data packs for loot that a script or mod gives to all hostile mobs, with chances for different sources and places.
- Optional: players unlock strength and drops of normal mobs by kills, everybody alone. Off by default, in the new server config or with `/lexiscope unlocking`. The steps can be changed with data packs, and the server never sends what is still hidden.
- Tags that move a mob into another group: `lexiscope:hostile`, `lexiscope:animals`, `lexiscope:water`.
- Dynamic Difficulty: the level of every mob and boss in the list and on its page, and what it adds to health, armor and damage. Bosses are sorted by tier and then by level.
- Dungeon Difficulty: the bonus of dungeons and dimensions, and the one for more players. Also works with Dungeon Difficulty Addition.
- Apotheosis: the bonus of your own World Tier. Two players with different World Tiers see different values. Elites and invaders show what all of them have at least.
- Hover texts on health, armor and attack show where the value comes from, one line for each mod. The line "Here" also names the level, the dungeon and the World Tier.
- Files for 40 bosses and minibosses of L_Ender's Cataclysm, Mowzie's Mobs, Bosses of Mass Destruction, Alex's Mobs, Remnant Bosses, Loot & Explore, Deeper and Darker, and Friends & Foes: where they are, how to summon or wake them, and how to fight them.
- `hits` and `by_difficulty` in the files for mobs whose hits are not simply their attack damage or whose values depend on the difficulty, and `boss_health` in the rules for packs that give bosses more health in groups.
- Bosses stand clearly larger on the pedestal than all other mobs.
- `/lexiscope list [bosses|mobs]`, `/lexiscope info <mob>`, `/lexiscope progress reset <player> [mob]` and `/lexiscope progress set <player> <mob> <kills>` for operators.
