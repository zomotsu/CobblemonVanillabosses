# Cobblemon: Vanilla Bosses

**Fight Minecraft's bosses in turn-based Cobblemon battles.**

The Wither, the Warden, the Ender Dragon and the Elder Guardian can be challenged with your Pokémon team instead of a
sword. Each boss has its own types, ability and moves, and its level follows your party. Win the battle and the boss
dies as usual, with its normal drops (the Ender Dragon also opens the exit portal).

For Minecraft 1.21.1 on NeoForge.

## Features

- **Four bosses as battle opponents:**

  | Boss | Types |
  |---|---|
  | Wither | Dark / Ghost |
  | Warden | Dark / Ground |
  | Ender Dragon | Dragon / Psychic |
  | Elder Guardian | Water / Psychic |

- **Starting a battle:** right-click the boss, or aim at it and send out a Pokémon with Cobblemon's send-out key. An
  optional setting starts the battle on its own when you come close.
- **Fair fights:** the boss cannot be caught, the End Crystals don't heal the Dragon mid-battle, and the Wither must
  finish its summoning first. If you flee or lose, the boss heals back (configurable) and you can try again after a
  short cooldown.
- **Configurable bosses:** types, ability, moves, minimum level, level offset from your party and HP multiplier, in
  `config/cobblemon_vanilla_bosses_battles.json`. Changes apply without restarting the game.
- **Cobblemon Raid Dens support (optional):** every boss gets its own raid and raid crystals in the world: Wither in
  Plains, Warden in the Deep Dark, Elder Guardian in Deep Ocean, and one Ender Dragon crystal on the main End island.
  Beating the Ender Dragon raid can open the End exit portal.

## Requirements

| Mod | Version | |
|---|---|---|
| Minecraft | 1.21.1 | required |
| NeoForge | 21.1.267+ | required |
| Kotlin for Forge | 5.x | required |
| Cobblemon | 1.8.4 up to 1.9 | required |
| Cobblemon Raid Dens | 0.14+ | optional |

Needed on both the server and the clients.

## Configuration

- `config/cobblemon_vanilla_bosses-common.toml`: which bosses can be fought in the world, auto-start and its radius,
  healing on flee, the re-challenge cooldown, the level cap, and the Raid Dens settings (which raids exist, crystal
  spawn chances, whether bosses join the general Tier 6/7 raid pool).
- `config/cobblemon_vanilla_bosses_battles.json`: the battle stats of each boss (see above).

## Building

Java 21.

```
./gradlew build   # mod jar in build/libs
```

## License

MIT © 2026 Zomotsu, see [`LICENSE`](LICENSE).

Cobblemon: Vanilla Bosses is an independent fan project; it is not affiliated with or endorsed by Mojang, the
Cobblemon team or the authors of Cobblemon Raid Dens.
