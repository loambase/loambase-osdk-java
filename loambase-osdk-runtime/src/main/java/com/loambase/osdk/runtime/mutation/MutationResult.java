package com.loambase.osdk.runtime.mutation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Immutable result of a direct ontology mutation ({@code create}, {@code update}, {@code upsert},
 * {@code delete}, {@code link}, or {@code unlink}).
 *
 * @param <T> deserialized snapshot model type
 */
public final class MutationResult<T> {

    private final int affectedRows;
    private final T snapshot;
    private final Map<String, Object> rawSnapshot;
    private final Map<String, Object> ruleDecision;

    public MutationResult(
            int affectedRows,
            T snapshot,
            Map<String, Object> rawSnapshot,
            Map<String, Object> ruleDecision) {
        this.affectedRows = affectedRows;
        this.snapshot = snapshot;
        this.rawSnapshot = rawSnapshot == null
                ? Collections.<String, Object>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(rawSnapshot));
        this.ruleDecision = ruleDecision == null
                ? null
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(ruleDecision));
    }

    public int getAffectedRows() {
        return affectedRows;
    }

    public T getSnapshot() {
        return snapshot;
    }

    public Map<String, Object> getRawSnapshot() {
        return rawSnapshot;
    }

    public Map<String, Object> getRuleDecision() {
        return ruleDecision;
    }

    @Override
    public String toString() {
        return "MutationResult{affectedRows=" + affectedRows
                + ", hasSnapshot=" + (snapshot != null)
                + ", hasRuleDecision=" + (ruleDecision != null) + "}";
    }
}
