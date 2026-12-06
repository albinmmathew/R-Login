# R-Login Roadmap Backup & Approval Gate Protocol

This document serves as the roadmap tracker and sequential execution log for **R-Login**.

---

## Governance Rules

1. **Sequential Execution:** Each priority item is reviewed, tested, and explicitly approved by the user before work on the next item begins.
2. **Review Before Execution:** Before modifying code for an approved phase, technical trade-offs and affected files are aligned first.
3. **No Unapproved Scope Creep:** New ideas or UI changes go into the backlog and are evaluated in sequence rather than injected mid-task.

---

## Pending Features (Prioritized Queue)

### Item 1: Security Hardening & Stability Audit Remediation
- **Status:** Queued (Identified in Full Code Audit — Awaiting Approval)
- **Target Scope:**
  - Disable `allowBackup` / exclude `app.db` & preferences; remove plaintext fallback in `Crypt.enc()`/`Crypt.dec()`; add `FLAG_SECURE` to `EditActivity`.
  - Scope `usesCleartextTraffic` via `network_security_config.xml` to `172.16.0.20` only.
  - Fix WebView JS credential escaping, domain allowlists before `evaluateJavascript`, file/content access hardening, `ReportActivity` infinite-loading failure paths, and `WebView.destroy()`.
  - Fix `GitHubUpdater` APK URL validation, download status checks, HTML escaping, and Activity lifecycle guards; protect `QuickLoginWidgetProvider` custom broadcast action.
  - Use `POST` body for `wstoken` in `MoodleApiClient` REST calls, validate URL schemes in external intents, and serialize concurrent downloads cleanly in `CourseNotesActivity`.
- **Verification Gate:**
  - `./gradlew.bat assembleDebug testDebugUnitTest` passes.
  - Regression-test login flows across Wi-Fi, Fedena (Reports, Marksheet, Absentee Timetable, WebView), and Moodle (Assignments, Course Notes).

---

### Item 2: Release Preparation (`v3.1.0`)
- **Status:** Pending Item 1 (Build config bumped to `versionCode = 5`, `versionName = "3.1.0"`)
- **Target Scope:**
  - Verify `versionCode = 5` / `versionName = "3.1.0"` and R8 release rules.
  - Signed release APK verification & copy changelog from `RELEASE_NOTES.md`.

---

### Item 3: Modernization Overhaul
- **Status:** Long-term Architecture
- **Target Scope:**
  - Migrate `Db.java` (`app.db` v5) from raw `SQLiteOpenHelper` to Android Room.
  - Replace `findViewById` across layouts/adapters with ViewBinding.
  - Move background syncs to `WorkManager` workers and centralize background thread executors.
- **Verification Gate:**
  - Zero regression across database persistence, UI, and background tasks.

---

## Completed Features

### Milestone `v3-dev`: Fedena Absentee Timetable (Day Strip & Matrix)
- **Implemented in:** `v3-dev` (Upcoming `v3.1.0`)
- **Summary:** Built `AbsenteeTimetableActivity`, `AbsenteeTimetableParser`, and `AbsenteeDayAdapter` with automated Fedena discovery & Overall submission, PrototypeJS stringified `rows` unwrap, single-row Day Strip & Matrix views (up to 8 hour slots edge-to-edge), course filter picker, and slot detail modals.

### Milestone `v3-dev`: Fedena Marksheet & Grade Viewer + 75% Bunker
- **Implemented in:** `v3-dev` (Upcoming `v3.1.0`)
- **Summary:** Built `PortalHttpClient`, `FedenaMarksheetClient`, `FedenaHtmlParser`, `MarksheetActivity`, and `MarksheetAdapter` for direct HTTPS exam parsing (`colspan`/`rowspan` support), themed exam selector, PDF downloads, and `ReportAdapter` 75% safe-cut/needed calculations.

### Milestone `v3-dev`: Moodle Course Notes & Direct Assignments API
- **Implemented in:** `v3-dev` (Upcoming `v3.1.0`)
- **Summary:** Built `MoodleApiClient`, `CourseNotesActivity`, `CourseListAdapter`, and `CourseSectionAdapter` for direct course/section browsing and offline file caching; migrated `AssignmentActivity` from WebView scraping to direct AJAX RPC + `mod_assign` parallel checks with 30-day completed retention and descending Completed tab sort.

### Milestone `v3-dev`: Device Lockscreen Auth, SessionFlush & Intent Hardening
- **Implemented in:** `v3-dev` (Upcoming `v3.1.0`)
- **Summary:** Integrated `DeviceAuth` (`BiometricPrompt`) in `EditActivity`, built `SessionFlush` for logout + cookie/cache isolation on credential changes/deletions, removed plaintext password extras from `Intent`s (using `Db.getDecrypted` locally), and added credential setup redirects.

### Milestone `3.0.0`: Quick Settings Tile, 1×1 Home Screen Widget & Silent Feedback
- **Implemented in:** Version `3.0.0`
- **Summary:** Built `QuickLoginTileService`, `QuickLoginWidgetProvider`, `StatusNotifier` (silent channel `rlogin_status_channel`, ID `1001`, haptic ticks), and `WifiAutoConnectManager` (`ConnectivityManager.NetworkCallback`).

### Milestone `3.0.0`: Neo-Brutalist Theme, Dual-Layout Engine & Release Caching
- **Implemented in:** Version `3.0.0`
- **Summary:** Added Neo-Brutalist theme by Shyam James (`@shyamjames`), dual XML layout switching, `com.rlogin.rlogin` package migration (`versionCode = 4`), 2-slot `release_cache`, and Markdown changelog formatting.

### Milestone `2.1.0`: Settings Hub, Theming Engine & Updates Center
- **Implemented in:** Version `2.1.0`
- **Summary:** Added Settings Hub, theme/night mode controls, GitHub update check dialog, and About modal.

### Milestone `2.0.0`: Moodle LMS Pending Assignments Tracker
- **Implemented in:** Version `2.0.0`
- **Summary:** Added native assignments tracker with 6 urgency states, offline SQLite cache, and manual completion + Undo.
