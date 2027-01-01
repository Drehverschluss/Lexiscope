# Changelog

## 0.1.0 (unreleased)

### Added
- Finds all bosses and mobs on its own, also those of other mods. Bosses are recognized by tags or by their boss bar, all other mobs are sorted into hostile, animals and water.
- Reads health, armor, armor toughness and attack damage from a mob that only exists in memory. Values that are rolled when a mob appears show as a range, and mobs without a real attack value show how they fight.
- Tags and data pack files to change every boss and mob: tier, miniboss, hidden, dimension, values and kind of attack. Boss files of Boss Checklist Additions can be read without changes.
- Files for the vanilla mobs whose values are rolled or whose attack is not close combat.
- The server sends the list to every client that has Lexiscope, details only on request. Joining works even if only one side has it.
- `/lexiscope list [bosses|mobs]` and `/lexiscope info <mob>` for operators.
