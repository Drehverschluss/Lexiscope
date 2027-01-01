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
- Style files and icons for dimensions, so resource packs can change how the screen looks.
- Counts the progress of every player in the world: kills, deaths, and for bosses victories and the best attempt. Everybody who has hurt a boss gets the victory, also through a companion. Existing worlds start with the statistics of Minecraft.
- Recognizes a boss by its boss bar in a fight, for the whole world from then on.
- Notices when another mod makes a mob stronger or weaker when it appears, and adjusts the values after the meeting.
- Mobs that fight up close and in another way, like blazes, show both.
- `/lexiscope list [bosses|mobs]`, `/lexiscope info <mob>` and `/lexiscope progress reset <player> [mob]` for operators.
