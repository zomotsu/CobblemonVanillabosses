# Changelog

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
