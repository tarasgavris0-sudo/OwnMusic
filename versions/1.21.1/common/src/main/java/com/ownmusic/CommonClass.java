package com.ownmusic;

import com.ownmusic.platform.Services;

/** Shared bootstrap code. Client-side work happens in {@link OwnMusicClient}. */
public class CommonClass {
    public static void init() {
        Constants.LOG.info("OwnMusic initialized on {} ({})",
                Services.PLATFORM.getPlatformName(), Services.PLATFORM.getEnvironmentName());
    }
}
