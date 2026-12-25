package com.dugoutrelief.wear

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.CurvedDirection
import androidx.wear.compose.foundation.CurvedLayout
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SwipeToDismissBox
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.curvedText
import com.dugoutrelief.core.Pitch
import com.dugoutrelief.core.Prompt
import com.dugoutrelief.core.Sentence
import com.dugoutrelief.core.Shown
import com.dugoutrelief.core.Tone
import kotlinx.coroutines.currentCoroutineContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import com.dugoutrelief.core.Row as MenuRow

/** What the coach can do on the Mound. */
class MoundActions(
    val corner: (Pitch) -> Unit = {},
    val undo: () -> Unit = {},
    val accept: () -> Unit = {},
    val dismiss: () -> Unit = {},
    val takeField: () -> Unit = {},
    val step: (Int) -> Unit = {},
    val openMenu: () -> Unit = {},
    val choose: (MenuRow) -> Unit = {},
)

/** The prompts that cover the lower half. Out? turns a corner instead. */
private val Shown.cover get() = prompt?.takeIf { it != Prompt.OUT }

/** Swiping right closes the menu, or answers a prompt "not yet". Without either it closes the app: that's Wear OS's own. */
@Composable
fun MoundScreen(
    shown: Shown,
    actions: MoundActions,
) {
    val menu = shown.menu
    if (menu == null && shown.cover == null) return Mound(shown, actions)
    // Some watches have a Back button: it does what the swipe does, and doesn't close the app.
    BackHandler(onBack = actions.dismiss)
    // Each starts afresh: a box that was swiped away stays away.
    key(menu?.title ?: shown.cover) {
        SwipeToDismissBox(onDismissed = actions.dismiss) { behind ->
            when {
                behind -> Mound(shown.copy(prompt = null), actions)
                menu != null -> MenuScreen(menu, actions.choose)
                else -> Mound(shown, actions)
            }
        }
    }
}

@Composable
private fun Mound(
    shown: Shown,
    actions: MoundActions,
) {
    val colors = MaterialTheme.colorScheme
    val counting = !shown.batting && shown.cover == null
    BoxWithConstraints(
        Modifier.fillMaxSize().background(colors.background).then(
            if (shown.cover != null) {
                Modifier
            } else {
                Modifier.swipeUp(actions.openMenu).crown(actions.openMenu).taps { target ->
                    when {
                        // At bat the button is over this one.
                        target == Target.UNDO -> if (counting) actions.undo()
                        counting -> actions.corner(target.pitch!!)
                        shown.atBat != null -> actions.step(if (target == Target.BALL || target == Target.FOUL) -1 else 1)
                    }
                }
            },
        ),
    ) {
        // The small round watch is 192 dp across. The number and the gaps grow with the screen.
        val unit = maxWidth / 192
        val atBat = shown.atBat
        if (atBat != null && shown.cover == null) {
            AtBatScreen(shown, atBat, actions, unit)
        } else {
            if (!shown.batting) Ring(shown)
            if (counting) Corners(shown, actions.corner)
            Scoreboard(shown, unit, if (shown.cover == null) actions.openMenu else null)
            Below(shown, actions, unit)
        }
        Announcer(shown, unit)
        if (shown.cover == null) MenuHandle(if (counting && !shown.atLimit) colors.muted else colors.background)
    }
}

// ── The ring ────────────────────────────────────────────────────────────────

const val ARC_START = 120f // degrees clockwise from 3 o'clock: 7 on the clock face
const val ARC_SWEEP = 300f
private val RING_INSET = 2.dp
private val RING = 6.dp

@Composable
private fun Ring(shown: Shown) {
    val colors = MaterialTheme.colorScheme
    val tone = shown.tone.color()
    val fill by animateFloatAsState(shown.fill, tween(300), label = "ring")
    Canvas(Modifier.fillMaxSize()) {
        // At the limit it closes, and thickens: seen without reading.
        val wide = (if (shown.atLimit) RING * 1.35f else RING).toPx()
        if (shown.atLimit) return@Canvas arc(tone, 0f, 360f, wide)
        arc(colors.track, ARC_START, ARC_SWEEP, wide)
        if (fill > 0f) arc(tone, ARC_START, ARC_SWEEP * fill, wide)
        val outer = size.minDimension / 2 - RING_INSET.toPx() + 1.dp.toPx()
        val inner = outer - wide - 3.dp.toPx()
        for (at in shown.notches) {
            val a = (ARC_START + ARC_SWEEP * at) * PI.toFloat() / 180
            val way = Offset(cos(a), sin(a))
            drawLine(colors.background, center + way * inner, center + way * outer, 5.dp.toPx())
            drawLine(colors.ink, center + way * inner, center + way * outer, 2.dp.toPx())
        }
    }
}

fun DrawScope.arc(
    color: Color,
    start: Float,
    sweep: Float,
    wide: Float,
    fromEdge: Dp = RING_INSET,
) {
    val inset = fromEdge.toPx() + wide / 2
    drawArc(
        color,
        start,
        sweep,
        useCenter = false,
        topLeft = Offset(inset, inset),
        size = Size(size.width - inset * 2, size.height - inset * 2),
        style = Stroke(wide, cap = StrokeCap.Butt),
    )
}

@Composable
private fun Tone.color() =
    when (this) {
        Tone.GO -> MaterialTheme.colorScheme.go
        Tone.WARN -> MaterialTheme.colorScheme.warn
        Tone.LIMIT -> MaterialTheme.colorScheme.limit
    }

// ── The corners ─────────────────────────────────────────────────────────────

/** [angle]: where its word sits on the ring, in degrees clockwise from 3 o'clock. */
private enum class Corner(
    val pitch: Pitch,
    val word: String,
    val at: Alignment,
    val angle: Float,
) {
    BALL(Pitch.BALL, "Ball", Alignment.TopStart, 212f),
    STRIKE(Pitch.STRIKE, "Strike", Alignment.TopEnd, 328f),
    FOUL(Pitch.FOUL, "Foul", Alignment.BottomStart, 161f),
    IN_PLAY(Pitch.IN_PLAY, "In play", Alignment.BottomEnd, 19f),
}

/** Along the ring at [angle], in degrees clockwise from 3 o'clock. */
@Composable
fun CurvedWord(
    word: String,
    angle: Float,
    color: Color,
) {
    val below = angle < 180
    val style = CurvedTextStyle(type.label)
    CurvedLayout(
        Modifier.fillMaxSize().padding(RING_INSET + RING + 4.dp).clearAndSetSemantics {},
        anchor = angle,
        // Read left to right along the bottom too.
        angularDirection = if (below) CurvedDirection.Angular.CounterClockwise else CurvedDirection.Angular.Clockwise,
    ) {
        curvedText(word, color = color, style = style)
    }
}

/** The whole quarter is the target, told by [taps] above. This draws the words, and tells TalkBack. */
@Composable
private fun BoxScope.Corners(
    shown: Shown,
    onCorner: (Pitch) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val out = shown.prompt == Prompt.OUT
    val lit = Corner.entries.find { it.pitch == shown.lit }
    Canvas(Modifier.fillMaxSize()) {
        fun wedge(
            corner: Corner,
            color: Color,
        ) {
            val inset = (RING_INSET + RING + 2.dp).toPx()
            val start = listOf(180f, 270f, 90f, 0f)[corner.ordinal]
            drawArc(color, start, 90f, true, Offset(inset, inset), Size(size.width - inset * 2, size.height - inset * 2))
        }
        if (out) wedge(Corner.IN_PLAY, colors.go.copy(alpha = 0.3f))
        if (lit != null) wedge(lit, colors.go.copy(alpha = 0.45f))
    }
    for (corner in Corner.entries) {
        val isOut = out && corner == Corner.IN_PLAY
        val word = if (isOut) "Out" else corner.word
        val color = if (corner == lit || isOut) colors.ink else colors.muted
        CurvedWord(word, corner.angle, color)
        Box(
            Modifier.align(corner.at).fillMaxSize(0.5f).clearAndSetSemantics {
                role = Role.Button
                contentDescription = word
                onClick {
                    onCorner(corner.pitch)
                    true
                }
            },
        )
    }
}

// ── The middle ──────────────────────────────────────────────────────────────

@Composable
private fun BoxScope.Scoreboard(
    shown: Shown,
    unit: Dp,
    openMenu: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    Line(listOf(shown.name), unit * 76, type.label, colors.ink, Modifier.align(Alignment.TopCenter).offset(y = unit * 11))
    Row(
        Modifier.align(Alignment.TopCenter).offset(y = unit * 27).clearAndSetSemantics {
            contentDescription = "${shown.ballsStrikes.replace("-", " and ")}, ${shown.outs} out"
        },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(shown.ballsStrikes, color = colors.ink, style = type.label)
        repeat(3) { i ->
            Canvas(Modifier.size(8.dp)) {
                if (i < shown.outs) {
                    drawCircle(colors.ink)
                } else {
                    drawCircle(colors.ink, radius = size.minDimension / 2 - 0.75.dp.toPx(), style = Stroke(1.5.dp.toPx()))
                }
            }
        }
    }
    val color =
        if (shown.atLimit) {
            colors.limit
        } else if (shown.batting) {
            colors.muted
        } else {
            colors.ink
        }
    BigNumber(shown.number, unit * 80, color, Modifier.align(Alignment.TopCenter).offset(y = unit * 33).opensMenu(openMenu))
}

/** For TalkBack, which has no swipe up or crown to spare. A finger still counts here. */
fun Modifier.opensMenu(openMenu: (() -> Unit)?) =
    if (openMenu == null) {
        this
    } else {
        semantics {
            role = Role.Button
            onClick("Menu") {
                openMenu()
                true
            }
        }
    }

/**
 * Has TalkBack say each notice and prompt as it comes. They come and go in
 * different places, and it only listens to a node that stays: this one. The
 * words on the glass are hidden from it, so nothing is said twice.
 */
@Composable
private fun BoxScope.Announcer(
    shown: Shown,
    unit: Dp,
) = Box(
    Modifier.align(Alignment.TopCenter).offset(y = unit * 112).size(unit * 110, unit * 21).semantics {
        liveRegion = LiveRegionMode.Polite
        text = AnnotatedString(shown.notice ?: shown.prompt?.title ?: "")
    },
)

/** Sized by the screen, not the text setting: it's already as big as it can be. */
@Composable
fun BigNumber(
    number: String,
    size: Dp,
    color: Color,
    modifier: Modifier = Modifier,
    outline: Stroke? = null,
) {
    val sp = with(LocalDensity.current) { size.toSp() }
    Text(
        number,
        modifier,
        color,
        style =
            TextStyle(
                fontFamily = BigShoulders,
                fontWeight = FontWeight.ExtraBold,
                fontSize = sp,
                lineHeight = sp,
                drawStyle = outline,
            ),
    )
}

/** Below the number: what comes next, a notice, a prompt, or the way back to the field. */
@Composable
private fun BoxScope.Below(
    shown: Shown,
    actions: MoundActions,
    unit: Dp,
) {
    val colors = MaterialTheme.colorScheme
    val cover = shown.cover
    if (cover != null) return Ask(listOf(cover.title), true, cover.button, unit, actions.accept)
    if (shown.batting) {
        val batting = shown.game.ifEmpty { listOf("We're batting") }
        val notice = listOfNotNull(shown.notice, shown.noticeShort)
        return Ask(
            notice.ifEmpty { batting },
            shown.notice != null,
            "Take the field",
            unit,
            actions.takeField,
            shown.noticeLeast ?: shown.timeShort,
        )
    }

    // Two lines of what's next leave no room for the link's: trouble goes above
    // them, and "Up to date" goes without saying.
    val two =
        shown.prompt == Prompt.OUT ||
            (
                shown.notice == null &&
                    shown.sentences
                        .first()
                        .second
                        .isNotEmpty()
            )
    val late = shown.noSignal && shown.late
    val under = if (two && !late && (shown.noSignal || shown.under == listOf(""))) listOf(shown.status) else shown.under
    Column(
        Modifier.align(Alignment.TopCenter).offset(y = unit * 109).height(unit * 55),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Line(under, unit * 112, type.status, if (late || (two && shown.noSignal)) colors.warn else colors.muted)
        when {
            shown.notice != null ->
                Line(
                    listOfNotNull(shown.notice, shown.noticeShort),
                    unit * 110,
                    type.sentence,
                    colors.go,
                    Modifier.clearAndSetSemantics {},
                    shown.noticeLeast,
                )
            shown.prompt == Prompt.OUT -> OutCountdown(unit, shown.outMs)
            else -> Next(shown, unit)
        }
        if (!two) {
            Line(
                listOf("${shown.inning} · ${shown.status}", if (shown.status == "Up to date") shown.inning else shown.status),
                unit * 112,
                type.status,
                if (shown.noSignal) colors.warn else colors.muted,
            )
        }
    }
    Text(
        "Undo",
        Modifier
            .align(Alignment.BottomCenter)
            .size(UNDO_WIDTH, UNDO_HEIGHT)
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = "Undo"
                onClick {
                    actions.undo()
                    true
                }
            }.padding(top = 29.dp),
        color = colors.ink,
        style = type.status,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun Next(
    shown: Shown,
    unit: Dp,
) {
    val color = if (shown.tone == Tone.GO) MaterialTheme.colorScheme.ink else shown.tone.color()
    Line(shown.sentences.map(Sentence::first), unit * 101, type.sentence, color)
    if (shown.sentences
            .first()
            .second
            .isNotEmpty()
    ) {
        Line(shown.sentences.map(Sentence::second), unit * 116, type.second, color)
    }
}

/** Out? and the time left to say so. An empty bar is "not out". */
@Composable
private fun OutCountdown(
    unit: Dp,
    ms: Long,
) {
    val colors = MaterialTheme.colorScheme
    Line(listOf("Out?"), unit * 101, type.sentence, colors.ink, Modifier.clearAndSetSemantics {})
    var left by remember { mutableFloatStateOf(1f) }
    val shownLeft by animateFloatAsState(left, tween(ms.toInt(), easing = LinearEasing), label = "out")
    LaunchedEffect(Unit) {
        // With the watch's animations off it would jump to empty, which says "not out": leave it full.
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor != 0f) left = 0f
    }
    Canvas(Modifier.padding(vertical = 4.dp).size(unit * 60, 4.dp)) {
        drawRect(colors.track)
        drawRect(colors.go, size = Size(size.width * shownLeft, size.height))
    }
}

/** A question or a state, and one button that fills the bottom of the glass. */
@Composable
private fun BoxScope.Ask(
    title: List<String>,
    announced: Boolean,
    button: String,
    unit: Dp,
    onClick: () -> Unit,
    least: String? = null,
) {
    // Midway between the number and the button.
    Box(Modifier.align(Alignment.TopCenter).offset(y = unit * 112).height(unit * 21), contentAlignment = Alignment.Center) {
        val said = if (announced) Modifier.clearAndSetSemantics {} else Modifier
        Line(title, unit * 130, type.sentence, MaterialTheme.colorScheme.ink, said.wrapContentHeight(unbounded = true), least)
    }
    BottomButton(button, unit, onClick)
}

/**
 * Not Material's EdgeButton: that one is narrower, and on a small watch "Take
 * the field" would have to shrink from 17sp to about 11. This fills the glass
 * from side to side.
 */
@Composable
fun BottomButton(
    words: String,
    unit: Dp,
    onClick: () -> Unit,
) {
    Box(Modifier.fillMaxSize().clip(CircleShape)) {
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(unit * 59)
                .background(MaterialTheme.colorScheme.go)
                .clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.TopCenter,
        ) {
            Line(listOf(words), unit * 120, type.button, MaterialTheme.colorScheme.onPrimary, Modifier.padding(top = unit * 16))
        }
    }
}

/** Says there's more below: swipe up. Only for the eye. */
@Composable
private fun BoxScope.MenuHandle(color: Color) =
    Canvas(Modifier.align(Alignment.BottomCenter).size(UNDO_WIDTH, HANDLE_HEIGHT)) {
        val tip = Offset(center.x, size.height - 8.dp.toPx())
        for (side in listOf(-1, 1)) {
            drawLine(color, tip, tip + Offset(side * 6.dp.toPx(), 3.5.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
        }
    }

/** One line: the first of [wordings] that fits. */
@Composable
fun Line(
    wordings: List<String>,
    width: Dp,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    /** For the largest text: said only when no wording fits at any size. */
    least: String? = null,
) {
    if (wordings.last().isEmpty()) return
    val measurer = rememberTextMeasurer()
    val room = with(LocalDensity.current) { width.toPx() }

    fun fits(
        words: String,
        style: TextStyle,
    ) = measurer.measure(words, style, maxLines = 1).size.width <= room
    // Every wording at full size, then smaller; at worst, the last one cut short.
    val sizes =
        listOf(1f, 0.87f, 0.72f).map {
            val size = max(style.fontSize.value * it, SMALLEST)
            style.copy(color = color, fontSize = size.sp, lineHeight = (size * 1.15f).sp)
        }
    val (words, fitted) =
        sizes.firstNotNullOfOrNull { s -> wordings.firstOrNull { fits(it, s) }?.let { it to s } }
            ?: ((least ?: wordings.last()) to (sizes.firstOrNull { fits(least ?: wordings.last(), it) } ?: sizes.last()))
    Text(words, modifier.widthIn(max = width), style = fitted, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Google's least for any words, in sp. */
private const val SMALLEST = 10f
