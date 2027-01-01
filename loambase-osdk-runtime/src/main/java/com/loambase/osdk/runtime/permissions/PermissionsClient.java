package com.loambase.osdk.runtime.permissions;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.loambase.osdk.runtime.LoambaseClient;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Thread-safe client for querying and caching effective caller permissions via
 * {@code GET /api/v1/access-control/my-permissions}.
 */
public final class PermissionsClient {

    private final LoambaseClient client;
    private volatile Map<String, Object> cachedPermissions;

    public PermissionsClient(LoambaseClient client) {
        if (client == null) {
            throw new IllegalArgumentException("client must not be null");
        }
        this.client = client;
    }

    /**
     * Returns the current caller's permissions, using the in-memory cache when populated.
     */
    public Map<String, Object> getMyPermissions() {
        return getMyPermissions(false);
    }

    /**
     * Returns the current caller's permissions from {@code GET /api/v1/access-control/my-permissions}.
     *
     * @param force when {@code true}, bypasses the cache and refreshes from the server
     */
    public Map<String, Object> getMyPermissions(boolean force) {
        Map<String, Object> snapshot = cachedPermissions;
        if (!force && snapshot != null) {
            return snapshot;
        }
        synchronized (this) {
            if (!force && cachedPermissions != null) {
                return cachedPermissions;
            }
            JsonNode data = client.getJson("/api/v1/access-control/my-permissions");
            Map<String, Object> parsed = (data != null && data.isObject())
                    ? client.getObjectMapper().convertValue(data, new TypeReference<Map<String, Object>>() {})
                    : Collections.<String, Object>emptyMap();
            Map<String, Object> immutable = Collections.unmodifiableMap(new LinkedHashMap<String, Object>(parsed));
            cachedPermissions = immutable;
            return immutable;
        }
    }

    /**
     * Checks whether the current caller has {@code permission} on {@code (resourceType, resourceKey)}.
     *
     * <p>Honors wildcard grants ({@code "*"}) at resource type, resource key, and permission levels,
     * as well as global admin roles ({@code ADMIN}, {@code SUPER_ADMIN}, {@code OWNER},
     * {@code WORKSPACE_ADMIN}, {@code "*"}).</p>
     */
    @SuppressWarnings("unchecked")
    public boolean can(String resourceType, String resourceKey, String permission) {
        if (resourceType == null || resourceType.trim().isEmpty()
                || resourceKey == null || resourceKey.trim().isEmpty()
                || permission == null || permission.trim().isEmpty()) {
            return false;
        }

        Map<String, Object> data = getMyPermissions(false);
        Object rolesObj = data.get("globalRoles");
        if (rolesObj instanceof Collection) {
            for (Object role : (Collection<?>) rolesObj) {
                if (role != null && isAdminRole(String.valueOf(role))) {
                    return true;
                }
            }
        }

        Object permsObj = data.get("permissions");
        if (!(permsObj instanceof Map)) {
            return false;
        }
        Map<Object, Object> permsByType = (Map<Object, Object>) permsObj;
        String targetType = resourceType.trim();
        String targetKey = resourceKey.trim();
        String targetPerm = permission.trim();

        for (Map.Entry<Object, Object> typeEntry : permsByType.entrySet()) {
            if (typeEntry.getKey() == null || !(typeEntry.getValue() instanceof Map)) {
                continue;
            }
            String typeName = String.valueOf(typeEntry.getKey());
            if (!"*".equals(typeName) && !resourceTypeMatches(typeName, targetType)) {
                continue;
            }
            Map<Object, Object> byKey = (Map<Object, Object>) typeEntry.getValue();
            for (Map.Entry<Object, Object> keyEntry : byKey.entrySet()) {
                if (keyEntry.getKey() == null || !(keyEntry.getValue() instanceof Collection)) {
                    continue;
                }
                String keyName = String.valueOf(keyEntry.getKey());
                if (!"*".equals(keyName) && !keyName.equals(targetKey)) {
                    continue;
                }
                for (Object action : (Collection<?>) keyEntry.getValue()) {
                    if (action != null) {
                        String actionName = String.valueOf(action);
                        if ("*".equals(actionName) || actionName.equalsIgnoreCase(targetPerm)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /**
     * Clears the cached permissions snapshot so the next call fetches fresh data from the server.
     */
    public void invalidate() {
        cachedPermissions = null;
    }

    private static boolean resourceTypeMatches(String candidate, String target) {
        if (candidate.equalsIgnoreCase(target)) {
            return true;
        }
        String c = candidate.trim().toUpperCase(Locale.ROOT);
        String t = target.trim().toUpperCase(Locale.ROOT);
        return ("OBJECT".equals(c) && "OBJECT_TYPE".equals(t))
                || ("OBJECT_TYPE".equals(c) && "OBJECT".equals(t));
    }

    private static boolean isAdminRole(String role) {
        String upper = role.trim().toUpperCase(Locale.ROOT);
        return "*".equals(upper)
                || "ADMIN".equals(upper)
                || "WS_ADMIN".equals(upper)
                || "PLATFORM_ADMIN".equals(upper)
                || "TENANT_ADMIN".equals(upper)
                || "SUPER_ADMIN".equals(upper)
                || "OWNER".equals(upper)
                || "WORKSPACE_ADMIN".equals(upper);
    }
}
