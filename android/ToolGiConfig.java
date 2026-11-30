package com.toolgi.app;

/** The independent application deployment only. Never point this at the live website. */
public final class ToolGiConfig {
    private ToolGiConfig() {}
    public static final String TOOL_HOME = "https://toolgiapk.vercel.app/"; // Separate app deployment.
    public static final String SHARE_URL = TOOL_HOME; // Replace with verified Play Store listing URL after launch.
    public static final String BANNER = "ca-app-pub-3940256099942544/9214589741";
    public static final String APP_OPEN = "ca-app-pub-3940256099942544/9257395921";
    public static final boolean TEST_ADS = true;
    public static final int MAX_EXPORT_BYTES = 50 * 1024 * 1024;
}
