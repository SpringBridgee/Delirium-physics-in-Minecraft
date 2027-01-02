package dev.ragdoll.forge.client;

import dev.ragdoll.forge.CompatOptions.Feature;

import java.util.ArrayList;
import java.util.List;

/** Display order is independent of the client/server split in the configuration files. */
enum CompatGroup {
    COMBAT(List.of("bettercombat", "bettermobcombat"),
            Feature.BETTER_COMBAT_POSES, Feature.DIRECTIONAL_CUTS, Feature.SPEAR_PUSH),
    SOLDIERS(List.of("hundred_years_war"), Feature.SOLDIER_GAZE),
    GUNS(List.of("tacz", "mobstacz"), Feature.GUN_POSES, Feature.GUN_PROFILES),
    GENERAL(List.of(), Feature.SMOOTH_TRANSITIONS);

    final List<String> mods;
    final List<Feature> features;

    CompatGroup(List<String> mods, Feature... features) {
        this.mods = mods;
        this.features = List.of(features);
    }

    static final int ROW = 23;
    static final int HEADER = 18;

    int headerHeight(boolean stacked) {
        return stacked && mods.size() > 1 ? 24 : HEADER;
    }

    int height(boolean stacked) {
        return headerHeight(stacked) + ROW * features.size();
    }

    /** Reserve the pager only if needed. Each section fits even at 240 logical pixels. */
    static List<List<CompatGroup>> pages(int available, boolean stacked) {
        int total = 0;
        for (var group : values()) total += group.height(stacked);
        if (total <= available) return List.of(List.of(values()));

        var pages = new ArrayList<List<CompatGroup>>();
        int remaining = 0;
        for (var group : values()) {
            int size = group.height(stacked);
            if (size > remaining) {
                pages.add(new ArrayList<>());
                remaining = available - ROW;
            }
            pages.get(pages.size() - 1).add(group);
            remaining -= size;
        }
        return pages;
    }
}
