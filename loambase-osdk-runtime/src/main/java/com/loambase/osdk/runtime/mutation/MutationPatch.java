package com.loambase.osdk.runtime.mutation;

import java.util.Map;

/**
 * Contract for sparse partial-update patch objects that only emit explicitly set properties,
 * avoiding accidental null/zero overwrites of unset fields during {@code PUT} updates.
 */
public interface MutationPatch {

    /**
     * Returns an unmodifiable map containing only the properties explicitly set on this patch,
     * keyed by ontology property API name.
     */
    Map<String, Object> toUpdateMap();

    /**
     * Returns {@code true} if no properties have been set on this patch.
     */
    default boolean isEmpty() {
        Map<String, Object> map = toUpdateMap();
        return map == null || map.isEmpty();
    }
}
