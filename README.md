# Notely

A fast, offline-first notes app for Android, written in Kotlin with Jetpack Compose and Material 3.

Notes are stored locally in Room, written in Markdown, and organized with folders and tags. No account, no tracking, no network permission. Your notes stay on your device, and you can export everything to a portable JSON backup at any time.

## Features

- **Markdown editor** with a native preview: headings, bold, italic, inline code, lists, quotes, code blocks, and dividers, rendered in Compose without a WebView.
- **Folders and tags** for organization, with filter chips on the home screen.
- **Ranked full-text search** across titles, bodies, and tags: prefix matching while you type, `"quoted phrases"`, `-exclusions`, and `tag:` / `title:` field filters, diacritic-insensitive.
- **Reminders** per note with daily, weekday, weekly, and monthly recurrence, snoozing that never shifts the schedule anchor, and DST-safe local times.
- **Version history**: every edit snapshots the previous content (bounded, deduplicated), with line-level diffs and undoable restores.
- **Pin and archive** for keeping important notes on top and old ones out of the way.
- **Dark mode** with system, light, and dark themes.
- **JSON export and import** through the system file picker. The backup format is documented below and shared with the [notely-cli](https://github.com/aoki-yuna/notely-cli) companion tool.
- **Offline by design**: the app declares no internet permission.

## Screenshots

| Notes grid | Editor | Markdown preview |
| --- | --- | --- |
| Staggered card grid with search, folder and tag chips, pinned notes first | Distraction-free editor with folder picker and tag field | Rendered Markdown with headings, lists, quotes, and code blocks |

## Architecture

Single-module app with a clean layered structure and manual dependency injection. The UI observes a single `StateFlow` from the ViewModel; filtering and Markdown parsing are pure Kotlin and unit-tested.

```mermaid
flowchart TD
    UI[Compose UI<br/>NotesScreen / EditorScreen] --> VM[NotesViewModel<br/>StateFlow]
    VM --> Repo[NoteRepository]
    Repo --> Room[(Room database<br/>notes + folders)]
    VM --> Domain[Domain<br/>NoteFilter / Markdown / ExportImport]
    Domain --> JSON[JSON backup v1]
    JSON -. shared format .-> CLI[notely-cli<br/>Rust companion]
```

```text
app/src/main/java/dev/aokiyuna/notes/
├── MainActivity.kt          # entry point, export/import launchers
├── NotelyApp.kt          # manual DI container
├── data/                    # Room entities, DAO, database, repository
├── domain/                  # Markdown parser, filtering, JSON backup
└── ui/                      # Compose screens, ViewModel, theme
```

## Tech stack

- Kotlin, Jetpack Compose, Material 3
- Room with Kotlin coroutines and Flow
- MVVM with unidirectional data flow
- JUnit unit tests for the domain layer
- GitHub Actions CI: unit tests and debug APK on every push

## Building

Requirements: JDK 17 and the Android SDK (API 35).

```bash
./gradlew testDebugUnitTest   # unit tests
./gradlew assembleDebug       # debug APK
```

The APK is produced at `app/build/outputs/apk/debug/app-debug.apk`. CI also uploads it as a build artifact.

## Backup format

Export produces a single JSON file:

```json
{
  "app": "notely",
  "version": 1,
  "exportedAt": 1766534400000,
  "folders": [{ "id": 1, "name": "Travel" }],
  "notes": [
    {
      "id": 1,
      "title": "Trip to Fukuoka",
      "body": "# Plan\n- ramen",
      "folderId": 1,
      "tags": ["travel", "food"],
      "pinned": true,
      "archived": false,
      "createdAt": 1766534400000,
      "updatedAt": 1766534400000
    }
  ]
}
```

Importing a backup adds its notes to the current library; existing notes are never overwritten.

## 日本語

Notely は、Kotlin と Jetpack Compose で作られた Android 向けのオフライン・ノートアプリです。Markdown 編集、フォルダとタグ、検索、ピン留め、アーカイブ、ダークモード、JSON バックアップに対応しています。アカウント不要で、データは端末内のみに保存されます。

## License

[MIT](LICENSE)
