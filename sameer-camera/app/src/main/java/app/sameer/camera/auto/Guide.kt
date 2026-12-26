package app.sameer.camera.auto

import kotlin.math.abs

/** How the camera moves in a shot, for the diagram and for coaching. */
enum class Move { STILL, PAN, WHIP, TILT, IN, OUT, SIDE, FOLLOW, ORBIT, UP, FLY, FOCUS }

/**
 * Shots people can be guided through. [pitch] is the lens angle in degrees (up is positive) and
 * [face] is the face height as a share of the picture. Null means it doesn't matter.
 */
enum class Shot(
    val label: String, val use: String, val how: String, val move: Move = Move.STILL,
    val pitch: ClosedFloatingPointRange<Float>? = null, val face: ClosedFloatingPointRange<Float>? = null, val tilted: Boolean = false,
) {
    EYE_LEVEL("Eye level", "Honest and natural. Best for talking.", "Hold the lens at the height of the eyes.", pitch = -10f..10f),
    LOW_ANGLE("Low angle", "Makes a person look strong.", "Hold the phone below the chest and tilt it up.", pitch = 15f..50f),
    HIGH_ANGLE("High angle", "Makes a person look small, or shows a table.", "Raise the phone above the head and tilt it down.", pitch = -60f..-18f),
    BIRDS_EYE("Bird's eye", "Hands at work, food, writing.", "Hold the phone flat above the subject, lens straight down.", pitch = -90f..-70f),
    WORMS_EYE("Worm's eye", "Tall buildings, trees, jumps.", "Put the phone near the ground, lens pointing up.", pitch = 55f..90f),
    DUTCH("Dutch angle", "Tension or energy.", "Lean the phone sideways about 20°.", pitch = -25f..25f, tilted = true),
    EXTREME_WIDE("Extreme wide", "Shows the place. Good first shot.", "Go far back. The person is tiny in the scene.", face = 0f..0.05f),
    WIDE("Wide shot", "Person and surroundings together.", "Step back until the whole body fits with room around it.", face = .03f..0.08f),
    FULL_BODY("Full body", "Clothes, dance, walking.", "Fit head to feet with a small gap above and below.", face = .07f..0.14f),
    MEDIUM("Medium shot", "The standard for teaching and vlogs.", "Frame from the waist up.", face = .14f..0.28f),
    CLOSE_UP("Close-up", "Feeling and important lines.", "Fill the frame with the face and shoulders.", face = .28f..0.55f),
    EXTREME_CLOSE("Extreme close-up", "Eyes, hands or a small detail.", "Go very close. Tap to focus on the detail.", face = .55f..1f),
    OVER_SHOULDER("Over the shoulder", "Conversations and screens.", "Stand behind one person. Keep their shoulder at the edge of the frame.", pitch = -20f..15f),
    POV("Point of view", "Shows what you see.", "Hold the phone at your own eyes and move as you would look."),
    PAN("Pan", "Reveals a place from side to side.", "Stand still. Turn your waist slowly from one side to the other.", Move.PAN),
    WHIP_PAN("Whip pan", "A fast change from one clip to the next.", "Turn very fast at the end of one clip and the start of the next.", Move.WHIP),
    TILT("Tilt", "Reveals height, feet to face.", "Stand still. Tip the phone slowly up or down.", Move.TILT),
    DOLLY_IN("Dolly in", "Pulls attention to a person.", "Walk slowly towards the subject with bent knees.", Move.IN),
    DOLLY_OUT("Dolly out", "Ends a scene or reveals the place.", "Walk slowly backwards. Check that the path is clear.", Move.OUT),
    TRUCK("Slide", "Adds depth when something is close to the lens.", "Step sideways and keep the phone facing forward.", Move.SIDE),
    TRACKING("Tracking", "Walk and talk.", "Walk beside or behind the person at their speed.", Move.FOLLOW),
    ORBIT("Orbit", "Makes one person or product look important.", "Walk in a circle around the subject. Keep it in the centre.", Move.ORBIT),
    CRANE("Crane", "A grand opening or ending.", "Start low and raise the phone slowly with both hands.", Move.UP),
    DRONE("Drone style", "A flying feel without a drone.", "Use a selfie stick high up, lens tipped down, and walk forward.", Move.FLY, pitch = -60f..-15f),
    RACK_FOCUS("Rack focus", "Moves the eye from one thing to another.", "In Pro, open Focus. Set A and B, then press Pull focus.", Move.FOCUS),
}

/** An ordered set of shots that edits together well. */
enum class ShotPlan(val label: String, val shots: List<Shot>) {
    TEACHING("Teaching video", listOf(Shot.MEDIUM, Shot.CLOSE_UP, Shot.BIRDS_EYE, Shot.OVER_SHOULDER, Shot.MEDIUM)),
    TRAVEL("Travel reel", listOf(Shot.EXTREME_WIDE, Shot.PAN, Shot.TRACKING, Shot.POV, Shot.CLOSE_UP, Shot.DOLLY_OUT)),
    PRODUCT("Product video", listOf(Shot.EYE_LEVEL, Shot.ORBIT, Shot.EXTREME_CLOSE, Shot.BIRDS_EYE, Shot.DOLLY_IN)),
    COOKING("Cooking video", listOf(Shot.WIDE, Shot.BIRDS_EYE, Shot.EXTREME_CLOSE, Shot.HIGH_ANGLE, Shot.DOLLY_IN)),
    STORY("Short story", listOf(Shot.WIDE, Shot.MEDIUM, Shot.OVER_SHOULDER, Shot.CLOSE_UP, Shot.LOW_ANGLE, Shot.DOLLY_OUT)),
}

data class Tip(val text: String, val good: Boolean)

/** Turning speeds in degrees per second, smoothed. */
data class Motion(val pan: Float = 0f, val tilt: Float = 0f)

/** Compares what the phone is doing with what the shot needs, and says one thing to change. */
object ShotCoach {
    fun advise(shot: Shot, pitch: Float, roll: Float, face: FaceBox?, motion: Motion, recording: Boolean): Tip {
        shot.pitch?.let {
            if (pitch < it.start) return Tip("Tilt the lens up", false)
            if (pitch > it.endInclusive) return Tip("Tilt the lens down", false)
        }
        if (shot.tilted) {
            if (abs(roll) < 12) return Tip("Lean the phone sideways", false)
            if (abs(roll) > 32) return Tip("Lean a little less", false)
        } else if (abs(roll) > 4 && shot.pitch?.let { it.start < -65 || it.endInclusive > 65 } != true) return Tip("Straighten the phone", false)

        val size = face?.let { it.bottom - it.top }
        if (shot.face != null && size != null) {
            if (size < shot.face.start) return Tip("Move closer", false)
            if (size > shot.face.endInclusive) return Tip("Step back", false)
        }
        val turn = maxOf(abs(motion.pan), abs(motion.tilt))
        if (!recording) return Tip(if (shot.move == Move.STILL) "Good. Press record and hold for 5 seconds." else "Ready. Press record, wait 1 second, then move.", true)
        return when (shot.move) {
            Move.PAN -> speed(abs(motion.pan), 4f, 25f, "Turn slowly to one side")
            Move.TILT -> speed(abs(motion.tilt), 3f, 20f, "Tip the phone slowly")
            Move.WHIP -> if (abs(motion.pan) > 120) Tip("Fast enough", true) else Tip("Turn fast", false)
            Move.ORBIT -> if (face != null && abs(face.cx - .5f) > .2f) Tip("Bring the subject back to the centre", false) else speed(abs(motion.pan), 3f, 30f, "Walk around the subject")
            Move.STILL -> if (turn > 5) Tip("Hold still. Elbows against your body.", false) else Tip("Steady", true)
            Move.FOCUS -> if (turn > 5) Tip("Hold still while focus moves", false) else Tip("Steady. Pull focus now.", true)
            Move.IN, Move.OUT, Move.SIDE, Move.FOLLOW, Move.UP, Move.FLY ->
                if (turn > 18) Tip("Too shaky. Slower, knees bent.", false) else Tip("Smooth. Keep going.", true)
        }
    }

    private fun speed(v: Float, min: Float, max: Float, start: String) =
        if (v < min) Tip(start, false) else if (v > max) Tip("Slower", false) else Tip("Good speed. Keep going.", true)
}
