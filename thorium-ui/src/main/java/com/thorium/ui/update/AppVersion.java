package com.thorium.ui.update;

import com.thorium.ui.ThoriumApp;

import java.io.InputStream;
import java.util.Properties;

public final class AppVersion {

    private static final String FALLBACK = "1.0.0-SNAPSHOT";

    private AppVersion() {
    }

    public static String current() {
        String version = null;
        try {
            version = ThoriumApp.class.getPackage().getImplementationVersion();
        } catch (Exception ignored) {
        }
        if (version == null || version.isBlank()) {
            try (InputStream is = ThoriumApp.class.getResourceAsStream("/version.properties")) {
                if (is != null) {
                    Properties p = new Properties();
                    p.load(is);
                    version = p.getProperty("version");
                }
            } catch (Exception ignored) {
            }
        }
        if (version == null || version.isBlank()) {
            version = FALLBACK;
        }
        return version;
    }
}
