# LoamBase OSDK for Java

Open-source (Apache-2.0) Java runtime and Spring Boot starters for the LoamBase Ontology SDK (OSDK).

## Modules

| Artifact | Target JDK | Classfile Major | Description |
| :--- | :---: | :---: | :--- |
| `com.loambase.osdk:loambase-osdk-runtime` | JDK 8+ | `52` | Core runtime client (`HttpURLConnection` transport, PAT & OAuth2 Service Principal auth, Filter AST, ObjectSet, Actions 2PC, Metrics, Functions, TimeSeries, CLS masking) |
| `com.loambase.osdk:loambase-osdk-spring-boot2-starter` | JDK 8+ | `52` | Spring Boot 2.7 auto-configuration (`META-INF/spring.factories`) |
| `com.loambase.osdk:loambase-osdk-spring-boot-starter` | JDK 17+ | `61` | Spring Boot 3.4 auto-configuration (`AutoConfiguration.imports`) |

## Quickstart (Core Runtime)

```xml
<dependency>
  <groupId>com.loambase.osdk</groupId>
  <artifactId>loambase-osdk-runtime</artifactId>
  <version>0.2.0</version>
</dependency>
```

```java
LoambaseClient client = LoambaseClient.builder()
    .baseUrl("https://api.loambase.example.com")
    .token(System.getenv("LOAMBASE_TOKEN"))
    .workspaceId("ws_prod")
    .build();

PageResult<Map<String, Object>> page = client.rawObjectSet("tck_equipment")
    .where(FilterExpr.and(
        FilterExpr.eq("status", "RUNNING"),
        FilterExpr.gte("oee_pct", 80)))
    .orderBy(SortSpec.desc("oee_pct"))
    .limit(20)
    .fetchPage();
```

## Spring Boot Configuration

Recommended for production backend services (OAuth2 Service Principal `client_credentials` — no `X-Tenant-Id` required):

```yaml
loambase:
  osdk:
    base-url: https://api.loambase.example.com
    workspace-id: ws_prod
    oauth:
      client-id: ${LOAMBASE_CLIENT_ID}
      client-secret: ${LOAMBASE_CLIENT_SECRET}
```

Or for local development using a short-lived Personal Access Token (PAT):

```yaml
loambase:
  osdk:
    base-url: https://api.loambase.example.com
    token: ${LOAMBASE_TOKEN}
    workspace-id: ws_prod
```

## Building & Testing

```bash
mvn -f osdk/runtimes/java/pom.xml clean package
```

## License

Apache License, Version 2.0 — see [LICENSE](LICENSE).
