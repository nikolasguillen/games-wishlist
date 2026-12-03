# CLAUDE.md

Modular Kotlin Multiplatform app (Android and iOS) for tracking a videogame wishlist, backed by the IGDB API.

Kotlin 2.4.20 · AGP 9.4.1 · Gradle 9.7.1 (JVM toolchain 21) · compileSdk/targetSdk 37 · minSdk 29 · Java 11
Compose Multiplatform 1.12.1 (Material 3: JetBrains 1.12.0-alpha03, Jetpack 1.5.0-beta01 on Android) · Koin 4.2.2 · Room 2.8.5 (KSP, bundled SQLite driver) · Ktor 3 + kotlinx.serialization · Navigation 3
Coil 3 · WorkManager + `koin-androidx-workmanager` (Radar's release-date refresh, Android only) · iOS 16+ target (Xcode, Kotlin/Native)

## Git

Never add a `Co-Authored-By: Claude` trailer (or any other attribution to Claude/Anthropic) to a commit
message, and no "Generated with Claude Code" footer to a PR body: the owner's global rule applies here too.

**`/speckit-implement` never commits on its own.** The owner reviews the code before each commit. Before every
commit, or every group of connected commits, stop, summarise what changed and which checks passed, propose the
message(s) in the format below, and wait for approval. Do not run `git commit` or the Spec Kit auto-commit script
until it is given, and ask again for the next commit: one approval covers only what was proposed. This applies every
time, without the owner having to say it. The auto-commit hooks of the other Spec Kit steps (specify, clarify, plan,
tasks, checklist, analyze) keep running as configured; those of the implement step are turned off in
`.specify/extensions/git/git-config.yml`.

Commit messages follow `type(scope): subject`, enforced by `.githooks/commit-msg`. Enable it once per clone
with `git config core.hooksPath .githooks`.

- **Types:** `feat`, `fix`, `refactor`, `perf`, `docs`, `test`, `style`, `build`, `chore`.
- **Scope** is optional; omit it when a commit spans several modules. When present it is a module name
  without the `core`/`feature` prefix (`ui`, `data`, `game-detail`, …) or `deps` / `docs`. The authoritative
  list is `SCOPES` in the hook.
- **Subject:** English, imperative, lowercase first letter, no trailing period, first line at most 72
  characters. Breaking changes use `!` (`feat(model)!: ...`).
- **Body** is optional, separated by a blank line, and explains *why*; wrap it at 72.
- Spec Kit commits keep their `[Spec Kit] ...` prefix and are exempt from the type/scope check.
- Merge, revert, `fixup!` and `squash!` messages are not checked.

## Commands

```bash
./gradlew :androidApp:assembleDebug                               # full debug build
./gradlew :feature:search:compileAndroidMain --console=plain -q  # fast single-module check (multiplatform module)
./gradlew :core:domain:compileCommonMainKotlinMetadata -q       # fast check of a multiplatform module's commonMain
./gradlew test                                                   # all JVM unit tests
./gradlew :core:data:testAndroidHostTest --console=plain -q      # single-module tests (multiplatform module)
./gradlew :core:ai:compileDebugKotlin --console=plain -q         # fast single-module check (Android-only module)
./gradlew :shared:linkDebugFrameworkIosSimulatorArm64 -q        # the iOS framework (macOS)
./gradlew :core:network:iosSimulatorArm64Test --console=plain -q # iOS-only tests (macOS; boots a simulator)
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -sdk iphonesimulator \
  -destination 'generic/platform=iOS Simulator' -derivedDataPath iosApp/build build   # the iOS app (macOS)
```

`./gradlew test` covers both kinds: a root `test` task depends on every multiplatform module's
`testAndroidHostTest`. `allTests` is not the project's command — it also runs the iOS simulator tests, which need
a Mac.

Prefer a single-module `compileAndroidMain` (`compileDebugKotlin` only exists on `:androidApp` and `:core:ai`) for
quick feedback; only run `:androidApp:assembleDebug` when the change spans modules or touches DI wiring.

This project is developed on both macOS and Windows. The commands above use the Unix wrapper; on Windows
(PowerShell) use the batch wrapper instead — `.\gradlew.bat :androidApp:assembleDebug`. Check the platform before
suggesting a command. The iOS targets exist only on macOS (`kotlin.native.ignoreDisabledTargets`): on Windows
Gradle skips them, and the `ios*` tasks and `xcodebuild` are Mac-only.

- **No detekt, ktlint, spotless, or CI are configured.** Do not propose a lint gate that does not exist.
- Never edit anything under `**/build/generated/**`.
- IGDB credentials (`IGDB_CLIENT_ID`, `IGDB_CLIENT_SECRET`) live in `local.properties` and are generated into
  `internal object IgdbCredentials` (under `build/`, never committed) by `core/network/build.gradle.kts`.
  Never commit them or move them into source.

## Module graph and dependency rules

20 modules (plus `build-logic/` and the `iosApp/` Xcode project), all under the `com.nikolasguillen.questlog.*` namespace. Sources live in `src/commonMain/kotlin/` and `src/androidMain/kotlin/` (`:core:ai` and `:androidApp` keep `src/main/java/`).

```
:androidApp  →  :shared  →  everything except :core:ai
:androidApp  →  :core:domain   (QuestLogApp schedules the periodic release refresh)
:feature:{search, radar, game-detail, lists, wishlist, settings, onboarding}
:core:{common, model, network, database, cloud, data, domain, ui, designsystem, navigation, ai}
```

These boundaries are load-bearing — check them before adding a dependency:

- **`:shared` is the only module that knows about navigation.** It owns the back stack, the navigation suite (a bottom bar or a side rail, by window size),
  the single `entryProvider` and the Koin assembly; `:androidApp` is only the Android entry point around it (the activity, the
  `Application`, the manifest). Feature modules own no nav graph. `:shared` depends on every other module except
  `:core:ai`.
- **`feature/*` depends only on** `:core:common`, `:core:model`, `:core:domain`, `:core:ui`,
  `:core:navigation`, `:core:designsystem`. **Never** on `:core:data`, `:core:network`, `:core:database`,
  or `:core:ai`.
- **`:core:cloud` is reachable only from `:core:data` and `:shared`.** It owns Firebase Auth and Firestore (through
  GitLive's multiplatform SDK) and the sign-in providers. No `dev.gitlive`, `com.google.firebase` or
  `androidx.credentials` import outside it, and its errors are its own `CloudException` subtypes, which `:core:data`
  maps.
- **`:core:ai` is reachable only from `:core:data`.** It wraps ML Kit's on-device GenAI client
  (`GeminiNanoClient`) and depends on nothing but that SDK and coroutines — not even `:core:model`.
  The KMP migration leaves it Android-only, since ML Kit GenAI has no multiplatform counterpart; see
  `docs/roadmap.md`.
- `:core:model` has no Android and no Compose dependency (only `kotlinx-serialization-core`). Keep it that way.
- **Build configuration lives in `build-logic/` convention plugins** (`questlog.kmp.library`, …). A module
  applies the plugin that matches its kind and declares only its own dependencies: the namespace,
  `compileSdk = 37`, `minSdk = 29` and Java 11 come from the plugin, never from the module. `:core:ai` keeps a hand-written build file on
  purpose, being Android-only; `:androidApp` applies `questlog.android.application`, because AGP 9 does not allow an
  application module to be multiplatform. Register a new module in
  `settings.gradle.kts`.

## Data flow

```
ViewModel → UseCase → GameRepository → IgdbApiService / Room DAO → mapper → core:model
```

Concrete chain for search: `feature/search/SearchViewModel.kt` →
`core/domain/usecase/search/SearchGamesUseCase.kt` → `core/data/repository/GameRepositoryImpl.kt` →
`core/network/IgdbApiService.kt`.

`GameRepository` (the interface) lives in `core/domain/repository/`; the single implementation lives in
`core/data/`. `AccountRepository` and `BackupRepository` are the owner-approved second and third repositories, for
the cloud account and the cloud backup; they share no data with the game repository. Use cases are plain classes with `operator fun invoke(...)` — there is no base `UseCase` type.

## Non-negotiable rules

- One `data class` / `sealed interface` / `class` per file. **One exception:** a `sealed` hierarchy keeps
  its direct implementations in the same file — they are one closed set and only mean anything together.
  That is `core/navigation/Routes.kt` and the state/event/effect files under `feature/*/model/`. The
  exception does not extend to types that merely live nearby: a cross-ref, a relation POJO or a second
  model gets its own file.
- UI-layer models carry the `UiModel` suffix. Domain models stay clean.
- A cross-module `Res` import is always aliased **`<Module>Res`** — `CoreUiRes` for `:core:ui`, and the same
  shape for any other module that ends up exporting resources. Never a bare `Res` or a shortened alias: the
  point is that the reader can tell which module owns the resource. A module's **own** `Res` is imported
  bare, because there is nothing to disambiguate and the alias only adds noise. `:core:ui` is currently
  the only module whose resources are read from outside it (its `publicResClass` is on). Every resource
  also needs its own import; `core/ui/CLAUDE.md` lists the ways Compose resources differ from Android's.
- **Text that can come from `strings.xml` is `UiText`** (`core/ui/model/UiText.kt`) in UiState and
  UiModels — anything formatted through a resource (`platforms_format`), given a resource fallback
  (`release_date_tba`), or derived from an enum (`GameStatus.toLabelUiText()`). A value that can only
  ever come from the data source — a game's name, a studio, a year, the user's own search queries — stays
  `String`: `UiText.DynamicString` around it buys nothing and only adds an unwrap at the call site.
  The test is *could this string ever be a resource?*, not *is it shown on screen?* When that test is a
  genuine coin flip, pick `UiText`: widening a `String` later means touching the model, the mapper, every
  composable that reads it and every preview that builds it, while narrowing a `UiText` is deleting a
  wrapper.
- Never hardcode display text in a model, mapper, composable or any other logic — it belongs in
  `strings.xml`. Domain models hold raw data or enums only; labels are resolved in the UI layer.
- Before writing a `dp` literal, look for the token in `MaterialTheme.spacing`.
- Dialogs: use `CustomAlertDialog` from `:core:ui`, never Material's `AlertDialog`.
- Filter and sort by **ID, never by name**. That logic belongs in a ViewModel, UseCase, or Mapper —
  never in a composable. Composables render and emit events, nothing else.
- Collect flows with `collectAsStateWithLifecycle()`.
- **Before writing a modifier or a component, check whether it already exists** in
  `core/ui/util/modifiers/` and `core/ui/component/`.
- Comments, KDoc, and all internal documentation are written **in English**, regardless of the language of
  the conversation.

## Where things live

| What | Where |
|---|---|
| `AppResult`, `RepositoryError` | `core/model/` (not `core/data`) |
| `UiText` | `core/ui/model/UiText.kt` |
| Spacing / color / typography tokens | `core/designsystem/theme/` |
| Shared composables, reusable modifiers | `core/ui/component/`, `core/ui/util/modifiers/` |
| Nav routes (`NavKey`) | `core/navigation/Routes.kt` |
| Navigation entry point (`NavDisplay` + the single `entryProvider`) | `shared/src/commonMain/kotlin/com/nikolasguillen/questlog/shared/QuestLogNavDisplay.kt` |
| Theme resolution, navigation suite (bottom bar or side rail) and back stack | `shared/.../QuestLogRoot.kt`, `shared/.../QuestLogNavigationSuite.kt`, `shared/.../TopLevelDestination.kt` |
| Two-pane Search and game detail on a window of at least 840dp: the scene, its strategy, its back handler and the open/back rules | `shared/.../SearchDetailScene.kt`, `.../SearchDetailSceneStrategy.kt`, `.../SearchDetailBackHandler.kt`, `.../SearchDetailPanes.kt` |
| Koin assembly (`initKoin`) and every ViewModel binding | `shared/.../di/SharedKoin.kt`, `shared/.../di/ViewModelModule.kt` |
| Splash screen, edge-to-edge, deep link parsing | `androidApp/.../MainActivity.kt` |
| iOS entry points (`startQuestLog`, `runAppRefreshTask`, `MainViewController`) and the Xcode project that hosts them | `shared/src/iosMain/.../QuestLogIos.kt`, `.../MainViewController.kt`, `iosApp/` |
| Swift services that Kotlin calls (FoundationModels and BackgroundTasks are Swift-only), passed in through `startQuestLog` from the app delegate | `iosApp/iosApp/` (`FoundationModelsBridge`, `ReleaseRefreshTask`, `AppDelegate`) |
| Firebase config (`google-services.json`, `GoogleService-Info.plist`, both git-ignored) and the Firestore rules | `androidApp/`, `iosApp/iosApp/`, `firebase/firestore.rules` |
| Shared UI constants | `core/ui/util/Constants.kt` (`object UiConstants`) |
| Network↔domain↔entity mappers | `core/data/mapper/GameMapper.kt` |
| `GameDescriptionTranslator` | `core/domain/translation/` (impl in `core/data/translation/`) |

## Directory-specific instructions

Additional `CLAUDE.md` files are loaded automatically when you work inside these directories:
`feature/`, `core/data/`, `core/network/`, `core/database/`, `core/cloud/`, `core/ui/`, `core/designsystem/`.
Read them before changing code in those modules.

**These files are instructions, not a changelog.** When a change deletes the thing a rule was about,
delete the rule in the same commit — do not rewrite it into a note saying the thing is gone. Check whether
a neighbouring rule already covers what is left. The same applies to `docs/tech-debt.md`: remove a
resolved entry instead of annotating it as fixed. History belongs in commit messages.

## Working in a multiplatform codebase

The whole project is Kotlin Multiplatform with Compose Multiplatform for the UI. **iOS is the only platform
besides Android** (no desktop, no web); the iOS follow-ups are in `docs/roadmap.md`. Every module except `:core:ai`
and `:androidApp` is multiplatform. The history and decisions are in `specs/010-kmp-migration`.

- **Android must build and pass its tests at every commit** (`./gradlew :androidApp:assembleDebug`,
  `./gradlew test`). Never delete or weaken a test to get there.
- **Shared code goes in `commonMain`.** Never import `android.*` or `java.*` there: dates are `kotlinx-datetime`, files and IO are `kotlinx-io`, and a string with a placeholder
  is a Compose resource with positional `%1$s`.
- **A platform capability is a contract owned by shared code, with one implementation per platform** — the
  shape `ReleaseRefreshScheduler`, `GameDescriptionTranslator`, `AppVersionProvider` and
  `NetworkStatusProvider` already have. Every file in `androidMain` or `iosMain` implements one of the
  capabilities in `specs/010-kmp-migration/contracts/platform-contracts.md`; a new capability is added there
  first, together with what the platform that lacks it does.
- **`expect`/`actual` is for a single function or composable**; a service with state is an interface in
  `commonMain` bound per platform in that module's `*PlatformModule`. `:shared` assembles the Koin graph.
- **Library swaps are decided in the plan, not on the side.** Do not swap one outside the task that calls
  for it.
- **A new module or dependency edge must be called out explicitly**, and the module-boundary rules above still
  hold.
- Keep `:core:model` free of Android and Compose dependencies.
- Anything only the Mac can verify (iOS compile, `iosApp/`, simulator tests) is said so rather than assumed;
  a change to shared code is checked on Android and, when a Mac is at hand, on the iOS simulator.

When a decision would be hard to undo, say so and let the owner choose.

## Known deviations

`docs/tech-debt.md` lists the places where the codebase does **not** follow the rules above, plus known
technical risks. When you encounter one of them: do not silently "fix" it while working on something else,
and do not treat it as the convention to imitate. Mention it and move on unless the fix was asked for.

## Planned features

`docs/roadmap.md` holds the agreed shape and build order of the features that do not exist yet (Discover
feed, Radar timeline, release notifications), along with the design decisions behind them. Read it before
proposing an alternative structure for any of those — the trade-offs were already weighed.
