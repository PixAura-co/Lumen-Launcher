package com.lumen.launcher;

import android.content.Context;
import android.graphics.Typeface;

import java.lang.reflect.Field;

/**
 * App-wide font: family (phone's own, Apple-style, Montserrat, Oppo) and weight. Themes ask for the "monospace"
 * typeface, and this swaps Typeface.MONOSPACE for the chosen font, so every TextView picks it up without code changes.
 */
final class FontManager {
    private FontManager() {}

    static final String FAMILY = "font_family";
    static final String WEIGHT = "font_weight";
    static final String[] FAMILIES = {"Phone's own", "Apple style", "Montserrat", "Oppo Sans"};
    static final String[] FILES = {null, "apple", "montserrat", "oppo"};
    static final String[] WEIGHTS = {"Regular", "Medium", "Semibold", "Bold"};
    private static final String[] W = {"regular", "medium", "semibold", "bold"};

    static boolean available(Context c, int family) {
        if (family == 0) return true;
        try {
            c.getAssets().open("fonts/" + FILES[family] + "_regular" + (family == 1 ? ".otf" : ".ttf")).close();
            return true;
        } catch (Throwable t) {
            try {
                c.getAssets().open("fonts/" + FILES[family] + "_regular.otf").close();
                return true;
            } catch (Throwable t2) {
                return false;
            }
        }
    }

    private static Typeface load(Context c, String base) {
        String[] ext = {".ttf", ".otf"};
        for (String e : ext) {
            try {
                return Typeface.createFromAsset(c.getAssets(), "fonts/" + base + e);
            } catch (Throwable ignored) {
                // try the next extension
            }
        }
        return null;
    }

    static void apply(Context c) {
        int fam = Cfg.sp(c).getInt(FAMILY, 0);
        int wt = Math.max(0, Math.min(3, Cfg.sp(c).getInt(WEIGHT, 0)));
        Typeface normal = null;
        Typeface bold = null;
        if (fam > 0 && fam < FILES.length) {
            normal = load(c, FILES[fam] + "_" + W[wt]);
            bold = load(c, FILES[fam] + "_bold");
        }
        if (normal == null) {
            normal = wt == 0 ? Typeface.DEFAULT : wt == 3 ? Typeface.DEFAULT_BOLD : Typeface.create("sans-serif-medium", Typeface.NORMAL);
            bold = Typeface.DEFAULT_BOLD;
        }
        if (bold == null) bold = normal;
        set("MONOSPACE", normal);
        try {
            Field f = Typeface.class.getDeclaredField("sDefaults");
            f.setAccessible(true);
            Typeface[] d = (Typeface[]) f.get(null);
            if (d != null && d.length >= 2 && fam > 0) {
                // regular and bold slots, so setTypeface(null, BOLD) also uses the chosen family
                d[0] = normal;
                d[1] = bold;
            }
        } catch (Throwable ignored) {
            // older/newer runtime: family still applies through the theme
        }
        if (fam > 0) {
            set("DEFAULT", normal);
            set("DEFAULT_BOLD", bold);
            set("SANS_SERIF", normal);
        }
    }

    private static void set(String name, Typeface tf) {
        try {
            Field f = Typeface.class.getDeclaredField(name);
            f.setAccessible(true);
            f.set(null, tf);
        } catch (Throwable ignored) {
            // cannot swap on this runtime
        }
    }
}
