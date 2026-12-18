package com.ownmusic.mixin;

import net.minecraft.client.audio.SoundEngine;
import net.minecraft.client.audio.SoundHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes the sound engine instance held by the sound manager.
 *  Forge 1.16.5 uses MCP class names, so this file overrides the common one. */
@Mixin(SoundHandler.class)
public interface SoundManagerAccessor {
    @Accessor("soundEngine")
    SoundEngine ownmusic$getSoundEngine();
}
