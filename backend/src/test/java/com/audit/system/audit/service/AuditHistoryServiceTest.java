package com.audit.system.audit.service;

import com.audit.system.audit.dto.AuditRevisionResponse;
import com.audit.system.audit.entity.Audit;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.audit.repository.AuditRepository;
import com.audit.system.common.audit.CustomRevisionEntity;
import com.audit.system.user.entity.Department;
import com.audit.system.user.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import org.hibernate.envers.AuditReader;
import org.hibernate.envers.AuditReaderFactory;
import org.hibernate.envers.RevisionType;
import org.hibernate.envers.query.AuditQuery;
import org.hibernate.envers.query.AuditQueryCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuditHistoryServiceTest {

    @Mock
    private EntityManager entityManager;
    @Mock
    private AuditRepository auditRepository;
    @Mock
    private AuditReader auditReader;
    @Mock
    private AuditQueryCreator auditQueryCreator;
    @Mock
    private AuditQuery auditQuery;

    @InjectMocks
    private AuditHistoryService auditHistoryService;

    @Test
    void getAuditHistory_whenAuditDoesNotExist_throwsEntityNotFound() {
        when(auditRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> auditHistoryService.getAuditHistory(99L))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessageContaining("Audit not found with id: 99");

        verifyNoInteractions(entityManager);
    }

    @Test
    void getAuditHistory_whenRevisionsExist_mapsAllFieldsInOrder() {
        Department department = Department.builder().id(10L).build();
        User leadAuditor = User.builder().id(20L).build();
        User approver = User.builder().id(30L).build();

        Audit createdSnapshot = Audit.builder()
                .title("Q2 Audit")
                .status(AuditStatus.PLANNED)
                .department(department)
                .leadAuditor(leadAuditor)
                .build();
        Audit approvedSnapshot = Audit.builder()
                .title("Q2 Audit Final")
                .status(AuditStatus.COMPLETED)
                .department(department)
                .leadAuditor(leadAuditor)
                .approver(approver)
                .build();

        long createdAt = 1_700_000_000_000L;
        long approvedAt = 1_700_000_060_000L;

        Object[] firstRow = {
                createdSnapshot,
                mockRevision(1L, createdAt, "auditor@test.audit"),
                RevisionType.ADD
        };
        Object[] secondRow = {
                approvedSnapshot,
                mockRevision(2L, approvedAt, "manager@test.audit"),
                RevisionType.MOD
        };

        when(auditRepository.existsById(1L)).thenReturn(true);
        stubEnversQuery(List.of(firstRow, secondRow));

        try (MockedStatic<AuditReaderFactory> factory = mockStatic(AuditReaderFactory.class)) {
            factory.when(() -> AuditReaderFactory.get(entityManager)).thenReturn(auditReader);

            List<AuditRevisionResponse> actual = auditHistoryService.getAuditHistory(1L);

            assertThat(actual).containsExactly(
                    new AuditRevisionResponse(
                            1L,
                            "ADD",
                            Instant.ofEpochMilli(createdAt),
                            "auditor@test.audit",
                            AuditStatus.PLANNED,
                            "Q2 Audit",
                            10L,
                            20L,
                            null
                    ),
                    new AuditRevisionResponse(
                            2L,
                            "MOD",
                            Instant.ofEpochMilli(approvedAt),
                            "manager@test.audit",
                            AuditStatus.COMPLETED,
                            "Q2 Audit Final",
                            10L,
                            20L,
                            30L
                    )
            );
        }

        verify(auditQueryCreator).forRevisionsOfEntity(Audit.class, false, true);
        verify(auditQuery).add(any());
        verify(auditQuery).addOrder(any());
        verify(auditQuery).getResultList();
    }

    @Test
    void getAuditHistory_whenAuditSnapshotOrRelationsAreNull_mapsNullFieldsSafely() {
        Audit auditWithoutRelations = Audit.builder()
                .title("Minimal Audit")
                .status(AuditStatus.PLANNED)
                .build();

        long ts1 = 1_700_000_000_000L;
        long ts2 = 1_700_000_060_000L;

        Object[] minimalRow = {
                auditWithoutRelations,
                mockRevision(1L, ts1, "auditor@test.audit"),
                RevisionType.ADD
        };
        Object[] deletedRow = {
                null,
                mockRevision(2L, ts2, "admin@test.audit"),
                RevisionType.DEL
        };

        when(auditRepository.existsById(1L)).thenReturn(true);
        stubEnversQuery(List.of(minimalRow, deletedRow));

        try (MockedStatic<AuditReaderFactory> factory = mockStatic(AuditReaderFactory.class)) {
            factory.when(() -> AuditReaderFactory.get(entityManager)).thenReturn(auditReader);

            List<AuditRevisionResponse> actual = auditHistoryService.getAuditHistory(1L);

            assertThat(actual).containsExactly(
                    new AuditRevisionResponse(
                            1L,
                            "ADD",
                            Instant.ofEpochMilli(ts1),
                            "auditor@test.audit",
                            AuditStatus.PLANNED,
                            "Minimal Audit",
                            null,
                            null,
                            null
                    ),
                    new AuditRevisionResponse(
                            2L,
                            "DEL",
                            Instant.ofEpochMilli(ts2),
                            "admin@test.audit",
                            null,
                            null,
                            null,
                            null,
                            null
                    )
            );
        }
    }

    @Test
    void getAuditHistory_whenNoRevisionsFound_returnsEmptyList() {
        when(auditRepository.existsById(1L)).thenReturn(true);
        stubEnversQuery(List.of());

        try (MockedStatic<AuditReaderFactory> factory = mockStatic(AuditReaderFactory.class)) {
            factory.when(() -> AuditReaderFactory.get(entityManager)).thenReturn(auditReader);

            List<AuditRevisionResponse> actual = auditHistoryService.getAuditHistory(1L);

            assertThat(actual).isEmpty();
        }
    }

    private void stubEnversQuery(List<Object[]> revisions) {
        when(auditReader.createQuery()).thenReturn(auditQueryCreator);
        when(auditQueryCreator.forRevisionsOfEntity(Audit.class, false, true)).thenReturn(auditQuery);
        when(auditQuery.add(any())).thenReturn(auditQuery);
        when(auditQuery.addOrder(any())).thenReturn(auditQuery);
        when(auditQuery.getResultList()).thenReturn(revisions);
    }

    private CustomRevisionEntity mockRevision(Long rev, long timestamp, String username) {
        CustomRevisionEntity revEntity = mock(CustomRevisionEntity.class);
        when(revEntity.getRev()).thenReturn(rev);
        when(revEntity.getRevtstmp()).thenReturn(timestamp);
        when(revEntity.getUsername()).thenReturn(username);
        return revEntity;
    }
}