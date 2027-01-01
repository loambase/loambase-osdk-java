package com.loambase.osdk.spring;

import static org.assertj.core.api.Assertions.assertThat;

import com.loambase.osdk.runtime.LoambaseClient;
import com.loambase.osdk.runtime.auth.PatTokenProvider;
import com.loambase.osdk.runtime.auth.ServicePrincipalTokenProvider;
import com.loambase.osdk.runtime.auth.TokenProvider;
import com.loambase.osdk.runtime.http.HttpResponse;
import com.loambase.osdk.runtime.http.HttpTransport;
import com.loambase.osdk.runtime.remote.LoambaseFunction;
import com.loambase.osdk.runtime.remote.RemoteFunctionContext;
import com.loambase.osdk.runtime.remote.RemoteFunctionDispatcher;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

class LoambaseOsdkAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(LoambaseOsdkAutoConfiguration.class));

    @Test
    void registersClientWithPatConfiguration() {
        contextRunner
                .withPropertyValues(
                        "loambase.osdk.base-url=https://api.loambase.example.com/",
                        "loambase.osdk.token=pat_boot2_test",
                        "loambase.osdk.workspace-id=ws_boot2",
                        "loambase.osdk.tenant-id=tenant_boot2")
                .run(context -> {
                    assertThat(context).hasSingleBean(LoambaseClient.class);
                    assertThat(context).hasSingleBean(HttpTransport.class);
                    assertThat(context).hasSingleBean(TokenProvider.class);
                    assertThat(context.getBean(TokenProvider.class)).isInstanceOf(PatTokenProvider.class);

                    LoambaseClient client = context.getBean(LoambaseClient.class);
                    assertThat(client.getBaseUrl()).isEqualTo("https://api.loambase.example.com");
                    assertThat(client.getWorkspaceId()).isEqualTo("ws_boot2");
                    assertThat(client.getTenantId()).isEqualTo("tenant_boot2");
                });
    }

    @Test
    void registersServicePrincipalTokenProviderWhenOAuthConfigured() {
        contextRunner
                .withPropertyValues(
                        "loambase.osdk.base-url=https://api.loambase.example.com",
                        "loambase.osdk.tenant-id=tenant_boot2",
                        "loambase.osdk.oauth.client-id=sp-id",
                        "loambase.osdk.oauth.client-secret=sp-secret")
                .run(context -> {
                    assertThat(context).hasSingleBean(LoambaseClient.class);
                    assertThat(context.getBean(TokenProvider.class)).isInstanceOf(ServicePrincipalTokenProvider.class);
                    ServicePrincipalTokenProvider sp = (ServicePrincipalTokenProvider) context.getBean(TokenProvider.class);
                    assertThat(sp.getTokenEndpoint()).isEqualTo("https://api.loambase.example.com/api/v1/iam/oauth/token");
                    assertThat(sp.getTenantId()).isEqualTo("tenant_boot2");
                    assertThat(sp.isFormEncoded()).isTrue();
                });
    }

    @Test
    void backsOffWhenDisabledOrBaseUrlMissing() {
        contextRunner.run(context -> assertThat(context).doesNotHaveBean(LoambaseClient.class));

        contextRunner
                .withPropertyValues(
                        "loambase.osdk.enabled=false",
                        "loambase.osdk.base-url=https://api.loambase.example.com",
                        "loambase.osdk.token=pat_disabled")
                .run(context -> assertThat(context).doesNotHaveBean(LoambaseClient.class));
    }

    @Test
    void honorsUserProvidedTransportBean() {
        contextRunner
                .withUserConfiguration(CustomTransportConfig.class)
                .withPropertyValues(
                        "loambase.osdk.base-url=https://api.loambase.example.com",
                        "loambase.osdk.token=pat_custom")
                .run(context -> {
                    assertThat(context).hasSingleBean(HttpTransport.class);
                    assertThat(context.getBean(HttpTransport.class)).isSameAs(CustomTransportConfig.CUSTOM);
                });
    }

    @Test
    void autoRegistersRemoteFunctionDispatcherAndScansAnnotatedBeans() {
        contextRunner
                .withUserConfiguration(SampleRemoteFunctionConfig.class)
                .withPropertyValues("loambase.osdk.remote-function-secret=boot2-hmac-secret")
                .run(context -> {
                    assertThat(context).hasSingleBean(RemoteFunctionDispatcher.class);
                    RemoteFunctionDispatcher dispatcher = context.getBean(RemoteFunctionDispatcher.class);
                    assertThat(dispatcher.getVerifier()).isNotNull();
                    assertThat(dispatcher.hasHandler("boot2_echo")).isTrue();

                    String body = "{\"input\":{\"text\":\"hello-boot2\"},\"primaryKey\":\"EQ-002\"}";
                    String ts = String.valueOf(Instant.now().getEpochSecond());
                    String sig = dispatcher.getVerifier().sign(ts, body);
                    Map<String, String> headers = new LinkedHashMap<String, String>();
                    headers.put("X-Loambase-Timestamp", ts);
                    headers.put("X-Loambase-Signature", sig);
                    String resp = dispatcher.dispatch("boot2_echo", headers, body);
                    assertThat(resp).contains("\"success\":true");
                    assertThat(resp).contains("hello-boot2:EQ-002");
                });
    }

    @Configuration
    static class SampleRemoteFunctionConfig {
        @Bean
        SampleHandler sampleHandler() {
            return new SampleHandler();
        }
    }

    static class SampleHandler {
        @LoambaseFunction(apiName = "boot2_echo")
        String echo(Map<String, Object> input, RemoteFunctionContext ctx) {
            return input.get("text") + ":" + ctx.getPrimaryKey();
        }
    }

    @Configuration
    static class CustomTransportConfig {
        static final HttpTransport CUSTOM = new HttpTransport() {
            @Override
            public HttpResponse execute(String method, String url, Map<String, String> headers, String body) {
                return new HttpResponse(200, Collections.<String, List<String>>emptyMap(), "{}");
            }
        };

        @Bean
        HttpTransport customHttpTransport() {
            return CUSTOM;
        }
    }
}
