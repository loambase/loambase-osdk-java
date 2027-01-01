package com.loambase.osdk.spring;

import com.loambase.osdk.runtime.LoambaseClient;
import com.loambase.osdk.runtime.RequestObserver;
import com.loambase.osdk.runtime.auth.PatTokenProvider;
import com.loambase.osdk.runtime.auth.ServicePrincipalTokenProvider;
import com.loambase.osdk.runtime.auth.TokenProvider;
import com.loambase.osdk.runtime.http.HttpTransport;
import com.loambase.osdk.runtime.http.HttpUrlConnectionTransport;
import com.loambase.osdk.runtime.remote.LoambaseFunction;
import com.loambase.osdk.runtime.remote.RemoteFunctionDispatcher;
import java.lang.reflect.Method;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Spring Boot 3.x auto-configuration for {@link LoambaseClient}.
 */
@AutoConfiguration
@ConditionalOnClass(LoambaseClient.class)
@EnableConfigurationProperties(LoambaseOsdkProperties.class)
@ConditionalOnProperty(prefix = "loambase.osdk", name = "enabled", havingValue = "true", matchIfMissing = true)
public class LoambaseOsdkAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "loambase.osdk", name = "base-url")
    public HttpTransport loambaseHttpTransport(LoambaseOsdkProperties properties) {
        return new HttpUrlConnectionTransport(properties.getConnectTimeoutMs(), properties.getReadTimeoutMs());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "loambase.osdk", name = "base-url")
    public TokenProvider loambaseTokenProvider(
            LoambaseOsdkProperties properties,
            HttpTransport httpTransport) {
        if (properties.getOauth().isConfigured()) {
            var oauth = properties.getOauth();
            String resolvedEndpoint = oauth.resolveTokenEndpoint(properties.getBaseUrl());
            if (resolvedEndpoint != null) {
                String resolvedTenantId = (oauth.getTenantId() != null && !oauth.getTenantId().isBlank())
                        ? oauth.getTenantId().trim()
                        : properties.getTenantId();
                return ServicePrincipalTokenProvider.builder()
                        .tokenEndpoint(resolvedEndpoint)
                        .clientId(oauth.getClientId())
                        .clientSecret(oauth.getClientSecret())
                        .scope(oauth.getScope())
                        .tenantId(resolvedTenantId)
                        .refreshMarginSeconds(oauth.getRefreshMarginSeconds())
                        .formEncoded(oauth.isFormEncoded())
                        .transport(httpTransport)
                        .build();
            }
        }
        if (properties.getToken() != null && !properties.getToken().isBlank()) {
            return new PatTokenProvider(properties.getToken());
        }
        return () -> null;
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "loambase.osdk", name = "base-url")
    public LoambaseClient loambaseClient(
            LoambaseOsdkProperties properties,
            HttpTransport httpTransport,
            ObjectProvider<TokenProvider> tokenProvider,
            ObjectProvider<RequestObserver> requestObserver) {
        var builder = LoambaseClient.builder()
                .baseUrl(properties.getBaseUrl())
                .workspaceId(properties.getWorkspaceId())
                .tenantId(properties.getTenantId())
                .transport(httpTransport);
        TokenProvider resolvedTokenProvider = tokenProvider.getIfAvailable();
        if (resolvedTokenProvider != null) {
            builder.tokenProvider(resolvedTokenProvider);
        }
        RequestObserver resolvedObserver = requestObserver.getIfAvailable();
        if (resolvedObserver != null) {
            builder.requestObserver(resolvedObserver);
        }
        return builder.build();
    }

    @Bean
    @ConditionalOnMissingBean
    public RemoteFunctionDispatcher loambaseRemoteFunctionDispatcher(LoambaseOsdkProperties properties) {
        var builder = RemoteFunctionDispatcher.builder();
        if (properties.getRemoteFunctionSecret() != null && !properties.getRemoteFunctionSecret().isBlank()) {
            builder.secret(properties.getRemoteFunctionSecret());
        }
        return builder.build();
    }

    @Bean
    public SmartInitializingSingleton loambaseRemoteFunctionBeanRegistrar(
            ListableBeanFactory beanFactory,
            RemoteFunctionDispatcher dispatcher) {
        return () -> {
            String[] beanNames = beanFactory.getBeanNamesForType(Object.class, false, false);
            for (String beanName : beanNames) {
                Class<?> beanType = beanFactory.getType(beanName, false);
                if (beanType == null
                        || RemoteFunctionDispatcher.class.isAssignableFrom(beanType)
                        || !hasLoambaseFunctionMethod(beanType)) {
                    continue;
                }
                dispatcher.registerBean(beanFactory.getBean(beanName));
            }
        };
    }

    private static boolean hasLoambaseFunctionMethod(Class<?> type) {
        Class<?> current = type;
        while (current != null && current != Object.class) {
            for (Method method : current.getDeclaredMethods()) {
                if (method.isAnnotationPresent(LoambaseFunction.class)) {
                    return true;
                }
            }
            current = current.getSuperclass();
        }
        return false;
    }
}
