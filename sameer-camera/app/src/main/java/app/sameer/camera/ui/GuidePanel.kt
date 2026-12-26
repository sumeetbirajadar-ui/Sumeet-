package app.sameer.camera.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sameer.camera.auto.*
import app.sameer.camera.camera.*

@Composable
fun GuidePanel(s: CameraState, a: CameraActions) {
    val shot = s.shot
    if (shot == null) Text("Pick a shot, or a full plan. The guide shows how to hold and move the phone.", Modifier.padding(horizontal = 16.dp), style = Small, fontSize = 14.sp)
    else Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        ShotDiagram(shot)
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Text(shot.label + (s.shotPlan?.let { " · shot ${s.shotStep + 1} of ${it.shots.size}" } ?: ""), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text(shot.how, style = Small, fontSize = 14.sp, lineHeight = 19.sp)
            Text(shot.use, color = Soft, style = Small)
        }
    }
    ChipRow {
        Chip("Off", shot == null) { a.shot(null) }
        for (x in Shot.entries) Chip(x.label, shot == x) { a.shot(x) }
    }
    ChipRow { for (p in ShotPlan.entries) Chip(p.label, s.shotPlan == p) { a.shotPlan(if (s.shotPlan == p) null else p) } }
}

/** The one thing to do now. It stays in the viewfinder on every tab. */
@Composable
fun BoxScope.GuideTip(tip: Tip, top: Int) = Text(
    tip.text, Modifier.align(Alignment.TopCenter).padding(top = top.dp).clip(RoundedCornerShape(20.dp)).background(if (tip.good) Leaf else Turmeric)
        .semantics { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 18.dp, vertical = 9.dp),
    Ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
)

/** A small moving picture of what the finished shot looks like. */
@Composable
private fun ShotDiagram(shot: Shot) {
    val t by rememberInfiniteTransition(label = "shot").animateFloat(0f, 1f, infiniteRepeatable(tween(if (shot.move == Move.WHIP) 700 else 2600, 300, FastOutSlowInEasing), RepeatMode.Reverse), label = "t")
    Canvas(Modifier.size(62.dp, 104.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF2E4057))) {
        val face = shot.face?.let { (it.start + it.endInclusive.coerceAtMost(.7f)) / 2 } ?: .17f
        val m = t * 2 - 1
        var x = 0f; var y = 0f; var k = face / .17f; var sway = 0f
        when (shot.move) {
            Move.PAN, Move.WHIP -> x = m * .5f; Move.TILT -> y = m * .3f; Move.IN -> k *= .6f + t * 1.1f; Move.OUT -> k *= 1.7f - t * 1.1f
            Move.SIDE -> { x = m * .25f; sway = m * .5f }; Move.FOLLOW -> sway = m * .9f; Move.ORBIT -> sway = m * 1.4f
            Move.UP -> { y = -.25f + t * .35f }; Move.FLY -> { k *= .5f + t * .5f; y = t * .15f }; Move.FOCUS, Move.STILL -> Unit
        }
        clipRect { rotate(if (shot.tilted) 18f else 0f) {
            scene(x + sway * .4f)
            person(x, y, k, shot, if (shot.move == Move.FOCUS) .3f + t * .7f else 1f)
        } }
    }
}

private fun DrawScope.scene(x: Float) {
    drawRect(Color(0xFF4A5D3A), Offset(-size.width, size.height * .68f), Size(size.width * 3, size.height))
    for (i in -2..3) drawRoundRect(Color(0xFF3C5068), Offset(size.width * (i * .55f + x), size.height * (.34f + .06f * (i and 1))), Size(size.width * .3f, size.height * .4f), CornerRadius(4f))
}

private fun DrawScope.person(x: Float, y: Float, k: Float, shot: Shot, alpha: Float) {
    val h = size.height
    val above = shot == Shot.BIRDS_EYE
    // Seen from below a body narrows towards the head; from above the head is biggest.
    val head = h * .085f * k * when (shot) { Shot.LOW_ANGLE, Shot.WORMS_EYE -> .72f; Shot.HIGH_ANGLE, Shot.DRONE -> 1.3f; else -> 1f }
    val c = Offset(size.width * (.5f + x), h * (if (above) .5f else if (k < .8f) .58f else .4f) + y * h)
    val body = Turmeric.copy(alpha = alpha)
    if (above) drawOval(body, Offset(c.x - head * 2.2f, c.y - head * .8f), Size(head * 4.4f, head * 1.6f))
    else {
        drawRoundRect(body, Offset(c.x - head * 1.35f, c.y + head * 1.15f), Size(head * 2.7f, head * 4f), CornerRadius(head))
        for (side in listOf(-1.1f, .2f)) drawRoundRect(Color(0xFF27303D).copy(alpha), Offset(c.x + head * side, c.y + head * 4.9f), Size(head * .9f, head * 4.6f), CornerRadius(head * .3f))
    }
    drawCircle(Color(0xFFE8B98F).copy(alpha), head, c)
    if (shot == Shot.OVER_SHOULDER || shot.move == Move.FOCUS) {
        val near = if (shot.move == Move.FOCUS) 1.3f - alpha else 1f
        drawCircle(Ink.copy(alpha = near), h * .11f, Offset(size.width * .1f, h * .62f)); drawRoundRect(Ink.copy(alpha = near), Offset(-size.width * .3f, h * .74f), Size(size.width * .75f, h * .4f), CornerRadius(20f))
    }
}
