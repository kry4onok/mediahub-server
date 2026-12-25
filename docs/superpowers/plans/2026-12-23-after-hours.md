# AFTER HOURS Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** Implement approved AFTER HOURS Android/iOS MediaHub and verify real end-to-end business flows, favorites and integrations.
**Architecture:** Keep shared Compose UI with per-navigation-entry ViewModels, session generation leases and typed REST repositories. Independent favorites live in the library service database behind an application port; external metadata adapters live in the catalog service and are exposed through authenticated REST. Persistent changes use migration/versioning and existing outbox semantics.
**Tech Stack:** Existing Kotlin Multiplatform, Compose Multiplatform, Ktor, PostgreSQL/Flyway, gRPC and Kafka; preserve pinned build versions.
**Spec:** client/docs/superpowers/specs/2026-12-23-mediahub-redesign-design.md (user selected direction 05).

## Global Constraints
- Features branches only; client separate repo, exact server submodule pin; preserve prior uncommitted recovery fixes and user work.
- Colors: background #171626, surface #26243B, text #FAF5FF, secondary #A7A0C2, accent #C5A3FF, accent text #211735.
- No server address or technical server button on ordinary login. Connection stays reachable through help and profile settings.
- No fake posters/ratings, optimistic success or automatic mutation replay after unknown outcome. Password stays in memory; JWT in platform secure storage.
- Android Emulator and iOS Simulator sequentially; actual API and new screenshots required. Never claim missing-key TMDB check passed.
- Successful workflows must not increase DLQ. Poison-event handling tested only in isolated test infrastructure.

## Review Focus
- Favorite must survive deleting progress, cannot leak across users/origins, and is readable after a lost response.
- Quick progress cannot exceed total, replay writes, race editor updates or erase a draft on 409.
- Changing filters after errors must not show rows of the previous filter under the new selection.
- External metadata must validate provider types/units, bound requests, handle missing credentials without exposing secrets or inventing content.
- Large font, keyboard, navigation generation reset and the new hidden connection entry point must work on both platforms.

### Task 1: AFTER HOURS shared shell and existing state regressions
**Files:** client/shared/src/commonMain/.../ui/theme/MediaHubTheme.kt, ui/components/Components.kt, feature/auth/AuthScreen.kt, feature/catalog/MediaDetailViewModel.kt, feature/library/LibraryViewModel.kt; commonTest/.../feature/library/LibraryFlowTest.kt.
**Interfaces:** retain screen/repository action contracts; shared theme and form components consume MaterialTheme tokens.
- [x] Add failing tests for new-filter failure clearing stale rows/pagination and detail reload clearing obsolete success message; run :shared:testAndroidHostTest --rerun, expect two behavioral failures.
- [x] Fix those state transitions, apply approved palette/shapes/typography and login help dialog, preserving secure input and recovery actions.
- [x] Run ktlintFormat separately, then ktlintCheck :shared:testAndroidHostTest :androidApp:assembleDebug; expect all green. Commit client change.

### Task 2: Independent persistent favorites API
**Files:** server/features/library/.../{domain/Favorite.kt,port/FavoriteRepository.kt,application/ManageFavorites.kt,api/FavoriteRoutes.kt,infrastructure/persistence/JdbcFavoriteRepository.kt}; migration library/V5__favorites.sql; server/services/library/.../Main.kt; matching tests.
**Interfaces:** Favorite(userId,mediaId,createdAt); repository get/set/remove/list user scoped; idempotent PUT/DELETE /api/v1/library/favorites/{mediaId}, GET exact and paginated list. JWT user is authoritative; adding verifies media via existing MediaLookup.
- [x] RED tests: owner isolation, idempotency, absent media rejection, list boundaries, deleting progress preserves favorite, schema uniqueness and persistence; expect absent implementation failures.
- [x] Implement port/use case/JDBC migration/routes, wire service and document OpenAPI.
- [x] Run server ktlintCheck test integrationTest; expect green including old business scenarios. Commit.

### Task 3: Favorites and safe quick progress in shared client
**Files:** client core/network DTOs/ApiClient, feature/library repositories/ViewModels/screens, feature/catalog detail, App.kt; common tests.
**Interfaces:** typed favorite GET/PUT/DELETE/list with exact reconciliation; explicit pending/uncertain states. Quick progress uses EntryUpdateRequest(version,progress), GET before retry and clamps only valid increment.
- [x] RED tests for double tap, favorites surviving restart/library deletion, failed filter refresh, stale session result, lost response and 409 quick progress.
- [x] Implement hearts, favorite collection/filter, continue-watching section and +1 episode (film completion separately); start on collection and preserve navigation/filter state.
- [x] Verify whole common suite, style, APK, Native compilation; expect green. Commit client.

### Task 4: Real external catalog adapters
**Files:** server/integrations/{anilist,tmdb}/src/...; catalog application port/import use case/routes/service wiring; migration for nullable external artwork/summary if used; client external search/import state/UI; tests.
**Interfaces:** ExternalCatalog.search(query,type,limit) and fetch(externalId); normalized provider/media metadata, server-configured TMDB credentials, bounded timeout, no replay of imports without unique-reference read.
- [x] RED contract/use-case tests: movie units 1, missing episodes/type mismatch, unavailable upstream, missing key, duplicate imports, malformed ratings/artwork and ownership/auth.
- [x] Implement actual HTTPS adapters, authenticated search/import API, visible client loading/error and exact deduplication. Never store key in repository.
- [x] Run unit/integration plus live AniList and configured TMDB smoke; record missing configuration as unresolved, not mocked success. Commit.

### Task 5: Native UI and backend E2E verification
**Files:** client/iosApp/MediaHubUITests, repeatable Android UI driver/scripts, client/screens, client/USE_CASES.md, docs/verification; server system tests and OpenAPI.
**Interfaces:** real apps -> REST edge -> services/gRPC -> PostgreSQL/outbox -> Kafka -> catalog projection; isolated fixtures only.
- [x] Build/install real APK and iOS app; run host, Native Keychain and Android Keystore suites.
- [x] On both platforms exercise all navigation buttons, auth/restore/logout, all type/status/rating/favorite filters/reset, add, +1, status/rating/clear, favorites/reload/remove, delete/cancel, errors/409/drafts/server switch, keyboard and large font.
- [x] Measure outbox drain, consumer lag and DLQ offset delta around real rating/delete workflows; run isolated complete system tests including dependency outage and poison-event DLQ handling.
- [x] Export/inspect actual screenshots and update verification matrix with actual pass/failure/configuration limitations.
- [x] One independent whole-change review completed: 0 Critical, 5 Important fixed with RED→GREEN regressions, 6 Minor documented. Native Android/iOS and fresh system verification passed. Child published first at `910d0c2`; parent pins that exact available revision on the approved features branch. Retain worktree; verify recursive clone after push.
