package com.ownmusic.mixin;

import com.ownmusic.OwnMusicClient;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Stops vanilla background music so our tracks are heard alone. */
@Mixin(SoundEngine.class)
public class MixinSoundEngine {
    @Inject(
            method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void ownmusic$muteVanillaMusic(SoundInstance sound, CallbackInfo info) {
        if (OwnMusicClient.shouldCancelVanillaMusic(sound)) info.cancel();
    }
}
