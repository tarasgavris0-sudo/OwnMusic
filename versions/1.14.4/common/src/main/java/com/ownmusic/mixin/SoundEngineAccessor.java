package com.ownmusic.mixin;

import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Reads the sound engine "loaded" flag without relying on obfuscated/intermediary
 * field names. Mixin remaps the accessor, so it keeps working across versions.
 */
@Mixin(SoundEngine.class)
public interface SoundEngineAccessor {
    @Accessor("loaded")
    boolean ownmusic$isLoaded();
}
