package com.loambase.osdk.runtime.remote;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loambase.osdk.runtime.LoambaseClient;
import com.loambase.osdk.runtime.error.LoambaseException;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Dispatcher for hosting LoamBase Remote External Functions inside a Java service.
 *
 * <p>Handlers may be registered programmatically via {@link #register(String, Class, Handler)} or
 * discovered automatically from beans annotated with {@link LoambaseFunction}. Incoming webhook
 * requests can optionally be verified using {@link RemoteFunctionVerifier}, deserialized into the
 * handler's strongly-typed input class, invoked, and serialized as
 * {@code {"success": true, "resultJson": ...}}.</p>
 */
public final class RemoteFunctionDispatcher {

    @FunctionalInterface
    public interface Handler<I, O> {
        O handle(I input, RemoteFunctionContext context) throws Exception;
    }

    private final ObjectMapper objectMapper;
    private final RemoteFunctionVerifier verifier;
    private final Map<String, RegisteredHandler> handlers = new ConcurrentHashMap<String, RegisteredHandler>();

    public RemoteFunctionDispatcher() {
        this(null, null);
    }

    public RemoteFunctionDispatcher(String secret) {
        this(secret == null || secret.trim().isEmpty() ? null : new RemoteFunctionVerifier(secret), null);
    }

    public RemoteFunctionDispatcher(RemoteFunctionVerifier verifier, ObjectMapper objectMapper) {
        this.verifier = verifier;
        this.objectMapper = objectMapper != null ? objectMapper : LoambaseClient.createDefaultObjectMapper();
    }

    public static Builder builder() {
        return new Builder();
    }

    public RemoteFunctionVerifier getVerifier() {
        return verifier;
    }

    public ObjectMapper getObjectMapper() {
        return objectMapper;
    }

    public boolean hasHandler(String apiName) {
        return apiName != null && handlers.containsKey(apiName.trim());
    }

    public Set<String> getRegisteredFunctions() {
        return Collections.unmodifiableSet(handlers.keySet());
    }

    /**
     * Programmatically registers a strongly-typed remote function handler.
     */
    public <I, O> RemoteFunctionDispatcher register(String apiName, Class<I> inputType, Handler<I, O> handler) {
        if (apiName == null || apiName.trim().isEmpty()) {
            throw new IllegalArgumentException("apiName must not be null or empty");
        }
        if (handler == null) {
            throw new IllegalArgumentException("handler must not be null");
        }
        final Class<I> targetType = inputType;
        handlers.put(apiName.trim(), new RegisteredHandler() {
            @Override
            public Object invoke(JsonNode inputNode, RemoteFunctionContext context, ObjectMapper mapper)
                    throws Exception {
                I typedInput = convertInput(inputNode, targetType, mapper);
                return handler.handle(typedInput, context);
            }
        });
        return this;
    }

    /**
     * Programmatically registers a single-argument {@link Function} handler.
     */
    public <I, O> RemoteFunctionDispatcher register(String apiName, Class<I> inputType, final Function<I, O> handler) {
        if (handler == null) {
            throw new IllegalArgumentException("handler must not be null");
        }
        return register(apiName, inputType, new Handler<I, O>() {
            @Override
            public O handle(I input, RemoteFunctionContext context) {
                return handler.apply(input);
            }
        });
    }

    /**
     * Scans {@code bean} (walking superclasses to support proxied Spring beans) for methods annotated
     * with {@link LoambaseFunction} and registers them.
     *
     * <p>Supported method signatures:</p>
     * <ul>
     *   <li>{@code Object fn()}</li>
     *   <li>{@code Object fn(RemoteFunctionContext ctx)}</li>
     *   <li>{@code Object fn(InputType input)}</li>
     *   <li>{@code Object fn(InputType input, RemoteFunctionContext ctx)}</li>
     *   <li>{@code Object fn(RemoteFunctionContext ctx, InputType input)}</li>
     * </ul>
     */
    public RemoteFunctionDispatcher registerBean(final Object bean) {
        if (bean == null) {
            throw new IllegalArgumentException("bean must not be null");
        }
        Class<?> current = bean.getClass();
        while (current != null && current != Object.class) {
            for (final Method method : current.getDeclaredMethods()) {
                LoambaseFunction annotation = method.getAnnotation(LoambaseFunction.class);
                if (annotation == null) {
                    continue;
                }
                String apiName = annotation.apiName();
                if (apiName == null || apiName.trim().isEmpty()) {
                    throw new IllegalArgumentException(
                            "@LoambaseFunction on " + current.getName() + "#" + method.getName()
                                    + " must specify a non-empty apiName");
                }
                registerAnnotatedMethod(apiName.trim(), bean, method);
            }
            current = current.getSuperclass();
        }
        return this;
    }

    private void registerAnnotatedMethod(String apiName, final Object bean, final Method method) {
        final Class<?>[] paramTypes = method.getParameterTypes();
        if (paramTypes.length > 2) {
            throw new IllegalArgumentException(
                    "@LoambaseFunction method " + method.getName()
                            + " may declare at most 2 parameters (input and optional RemoteFunctionContext)");
        }
        if (paramTypes.length == 2
                && !RemoteFunctionContext.class.equals(paramTypes[0])
                && !RemoteFunctionContext.class.equals(paramTypes[1])) {
            throw new IllegalArgumentException(
                    "@LoambaseFunction 2-arg method " + method.getName()
                            + " must have one RemoteFunctionContext parameter");
        }
        method.setAccessible(true);
        handlers.put(apiName, new RegisteredHandler() {
            @Override
            public Object invoke(JsonNode inputNode, RemoteFunctionContext context, ObjectMapper mapper)
                    throws Exception {
                Object[] args;
                if (paramTypes.length == 0) {
                    args = new Object[0];
                } else if (paramTypes.length == 1) {
                    if (RemoteFunctionContext.class.equals(paramTypes[0])) {
                        args = new Object[] { context };
                    } else {
                        args = new Object[] { convertInput(inputNode, paramTypes[0], mapper) };
                    }
                } else {
                    if (RemoteFunctionContext.class.equals(paramTypes[0])) {
                        args = new Object[] { context, convertInput(inputNode, paramTypes[1], mapper) };
                    } else {
                        args = new Object[] { convertInput(inputNode, paramTypes[0], mapper), context };
                    }
                }
                try {
                    return method.invoke(bean, args);
                } catch (InvocationTargetException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof Exception) {
                        throw (Exception) cause;
                    }
                    if (cause instanceof Error) {
                        throw (Error) cause;
                    }
                    throw e;
                }
            }
        });
    }

    /**
     * Dispatches a webhook call for {@code apiName}, verifying any configured HMAC signature,
     * invoking the registered handler, and returning JSON {@code {"success": true, "resultJson": ...}}.
     *
     * @throws LoambaseException with status 401 on signature failure or 404 when no handler is registered
     */
    public String dispatch(String apiName, Map<String, String> headers, String rawBody) {
        if (verifier != null) {
            verifier.verifyOrThrow(headers, rawBody);
        }
        JsonNode root = parseBody(rawBody);
        String resolvedApiName = firstNonEmpty(
                apiName,
                RemoteFunctionVerifier.findHeaderIgnoreCase(headers, "X-Loambase-Function"),
                textField(root, "apiName"),
                textField(root, "handlerName"),
                textField(root, "functionName"));
        if (resolvedApiName == null) {
            throw new LoambaseException("Missing remote function apiName", 400, "INVALID_REQUEST", null, null, null);
        }

        RegisteredHandler handler = handlers.get(resolvedApiName);
        if (handler == null) {
            throw new LoambaseException(
                    "Remote function handler not registered: " + resolvedApiName,
                    404,
                    "FUNCTION_NOT_FOUND",
                    null,
                    null,
                    null);
        }

        JsonNode inputNode = extractInputNode(root);
        RemoteFunctionContext context = RemoteFunctionContext.builder()
                .apiName(resolvedApiName)
                .objectName(firstNonEmpty(
                        textField(root, "objectName"),
                        RemoteFunctionVerifier.findHeaderIgnoreCase(headers, "X-Loambase-Object-Name")))
                .primaryKey(firstNonEmpty(
                        textField(root, "primaryKey"),
                        textField(root, "primaryKeyValue"),
                        RemoteFunctionVerifier.findHeaderIgnoreCase(headers, "X-Loambase-Primary-Key")))
                .traceId(firstNonEmpty(
                        textField(root, "traceId"),
                        textField(root, "trace_id"),
                        RemoteFunctionVerifier.findHeaderIgnoreCase(headers, "X-Trace-Id")))
                .traceparent(firstNonEmpty(
                        textField(root, "traceparent"),
                        RemoteFunctionVerifier.findHeaderIgnoreCase(headers, "traceparent")))
                .build();

        Map<String, Object> envelope = new LinkedHashMap<String, Object>();
        try {
            Object result = handler.invoke(inputNode, context, objectMapper);
            envelope.put("success", Boolean.TRUE);
            envelope.put("resultJson", result);
        } catch (LoambaseException e) {
            envelope.put("success", Boolean.FALSE);
            envelope.put("errorCode", e.getErrorCode() != null ? e.getErrorCode() : "FUNCTION_EXECUTION_ERROR");
            envelope.put("error", e.getMessage());
        } catch (Exception e) {
            envelope.put("success", Boolean.FALSE);
            envelope.put("errorCode", "FUNCTION_EXECUTION_ERROR");
            envelope.put("error", e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        }
        return toJson(envelope);
    }

    /**
     * Dispatches a webhook call resolving {@code apiName} from the request payload or
     * {@code X-Loambase-Function} header.
     */
    public String dispatch(Map<String, String> headers, String rawBody) {
        return dispatch(null, headers, rawBody);
    }

    private JsonNode parseBody(String rawBody) {
        if (rawBody == null || rawBody.trim().isEmpty()) {
            return objectMapper.createObjectNode();
        }
        try {
            JsonNode parsed = objectMapper.readTree(rawBody);
            return parsed != null ? parsed : objectMapper.createObjectNode();
        } catch (IOException e) {
            throw new LoambaseException(
                    "Invalid JSON payload for remote function invocation: " + e.getMessage(),
                    400,
                    "INVALID_JSON",
                    e);
        }
    }

    private static JsonNode extractInputNode(JsonNode root) {
        if (root == null || root.isNull()) {
            return null;
        }
        if (root.isObject()) {
            if (root.has("input")) {
                return root.get("input");
            }
            if (root.has("inputJson")) {
                return root.get("inputJson");
            }
        }
        return root;
    }

    @SuppressWarnings("unchecked")
    private static <T> T convertInput(JsonNode inputNode, Class<T> targetType, ObjectMapper mapper)
            throws JsonProcessingException {
        if (targetType == null || Void.class.equals(targetType) || void.class.equals(targetType)) {
            return null;
        }
        if (JsonNode.class.isAssignableFrom(targetType)) {
            return (T) (inputNode != null ? inputNode : mapper.createObjectNode());
        }
        if (inputNode == null || inputNode.isNull()) {
            return null;
        }
        return mapper.treeToValue(inputNode, targetType);
    }

    private String toJson(Map<String, Object> envelope) {
        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize remote function response", e);
        }
    }

    private static String textField(JsonNode node, String field) {
        if (node == null || !node.isObject() || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        String text = node.get(field).asText();
        return text == null || text.trim().isEmpty() ? null : text.trim();
    }

    private static String firstNonEmpty(String... values) {
        if (values == null) {
            return null;
        }
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) {
                return v.trim();
            }
        }
        return null;
    }

    private interface RegisteredHandler {
        Object invoke(JsonNode inputNode, RemoteFunctionContext context, ObjectMapper mapper) throws Exception;
    }

    public static final class Builder {
        private String secret;
        private RemoteFunctionVerifier verifier;
        private ObjectMapper objectMapper;

        public Builder secret(String secret) {
            this.secret = secret;
            return this;
        }

        public Builder verifier(RemoteFunctionVerifier verifier) {
            this.verifier = verifier;
            return this;
        }

        public Builder objectMapper(ObjectMapper objectMapper) {
            this.objectMapper = objectMapper;
            return this;
        }

        public RemoteFunctionDispatcher build() {
            RemoteFunctionVerifier effectiveVerifier = this.verifier;
            if (effectiveVerifier == null && this.secret != null && !this.secret.trim().isEmpty()) {
                effectiveVerifier = new RemoteFunctionVerifier(this.secret.trim());
            }
            return new RemoteFunctionDispatcher(effectiveVerifier, this.objectMapper);
        }
    }
}
