package com.zomotsu.bossesmod.mixin;

import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Свечение декорации: null возвращает обычный свет. */
@Mixin(Display.class)
public interface DisplayInvoker {

    @Invoker("setBrightnessOverride")
    void bossesmod$setBrightness(Brightness brightness);
}
