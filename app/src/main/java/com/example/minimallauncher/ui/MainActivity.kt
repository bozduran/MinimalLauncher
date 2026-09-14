package com.example.minimallauncher.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.lifecycleScope
import com.example.minimallauncher.R
import com.example.minimallauncher.data.AndroidProcessExitReporter
import com.example.minimallauncher.data.LogcatAppLogger
import com.example.minimallauncher.data.ProcessExitReporter
import com.example.minimallauncher.ui.theme.AppTextStyles
import com.example.minimallauncher.ui.theme.Dimens
import com.example.minimallauncher.ui.theme.LaunchTheme
import com.example.minimallauncher.ui.theme.LaunchThemeStore
import com.example.minimallauncher.ui.theme.MinimalLauncherTheme
import com.example.minimallauncher.ui.theme.TextSecondary
import com.example.minimallauncher.ui.theme.paletteFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val vm: LauncherViewModel by viewModels { LauncherViewModelFactory(application) }

    /**
     * Cold start is the launcher's headline metric, so its lifecycle is traced.
     *
     * A separate instance from the ViewModel's logger: this one is stateless, and
     * the Activity outlives no configuration change it cares about.
     */
    private val logger = LogcatAppLogger()

    /** Reads the saved theme without DataStore, so the launch window can match it. */
    private val launchThemeStore by lazy { LaunchThemeStore(this) }

    /** Explains how the previous run of this process ended; see [ProcessExitReporter]. */
    private val processExitReporter: ProcessExitReporter by lazy {
        AndroidProcessExitReporter(this, logger)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        logger.debug(TAG_LIFECYCLE, "onCreate")
        // Must run before super.onCreate so the launch window already has the right
        // background and system-bar icon colour; otherwise a light-theme user sees a
        // dark flash with light icons on the first frame of every Home press.
        setTheme(
            when (launchThemeStore.launchTheme()) {
                LaunchTheme.Dark -> R.style.Theme_MinimalLauncher_Launch_Dark
                LaunchTheme.Light -> R.style.Theme_MinimalLauncher_Launch_Light
            },
        )
        super.onCreate(savedInstanceState)

        // Whether this launch must be degraded has to be known before the first frame,
        // because it decides what may be composed at all — so this one platform query
        // is made on the main thread. It is a single local binder call over a short
        // list; the app enumeration, which is unbounded, is not treated this way.
        val startInSafeMode = processExitReporter.isSafeModeRequired(System.currentTimeMillis())
        logger.debug(TAG_LIFECYCLE, "starting degraded: $startInSafeMode")

        // Reading the traces behind those exits is not needed for the first frame, so
        // it stays off the main thread.
        lifecycleScope.launch(Dispatchers.IO) { processExitReporter.reportRecentExits() }

        // Applied once, with styles matching the launch theme. A later theme change is
        // handled by the effect below, which skips the first composition.
        enableEdgeToEdge(systemBarStyleFor(launchThemeStore.launchTheme()))

        setContent {
            val state by vm.uiState.collectAsState()
            val palette = remember(state.themeKey) { paletteFor(state.themeKey) }

            // Keep system-bar icons readable when the user switches between a light and
            // a dark theme at runtime.
            LaunchedEffect(palette) {
                enableEdgeToEdge(systemBarStyleFor(LaunchTheme.forBackground(palette.bg)))
            }

            MinimalLauncherTheme(palette = palette) {
                LauncherRoot(vm, startInSafeMode)
            }
        }
    }

    private fun systemBarStyleFor(theme: LaunchTheme): SystemBarStyle {
        val transparent = android.graphics.Color.TRANSPARENT
        return when (theme) {
            LaunchTheme.Dark -> SystemBarStyle.dark(transparent)
            LaunchTheme.Light -> SystemBarStyle.light(transparent, transparent)
        }
    }

    override fun onResume() {
        super.onResume()
        logger.debug(TAG_LIFECYCLE, "onResume")
        // Catch installs/uninstalls that happened while we were away.
        vm.refresh()
        // Coming back via Back or Recents must land on the home screen exactly like
        // pressing Home does; only onNewIntent was handled before, so a Back return
        // resumed on the drawer with a stale query.
        vm.onReturnToHome()
    }

    // Pressing Home while the launcher is foreground re-delivers the intent here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        logger.debug(TAG_LIFECYCLE, "onNewIntent")
        setIntent(intent)
        vm.onReturnToHome()
    }

    private companion object {
        const val TAG_LIFECYCLE = "lifecycle"
    }
}

@Composable
private fun LauncherRoot(vm: LauncherViewModel, startInSafeMode: Boolean) {
    var showSettings by rememberSaveable { mutableStateOf(false) }

    /**
     * Whether the app drawer is showing.
     *
     * Navigation is explicit state rather than a `VerticalPager`: the swipe was the
     * only way to open the drawer, it was undiscoverable without sight, and it nested
     * a vertically scrolling `LazyColumn` inside a vertical scroller — the one layout
     * in the app that can throw from the measure pass. The drawer is now reached by a
     * real control and left by Back, the drawer's own control, or Home.
     */
    var drawerOpen by rememberSaveable { mutableStateOf(false) }

    /**
     * Degraded mode: the home screen only, with no drawer, no keyboard and no
     * auto-launch.
     *
     * It is entered when the previous process died hostilely within the platform's
     * bad-process window (see `SafeMode`). The point is not to punish the user but to
     * make a second crash — the one that makes the platform refuse to restart the home
     * app — impossible for one launch: the drawer, with its lazily composed lists, is
     * by far the largest surface that can crash, and it is simply not built.
     *
     * Seeded from the process-exit report but overridable for the session, so the user
     * is never trapped in it. No flag is persisted: a run that does not crash ends with
     * an ordinary exit, so the next launch is full-featured on its own.
     */
    var safeMode by rememberSaveable { mutableStateOf(startInSafeMode) }

    val context = LocalContext.current

    // Tell the user when an outgoing action could not be performed. A launcher has
    // no snackbar surface, so a toast is the least intrusive option; the decision of
    // *what* failed is in the ViewModel (STAB-5).
    LaunchedEffect(vm) {
        vm.actionFailure.collect { failure ->
            if (failure != null) {
                val message = failure.subject
                    ?.let { context.getString(failure.messageResId(), it) }
                    ?: context.getString(failure.messageResId())
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                vm.dismissActionFailure()
            }
        }
    }

    // Home button -> back to page 0 and close settings.
    LaunchedEffect(Unit) {
        vm.goHome.collect {
            showSettings = false
            drawerOpen = false
        }
    }

    // Back is intercepted *only* while there is something to dismiss.
    //
    // An always-enabled handler is a trap in a launcher: it pre-empts the IME's own
    // handling of Back (the only way to dismiss the keyboard the search field opens)
    // and the system's back-to-home animation, so Back can end up doing nothing at all
    // and the screen looks frozen. When there is nothing to close the callback is
    // disabled and the platform owns Back.
    val backAction = BackNavigation.decide(settingsOpen = showSettings, drawerOpen = drawerOpen)
    BackHandler(enabled = backAction != BackAction.Stay) {
        when (backAction) {
            BackAction.CloseSettings -> showSettings = false
            BackAction.CloseDrawer -> drawerOpen = false
            BackAction.Stay -> Unit
        }
    }

    when {
        showSettings -> SettingsScreen(vm = vm, onBack = { showSettings = false })

        // Home only: no drawer, so no lazily composed lists, no nested scroll, no
        // search field and therefore no IME and no auto-launch. Settings stays
        // reachable, because the user may need to hand the home role to another
        // launcher.
        safeMode -> HomeScreen(
            vm = vm,
            onOpenSettings = { showSettings = true },
            onOpenDrawer = null,
            banner = {
                Text(
                    text = stringResource(R.string.safe_mode_banner),
                    style = AppTextStyles.Hint,
                    color = TextSecondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Dimens.RowCorner))
                        .clickable { safeMode = false }
                        .padding(vertical = Dimens.SpaceSm),
                    textAlign = TextAlign.Center,
                )
            },
        )

        drawerOpen -> DrawerScreen(vm = vm, onBack = { drawerOpen = false })

        else -> HomeScreen(
            vm = vm,
            onOpenSettings = { showSettings = true },
            onOpenDrawer = { drawerOpen = true },
        )
    }
}
