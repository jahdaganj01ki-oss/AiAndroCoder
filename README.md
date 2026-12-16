# AiAndroCoder

Ein KI-Coding-Agent als native Android-App — geschrieben in Kotlin mit Jetpack Compose.

AiAndroCoder entwickelt komplette Android-Apps direkt vom Handy aus: Der Nutzer beschreibt eine App, der Agent plant, schreibt den Code, synchronisiert das Projekt mit GitHub und lässt Builds und Tests in GitHub Actions laufen. Bei Fehlern liest der Agent die CI-Logs, behebt die Ursache und startet den Build erneut, bis eine installierbare Debug-APK bereitsteht.

> Status: Neustart in Entwicklung. Meilenstein 0 (Fundament) ist abgeschlossen; die weitere Umsetzung folgt dem Meilensteinplan in [`docs/ROADMAP.md`](docs/ROADMAP.md).

## Features (geplant und in Umsetzung)

- **Agent mit Modi** — Plan, Build, Fix, Review und Ask, mit sichtbarem Tool-Verlauf und Freigabekarten für riskante Aktionen
- **Multi-Provider-Routing** — Free-Modelle von NVIDIA NIM, OpenRouter und Kilo Gateway plus beliebige OpenAI-kompatible Endpunkte
- **Mehrere Accounts pro Provider** — mit einstellbarer Wechselstrategie: manuell, Failover bei Fehlern, Round Robin, gewichtet oder bester Account, inklusive Cooldown und Circuit Breaker
- **GitHub-Integration** — OAuth Device Flow (PAT als Alternative), Sync über die Git-Data-API, Arbeitsbranches, Pull Requests
- **CI-Fix-Loop** — Builds und Tests in GitHub Actions, Fehlerklassifikation aus Logs, automatische Korrekturen mit Rundenlimit
- **Zwei Ziel-Stacks** — erzeugte Apps als Kotlin/Jetpack Compose oder klassische XML-Views, mit je vier CI-geprüften Vorlagen
- **Sicherheit** — API-Keys nur verschlüsselt im Android Keystore, Secret-Scan vor jedem Commit, Snapshots für Rückgängig

## Tech-Stack

| Bereich | Technologie |
|---|---|
| Sprache | Kotlin 2.0.21 |
| UI | Jetpack Compose (Material 3), Navigation Compose |
| Architektur | MVI mit StateFlow, Multi-Modul (`app`, `core`, `agent`, `providers`, `github`, `data`, `ui`) |
| Netzwerk | Ktor Client (OkHttp), kotlinx.serialization |
| Persistenz | Room (KSP), DataStore, Android Keystore |
| Android | minSdk 26, targetSdk/compileSdk 35, JDK 17 |

## Build

Voraussetzungen: Android Studio (aktuelle Version) oder JDK 17 + Android SDK 35.

```bash
./gradlew :app:assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
```

Die CI (`.github/workflows/android-ci.yml`) baut die Debug-APK, führt Unit-Tests und Lint aus und stellt APK sowie Berichte als Artefakte bereit.

## Grenzen

AiAndroCoder erzeugt ausschließlich **Debug-APKs** zum Installieren und Testen. Release-Builds, Signierung und Play-Store-Veröffentlichung sind bewusst nicht Teil des Umfangs.

## Lizenz

MIT — siehe [LICENSE](LICENSE).
