# Features To Do

This document tracks upcoming plans, architectural upgrades, and completed features for **R-Login**.

---

## Pending Features (Prioritized Order)

### 1. Modernization & Architecture Upgrades
- **Objective:** Clean up legacy boilerplate and migrate to modern Android Jetpack standards.
- **Planned Changes:**
  - **SQLiteOpenHelper to Room:** Migrate `Db.java` (`app.db` v5) to **Android Room** for compile-time SQL verification and typed DAOs.
  - **findViewById to ViewBinding:** Enable **ViewBinding** across all activities and adapters to eliminate manual view lookups.
  - **Background WorkManager:** Move periodic/background portal syncs into **WorkManager** workers.

---

## Completed Features

### Switchable Portal Gate App Icons
- **Implemented in:** Version `3.1.0` (`v3-dev`)
- **Summary:** Designed and implemented custom Portal Gate `R.` adaptive (`<adaptive-icon>` + `<monochrome>`) and legacy mipmap icons across 4 launcher `<activity-alias>` targets managed by `AppIconManager` and an interactive horizontal carousel (`AppIconPickerHelper`) in **Settings**, defaulting to **Classic Light** and allowing independent selection of **Classic Light**, **Classic Dark**, **Neo-Brutalist Light**, or **Neo-Brutalist Dark**.

### Security Hardening, Fail-Closed Crypto & Stability Overhaul
- **Implemented in:** Version `3.1.0` (`v3-dev`)
- **Summary:** Eliminated plaintext/raw-ciphertext fallbacks in `Crypt` and `Db.getDecrypted`; disabled cloud/ADB backup (`allowBackup="false"` + exclude rules); scoped cleartext HTTP solely to `172.16.0.20` via `network_security_config.xml`; hardened WebView JS credential escaping, HTTPS host validation, file/content access restrictions, and `onDestroy()` cleanup; sent Moodle `wstoken` via POST bodies and stripped tokens from browser fallbacks; added `FLAG_SECURE` to `EditActivity`; hardened `GitHubUpdater` APK origin checks, `STATUS_SUCCESSFUL` verification, HTML escaping, and Activity lifecycle guards; secured `QuickLoginWidgetProvider` with a random SharedPreferences nonce; narrowed `FileProvider` paths; enabled R8 minification with `@JavascriptInterface` keep rules; fixed `ReportActivity` infinite-loading and `< 75%` bunker states; introduced shared `AppExecutors` and singleton `Db.getInstance()`; scoped per-origin `SessionFlush` cookie clearing; and renamed `M-WiFi` across the app and docs to **Campus Wi-Fi** / **Wi-Fi**.

### Fedena Absence Log (Day Strip & Matrix Views)
- **Implemented in:** Version `3.1.0` (`v3-dev`)
- **Summary:** Built `AbsenteeTimetableActivity`, `AbsenteeTimetableParser`, and `AbsenteeDayAdapter` to authenticate with Fedena, locate `/student_attendance/student/<id>`, select `All courses` + `Overall` + `OK`, unwrap PrototypeJS stringified JSON `rows`, and render single-row Day Strip cards and Matrix grids (fitting up to 8 hour slots cleanly edge-to-edge) with course filtering and tap-to-inspect details.

### Moodle Course Notes & Offline Material Sync
- **Implemented in:** Version `3.1.0` (`v3-dev`)
- **Summary:** Added `CourseNotesActivity`, `CourseListAdapter`, `CourseSectionAdapter`, and Moodle Web Service APIs in `MoodleApiClient` (`core_enrol_get_users_courses`, `core_course_get_contents`) with live course search, collapsible sections, offline SQLite JSON caches, MIME/extension resolution, token-expiry retry, per-item download tracking, and local `Download` / `Open` / `Delete` management via `FileProvider`.

### Fedena Marksheet & Grade Viewer
- **Implemented in:** Version `3.1.0` (`v3-dev`)
- **Summary:** Built `PortalHttpClient`, `FedenaMarksheetClient`, `FedenaHtmlParser`, `MarksheetActivity`, and `MarksheetAdapter` for direct HTTPS CSRF login, examination group picking via themed dialogs, `colspan`/`rowspan` mark table extraction, expandable subject breakdowns, and PDF download/viewing.

### 75% Attendance Bunker Calculator
- **Implemented in:** Version `3.1.0` (`v3-dev`)
- **Summary:** Added `ReportAdapter.computeBunkerText` to display live safe-to-cut class margins or consecutive classes needed to reach 75% per subject across Regular and Duty Leave modes.

### Device Lockscreen Guard, SessionFlush & Intent Hardening
- **Implemented in:** Version `3.1.0` (`v3-dev`)
- **Summary:** Integrated `DeviceAuth` (`BiometricPrompt` + PIN/pattern/password fallback) in `EditActivity` before revealing/editing/deleting saved credentials, added `SessionFlush` for server logout + cookie/cache cleanup on account switches/deletions, hardened inter-activity `Intent`s to pass only site keys (reading via `Db.getDecrypted`), and added setup redirects for missing credentials.

### Moodle Assignments Direct API Engine & 30-Day Retention
- **Implemented in:** Version `3.1.0` (`v3-dev`)
- **Summary:** Replaced WebView assignment scraping with hybrid `MoodleApiClient` RPC (`core_calendar_get_action_events_by_timesort`) + `mod_assign_get_assignments` fallback and parallel 4-thread submission checks, added descending sort in the Completed tab, and tightened completed assignment retention to 30 days.

### Quick Settings Tile, 1×1 Home Screen Widget & Silent Error Feedback
- **Implemented in:** Version `3.0.0`
- **Summary:** Built `QuickLoginTileService`, `QuickLoginWidgetProvider`, `StatusNotifier` (silent channel + haptics), and `WifiAutoConnectManager` (`NetworkCallback`).

### Neo-Brutalist Theme & Dual-Layout Architecture
- **Implemented in:** Version `3.0.0`
- **Summary:** Added Neo-Brutalist theme designed by Shyam James (`@shyamjames`) with dynamic layout switching and inline password visibility toggle.

### Application Identity Migration & Release Notes Cache
- **Implemented in:** Version `3.0.0`
- **Summary:** Migrated package ID to `com.rlogin.rlogin` (`versionCode = 4`, `versionName = "3.0.0"`), added 2-slot `release_cache` promotion lifecycle, and added Markdown changelog formatting in `GitHubUpdater`.

### Settings Hub, Theming Engine & Updates Center
- **Implemented in:** Version `2.1.0`
- **Summary:** Added Settings Hub, theme/night-mode switcher, GitHub update check dialog, and About modal.

### Moodle LMS Pending Assignments Tracker
- **Implemented in:** Version `2.0.0`
- **Summary:** Built initial native assignments tracker with 6 urgency states, manual Done/Undo controls, and offline SQLite caching.
