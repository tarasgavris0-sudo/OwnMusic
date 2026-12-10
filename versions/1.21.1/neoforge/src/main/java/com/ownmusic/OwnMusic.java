package com.ownmusic;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod(Constants.MOD_ID)
public class OwnMusic {
    public OwnMusic(IEventBus eventBus) {
        CommonClass.init();
    }
}
