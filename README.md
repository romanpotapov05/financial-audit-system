# Financial Audit System

[![Backend CI](https://github.com/romanpotapov05/financial-audit-system/actions/workflows/backend-ci.yml/badge.svg?branch=main)](https://github.com/romanpotapov05/financial-audit-system/actions/workflows/backend-ci.yml)

A Java REST API for managing internal audits of financial procedures. It tracks who leads each audit, who can approve it, and how the record changes over time.

**Engineering thesis in progress** · Częstochowa University of Technology

**Backend** · Java 21, Spring Boot 4, Spring Security, Spring Data JPA, Hibernate Envers, PostgreSQL 17, Liquibase

## Can a manager approve an audit they led?

No. A manager can normally approve an audit, but the service also checks their relationship to that specific audit. This is called **segregation of duties**.

For example, suppose a manager leads audit 42 and submits it for review. If the same manager calls `POST /api/audits/42/approve`, the service rejects the request. The API maps this business rule violation to **409 Conflict**. The audit stays in `REVIEW` until an eligible reviewer approves it or returns it for further work.

Follow the rule from the [REST controller](backend/src/main/java/com/audit/system/audit/controller/AuditController.java) to [AuditService.approveAudit](backend/src/main/java/com/audit/system/audit/service/AuditService.java) and the [unit tests](backend/src/test/java/com/audit/system/audit/service/AuditServiceTest.java). Search for `approveAudit_whenManagerIsLeadAuditor_throwsSoDViolation` to see the example in code.

## Audit workflow

Create an audit with `POST /api/audits`. Each subsequent action uses `POST /api/audits/{id}/{action}`.

| Current status | Action | New status | Who can act |
| --- | --- | --- | --- |
| PLANNED | `start` | IN_PROGRESS | Admin, manager or assigned lead auditor |
| IN_PROGRESS | `submit-review` | REVIEW | Admin or assigned lead auditor |
| REVIEW | `return` | IN_PROGRESS | Admin or manager other than the lead auditor |
| REVIEW | `approve` | COMPLETED | Active admin or manager outside the audited department who did not lead the audit |
| COMPLETED | `archive` | ARCHIVED | Admin or manager |

### Data integrity and access

- **Concurrent edits.** Updates include a version number. If another user has already saved a newer version, the service rejects the stale update. Audits under review, completed audits and archived audits cannot be edited.
- **Department access.** Users with only the auditee role can list and view audits for their own department. The service checks both list filters and direct lookups by ID.
- **Revision history.** `GET /api/audits/{id}/history` returns revisions in chronological order. [AuditHistoryService](backend/src/main/java/com/audit/system/audit/service/AuditHistoryService.java) uses Hibernate Envers to retrieve earlier values, including the status, lead auditor and approver.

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

## Project status

| Area | Current scope |
| --- | --- |
| REST API | JWT authentication, users, departments, financial procedures, audit workflow and revision history |
| Findings and evidence | Finding workflow, file upload, listing, download and SHA-256 verification. |
| Angular 19 frontend | Authentication service, route guard and HTTP interceptor. The audit screens are still in development. |

See the [database migrations](backend/src/main/resources/db/changelog/changes/) and [design diagrams](docs/diagrams/) for more detail. The diagrams also cover planned functionality.

## Run the unit tests

With JDK 21 installed, run the following from the repository root. The Maven wrapper downloads dependencies on the first run. These five test classes do not require a running database or Docker.

```bash
cd backend
./mvnw -Dtest=AuditServiceTest,AuditHistoryServiceTest,AuthServiceTest,CustomUserDetailsServiceTest,JwtServiceTest,FileStorageServiceTest test
```

The tests cover workflow transitions, conflicts of interest, department access, stale updates, revision mapping and authentication. To include the Spring context, security and evidence API tests, start Docker and run `./mvnw verify` from `backend/`. Testcontainers provisions PostgreSQL and evidence tests use temporary storage.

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
