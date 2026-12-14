package com.manhnv.capstonebakerai.videoextraction.service;

import com.manhnv.capstonebakerai.videoextraction.enums.InfoSource;
import com.manhnv.capstonebakerai.videoextraction.enums.SourceStatsLeaf;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** How many slots of each leaf are STATED, ESTIMATED, DERIVED or MISSING. */
public record SourceTally(Map<SourceStatsLeaf, Counts> counts) {

    public SourceTally {
        Map<SourceStatsLeaf, Counts> copy = new EnumMap<>(SourceStatsLeaf.class);
        copy.putAll(counts);
        counts = Collections.unmodifiableMap(copy);
    }

    public static SourceTally empty() {
        return new SourceTally(Map.of());
    }

    public Counts of(SourceStatsLeaf leaf) {
        return counts.getOrDefault(leaf, Counts.ZERO);
    }

    public record Counts(int stated, int estimated, int derived, int missing) {

        public static final Counts ZERO = new Counts(0, 0, 0, 0);

        public int total() {
            return stated + estimated + derived + missing;
        }

        Counts plus(InfoSource source) {
            return switch (source) {
                case STATED -> new Counts(stated + 1, estimated, derived, missing);
                case ESTIMATED -> new Counts(stated, estimated + 1, derived, missing);
                case DERIVED -> new Counts(stated, estimated, derived + 1, missing);
                case MISSING -> new Counts(stated, estimated, derived, missing + 1);
            };
        }
    }

    public static final class Builder {
        private final Map<SourceStatsLeaf, Counts> counts = new EnumMap<>(SourceStatsLeaf.class);

        public Builder add(SourceStatsLeaf leaf, InfoSource source) {
            counts.merge(leaf, Counts.ZERO.plus(source), (old, one) -> old.plus(source));
            return this;
        }

        public SourceTally build() {
            return new SourceTally(counts);
        }
    }
}
