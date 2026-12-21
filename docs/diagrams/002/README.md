# Diagramy systemu audytu wewnętrznego · 002

[Poprzednia wersja](../001/README.md) · [Kontekst projektu](../../PROJECT_CONTEXT.md)

| Nr | Diagram | Źródło | Zakres |
|---|---|---|---|
| 01 | [Przypadki użycia systemu audytu](out/puml/01-use-case/01-use-case.svg) | [PlantUML](puml/01-use-case.puml) | Role i cele użytkowników  •  kolor bursztynowy oznacza zakres projektowany |
| 02 | [Model klas domenowych](out/puml/02-domain-class/02-domain-class.svg) | [PlantUML](puml/02-domain-class.puml) | Atrybuty biznesowe i liczności  •  raport jest projektowanym widokiem danych |
| 03 | [Cykl życia audytu](out/puml/03-audit-state/03-audit-state.svg) | [PlantUML](puml/03-audit-state.puml) | Audit.status  •  zdarzenia AuditService i czynności uczestników procesu |
| 04 | [Cykl życia niezgodności](out/puml/04-finding-state/04-finding-state.svg) | [PlantUML](puml/04-finding-state.puml) | Projekt przejść  •  stany i pola według AuditFinding oraz FindingStatus |
| 05 | [Logowanie i wydanie tokenu JWT](out/puml/05-sequence-login/05-sequence-login.svg) | [PlantUML](puml/05-sequence-login.puml) | AuthController.login  •  rejestracja tworzy nieaktywne konto AUDITEE |
| 06 | [Planowanie nowego audytu](out/puml/06-sequence-create-audit/06-sequence-create-audit.svg) | [PlantUML](puml/06-sequence-create-audit.puml) | POST /api/audits  •  walidacja harmonogramu i wybór niezależnego prowadzącego |
| 07 | [Zatwierdzenie audytu i rozdział obowiązków](out/puml/07-sequence-approve-audit/07-sequence-approve-audit.svg) | [PlantUML](puml/07-sequence-approve-audit.puml) | POST /api/audits/{id}/approve  •  obsługa wyjątków, zapis i historia rewizji |
| 08 | [Rejestracja niezgodności](out/puml/08-sequence-finding/08-sequence-finding.svg) | [PlantUML](puml/08-sequence-finding.puml) | Istniejąca logika createFinding  •  interfejs REST i zmiany statusu są projektowane |
| 09 | [Generowanie raportu audytowego PDF](out/puml/09-sequence-report/09-sequence-report.svg) | [PlantUML](puml/09-sequence-report.puml) | Projekt modułu report  •  eksport na żądanie po zatwierdzeniu audytu |
| 10 | [Przebieg audytu wewnętrznego](out/puml/10-activity-audit/10-activity-audit.svg) | [PlantUML](puml/10-activity-audit.puml) | Proces biznesowy  •  opcjonalne czynności projektowane oznaczono kolorem bursztynowym |
| 11 | [Realizacja i ocena działań naprawczych](out/puml/11-activity-remediation/11-activity-remediation.svg) | [PlantUML](puml/11-activity-remediation.puml) | Projekt procesu  •  niezgodność w stanie OPEN podczas trwającego audytu |
| 12 | [Komponenty systemu](out/puml/12-components/12-components.svg) | [PlantUML](puml/12-components.puml) | Monolit modułowy  •  niebieski oznacza istniejącą logikę, bursztynowy zakres projektowany |
| 13 | [Wdrożenie w środowisku lokalnym](out/puml/13-deployment/13-deployment.svg) | [PlantUML](puml/13-deployment.puml) | Konfiguracja deweloperska  •  kontener bazy oraz osobne procesy aplikacji |
| 14 | [Model relacyjny bazy danych](out/puml/14-erd/14-erd.svg) | [PlantUML](puml/14-erd.puml) | PostgreSQL 17  •  tabele, kolumny i klucze według migracji Liquibase 001–004 |

## Założenia projektowe

- Diagramy 03 i 10 rozróżniają reguły serwisu i typowy przebieg pracy. Przejście do REVIEW nie wymaga obecnie weryfikacji wszystkich procedur. Czynności uczestników w stanach nie oznaczają osobnych metod encji.
- Diagramy 04, 08 i 11 zakładają obsługę zmian statusu, REST i plików. Kod zawiera model danych oraz logikę tworzenia i edycji ustaleń. Przebieg po zakończeniu audytu pozostaje do uzgodnienia.
- Diagram 09 przedstawia proponowany eksport dla ADMIN, MANAGER i AUDITOR w stanach COMPLETED oraz ARCHIVED. Nie zakłada utrwalania pliku przy zatwierdzeniu.
- Diagram 14 zawiera wyłącznie istniejące tabele. Diagram 02 pokazuje pojęcia biznesowe, dlatego pomija klucze techniczne i historię Envers.
