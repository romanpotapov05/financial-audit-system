# Financial Audit System

[![Backend CI](https://github.com/romanpotapov05/financial-audit-system/actions/workflows/backend-ci.yml/badge.svg?branch=main)](https://github.com/romanpotapov05/financial-audit-system/actions/workflows/backend-ci.yml)

A Java REST API for managing internal audits of financial procedures. It tracks who leads each audit, who can approve it, and how the record changes over time.

**Engineering thesis in progress** · Częstochowa University of Technology

**Backend** · Java 21, Spring Boot 4, Spring Security, Spring Data JPA, Hibernate Envers, PostgreSQL 17, Liquibase

## Can a manager approve an audit they led?

No. A manager can normally approve an audit, but the service also checks their relationship to that specific audit. This is called **segregation of duties**.

For example, suppose a manager leads audit 42 and submits it for review. If the same manager calls `POST /api/audits/42/approve` with the current version, the service rejects the request. The API maps this business rule violation to **409 Conflict**. The audit stays in `REVIEW` until an eligible reviewer approves it or returns it for further work.

Reassigning the audit does not make the former lead eligible. The [review integration tests](backend/src/test/java/com/audit/system/audit/AuditReviewIntegrationTest.java) cover a former lead who never verified a procedure.

Follow the rule from the [REST controller](backend/src/main/java/com/audit/system/audit/controller/AuditController.java) to [AuditService.approveAudit](backend/src/main/java/com/audit/system/audit/service/AuditService.java) and the [unit tests](backend/src/test/java/com/audit/system/audit/service/AuditServiceTest.java). Search for `approveAudit_whenManagerIsLeadAuditor_throwsSoDViolation` to see the example in code.

## Audit workflow

Create an audit with `POST /api/audits`. Each subsequent action uses `POST /api/audits/{id}/{action}`.

| Current status | Action | New status | Who can act |
| --- | --- | --- | --- |
| PLANNED | `start` | IN_PROGRESS | Admin, manager or assigned lead auditor |
| IN_PROGRESS | `submit-review` | REVIEW | Admin or assigned lead auditor |
| REVIEW | `return` | IN_PROGRESS | Admin or manager other than the lead auditor |
| REVIEW | `approve` | COMPLETED | Active admin or manager outside the audited department who never led this audit or verified any of its procedures |
| COMPLETED | `archive` | ARCHIVED | Admin or manager |

An audit can start without procedures. At `submit-review` the lead must still be outside the audited department. The audit needs at least one procedure, every procedure must be verified, and every finding must be `CLOSED` or `ACCEPTED_RISK`. An audit with no findings qualifies if it meets the other conditions.

Both `POST /api/audits/{id}/approve` and `POST /api/audits/{id}/return` require the `version` from the audit the reviewer read with `GET /api/audits/{id}`. For example, a reviewer who saw version 4 sends this JSON body.

```json
{"version": 4}
```

A missing or null version returns **400**. The service locks the audit row with `PESSIMISTIC_WRITE` before comparing versions. A stale decision returns **409**, even if the audit has already returned to `REVIEW` after another round of work. Fetch the updated audit and review it again before submitting a new decision.

Approval repeats the readiness and department checks. The service checks earlier lead assignments in Hibernate Envers and both current and historical procedure verifications. Reversing a verification does not remove that conflict of interest.

### Procedure verification

For `verifyProcedure`, read the procedure with `GET /api/procedures/{id}` and send its `version` to `PATCH /api/procedures/{id}/verify`. The amount is optional. Both `{"version": 1}` and `{"version": 1, "verifiedAmount": 125.40}` are valid bodies.

A missing or null version returns **400**. The service locks the audit before checking the procedure version. If a manager renamed the procedure after the auditor opened it, verification of the older version returns **409**. Review the updated procedure before retrying.

### Data integrity and access

- **Concurrent edits.** Updates include a version number. If another user has already saved a newer version, the service rejects the stale update. Audits under review, completed audits and archived audits cannot be edited.
- **Department access.** Users with only the auditee role can list and view audits for their own department. The service checks both list filters and direct lookups by ID.
- **Revision history.** `GET /api/audits/{id}/history` returns revisions in chronological order. [AuditHistoryService](backend/src/main/java/com/audit/system/audit/service/AuditHistoryService.java) uses Hibernate Envers to retrieve earlier values, including the status, lead auditor and approver.

### Users and assignments

`GET /api/users` and `GET /api/users/{id}` are restricted to `ADMIN`. With `ADMIN` or `MANAGER`, use `GET /api/users/directory` to populate assignment lists. It returns an array of active users with only `id`, `email`, `fullName`, `departmentId` and `roles`. The service validates each assignment.

- For `leadAuditorId`, choose an `AUDITOR` or `MANAGER` outside the audited department. A replacement lead must have the `AUDITOR` role.
- For `assignedToId`, choose an `AUDITEE` in the audited department. The lead cannot be the assignee.

Send the current user record's `version` with `PUT /api/users/{id}`, `PATCH /api/users/{id}/status` and `PATCH /api/users/{id}/roles`. A missing version returns **400** and concurrent edits conflict with **409**. For example, an outdated profile edit cannot reactivate a disabled account. Envers records profile, department, status and role changes with the actor and time. Password hashes are excluded. Migration `007` records the initial state of existing users and their roles under `SYSTEM`.

Each department has its own `version`, starting at 0. An admin editing a department must include the version from `GET /api/departments/{id}` in `PUT /api/departments/{id}`. An omitted or null version returns **400**. A stale version returns **409**, preserving the other admin's changes.

## Findings

Use `PATCH /api/findings/{id}/status` with the finding's current `version` while the audit is `IN_PROGRESS`. Only the assigned, active `AUDITEE` in the audited department can start remediation or mark it `RESOLVED`. The backend checks the assignment again when returning a resolved finding to `IN_REMEDIATION`. The assignee cannot close their own finding or accept its risk.

If the assignee loses access after marking a finding `RESOLVED`, an `ADMIN`, a `MANAGER` or the lead auditor with edit access can reassign it.

1. Send `PUT /api/findings/{id}` with the current version and finding details. Change only `assignedToId` to another active `AUDITEE` in the audited department. The finding stays `RESOLVED`.
2. Use the new version from the response to send `PATCH /api/findings/{id}/status` with `status` set to `IN_REMEDIATION`. The new assignee can now carry out the corrections.

An `ADMIN` or `MANAGER` can accept risk from `OPEN` or `IN_REMEDIATION`. The decision requires a nonblank `riskAcceptanceReason` of up to 5,000 characters, separate from the optional `remediationPlan`. A missing or blank reason returns **409**. The finding response and the PDF include the reason.

```json
{
  "status": "ACCEPTED_RISK",
  "riskAcceptanceReason": "The cost of correcting the discrepancy exceeds the potential loss.",
  "version": 2
}
```

Submission and approval both check for a nonblank reason on every `ACCEPTED_RISK` finding. Migration `007` marks older decisions whose reasons were never recorded and adds a PostgreSQL check constraint.

## Finding evidence

Use a bearer token for all four endpoints.

| Request | Result |
| --- | --- |
| `POST /api/findings/{findingId}/evidence` | Multipart `file` and optional `description` (up to 500 characters). Returns 201 with metadata. |
| `GET /api/findings/{findingId}/evidence` | Metadata, newest first, including uploader and SHA-256. |
| `GET /api/evidence/{id}/verify` | Expected and actual SHA-256, verification time and `valid`. |
| `GET /api/evidence/{id}/download` | Attachment after size and checksum checks. A mismatch returns 409 and a missing file returns 404. |

Admins, managers, the lead auditor and the assigned auditee in the audited department can upload while the audit is `IN_PROGRESS` and the finding is neither `CLOSED` nor `ACCEPTED_RISK`. Admins, managers and auditors can read all evidence. Auditees can read evidence within their department. Each request uses current database roles. Deactivating an account or removing a role listed in its JWT invalidates that token across the API.

The server checks the MIME type and file signature for PDF, JPEG and PNG up to 10 MiB. This check does not scan for malware. Set `EVIDENCE_DIR` to a private, persistent directory writable by the backend. The default is `storage/evidence` relative to the working directory. Back up this directory alongside PostgreSQL, which stores the metadata and checksums.

## PDF reports

Use a bearer token with the `ADMIN`, `MANAGER` or `AUDITOR` role. Approval and archiving do not generate a report. A separate request creates one PDF per `COMPLETED` or `ARCHIVED` audit.

| Request | Result |
| --- | --- |
| `POST /api/audits/{auditId}/report` | Creates the PDF and saves its metadata. Returns **201**. A repeat request or an ineligible audit status returns **409**. |
| `GET /api/audits/{auditId}/report` | Returns metadata, including file name, size, SHA-256, template version, author and generation time. |
| `GET /api/audits/{auditId}/report.pdf` | Downloads the stored PDF after checking size and SHA-256. A mismatch returns **409** and a missing file returns **404**. |
| `GET /api/audits/{auditId}/report/verify` | Returns **200** with the expected and actual SHA-256, verification time and `valid`. A zero-byte file returns `valid=false` with the SHA-256 of empty content. A missing file returns `valid=false` with `actualSha256=null`. |

Before the first successful `POST`, all three `GET` requests return **404**. **The PDF reflects the state of the audit at generation time and remains unchanged after storage.** If the department is renamed between approval and generation, the PDF uses the new name. A later rename or archiving leaves the saved bytes unchanged. The footer displays `generatedAt` in `Europe/Warsaw` time. Amounts are in PLN by default.

### Backup and restore

Set `REPORT_DIR` to a private, persistent directory writable by the backend. The default is `${user.home}/.financial-audit-system/reports`. PostgreSQL stores the report metadata and checksum. The PDF bytes live in this directory.

1. Pause writes and back up PostgreSQL, `REPORT_DIR` and `EVIDENCE_DIR` together. Preserve the file names and directory structure.
2. With the backend stopped, restore the database and both directories from the same backup. Set the directory variables and restore the backend account's file permissions.
3. Restart the backend. For each restored report, call `GET /api/audits/{auditId}/report/verify` and check for `valid=true`. Restore missing or damaged files from a matching backup. A second `POST` cannot replace a saved report.

## Project status

| Area | Current scope |
| --- | --- |
| REST API | JWT authentication, users, departments, financial procedures, audit workflow and revision history |
| Findings and evidence | Finding workflow, file upload, listing, download and SHA-256 verification. |
| Reports | One stored PDF per finalized audit, metadata, download and integrity checks. |
| Angular 19 frontend | Authentication service, route guard and HTTP interceptor. The audit screens are still in development. |

See the [database migrations](backend/src/main/resources/db/changelog/changes/) and [design diagrams](docs/diagrams/) for more detail. The diagrams also cover planned functionality.

## Run the unit tests

With JDK 21 installed, run the following from the repository root. The Maven wrapper downloads dependencies on the first run. These six test classes do not require a running database or Docker.

```bash
cd backend
./mvnw -Dtest=AuditServiceTest,AuditHistoryServiceTest,AuthServiceTest,CustomUserDetailsServiceTest,JwtServiceTest,FileStorageServiceTest test
```

The tests cover workflow transitions, conflicts of interest, department access, stale updates, revision mapping and authentication. For the full suite, start Docker and run `./mvnw verify` from `backend/`. It includes ArchUnit, concurrent updates, security, OpenAPI, Swagger UI and PDF checks. Testcontainers provisions PostgreSQL. File tests use temporary storage.

## Run the API locally

Requirements include JDK 21, Docker with Compose and OpenSSL. From the repository root, start PostgreSQL and generate a local RSA key pair on the first run.

```bash
docker compose up -d postgres
cd backend
mkdir -p certs
if [ ! -e certs/private.pem ] && [ ! -e certs/public.pem ]; then
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out certs/private.pem
  openssl pkey -in certs/private.pem -pubout -out certs/public.pem
fi
./mvnw spring-boot:run
```

To create the first active admin, set `APP_BOOTSTRAP_ENABLED=true`, `APP_BOOTSTRAP_EMAIL` and `APP_BOOTSTRAP_PASSWORD` in the environment before starting the API. Use a unique password of at least 8 characters and at most 72 UTF-8 bytes. Remove these variables after the first run. Bootstrap is disabled by default and skips creation if any admin exists. Registering through the API creates an inactive auditee who needs admin approval.

Angular can call the API from `http://localhost:4200` by default. Set `CORS_ALLOWED_ORIGINS` to a comma-separated list of origins to override it.

Once PostgreSQL is ready and Liquibase has applied the migrations, open [Swagger UI](http://localhost:8080/swagger-ui.html) to explore the endpoints and request schemas. The OpenAPI document is available at [`/v3/api-docs`](http://localhost:8080/v3/api-docs).

Keep private keys out of version control. To use an existing key pair, set `JWT_PRIVATE_KEY_PATH` and `JWT_PUBLIC_KEY_PATH` to Spring resource locations such as `file:/absolute/path/to/private.pem` and `file:/absolute/path/to/public.pem`.

To stop PostgreSQL, run `docker compose down` from the repository root. The named volume retains local data.

## Thesis

Faculty of Computer Science and Artificial Intelligence, Częstochowa University of Technology (Politechnika Częstochowska).

*Projekt i implementacja systemu informatycznego wspomagającego proces przeprowadzania audytu wewnętrznego w zakresie procedur finansowych w przedsiębiorstwie.*

[MIT License](LICENSE)
