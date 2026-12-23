package com.dugoutrelief.wear

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.MaterialTheme
import com.dugoutrelief.core.AtBat
import com.dugoutrelief.core.Sentence
import com.dugoutrelief.core.Shown

/** Our half: who's up, on deck and in the hole. The left half goes back, the right half on. */
@Composable
fun BoxScope.AtBatScreen(
    shown: Shown,
    atBat: AtBat,
    actions: MoundActions,
    unit: Dp,
) {
    val colors = MaterialTheme.colorScheme
    // The halves are told by [taps], as the corners are: this is for the eye, and for TalkBack.
    for ((word, by) in listOf("Previous" to -1, "Next" to 1)) {
        CurvedWord(word, if (by < 0) 197f else 343f, colors.muted)
        Box(
            Modifier
                .align(
                    if (by <
                        0
                    ) {
                        Alignment.TopStart
                    } else {
                        Alignment.TopEnd
                    },
                ).fillMaxWidth(0.5f)
                .fillMaxHeight(0.69f)
                .clearAndSetSemantics {
                    role = Role.Button
                    contentDescription = word
                    onClick {
                        actions.step(by)
                        true
                    }
                },
        )
    }
    val top = Modifier.align(Alignment.TopCenter)
    Line(listOf(atBat.name), unit * 76, 14.sp, colors.ink, top.offset(y = unit * 11), FontWeight.Bold)
    // A batter's number in Relief Green: not a count. Their spot, in gray, when they have none.
    BigNumber(
        atBat.number,
        unit * 64,
        if (atBat.uniform) colors.go else colors.muted,
        top.offset(y = unit * 19).opensMenu(actions.openMenu),
    )
    Column(
        top.offset(y = unit * 83).height(unit * 48),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val notice = shown.notice
        if (notice != null) {
            Line(listOf(notice), unit * 120, 15.sp, colors.go, Modifier.clearAndSetSemantics {}, FontWeight.Bold)
        } else {
            Line(atBat.next.map(Sentence::first), unit * 116, 15.sp, colors.ink, weight = FontWeight.Bold)
            if (!shown.noSignal) Line(atBat.next.map(Sentence::second), unit * 130, 13.sp, colors.ink, weight = FontWeight.Bold)
        }
        if (shown.noSignal) Line(listOf(shown.status), unit * 130, 12.sp, colors.warn)
    }
    BottomButton("Take the field", unit, actions.takeField)
}
