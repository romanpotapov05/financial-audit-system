package com.audit.system.report.service;

import com.audit.system.common.exception.BusinessRuleViolationException;
import jakarta.persistence.EntityNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.regex.Pattern;

@Slf4j
@Service
public class ReportStorageService {
    private static final int MAX_BYTES = 32 * 1024 * 1024;
    private static final Pattern FILE_NAME = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.pdf");
    private final Path root;

    public ReportStorageService(
            @Value("${app.storage.report-dir:${REPORT_DIR:${user.home}/.financial-audit-system/reports}}") Path directory
    ) {
        this.root = directory.toAbsolutePath().normalize();
    }

    public StoredReport store(byte[] pdf) {
        if (pdf.length == 0) {
            throw new BusinessRuleViolationException("Report cannot be empty");
        }
        checkMaxSize(pdf.length);
        String name = UUID.randomUUID() + ".pdf";
        String checksum = sha256(pdf);
        Path path = resolve(name);
        try {
            Files.createDirectories(root);
            var output = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW);
            try (output) {
                output.write(pdf);
            } catch (IOException ex) {
                deleteQuietly(name);
                throw ex;
            }
            return new StoredReport(name, pdf.length, checksum);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to store audit report", ex);
        }
    }

    public byte[] read(String name) {
        Path path = resolve(name);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new EntityNotFoundException("Report file not found on storage");
        }
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            byte[] pdf = input.readNBytes(MAX_BYTES + 1);
            checkMaxSize(pdf.length);
            return pdf;
        } catch (NoSuchFileException ex) {
            throw new EntityNotFoundException("Report file not found on storage");
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to read audit report", ex);
        }
    }

    public void deleteQuietly(String name) {
        try {
            Files.deleteIfExists(resolve(name));
        } catch (IOException | RuntimeException ex) {
            log.warn("Failed to clean up report {}", name, ex);
        }
    }

    private Path resolve(String name) {
        if (name == null || !FILE_NAME.matcher(name).matches() || Files.isSymbolicLink(root)
                || Files.isSymbolicLink(root.resolve(name))) {
            throw new BusinessRuleViolationException("Invalid report storage path");
        }
        return root.resolve(name);
    }

    private void checkMaxSize(int size) {
        if (size > MAX_BYTES) {
            throw new BusinessRuleViolationException("Report exceeds the 32 MiB size limit");
        }
    }

    public String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm not available", ex);
        }
    }

    public record StoredReport(String storagePath, long fileSize, String checksum) {
    }
}
