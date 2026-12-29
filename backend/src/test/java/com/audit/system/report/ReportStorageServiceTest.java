package com.audit.system.report;

import com.audit.system.common.exception.BusinessRuleViolationException;
import com.audit.system.report.service.ReportStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportStorageServiceTest {
    @TempDir Path root;

    @Test
    void rejectsPathsOutsideStorageAndLinks() throws Exception {
        var storage = new ReportStorageService(root);
        Path file = Files.writeString(root.resolve("original.pdf"), "original");
        String name = UUID.randomUUID() + ".pdf";
        Files.createSymbolicLink(root.resolve(name), file);
        for (String invalid : new String[]{name, "../original.pdf", file.toString(), "other.pdf", "a".repeat(36) + ".pdf"}) {
            assertThatThrownBy(() -> storage.read(invalid)).isInstanceOf(BusinessRuleViolationException.class);
        }
        assertThat(file).hasContent("original");
    }

    @Test
    void rejectsEmptyReportsOnWriteButReadsTruncatedFilesForIntegrityChecks() throws Exception {
        var storage = new ReportStorageService(root);
        assertThatThrownBy(() -> storage.store(new byte[0])).isInstanceOf(BusinessRuleViolationException.class);
        String name = UUID.randomUUID() + ".pdf";
        Files.createFile(root.resolve(name));
        assertThat(storage.read(name)).isEmpty();
    }

    @Test
    void writingTwiceKeepsBothFilesAndCleanupOnlyDeletesItsOwnFile() {
        var storage = new ReportStorageService(root);
        byte[] pdf = "%PDF-1.7".getBytes();
        var first = storage.store(pdf);
        var second = storage.store(pdf);
        assertThat(first.storagePath()).isNotEqualTo(second.storagePath());
        assertThat(first.checksum()).isEqualTo(second.checksum()).hasSize(64);
        storage.deleteQuietly(first.storagePath());
        assertThat(root.resolve(first.storagePath())).doesNotExist();
        assertThat(storage.read(second.storagePath())).isEqualTo(pdf);
    }
}
