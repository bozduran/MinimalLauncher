package com.example.minimallauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.minimallauncher.R
import com.example.minimallauncher.ui.theme.AppTextStyles
import com.example.minimallauncher.ui.theme.Bg
import com.example.minimallauncher.ui.theme.Dimens
import com.example.minimallauncher.ui.theme.TextPrimary
import com.example.minimallauncher.ui.theme.TextSecondary
import com.example.minimallauncher.ui.theme.TextTertiary
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.util.Locale

@Composable
private fun rememberCurrentTime(): State<LocalDateTime> {
    // Bound to RESUMED: a HOME activity spends most of its life stopped, and an
    // always-running minute ticker kept a coroutine and a recomposition alive for a
    // clock nobody was looking at.
    val lifecycleOwner = LocalLifecycleOwner.current
    val time = remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                time.value = LocalDateTime.now()
                // tick on the minute boundary (we only render HH:mm)
                val delayMs = 60_000L - (System.currentTimeMillis() % 60_000L)
                delay(delayMs)
            }
        }
    }
    return time
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    vm: LauncherViewModel,
    onOpenSettings: () -> Unit,
    /**
     * How to reach the drawer, or `null` to disable it.
     *
     * `null` is the degraded "safe mode" case: the drawer is not composed at all, so
     * every route to it — the overflow row and the "↑ apps" footer — has to disappear
     * rather than offer a control that does nothing.
     */
    onOpenDrawer: (() -> Unit)?,
    /**
     * Drawn over the top of the screen, above the centred clock.
     *
     * A slot rather than a parameter so the caller supplies the content and its own
     * semantics; the safe-mode banner is the only user today.
     */
    banner: (@Composable () -> Unit)? = null,
) {
    // One snapshot for the whole screen (ARCH-2): favorites, clock mode and the
    // load state can never disagree with each other.
    val state by vm.uiState.collectAsStateCompat()
    val favorites = state.favorites
    val use24h = state.use24h
    val isLoadingApps = state.isLoadingApps
    val appListError = state.appListError
    val now by rememberCurrentTime()

    // Long-press is the only way to Settings, which is undiscoverable for a screen
    // reader. A custom accessibility action gives TalkBack a real entry point.
    val openSettingsLabel = stringResource(R.string.cd_open_settings)
    val openDrawerLabel = stringResource(R.string.cd_open_drawer)

    // Compiled once per locale rather than reallocated on each (per-minute) recomposition.
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val clock = remember(locale) { ClockFormatter(locale) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg),
    ) {
        // The column cannot scroll — the only vertical gesture belongs to the pager
        // that opens the drawer — so the row count is derived from the real height
        // instead of being allowed to overflow off both edges of the screen.
        //
        // With no drawer (the degraded mode) there is no overflow row to reserve, so
        // the space goes to another favorite the user can actually open.
        val reserveOverflowRow = onOpenDrawer != null
        val visibleFavorites = remember(favorites, maxHeight, reserveOverflowRow) {
            HomeFavoritesLayout.visible(favorites, maxHeight, reserveOverflowRow)
        }
        val overflow = HomeFavoritesLayout.overflowCount(favorites, maxHeight, reserveOverflowRow)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .pointerInput(Unit) {
                    detectTapGestures(onLongPress = { onOpenSettings() })
                }
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(openSettingsLabel) {
                            onOpenSettings()
                            true
                        },
                    )
                }
                .padding(horizontal = Dimens.ScreenPadding),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = clock.time(now, use24h),
                style = AppTextStyles.Clock,
                color = TextPrimary,
                modifier = Modifier.clickable { vm.openClock() },
            )
            Spacer(Modifier.height(Dimens.SpaceXs))
            Text(
                text = clock.date(now),
                style = AppTextStyles.Date,
                color = TextSecondary,
                modifier = Modifier.clickable { vm.openCalendar() },
            )

            Spacer(Modifier.height(54.dp))

            // Only tell the user they have no favorites once we actually know: the
            // onboarding copy must not appear while the first load is still running.
            if (favorites.isEmpty()) {
                when {
                    isLoadingApps -> Unit
                    // The load can fail or time out (an enumeration that never
                    // answers), and the launcher is the only way into the phone for
                    // some users: the error must be recoverable from here, not only
                    // from a long-press nobody knows about.
                    appListError != null -> HomeHint(
                        text = stringResource(R.string.home_load_failed),
                        onRetry = vm::retryLoad,
                    )
                    else -> HomeHint(stringResource(R.string.home_no_favorites))
                }
            } else {
                visibleFavorites.forEach { app ->
                    Text(
                        text = app.label,
                        style = AppTextStyles.Favorite,
                        color = TextPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Dimens.RowCorner))
                            // combinedClickable, not clickable: a long press on a row
                            // is now deterministically "open settings" instead of
                            // racing the parent's gesture detector, which could
                            // deliver both outcomes.
                            .combinedClickable(
                                onClick = { vm.launchApp(app) },
                                onLongClick = { onOpenSettings() },
                            )
                            .padding(vertical = Dimens.RowVertical),
                    )
                }

                // Everything that did not fit stays reachable: the drawer lists every
                // app, so this row is a route to the rest rather than a dead end.
                if (overflow > 0 && onOpenDrawer != null) {
                    Text(
                        text = pluralStringResource(R.plurals.home_more_favorites, overflow, overflow),
                        style = AppTextStyles.ListRow,
                        color = TextSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Dimens.RowCorner))
                            .clickable { onOpenDrawer() }
                            .padding(vertical = Dimens.RowVertical),
                    )
                }
            }

            // The way into the drawer. It used to be a label advertising an upward
            // swipe; the swipe is gone, so this is a real control instead — which is
            // also the first time the drawer has been reachable without a gesture.
            if (onOpenDrawer != null) {
                Spacer(Modifier.height(Dimens.SpaceLg))
                Text(
                    text = stringResource(R.string.apps_label),
                    style = AppTextStyles.ListRow,
                    color = TextSecondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Dimens.RowCorner))
                        .sizeIn(minHeight = Dimens.MinTouchTarget)
                        .clickable(onClick = onOpenDrawer)
                        .semantics {
                            contentDescription = openDrawerLabel
                            role = Role.Button
                        }
                        .padding(vertical = Dimens.RowVertical),
                )
            }
        }

        if (banner != null) {
            // Overlaid at the top rather than added to the column: the column is
            // centred and its favourite capacity is computed from the full height, so
            // inserting a row above it would shift everything and clip the last row.
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .systemBarsPadding()
                    .padding(horizontal = Dimens.ScreenPadding),
            ) {
                banner()
            }
        }
    }
}

/**
 * Onboarding or failure copy on the home screen.
 *
 * When [onRetry] is supplied the hint becomes the retry control: the app list is the
 * launcher's only content, so there has to be a way back from a failed or timed-out
 * load that does not depend on discovering the long-press.
 */
@Composable
private fun HomeHint(text: String, onRetry: (() -> Unit)? = null) {
    Text(
        text = if (onRetry == null) {
            text
        } else {
            text + "\n" + stringResource(R.string.home_tap_to_retry)
        },
        style = AppTextStyles.Hint,
        color = TextTertiary,
        modifier = if (onRetry == null) {
            Modifier
        } else {
            Modifier
                .clip(RoundedCornerShape(Dimens.RowCorner))
                .clickable { onRetry() }
                .padding(vertical = Dimens.SpaceSm)
        },
    )
}
