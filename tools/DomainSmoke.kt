import com.moodium.domain.*
fun main() {
    Mood.entries.forEach { check(MoodPolicy.classify(MoodPolicy.preset(it)) == it) }
    check(MoodPolicy.recommend(Mood.Tense) == World.Nature)
    check(MoodPolicy.recommend(Mood.Low, emptySet()) == null)
    val journey = WorldJourney()
    check(!journey.enterBubble()); journey.rescued(); check(journey.enterBubble())
    check(journey.requestExit()); check(journey.stage == JourneyStage.Bubble)
    journey.returned(); check(journey.stage == JourneyStage.Ending)
    val energy = CandyEnergy()
    check(energy.add(20f, 4) == listOf(20, 50, 80))
    check(energy.add(30f) == listOf(100)); check(energy.add(Float.NaN).isEmpty())
    val tracker = SqueezeTracker()
    var starts = 0; var releases = 0
    tracker.onStarted = { starts++ }; tracker.onReleased = { releases++ }
    tracker.contact(1, 0.0); tracker.contact(2, 0.1); check(starts == 1)
    tracker.release(1, .2); tracker.tick(.4); check(tracker.isHeld)
    tracker.release(2, .5, trackingLost = true); tracker.tick(.7); check(tracker.isHeld)
    tracker.tick(.81); check(!tracker.isHeld && releases == 1)
    val breath = BreathScorer()
    check(kotlin.math.abs(breath.started(SqueezeSample(0.0)) - .8) < 1e-9)
    check(kotlin.math.abs(breath.held(SqueezeSample(4.0, 4.0), 4.0) - 2.0) < 1e-9)
    check(breath.released(SqueezeSample(4.0, 4.0)) == 5.5)
    check(kotlin.math.abs(breath.started(SqueezeSample(9.0, 0.0, 5.0)) - 4.3) < 1e-9)
    println("PASS: mood presets, recommendation fallback, deferred exit, energy thresholds, multi-source squeeze and tracking-loss grace")
}
