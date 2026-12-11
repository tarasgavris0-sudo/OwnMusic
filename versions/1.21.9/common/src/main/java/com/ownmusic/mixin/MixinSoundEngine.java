package com.ownmusic.mixin;

import com.ownmusic.OwnMusicClient;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Stops vanilla background music so our tracks are heard alone. */
@Mixin(SoundEngine.class)
public class MixinSoundEngine {
    @Inject(
            method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)Lnet/minecraft/client/sounds/SoundEngine$PlayResult;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void ownmusic$muteVanillaMusic(SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        if (OwnMusicClient.shouldCancelVanillaMusic(sound)) {
            cir.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
        }
    }
}
