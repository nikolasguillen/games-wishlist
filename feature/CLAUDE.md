# CLAUDE.md — feature modules

Applies to `feature/search`, `feature/radar`, `feature/game-detail`, `feature/lists`, `feature/wishlist`,
`feature/settings`, `feature/onboarding`.
Read the root `CLAUDE.md` first for the module dependency rules.

## Module layout

```
feature/<name>/src/commonMain/kotlin/com/nikolasguillen/questlog/feature/<name>/
  <Name>Screen.kt         public screen + internal stateless content + private @Preview
  <Name>ViewModel.kt
  components/             sub-composables, one logical unit per file
  mapper/                 internal top-level extension functions
  model/                  UiState, UiEvent, UiEffect, ContentState, *UiModel — one type per file
feature/<name>/src/commonMain/composeResources/values/strings.xml   per-feature strings
feature/<name>/src/androidHostTest/kotlin/...                      the JVM tests
```

The directory `feature/game-detail` maps to the package `feature.gamedetail` (no hyphen). A feature's
build file applies `questlog.kmp.feature`, which supplies the six allowed `:core:*` modules, Compose and the test
libraries, and lists only what that feature adds on top (Coil, `kotlinx-datetime`, haze, the back handler).
Copy `feature/onboarding/build.gradle.kts` when adding a module.

## Screen structure

Split every screen in two. The public composable takes the ViewModel, collects state, and handles effects;
it delegates to a stateless content composable that takes the state and `onEvent`:

```kotlin
@Suppress("ParamsComparedByRef")
@Composable
fun WishlistScreen(viewModel: WishlistViewModel, onGameClick: (Int) -> Unit, modifier: Modifier = Modifier)

@Composable
internal fun WishlistContent(state: WishlistUiState, onEvent: (WishlistUiEvent) -> Unit, modifier: Modifier = Modifier)
```

`modifier: Modifier = Modifier` is always the trailing parameter. The VM-taking overload carries
`@Suppress("ParamsComparedByRef")` — see `feature/wishlist/WishlistScreen.kt`.

Extract sub-composables into `components/` as soon as they form a logical unit. Do not let a screen file
grow into a "God UI" file. Give every new composable a `@QuestLogPreviews` (multiple ones — Loading,
Success, Empty, Error — when the state is non-trivial), `private`, wrapped in
`QuestLogTheme { }`.

## State, events, effects

- **State**: `@Immutable internal data class <Name>UiState(...)` with defaults for every field.
- **Content lifecycle**: a `sealed interface <Name>ContentState` nested in the state (`Loading`, `Success`,
  `Empty`, `Error`) so `when` stays exhaustive and smart-casts. **One per independent content area, not
  one per screen.** Search has two — `SearchContentState` for the results and `DiscoverContentState` for
  the feed — because the feed keeps loading and refreshing while results hold the screen and has to
  still be there when the query is cleared. Sharing one slot forces a shadow copy of whichever is not
  displayed plus a flag saying which that is; both disappear once each area owns its state. Which one
  renders is *derived*, never stored: `SearchContentState.Idle` means "no search running", so the feed
  is what the content area shows.
- **Events**: a `sealed interface <Name>UiEvent` plus a single `internal fun onEvent(event)` with an
  exhaustive `when`. The UI passes `viewModel::onEvent` — never one callback per interaction.
- **One-shot effects**: `Channel<<Name>UiEffect>(Channel.BUFFERED)` + `receiveAsFlow()`, consumed with
  `LaunchedEffect { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { ... } }`.
  Reference: `feature/wishlist/WishlistScreen.kt`.
- **Dialogs**: the text is always resolved in the composable with `stringResource(...)`; a ViewModel hands over
  a `UiText` only for content that is not fixed (`AccountBackupDialog.AccountChange.outcome`, which also reports
  the restore or backup that follows a sign-in, with a Retry when it fails). Who owns *whether it is open* depends
  on the dialog:
  - A confirmation that only emits one event when confirmed, and needs nothing but a flag or a string to
    word itself, is composable state, `rememberSaveable` so a rotation keeps it (Wishlist's delete, Search's
    clear history).
  - A dialog the ViewModel decides to show, or that has a lifecycle or content of its own, is a nullable
    `dialog: <Name>Dialog?` in the `UiState` (a sealed interface in `model/`) with a `DismissDialog` event
    (`AccountBackupDialog`, `SettingsDialog`).
  - A confirmation that needs a model the ViewModel already holds is ViewModel state too, because a model
    object is not saveable without a custom `Saver`. The ViewModel keeps the id and derives the model from the
    loaded list, so the dialog also closes when the item leaves the list (Wishlist's remove-game,
    `WishlistUiState.gamePendingRemoval`).
  - Never an effect that only sets a local boolean: if the ViewModel decides, it owns the state.

`@Immutable` is not only for `UiState`: every `ContentState`, every bottom-sheet or dialog `*State` and
every `*UiModel` carries it too, on the `sealed` interface rather than on its implementations when the
type is a hierarchy. Most of them hold a `List`, which the compiler infers as unstable, and that
instability propagates to whatever composable receives them. **`UiEvent` and `UiEffect` are the exception**
— they travel as lambda parameters, where stability changes nothing. The annotation is a promise, not a
hint: if a property can change under the same instance, Compose will skip a recomposition that should have
run, so check before adding it.

Two state-pipeline shapes coexist; both are fine, pick the one that matches the source:

- Derived from a use-case `Flow` → `.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Default())`
  (wishlist, lists). Fits a screen whose whole state is one or more continuously-observed sources and
  `combine()`-ing them is the whole job.
- Locally driven → `MutableStateFlow` + `_uiState.update { }` (search, which also owns a `TextFieldState`
  and debounces via `snapshotFlow` + `collectLatest` + `delay`; game-detail). Fits a screen that also owns
  state with no upstream `Flow` of its own — a bottom sheet, an in-flight error, an async lookup's
  lifecycle — mutated directly from event handlers. A continuously-observed source does not rule this shape
  out: fold it in with its own `viewModelScope.launch { source.collect { _uiState.update { ... } } }` in
  `init`, collected for the ViewModel's whole life rather than gated behind `WhileSubscribed`
  (`SearchViewModel.observeDiscoverFeed`, `GameDetailViewModel.observeContentState`).

## ViewModel injection

This is the easiest thing to get wrong.

A ViewModel is a plain class; its constructor parameters are its dependencies. Feature modules do not
depend on Koin and own no DI module: every ViewModel is registered in `shared/.../di/ViewModelModule.kt` with
`viewModelOf(::XViewModel)`.

**Route without arguments** → nothing else to write:

```kotlin
class SearchViewModel(...) : ViewModel()
```

**Route with arguments** → the argument is the *first constructor parameter*, *not* `SavedStateHandle`:

```kotlin
class WishlistViewModel(
    private val listId: Long,
    getWishlistDetailUseCase: GetWishlistDetailUseCase,
    ...
) : ViewModel()
```

The route supplies it when it obtains the ViewModel (see Navigation below); Koin takes the value from
`parametersOf` before it looks for a binding of that type.

**`SavedStateHandle` is not used anywhere in this project — do not introduce it.**
Reference: `feature/wishlist/WishlistViewModel.kt`.

## Navigation

Screens never navigate. They receive lambdas (`onGameClick: (Int) -> Unit`, `onBack: () -> Unit`).
There are no per-feature DI modules and no per-feature nav entry providers.

Adding a route means three edits, all outside the feature module:

1. A `@Serializable` `data object`/`data class` implementing `GameNavKey : NavKey` in
   `core/navigation/Routes.kt`.
2. A `subclass(...)` line for it in `core/navigation/GameNavSavedStateConfiguration.kt`: iOS cannot restore a
   back stack without it, and `RoutesSerializationTest` fails when the line is missing.
3. A branch in the single `entryProvider` inside `shared/.../QuestLogNavDisplay.kt`, obtaining the ViewModel with
   `koinViewModel<X>()` or, for a route with an argument,
   `koinViewModel<X> { parametersOf(key.someId) }`. A new ViewModel also needs a `viewModelOf` line in
   `ViewModelModule.kt`; `KoinGraphTest` (in `:shared`) fails if a dependency is not declared.

Navigation is plain backstack mutation: a push goes through `backStack.pushIfNotOnTop(route)`
(`shared/.../BackStackExtensions.kt`), which skips a route that is already the top entry so a double tap cannot stack
it twice, and a pop is `backStack.removeLastOrNull()`. The one exception is a game opened from the Search flow: on a
wide window it is shown beside the results and replaces the previous one instead of stacking, so it goes through
`openSearchDetail` and back through `navigateBack` (both in `shared/.../SearchDetailPanes.kt`) and its route is
`GameDetailRoute(id, fromSearch = true)`. A screen knows none of this. `GameDetailScreen` takes an optional
`onBackClick` (a back arrow) and an optional `onCloseClick` (an X in the same place, for when it is one pane of two and
has no history to go back through); `:shared` passes one or the other. A component that has to choose a layout by
shape reads the space it was given, not the window. A screen with a separate wide layout is the one case that
reads the window: it receives the window's width class from `:shared` as a `Boolean` (`isWideWindow`, the 840dp
rule `QuestLogRoot` already computes) and dispatches on it once, in one place, while the components inside either
layout still size themselves by the space they are given.

## Resources and visibility

- Each feature owns its `strings.xml`, and its `Res` is imported bare
  (`...feature.<name>.resources.Res`). Cross-module resources are always imported with an alias:
  `import com.nikolasguillen.questlog.core.ui.resources.Res as CoreUiRes`. Each resource used also needs its
  own import (`import ...resources.retry`) — the accessors are extension properties. The quirks of Compose
  resources (quotes, `%1$s`, vector colours) are in `core/ui/CLAUDE.md`.
- Android-only calls (`Intent`, `Context`, permissions, pickers) do not appear in a feature: they sit behind
  an `expect` in `:core:ui` — `rememberTextSharer()`, `rememberNotificationPermissionState()` and the like.
- Default to `internal` for anything local to the feature: UiState, UiEvent, mappers, sub-composables,
  `uiState`, `onEvent`. Only the screen entry point and the ViewModel class need to be public.

## Tests

`src/androidHostTest/` (run with `./gradlew :feature:<name>:testAndroidHostTest`), JUnit4 + MockK + `kotlinx-coroutines-test`. Mock the use cases directly, never the repository.
Standard setup: `StandardTestDispatcher`, `Dispatchers.setMain(...)` in `@Before` / `resetMain()` in
`@After`, `advanceUntilIdle()` after triggering an event. Give each test class a KDoc header explaining
what it covers. Reference: `feature/search/src/androidHostTest/.../SearchViewModelTest.kt`.
