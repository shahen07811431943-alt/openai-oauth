package com.termux.app;

import android.app.Activity;

/**
 * Public entry point to Termux's bootstrap installer for code outside the com.termux.app
 * package (the ChatGPT agent UI). TermuxInstaller is package-private, and it is normally
 * only triggered from TermuxActivity. Because the agent UI is now the launcher, the
 * bootstrap (prefix, bash, apt) must be ensured before any agent command runs.
 */
public final class TermuxBootstrapBridge {

    private TermuxBootstrapBridge() {}

    /**
     * Installs the Termux bootstrap if it is missing, then runs whenReady on the UI thread.
     * Safe to call on every launch: it returns immediately when the prefix already exists.
     */
    public static void ensure(Activity activity, Runnable whenReady) {
        TermuxInstaller.setupBootstrapIfNeeded(activity, whenReady);
    }
}
