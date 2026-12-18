package com.ownmusic.platform;

import com.ownmusic.Constants;
import com.ownmusic.platform.services.IPlatformHelper;

import java.util.Iterator;
import java.util.ServiceLoader;

/** Loads the platform helper. Falls back to direct Forge helper on 1.12.2. */
public class Services {
    public static final IPlatformHelper PLATFORM = load();

    private static IPlatformHelper load() {
        try {
            Iterator<IPlatformHelper> it = ServiceLoader.load(IPlatformHelper.class).iterator();
            if (it.hasNext()) {
                IPlatformHelper loaded = it.next();
                Constants.LOG.debug("Loaded {} for platform service", loaded);
                return loaded;
            }
        } catch (Throwable ignored) {
        }
        return new com.ownmusic.platform.ForgePlatformHelper();
    }
}
