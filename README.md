<p align="center">
  <img src="common/src/main/resources/lexiscope.png" alt="Lexiscope" width="160">
</p>

<h1 align="center">Lexiscope – Boss &amp; Mob Codex</h1>

<p align="center">
  <img alt="Minecraft 1.21.1" src="https://img.shields.io/badge/Minecraft-1.21.1-5b8731">
  <img alt="NeoForge" src="https://img.shields.io/badge/NeoForge-21.1-e68c37">
  <img alt="License MIT" src="https://img.shields.io/badge/License-MIT-blue">
</p>

> **Work in progress.** Lexiscope is in early development. The current version is only the project base: it loads, but there is no codex yet. Everything marked as *planned* below describes where I am taking it, not what it does today.

Lexiscope is a NeoForge mod for Minecraft 1.21.1 (Java 21). The goal: an in-game codex for every boss and mob. One screen shows how strong they are, where to find them, what they drop and how far you have come, and modded mobs show up on their own.

> **Client & Server.** The screen is on the client, but the values, drops and your progress come from the server, so Lexiscope belongs on the server and on every client. In singleplayer, one installation is enough.
>
> **Joining should always work** (*planned*, there is no networking yet). If only the server or only the client has Lexiscope, you should still be able to join. If the server doesn't have it, the screen will tell you instead of staying empty.

## Screenshots

<!-- Screenshots will be added later. -->

## How it works

All planned, none of this is in the current version yet:

- **Found automatically** (*planned*): Lexiscope finds bosses and mobs on its own, including those from other mods. There is no fixed list of supported mods.
- **Real values** (*planned*): the server creates a mob in memory only, reads its health, armor and damage, and throws it away again. It never appears in your world.
- **Real drops** (*planned*): chances are read from the loot tables. No kills or drops are simulated.

<!-- Technical details (network, data format, progress) will be added later. -->

## Installation

1. Install NeoForge `21.1.265` or newer for Minecraft `1.21.1`.
2. Put `lexiscope-neoforge-<version>+1.21.1.jar` into the `mods` folder of the **server and of every client**.

Lexiscope needs no other mods.

## What it does

Planned building blocks (none of this is in the current version yet):

- **Bosses** (*planned*): a 3D model, strength, where to find them and how to fight them.
- **Mobs** (*planned*): the same for normal mobs, with values and drops for the place you are in.
- **Drops** (*planned*): see at a glance why a boss is worth fighting.
- **Your progress** (*planned*): kills, deaths and your best attempt, counted for each player.
- **Everything visible or unlocked step by step** (*planned*): by default every entry is open right away. If you prefer, entries can be unlocked by playing instead.
- **Styles** (*planned*): four built-in looks for the screen.

<!-- Later: structures as a third section, map button, quests. Will be described once they are settled. -->

## Configuration

<!-- Will be added later. -->

There is no config yet.

## Data-driven customization

<!-- Will be added later (planned: data pack files and tags for bosses, mobs and drops). -->

Nothing yet. The plan is that packs can change every entry with a data pack.

## Mod compatibility

<!-- Tested mods and versions will be added later. -->

There are no integrations yet. Other mods will always be optional.

## Project layout

The project uses the MultiLoader layout: shared code in `common`, loader-specific code in one module per loader. For now there is only a NeoForge module.

| Module | Content |
|---|---|
| `common` | Shared code and all resources (language files, icon). Compiles against vanilla Minecraft only, no loader classes. `platform/` holds the service interfaces for everything that differs between loaders |
| `neoforge` | The `@Mod` entry points (`LexiscopeNeoForge`, `LexiscopeNeoForgeClient`), the NeoForge implementations of the services and `neoforge.mods.toml` |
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

<!-- Testing steps will be added later. -->

1. `runServer` starts up to "Done" with Lexiscope in the mod list.
2. `runClient` starts up to the main menu with Lexiscope in the mod list.

## License and credits

MIT, see [LICENSE](LICENSE).

- The project is based on the [MultiLoader Template](https://github.com/jaredlll08/MultiLoader-Template) by Jared (CC0-1.0).
- Bug reports and suggestions: [issue tracker](https://github.com/Drehverschluss/Lexiscope/issues).
