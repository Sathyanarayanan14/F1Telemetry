package com.f1pit.core

/** Offline glossary and track notes the engineer can quote when asked "what is ...?" or "tips for this track". */
object Knowledge {
    class Entry(val key: String, val aliases: List<String>, val text: String)

    val GLOSSARY: List<Entry> = listOf(
        Entry("drs", listOf("drs", "drag reduction"), "DRS opens the rear wing flap to cut drag. You can use it inside one second of the car ahead at the detection point, in a DRS zone."),
        Entry("overtake", listOf("overtake mode", "boost mode", "manual override", "override mode"), "In the 2026 rules the extra electrical boost is available when you are close behind another car. Use it on the straight to get alongside, not in the corners."),
        Entry("active aero", listOf("active aero", "straight mode", "aero mode", "x mode", "z mode"), "Active aero lets the wings flatten on the straights for less drag and closes them for downforce in the corners. Stay smooth on the steering when it switches."),
        Entry("undercut", listOf("undercut"), "An undercut means pitting before the car ahead so fresh tyres give you pace to jump him when he stops. It works when the tyres are old and the gap is small."),
        Entry("overcut", listOf("overcut"), "An overcut means staying out longer than the car ahead and using clear air and a lighter car to jump him after his stop. It works when the tyres still have life."),
        Entry("delta", listOf("delta", "live delta"), "Delta is how far ahead or behind your best lap you are at this point of the lap. Negative means you are quicker."),
        Entry("degradation", listOf("degradation", "deg", "tyre deg"), "Degradation is how much lap time the tyres lose each lap as they wear. High deg means the stint will be short."),
        Entry("cliff", listOf("cliff", "tyre cliff"), "The cliff is the point where tyre grip falls away suddenly instead of gradually. Pit before you reach it."),
        Entry("graining", listOf("graining", "grain"), "Graining is small rubber tears on the surface from sliding on a cold or overloaded tyre. It usually clears if you keep the slip down."),
        Entry("blistering", listOf("blistering", "blister"), "Blistering is heat damage inside the tyre from running too hot. Lift and coast, and take less steering lock."),
        Entry("marbles", listOf("marbles"), "Marbles are loose rubber pieces off the racing line. Going there costs grip, so only go there to pass."),
        Entry("dirty air", listOf("dirty air", "turbulence"), "Dirty air is the turbulent wake of the car ahead. It cuts your downforce, so you slide more and overheat the front tyres in following traffic."),
        Entry("slipstream", listOf("slipstream", "tow", "drafting"), "The slipstream is the low-pressure pocket behind a car. Sit in it on the straight to gain speed, then pull out to pass."),
        Entry("lift and coast", listOf("lift and coast", "lift & coast", "lico"), "Lift and coast means lifting off the throttle before the braking point and coasting. It saves fuel, cools the brakes and tyres, and costs about a tenth."),
        Entry("trail braking", listOf("trail braking", "trail brake"), "Trail braking is easing off the brake gradually as you turn in. It keeps the front loaded and rotates the car, but too much causes lock-ups."),
        Entry("brake bias", listOf("brake bias", "bias"), "Brake bias is how much braking force goes to the front. More forward is stable but locks the fronts, more rearward rotates the car but can lock the rears."),
        Entry("differential", listOf("differential", "diff"), "On-throttle differential sets how much the rear wheels are locked together on power. Higher is more traction but more understeer."),
        Entry("ers", listOf("ers", "battery", "energy store"), "ERS is the hybrid system. You harvest energy under braking and deploy it for extra power. Keep some in the battery for defence."),
        Entry("harvest", listOf("harvest", "harvesting", "regen"), "Harvesting means recovering electrical energy, mostly under braking, and storing it in the battery."),
        Entry("deploy", listOf("deploy", "deployment"), "Deployment is the electrical power added on top of the engine. The higher the deployment mode, the faster you drain the battery."),
        Entry("safety car", listOf("safety car"), "Under the safety car everyone follows at a set pace and gaps close up. Stops cost much less time, so it is often the cheapest moment to pit."),
        Entry("vsc", listOf("vsc", "virtual safety car"), "Under the virtual safety car you must stay above the delta time. It slows everyone but the gaps stay the same, and a stop is cheaper than usual."),
        Entry("pit loss", listOf("pit loss", "pit delta", "pit time loss"), "Pit loss is the total time a stop costs compared with staying out. It includes the pit lane speed limit and the stationary time."),
        Entry("pit window", listOf("pit window"), "The pit window is the range of laps in which stopping gives a good result, set by tyre life and the gaps you would rejoin into."),
        Entry("stint", listOf("stint"), "A stint is the run between two pit stops on one set of tyres."),
        Entry("lock-up", listOf("lock up", "lockup", "lock-up", "locking"), "A lock-up is a wheel stopping while the car is still moving. It flat-spots the tyre and is slower, so ease the pedal pressure sooner."),
        Entry("flat spot", listOf("flat spot", "flatspot"), "A flat spot is a worn patch on the tyre from a lock-up. It causes vibration and can end a stint early."),
        Entry("understeer", listOf("understeer"), "Understeer is the front pushing wide in the corner. Reduce entry speed, brake straighter, and be patient on the throttle."),
        Entry("oversteer", listOf("oversteer", "snap oversteer"), "Oversteer is the rear stepping out. Be smoother on the throttle on exit and avoid lifting suddenly mid-corner."),
        Entry("apex", listOf("apex", "clipping point"), "The apex is the point where you are closest to the inside of the corner. A late apex gives a better exit for the next straight."),
        Entry("track limits", listOf("track limits", "track limit"), "Track limits mean keeping at least part of the car inside the white line. Several warnings turn into a time penalty."),
        Entry("purple sector", listOf("purple sector", "purple", "green sector"), "Purple is the best time of anyone in the session, green is your personal best, and yellow is slower than your best."),
        Entry("optimal lap", listOf("optimal lap", "theoretical best", "ideal lap"), "The optimal lap is your best three sectors added together. It is the lap you could do if you put it all together."),
        Entry("tyre window", listOf("tyre window", "operating window", "tyre temperature", "tyre temps"), "Each compound has a temperature window where it grips best. Too cold gives no grip, too hot gives sliding and faster wear."),
        Entry("tyre pressure", listOf("tyre pressure", "pressures"), "Higher pressure heats the tyre and lowers rolling resistance, but cuts the contact patch. Lower pressure gives more grip and less heat but more wear on the edges."),
        Entry("compounds", listOf("compounds", "soft", "medium", "hard"), "Softs give the most grip and wear fastest, hards last longest and give the least grip, and mediums sit between. In a dry race you must use at least two different compounds."),
        Entry("inters", listOf("inters", "intermediates", "intermediate"), "Intermediates are for a damp or drying track. They overheat on a dry line and are slower than slicks once the track has dried."),
        Entry("wets", listOf("wets", "full wets", "wet tyres"), "Full wets are for heavy rain with standing water. They are much slower than inters once the water clears."),
        Entry("crossover", listOf("crossover", "cross over"), "The crossover is the lap when slicks become faster than inters on a drying track, or the other way round when rain arrives."),
        Entry("fuel mix", listOf("fuel mix", "mixture", "lean mix", "rich mix"), "Lean fuel mix saves fuel but costs power. Rich mix gives power but burns fuel faster. Use it to hit your fuel target."),
        Entry("parc", listOf("formation lap"), "The formation lap warms the tyres and brakes before the start. Weave a little and brake to build heat in the tyres."),
        Entry("blue flag", listOf("blue flag", "blue flags"), "A blue flag means a faster car is behind you and you are being lapped. Let him through at the next safe place."),
        Entry("yellow flag", listOf("yellow flag", "yellow flags"), "A yellow flag means danger on the track ahead. Slow down, do not overtake and be ready to stop."),
        Entry("flying lap", listOf("flying lap", "out lap", "in lap"), "In qualifying an out lap prepares the tyres, the flying lap is the timed lap, and the in lap cools them down on the way back."),
        Entry("q1", listOf("q1", "q2", "q3", "qualifying format"), "Qualifying runs in three parts. The slowest cars are knocked out in Q1 and Q2, and the rest fight for pole in Q3."),
        Entry("downforce", listOf("downforce", "drag"), "Downforce pushes the car into the track for corner grip but adds drag, which costs top speed. Setup is a trade-off between the two."),
        Entry("lapped", listOf("lapped", "lapping"), "A lapped car is a lap or more behind the leader. Lapped cars are required to let the leaders pass."),
        Entry("pole", listOf("pole position", "pole"), "Pole position is the fastest qualifier, starting from the front of the grid."),
        Entry("parc ferme", listOf("parc ferme"), "Parc ferme rules lock the car's setup after qualifying so you cannot change it before the race."),
    )

    private val ASKS = Regex("\\b(what is|what's|what does|what are|explain|meaning|mean|define|how does|how do|tell me about|why)\\b")

    /** Answer to "what is X?" style questions, or null when the question is not about a glossary term. */
    fun lookup(q: String): String? {
        val low = " " + q.lowercase().replace(Regex("[^a-z0-9&\\- ]"), " ").replace(Regex("\\s+"), " ") + " "
        if (!ASKS.containsMatchIn(low)) return null
        var best: Pair<Int, Entry>? = null
        for (e in GLOSSARY) for (a in e.aliases) {
            if (low.contains(" $a ") || low.contains(" ${a}s ")) {
                if (best == null || (a.length > best.first)) best = a.length to e
            }
        }
        return best?.second?.text
    }

    private val TRACKS: Map<String, String> = mapOf(
        "Melbourne" to "Albert Park is a fast park circuit with walls close to the track. Turn 1 and Turn 3 are the best overtaking places, and the last sector is quick and flowing.",
        "Shanghai" to "Shanghai's long back straight is the big overtaking spot at the end of a long left hander. The first corners wind tight and are hard on the front-left tyre.",
        "Sakhir" to "Bahrain is hard on the rear tyres and brakes. Turn 1, Turn 4 and Turn 10 are the main passing places, and the desert wind and dust change grip.",
        "Catalunya" to "Barcelona is a tyre-demanding track with a long main straight and a slow final chicane. Turn 1 is the main overtaking spot and the long Turn 3 is hard on the front-left.",
        "Monaco" to "Monaco is almost impossible to overtake on, so qualifying and track position decide the race. Stay off the walls and be smooth at the hairpin and through the tunnel.",
        "Montreal" to "Montreal rewards late braking on the heavy stops into the hairpin and the final chicane, with the Wall of Champions waiting if you cut it too fine. Brakes run hot.",
        "Silverstone" to "Silverstone is fast and flowing, with Copse, Maggotts and Becketts, and Stowe the key braking spot. Expect front tyre wear and changeable wind.",
        "Hungaroring" to "The Hungaroring is twisty and dusty, with a short straight and few overtaking chances. Clear air and tyre life matter more than outright pace.",
        "Spa" to "Spa is long and fast. Eau Rouge and Raidillon are flat out in the dry, the Kemmel straight is the main overtaking spot, and rain can fall on one part of the track only.",
        "Monza" to "Monza is the temple of speed: low downforce, hard braking for the chicanes and Parabolica, and the slipstream decides the passes. Be careful on the kerbs.",
        "Singapore" to "Singapore is hot, humid and tight, with walls everywhere. It is hard on brakes and on the driver, and a safety car is very likely.",
        "Suzuka" to "Suzuka has the Esses, Degner, Spoon and the fast 130R, all hard on the tyres. The last chicane is the main overtaking spot, and the front-left works hard.",
        "Abu Dhabi" to "Yas Marina has two long straights ending in heavy braking for Turn 6 and Turn 9. The track cools as the sun sets, which changes the tyre window.",
        "Austin" to "Austin starts with a steep uphill Turn 1, then a quick esses section, and the long back straight into the hairpin is the best passing place. The bumps are tough on the car.",
        "Interlagos" to "Interlagos runs anti-clockwise with a short lap. The Senna S and the Descida do Lago are the passing places, and rain often arrives quickly.",
        "Red Bull Ring" to "The Red Bull Ring has a very short lap with three heavy braking zones and DRS on two straights. Track limits and traffic matter, and the brakes get a rest.",
        "Mexico City" to "Mexico City is at high altitude, so the air is thin: less downforce, less cooling and more top speed. The long straight into Turn 1 is the main passing place.",
        "Baku" to "Baku has a very long straight and a tight old-town section with walls. Slipstream passes into Turn 1 and a late safety car are both common.",
        "Zandvoort" to "Zandvoort is narrow with banked corners at Turn 3 and the final corner. Overtaking is difficult, and track position and tyre life matter most.",
        "Imola" to "Imola is old-school, narrow and bumpy, with the Variante Alta and the Rivazza. Overtaking is limited, so qualifying position is valuable.",
        "Portimao" to "Portimao is a rollercoaster with blind crests and big elevation changes. Turn 1 is the main overtaking spot and the final corner leads on to a long straight.",
        "Jeddah" to "Jeddah is the fastest street circuit, with walls close on both sides and many flat-out corners. Safety cars are common, so keep your tyres in range.",
        "Miami" to "Miami's long back straight sets up the slow Turn 17 and the chicane at Turn 11 to 13. The surface gets hot and the tyres slide.",
        "Las Vegas" to "Las Vegas is cold at night with very long straights. Tyres struggle to get heat in, and the slipstream gives big passing moves into the heavy braking zones.",
        "Lusail" to "Lusail is fast and flowing with high tyre loads. Watch the kerbs and the tyre temperatures, and pace your stints carefully.",
        "Paul Ricard" to "Paul Ricard has the long Mistral straight and wide run-off areas. The track is smooth and rewards a stable car at high speed.",
        "Hockenheim" to "Hockenheim mixes long straights with a tight stadium section. The hairpin at the end of the straight is the best passing spot.",
        "Sochi" to "Sochi has a long run to Turn 2 with a strong slipstream. The surface is low grip and tyre wear is low, so a one-stop is common.",
        "Madrid" to "Madrid's Madring hybrid circuit blends fast street-style straights with a sweeping banked curve and heavy braking hairpins. Watch rear tyre temps on traction exits.",
        "Silverstone Reverse" to "Silverstone Reverse flips the classic layout: attack Maggotts and Becketts in reverse flow and manage front tyre load through Stowe.",
        "Austria Reverse" to "Austria Reverse runs anti-clockwise around the Red Bull Ring with heavy downhill braking zones and key slipstream runs.",
        "Zandvoort Reverse" to "Zandvoort Reverse flips the banked corners and narrow dune hairpins, rewarding late braking and clean traction exits.",
    )

    fun trackTip(track: String): String? = TRACKS[track]
}
