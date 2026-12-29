# Diagramy systemu audytu wewnętrznego · 002

[Poprzednia wersja](../001/README.md) · [Opis projektu](../../../README.md)

| Nr | Diagram | Źródło | Zakres |
|---|---|---|---|
| 01 | [Przypadki użycia systemu audytu](out/puml/01-use-case/01-use-case.svg) | [PlantUML](puml/01-use-case.puml) | Role i cele użytkowników  •  kolor bursztynowy oznacza zakres projektowany |
| 02 | [Model klas domenowych](out/puml/02-domain-class/02-domain-class.svg) | [PlantUML](puml/02-domain-class.puml) | Atrybuty i liczności  •  najwyżej jeden niezmienny raport PDF na audyt |
| 03 | [Cykl życia audytu](out/puml/03-audit-state/03-audit-state.svg) | [PlantUML](puml/03-audit-state.puml) | Audit.status  •  zdarzenia AuditService i czynności uczestników procesu |
| 04 | [Cykl życia niezgodności](out/puml/04-finding-state/04-finding-state.svg) | [PlantUML](puml/04-finding-state.puml) | Zmiany statusu, uprawnienia wykonawcy i uzasadnienie akceptacji ryzyka |
| 05 | [Logowanie i weryfikacja tokenu JWT](out/puml/05-sequence-login/05-sequence-login.svg) | [PlantUML](puml/05-sequence-login.puml) | AuthController.login  •  kontrola aktywności konta i aktualnych ról w bazie przy każdym żądaniu |
| 06 | [Planowanie nowego audytu](out/puml/06-sequence-create-audit/06-sequence-create-audit.svg) | [PlantUML](puml/06-sequence-create-audit.puml) | POST /api/audits  •  walidacja harmonogramu i wybór niezależnego prowadzącego |
| 07 | [Zatwierdzenie audytu i rozdział obowiązków](out/puml/07-sequence-approve-audit/07-sequence-approve-audit.svg) | [PlantUML](puml/07-sequence-approve-audit.puml) | POST /api/audits/{id}/approve  •  obsługa wyjątków, zapis i historia rewizji |
| 08 | [Rejestracja niezgodności](out/puml/08-sequence-finding/08-sequence-finding.svg) | [PlantUML](puml/08-sequence-finding.puml) | Rejestracja przez createFinding  •  zmiany statusu przedstawia diagram 04 |
| 09 | [Generowanie raportu audytowego PDF](out/puml/09-sequence-report/09-sequence-report.svg) | [PlantUML](puml/09-sequence-report.puml) | Jednorazowy zapis PDF, pobieranie i sprawdzenie SHA-256 |
| 10 | [Przebieg audytu wewnętrznego](out/puml/10-activity-audit/10-activity-audit.svg) | [PlantUML](puml/10-activity-audit.puml) | Gotowość przed REVIEW i COMPLETED  •  historia prowadzących i weryfikatorów procedur |
| 11 | [Realizacja i ocena działań naprawczych](out/puml/11-activity-remediation/11-activity-remediation.svg) | [PlantUML](puml/11-activity-remediation.puml) | Uprawnienia wykonawcy, zmiana przypisania w RESOLVED i obowiązkowe uzasadnienie akceptacji ryzyka |
| 12 | [Komponenty systemu](out/puml/12-components/12-components.svg) | [PlantUML](puml/12-components.puml) | Monolit modułowy  •  obsługa niezgodności, dowodów i raportów PDF |
| 13 | [Wdrożenie w środowisku lokalnym](out/puml/13-deployment/13-deployment.svg) | [PlantUML](puml/13-deployment.puml) | Kontener bazy i procesy aplikacji  •  lokalne katalogi plików `EVIDENCE_DIR` i `REPORT_DIR` |
| 14 | [Model relacyjny bazy danych](out/puml/14-erd/14-erd.svg) | [PlantUML](puml/14-erd.puml) | PostgreSQL 17  •  tabele, kolumny i klucze według migracji Liquibase 001–007 |

## Zakres diagramów

- Diagramy 03 i 04 przedstawiają reguły backendu. Do przeglądu można przekazać audyt z co najmniej jedną procedurą, gdy wszystkie procedury zweryfikowano, a każdą niezgodność zamknięto lub zaakceptowano jej ryzyko.
- Diagram 07 pokazuje kontrolę wersji i niezależności osoby zatwierdzającej. Powrót do pracy i ponowne przekazanie do przeglądu wymagają nowej decyzji.
- Diagram 09 opisuje zapis stanu audytu w chwili generowania PDF. Późniejsze zmiany danych nie wpływają na treść zapisanego pliku.
- Diagram 14 obejmuje tabele aplikacji i historię Envers.
