package com.zomotsu.bossesmod.mixin;

import net.minecraft.world.entity.Display;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Цвет декорации меняется на ходу, без пересборки всей сущности из NBT. */
@Mixin(Display.BlockDisplay.class)
public interface BlockDisplayInvoker {

    @Invoker("setBlockState")
    void bossesmod$setBlockState(BlockState state);
}
