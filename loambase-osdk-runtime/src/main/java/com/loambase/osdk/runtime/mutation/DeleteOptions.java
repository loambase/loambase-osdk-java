package com.loambase.osdk.runtime.mutation;

/**
 * Optional configuration for direct ontology instance deletion ({@code soft} vs {@code hard} delete
 * and optional {@code Idempotency-Key}).
 */
public final class DeleteOptions {

    private final Boolean hardDelete;
    private final String idempotencyKey;

    private DeleteOptions(Builder builder) {
        this.hardDelete = builder.hardDelete;
        this.idempotencyKey = (builder.idempotencyKey == null || builder.idempotencyKey.trim().isEmpty())
                ? null
                : builder.idempotencyKey.trim();
    }

    public static Builder builder() {
        return new Builder();
    }

    public static DeleteOptions soft() {
        return builder().hardDelete(Boolean.FALSE).build();
    }

    public static DeleteOptions hard() {
        return builder().hardDelete(Boolean.TRUE).build();
    }

    public Boolean getHardDelete() {
        return hardDelete;
    }

    public boolean isHardDelete() {
        return Boolean.TRUE.equals(hardDelete);
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public static final class Builder {
        private Boolean hardDelete;
        private String idempotencyKey;

        public Builder hardDelete(Boolean hardDelete) {
            this.hardDelete = hardDelete;
            return this;
        }

        public Builder hardDelete(boolean hardDelete) {
            this.hardDelete = Boolean.valueOf(hardDelete);
            return this;
        }

        public Builder idempotencyKey(String idempotencyKey) {
            this.idempotencyKey = idempotencyKey;
            return this;
        }

        public DeleteOptions build() {
            return new DeleteOptions(this);
        }
    }
}
