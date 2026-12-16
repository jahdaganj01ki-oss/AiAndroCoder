# Roadmap

AiAndroCoder wird in Meilensteinen gebaut. Ein Meilenstein gilt als fertig, wenn seine Akzeptanzkriterien erfüllt sind und die CI grün ist.

| Meilenstein | Inhalt | Status |
|---|---|---|
| M0 | Fundament: Multi-Modul-Gerüst, Version Catalog, CI, Platzhalter-Screen | Fertig |
| M1 | Kernlogik: Config-Schema, Provider-Adapter, Router mit allen Wechselstrategien, Unit-Tests | Fertig |
| M2 | Provider-UI: Onboarding, Account-Verwaltung, Modellkatalog mit Free-Filter, Statistiken | Offen |
| M3 | Agent und lokale Projekte: Tool-Loop, Modi, Snapshots, Dateiansicht mit Diff | Offen |
| M4 | GitHub: OAuth Device Flow + PAT, Import, Sync über Git-Data-API, Pull Requests, Freigaben | Offen |
| M5 | CI und Fix-Loop: Workflow-Vorlage, Build-Status und Logs, Fehlerklassifikation, automatische Korrekturen | Offen |
| M6 | Vorlagen und XML-Stack: acht Vorlagen, Stack-Erkennung, XML-Validierung | Offen |
| M7 | Feinschliff: Review-Modus, Repo-Index, Benachrichtigungen, README und Fehlertexte | Offen |

## Festgelegte Entscheidungen

- Sauberer Neustart mit neuer Architektur; das Vorgängerprojekt liegt als `AiAndroCoder-Legacy` im Archiv.
- GitHub-Zugriff per OAuth Device Flow, PAT als Alternative.
- Projekte lokal auf dem Gerät, Sync mit GitHub über die Git-Data-API.
- Autonomie-Modell „Ausgewogen" als Standard, pro Projekt einstellbar.
- Ziel-Stacks: Kotlin/Jetpack Compose plus XML-Views.
- Ergebnis: nur Debug-APKs, keine Releases.
