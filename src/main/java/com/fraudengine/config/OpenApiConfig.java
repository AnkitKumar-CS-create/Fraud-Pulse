package com.fraudengine.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(info = @Info(
        title = "FraudPulse API",
        version = "v1",
        description = "Submit synthetic transactions, inspect risk decisions, and retrieve fraud reports."
))
public class OpenApiConfig {
}
