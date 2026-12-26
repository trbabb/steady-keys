package dev.steady.keys;

import android.content.Context;
import android.content.SharedPreferences;

final class KeyboardSettings {
    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("keyboard", Context.MODE_PRIVATE);
    }
    // Off, Careful, Balanced and Bold. Saved rounds record these numbers, so they keep their meaning. A 1 is
    // from an earlier, even milder setting.
    private static final int[] LEVELS = {0, 2, 3, 4};
    static int correction(Context context) {
        return LEVELS[correctionIndex(context)];
    }
    /** The position of the current strength in the settings. */
    static int correctionIndex(Context context) {
        return switch (prefs(context).getInt("tap_correction", 3)) {
            case 0 -> 0;
            case 1, 2 -> 1;
            case 3 -> 2;
            default -> 3;
        };
    }
    static void correctionIndex(Context context, int index) {
        correction(context, LEVELS[index]);
    }
    static void correction(Context context, int level) {
        prefs(context).edit().putInt("tap_correction", level).apply();
    }
    static boolean sentenceCaps(Context context) {
        return prefs(context).getBoolean("sentence_caps", true);
    }
    static void sentenceCaps(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("sentence_caps", enabled).apply();
    }
    /** Off hides the games, replays and snapshot controls, and stops the snapshot buffer. */
    static boolean developer(Context context) {
        return prefs(context).getBoolean("developer_tools", BuildConfig.DEBUG);
    }
    static void developer(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("developer_tools", enabled).apply();
    }
    static boolean snapshots(Context context) {
        return developer(context) && prefs(context).getBoolean("developer_snapshots", false);
    }
    static void snapshots(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("developer_snapshots", enabled).apply();
    }
    static int bufferLength(Context context) {
        return switch (prefs(context).getInt("snapshot_length", 100)) {
            case 50 -> 50;
            case 200 -> 200;
            default -> 100;
        };
    }
    static void bufferLength(Context context, int count) {
        prefs(context).edit().putInt("snapshot_length", count).apply();
    }
}
