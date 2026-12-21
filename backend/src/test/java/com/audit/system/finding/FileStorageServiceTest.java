package com.audit.system.finding;

import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.finding.service.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.*;

class FileStorageServiceTest {
    @TempDir Path root;
    private FileStorageService storage;

    @BeforeEach
    void init() {
        storage = new FileStorageService(root.toString());
    }

    @Test
    void rejectsEmptySpoofedAndOversizedFilesBeforeWriting() {
        assertThatThrownBy(() -> store("empty.pdf", "application/pdf", new byte[0]))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> store("fake.jpg", "image/jpeg", "%PDF-".getBytes()))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> store("bad.html", "text/html", "<html>".getBytes()))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> store("big.png", "image/png", new byte[10 * 1024 * 1024 + 1]))
                .isInstanceOf(MaxUploadSizeExceededException.class);
        assertThat(root).isEmptyDirectory();
    }

    @Test
    void acceptsPngAtLimitAndSanitizesName() {
        byte[] bytes = new byte[10 * 1024 * 1024];
        System.arraycopy(HexFormat.of().parseHex("89504e470d0a1a0a"), 0, bytes, 0, 8);
        var saved = store("C:\\tmp\\scan\r\n.exe", "IMAGE/PNG; charset=binary", bytes);
        assertThat(saved.fileName()).isEqualTo("scan__.exe.png");
        assertThat(saved.fileSize()).isEqualTo(bytes.length);
        assertThat(saved.checksumSha256()).matches("[0-9a-f]{64}");
        assertThat(root.resolve(saved.storagePath())).hasBinaryContent(bytes);
    }

    @Test
    void preservesJpegExtensionAndDoesNotOverwriteSameNamedFile() {
        byte[] image = HexFormat.of().parseHex("ffd8ffe0");
        var first = store("scan.jpeg", "image/jpeg", image);
        var second = store("scan.jpeg", "image/jpeg", image);
        assertThat(first.fileName()).isEqualTo("scan.jpeg");
        assertThat(second.storagePath()).isNotEqualTo(first.storagePath());
        assertThat(second.checksumSha256()).isEqualTo(first.checksumSha256());
    }

    @Test
    void rejectsTraversalAndSymbolicLinks() throws IOException {
        assertThatThrownBy(() -> storage.calculateSha256("../outside.pdf"))
                .isInstanceOf(BusinessRuleViolationException.class);
        var saved = store("doc.pdf", "application/pdf", "%PDF-1.7".getBytes());
        Path file = root.resolve(saved.storagePath());
        Files.delete(file);
        Files.createSymbolicLink(file, root.resolve("other"));
        assertThatThrownBy(() -> storage.calculateSha256(saved.storagePath()))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    private FileStorageService.StoredFile store(String name, String type, byte[] bytes) {
        return storage.store(new MockMultipartFile("file", name, type, bytes));
    }
}
