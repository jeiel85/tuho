package com.jeiel85.tuho.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.tuho.R
import com.jeiel85.tuho.core.*
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    private lateinit var best: Best
    private val kept by lazy { getSharedPreferences("play", Context.MODE_PRIVATE) }
    /**
     * In a build that can be debugged, what happens in the yard is also written to the log (tag "tuho"), for tools/play.py: the yard is a picture,
     * and the script has to know where the pot stands and how the arrow was really thrown to say whether it should have gone in.
     */
    private val tell: ((String) -> Unit)? by lazy { if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) { words: String -> Log.d("tuho", words); Unit } else null }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        best = Best(kept.getString("best", "").orEmpty())
        enableEdgeToEdge(SystemBarStyle.light(0, 0), SystemBarStyle.light(0, 0))
        // (A debug build can be started on a round of its own, for tools/play.py: --ei seed N.)
        val seed = if (tell != null) intent.getIntExtra("seed", 0) else 0
        setContent {
            var on by remember { mutableStateOf(kept.getBoolean("sound", true)) }
            sound.on = on
            MaterialTheme(lightColorScheme(primary = JADE, onPrimary = CREAM, surface = PANEL, onSurface = INK)) {
                Yard(best, sound, on, setSound = { on = !on; kept.edit { putBoolean("sound", on) } }, save = { kept.edit { putString("best", best.log) } }, seed = seed, tell = tell)
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private const val RULES = "화살을 던져 항아리에 넣는 투호예요. 화면 아무 데나 누른 채 뒤로(왼쪽으로) 당겼다 놓으면 던져요. 당긴 반대쪽으로 날아가고, 길게 당길수록 세게 날아가요.\n\n" +
    "당기는 동안 화살이 날아갈 길의 앞부분이 점으로 보여요. 너무 짧게 당기면 던지지 않아요.\n\n" +
    "한 판은 화살 열 개예요. 넣으면 1점, 앞의 화살에 이어 또 넣으면 2점이에요.\n\n" +
    "넷째 화살부터는 던질 때마다 항아리가 옮겨지고, 다섯째부터는 바람이 불어요. 장대의 띠가 바람의 쪽과 세기를 보여 줘요."
/** How long after a flight the next arrow is in the hand, and how long after the last the end panel comes, in seconds. */
private const val REST = .65f
private const val END = 1.1f
private fun breeze(wind: Float) = if (wind == 0f) "바람 없음" else (if (wind > 0f) "뒷바람 " else "맞바람 ") + when { abs(wind) <= .5f -> "약함"; abs(wind) <= 1f -> "보통"; else -> "셈" }

/**
 * The whole yard: the arrows left, the score and the wind on top, and the yard itself, where a pull anywhere throws the arrow.
 * `seed` (if not 0) is the round to begin with. `open`, `at`, `air`, `pulled`, `fell`, `made`, `record` and `frozen` are for drawing it as a picture: a panel that is open ("rules" or none),
 * a round under way or over, an arrow in the air, a pull held, arrows lying on the ground, points just made, whether the round beat the best, and nothing moving by itself.
 * `tell`, if given, is told what happens as it happens (see MainActivity.tell): "yard hx hy u full" (the hand on the screen, the pixels a metre, the pixels of the hardest pull),
 * "arrow 3 5400 -500" (which arrow is in the hand, from 0; the pot's place and the wind, in thousandths), "throw 4120 5870" (the speed across and up, in thousandths),
 * "in 2 5" (the points it made, the score), "out 3" (how: 2 ground, 3 rim, 4 pot, 5 gone), "over 9 6" (score, arrows in), "again".
 */
@Composable
fun Yard(best: Best, sound: Sounds, soundOn: Boolean, setSound: () -> Unit, save: () -> Unit, seed: Int = 0, open: String = "", at: Round? = null, air: Flight? = null, pulled: Offset = Offset.Unspecified,
         fell: List<Lain> = emptyList(), made: Int = 0, record: Boolean = false, frozen: Boolean = false, tell: ((String) -> Unit)? = null) {
    var round by remember { mutableStateOf(at ?: Round(if (seed != 0) seed else (System.nanoTime() % 100000).toInt() + 1)) }
    var beat by remember { mutableIntStateOf(0) }
    // What moves, read only where things are drawn: the time in seconds, the arrow in the air, the pull, where the pot is drawn.
    var clock by remember { mutableFloatStateOf(10f) }
    var flight by remember { mutableStateOf(air) }
    var pull by remember { mutableStateOf(pulled) }
    var potAt by remember { mutableFloatStateOf(round.pot) }
    val lain = remember { mutableStateListOf<Lain>().also { it += fell } }
    /** The points the last arrow made and when; when the next arrow is in the hand; when the round ended. */
    val pop = remember { floatArrayOf(made.toFloat(), if (made > 0) 9.75f else -9f) }
    var readyAt by remember { mutableFloatStateOf(0f) }
    var endedAt by remember { mutableFloatStateOf(-9f) }
    var shown by remember { mutableStateOf(round.over) }
    var fresh by remember { mutableStateOf(record) }
    var sheet by rememberSaveable { mutableStateOf(open) }
    val art = Art(ImageBitmap.imageResource(R.drawable.pot), ImageBitmap.imageResource(R.drawable.arrow), ImageBitmap.imageResource(R.drawable.girl))
    val measurer = rememberTextMeasurer(); val density = LocalDensity.current
    val plus = remember(measurer, density) { listOf("+1", "+2").map { measurer.measure(it, TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold)) } }
    val full = with(density) { 240.dp.toPx() }

    // (The round is not something Compose watches: whatever changes what is shown as words counts `beat` up, and it is read here, after it.)
    val r = beat.let { round }
    // (What is said of the round is taken out here, as numbers: a description that only held the round itself would be taken for unchanged, and what is read out would stay as it was.)
    val over = r.over; val left = ARROWS - r.thrown; val score = r.score
    val still = sheet != "" || frozen || (over && shown)

    fun arrow() = tell?.invoke("arrow ${round.thrown} ${(round.pot * 1000).toInt()} ${(round.wind * 1000).toInt()}")
    LaunchedEffect(round) { if (!round.over) arrow() }

    LaunchedEffect(still, round) {
        // (A pull held when a panel comes up is let go of unthrown. A picture of a pull keeps it.)
        if (still) { if (!frozen) pull = Offset.Unspecified; return@LaunchedEffect }
        var last = 0L; var owed = 0f
        while (true) {
            val now = withFrameNanos { it }; val passed = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(.1f); last = now
            clock += passed
            // The pot slides to where it stands for the arrow in hand.
            if (potAt != round.pot) potAt = if (abs(round.pot - potAt) < .02f) round.pot else potAt + (round.pot - potAt) * (passed * 7f).coerceAtMost(1f)
            if (round.over) { if (!shown && clock - endedAt >= END) shown = true; continue }
            val f = flight ?: continue
            owed += passed / STEP
            while (owed >= 1f && f.state == FLYING) { owed -= 1f; f.step() }
            if (f.state != FLYING) {
                val q = round; val again = q.row >= 1; val points = q.note(f.state)
                when (f.state) { IN -> sound.plunk(again); RIMMED, POT -> sound.clink(); else -> sound.thud() }
                if (f.state == IN) { pop[0] = points.toFloat(); pop[1] = clock; tell?.invoke("in $points ${q.score}") } else tell?.invoke("out ${f.state}")
                if (f.state != IN && f.state != GONE) { lain += Lain(if (f.state == GROUND) f.x else q.pots[q.thrown - 1] + (if (f.x < q.pots[q.thrown - 1]) -.55f else .55f), if (f.state == GROUND) 12f + (f.x * 37f) % 20f else 172f); if (lain.size > 5) lain.removeAt(0) }
                flight = null; owed = 0f; readyAt = clock + REST
                if (q.over) { endedAt = clock; sound.end(); fresh = best.note(q.score, q.potted); save(); tell?.invoke("over ${q.score} ${q.potted}") } else arrow()
                beat++
            }
        }
    }

    /** A pull let go: thrown if it means a throw. */
    val let by rememberUpdatedState { by: Offset ->
        val thrown = if (sheet == "" && flight == null && !round.over && clock >= readyAt) aim(by.x, by.y, full) else null
        if (thrown != null) { flight = Flight(thrown.first, thrown.second, round.pot, round.wind); sound.swish(); tell?.invoke("throw ${(thrown.first * 1000).toInt()} ${(thrown.second * 1000).toInt()}"); beat++ }
        pull = Offset.Unspecified
    }
    fun again() { round = Round((System.nanoTime() % 100000).toInt() + 1); flight = null; pull = Offset.Unspecified; lain.clear(); pop[0] = 0f; pop[1] = -9f; shown = false; fresh = false; readyAt = 0f; tell?.invoke("again"); beat++ }

    BackHandler(sheet == "rules") { sheet = "" }

    Box(Modifier.fillMaxSize()) {
        val top = with(density) { WindowInsets.safeDrawing.getTop(this) + 60.dp.toPx() }; val foot = with(density) { WindowInsets.safeDrawing.getBottom(this).toFloat() }
        val far = "%.1f".format(r.pot - HAND_X)
        Canvas(
            Modifier.fillMaxSize()
                // (A pull begins anywhere and goes to the left: the lower part of the screen is kept from the system's edge gestures, as far as the system allows.)
                .systemGestureExclusion { c -> with(density) { Rect(0f, c.size.height - foot - 200.dp.toPx(), c.size.width.toFloat(), c.size.height - foot) } }
                .then(if (tell == null) Modifier else Modifier.onGloballyPositioned { c -> c.boundsInWindow().let { b -> Lay(b.size, top, b.height - foot).let { tell("yard ${(b.left + it.x(HAND_X)).toInt()} ${(b.top + it.y(HAND_Y)).toInt()} ${it.u.toInt()} ${full.toInt()}") } } })
                .semantics { contentDescription = "마당. 남은 화살 ${left}개. 항아리까지 ${far}미터, ${breeze(r.wind)}" }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(); var by = Offset.Zero; var held = true
                        while (true) {
                            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            // (A touch that is taken away, by the system or another finger's gesture, comes as lifted and already used: it is not a letting go.)
                            if (!c.pressed) { held = !c.isConsumed; if (held) by = c.position - down.position; break }
                            by = c.position - down.position; pull = by; c.consume()
                        }
                        if (held) let(by) else pull = Offset.Unspecified
                    }
                },
        ) { yard(art, round, flight, lain, pull, full, Look(clock, potAt, pop[0].toInt(), pop[1], clock >= readyAt), plus, top, size.height - foot) }

        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val narrow = maxWidth < 380.dp
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("화살 $left", Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0x22000000)).padding(horizontal = 10.dp, vertical = 6.dp).semantics { contentDescription = "남은 화살 ${left}개" }, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = INK, maxLines = 1, softWrap = false)
                Text("${score}점", Modifier.padding(start = 10.dp).semantics { contentDescription = "점수 $score" }, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = INK, maxLines = 1, softWrap = false)
                Text(if (!narrow && best.rounds > 0) "최고 ${best.most}" else "", Modifier.padding(start = 10.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK.copy(alpha = .7f), maxLines = 1, softWrap = false)
                Text(breeze(r.wind), Modifier.weight(1f).padding(horizontal = 8.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (r.wind == 0f) INK.copy(alpha = .6f) else RED, maxLines = 1, softWrap = false, textAlign = TextAlign.End)
                Round(Icons.AutoMirrored.Outlined.HelpOutline, "놀이 방법") { sheet = "rules" }
                Round(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", setSound)
            }
            if (!over && r.thrown == 0 && best.rounds == 0 && sheet == "") Text(
                "화면을 누른 채 뒤로 당겼다 놓으면 던져요",
                Modifier.align(Alignment.TopCenter).padding(top = 84.dp, start = 16.dp, end = 16.dp).clip(RoundedCornerShape(14.dp)).background(PANEL.copy(alpha = .95f)).padding(horizontal = 16.dp, vertical = 9.dp),
                fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = INK, textAlign = TextAlign.Center,
            )
        }

        if (over && shown && sheet == "") Panel("${r.potted}개 넣음", null) {
            Text("${r.score}점", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = INK)
            Text("가장 길게 이어 넣은 수 ${r.longest}", Modifier.padding(top = 6.dp), fontSize = 15.sp, color = INK)
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("최고 ${best.most}점", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = INK)
                if (fresh) Text("새 기록", Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).background(RED).padding(horizontal = 8.dp, vertical = 2.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Button({ again() }, Modifier.padding(top = 16.dp).heightIn(min = 52.dp).widthIn(min = 180.dp)) { Text("다시 던지기", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
        if (sheet == "rules") Panel("놀이 방법", { sheet = "" }) {
            Text(RULES, fontSize = 15.sp, lineHeight = 22.sp, color = INK)
            TextButton({ sheet = "" }, Modifier.padding(top = 6.dp).heightIn(min = 48.dp)) { Text("닫기", fontSize = 15.sp, color = INK) }
        }
    }
}

@Composable
private fun Round(icon: ImageVector, says: String, onClick: () -> Unit) = IconButton(onClick, Modifier.size(48.dp)) { Icon(icon, says, tint = INK) }

/** A panel over the yard. A touch beside it closes it, if it can be closed; one that cannot be closed leaves what shows beside it to be touched. */
@Composable
private fun Panel(title: String, close: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) = Box(
    Modifier.fillMaxSize().background(Color(0x7A2A1C10)).then(if (close != null) Modifier.pointerInput(close) { detectTapGestures { close() } } else Modifier).safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center,
) {
    Column(
        Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(24.dp)).background(PANEL).pointerInput(Unit) { detectTapGestures { } }.semantics { paneTitle = title }.verticalScroll(rememberScrollState()).padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, Modifier.padding(bottom = 12.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = INK, textAlign = TextAlign.Center)
        content()
    }
}
