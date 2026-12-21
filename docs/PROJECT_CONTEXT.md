# System audytu wewnętrznego procedur finansowych

Stan z 18 grudnia 2026 r. Analiza obejmuje wersję a9010d6 i lokalne zmiany w module `finding`. Dokument rozróżnia zachowanie kodu, wstępny projekt UML i propozycje do uzgodnienia.

## Cel i architektura

Praca inżynierska na Politechnice Częstochowskiej. System wspiera planowanie audytu działu, weryfikację procedur finansowych, rejestrowanie niezgodności, działania naprawcze, niezależne zatwierdzenie i raportowanie. Kluczowe reguły dotyczą rozdziału obowiązków (SoD) i odtwarzania historii zmian.

- [Backend](../backend/src/main/java/com/audit/system) to jedna aplikacja Java 21 i Spring Boot 4.2.0 według [pom.xml](../backend/pom.xml). Główny README nadal wskazuje 3.x. Pakiety domenowe zawierają kontrolery REST, DTO, serwisy transakcyjne, repozytoria JPA, encje i mapery MapStruct.
- [PostgreSQL 17](../docker-compose.yml) i [Liquibase](../backend/src/main/resources/db/changelog) odpowiadają za dane i migracje 001–004. Hibernate Envers śledzi zmiany w Audit, FinancialProcedure, AuditFinding i AuditEvidence. CustomRevisionListener zapisuje nazwę użytkownika lub SYSTEM. Historia Audit nie stanowi kompletnej historii wszystkich powiązanych obiektów.
- [Frontend](../frontend/src/app) wykorzystuje Angular 19 i PrimeNG. Tablica tras jest pusta, a metody AuthService są jeszcze opisane komentarzami. Rejestracja w API zwraca UserResponse i HTTP 201. Token zwraca logowanie. Plan klienta zakłada token również po rejestracji, co wymaga korekty.
- [Testy](../backend/src/test/java/com/audit/system) obejmują m.in. uwierzytelnianie, AuditService i AuditHistoryService. Projekt zawiera konfigurację Testcontainers. Przy analizie polecenie `bash mvnw -o -DskipTests compile` w backendzie zatrzymało się na pustej metodzie updateFindingStatus w AuditFindingService. Testów nie uruchomiono.

## Moduły i granice dostępu

| Moduł | Obecny zakres |
| --- | --- |
| auth | Publiczna rejestracja z domyślną rolą AUDITEE, logowanie, JWT, profil. Spring Security odczytuje role z tokenu. |
| user | ADMIN zarządza użytkownikami, rolami, aktywnością kont i działami. Użytkownik może mieć wiele ról. |
| audit | Plan, filtrowanie, edycja, zmiany statusu i historia rewizji. Osoba wyłącznie z rolą AUDITEE widzi audyty swojego działu. Historia jest dostępna dla ADMIN, MANAGER i AUDITOR. |
| procedure | Dodawanie, edycja i usuwanie w PLANNED lub IN_PROGRESS. Weryfikacja i jej cofnięcie tylko w IN_PROGRESS. Osoba weryfikująca nie może należeć do badanego działu. |
| finding | Encje, DTO, repozytoria i mapery niezgodności i dowodów. Serwis tworzy i edytuje ustalenia w IN_PROGRESS. Brakuje obsługi przejść statusu, kontrolerów i serwisu plików. Pole sha256Checksum nie realizuje obliczania ani sprawdzania skrótu. |
| common | Obsługa błędów ProblemDetail, konfiguracja JPA i OpenAPI, autor rewizji Envers. |
| report | Planowany moduł raportów PDF. W projekcie są zależności Thymeleaf i OpenHTMLtoPDF. Brakuje implementacji modułu. |

## Cykl życia Audit

Źródłami są [AuditController](../backend/src/main/java/com/audit/system/audit/controller/AuditController.java) i [AuditService](../backend/src/main/java/com/audit/system/audit/service/AuditService.java). Uprawnienia wynikają z obu warstw. Prowadzący to przypisany leadAuditor, który przy wyborze musi być aktywnym AUDITOR lub MANAGER spoza badanego działu.

| Zdarzenie | Przejście | Warunek i skutek |
| --- | --- | --- |
| createAudit | początek → PLANNED | ADMIN lub MANAGER. Walidacja dat i prowadzącego, nadanie referenceCode. |
| startAudit | PLANNED → IN_PROGRESS | ADMIN, MANAGER lub prowadzący. Ustawienie actualStartDate. |
| submitForReview | IN_PROGRESS → REVIEW | ADMIN lub prowadzący. Zablokowanie edycji przez reguły zależne od statusu. |
| returnToInProgress | REVIEW → IN_PROGRESS | ADMIN lub MANAGER inny niż prowadzący. Zachowanie actualStartDate. |
| approveAudit | REVIEW → COMPLETED | Aktywny ADMIN lub MANAGER inny niż prowadzący i spoza badanego działu. Ustawienie approver i actualEndDate. |
| archiveAudit | COMPLETED → ARCHIVED | ADMIN lub MANAGER. Brak kolejnego przejścia w API. |

Do uzgodnienia pozostają dwa warunki ze wstępnego UML. Kod pozwala rozpocząć audyt bez procedur i przekazać go do przeglądu bez sprawdzenia ich weryfikacji. Jeśli oba wymagania pozostają w projekcie, należy dodać walidację i testy obu odmów.

## Korekty [diagramów UML](diagrams/README.md) po konsultacji

1. **Przypadki użycia.** Wydzielić obszary dostępu, administracji, audytów, procedur, niezgodności i dowodów oraz raportów. Aktor „Użytkownik niezalogowany” rejestruje się i loguje. Przykład opcjonalnego rozszerzenia w projekcie docelowym to „Pobranie raportu PDF” → „Przegląd szczegółów audytu” przez `<<extend>>` w punkcie wyboru eksportu, gdy użytkownik ma dostęp do raportu. Obowiązkowa kontrola SoD przy zatwierdzeniu pozostaje `<<include>>`.
2. **Klasy.** Usunąć techniczne ID z modelu domenowego, pozostawić kody biznesowe. Audit ma referenceCode, fiscalYear, actualStartDate i relację approver. Brak pola totalAuditedAmount. Jeden Audit ma 0..* procedur i 0..* niezgodności. Każda niezgodność należy do jednego audytu i opcjonalnie do jednej procedury tego samego audytu. Uwzględnić FindingSeverity, remediationPlan, assignedTo, closedBy i closedAt. Oddzielić infrastrukturę Envers od modelu biznesowego.
3. **Stany.** Powiązać zdarzenia z tabelą przejść i atrybutami Audit. W modelu docelowym dla REVIEW można opisać `entry / status := REVIEW`, `do / ocena ustaleń przez recenzenta` i `exit / zakończenie przeglądu`. Decyzję i jej skutki pokazać na właściwych przejściach. Przypisanie actualStartDate tylko przy starcie zapobiega zmianie daty po zwrocie. Ocena recenzenta jest czynnością człowieka.
4. **Sekwencja zatwierdzenia.** Rozdzielić aktora, Angular, zabezpieczenia, kontroler, serwis, repozytoria Audit i User oraz mechanizm rewizji. Żądanie to `POST /api/audits/{id}/approve`. Serwis przyjmuje Authentication, pobiera audyt przez findWithDetailsById i zatwierdzającego przez findByEmail. Fragmenty alternatywne powinny rozróżniać odmowę dostępu (403), brak danych (404), naruszenie SoD lub stanu (409) oraz sukces (200, AuditResponse). Pokazać saveAndFlush, mapowanie i zakończenie transakcji serwisu. Sam flush nie zatwierdza transakcji.
5. **Dodatkowe diagramy.** Przygotować diagram aktywności weryfikacji procedury z opcjonalnym zgłoszeniem niezgodności, diagram stanów AuditFinding oraz sekwencję generowania PDF. Dla AuditFinding istnieją OPEN, IN_REMEDIATION, RESOLVED, CLOSED i ACCEPTED_RISK. Do ustalenia pozostają dozwolone przejścia, role i możliwość realizacji działań naprawczych po ukończeniu audytu.

## Report — propozycja do uzgodnienia

Raport powinien łączyć dane audytu, dział, prowadzącego i zatwierdzającego, procedury z kwotami, ustalenia z oceną istotności i skutkiem finansowym, terminy działań oraz wykaz dowodów. Ustalenia trzeba pobierać dla całego audytu, aby uwzględnić również te bez procedury. Kwoty zweryfikowane i skutki finansowe mają różne znaczenie i wymagają osobnych zestawień.

Przed implementacją należy ustalić, kto może generować i pobierać PDF, kiedy powstaje wersja oficjalna oraz czy archiwum ma przechowywać oryginalny plik. Diagram przypadków użycia wskazuje MANAGER i AUDITOR, a diagram stanów sugeruje generowanie przy ukończeniu audytu. Obecny approveAudit nie generuje raportu. Jeżeli dokument ma zachować treść z dnia zatwierdzenia, późniejsze odczytanie bieżących danych działu i użytkowników może zmienić wynik. W takim przypadku warto zachować PDF lub pełny zestaw danych użyty do jego przygotowania.
