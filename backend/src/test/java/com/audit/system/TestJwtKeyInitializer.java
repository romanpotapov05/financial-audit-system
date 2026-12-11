package com.audit.system;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Map;

public class TestJwtKeyInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static final Path PRIVATE_KEY_PATH;
    private static final Path PUBLIC_KEY_PATH;

    static {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair keyPair = generator.generateKeyPair();

            Path tempDir = Files.createTempDirectory("audit-test-jwt-");
            tempDir.toFile().deleteOnExit();

            PRIVATE_KEY_PATH = tempDir.resolve("private.pem");
            PUBLIC_KEY_PATH = tempDir.resolve("public.pem");
            PRIVATE_KEY_PATH.toFile().deleteOnExit();
            PUBLIC_KEY_PATH.toFile().deleteOnExit();

            Files.writeString(PRIVATE_KEY_PATH, toPem("PRIVATE KEY", keyPair.getPrivate().getEncoded()));
            Files.writeString(PUBLIC_KEY_PATH, toPem("PUBLIC KEY", keyPair.getPublic().getEncoded()));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Failed to generate test RSA key pair", e);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to write test RSA keys", e);
        }
    }

    @Override
    public void initialize(ConfigurableApplicationContext applicationContext) {
        applicationContext.getEnvironment().getPropertySources().addFirst(
                new MapPropertySource("test-jwt-keys", Map.of(
                        "security.jwt.private-key", "file:" + PRIVATE_KEY_PATH.toAbsolutePath(),
                        "security.jwt.public-key", "file:" + PUBLIC_KEY_PATH.toAbsolutePath()
                ))
        );
    }

    private static String toPem(String type, byte[] encoded) {
        String base64 = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                .encodeToString(encoded);
        return "-----BEGIN " + type + "-----\n" + base64 + "\n-----END " + type + "-----\n";
    }
}