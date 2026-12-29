package com.zomotsu.bossesmod.client;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.config.ModConfig;

import java.util.Map;
import java.util.Set;

/** The settings of Boss Battles in the look of {@link RowsScreen}. Client only. */
public final class SettingsScreen extends RowsScreen {
    private static final String KEY = "cobblemon_vanilla_bosses.configuration.";

    /** The option a heading stands above, and the end of the heading's translation key. */
    public static final Map<String, String> HEADINGS = Map.ofEntries(
            Map.entry("difficulty", "difficulty"),
            Map.entry("bossAttackStartsBattle", "start"),
            Map.entry("healBossOnFlee", "after"),
            Map.entry("allowBossesAboveLevelCap", "level"),
            Map.entry("witherRaidEnabled", "raids"),
            Map.entry("enderDragonRaidActivatesEndPortal", "raidRules"),
            Map.entry("witherPlainsSpawnChance", "crystals"));

    /** The item before each option or section. */
    public static final Map<String, String> ICONS = Map.<String, String>ofEntries(
            Map.entry("bosses", "minecraft:iron_sword"),
            Map.entry("witherWorldBattleEnabled", "minecraft:nether_star"),
            Map.entry("wardenWorldBattleEnabled", "minecraft:echo_shard"),
            Map.entry("enderDragonWorldBattleEnabled", "minecraft:dragon_head"),
            Map.entry("elderGuardianWorldBattleEnabled", "minecraft:prismarine_shard"),
            Map.entry("battle", "cobblemon:poke_ball"),
            Map.entry("difficulty", "minecraft:netherite_sword"),
            Map.entry("bossAttackStartsBattle", "minecraft:shield"),
            Map.entry("autoStartOnAggro", "minecraft:bell"),
            Map.entry("aggroRadius", "minecraft:spyglass"),
            Map.entry("battleScenes", "minecraft:painting"),
            Map.entry("battleAnimations", "minecraft:firework_rocket"),
            Map.entry("healBossOnFlee", "minecraft:golden_apple"),
            Map.entry("fleeCooldownSeconds", "minecraft:clock"),
            Map.entry("allowBossesAboveLevelCap", "minecraft:experience_bottle"),
            Map.entry("maxBossLevel", "cobblemon:rare_candy"),
            Map.entry("raidDens", "minecraft:amethyst_cluster"),
            Map.entry("witherRaidEnabled", "minecraft:nether_star"),
            Map.entry("wardenRaidEnabled", "minecraft:echo_shard"),
            Map.entry("enderDragonRaidEnabled", "minecraft:dragon_head"),
            Map.entry("elderGuardianRaidEnabled", "minecraft:prismarine_shard"),
            Map.entry("enderDragonRaidActivatesEndPortal", "minecraft:end_portal_frame"),
            Map.entry("witherHardRaidEnabled", "minecraft:wither_skeleton_skull"),
            Map.entry("wardenHardRaidEnabled", "minecraft:sculk_catalyst"),
            Map.entry("enderDragonHardRaidEnabled", "minecraft:dragon_egg"),
            Map.entry("elderGuardianHardRaidEnabled", "minecraft:heart_of_the_sea"),
            Map.entry("allowInGeneralPool", "minecraft:amethyst_shard"),
            Map.entry("witherPlainsSpawnChance", "minecraft:nether_star"),
            Map.entry("wardenDeepDarkSpawnChance", "minecraft:echo_shard"),
            Map.entry("enderDragonEndIslandSpawnChance", "minecraft:dragon_head"),
            Map.entry("elderGuardianOceanSpawnChance", "minecraft:prismarine_shard"));

    public SettingsScreen(Screen parent, ModConfig.Type type, ModConfig config, Component title) {
        super(parent, type, config, title);
    }

    private SettingsScreen(Context parentContext, Screen parent, Map<String, Object> valueSpecs, String key,
                           Set<? extends UnmodifiableConfig.Entry> entries, Component title) {
        super(parentContext, parent, valueSpecs, key, entries, title);
    }

    @Override
    protected RowsScreen section(Map<String, Object> valueSpecs, String key, Set<? extends UnmodifiableConfig.Entry> entries, Component title) {
        return new SettingsScreen(context, this, valueSpecs, key, entries, title);
    }

    private static String leaf(String path) {
        return path.substring(path.lastIndexOf('.') + 1);
    }

    @Override
    protected SidePanel panel() {
        return new BossPanel(title, Component.translatable(text("panel")));
    }

    @Override
    protected String icon(String path) {
        return ICONS.get(leaf(path));
    }

    @Override
    protected String heading(String path) {
        String heading = HEADINGS.get(leaf(path));
        return heading == null ? null : KEY + "heading." + heading;
    }

    /** Chances are written as shares: the row also says them in percent. */
    @Override
    protected Component hint(String path, String key, Object value) {
        if (value instanceof Double chance && path.endsWith("SpawnChance")) {
            return Component.translatable(key + ".hint", String.valueOf(Math.round(chance * 1000) / 10.0).replace(".0", ""));
        }
        return super.hint(path, key, value);
    }
}
