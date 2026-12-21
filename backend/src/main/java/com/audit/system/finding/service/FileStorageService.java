package com.audit.system.finding.service;

import com.audit.system.common.exception.BusinessRuleViolationException;
import jakarta.persistence.EntityNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Year;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
public class FileStorageService {

    private static final int MAX_FILE_SIZE_BYTES = 10 * 1024 * 1024; // 10 MB

    private static final Map<String, String> ALLOWED_CONTENT_TYPES = Map.of(
            "application/pdf", ".pdf",
            "image/jpeg", ".jpg",
            "image/png", ".png"
    );

    private final Path rootLocation;

    public FileStorageService(@Value("${app.storage.evidence-dir}") String evidenceDir) {
        this.rootLocation = Path.of(evidenceDir).toAbsolutePath().normalize();
    }

    public StoredFile store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessRuleViolationException("Uploaded file must not be empty");
        }

        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new MaxUploadSizeExceededException(MAX_FILE_SIZE_BYTES);
        }

        String contentType = normalizeContentType(file.getContentType());
        String extension = ALLOWED_CONTENT_TYPES.get(contentType);
        if (extension == null) {
            throw new BusinessRuleViolationException("Unsupported file type. Allowed formats: PDF, JPG, PNG");
        }

        byte[] bytes;
        try (InputStream input = file.getInputStream()) {
            bytes = input.readNBytes(MAX_FILE_SIZE_BYTES + 1);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read uploaded file", e);
        }

        if (bytes.length == 0) {
            throw new BusinessRuleViolationException("Uploaded file must not be empty");
        }
        if (bytes.length > MAX_FILE_SIZE_BYTES) {
            throw new MaxUploadSizeExceededException(MAX_FILE_SIZE_BYTES);
        }

        validateMagicBytes(bytes, contentType);

        String originalFileName = sanitizeFileName(file.getOriginalFilename(), extension);
        String checksumSha256 = sha256Hex(bytes);
        String relativePath = Year.now().getValue() + "/" + UUID.randomUUID() + extension;
        Path targetPath = resolveSafePath(relativePath);

        try {
            Files.createDirectories(targetPath.getParent());
            var output = Files.newOutputStream(targetPath, StandardOpenOption.CREATE_NEW);
            try (output) {
                output.write(bytes);
            } catch (IOException ex) {
                deleteQuietly(relativePath);
                throw ex;
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to store evidence file on disk", e);
        }

        return new StoredFile(
                originalFileName,
                relativePath,
                contentType,
                bytes.length,
                checksumSha256
        );
    }

    public Resource loadVerified(String storagePath, long expectedSize, String expectedChecksum) {
        // Serve the same bounded snapshot that was checked, even if the file changes later.
        byte[] bytes = readFile(storagePath);
        if (bytes.length != expectedSize || !sha256Hex(bytes).equalsIgnoreCase(expectedChecksum)) {
            throw new BusinessRuleViolationException("Evidence integrity check failed");
        }
        return new ByteArrayResource(bytes);
    }

    public String calculateSha256(String storagePath) {
        return sha256Hex(readFile(storagePath));
    }

    private byte[] readFile(String storagePath) {
        Path path = resolveSafePath(storagePath);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new EntityNotFoundException("Evidence file not found on storage");
        }
        try (InputStream input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(MAX_FILE_SIZE_BYTES + 1);
            if (bytes.length > MAX_FILE_SIZE_BYTES) {
                throw new BusinessRuleViolationException("Stored evidence exceeds the file size limit");
            }
            return bytes;
        } catch (NoSuchFileException ex) {
            throw new EntityNotFoundException("Evidence file not found on storage");
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to read evidence", ex);
        }
    }

    public void deleteQuietly(String storagePath) {
        if (storagePath == null || storagePath.isBlank()) {
            return;
        }
        try {
            Path filePath = resolveSafePath(storagePath);
            Files.deleteIfExists(filePath);
        } catch (IOException | RuntimeException ex) {
            log.warn("Failed to clean up evidence {}", storagePath, ex);
        }
    }

    private Path resolveSafePath(String storagePath) {
        if (storagePath == null || !storagePath.matches("[0-9]{4}/[0-9a-f-]{36}\\.(pdf|jpg|png)")) {
            throw new BusinessRuleViolationException("Invalid storage path");
        }
        Path resolved = rootLocation.resolve(storagePath);
        if (Files.isSymbolicLink(resolved.getParent()) || Files.isSymbolicLink(resolved)) {
            throw new BusinessRuleViolationException("Invalid storage path");
        }
        return resolved;
    }

    private String normalizeContentType(String contentType) {
        if (contentType == null) {
            return "";
        }
        int semicolonIndex = contentType.indexOf(';');
        String baseType = semicolonIndex >= 0 ? contentType.substring(0, semicolonIndex) : contentType;
        return baseType.strip().toLowerCase(Locale.ROOT);
    }

    private void validateMagicBytes(byte[] bytes, String contentType) {
        boolean matches = switch (contentType) {
            case "application/pdf" -> bytes.length >= 5
                    && bytes[0] == 0x25 // %
                    && bytes[1] == 0x50 // P
                    && bytes[2] == 0x44 // D
                    && bytes[3] == 0x46 // F
                    && bytes[4] == 0x2D; // -
            case "image/png" -> bytes.length >= 8
                    && bytes[0] == (byte) 0x89
                    && bytes[1] == 0x50
                    && bytes[2] == 0x4E
                    && bytes[3] == 0x47
                    && bytes[4] == 0x0D
                    && bytes[5] == 0x0A
                    && bytes[6] == 0x1A
                    && bytes[7] == 0x0A;
            case "image/jpeg" -> bytes.length >= 3
                    && bytes[0] == (byte) 0xFF
                    && bytes[1] == (byte) 0xD8
                    && bytes[2] == (byte) 0xFF;
            default -> false;
        };

        if (!matches) {
            throw new BusinessRuleViolationException("File content does not match declared type: " + contentType);
        }
    }

    private String sanitizeFileName(String rawName, String fallbackExtension) {
        if (rawName == null || rawName.isBlank()) {
            return "evidence" + fallbackExtension;
        }
        String path = rawName.replace('\\', '/');
        String name = path.substring(path.lastIndexOf('/') + 1)
                .replaceAll("[\\p{Cntrl}\\p{Cf}<>:\"|?*]", "_").strip();
        int dot = name.lastIndexOf('.');
        String extension = fallbackExtension;
        if (dot >= 0) {
            String suffix = name.substring(dot).toLowerCase(Locale.ROOT);
            if (suffix.equals(extension) || (extension.equals(".jpg") && suffix.equals(".jpeg"))) {
                extension = suffix;
                name = name.substring(0, dot);
            }
        }
        name = name.replaceAll("^[. ]+|[. ]+$", "");
        if (name.isBlank()) {
            name = "evidence";
        }
        int limit = Math.min(255 - extension.length(), name.codePointCount(0, name.length()));
        return name.substring(0, name.offsetByCodePoints(0, limit)) + extension;
    }

    private String sha256Hex(byte[] bytes) {
        MessageDigest digest = newSha256Digest();
        return HexFormat.of().formatHex(digest.digest(bytes));
    }

    private MessageDigest newSha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }

    public record StoredFile(
            String fileName,
            String storagePath,
            String contentType,
            long fileSize,
            String checksumSha256
    ) {
    }
}
