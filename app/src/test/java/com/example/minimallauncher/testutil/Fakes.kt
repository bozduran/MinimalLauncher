package com.example.minimallauncher.testutil

import com.example.minimallauncher.data.AppChangeSource
import com.example.minimallauncher.data.AppInfo
import com.example.minimallauncher.data.AppLogger
import com.example.minimallauncher.data.AppRepository
import com.example.minimallauncher.data.LauncherGateway
import com.example.minimallauncher.data.SettingsRepository
import com.example.minimallauncher.ui.theme.DEFAULT_FONT_KEY
import com.example.minimallauncher.ui.theme.DEFAULT_THEME_KEY
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

/** Builds an [AppInfo] without repeating the activity-name noise in every test. */
fun app(label: String, packageName: String = label.lowercase(), activity: String = "MainActivity") =
    AppInfo(label = label, packageName = packageName, activityName = "$packageName.$activity")

/**
 * Hand-written [AppRepository] fake.
 *
 * Hand-written rather than mock-framework based: it is small, explicit, and the
 * gate/queue helpers are needed to reproduce real ordering hazards.
 */
class FakeAppRepository(apps: List<AppInfo> = emptyList()) : AppRepository {

    /** Result returned by the next load. Set before triggering a refresh. */
    var apps: List<AppInfo> = apps

    /** When non-null, the next load throws it (and [loadCount] is still incremented). */
    var failure: Throwable? = null

    var loadCount: Int = 0
        private set

    /** Optional hook run at the start of each load, for assertions on ordering. */
    var onLoad: (suspend (callIndex: Int) -> Unit)? = null

    private val gates = ArrayDeque<CompletableDeferred<Unit>>()

    /**
     * Makes the *next* call to [loadApps] suspend until the returned deferred is
     * completed. Calls are gated in FIFO order, so tests can release a later load
     * before an earlier one and force out-of-order completion.
     */
    fun gateNextLoad(): CompletableDeferred<Unit> =
        CompletableDeferred<Unit>().also { gates.addLast(it) }

    override suspend fun loadApps(): List<AppInfo> {
        loadCount++
        // Snapshot the result at call time so concurrent loads can be observed
        // returning different data regardless of completion order.
        val result = apps
        val error = failure
        val gate = gates.removeFirstOrNull()
        onLoad?.invoke(loadCount)
        gate?.await()
        error?.let { throw it }
        return result
    }
}

/** In-memory [SettingsRepository] with switchable read/write failures. */
class FakeSettingsRepository : SettingsRepository {

    private val favoritesFlow = MutableStateFlow<List<String>>(emptyList())
    private val hiddenFlow = MutableStateFlow<Set<String>>(emptySet())
    private val use24hFlow = MutableStateFlow(true)
    private val themeFlow = MutableStateFlow(DEFAULT_THEME_KEY)
    private val fontFlow = MutableStateFlow(DEFAULT_FONT_KEY)

    /** When non-null, every settings flow fails with it. */
    var failure: Throwable? = null

    /** When non-null, every write fails with it. */
    var writeFailure: Throwable? = null

    private val readErrorFlow = MutableStateFlow<Throwable?>(null)

    override val readError: Flow<Throwable?> = readErrorFlow

    /** Emits the sticky read-error that [DataStoreSettingsRepository] would raise. */
    fun failReads(error: Throwable) {
        readErrorFlow.value = error
    }

    private fun <T> read(source: Flow<T>): Flow<T> =
        failure?.let { error -> flow<T> { throw error } } ?: source

    override val favorites: Flow<List<String>> get() = read(favoritesFlow)
    override val hidden: Flow<Set<String>> get() = read(hiddenFlow)
    override val use24h: Flow<Boolean> get() = read(use24hFlow)
    override val themeKey: Flow<String> get() = read(themeFlow)
    override val fontKey: Flow<String> get() = read(fontFlow)

    val currentFavorites: List<String> get() = favoritesFlow.value
    val currentHidden: Set<String> get() = hiddenFlow.value
    val currentTheme: String get() = themeFlow.value
    val currentFont: String get() = fontFlow.value
    val currentUse24h: Boolean get() = use24hFlow.value

    fun setFavorites(vararg packages: String) {
        favoritesFlow.value = packages.toList()
    }

    fun setHidden(vararg packages: String) {
        hiddenFlow.value = packages.toSet()
    }

    fun setThemeKey(key: String) {
        themeFlow.value = key
    }

    fun setFontKey(key: String) {
        fontFlow.value = key
    }

    fun primeUse24h(value: Boolean) {
        use24hFlow.value = value
    }

    override suspend fun toggleFavorite(pkg: String) {
        writeFailure?.let { throw it }
        favoritesFlow.update { current -> if (pkg in current) current - pkg else current + pkg }
    }

    override suspend fun toggleHidden(pkg: String) {
        writeFailure?.let { throw it }
        hiddenFlow.update { current -> if (pkg in current) current - pkg else current + pkg }
    }

    override suspend fun setUse24h(value: Boolean) {
        writeFailure?.let { throw it }
        use24hFlow.value = value
    }

    override suspend fun setTheme(key: String) {
        writeFailure?.let { throw it }
        themeFlow.value = key
    }

    override suspend fun setFont(key: String) {
        writeFailure?.let { throw it }
        fontFlow.value = key
    }

    var pruneCalls: Int = 0
        private set

    override suspend fun pruneMissing(installed: Set<String>) {
        pruneCalls++
        writeFailure?.let { throw it }
        favoritesFlow.update { current -> current.filter { it in installed } }
        hiddenFlow.update { current -> current.filterTo(mutableSetOf()) { it in installed } }
    }
}

/** [AppChangeSource] whose events the test emits explicitly. */
class FakeAppChangeSource : AppChangeSource {

    private val events = MutableSharedFlow<Unit>(extraBufferCapacity = 16)

    override val changes: Flow<Unit> = events

    /** Simulates a package install/uninstall/update broadcast. */
    fun emitChange() {
        check(events.tryEmit(Unit)) { "change event dropped" }
    }
}

/**
 * [AppLogger] that keeps everything a test might assert on.
 *
 * [records] holds **failures only**, so the existing "nothing went wrong"
 * assertions keep their meaning now that the launcher also emits tracing;
 * [traces] holds the debug/info lines.
 */
class RecordingAppLogger : AppLogger {

    data class Record(val tag: String, val throwable: Throwable?, val message: String?)

    enum class Level { Debug, Info }

    data class Trace(val level: Level, val tag: String, val message: String)

    val records = mutableListOf<Record>()
    val traces = mutableListOf<Trace>()

    override fun debug(tag: String, message: String) {
        traces += Trace(Level.Debug, tag, message)
    }

    override fun info(tag: String, message: String) {
        traces += Trace(Level.Info, tag, message)
    }

    override fun record(tag: String, throwable: Throwable?, message: String?) {
        records += Record(tag, throwable, message)
    }

    fun recordsFor(tag: String): List<Record> = records.filter { it.tag == tag }

    fun tracesFor(tag: String): List<Trace> = traces.filter { it.tag == tag }

    /** Every info line for [tag], in order. */
    fun infosFor(tag: String): List<String> =
        tracesFor(tag).filter { it.level == Level.Info }.map { it.message }

    /** True when any trace (either level) for [tag] contains [fragment]. */
    fun traced(tag: String, fragment: String): Boolean =
        tracesFor(tag).any { fragment in it.message }
}

/**
 * [LauncherGateway] that records what the launcher tried to do.
 *
 * Asserting on the gateway is stronger than asserting on an internal event flow:
 * it verifies the actual outgoing action, including which app was opened.
 */
class FakeLauncherGateway : LauncherGateway {

    sealed interface Call {
        data class Launch(val app: AppInfo) : Call
        data class Details(val packageName: String) : Call
        data class Uninstall(val packageName: String) : Call
        data object HomeSettings : Call
        data object Clock : Call
        data object Calendar : Call
    }

    val calls = mutableListOf<Call>()

    /** Package names opened via [launch], in order. */
    val launchedPackages: List<String> get() = calls.filterIsInstance<Call.Launch>().map { it.app.packageName }

    /** When true, every action returns a failure, as if no activity could handle it. */
    var failEverything: Boolean = false

    private fun result(): Result<Unit> =
        if (failEverything) Result.failure(android.content.ActivityNotFoundException("no handler"))
        else Result.success(Unit)

    override fun launch(app: AppInfo): Result<Unit> {
        calls += Call.Launch(app)
        return result()
    }

    override fun openAppInfo(packageName: String): Result<Unit> {
        calls += Call.Details(packageName)
        return result()
    }

    override fun uninstall(packageName: String): Result<Unit> {
        calls += Call.Uninstall(packageName)
        return result()
    }

    override fun openHomeSettings(): Result<Unit> {
        calls += Call.HomeSettings
        return result()
    }

    override fun openClock(): Result<Unit> {
        calls += Call.Clock
        return result()
    }

    override fun openCalendar(): Result<Unit> {
        calls += Call.Calendar
        return result()
    }
}
