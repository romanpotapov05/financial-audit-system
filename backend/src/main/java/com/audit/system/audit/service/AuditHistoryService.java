package com.audit.system.audit.service;

import com.audit.system.audit.dto.AuditRevisionResponse;
import com.audit.system.audit.entity.Audit;
import com.audit.system.audit.entity.AuditStatus;
import com.audit.system.audit.repository.AuditRepository;
import com.audit.system.common.audit.CustomRevisionEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.hibernate.envers.AuditReader;
import org.hibernate.envers.AuditReaderFactory;
import org.hibernate.envers.RevisionType;
import org.hibernate.envers.query.AuditEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuditHistoryService {

    private final EntityManager entityManager;
    private final AuditRepository auditRepository;

    public boolean wasLeadAuditor(Long auditId, Long userId) {
        AuditReader reader = AuditReaderFactory.get(entityManager);
        return !reader.createQuery()
                .forRevisionsOfEntity(Audit.class, false, false)
                .add(AuditEntity.id().eq(auditId))
                .add(AuditEntity.relatedId("leadAuditor").eq(userId))
                .addProjection(AuditEntity.revisionNumber())
                .setMaxResults(1)
                .getResultList().isEmpty();
    }

    @SuppressWarnings("unchecked")
    public List<AuditRevisionResponse> getAuditHistory(Long auditId) {
        if (!auditRepository.existsById(auditId)) {
            throw new EntityNotFoundException("Audit not found with id: " + auditId);
        }

        AuditReader auditReader = AuditReaderFactory.get(entityManager);

        List<Object[]> revisions = auditReader.createQuery()
                .forRevisionsOfEntity(Audit.class, false, true)
                .add(AuditEntity.id().eq(auditId))
                .addOrder(AuditEntity.revisionNumber().asc())
                .getResultList();

        return revisions.stream()
                .map(this::mapToResponse)
                .toList();
    }

    private AuditRevisionResponse mapToResponse(Object[] row) {
        Audit audit = (Audit) row[0];
        CustomRevisionEntity revEntity = (CustomRevisionEntity) row[1];
        RevisionType revisionType = (RevisionType) row[2];

        AuditStatus status = audit != null ? audit.getStatus() : null;
        String title = audit != null ? audit.getTitle() : null;
        Long departmentId = (audit != null && audit.getDepartment() != null)
                ? audit.getDepartment().getId()
                : null;
        Long leadAuditorId = (audit != null && audit.getLeadAuditor() != null)
                ? audit.getLeadAuditor().getId()
                : null;
        Long approverId = (audit != null && audit.getApprover() != null)
                ? audit.getApprover().getId()
                : null;

        return new AuditRevisionResponse(
                revEntity.getRev(),
                revisionType.name(),
                Instant.ofEpochMilli(revEntity.getRevtstmp()),
                revEntity.getUsername(),
                status,
                title,
                departmentId,
                leadAuditorId,
                approverId
        );
    }
}
