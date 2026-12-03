package com.f1pit.core

import kotlin.random.Random

enum class Persona(val label: String) { CALM("Calm"), DIRECT("Straight talking"), HYPE("Fired up") }

/**
 * Every radio line has several wordings. A line is never repeated back-to-back, and a persona
 * adds a different way of opening a message, so the engineer does not sound like a script.
 */
class Phrasebook(seed: Long = 11, var persona: Persona = Persona.DIRECT) {
    private val rnd = Random(seed)
    private val recent = HashMap<String, ArrayDeque<Int>>()

    fun has(key: String) = LINES.containsKey(key)

    private val pickMemory = HashMap<Int, Int>()

    /** Choose one of several hand-written wordings, never the same one twice in a row for the same set. */
    fun pick(vararg options: String): String {
        if (options.size == 1) return options[0]
        val key = options[0].hashCode()
        var i = rnd.nextInt(options.size)
        if (i == pickMemory[key]) i = (i + 1 + rnd.nextInt(options.size - 1)) % options.size
        pickMemory[key] = i
        return options[i]
    }

    /** Pick a wording for [key] and fill in {placeholders}. */
    fun say(key: String, vararg v: Pair<String, Any>): String {
        val options = LINES[key] ?: return key
        val used = recent.getOrPut(key) { ArrayDeque() }
        val avoid = min2(used.size, options.size - 1)
        val candidates = options.indices.filter { it !in used.takeLast(avoid) }
        val i = candidates[rnd.nextInt(candidates.size)]
        used.addLast(i); while (used.size > 3) used.removeFirst()
        var s = options[i]
        for ((k, value) in v) s = s.replace("{$k}", value.toString())
        return s
    }

    private fun min2(a: Int, b: Int) = if (a < b) a else b

    /** Persona flavour: occasional opener, and exclamation marks when fired up and the news is good. */
    fun style(text: String, urgent: Boolean, positive: Boolean): String {
        if (urgent) return text
        val opener = when (persona) {
            Persona.CALM -> listOf("", "", "Copy that. ", "Steady now. ", "Alright, ", "All good. ")
            Persona.DIRECT -> listOf("", "", "Copy, ", "Listen up — ", "Heads up: ", "")
            Persona.HYPE -> listOf("", "Yes! ", "Come on! ", "Mega! ", "Alright, ", "Let's go — ")
        }
        var out = opener[rnd.nextInt(opener.size)] + text
        if (persona == Persona.HYPE && positive && out.endsWith(".")) out = out.dropLast(1) + "!"
        return out
    }

    companion object {
        val LINES: Map<String, List<String>> = mapOf(
            // ---------- session ----------
            "greet.race" to listOf(
                "Radio check loud and clear! {track}, {laps} laps ahead on {compound} tyres. Clean getaway into Turn 1 and let's go racing!",
                "Alright, it's race day at {track}! {laps} laps, starting on {compound} tyres, track's {temp} degrees. Deep breath, smooth clutch, let's get 'em!",
                "Radio check, {track}. {laps} laps today on {compound} tyres. Stay out of trouble on lap one and we'll bring the pace to them.",
                "We're set for the Grand Prix at {track}! {compound} tyres, {laps} laps. Keep it tidy early on and trust the car.",
            ),
            "greet.sprint" to listOf(
                "Sprint time at {track}! {laps} laps flat out on {compound} tyres — no mandatory stops, pure racing from lights out!",
                "Alright, {laps}-lap Sprint at {track}! You're on {compound} tyres, track is {temp} degrees. Attack from lap one, leave nothing on the table!",
                "Radio check for the Sprint at {track}! {laps} laps, {compound} tyres. No strategy games today — pure pace!",
            ),
            "greet.fp1" to listOf(
                "Morning! Radio check for FP1 at {track}. Track's green and dusty — let's build rhythm and dial in the balance.",
                "Welcome to FP1 at {track}. Take a couple of laps to feel the grip and brakes, I'll watch all the numbers from here.",
            ),
            "greet.fp2" to listOf(
                "Alright, FP2 at {track}! Good chance to test long-run tyre deg and race pace. Let's get straight into it.",
                "Radio check for FP2 at {track}. Track temp is {temp} degrees — let's check both single-lap grip and stint wear.",
            ),
            "greet.fp3" to listOf(
                "FP3 at {track}, final practice before qualifying! Let's sharpen the braking points and get the car hooked up.",
                "Welcome to FP3 at {track}. Last run before quali — let's find every last tenth.",
            ),
            "greet.practice" to listOf(
                "Radio check for {session} at {track}. Build up smooth and I'll feed you exactly where the lap time is.",
                "Welcome to {session} at {track}. Find your rhythm and braking markers, I'm watching every sector.",
            ),
            "greet.quali_seg" to listOf(
                "{session} at {track}! Track is {temp} degrees. Warm the tyres cleanly on the out-lap and nail the banker!",
                "Alright, {session} time at {track}! Put the tyres in the window, find clean air, and send it!",
                "Radio check, {session} at {track}. One sharp, tidy lap puts us right where we want to be.",
            ),
            "greet.sprint_quali" to listOf(
                "Sprint Qualifying {session} at {track}! Short session, track's {temp} degrees — nail the out-lap prep and push hard!",
                "{session} shootout at {track}! No time to waste, bring the tyres in and hook up every apex!",
            ),
            "greet.tt" to listOf(
                "Time Trial at {track}. Clean track, zero fuel weight — chase that purple line and let's set a flyer!",
                "Radio check, Time Trial at {track}. Let's hunt down every last millisecond!",
            ),
            "lights" to listOf(
                "Lights out and away we go! Smooth throttle, eyes forward!",
                "Go, go, go! Clean launch, watch the inside into Turn 1!",
                "And we're racing! Keep it sharp through the first corner!",
                "Lights out! Control the wheelspin and attack!",
            ),
            "lap1" to listOf(
                "Lap one chaos ahead — keep your nose clean and get heat into the tyres.",
                "Opening lap! Stay calm in the pack, don't throw away a wing on lap one.",
                "First lap underway! Smooth inputs, let the tyres wake up.",
            ),
            "start.gain" to listOf(
                "Mega start! Up {n} places to P{pos}! Keep that momentum rolling!",
                "What a launch! Plus {n}, you're P{pos} already — brilliant job!",
                "Clean through the chaos, gained {n} on lap one! P{pos} now, settle into your rhythm!",
            ),
            "start.lost" to listOf(
                "Lost {n} off the line, P{pos} now. Shake it off, long way to go — we'll hunt them back.",
                "Tough getaway, down {n} to P{pos}. Keep your head down, plenty of pace in this car.",
                "Dropped {n} places at the start to P{pos}. Stay cool, wait for the tyres to switch on.",
            ),
            "laps.left" to listOf(
                "Just {n} laps to go! Fuel looks good, tyres are {state} — bring it home!",
                "{n} to the flag! Keep hitting your marks, strong pace!",
                "{n} laps remaining! Tyres are {state} — give it everything you've got!",
            ),
            "last.lap" to listOf(
                "Final lap! Empty the battery, empty the tank — everything you've got!",
                "Last lap! No holding back now, push to the chequered flag!",
                "White flag, last lap! Leave nothing out there!",
            ),
            "chequered" to listOf(
                "Chequered flag! Brilliant drive out there — cool the brakes and tyres on the in-lap.",
                "That's the chequered flag! Awesome job today, bring her home safely.",
                "Chequered flag! Well driven, take the cool-down lap nice and steady.",
            ),

            // ---------- laps ----------
            "lap.best" to listOf(
                "YES! Lap {lap}, {time} — new personal best, {gain} quicker! That was flying!",
                "{time}! Fastest lap for us yet, {gain} up! Keep that flow going!",
                "Personal best! {time} on lap {lap}, you just found {gain}! Mega lap!",
                "Boom! Lap {lap}, {time} — {gain} faster than your benchmark!",
            ),
            "lap.done" to listOf(
                "Lap {lap}, {time}.",
                "{time} across the line, lap {lap}.",
                "Lap {lap} in the books: {time}.",
            ),
            "lap.off" to listOf(
                "Lap {lap}, {time} — {delta} off your best. Let's tidy up the exits and take it back.",
                "{time} that time, {delta} down on your benchmark.",
                "Lap {lap}, {time}. Only {delta} off your best, right in the ballpark.",
            ),
            "lap.invalid" to listOf(
                "Ah, lap {lap} deleted for track limits! Keep a wheel inside the white lines at exit.",
                "Lap {lap} won't count — stewards got you for track limits. Tighten up the exit.",
                "Deleted for track limits on lap {lap}. Stay off the green stuff on the way out.",
            ),
            "lap.ref" to listOf(
                "{time} on the board! Benchmark set — from here I'll track every tenth you gain or lose.",
                "Lap {lap}, {time} saved as our reference. Now let's start chipping away at it!",
            ),
            "lap.consistent" to listOf(
                "{n} laps inside {spread} seconds! Like a metronome out there, awesome rhythm!",
                "Clinical consistency — {n} laps in a row within {spread} seconds!",
                "Look at those lap times, {n} straight within {spread} seconds. Keep pounding!",
            ),
            "sector.up" to listOf(
                "Sector {n}, {delta} up! Keep pushing!",
                "Nice! Up {delta} through sector {n}!",
                "Flying in sector {n} — {delta} faster!",
            ),
            "sector.down" to listOf(
                "Sector {n} was {delta} down — stay sharp into the next section.",
                "Lost {delta} in sector {n}, make it back on the exits.",
                "{delta} slower through sector {n}.",
            ),
            "sector.purple" to listOf(
                "PURPLE sector {n}! Fastest of anyone on track!",
                "BOOM, purple in sector {n}! Nobody's faster through there!",
                "Fastest sector {n} of the whole session — mega!",
            ),
            "delta.live" to listOf(
                "You're {delta} up on your best lap, keep it clean.",
                "{delta} up on the best lap, looking good.",
                "Quick lap, {delta} ahead of your benchmark.",
            ),

            // ---------- corner coaching ----------
            "corner.early" to listOf(
                "{turn}: you braked {m} metres earlier than on your best lap. Trust the brakes, carry it deeper. That's {loss} seconds.",
                "Lost {loss} at {turn}. Braking {m} metres too early.",
                "{turn} is where it went. Brake {m} metres later and you keep {loss}.",
                "You're {m} metres early on the brakes into {turn}. Worth {loss}.",
            ),
            "corner.late" to listOf(
                "{turn}: you braked {m} metres later but arrived {kph} km/h slower at the apex. Too deep, brake a touch earlier and release smoother. {loss} lost.",
                "At {turn} you overshot the braking, down {kph} km/h at the apex. Costs {loss}.",
                "{turn}: late on the brakes, then slow in the middle. Settle the car earlier, {loss} on the table.",
            ),
            "corner.slow" to listOf(
                "{turn}: minimum speed {kph} km/h lower than your best. Carry more through the middle, you've got the grip. {loss}.",
                "You're slow at the apex of {turn}, {kph} km/h down. Less braking at the apex.",
                "Lost {loss} in {turn}. Apex speed is {kph} km/h under what you've shown.",
                "{turn}: the car can take more. {kph} km/h more speed at the apex, that's the {loss}.",
            ),
            "corner.throttle" to listOf(
                "{turn}: you were on the throttle {m} metres later than your best. Open the steering and squeeze the power in sooner. {loss}.",
                "Exit of {turn} is costing you, {m} metres late on the throttle. {loss}.",
                "Get back on the power earlier at {turn}, {m} metres. That's {loss}.",
            ),
            "corner.best" to listOf(
                "{turn} was great. That's where you gained.",
                "Lovely through {turn}, best corner of the lap.",
                "{turn} is good, whatever you did there, keep doing it.",
            ),
            "corner.scatter" to listOf(
                "Your braking point at {turn} moves around by {m} metres from lap to lap. Pick a marker and hit it every time.",
                "{turn}: braking point varies {m} metres. Find a board or a kerb and use it.",
            ),
            "cue.early" to listOf("{turn} coming up, brake later.", "Brake later into {turn}.", "{turn}: later on the brakes."),
            "cue.late" to listOf("{turn}, brake a bit earlier this time.", "Settle it earlier at {turn}.", "{turn} ahead, don't overdrive it."),
            "cue.slow" to listOf("{turn}, carry more speed through the middle.", "More speed at the apex of {turn}.", "{turn}: roll more speed in."),
            "cue.throttle" to listOf("{turn}, get on the power sooner.", "Early throttle out of {turn}.", "{turn}: power down earlier."),

            // ---------- driving focus ----------
            "focus.overlap" to listOf(
                "Focus for the next few laps: pedal overlap. You're on throttle and brake together {n} percent of the lap. Release one before you press the other.",
                "Work on pedal discipline. {n} percent overlap, it heats the brakes and wastes the exit.",
            ),
            "focus.steering" to listOf(
                "Steering is busy. Fewer little corrections, turn in once and commit. It will save the front tyres.",
                "Smooth hands, please. Too many steering corrections, the tyres will thank you.",
            ),
            "focus.braking" to listOf(
                "You're locking the fronts. Release the brake as you turn in, or bring the bias back one click.",
                "Front lock-ups costing you tyre. Less peak brake pressure and bleed it off earlier.",
            ),
            "focus.traction" to listOf(
                "The rears are spinning on exit. Squeeze the throttle, don't stab it.",
                "Too much wheelspin out of the slow corners. Progressive throttle, and try a notch more rear brake bias for stability.",
            ),
            "focus.consistency" to listOf(
                "Lap times are scattered. Forget outright pace for three laps and just repeat the same lap.",
                "We need consistency now. Same braking points, same lines, lap after lap.",
            ),
            "focus.repeat" to listOf(
                "Your braking points move around by about {n} metres. Pick fixed markers.",
                "Brake point scatter is {n} metres on average. Hit the same marker every lap and the lap times will follow.",
            ),
            "focus.improved" to listOf(
                "{label} is improving, up {n} points. Keep going.",
                "Good progress on {label}, plus {n}.",
            ),

            // ---------- driving dynamics ----------
            "lock.front" to listOf(
                "You locked up into {turn}. If it keeps happening, move the brake bias back.",
                "Lock-up at {turn}. Ease the pedal on turn-in.",
                "Front wheel locked at {turn}. That's flat-spot territory, be gentler.",
            ),
            "spin.rear" to listOf(
                "Wheelspin out of {turn}. Gentler on the throttle.",
                "Rears lit up at {turn}. Squeeze it.",
                "You overcooked the exit of {turn}. Progressive throttle.",
            ),
            "limiter" to listOf(
                "You're hitting the limiter on the straight, short-shift or take the next gear earlier.",
                "Bouncing off the rev limiter. Upshift sooner.",
            ),

            // ---------- tyres ----------
            "tyre.w30" to listOf(
                "Tyres at {wear} percent, all fine.",
                "{wear} percent wear, still in the window.",
                "Tyre wear is {wear} percent. We're good.",
            ),
            "tyre.w45" to listOf(
                "Tyres at {wear} percent. Start looking after the fronts through the slow stuff.",
                "{wear} percent now. Manage the front-left, it's the busiest tyre.",
                "Wear is {wear} percent. Smooth inputs and they'll last.",
            ),
            "tyre.w60" to listOf(
                "Tyre wear {wear} percent, getting high. Start thinking about the stop.",
                "{wear} percent on the worst tyre. The window is opening.",
                "Tyres are at {wear} percent. We'll box soon if you can't hold the pace.",
            ),
            "tyre.w70" to listOf(
                "{wear} percent. The tyres are close to the edge, pace will drop away.",
                "Worst tyre {wear} percent. Be careful, the cliff is near.",
                "{wear} percent wear. Box when we say, not much more left.",
            ),
            "tyre.w80" to listOf(
                "Tyres are gone, {wear} percent. Box box box.",
                "{wear} percent, box this lap.",
                "Those tyres have had it. Box, box.",
            ),
            "tyre.cliff" to listOf(
                "At this rate you hit the wear cliff in about {laps} laps.",
                "{laps} laps until these tyres are done, if you keep this up.",
                "Tyre life: roughly {laps} more laps at {rate} percent a lap.",
            ),
            "tyre.deg" to listOf(
                "You're losing about {deg} seconds per lap from tyre age.",
                "Degradation is {deg} seconds a lap. Manageable.",
                "Tyres costing {deg} a lap now.",
            ),
            "tyre.hot" to listOf(
                "Tyres are overheating, {temp} degrees on the surface. Ease the steering, less slide.",
                "Surface temperature is {temp}. You're sliding too much, smoother through the corners.",
                "Tyres at {temp} degrees, too hot. Back out of the slip angle a bit.",
            ),
            "tyre.cold" to listOf(
                "Tyres are cold, {temp} degrees. Weave and brake a bit later to bring them in.",
                "Not enough heat in the tyres, {temp}. Push a bit harder through the corners.",
                "Surface temp is only {temp}. Get some energy into them.",
            ),
            "tyre.front" to listOf(
                "Fronts are wearing {diff} points faster than the rears, {front} against {rear} percent. Less understeer, turn in more gently.",
                "Front tyres are going quicker, {front} percent against {rear}. Unwind the steering earlier.",
            ),
            "tyre.rear" to listOf(
                "Rears are wearing {diff} points faster, {rear} against {front}. Gentler on the throttle exits.",
                "Rear wear {rear}, fronts {front}. Less wheelspin and the rears will last.",
            ),
            "tyre.side" to listOf(
                "The {side} tyres are working harder, {a} percent against {b}. Nothing to do but be smooth on that side.",
                "{side} side wear is {a} percent against {b}.",
            ),
            "tyre.flat" to listOf(
                "You've got tyre damage on the {where}. Expect a vibration.",
                "Damage to the {where} tyre. Watch the grip.",
            ),
            "tyre.fresh" to listOf(
                "Fresh {compound} tyres. Two laps to get them in, don't push the first sector.",
                "New {compound} tyres. Out-lap pace, then we attack.",
                "{compound} tyres are on. Build the temperature, then go.",
            ),
            "brake.hot" to listOf(
                "Brakes are at {temp} degrees. Lift earlier and bias a bit rearwards.",
                "Brake temperatures {temp}, that's too hot. Brake in a straight line and cool them on the straights.",
                "The brakes are cooking, {temp}. Ease the late braking for a lap.",
            ),
            "brake.cold" to listOf(
                "Brakes are cold, {temp}. A couple of firm stops to get heat in.",
                "Brake temp is only {temp}. Be careful on the first braking zone.",
            ),

            // ---------- fuel & energy ----------
            "fuel.short" to listOf(
                "Fuel is short by {laps} laps. Lean the mixture and lift and coast before the braking zones.",
                "We're {laps} laps short on fuel. Go to lean and short-shift where you can.",
                "Fuel margin is minus {laps}. Lean, lift and coast.",
            ),
            "fuel.ok" to listOf(
                "Fuel is fine, plus {laps} laps. You can run standard.",
                "Fuel looks good, {laps} laps in hand.",
            ),
            "fuel.rich" to listOf(
                "Plenty of fuel, plus {laps}. You can use the rich mode when you need pace.",
                "We have {laps} laps of fuel to spare. Rich mix is available.",
            ),
            "ers.low" to listOf(
                "Battery is nearly empty. Harvest on the next braking zones.",
                "Energy is low. Lift a little earlier and let the harvest work.",
            ),
            "ers.full" to listOf(
                "Battery is full, use the deployment.",
                "Plenty of energy. Deploy it on the straights.",
            ),
            "ers.attack" to listOf(
                "{name} is {gap} ahead and the battery is full. Overtake mode if you want to go.",
                "Energy is in good shape. Use the overtake mode to get past {name}.",
            ),
            "ot.avail" to listOf(
                "Overtake mode available. Use it to attack.",
                "Overtake mode is ready. Deploy it down the next straight.",
                "You have overtake mode now.",
            ),
            "ot.enabled" to listOf(
                "Overtake mode is enabled.",
                "Race control have enabled overtake mode.",
            ),
            "batt.low26" to listOf(
                "Battery is low. Expect the car to run out of assistance at the end of the straights.",
                "Energy is down to {pct} percent. Harvest through the slow corners.",
            ),
            "aero.corner" to listOf(
                "You're staying in corner mode on the straight. Switch to straight mode for speed.",
                "Straight mode is available. Use it.",
            ),
            "drs.range" to listOf(
                "DRS range on {name}, {gap}.",
                "You're {gap} behind {name}. DRS when the zone opens.",
                "{name} is in DRS range, {gap}. Get a run on him.",
            ),

            // ---------- racing ----------
            "gap.attack" to listOf(
                "{name} is right there, {gap} ahead! You're in the window — go get him!",
                "Gap to {name} is down to {gap}! Stay right on his gearbox and hunt the pass!",
                "{name} is only {gap} up the road! Set up the exit and make it stick!",
                "Now's your chance on {name} — just {gap} ahead, send it when you get the run!",
            ),
            "gap.closing" to listOf(
                "You're reeling {name} in! {gap} ahead, taking {rate} a lap out of him — catch in {laps} laps!",
                "Closing fast on {name}, gap {gap} and dropping {rate} per lap. Keep that pressure on!",
                "Gap to {name} is {gap}, coming down {rate} every lap! Keep punching!",
            ),
            "gap.pulling" to listOf(
                "{name} is edging away, {rate} a lap — gap is {gap}. Dig deep if we want to stay in touch.",
                "Losing {rate} a lap to {name}, gap {gap} now. Focus on your exits.",
            ),
            "gap.defend" to listOf(
                "{name} is right on your tail, {gap} behind! Cover the inside, defend!",
                "{name} is all over your gearbox, {gap}! Make the car wide and hold the apex!",
                "Just {gap} back to {name}! Don't give him the slipstream, protect the inside!",
                "Heads up, {name} is closing hard — {gap} behind!",
            ),
            "gap.safe" to listOf(
                "{name} is {gap} back, comfortable gap for now.",
                "Gap to {name} behind is {gap}. Control the pace.",
            ),
            "pos.up" to listOf(
                "YES! Brilliant move on {name}, P{pos}! Keep pushing!",
                "Got him! {name} is behind you, P{pos} now — mega overtake!",
                "Lovely pass! Up to P{pos}, now build a gap!",
                "Clean and decisive! P{pos} now, let's chase the next one!",
            ),
            "pos.down" to listOf(
                "Lost the spot to {name}, P{pos} now. Stay right on him, get the DRS back!",
                "{name} got through, P{pos}. Don't panic, keep in his slipstream!",
                "P{pos} now. Stay calm and watch where you're stronger.",
            ),
            "rival.pit.ahead" to listOf(
                "{name} ahead is boxing. That's an undercut threat on the track position.",
                "{name} in the pits. Push now and we might jump him.",
                "{name} has pitted. Use these laps, the tyres are in your favour.",
            ),
            "rival.pit.behind" to listOf(
                "{name} behind has boxed. Watch for the undercut.",
                "{name} is in the pits. Expect him to come out fresher, think about covering.",
            ),
            "lapped" to listOf(
                "Blue flag. {name} is coming through, let him by.",
                "Faster car behind, {name} is a lap up. Give way.",
            ),
            "backmarker" to listOf(
                "Backmarker ahead, {name}. Be patient on the overtake.",
                "{name} is a lap down just ahead. Pass him cleanly.",
            ),

            // ---------- strategy ----------
            "pit.window" to listOf(
                "The stop is worth about {gain} seconds now. If we box you rejoin P{pos}.",
                "Pit window is open. Stopping now gains around {gain} seconds, rejoining in P{pos}.",
            ),
            "pit.now" to listOf(
                "If we box now you come out P{pos}, {gap} behind {name}.",
                "Stopping this lap puts you out in P{pos}. Traffic: {name} {gap} ahead.",
                "Pit now and you'll rejoin P{pos}, {gap} off {name}.",
            ),
            "pit.stay" to listOf(
                "Stay out. Stopping now only gives you minus {gain} seconds.",
                "Not yet, the stop wouldn't pay back, minus {gain}. Keep the tyres alive.",
            ),
            "pit.sc" to listOf(
                "Safety car, that's a cheap stop. Box, box.",
                "Under the safety car the stop is almost free. Box this lap.",
                "Free pit stop opportunity. Box now.",
            ),
            "pit.in" to listOf(
                "Pit limiter on, {limit} limit.",
                "Pit lane, limiter, {limit}.",
            ),
            "pit.out" to listOf(
                "Good stop. Out-lap, you're P{pos}.",
                "You're out in P{pos}. Cold tyres, build them carefully.",
            ),
            "pit.speeding" to listOf(
                "Slow down, you're over the pit limit. {limit} is the limit.",
                "Pit limiter! You're over the limit.",
            ),
            "pit.serve" to listOf(
                "You have a penalty to serve. Come into the pits and stop in your box.",
                "Serve the penalty this lap, box.",
            ),

            // ---------- weather ----------
            "wx.rain.soon" to listOf(
                "Rain forecast in about {min} minutes, {pct} percent. Start thinking about intermediates.",
                "{pct} percent chance of rain in {min} minutes. Be ready for a stop.",
                "Forecast shows rain in {min} minutes, {pct} percent. We may need inters.",
            ),
            "wx.rain.now" to listOf(
                "It's raining. Be careful on the white lines and the kerbs.",
                "Rain has started. Brake earlier, smooth hands.",
                "Wet track now. Consider intermediates.",
            ),
            "wx.dry" to listOf(
                "The rain has stopped, the track will come back quickly.",
                "Dry again. Track will dry, slicks soon.",
            ),
            "wx.track" to listOf(
                "Track temperature is {temp} now, down from {prev}. Expect less tyre wear and less grip.",
                "Track temperature rose to {temp}. Watch tyre temperatures.",
            ),

            // ---------- flags and incidents ----------
            "sc.deployed" to listOf(
                "Safety car, safety car! Slow right down and hold positive delta!",
                "Safety car deployed! Stay on the delta, watch for debris.",
            ),
            "vsc" to listOf(
                "Virtual safety car! Keep that delta positive!",
                "VSC deployed! Watch your dash and stay above the delta.",
            ),
            "sc.green" to listOf(
                "Green flag! Track is clear — go, go, go!",
                "Restart! Watch the cold tyres and get on the power!",
                "Green flag, we're racing again — send it!",
            ),
            "flag.yellow" to listOf(
                "Yellow flag ahead — stay sharp, no overtaking.",
                "Yellows in this sector, keep your eyes up for slow cars.",
            ),
            "flag.blue" to listOf(
                "Blue flag, faster car coming through — let them by safely.",
                "Blue flag — don't lose time fighting, let him past on the straight.",
            ),
            "pen.new" to listOf(
                "Stewards hit us with a {sec} second time penalty. Heads down, we'll pull that gap back!",
                "We've got a {sec} second penalty. Keep it spotless from here and push!",
            ),
            "pen.dt" to listOf(
                "Stewards gave us a drive-through penalty. Stay focused, we'll serve it inside the window.",
                "Drive-through penalty from race control. Keep pushing until we call you in.",
            ),
            "pen.sg" to listOf(
                "Stop-go penalty from the stewards. Box within the window to serve it.",
                "We've picked up a stop-go penalty. Stay calm, keep the pace up.",
            ),
            "pen.grid" to listOf(
                "Stewards handed down a grid penalty.",
                "Noted — we've got a grid penalty from race control.",
            ),
            "pen.dsq" to listOf(
                "Black flag — we've been disqualified.",
                "Disqualification from race control, bring the car back in.",
            ),
            "warn.n" to listOf(
                "Just a warning — {n} for track limits now, no time penalty. Keep a wheel inside the white line!",
                "Track limits warning number {n}. No penalty yet, just give yourself a margin on exit!",
            ),
            "warn.tracklimit" to listOf(
                "Careful, track limits warning — no penalty, just stay inside the white lines!",
                "Stewards gave a track-limits warning. Clean it up at exit so it doesn't turn into a penalty.",
            ),
            "warn.contact" to listOf(
                "Stewards noted the touch — just a warning, no time penalty. Keep racing!",
                "Small contact, stewards issued a warning only — no penalty. Focus forward!",
            ),
            "warn.many" to listOf(
                "Heads up, that's {n} track-limit warnings! One more and it's a penalty — keep it tidy!",
                "{n} warnings now! We're right on the limit, stay off the exit kerbs!",
            ),
            "dmg.wing" to listOf(
                "Front wing's taken a knock, {pct} percent damage! Expect understeer in the high-speed corners.",
                "Wing damage at {pct} percent! You'll feel less front bite, adjust your entry speed.",
            ),
            "dmg.floor" to listOf(
                "Floor's at {pct} percent damage — watch the kerbs so we don't lose any more downforce!",
                "We've got {pct} percent floor damage, rear grip will feel a bit lighter.",
            ),
            "dmg.engine" to listOf(
                "Power unit damage at {pct} percent! Short-shift a touch and mind the temps.",
                "Engine's showing {pct} percent damage — keep the mixture sensible and nurse it.",
            ),
            "dmg.gearbox" to listOf(
                "Gearbox wear is getting high at {pct} percent — smooth shifts, don't bang the kerbs.",
                "Gearbox is at {pct} percent. Be clean on the downshifts.",
            ),
            "dmg.aero" to listOf(
                "Careful, we've got an aero flap fault — downforce and straight-line drag will be affected.",
                "Aero system fault detected! Watch your braking stability.",
            ),
            "coll" to listOf(
                "Whoa, contact! Checking all systems — wings, floor and tyres now. Keep it steady!",
                "Big touch there! Checking the car data for damage, stay sharp!",
            ),
            "ftlp.me" to listOf(
                "FASTEST LAP! Purple on the timing screen — mega effort!",
                "That's the fastest lap of the whole race! Brilliant driving!",
            ),
            "rtmt" to listOf(
                "{name} is out of the race! One less car ahead of us!",
                "Yellows briefly — {name} has retired from the session.",
            ),
            "oven" to listOf("Overtake mode is active! Go get 'em!", "Race control enabled Overtake mode — deploy when ready!"),
            "drse" to listOf("DRS is enabled! Hunt them down!", "DRS is live, use it on the straights!"),

            // ---------- qualifying ----------
            "quali.push" to listOf(
                "Tyres are right in the sweet spot — push lap now, send it!",
                "Green light! This is the flyer, give it everything!",
                "Track is clear, tyres are ready — go, go, go!",
            ),
            "quali.inlap" to listOf(
                "Cool-down lap now, bring the brakes and tyres gently back.",
                "Great effort! Take it steady on the in-lap.",
            ),

            // ---------- answers to the driver ----------
            "ans.tyres" to listOf(
                "Tyres: front-left {fl} percent, front-right {fr}, rear-left {rl}, rear-right {rr}. {comp}s, {age} laps old. {tail}",
                "Wear is {fl} front-left, {fr} front-right, {rl} rear-left, {rr} rear-right on the {comp}s, {age} laps. {tail}",
            ),
            "ans.tyre.life" to listOf(
                "About {laps} laps until the tyres hit seventy percent, at {rate} percent a lap. {tail}",
                "Roughly {laps} more laps in them before the cliff. {tail}",
            ),
            "ans.tyre.nodata" to listOf(
                "I don't have enough laps on these tyres to give a rate yet. Worst tyre is at {wear} percent.",
                "Not enough data yet to predict, give me a couple more laps. Worst tyre {wear} percent.",
            ),
            "ans.fuel" to listOf(
                "Fuel for {laps} laps, we need {need}. {tail}",
                "{tank} kilos in the tank, enough for {laps} laps with {need} to go. {tail}",
            ),
            "ans.gap.ahead" to listOf(
                "{name} is {gap} ahead. {tail}",
                "Gap to {name} ahead is {gap}. {tail}",
            ),
            "ans.gap.behind" to listOf(
                "{name} is {gap} behind you. {tail}",
                "Gap to {name} behind is {gap}. {tail}",
            ),
            "ans.gap.none" to listOf("There's nobody there.", "Nobody in that direction."),
            "ans.position" to listOf(
                "You're P{pos}, lap {lap} of {laps}. {tail}",
                "P{pos} on lap {lap} of {laps}. {tail}",
            ),
            "ans.lap" to listOf(
                "Last lap {last}, best {best}. {tail}",
                "{last} last time round, best is {best}. {tail}",
            ),
            "ans.sectors" to listOf(
                "Your best sectors are {s1}, {s2}, {s3}, optimal lap {opt}. {tail}",
            ),
            "ans.delta" to listOf(
                "You're {delta} against your best lap, predicted lap {pred}.",
                "Delta is {delta}, on for a {pred}.",
            ),
            "ans.delta.none" to listOf("I need a reference lap first, finish one clean lap."),
            "ans.pit.yes" to listOf(
                "Yes, box. Worst tyre is {wear} percent and stopping gains about {gain} seconds. You'd rejoin P{pos}.",
                "Box this lap. Tyres at {wear} percent. Rejoin P{pos}.",
            ),
            "ans.pit.no" to listOf(
                "Not yet. Worst tyre is {wear} percent, stopping only nets {gain} seconds. Stay out.",
                "Stay out. Tyres are at {wear} percent and the stop doesn't pay yet.",
            ),
            "ans.pit.maybe" to listOf(
                "Tyres are at {wear} percent. I can't call the stop on numbers yet, ask me again in a lap or two.",
            ),
            "ans.rejoin" to listOf(
                "If you box now you rejoin P{pos}, {gap} behind {name}. Pit loss estimate is {loss} seconds.",
                "Pit now and it's P{pos}, with {name} {gap} ahead. We assume {loss} seconds for the stop.",
            ),
            "ans.rejoin.none" to listOf("I can only predict the rejoin in a race."),
            "ans.weather" to listOf(
                "{now}. Track {track} degrees, air {air}. {tail}",
            ),
            "ans.damage" to listOf(
                "Front wings {fl} and {fr} percent, rear wing {rw}, floor {floor}, engine {eng}. {tail}",
            ),
            "ans.energy" to listOf(
                "Battery {pct} percent, mode {mode}. {tail}",
            ),
            "ans.improve" to listOf(
                "Biggest thing: {tail}",
                "Where you can find time: {tail}",
            ),
            "ans.improve.none" to listOf(
                "I need a few more clean laps to see a pattern. Keep going, I'm watching.",
                "Give me two or three laps and I'll tell you exactly what to work on.",
            ),
            "ans.corners" to listOf(
                "Biggest loss on the last lap: {tail}",
            ),
            "ans.brakes" to listOf(
                "Brakes: {temp} degrees on the hottest disc. {tail}",
            ),
            "ans.penalty" to listOf(
                "Penalties: {sec} seconds, {warn} track-limit warnings. {tail}",
            ),
            "ans.laps.left" to listOf(
                "{n} laps to go. {tail}",
            ),
            "ans.sc" to listOf(
                "{state}. {tail}",
            ),
            "ans.radio" to listOf(
                "Loud and clear.",
                "Reading you, all good.",
                "Copy, I hear you.",
            ),
            "ans.thanks" to listOf(
                "Anytime. Eyes on the road.",
                "That's what I'm here for.",
                "No problem, keep pushing.",
            ),
            "ans.rival" to listOf(
                "{name} is P{pos}, {gap} {where} you. {tail}",
            ),
            "ans.unknown" to listOf(
                "I didn't catch that. Ask about tyres, fuel, gaps, pit stop, weather, damage or how to go faster.",
                "Say again? I can cover tyres, fuel, gaps, laps, pit strategy, weather and your driving.",
            ),
        )
    }
}
