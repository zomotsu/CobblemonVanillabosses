package com.zomotsu.bossesmod.mixin;

import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Ванильная гибель Дракона по тикам: опыт, портал и яйцо. */
@Mixin(EnderDragon.class)
public interface EnderDragonInvoker {

    @Invoker("tickDeath")
    void bossesmod$tickDeath();
}
