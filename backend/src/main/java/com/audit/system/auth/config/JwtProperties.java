package com.audit.system.auth.config;

import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties(prefix = "security.jwt")
@Validated
public record JwtProperties(
        @NotNull
        RSAPublicKey publicKey,
        @NotNull
        RSAPrivateKey privateKey,
        @Positive
        long expirationMinutes
) {

}