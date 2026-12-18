package com.ownmusic.mixin;

import com.ownmusic.OwnMusicClient;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Stops vanilla background music so our tracks are heard alone.
 *  Forge 1.16.5 uses MCP class names, so this file overrides the common one. */
@Mixin(SoundEngine.class)
public class MixinSoundEngine {
    @Inject(
            method = "play(Lnet/minecraft/client/audio/ISound;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void ownmusic$muteVanillaMusic(ISound sound, CallbackInfo info) {
        if (OwnMusicClient.shouldCancelVanillaMusic(sound)) info.cancel();
    }
}
