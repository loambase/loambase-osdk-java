package com.loambase.osdk.runtime.remote;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a Java method as a LoamBase Remote External Function handler discoverable by
 * {@link RemoteFunctionDispatcher#registerBean(Object)} and Spring Boot auto-configuration.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface LoambaseFunction {

    /**
     * Ontology Function API name registered in LoamBase (e.g. {@code "calc_equipment_risk_score"}).
     */
    String apiName();
}
