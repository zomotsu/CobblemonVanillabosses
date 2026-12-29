# Cobblemon: Vanilla Bosses

**Fight Minecraft's bosses in turn-based Cobblemon battles.**

The Wither, the Warden, the Ender Dragon and the Elder Guardian can be challenged with your Pokémon team instead of a
sword. Each boss has its own types, ability and moves, and its level follows your party. Win the battle and the boss
dies as usual, with its normal drops (the Ender Dragon also opens the exit portal).

For Minecraft 1.21.1 on NeoForge and Fabric.

| | |
|---|---|
| ![The Warden's finale](docs/warden_finale.gif) | ![The Wither's finale](docs/wither_finale.gif) |
| ![The Ender Dragon's finale](docs/dragon_finale.gif) | ![The Elder Guardian's finale](docs/guardian_finale.gif) |

## Features

- **Four bosses as battle opponents:**

  | Boss | Types |
  |---|---|
  | Wither | Dark / Ghost |
  | Warden | Dark / Ground |
  | Ender Dragon | Dragon / Psychic |
  | Elder Guardian | Water / Psychic |

- **Bosses challenge you:** when a boss hits you, it starts a Pokémon battle instead of hurting you. If you have no Pokémon, or fight the boss with weapons while no battle is possible, it hurts you as usual. Turn this off with `bossAttackStartsBattle`.
- **Battle scenes:** an End island lifts you up to the Ender Dragon in front of a huge moon, a bubble of small cubes surrounds you in a ruined temple near the Elder Guardian, a giant altar and blackstone towers rise around the Wither, an ancient city portal and ribs around the Warden. The arena falls apart as the boss loses health. All of it is gone after the battle, and your world stays as it was. Turn this off with `battleScenes`.
- **An animation for every move:** each of the 16 boss moves has its own body motion and effect that starts from the boss itself. Bosses also roar, breathe and flinch like Pokémon. Turn this off with `battleAnimations`.
- **A finale for every boss:** the Warden's heart bursts, the heads of the Wither go out one by one, the Dragon turns into a constellation, a column of bubbles carries the Elder Guardian away.
- **Starting a battle yourself:** right-click the boss, or aim at it and send out a Pokémon with Cobblemon's send-out key. An
  optional setting starts the battle on its own when you come close.
- **Fair fights:** the boss cannot be caught, the End Crystals don't heal the Dragon mid-battle, and the Wither must
  finish its summoning first. If you flee or lose, the boss heals back (configurable) and you can try again after a
  short cooldown.
- **Three difficulties:** Easy for a first team, Normal, and Hard for trained teams of level 100. The host picks one in the
  settings (`difficulty`); rewards and raids stay the same.
- **Configurable bosses:** types, ability, moves, minimum level, level offset from your party and HP multiplier, in
  `config/cobblemon_vanilla_bosses_battles.json`. Changes apply without restarting the game.
- **Cobblemon Raid Dens support (optional):** every boss gets its own raid and raid crystals in the world: Wither in
  Plains, Warden in the Deep Dark, Elder Guardian in Deep Ocean, and one Ender Dragon crystal on the main End island.
  Beating the Ender Dragon raid can open the End exit portal.
- **Hard raids (optional):** a switch per boss turns its crystals into a harder raid for one to four players: an arena of its own,
  three phases, a threat with an answer to it, three Pokémon per player and better loot. Off by default.

## Requirements

| Mod | Version | |
|---|---|---|
| Minecraft | 1.21.1 | required |
| NeoForge 21.1.267+ with Kotlin for Forge 5.x, **or** Fabric Loader 0.17.2+ with Fabric API and Fabric Language Kotlin | | required |
| Cobblemon | 1.8.4 up to 1.9 | required |
| Cobblemon Raid Dens | 0.14+ | optional |

Needed on both the server and the clients.

On Fabric the config uses Forge Config API Port, which is bundled inside the mod jar; Mod Menu shows the config
screen.

## Configuration

- `config/cobblemon_vanilla_bosses-common.toml`: which bosses can be fought in the world, the difficulty, auto-start and its radius,
  healing on flee, the re-challenge cooldown, the level cap, and the Raid Dens settings (which raids exist, crystal
  spawn chances, whether bosses join the general Tier 6/7 raid pool).
- `config/cobblemon_vanilla_bosses_battles.json`: the battle stats of each boss (see above).

  | Field | What it does |
  |---|---|
  | `primaryType`, `secondaryType` | the types of the boss; leave the second one empty (`""`) for a single type |
  | `ability` | its ability, for example `levitate` |
  | `moves` | up to four moves, for example `darkpulse` |
  | `hpMultiplier` | health: `1.0` is normal, `2.0` is twice as much |
  | `levelOffsetFromParty` | how many levels above the strongest Pokémon in the player's party |
  | `minLevel`, `maxLevel` | the level is never below or above these; `maxLevel: 0` means no limit of its own |
  | `fixedLevel` | always this level instead; `0` turns it off |
  | `raidLevel` | level in a Raid Dens raid; `0` leaves the level to Raid Dens |
  | `templateSpecies` | leave empty; advanced: a Pokémon species to take the battle data from |

## Building

Java 21.

```
./gradlew build                          # neoforge/build/libs and fabric/build/libs
./gradlew :neoforge:runGameTestServer    # game tests on NeoForge
./gradlew :fabric:prodGametest           # the same game tests on a production Fabric server with Cobblemon
./gradlew :fabric:prodGametestRaidDens   # the same, plus Cobblemon Raid Dens (and GeckoLib, Asymmetric Battles)
```

The code shared by both loaders is in `common/`; `neoforge/` and `fabric/` hold only the entry points and
loader-specific hooks. Cobblemon Raid Dens is not on Maven: put its jars in `references/mod-jars/`
(`cobblemonraiddens-neoforge-0.14.11+1.21.1.jar`, `cobblemonraiddens-fabric-0.14.11+1.21.1.jar`).

## Support

The mod is free. If you enjoy it, you can [support me on Ko-fi](https://ko-fi.com/zomotsu).

## License

MIT © 2026 Zomotsu, see [`LICENSE`](LICENSE).

Cobblemon: Vanilla Bosses is an independent fan project; it is not affiliated with or endorsed by Mojang, the
Cobblemon team or the authors of Cobblemon Raid Dens.
