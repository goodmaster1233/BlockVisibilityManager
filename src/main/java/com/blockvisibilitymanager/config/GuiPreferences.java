package com.blockvisibilitymanager.config;

/**
 * GUI state remembered between sessions.
 */
public final class GuiPreferences {
    public enum SortMode {
        NAME_ASC("name_asc"),
        NAME_DESC("name_desc"),
        ID_ASC("id_asc"),
        MOD_ASC("mod_asc");

        private final String key;

        SortMode(String key) {
            this.key = key;
        }

        public String translationKey() {
            return "blockvisibilitymanager.sort." + key;
        }
    }

    public enum VisibilityFilter {
        ALL("all"),
        VISIBLE("visible"),
        HIDDEN("hidden");

        private final String key;

        VisibilityFilter(String key) {
            this.key = key;
        }

        public String translationKey() {
            return "blockvisibilitymanager.filter.visibility." + key;
        }
    }

    public SortMode sortMode = SortMode.NAME_ASC;
    public VisibilityFilter visibilityFilter = VisibilityFilter.ALL;
    /** Namespace to filter by, or empty for all mods. */
    public String modFilter = "";
    /** Last search text, restored when the screen is reopened. */
    public String lastSearch = "";

    public GuiPreferences copy() {
        GuiPreferences copy = new GuiPreferences();
        copy.sortMode = sortMode;
        copy.visibilityFilter = visibilityFilter;
        copy.modFilter = modFilter;
        copy.lastSearch = lastSearch;
        return copy;
    }
}
