package com.ownmusic.mixin;

import net.minecraft.client.audio.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads the sound engine "loaded" flag without relying on obfuscated names.
 *  Forge 1.16.5 uses MCP class names, so this file overrides the common one. */
@Mixin(SoundEngine.class)
public interface SoundEngineAccessor {
    @Accessor("loaded")
    boolean ownmusic$isLoaded();
}
