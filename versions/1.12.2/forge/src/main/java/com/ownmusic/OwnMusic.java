package com.ownmusic;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;

/** Client-side entry point for the legacy Forge 1.12.2 port. */
@Mod(modid = Constants.MOD_ID, name = Constants.MOD_NAME, version = "0.1.2",
        clientSideOnly = true, acceptedMinecraftVersions = "[1.12.2]",
        dependencies = "required-after:forge@[14.23.5.2847,)")
public class OwnMusic {

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        CommonClass.init();
        MinecraftForge.EVENT_BUS.register(new ClientEventHandler());
    }
}
