package rymcraft.mixin;

import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Pasek życia withera, żeby schować go u kopii na arenie. */
@Mixin(WitherBoss.class)
public interface WitherAccess { @Accessor("bossEvent") ServerBossEvent rymcraft$bar(); }
