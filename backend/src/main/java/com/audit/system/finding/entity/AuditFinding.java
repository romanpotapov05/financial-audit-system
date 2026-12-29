package com.audit.system.finding.entity;

import com.audit.system.audit.entity.Audit;
import com.audit.system.procedure.entity.FinancialProcedure;
import com.audit.system.user.entity.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.envers.Audited;
import org.hibernate.envers.RelationTargetAuditMode;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(
        name = "audit_findings",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_audit_findings_audit_ref_code",
                columnNames = {"audit_id", "reference_code"})
)
@Audited
@EntityListeners(AuditingEntityListener.class)
@Setter
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AuditFinding {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "audit_id", nullable = false)
    private Audit audit;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "procedure_id")
    private FinancialProcedure procedure;

    @Column(name = "reference_code", nullable = false, length = 50)
    private String referenceCode;

    @Column(length = 200, nullable = false)
    private String title;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FindingSeverity severity;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(length = 30, nullable = false)
    private FindingStatus status = FindingStatus.OPEN;

    @Column(name = "financial_impact", precision = 19, scale = 2)
    private BigDecimal financialImpact;

    @Column(columnDefinition = "TEXT", name = "remediation_plan")
    private String remediationPlan;

    @Column(name = "risk_acceptance_reason", columnDefinition = "TEXT")
    private String riskAcceptanceReason;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_to_id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private User assignedTo;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "closed_by_id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private User closedBy;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
