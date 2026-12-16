---
name: kotlin-coroutines-flows
description: Kotlin Coroutines and Flow patterns for TotalCheck native Android — structured concurrency, FIFO serialization, StateFlow slicing, BroadcastReceiver goAsync, error handling, and pure JVM kotlinx-coroutines-test patterns. Use when writing or auditing coroutines, Flows, ViewModel state, widget sync, or unit tests.
metadata:
  origin: ECC (tailored for TotalCheck)
  last-updated: '2026-12-16'
---

# Kotlin Coroutines & Flows (TotalCheck Edition)

> **TotalCheck 專案適用邊界（強制優先遵守）**
> - **純離線單一 `:app` 模組**：無網路呼叫、無 KMP、無 Retrofit/Ktor，所有非同步作業皆為 Room、DataStore、SAF 檔案 I/O、桌面小工具同步與系統廣播。
> - **零新增測試依賴**：本專案使用 `junit:4.13.2` 與 `kotlinx-coroutines-test:1.10.2`；**未安裝 Turbine**，嚴禁引入 `app.cash.turbine` 或其他第三方測試庫。
> - **跨表交易與副作用順序**：Room 多步驟讀寫須包覆 `database.withTransaction`，外部副作用（鬧鐘／通知／小工具刷新）一律移至交易提交後執行。

## When to Activate

- Writing or auditing async code in `MainViewModel`, `OptimisticOverlayStore`, `WidgetSnapshotStore`, or `ChecklistRepository`
- Designing `StateFlow` domain slices and `combine` pipelines
- Implementing FIFO mutation queues, debounced writes, or optimistic rollback
- Handling `BroadcastReceiver` background work with `goAsync()`
- Writing deterministic pure-JVM coroutine tests with `kotlinx-coroutines-test`

## Structured Concurrency

### Scope Hierarchy

```
Process / AppDatabase Singleton
  ├── viewModelScope (MainViewModel)
  │     ├── OptimisticOverlayStore (SerialMutationQueue + StateFlow overlays)
  │     └── coroutineScope { } / supervisorScope { }
  ├── WidgetSnapshotStore dedicated Scope (SupervisorJob + CoroutineExceptionHandler)
  └── BroadcastReceiver goAsync() bounded coroutine (with PARTIAL_WAKE_LOCK & finally finish)
```

Always use structured concurrency — never `GlobalScope`:

```kotlin
// BAD
GlobalScope.launch { repository.sync() }

// GOOD — scoped to ViewModel lifecycle
viewModelScope.launch { repository.addItem(checklistId, label) }

// GOOD — scoped to composable lifecycle
LaunchedEffect(key) { snackbarHostState.showSnackbar(message) }
```

### Dedicated Background Scope with Exception Isolation

For long-lived singletons (such as `WidgetSnapshotStore` / `WidgetSyncManager`), always attach `SupervisorJob()` + `CoroutineExceptionHandler` so a single failure never kills the scope:

```kotlin
private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
    Log.e(TAG, "Unhandled widget sync error", throwable)
}
private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
```

### BroadcastReceiver `goAsync()` Boundary

Any coroutine launched from `BroadcastReceiver.onReceive` or `AppWidgetProvider.onDeleted` **MUST** use `goAsync()` and call `pendingResult.finish()` inside `finally` (with `PARTIAL_WAKE_LOCK` timeout for reminder receivers):

```kotlin
val pendingResult = goAsync()
scope.launch {
    try {
        preferencesRepository.clearWidgetPreferences(appWidgetId)
    } finally {
        pendingResult.finish()
    }
}
```

## FIFO Serialization & Optimistic Rollback

When rapid user taps mutate both an optimistic UI overlay and Room/DataStore (such as `SerialMutationQueue` in `OptimisticOverlayStore` or `WidgetSnapshotStore`), serialize writes through a single `Channel(Channel.UNLIMITED)` consumer and isolate per-task non-cancellation failures:

```kotlin
internal class SerialMutationQueue(scope: CoroutineScope) {
    private val channel = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    val consumerJob: Job = scope.launch {
        for (task in channel) {
            try {
                task()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Single task failure is isolated; caller handles rollback inside task
            }
        }
    }

    fun enqueue(block: suspend () -> Unit): Boolean = channel.trySend(block).isSuccess
}
```

Always guard rollback with a monotonic sequence token (`inFlightSeq`) so an older failed mutation never clobbers a newer in-flight mutation for the same item ID.

## Flow & StateFlow Patterns

### Domain-Sliced `StateFlow`

Use `SharingStarted.WhileSubscribed(5_000)` to keep upstream Room/DataStore collectors warm across configuration changes without leaking work in the background. Split large screen state into domain slices (`workspaceState`, `themeState`, `settingsState`, `reminderState`) so unrelated preference changes do not recompose the entire screen:

```kotlin
val themeState: StateFlow<ThemeUiState> = combine(
    themeConfig,
    isDarkMode,
    useDynamicColor,
) { config, dark, dynamic ->
    ThemeUiState(themeConfig = config, isDarkMode = dark, useDynamicColor = dynamic)
}.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5_000),
    initialValue = ThemeUiState(),
)
```

### Debounced Persistence with Cleanup Flush

For high-frequency text edits writing to DataStore (such as `ChecklistGeneralSettingsCard`), debounce writes (`~300ms`) and flush any pending edit on focus loss or `DisposableEffect.onDispose` so rapid typing neither drops edits nor hammers DataStore/widgets.

## Dispatchers

Always inject `CoroutineDispatcher`s (defaulting to `Dispatchers.Default` / `Dispatchers.IO`) into ViewModels and stores so unit tests can replace them with `TestDispatcher`s:

```kotlin
// CPU-intensive work (JSON parsing, overlay merging, sorting)
withContext(defaultDispatcher) { AppBackupCodec.decode(rawJson) }

// Blocking disk / SAF I/O
withContext(ioDispatcher) { DocumentUriReader.readText(context, uri) }
```

## Cancellation & Cleanup

### Cooperative Cancellation

Long-running loops must check for cancellation:

```kotlin
suspend fun processItems(items: List<CheckItemEntity>) = coroutineScope {
    for (item in items) {
        ensureActive() // throws CancellationException if cancelled
        process(item)
    }
}
```

### Cleanup with `try / finally`

Always reset UI busy flags (such as `isApplyingBackup = false`) inside `finally` so cancellation or exceptions never wedge the UI:

```kotlin
isApplyingBackup = true
try {
    applyBackup(payload)
} finally {
    isApplyingBackup = false
}
```

Never swallow `CancellationException` inside `runCatching` or `catch (t: Throwable)` — always rethrow it:

```kotlin
val result = runCatching { repository.updateItemTags(itemId, serialized) }
if (result.isFailure) {
    val error = result.exceptionOrNull()
    if (error is CancellationException) throw error
    rollbackOptimisticTags(itemId, seq)
}
```

## Pure JVM Testing (`kotlinx-coroutines-test`)

### Rule 1: Wrap `Dispatchers.setMain` / `resetMain` OUTSIDE `runTest`

When testing `ViewModel` (`viewModelScope` runs on `Dispatchers.Main`), **always** call `Dispatchers.setMain(dispatcher)` before `runTest(dispatcher)` and `Dispatchers.resetMain()` in `finally` **after** `runTest` finishes. Calling `resetMain()` inside `runTest` crashes during `runTest`'s teardown when `backgroundScope` / `viewModelScope` cleans up!

```kotlin
@Test
fun viewModel_publishesSlicesAfterStartupHold() {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
        runTest(dispatcher) {
            val vm = MainViewModel(
                repository = fakeRepo,
                preferences = fakePrefs,
                widgetPort = fakeWidgetPort,
                notificationPort = fakeNotificationPort,
                defaultDispatcher = dispatcher,
                ioDispatcher = dispatcher,
                uptimeMillisProvider = { testScheduler.currentTime },
            )
            // Keep WhileSubscribed(5_000) slices active via backgroundScope
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.workspaceState.collect()
            }

            advanceTimeBy(700L)
            runCurrent()
            assertFalse(vm.workspaceState.value.isStartupLoading)
        }
    } finally {
        Dispatchers.resetMain()
    }
}
```

### Rule 2: `UnconfinedTestDispatcher` for Eager Overlay / Queue Unit Tests

For unit tests directly exercising `OptimisticOverlayStore` or `TagFilterCoordinator` with `SharingStarted.Eagerly` and `flowOn(defaultDispatcher)`, use `runTest(UnconfinedTestDispatcher())` and pass `UnconfinedTestDispatcher(testScheduler)` as `defaultDispatcher` so multi-stage `combine + flowOn + stateIn` pipelines settle deterministically without missing dispatches.

### Rule 3: Zero Real Wall-Clock Dependencies

Never use `Thread.sleep`, `System.currentTimeMillis()`, `LocalDate.now()`, or `ZoneId.systemDefault()` in coroutine tests — inject `clock: () -> Long`, `zone: ZoneId`, and `uptimeMillisProvider = { testScheduler.currentTime }`.

## Anti-Patterns to Avoid

- Using `GlobalScope` — leaks coroutines with no structured cancellation
- Swallowing `CancellationException` inside `runCatching` or `catch (_: Throwable)`
- Calling `Dispatchers.resetMain()` inside `runTest` instead of outside it
- Mutating collections inside `MutableStateFlow` — always emit a new immutable copy via `_state.update { ... }`
- Using `flowOn(Dispatchers.Main)` to collect — collection dispatcher belongs to the collector
- Creating a new `Flow` inside a `@Composable` body without `remember`
- Launching a `BroadcastReceiver` coroutine without `goAsync()` + `finally { pendingResult.finish() }`
