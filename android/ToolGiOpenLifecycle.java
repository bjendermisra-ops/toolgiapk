package com.allinone.pdf.image.tools.calculator;
/** Host activity foreground tracking; SDK, picker and other activities do not mutate this state. */
final class ToolGiOpenLifecycle {
    private long stoppedAt=-1;
    private boolean external;
    void stopped(long now, boolean handoff, boolean fullscreen, boolean configuration) {
        stoppedAt=(fullscreen||configuration)?-1:now;
        external=handoff;
    }
    long resumed(long now, boolean handoff, long minimum) {
        long old=stoppedAt; boolean skip=external||handoff;
        stoppedAt=-1; external=false;
        return old>=0&&!skip&&now>=old&&now-old>=minimum?now-old:-1;
    }
    static boolean fresh(long now,long loadedAt) {return now>=loadedAt&&now-loadedAt<14400000L;}
}
