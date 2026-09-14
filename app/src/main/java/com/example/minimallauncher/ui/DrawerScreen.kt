package com.example.minimallauncher.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.minimallauncher.R
import com.example.minimallauncher.data.AppInfo
import com.example.minimallauncher.data.ProfileKind
import com.example.minimallauncher.ui.theme.Accent
import com.example.minimallauncher.ui.theme.AppTextStyles
import com.example.minimallauncher.ui.theme.Bg
import com.example.minimallauncher.ui.theme.Dimens
import com.example.minimallauncher.ui.theme.BorderCol
import com.example.minimallauncher.ui.theme.SurfaceCol
import com.example.minimallauncher.ui.theme.TextPrimary
import com.example.minimallauncher.ui.theme.TextSecondary
import com.example.minimallauncher.ui.theme.TextTertiary

/**
 * The app drawer.
 *
 * Composed only while it is showing, so it carries no "is this page the active one"
 * flag: leaving the screen is what disposes it, which also disposes the app-menu
 * `Dialog` and its state.
 *
 * The search field is deliberately **not** focused automatically. Requesting focus
 * raises the keyboard, and doing that on every visit put a focus request, an
 * animating IME inset, `imePadding` and a resizing list into one interaction for a
 * field the user may not want. Tapping the field focuses it and opens the keyboard,
 * which is what every other Android list does.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DrawerScreen(vm: LauncherViewModel, onBack: () -> Unit) {
    val state by vm.uiState.collectAsStateCompat()
    val apps = state.drawerApps
    val query = state.query
    val favorites = state.favoritePackages
    var menuApp by remember { mutableStateOf<AppInfo?>(null) }

    val appOptionsLabel = stringResource(R.string.cd_app_options)
    val favoritedLabel = stringResource(R.string.state_favorited)
    val notFavoritedLabel = stringResource(R.string.state_not_favorited)
    val closeLabel = stringResource(R.string.cd_close_drawer)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .systemBarsPadding()
            .imePadding(),
    ) {
        // The drawer's own way out, matching the settings screen's control. Back and
        // the Home button do the same thing; this is the discoverable one.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Dimens.TitlePadding, vertical = Dimens.TitleVertical),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.back_symbol),
                style = AppTextStyles.BackSymbol,
                color = TextPrimary,
                modifier = Modifier
                    .sizeIn(minWidth = Dimens.MinTouchTarget, minHeight = Dimens.MinTouchTarget)
                    .clickable { onBack() }
                    .semantics {
                        contentDescription = closeLabel
                        role = Role.Button
                    },
            )
            Spacer(Modifier.width(18.dp))
            Text(
                text = stringResource(R.string.apps_label),
                style = AppTextStyles.ScreenTitle,
                color = TextPrimary,
            )
        }

        SearchField(
            query = query,
            onChange = vm::setQuery,
            modifier = Modifier.padding(horizontal = Dimens.RowPadding, vertical = Dimens.MenuRowVertical),
            onSearch = { vm.submitSearch() },
        )
        HorizontalDivider(color = BorderCol, thickness = 1.dp)

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 6.dp),
        ) {
            // listKey, not packageName: a package present in two profiles is two
            // rows, and a repeated key throws from the layout pass.
            items(apps, key = { it.listKey }) { app ->
                Column {
                    Text(
                        text = app.label,
                        style = AppTextStyles.DrawerItem,
                        color = TextPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = { vm.launchApp(app) },
                                onLongClick = { menuApp = app },
                            )
                            .padding(
                                horizontal = Dimens.ScreenPadding,
                                vertical = Dimens.DrawerRowVertical,
                            )
                            // The app menu is long-press only; a custom action gives
                            // TalkBack a way in, and the state is announced because
                            // the favourite flag is otherwise invisible.
                            .semantics {
                                stateDescription = if (app.packageName in favorites) {
                                    favoritedLabel
                                } else {
                                    notFavoritedLabel
                                }
                                customActions = listOf(
                                    CustomAccessibilityAction(appOptionsLabel) {
                                        menuApp = app
                                        true
                                    },
                                )
                            },
                    )
                    // Apps from another profile (work, secondary user) are marked so
                    // two entries with the same name stay distinguishable.
                    if (app.profileKind != ProfileKind.Current) {
                        Text(
                            text = stringResource(R.string.profile_other),
                            style = AppTextStyles.ThemeLabel,
                            color = TextTertiary,
                            modifier = Modifier.padding(
                                start = Dimens.ScreenPadding,
                                bottom = Dimens.SpaceSm,
                            ),
                        )
                    }
                }
            }
        }
    }

    menuApp?.let { app ->
        AppMenu(
            app = app,
            isFavorite = app.packageName in favorites,
            onToggleFavorite = { vm.toggleFavorite(app.packageName); menuApp = null },
            onHide = { vm.toggleHidden(app.packageName); menuApp = null },
            onInfo = { vm.openAppInfo(app.packageName); menuApp = null },
            onUninstall = { vm.uninstall(app.packageName); menuApp = null },
            onDismiss = { menuApp = null },
        )
    }
}

@Composable
private fun AppMenu(
    app: AppInfo,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onHide: () -> Unit,
    onInfo: () -> Unit,
    onUninstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(min = 250.dp)
                .clip(RoundedCornerShape(Dimens.PanelCorner))
                .background(SurfaceCol)
                .border(1.dp, BorderCol, RoundedCornerShape(Dimens.PanelCorner))
                .padding(vertical = 8.dp),
        ) {
            Text(
                text = app.label,
                style = AppTextStyles.MenuHeader,
                color = TextSecondary,
                modifier = Modifier.padding(
                    horizontal = Dimens.MenuPadding,
                    vertical = Dimens.MenuHeaderVertical,
                ),
            )
            HorizontalDivider(color = BorderCol, thickness = 1.dp)
            MenuRow(
                if (isFavorite) stringResource(R.string.menu_remove_favorite)
                else stringResource(R.string.menu_add_favorite),
                onToggleFavorite,
            )
            MenuRow(stringResource(R.string.menu_hide_app), onHide)
            MenuRow(stringResource(R.string.menu_app_info), onInfo)
            MenuRow(stringResource(R.string.menu_uninstall), onUninstall, color = Accent)
        }
    }
}

@Composable
private fun MenuRow(text: String, onClick: () -> Unit, color: androidx.compose.ui.graphics.Color = TextPrimary) {
    Text(
        text = text,
        style = AppTextStyles.MenuRow,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = Dimens.MenuPadding, vertical = Dimens.MenuRowVertical),
    )
}