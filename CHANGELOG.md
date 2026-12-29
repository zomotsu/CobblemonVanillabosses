# Changelog

## Cobblemon: Boss Battles 2.2.0

### Added
- **Hard raids for Cobblemon Raid Dens**, one switch per boss, off by default. With the switch on, every crystal of that boss leads to a harder raid for one to four players. Each player brings three Pokémon.
  - **Warden:** an ancient city. Answer the sonic blast with Protect or a switch.
  - **Wither:** a ruined fortress of souls. A physical move breaks its charged blow, and Protect stops it.
  - **Ender Dragon:** an island over the void. The dragon flies up out of reach, then dives: use Protect.
  - **Elder Guardian:** a drowned dome. Whoever hits it while its spikes are out gets hurt.
- Three phases in each: at 60% health the lights go out, the boss raises a shield and your boosts are gone; at 25% it rages, and you have five minutes left.
- Entrances, attacks and finales of the bosses now play in hard raids too, and the loot is better.

### Fixed
- A raid boss above level 100 could crash the server when the world was saved during the raid.

### Changed
- **The settings show the boss itself.** In a world, a panel on the left has a turning model of the boss with a health bar that grows with the difficulty, and explains the option under the pointer.
- Search in all settings at once: just start typing. Each section shows how many options you changed, and an arrow beside every changed option brings its default back.
- On and off are switches now, a button that opens another page has an arrow, and a button with several choices has a dot for each.
- Battles in the world and ordinary raids stay the same, and your settings are kept.

## Cobblemon: Boss Battles 2.1.0

### Added
- **Boss difficulty: Easy, Normal or Hard** (`difficulty` in the settings, Battle rules). The host picks it for the whole world, and it counts from the next battle. Rewards are the same, raids do not change, and Normal is the battle you know from 2.0.0.

  | | Easy | Normal | Hard |
  |---|---|---|---|
  | Health | 20% less | as in 2.0.0 | 75% more |
  | Level | 10 lower (Ender Dragon: 12) | as in 2.0.0 | 8 higher |
  | Lowest level | 5 | as in 2.0.0 | as in 2.0.0 |

  The numbers are applied on top of `cobblemon_vanilla_bosses_battles.json`; a boss with a `fixedLevel` keeps its level.
- **New settings screen.** Every option has an icon and a short line that says what it does right now, under clear headings. The chances of raid crystals are also shown in percent.

## Cobblemon: Boss Battles 2.0.0

### Added
- **Bosses challenge you themselves.** When a boss hits a player who has Pokémon (a Wither skull, the Warden's sonic boom, the Dragon's breath), a battle starts and the player is not hurt. While no battle is possible (the pause after fleeing or losing, all your Pokémon fainted), the boss does not hurt you either, unless you hit it with weapons. Players without Pokémon fight the bosses as in vanilla. The option `bossAttackStartsBattle` turns this off.
- **Every boss has its own battle scene in the world.** The light, the sky and the distance take on the mood of the boss. The arena answers hits and falls apart as the boss loses health. Everything disappears after the battle, and your world stays as it was. `battleScenes` turns it off.
  - **Ender Dragon:** an End island with obsidian spires rises under you, lifts you to the dragon, with a huge moon behind it, and brings you back down afterwards. If there is no room above you, the battle takes place on the ground.
  - **Elder Guardian:** you stand in a big air bubble made of small cubes that shimmers from violet to mint and ripples when a move lands (only you see it). A ruined temple with sea lanterns and corals rises around you.
  - **Wither:** a giant summoning altar rises behind it, with blackstone towers, skulls and soul fire around.
  - **Warden:** sculk spreads from it over the ground, the portal of an ancient city glows behind it, and giant ribs close over the battle.
- **Each of the 16 boss moves has its own animation.** The boss moves its own body, and the effect starts there: the Warden fires Boomburst from its chest, the heads of the Wither feed a black hole, the Elder Guardian shoots the crystals off its spikes, the Dragon breathes a serpent of light that coils around your Pokémon. Bosses also roar at the start, breathe between turns and flinch. The battle waits until the move lands; damage is the same as before. A move that misses flies past. The vanilla option "Particles" makes the effects lighter. `battleAnimations` turns this off.
- **Every boss has its own finale.** A defeated boss does not just fall over:
  - **Warden:** its heart tears out of its chest and bursts, and the arena falls with it.
  - **Wither:** its heads go out one by one, then it bursts into light and the clouds part.
  - **Ender Dragon:** it climbs to the moon for the last time and turns into a constellation, the moon splits in two.
  - **Elder Guardian:** its eye goes out, its spikes sink, and a column of bubbles carries its spirit away as your bubble pops.

  Loot, experience, advancements and the End portal are the same as before. Leaving the game during a finale does not lose the victory.
- When the battle starts, a Wither high above or far away comes down to the ground in front of you, and a Warden right against you steps back. If leaves, beams or pillars hide them, they move to where you see them best.
- Other mobs cannot hurt you while you battle a boss: a blaze or a guardian nearby no longer interferes.
- The beam of the Elder Guardian goes out when the battle starts.

### Changed
- **Longer, fairer boss battles in the world.** The bosses fell in a few hits, but also knocked out a Pokémon almost every turn. Now they have about twice the health and are closer in level to your party. The Elder Guardian is the easiest and the Ender Dragon the hardest; before, the Wither was harder than the Dragon.

  | Boss | Health multiplier | Levels above the party | Lowest level | Highest level |
  |---|---|---|---|---|
  | Elder Guardian | 1.0 → 2.2 | 8 → 5 | 55 → 50 | 108 → 105 |
  | Wither | 1.2 → 2.0 | 12 → 4 | 65 → 60 | 112 → 104 |
  | Warden | 1.15 → 2.0 | 18 → 8 | 75 → 65 | 118 → 108 |
  | Ender Dragon | 1.0 → 2.2 | 20 → 6 | 80 → 70 | 120 → 106 |

- The Wither in the world uses Aura Sphere instead of Nasty Plot, which doubled its strength in one turn. Its raid keeps Nasty Plot.
- The Elder Guardian has a fourth move, Power Gem, in the world and in its raid.
- **Raid Dens:** the Ender Dragon raid is level 110 instead of 90 and has about 30% more health. The other three raids are as tough as before.
- An existing `cobblemon_vanilla_bosses_battles.json` is updated on its own. What you changed stays: if you set the health or the levels of a boss, its health and levels are left alone. `hpMultiplier` also counts in raids, so a boss whose own value you keep has less health there than before.

### Fixed
- Leaving the game in the middle of a boss battle could, rarely, crash the server while it removed your Pokémon.

## Cobblemon: Boss Battles 1.7.2

### Changed
- **Clearer settings screen.** Short names that fit on the screen, headings, and a plain description of every option (what On and Off do, what the number means, the default value). Russian descriptions were missing before. The config files and their values stay as they are.
- README: a table of the fields in `cobblemon_vanilla_bosses_battles.json`.

## Cobblemon: Boss Battles 1.7.1

### Fixed
- The cooldown message and the "no conscious Pokémon" message are now translated (they were always in English).
- Losing to a boss now says that the boss has won, instead of "The battle was interrupted!".

## Cobblemon: Boss Battles 1.7.0

### Added
- **Fabric version.** The mod now builds for both NeoForge and Fabric from one source tree (`common/`, `neoforge/`, `fabric/`). On Fabric the config is the same TOML file through Forge Config API Port (bundled), and the config screen opens from Mod Menu. Bosses in battle are protected the same way on both loaders: no damage, healing or death outside the turn-based battle, no Mining Fatigue from the Elder Guardian you are fighting, and Poke Balls thrown at a boss come back.
- Game tests for the four bosses and the Raid Dens integration (raid bosses, raid level from the config, no boss rewards, raid crystals, the End portal after the dragon raid), run on both loaders.

### Changed
- The level cap override for bosses now uses MixinExtras `@ModifyExpressionValue` instead of `@Redirect`, so it works on Fabric Loader 0.17.2 and newer (the Fabric version requires 0.17.2+, as Cobblemon does).

## Cobblemon: Boss Battles 1.6.1

### Fixed
- **Frozen bosses after a crash or chunk unload.** A boss saved mid-battle (autosave followed by a crash, or its chunk unloading) used to reload with AI disabled forever. For the Ender Dragon this could soft-lock the End: the dragon got stuck in its dying phase and could not be killed. The battle freeze is now tagged on the boss and lifted automatically when the boss is loaded again with no active battle.
- **Decorative bosses coming to life.** Bosses that already had `NoAI` set by a map or datapack can no longer be challenged, so a battle can't switch their AI back on.
- **Client memory leak.** The dummy bosses used for battle portraits and Raid Dens rendering kept every previous client world in memory after a dimension change or rejoin. The cache now only holds the current world and is cleared on disconnect.
- **R key on dedicated servers.** The client now uses the server's `*WorldBattleEnabled` settings instead of its own local config file. If a boss is disabled on the server, the R key keeps Cobblemon's default behaviour. The new sync channel is optional, so players without this mod can still join.
- **Chat spam.** With `autoStartOnAggro` enabled, cooldown and "Wither is summoning" messages are no longer repeated every second. Right-clicking a boss no longer sends each message twice (once per hand).
