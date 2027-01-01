package com.loambase.osdk.runtime.mutation;

/**
 * Supported write modes for {@code POST /api/v1/ontology/objects/{objectName}:batch-write}.
 */
public enum BatchWriteMode {
    CREATE,
    UPSERT,
    UPDATE,
    DELETE
}
