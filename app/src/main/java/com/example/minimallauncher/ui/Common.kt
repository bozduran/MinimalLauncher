package com.example.minimallauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.example.minimallauncher.R
import com.example.minimallauncher.ui.theme.Accent
import com.example.minimallauncher.ui.theme.AppTextStyles
import com.example.minimallauncher.ui.theme.Dimens
import com.example.minimallauncher.ui.theme.TextPrimary
import com.example.minimallauncher.ui.theme.TextSecondary
import com.example.minimallauncher.ui.theme.TextTertiary
import kotlinx.coroutines.flow.StateFlow

/**
 * Collects a [StateFlow] only while the composition's lifecycle is at least STARTED.
 *
 * A plain `collectAsState()` keeps collecting while the launcher is stopped — a HOME
 * activity is stopped often (another app is in front, the screen is off) — so every
 * state change still drove recomposition work for a UI nobody could see.
 */
@Composable
fun <T> StateFlow<T>.collectAsStateCompat(): State<T> = collectAsStateWithLifecycle()

/**
 * The drawer's search field.
 *
 * Nothing focuses it programmatically — the caller cannot pass a focus requester at
 * all — because requesting focus raises the keyboard, and raising it unasked on every
 * visit to the drawer is the behaviour this app deliberately does not have. Tapping
 * the field focuses it.
 */
@Composable
fun SearchField(
    query: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onSearch: () -> Unit = {},
) {
    val clearLabel = stringResource(R.string.cd_clear_search)

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            BasicTextField(
                value = query,
                onValueChange = onChange,
                singleLine = true,
                textStyle = AppTextStyles.DrawerItem.copy(color = TextPrimary),
                cursorBrush = SolidColor(Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.fillMaxWidth(),
            )
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.search_hint),
                    style = AppTextStyles.DrawerItem,
                    color = TextTertiary,
                )
            }
        }
        if (query.isNotEmpty()) {
            Text(
                text = stringResource(R.string.search_clear_symbol),
                style = AppTextStyles.SearchClear,
                color = TextSecondary,
                modifier = Modifier
                    // The glyph stays small; the touch target must not. A bare text
                    // node was roughly 26dp tall, well under the 48dp minimum.
                    .sizeIn(minWidth = Dimens.MinTouchTarget, minHeight = Dimens.MinTouchTarget)
                    .clickable { onChange("") }
                    .padding(start = Dimens.SpaceSm)
                    // "x" is not a word: without this TalkBack announces the letter
                    // rather than what the control does.
                    .semantics {
                        contentDescription = clearLabel
                        role = Role.Button
                    },
            )
        }
    }
}