package com.dugoutrelief.wear

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.dugoutrelief.core.Menu
import com.dugoutrelief.core.Row

/** What the corners don't do, and who can come in to pitch. Scrolls with a finger or the crown. */
@Composable
fun MenuScreen(
    menu: Menu,
    onChoose: (Row) -> Unit,
) {
    // The title is item 0: from the top, unless the menu opens further down.
    val state = rememberTransformingLazyColumnState(initialAnchorItemIndex = if (menu.at == 0) 0 else menu.at + 1)
    val spec = rememberTransformationSpec()
    ScreenScaffold(state, timeText = { TimeText() }) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item {
                ListHeader(
                    Modifier
                        .fillMaxWidth()
                        .minimumVerticalContentPadding(
                            ListHeaderDefaults.minimumTopListContentPadding,
                            ListHeaderDefaults.minimumBottomListContentPadding,
                        ).transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) {
                    Text(menu.title)
                }
            }
            items(menu.rows) { row ->
                Button(
                    onClick = { onChoose(row) },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)
                            .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                ) {
                    Text(row.label, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
