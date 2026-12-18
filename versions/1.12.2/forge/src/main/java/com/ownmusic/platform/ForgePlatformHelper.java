package com.ownmusic.platform;

import com.ownmusic.platform.services.IPlatformHelper;
import net.minecraftforge.fml.common.Loader;

public class ForgePlatformHelper implements IPlatformHelper {

    @Override
    public String getPlatformName() {
        return "Forge";
    }

    @Override
    public boolean isModLoaded(String modId) {
        return Loader.isModLoaded(modId);
    }

    @Override
    public boolean isDevelopmentEnvironment() {
        return (Boolean) net.minecraftforge.fml.relauncher.FMLLaunchHandler.isDeobfuscatedEnvironment();
    }
}
