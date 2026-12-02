# Plan: Native Android-App "AiAndroCoder" — Multi-Provider-Multi-Account AI Coder (Kotlin/Compose)

## Ziel
Eine native Android-App (APK), die als eigenständiger Coding-Agent arbeitet: Sie nutzt mehrere
KI-Provider (NVIDIA NIM, OpenRouter, Kilo Gateway, generische OpenAI-kompatible) mit je
mehreren API-Key-Accounts (Failover-Pooling) und führt Datei-Operationen im vom Nutzer
gewählten Projektordner (SAF) aus. GitHub Actions baut signierte APKs.

## Entscheidungen (aus Interview)
- Produktform: native Android-App, alles on-device (Kotlin). Keine TS-Engine/CLI.
- UI/Build: Kotlin + Jetpack Compose, `minSdk 26`, Gradle Kotlin DSL.
- Provider: NVIDIA NIM, OpenRouter, Kilo Gateway, generische OpenAI-kompatible — ein
  OpenAI-kompatibles Adapter-Interface, eigene Registry-Einträge (Base-URL/Auth).
- Account = API-Key + Metadaten (Gewicht/Kostenlimit). Pooling-Default `failover`,
  optional `round-robin`/`least-used`. Retry bei 429/5xx/Timeout + Cooldown.
- Dateizugriff: SAF (persistente URI-Berechtigung, vom Nutzer gewählter Projektordner) +
  App-Sandbox. Keine echte Shell.
- Agent: Tool-Loop (read/write/edit(Patch)/list), Streaming, Projekt-Config-Datei
  (AGENTS.md im Projektordner) wird gelesen.
- Keys: Android Keystore (hardware-unterstützt); Config JSON privat; keine Cloud-Backups
  der Keys; keine Log-Ausgabe von Keys.
- Modellwahl: Config-Default + UI-Override (Provider/Modell/Account) + Fallback-Kette + Aliase
  (`default`/`fast`/`smart`).
- Session = ein Agentenlauf (Verlauf + Projektordner + Provider/Modell/Account-Kontext);
  Verlauf persistent in Room (lokal, kein Cloud-Backup), pro Projekt getrennt.
- Kontext/Token-Budget mit Auto-Trunkierung (ältere Nachrichten zuerst, Datei-Größenlimit).
- Kosten-/Quota-Enforcement pro Account: persistenter Token/Request-Zähler; bei Limit
  Deaktivierung/ Cooldown; `weight` steuert Verteilung.
- Loop-Terminierung: Max-Iterations (Config) + Hard-Timeout + Cancel (Job stornieren,
  Stream abbrechen) + Graceful Stop.
- Fehler/Recovery: Retry-Klassifikation (429/5xx/Timeout→Retry+Failover; 4xx→Account
  deaktivieren); Tool-Parse-Fehler→1x Reparatur; SAF-Entzug→Neu-Wahl; Antwort-Mismatch→
  normalisieren/validieren.
- Netzwerk: HTTPS strict (`usesCleartextTraffic=false`), Standard-Truststore + optionales
  Cert-Pinning pro Provider (default aus); keine Authorization-Header-Logs.
- HTTP-Client: Ktor Client (OkHttp-Engine) + kotlinx-serialization.
- Schema/Migration: Config `schemaVersion` + Migration; Room-Migrationen (kein Destructive);
  Account-Health/Cooldown persistent; neue Felder mit Defaults.
- AGENTS.md: projektspezifische Agent-Anweisungen (Rolle/Regeln/Tools/Muster), überschreibt
  App-Defaults; keine Keys erlaubt (Validierung); Provider/Keys nur in App-Config.
- First-Run: Onboarding (Provider→Key→Konto→SAF-Ordner); Default-Alias `default`→erster
  Account; kein Betrieb ohne Key.
- UI-Sprache: Deutsch als Default, i18n-fähig (strings.xml, Systemsprache respektiert).
- Modi: **Plan-Modus** (nur Analyse + Plan, keine Datei-Änderungen) und **Build-Modus**
  (führt Plan aus, write/edit erlaubt). Modus pro Session umschaltbar, globaler Default = Plan.
- Plan = strukturierter Datensatz (Titel, Schritte mit Status, betroffene Dateien, Risiken),
  persistent in der Session (Room) + in UI; "Plan ausführen"→Build.
- Tool-Gating pro Modus: Plan-Modus deaktiviert `write`/`edit` technisch; Build erlaubt sie.
- Build-Ausführung: wahlweise "schrittweise + Bestätigung" oder "automatisch"; Status je
  Schritt (offen/aktiv/erledigt/fehlgeschlagen); Fehler→Retry/Überspringen/Abbrechen.
- Datei-Änderungen: **direktes Schreiben** ohne Backup/Undo (Preflight optional).
- Modell-Discovery: **automatisch** via OpenAI-kompatibler `GET /models` (gecacht) + manuelle
  Fallbacks/Overrides; Aliase `default`/`fast`/`smart` bleiben konfigurierbar.
- Build ausschließlich via GitHub Actions (kein lokaler Build). Trigger: push/PR, Tag,
  `workflow_dispatch` (manueller Build). Artefakt: signiertes APK (universal + pro ABI),
  Release bei Tag. Lokale Gradle-Befehle dienen nur Tests/Lint, nicht dem APK-Bau.
- Out of Scope: AAB/Play Store, OAuth-Accounts, Remote-Server, echte Shell.

## Annahmen (Default)
- Paket-ID `ai.aicoder.app`, Lizenz MIT, Tests JUnit + Turbine/Kotlin-Koroutinen-Test.
- Jetpack: Compose BOM, Navigation-Compose, Room (Verlauf/Sessions), DataStore (Config/Stats),
  Ktor Client (OkHttp-Engine) + kotlinx-serialization, kotlinx-coroutines.

## Projektstruktur
```
app/src/main/java/ai/aicoder/
  MainActivity.kt
  ui/            Compose-Screens (Onboarding, Chat, Plan, Sessions, Providers, Accounts, Settings)
  core/          config (schemaVersion/Migration), registry, router, logger, types, mode
  providers/     base.kt, openaiCompat.kt, nvidiaNim.kt, openrouter.kt, kiloGateway.kt,
                 modelDiscovery.kt (GET /models, Cache)
  agent/         loop.kt, context.kt (Token-Budget/Trunkierung), planner.kt, planRecord.kt,
                 tools/{read,write,edit,list}.kt
  data/          keystore, configStore, projectStore (SAF), sessionStore (Room), statsStore
  net/           ktorClient, tlsConfig (Pinning)
app/src/main/res/values/ strings.xml (i18n, Deutsch Default)
app/src/test/    Unit (Router/Retry/Config/Trunkierung/Migration)
app/src/androidTest/ Instrumented (Keystore, SAF)
.github/workflows/ ci.yml (build APK), release.yml (signiertes APK bei Tag)
aicoder.config.example.json
```

## Aufgaben (geordnet)
1. Projekt-Setup: Gradle (Kotlin DSL), Compose, Dependencies, `AndroidManifest`
   (`allowBackup=false`, FileProvider), ProGuard, `.gitignore`, LICENSE, README,
   `aicoder.config.example.json`.
2. Core-Typen & Config: Provider/Account/Routing/Aliase; Config-Store (JSON privat);
   Key-Laden aus Keystore; Validierung.
3. Provider-Adapter: `base.kt` (Interface `chat`/`stream`/`tools`), `openaiCompat.kt`
   (generisch, Streaming + Tool-Calling normalisiert), dünne Subklassen für NVIDIA NIM /
   OpenRouter / Kilo Gateway (nur Base-URL/Auth); `modelDiscovery.kt` (GET /models, Cache,
   Fallback/Override).
4. Registry & Router: Account-Pools, Strategien failover/round-robin/least-used, Fallback-Kette
   (Modell → Provider → Account), Retry + Cooldown, Fehlerklassifikation (429/5xx/Timeout vs 4xx).
5. Sessions & Persistenz: Room (Verlauf/Sessions pro Projekt), DataStore (Config/Stats),
   Token-Budget + Auto-Trunkierung, Kosten-/Quota-Zähler + Limit-Enforcement.
6. Modi & Tool-Gating: Modus pro Session (Default Plan) in `core/mode`; Plan-Modus
   deaktiviert `write`/`edit` technisch, Build erlaubt sie.
7. Plan & Build: `planner.kt` (Plan-Datensatz: Titel/Schritte/Status/Dateien/Risiken),
   persistent in Session (Room) + UI; "Plan ausführen"→Build; Build wahlweise schrittweise
   mit Bestätigung oder automatisch, Status je Schritt, Fehler→Retry/Überspringen/Abbrechen.
8. Agent-Loop: Tool-Calling-Schleife, Streaming, Kontext-/Datei-Management, AGENTS.md laden;
   Max-Iterations + Hard-Timeout + Cancel (Job/Stream) + Graceful Stop; 1x Tool-Parse-Reparatur.
9. Tools: read/write/edit(Patch)/list über SAF; keine Shell.
10. UI (Compose): Onboarding, Chat-Stream, Plan-Ansicht, Session-Verwaltung, Provider-/Account-
    Verwaltung (Keys via Keystore), Modell-Aliase, Projektordner wählen (SAF), Modus-Umschalter,
    Cancel-Button, Einstellungen; i18n (strings.xml, Deutsch Default).
11. Tests: Unit (Router/Retry/Config/Trunkierung/Migration/Modus-Gating/Plan), Instrumented
    (Keystore, SAF), Tool-Tests.
12. CI (`.github/workflows/ci.yml`): Build **nur hier** (nicht lokal) via `assembleDebug`
    + Unit-Tests + Lint; Trigger push/PR + `workflow_dispatch`; APK als Artefakt-Upload
    (Instrumented Tests brauchen Emulator → separat/manuell).
13. Release (`.github/workflows/release.yml`): bei Tag signiertes APK (universal + pro ABI)
    via Secrets; GitHub Release. Kein lokaler Build.
14. Doku: README (Setup, Provider, Aliase, SAF, Sessions, Modi, AGENTS.md, Sicherheit).

## Betroffene Grenzen
- Neu: gesamtes Projekt (grünes Feld, nur README vorhanden).
- Android-App-Modul `app/` (UI, Agent, Provider, Daten, Netzwerk).
- GitHub-Actions-Workflows (CI/Build/Release).
- Keine bestehenden APIs/Module betroffen; keine Server/CLI.

## Datenfluss
1. Nutzer gibt Prompt im Chat (Session, Modus) ein.
2. Router löst Alias/Modell → Provider → Account (Pool, Health/Cooldown, Retry).
3. Provider-Adapter normalisiert Request → HTTP (Ktor/OkHttp, TLS) → Streaming-Response.
4. Agent-Loop: Tool-Calls → Tools (read/list; write/edit nur im Build) → SAF-Operationen;
   Tool-Resultate zurück ins Modell; Kontext via Token-Budget/Trunkierung.
5. Plan-Modus: `planner` erzeugt Plan-Datensatz (persistiert); Build-Modus führt ihn aus.
6. Persistenz: Verlauf/Session/Plan in Room; Config/Stats/Health in DataStore; Keys im Keystore.
7. UI (Compose) zeigt Stream, Plan-Status, Fehler; Cancel storniert Job/Stream.

## Risiken
- OpenAI-kompatibel ≠ identisch (Tool-Calling/Streaming) → Adapter normalisiert; Tests je Provider.
- Key-Store/SAF-Berechtigungen (Android-Versionen, `takePersistableUriPermission`,
  Entzug) → früh testen + Recovery-Flow.
- Secrets-Leak → Logger-Redaction, Keys nur im RAM/Keystore.
- Große Dateien/Streaming-UI → Performance (LazyColumn, Backpressure).
- Unbegrenzter Agent-Loop → Max-Iterations + Timeout + Cancel.
- Instrumented Tests in CI brauchen Emulator → Unit in CI, Instrumented separat.

## Validierung
- `./gradlew test` + `connectedAndroidTest` grün.
- Integrationstest: Failover bei simuliertem 429/Timeout; Retry+Cooldown; 4xx→Account-Deaktivierung.
- Trunkierung: Kontext unter Budget; Token-Zähler/Limit greift.
- Loop: Max-Iterations/Timeout/Cancel beenden den Lauf sauber.
- Modi: Plan-Modus schreibt keine Dateien (write/edit technisch blockiert); Build führt Plan
  aus; "Plan ausführen" wechselt Modus; Build schrittweise (Bestätigung) + automatisch.
- Migration: Config/Room-Upgrade von Vorversion; neue Felder mit Defaults.
- Discovery: `GET /models` liefert Modelle; Fallback/Override bei Fehlen; Cache greift.
- TLS: kein Cleartext; Pinning (wenn aktiv) greift; keine Header-Logs.
- Manueller Smoke: 2 Accounts → Failover im Log; SAF-Ordner wählen; Plan erstellen→ausführen;
  Datei editieren; Session nach Neustart wiederhergestellt; Onboarding bis erstes Prompt.
- Build läuft ausschließlich in GitHub Actions (CI + Release); kein lokaler APK-Bau.
- CI baut APK (push/PR + `workflow_dispatch`); Tag erzeugt signiertes GitHub Release.

## Out of Scope
- AAB/Play Store, OAuth-Accounts, Remote-Server/CLI, echte Shell, Web-/Desktop-UI.