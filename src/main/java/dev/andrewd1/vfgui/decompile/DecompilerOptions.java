package dev.andrewd1.vfgui.decompile;

import org.jetbrains.java.decompiler.api.DecompilerOption;
import org.jetbrains.java.decompiler.main.extern.IFernflowerPreferences;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Decompiler option model: Vineflower defaults, then GUI-specific defaults, then user overrides.
 * Only overrides that differ from the effective default are stored.
 */
public final class DecompilerOptions {
    /** Defaults that suit an interactive viewer better than Vineflower's CLI defaults. */
    private static final Map<String, String> GUI_DEFAULTS = Map.of(
            IFernflowerPreferences.INDENT_STRING, "    ",
            IFernflowerPreferences.LOG_LEVEL, "WARN"
    );

    private static List<DecompilerOption> all;

    private final Map<String, String> overrides = new LinkedHashMap<>();

    public static synchronized List<DecompilerOption> available() {
        if (all == null) {
            all = List.copyOf(DecompilerOption.getAll());
        }
        return all;
    }

    public static String defaultValue(String id) {
        String gui = GUI_DEFAULTS.get(id);
        if (gui != null) return gui;
        Object v = IFernflowerPreferences.DEFAULTS.get(id);
        if (v != null) return v.toString();
        for (DecompilerOption o : available()) {
            if (o.id().equals(id)) return o.defaultValue();
        }
        return null;
    }

    public DecompilerOptions() {}

    public DecompilerOptions(Map<String, String> overrides) {
        overrides.forEach(this::set);
    }

    public DecompilerOptions copy() {
        return new DecompilerOptions(overrides);
    }

    public String get(String id) {
        String v = overrides.get(id);
        return v != null ? v : defaultValue(id);
    }

    public void set(String id, String value) {
        if (value == null || value.equals(defaultValue(id))) {
            overrides.remove(id);
        } else {
            overrides.put(id, value);
        }
    }

    public void reset() {
        overrides.clear();
    }

    public Map<String, String> overrides() {
        return Collections.unmodifiableMap(overrides);
    }

    /** The map handed to Vineflower. */
    public Map<String, Object> toVineflowerMap() {
        Map<String, Object> m = new HashMap<>(IFernflowerPreferences.DEFAULTS);
        m.putAll(GUI_DEFAULTS);
        m.putAll(overrides);
        return m;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof DecompilerOptions d && d.overrides.equals(overrides);
    }

    @Override
    public int hashCode() {
        return overrides.hashCode();
    }
}
