package com.zomotsu.bossesmod.client;

import com.zomotsu.bossesmod.config.BossDifficulty;
import com.zomotsu.bossesmod.config.BossesConfig;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.EnumMap;
import java.util.Map;

/** The panel of Boss Battles: the boss itself, with a health bar as long as the difficulty makes it. Client only. */
final class BossPanel extends SidePanel {
    private enum Boss {
        WITHER("wither", EntityType.WITHER, 3.6F),
        WARDEN("warden", EntityType.WARDEN, 3.8F),
        DRAGON("enderDragon", EntityType.ENDER_DRAGON, 10F),
        GUARDIAN("elderGuardian", EntityType.ELDER_GUARDIAN, 4.2F);

        private final String option;
        private final EntityType<? extends LivingEntity> type;
        /** How many blocks fit into the height of the picture. */
        private final float blocks;

        Boss(String option, EntityType<? extends LivingEntity> type, float blocks) {
            this.option = option;
            this.type = type;
            this.blocks = blocks;
        }
    }

    private final Map<Boss, LivingEntity> models = new EnumMap<>(Boss.class);
    private ClientLevel level;
    private Boss boss = Boss.WITHER;
    /** A model that another mod cannot draw here leaves its place to the item. */
    private boolean broken;

    BossPanel(Component title, Component nothing) {
        super(title, nothing);
    }

    @Override
    void show(SettingsList.Label row) {
        super.show(row);
        if (row != null) {
            for (Boss each : Boss.values()) {
                if (row.path.contains("." + each.option)) {
                    boss = each;
                }
            }
        }
    }

    @Override
    protected int picture(GuiGraphics g, SettingsList.Label row, int x, int y, int width, int room) {
        LivingEntity model = model();
        int height = room < 110 ? 0 : beside(Math.min(120, room * 2 / 5));
        if (model == null || height == 0) {
            return super.picture(g, row, x, y, width, room);
        }
        backdrop(g, x, y, width, height);
        long now = Util.getMillis();
        model.tickCount = (int) (now / 50);
        float scale = (height - 14) / boss.blocks;
        Quaternionf pose = new Quaternionf().rotateZ((float) Math.PI).rotateX(-0.15F)
                .rotateY((float) Math.toRadians(now / 40 % 360));
        try {
            InventoryScreen.renderEntityInInventory(g, x + width / 2F, y + 14 + (height - 14) / 2F, scale,
                    new Vector3f(0F, model.getBbHeight() / 2F, 0F), pose, null, model);
        } catch (RuntimeException | LinkageError error) {
            broken = true;
            return height;
        }
        g.pose().pushPose();
        g.pose().translate(0F, 0F, 250F);
        if (Boolean.FALSE.equals(row.value.get()) && row.path.contains("." + boss.option)) {
            g.fill(x, y, x + width, y + height, 0xB0101010);
        }
        health(g, x + 6, y + 5, width - 12);
        g.pose().popPose();
        return height;
    }

    private static void health(GuiGraphics g, int x, int y, int width) {
        BossDifficulty difficulty = BossesConfig.INSTANCE.getDIFFICULTY().get();
        int percent = Math.round(difficulty.getHealthFactor() * 100F);
        String text = percent + "%";
        int bar = width - 34;
        int filled = Math.round(bar * difficulty.getHealthFactor() / BossDifficulty.HARD.getHealthFactor());
        g.fill(x, y, x + bar, y + 6, 0xFF2A0F18);
        g.fill(x, y, x + filled, y + 6, 0xFFD8384E);
        g.fill(x, y, x + filled, y + 2, 0xFFF27A88);
        g.drawString(Minecraft.getInstance().font, text, x + width - Minecraft.getInstance().font.width(text), y - 1, 0xFFFFFFFF);
    }

    /** The boss, or null before a world is entered. */
    private LivingEntity model() {
        ClientLevel now = Minecraft.getInstance().level;
        if (level != now) {
            level = now;
            models.clear();
        }
        return now == null || broken ? null : models.computeIfAbsent(boss, each -> each.type.create(now));
    }
}
