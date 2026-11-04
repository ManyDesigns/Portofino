# Roadmap Portofino 5.3.6 (maintenance)

Obiettivo: rilasciare **Portofino 5.3.6**, ultima release di manutenzione della linea 5.3.x prima della 5.4.0 (Jakarta / Tomcat 11, vedi `ROADMAP.md`). Solo aggiornamenti di dipendenze **compatibili**: nessun cambio di API pubblica, nessuna migrazione `javax` → `jakarta`, nessun cambio di baseline.

Vincoli invariati per la 5.3.6:

- bytecode **Java 8** (`source/target 1.8`, enforcer `maxJdkVersion 1.8` nel profilo di release);
- stack **javax** (Servlet 4, JAX-RS 2.1, JPA 2.2) → Tomcat 9;
- Spring 5.3 / Spring Boot 2.x, Hibernate 5.x, Shiro 1.x, Groovy 3.

> Stato di partenza: `master` @ `ca0dbae0d`. La versione `5.3.5` **non è mai stata pubblicata su Maven Central** (ultima: 5.3.4), ma il pacchetto npm `portofino@5.3.5` **è stato pubblicato** (5 febbraio 2024). Per non avere una 5.3.5 Java diversa dalla 5.3.5 npm, la prossima release è la **5.3.6**.

---

## 1. Fatto in questo branch

| File | Modifica |
|---|---|
| 34 `pom.xml` (root, moduli, `microservices/spring-boot`) | `5.3.5` → `5.3.6-SNAPSHOT` |
| `ui/package.json`, `ui/projects/portofino/package.json`, `ui/package-lock.json` | `5.3.5` → `5.3.6` |
| `demo-tt/src/main/frontend/package.json` | versione e `portofino-5.3.6.tgz` |
| `archetypes/war/.../frontend/package.json` | dipendenza `portofino` → `5.3.6` |
| `oneclick/oneclick.py` | `portofino_version = "5.3.6"` |
| `CHANGELOG.md` | sezione `[5.3.5] – Not yet released` rinominata in `[5.3.6]`, note di upgrade |
| **D1** `pom.xml` | `logback.version` 1.2.8 → **1.2.13** |
| **D1** `demo-tt`, archetipo `war` | `logback.groovy` → `logback.xml` (stessi logger, `LevelChangePropagator`, scan 30 s) |
| **D2** `pom.xml`, `microservices/mail`, `microservices/scheduler` | `spring.boot.version` 2.5.12 → **2.5.15** |
| **D2** `microservices/spring-boot` | parent `spring-boot-starter-parent` 2.4.6 → **2.5.15**, override `logback.version` 1.2.13 |
| **D3** `pom.xml`, `microservices/spring-boot` | `liquibase` 4.8.0 → **4.33.0** |
| **D3** `pom.xml` | `commons.io.version` 2.7 → **2.22.0** (Liquibase 4.33 richiede ≥ 2.19); nuova `commons.lang3.version` **3.17.0** in `dependencyManagement` (richiesta da `commons-text` 1.13 di Liquibase: con la 3.12 di Boot 2.5 → `NoSuchMethodError Range.of`) |
| **D3** `microservices/spring-boot` | override `snakeyaml.version` 2.4 e `commons-lang3.version` 3.17.0 (Boot 2.5 gestisce versioni troppo vecchie per Liquibase 4.33) |
| **D3** `portofino-database` `VFSResourceAccessor` | riscritto sulla nuova API `ResourceAccessor` (Liquibase ≥ 4.17: `search`/`getAll`/`Resource`, `describeLocations` → `List`) |

**Batch 🟢** (tutti verificati Java 8):

| Dove | Modifica |
|---|---|
| root `pom.xml` | Spring 5.3.39, Jersey 2.48, RESTEasy 4.7.10.Final, SLF4J 1.7.36, Groovy 3.0.25, javassist 3.33.0-GA, commons-fileupload 1.6.0, commons-email 1.6.0, commons-configuration2 2.15.1, commons-lang 2.6, commons-lang3 3.20.0, commons-text 1.15.0 (nuova in `dependencyManagement`), guava 33.7.2-jre, jsoup 1.23.2, org.json 20260814, fop 2.12, joda-time 2.15.1, AWS SDK 1.12.797, jaxb-runtime 2.3.9, nuova proprietà `tomcat.version` 9.0.123 |
| `code`, `elements`, `dispatcher` | commons-vfs2 2.10.0, commons-beanutils 1.11.0, commons-codec 1.23.0, `jul-to-slf4j` → `${slf4j.version}` |
| `portofino-database`, `security-shiro` | rxjava 2.2.21, `slf4j-nop` → `${slf4j.version}` |
| `mail`, `portofino-core`, `security-shiro` | esclusione `javax.mail:mail` (non più esistente) sostituita da `com.sun.mail:jakarta.mail`, che commons-email 1.6 porta e che duplicherebbe le classi `javax.mail` di `javax.mail` 1.6.2 |
| `portofino-core` `SpringEnvironmentConfiguration` | implementato `containsValueInternal` (nuovo metodo astratto di `AbstractConfiguration` da commons-configuration2 2.11) |
| `demo-tt`, `microservices/launcher` | tomcat-embed-core → `${tomcat.version}`; demo-tt: postgresql 42.7.14, urlrewritefilter 4.0.4, frontend-maven-plugin 1.12.1 |
| archetipi | Spring Boot 2.5.15 (3 archetipi); `war`: tomcat-embed-core 9.0.36 → 9.0.123, urlrewritefilter 4.0.4 |
| `microservices/spring-boot` | override delle versioni gestite da Boot 2.5 per allinearle al parent Portofino: Spring 5.3.39, Tomcat 9.0.123, Groovy 3.0.25, Jersey 2.48, Hibernate 5.5.3.Final, Jackson 2.13.4 (prima i test giravano con Hibernate 5.4 e Jersey 2.33) |
| plugin | jacoco 0.8.12, rimosso `cobertura-maven-plugin` |

**Provati e riportati indietro:**

- `maven-compiler-plugin` 3.13: genera `package-info.class` anche per `package-info.java` senza annotazioni (`createMissingPackageInfoClass`), e il resolver delle action di `portofino-dispatcher` trova due candidati (`NoOpLoginAction.class` e `package-info.class`) → HTTP 500. Resta 3.8.1 (si può riprovare con `createMissingPackageInfoClass=false`).
- `maven-surefire-plugin` 3.x: `dispatcher` e `portofino-crud` eseguono 0 test (i test `JerseyTest` sono JUnit, il provider TestNG non li raccoglie più). Resta 2.22.2.
- H2 1.4.200 (solo test): `DROP TABLE` con FK dipendenti fallisce nel setup di `PortofinoBootSupportTest`. Resta 1.4.199.

Verifiche eseguite (JDK 11, `release` 1.8; JDK 8 non installato in locale):

- build + test di tutto il backend (esclusi `ui`, `upstairs`, `demo-tt`, archetipi): **185 test, 0 failure**, anche dopo il batch 🟢;
- build di `ui/support`, `upstairs`, archetipi e `demo-tt` senza la parte npm (`-Dskip.npm -Dskip.installnodenpm`): OK;
- bytecode dei **128 jar** del classpath runtime di tutti i moduli backend: tutti ≤ Java 8. L'enforcer del profilo di release (`maven-enforcer-plugin` 1.4.1 + `extra-enforcer-rules` 1.3) va in `NullPointerException`: va aggiornato prima della release;
- `TestRESTWeb.resource` (`dispatcher`) è **instabile**: fallisce a volte anche sul `master` di partenza (HTTP 500), non legato a questi cambi;
- smoke test temporaneo (non committato) di Liquibase 4.33 + `VFSResourceAccessor` su H2: `include` relativo, `includeAll`, secondo run idempotente, `FILENAME` nel `DATABASECHANGELOG` = `portofino-model/db/PUBLIC/inc/a.xml` (path relativo alla application directory, come prima).

---

## 2. Metodo di verifica

Per ogni dipendenza:

1. ultima versione della **stessa linea** (o della linea più alta ancora `javax` / Java 8), presa dai `maven-metadata.xml` di Maven Central (ottobre 2026);
2. **bytecode** del jar candidato controllato (major version delle classi, escluso `META-INF/versions`): deve essere ≤ 52 (Java 8);
3. valutazione dei cambi di comportamento noti.

Classificazione:

- 🟢 **Safe**: patch o minor senza cambi di API rilevanti. Da fare.
- 🟡 **Da valutare**: compatibile Java 8 / javax ma con cambi di comportamento. Da fare con test mirati, oppure da rimandare.
- 🔴 **Non per la 5.3.6**: richiede Java 11+, jakarta o API diverse. Va nella 5.4.0.

---

## 3. Dipendenze Java (root `pom.xml`, proprietà)

| Proprietà | Attuale | Candidato 5.3.6 | Classe | Note |
|---|---|---|---|---|
| `spring.version` | 5.3.34 | **5.3.39**  | ✅ fatto | Ultima OSS della 5.3 (chiude CVE-2024-38809). Le CVE successive sono fixate solo nelle 5.3.x commerciali: rischio residuo da documentare. |
| `spring.boot.version` (root + `microservices/mail`, `microservices/scheduler`) | 2.5.12 | **2.5.15** | ✅ fatto | Patch. |
| `microservices/spring-boot` parent | `spring-boot-starter-parent` 2.4.6 | **2.5.15** | ✅ fatto | Allineato al root. |
| `jersey.version` | 2.43 | **2.48**  | ✅ fatto | Ultima 2.x, javax, Java 8. `jersey-spring5` ancora presente. |
| `resteasy.version` | 4.7.8.Final | **4.7.10.Final**  | ✅ fatto | Patch. |
| `swagger-jaxrs2` (`dispatcher`) | 2.2.9 | **2.2.x ultima** (2.2.55) | 🟡 | Java 8 OK. Si porta dietro Jackson e `swagger-models` più recenti: da allineare con `jackson.version`. |
| `hibernate.version` | 5.5.3.Final | **5.6.15.Final** | 🟢/🟡 | Ultima 5.x javax. 5.5 → 5.6 è minor, API invariata. Verificare `usertype.core` 7.0.0.CR1 (Jadira) e `hibernate-native-json` 0.5 (postgresql). |
| `hibernate-validator` (`portofino-jersey`) | 6.1.7.Final | **6.2.5.Final** | 🟡 | 6.2 disabilita di default l'interpolazione EL nei messaggi dei vincoli custom (fix sicurezza). Controllare messaggi `${...}`. |
| `jackson.version` / `jackson.databind.version` | 2.13.4 / 2.13.4.2 | **2.18.x ultima** | 🟡 | Java 8 OK (verificato 2.18 e 2.20). Usare `jackson-bom` invece di due proprietà. Dalla 2.15 ci sono `StreamReadConstraints` (limiti su lunghezza stringhe e nesting): da testare con export/import grandi. Evitare 2.20+ per ora (nuovo versioning di `jackson-annotations`). |
| `logback.version` | 1.2.8 | **1.2.13** | ✅ fatto (D1) | Chiude CVE-2021-42550, CVE-2023-6378, CVE-2023-6481. Dalla 1.2.9 **niente config Groovy**: convertiti `demo-tt` e archetipo `war`. |
| `slf4j.version` | 1.7.32 | **1.7.36**  | ✅ fatto | Allineare anche `jul-to-slf4j` 1.7.25 (`dispatcher`) e `slf4j-nop` 1.7.5 (`security-shiro`) a `${slf4j.version}`. |
| `groovy.version` | 3.0.8 | **3.0.25**  | ✅ fatto | Patch della 3.0 (fix e supporto JDK più recenti a runtime). |
| `shiro.version` | 1.13.0 | 1.13.0 | 🔴 | Ultima 1.x. La 2.x richiede Java 11 → 5.4.0. |
| `quartz.version` | 2.3.2 | 2.4.1 | 🟡 | Java 8 OK. CVE-2023-39017 (contestata) solo sulla 2.3.2. Minor con cambi al pool di connessioni JDBC: opzionale. 2.5.x richiede Java 11 (🔴). |
| `liquibase.version` (+ hardcoded in `microservices/spring-boot`) | 4.8.0 | **4.33.0** | ✅ fatto (D3) | Java 8 OK. Risolve snakeyaml 1.x (CVE-2022-1471). Dalla 4.19 i checksum passano a v9 (aggiornati in automatico sul `DATABASECHANGELOG`). Test sui DB a carico del team (vedi §5). |
| `jjwt.version` | 0.10.7 | 0.10.7 | 🔴 | 0.12 cambia l'API builder/parser → 5.4.0. |
| `ognl.version` | 3.2.10 | 3.3.5 | 🟡 | Java 8 OK. Cambia `MemberAccess` (interfaccia) → serve adattare `elements`. Valutare. |
| `javassist.version` | 3.24.0-GA | **3.30.2-GA**  | ✅ fatto | Java 8 OK, legge class file recenti (utile su JRE 17+). Usato da Hibernate e da `SessionFactoryBuilder`. |
| `commons.io.version` | 2.7 | **2.22.0** | ✅ fatto | CVE-2024-47554 (fixata in 2.14). Java 8 OK. |
| `commons.fileupload.version` | 1.5 | **1.6.0**  | ✅ fatto | CVE-2025-48976. Java 8, javax. |
| `commons.email.version` | 1.5 | **1.6.0**  | ✅ fatto | Java 8. Usa `com.sun.mail:jakarta.mail` 1.6.7 (package `javax.mail`): rivedere esclusioni con `javax.mail` 1.6.2. |
| `commons.configuration.version` | 2.10.1 | **2.15.x**  | ✅ fatto | Minor, Java 8. |
| `commons.collections.version` | 3.2.2 | 3.2.2 | 🟢 | Già fixata. |
| `commons.lang.version` | 2.5 | 2.5→2.6  | ✅ fatto | commons-lang 2 è EOL; migrazione a `lang3` → 5.4.0. |
| `guava.version` | 32.0.0-jre | **33.x-jre**  | ✅ fatto | Java 8 OK. |
| `jsoup.version` | 1.15.3 | **1.23.x**  | ✅ fatto | Java 8. CVE-2022-36033 era fixata nella 1.15.3: aggiornare comunque. |
| `json.version` | 20231013 | **20260814**  | ✅ fatto | Java 8. CVE-2023-5072 già fixata. |
| `fop.version` | 2.9 | **2.11**  | ✅ fatto | Java 8. |
| `joda-time.version` | 2.9.1 | **2.15.x**  | ✅ fatto | Solo dati tz e fix. |
| `aws.version` | 1.12.638 | **1.12.797**  | ✅ fatto | Patch. SDK v1 end-of-support dal 31/12/2025: migrazione a v2 → 5.4.0. |
| `jsqlparser.version` | 0.9.7 | 0.9.7 | 🔴 | 4.x ha API completamente diversa → 5.4.0. |
| `javax.mail.version` | 1.6.2 | 1.6.2 | 🟢 | Ultima javax. |
| `servlet.api.version` | 4.0.1 | 4.0.1 | — | Invariata (provided). |

### Dipendenze hardcoded nei moduli

| Modulo | Dipendenza | Attuale | Candidato | Classe |
|---|---|---|---|---|
| `code`, `elements` | `commons-beanutils` | 1.9.4 | **1.11.0** | ✅ fatto CVE-2025-48734 |
| `code`, `elements`, `dispatcher` | `commons-vfs2` | 2.8.0 | **2.10.0** | ✅ fatto |
| `code` / `portofino-database` | `rxjava` | 2.2.21 / 2.2.10 | **2.2.21** ovunque | ✅ fatto |
| `elements` | `commons-codec` | 1.13 | **1.23.0** | ✅ fatto |
| `dispatcher` | `grizzly-core`, `grizzly-http-servlet` | 2.4.4 | 2.4.4 | 🟢 ultima 2.4 (solo test/dev) |
| `dispatcher` | `roaster-api/jdt` | 2.22.3.Final | 2.22.x / 2.31 | 🟡 verificare Java 8 |
| `keycloak` | `keycloak-core` | 23.0.4 | **26.0.8** | 🟡 Java 8 verificato sulla 26.0.8 (la 26.8.x contiene classi Java 15 → no). Si usa solo `TokenVerifier`. Verificare dipendenze transitive con enforcer. |
| `mail`, `portofino-core`, `security-shiro` | `javax.annotation-api` | 1.3.2 | 1.3.2 | — |
| `demo-tt`, `microservices/launcher` | `tomcat-embed-core` | 9.0.99 / 9.0.86 | **9.0.123** ovunque | ✅ fatto (usare una proprietà `tomcat.version`) |
| `demo-tt` | `postgresql` | 42.7.2 | **42.7.14** | ✅ fatto |
| `demo-tt` | `urlrewritefilter` | 4.0.3 | 4.0.4 | ✅ fatto |
| `portofino-crud`, `portofino-database`, `microservices/spring-boot` | `h2` (test) | 1.4.199 | 1.4.200 | ❌ resta 1.4.199: la 1.4.200 rompe il setup di `PortofinoBootSupportTest` |
| root (sempre incluso) | `jaxb-runtime` | 2.3.3 | **2.3.9** | ✅ fatto |
| root | `testng` | 7.5.1 | 7.5.1 | — (7.6+ richiede Java 11) |

### Plugin Maven (solo build, nessun impatto runtime)

✅ `jacoco` 0.8.7 → 0.8.12, `frontend-maven-plugin` 1.6 → 1.12.1 (demo-tt), rimosso `cobertura-maven-plugin`. ❌ `maven-compiler-plugin` e `maven-surefire-plugin` restano alle versioni attuali (vedi §1). Da fare prima della release: `maven-enforcer-plugin` 1.4.1 → 3.x con `extra-enforcer-rules` 1.8+ (l'attuale va in NPE).

---

## 4. Frontend (`ui`, Angular 13)

Angular 13 è fuori supporto da maggio 2023. Salire di major (14 → 18+) **non** è una modifica di manutenzione: breaking change in Material (MDC dalla 15), `@angular/flex-layout` deprecato e abbandonato, `ngx-quill`/`quill` 2. → **5.4.0**.

Per la 5.3.6:

- 🟢 `npm audit fix` **senza** `--force`, solo bump patch/minor dentro i range esistenti (`^13.3.x`, `luxon` 2.x, `rxjs` 7.x, `lodash`);
- 🟢 rimuovere `snyk` dalle `dependencies` (va in dev o fuori dal package pubblicato);
- 🟡 Node 16 (`nodejs.version` v16.13.0) è EOL: Angular 13 supporta Node 12/14/16, quindi la build resta su 16. Documentarlo.
- Pubblicare `portofino@5.3.6` su npm insieme agli artefatti Maven.

---

## 5. Decisioni prese

**D1 – Logback 1.2.13 + `logback.xml`.** Fatto. Come già sul branch `4.2.12-jakarta`. Nota di upgrade nel CHANGELOG: chi ha `logback.groovy` deve convertirlo (https://logback.qos.ch/translator/), altrimenti logback parte con la configurazione di default (tutto DEBUG su console). Logback 1.3+ (SLF4J 2) resta per la 5.4.0.

**D2 – Spring Boot 2.5.15.** Fatto. Le transitive vulnerabili (Tomcat, snakeyaml) vanno gestite con override puntuali.

**D3 – Liquibase 4.33.0.** Fatto lato codice. **Test sui DB a carico del team.** Cose da verificare:

- PostgreSQL, MySQL/MariaDB, Oracle, SQL Server, DB2, Derby, H2, Google Cloud SQL (c'è un `LockDatabaseChangeLogGenerator` custom);
- su un DB **già migrato con 4.8**: i changeset non devono ripartire (la colonna `FILENAME` deve coincidere con quella scritta dalla 4.8; se non coincide Liquibase li considera nuovi);
- aggiornamento dei checksum v8 → v9 al primo avvio;
- `include` / `includeAll` con `relativeToChangelogFile`, changelog nel classpath;
- **rischio Spring Boot 2.5 + snakeyaml 2**: Liquibase porta snakeyaml 2.4, ma Boot < 2.7.10 non è compatibile con snakeyaml 2 per leggere `application.yml`. Nel repo non ci sono file `.yml`, ma le applicazioni utente Boot con `application.yml` vanno provate (soluzione: usare `.properties`; forzare snakeyaml 1.33 non è stato verificato con Liquibase 4.33).

---

## 5b. Pull request aperte (Dependabot, Snyk, esterne) – verifica del 4 novembre 2026

55 PR aperte: 11 Dependabot, 42 Snyk (aperte a nome di alessiostalla), 1 esterna. Nessuna va mergiata così com'è: sono tutte su `master` @ 5.3.5 e in conflitto tra loro. Gli aggiornamenti utili si riportano a mano nel branch 5.3.6; le PR si chiudono con un commento che rimanda alla 5.3.6 o alla 5.4.0.

### Dependabot

| PR | Aggiornamento | Esito |
|---|---|---|
| #685 | logback 1.2.8 → 1.2.13 | ✅ già fatto (D1). Chiudere. |
| #712 | keycloak-core 23.0.4 → 25.0.0 | 🟡 superata: in valutazione 26.0.8 (Java 8 verificato). Chiudere. |
| #711, #706, #704, #702 | `ui`: braces 3.0.3, ejs 3.1.10, express 4.19.2, follow-redirects 1.15.6 | ✅ da includere. Solo dipendenze **dev** (build e dev server), bump dentro i range. Meglio rigenerare il lockfile con `npm audit fix` (senza `--force`, con Node 16 / npm 7 come la build) che mergiare 4 PR in conflitto sul `package-lock.json`. |
| #692, #621 | Spring 5.3 → 6.0 | 🔴 richiede Jakarta + Java 17 → 5.4.0. Chiudere. |
| #657, #658, #659 | H2 1.4.199 → 2.2.220 (test) | 🔴 H2 è solo `test`, non arriva nelle applicazioni; già la 1.4.200 rompe i test. → 5.4.0. Chiudere. |

### Snyk

| PR | Aggiornamento | Esito |
|---|---|---|
| #684 | logback 1.2.13 | ✅ già fatto |
| #683, #728, #753, #727 (parte logback) | logback 1.4 / 1.5 | 🔴 richiede SLF4J 2 → 5.4.0 |
| #717, #718 | Spring 5.3.38 / 5.3.39 | ✅ già fatto (5.3.39) |
| #723, #725, #750, #752 | Spring 6.1 / 6.2 | 🔴 → 5.4.0. **Rischio residuo**: #750 (Relative Path Traversal, SNYK-JAVA-ORGSPRINGFRAMEWORK-12008931) e #752 (Incorrect Authorization, SNYK-JAVA-ORGSPRINGFRAMEWORK-12817817) sono *high* e fixate solo in 6.x / 5.3 commerciale. Da verificare l'applicabilità: Portofino usa Jersey/RESTEasy e Shiro, non Spring MVC né Spring Security. |
| #714, #715, #716, #744 | Jackson 2.13 → 2.15.0 | 🟡→✅ **da includere**: fix "Stack-based Buffer Overflow" in jackson-core (SNYK-JAVA-COMFASTERXMLJACKSONCORE-10500754, *high*). Proposta: Jackson 2.18.x (non 2.15.0) con `jackson-bom`. |
| #742, #743 | Jackson 2.15 + swagger 2.2.11 + **Shiro 2.0.5** | Jackson/swagger sì; Shiro 2 🔴 (Java 11) |
| #751 | swagger-jaxrs2 2.2.35 | 🟡→✅ da includere insieme a Jackson |
| #713, #720, #724, #726, #736, #738, #741, #747, #749 | tomcat-embed-core 9.0.9x / 9.0.10x | ✅ già fatto (9.0.123) |
| #729–#735, #745 | commons-vfs2 2.10.0 | ✅ già fatto |
| #739, #740 | commons-fileupload 1.6.0 | ✅ già fatto |
| #737 | commons-beanutils 1.11.0 | ✅ già fatto |
| #721 | commons-io 2.14.0 | ✅ già fatto (2.22.0) |
| #719 | commons-codec 1.14 | ✅ già fatto (1.23.0) |
| #722 | fop 2.10 | ✅ già fatto (2.12) |
| #746 | RESTEasy 4.7.9 | ✅ già fatto (4.7.10) |
| #748 | pacchetto npm `snyk` | superata: `snyk` va tolto dalle `dependencies` di `ui` (§4) |
| #404 (2020) | hibernate-validator 6.0.19 | superata: 6.2.5 in valutazione |

### #755 – "Remove Java deserialization from JWT authentication" (contributor esterno)

Il problema è **reale**: `AbstractPortofinoRealm.extractPrincipalFromWebToken` deserializza con `ObjectInputStream` il claim `serialized-principal` (CWE-502), caricando le classi dal codebase dell'applicazione. La deserializzazione avviene **dopo** la verifica della firma HS512, quindi per sfruttarla serve conoscere `jwt.secret`. Con il secret, invece di "solo" impersonare un utente, si arriva potenzialmente a esecuzione di codice. Aggravanti: `demo-tt` ha un `jwt.secret` in chiaro nel repository (spesso copiato), e `ShiroSecurityModule` scrive nel log a WARN il secret generato quando manca.

La PR **non è mergiabile così**:

- aggiunge il metodo astratto `loadPrincipalById`: le librerie compilano (`ModelBasedRealm` e `KeyCloakPortofinoRealm` sono astratte), ma non lo implementa nessuna sottoclasse concreta (`Security.groovy`/`Security.java` di archetipi e demo-tt) → si rompono tutte le applicazioni esistenti;
- usa `principal.toString()` come identificativo: per i principal `Map` (il caso standard di `ModelBasedRealm`) produce `{id=…, …}`, non un id;
- elimina il claim `principal` (JSON "pulito" dell'utente) che oggi viaggia nel token.

**✅ Correzione fatta nella 5.3.6** (senza metodi astratti nuovi, compatibile con i realm esistenti):

1. `generateWebToken` non scrive più `serialized-principal`; aggiunge il claim `principal-id` = `getUserId(principal)`, metodo che ogni realm implementa già;
2. `extractPrincipalFromWebToken` non deserializza mai: ricarica l'utente con `getUserById(principal-id)` + `cleanUserPrincipal` (stessi tipi del login, utente cancellato → token rifiutato); se il realm non supporta `getUserById` usa il claim JSON `principal`;
3. token emessi dalle versioni precedenti: accettati, l'id viene ricavato dal claim JSON `principal`, `serialized-principal` ignorato;
4. `ModelBasedRealm` e il `Security.groovy` di demo-tt tolgono hash della password e token email dal claim `principal` (il JWT è leggibile da chi lo possiede);
5. `ModelBasedRealm.getUserById` apriva la sessione con il nome dell'entità invece che del database (ora serve davvero);
6. `ShiroSecurityModule` non scrive più nel log il `jwt.secret` generato;
7. test: `security-shiro/src/test/.../WebTokenTest.java` (7 test, compreso un token con `serialized-principal` malevolo che non viene deserializzato).

Effetti da verificare sulle applicazioni: una query in più a ogni richiesta autenticata (`getUserById`); i realm custom con `getUserById` non coerente con `getUserId` rifiutano i token (l'utente rifà login). Il `jwt.secret` in chiaro in `demo-tt/.../portofino.properties` resta: è la demo, ma va detto nella documentazione di non copiarlo.

Da fare: rispondere su #755 ringraziando il contributor e linkando la fix, poi chiuderla.

---

## 6. Piano di lavoro

1. **Baseline**: `mvn -DskipTests install` + `mvn test` sul `master` attuale con JDK 8. Salvare `mvn dependency:tree` e un report OWASP Dependency-Check / Snyk come riferimento.
2. ✅ **Batch 🟢** (fatto, vedi §1): Spring/Boot patch, Jersey/RESTEasy, commons-*, Groovy, javassist, SLF4J, jsoup/json/guava/fop/joda, AWS patch, Tomcat embed, postgresql, jaxb-runtime, plugin Maven.
3. **Batch 🟡** (D1–D3 già fatti; restano Hibernate 5.6, Jackson 2.18, Hibernate Validator 6.2, keycloak 26.0, swagger 2.2.x): un commit ciascuno, test mirati.
4. **Gate per ogni batch**:
   - `mvn -Pportofino-release -DperformRelease=true verify` senza gpg/deploy, oppure lanciare solo l'enforcer `enforceBytecodeVersion maxJdkVersion 1.8`: blocca transitive Java 11+;
   - test di unità (`dispatcher`, `elements`, `portofino-crud`, `portofino-database`);
   - smoke test di `demo-tt` su Tomcat 9 con JDK 8 **e** JDK 17 (login, CRUD, upload, export PDF/Excel, mail, wizard Upstairs);
   - nuovo report di vulnerabilità confrontato con la baseline.
5. **Frontend**: `npm audit fix`, build `ui` e `demo-tt`, pacchetto `portofino-5.3.6.tgz`.
6. **Release**: aggiornare `CHANGELOG.md` (sezione 5.3.6 con elenco dipendenze aggiornate e nota logback), `mvn release:prepare/perform` (tag `5.3.6`), pubblicazione npm, versione successiva `5.4.0-SNAPSHOT` per partire con `ROADMAP.md`.

---

## 7. Fuori scope (→ 5.4.0)

Jakarta EE / Tomcat 10-11, Java 17, Spring 6 / Boot 3, Hibernate 6, Shiro 2, jjwt 0.12, Quartz 2.5, logback 1.5 / SLF4J 2, Groovy 4, AWS SDK v2, jsqlparser 4, commons-lang3, Angular 17+ e rimozione di `flex-layout`.
