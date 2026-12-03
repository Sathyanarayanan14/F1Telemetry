package com.f1pit.core

import kotlin.math.exp
import kotlin.math.ln

enum class Intent {
    TYRES, TYRE_LIFE, FUEL, GAP_AHEAD, GAP_BEHIND, POSITION, LAP_TIME, SECTORS, DELTA, PIT_NOW, PIT_REJOIN,
    WEATHER, DAMAGE, ENERGY, IMPROVE, CORNERS, BRAKES, PENALTY, LAPS_LEFT, SAFETY_CAR, RADIO_CHECK, THANKS,
    PUSH_OR_SAVE, UNDERCUT, STAY_OUT, DEFEND, ATTACK, TYRE_MANAGE, FUEL_SAVE, ERS_PLAN, COMPOUND, RACE_PACE, STINT_PLAN,
    FASTEST_LAP, CONSISTENCY, TRACK_TIPS, KNOWLEDGE, UNKNOWN
}

/**
 * A small multinomial naive-Bayes text classifier. It is trained from labelled example questions
 * when the app starts (a few milliseconds), so it needs no network, no API and no model file.
 */
class IntentModel {
    private val classes = Intent.entries.filter { it != Intent.UNKNOWN }
    private val counts = HashMap<Intent, HashMap<String, Int>>()
    private val totals = HashMap<Intent, Int>()
    private val docs = HashMap<Intent, Int>()
    private val vocab = HashSet<String>()
    private var nDocs = 0

    fun train(data: List<Pair<Intent, String>>) {
        counts.clear(); totals.clear(); docs.clear(); vocab.clear(); nDocs = 0
        for ((intent, text) in data) {
            val toks = features(text)
            val m = counts.getOrPut(intent) { HashMap() }
            for (t in toks) { m[t] = (m[t] ?: 0) + 1; vocab += t }
            totals[intent] = (totals[intent] ?: 0) + toks.size
            docs[intent] = (docs[intent] ?: 0) + 1
            nDocs++
        }
    }

    /** Best intent and its probability. Below [minProb] the question is treated as unknown. */
    fun classify(text: String, minProb: Float = 0.42f): Pair<Intent, Float> {
        val toks = features(text).filter { it in vocab }
        if (toks.isEmpty() || nDocs == 0) return Intent.UNKNOWN to 0f
        val v = vocab.size.toDouble()
        val logp = HashMap<Intent, Double>()
        for (c in classes) {
            val m = counts[c] ?: continue
            var lp = ln((docs[c] ?: 1).toDouble() / nDocs)
            val tot = (totals[c] ?: 0).toDouble()
            for (t in toks) lp += ln(((m[t] ?: 0) + 0.3) / (tot + 0.3 * v))
            logp[c] = lp
        }
        val mx = logp.values.maxOrNull() ?: return Intent.UNKNOWN to 0f
        var z = 0.0
        for (x in logp.values) z += exp(x - mx)
        val best = logp.maxByOrNull { it.value }!!
        val prob = (1.0 / z).toFloat()
        return if (prob < minProb) Intent.UNKNOWN to prob else best.key to prob
    }

    companion object {
        private val STOP = setOf("a", "an", "the", "is", "are", "am", "it", "its", "to", "of", "for", "me", "i", "you", "please", "can", "could", "do", "does", "so", "now", "just", "that", "this", "be", "and", "my")

        fun features(text: String): List<String> {
            val words = text.lowercase().replace(Regex("[^a-z0-9 ]"), " ").split(' ').filter { it.isNotBlank() }
                .map { stem(it) }
            val uni = words.filter { it !in STOP }
            val bi = words.zipWithNext { a, b -> "${a}_$b" }
            return uni + bi
        }

        private fun stem(w: String): String = when {
            w == "tires" || w == "tyres" -> "tyre"
            w == "tire" -> "tyre"
            w == "rubber" -> "tyre"
            w.length > 4 && w.endsWith("ing") -> w.dropLast(3)
            w.length > 3 && w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
            else -> w
        }

        fun pretrained(): IntentModel = IntentModel().also { it.train(TRAINING) }

        val TRAINING: List<Pair<Intent, String>> = buildList {
            fun add(i: Intent, vararg s: String) = s.forEach { add(i to it) }
            add(Intent.TYRES, "how are my tyres", "how are the tires", "tyre wear", "what is the tyre condition", "how bad is the tyre wear",
                "check my tyres", "tyre status", "how worn are the tyres", "what's the wear on the tyres", "how are the fronts doing",
                "how are my rears", "tell me about the tyres", "tyre temperatures", "are the tyres ok", "how's the rubber holding up", "what are the tyres like")
            add(Intent.TYRE_LIFE, "how long will my tyres last", "how many laps left on these tyres", "when do the tyres fall off", "how long can I stay out on these tyres",
                "tyre life", "how much life is left in the tyres", "when is the tyre cliff", "how many more laps can the tyres do",
                "will the tyres last until the end", "how many laps can I do on this set", "how long until the tyres are gone", "how long can I push on these tyres",
                "how many laps do these tyres have left", "when will my tyres die", "tyre degradation rate", "how fast are the tyres degrading")
            add(Intent.FUEL, "how is the fuel", "how much fuel do I have", "fuel status", "do we have enough fuel", "am I on target with fuel", "what is the fuel situation",
                "fuel margin", "can I use the rich mix", "should I lean the mixture", "fuel left", "will the fuel last", "how much petrol is left", "fuel consumption",
                "do I need to save fuel", "fuel check", "fuel laps remaining")
            add(Intent.GAP_AHEAD, "what is the gap ahead", "gap to the car in front", "how far is the car ahead", "how far behind the car in front am I",
                "gap to the guy ahead", "how close is the car in front", "how far to the next car", "gap to next car", "what is the gap to the driver ahead",
                "distance to the car in front", "who is ahead of me", "how far to catch the car ahead", "how close am I to the car ahead",
                "who am I chasing", "gap to car ahead")
            add(Intent.GAP_BEHIND, "what is the gap behind", "gap to the car behind", "how far is the car behind", "how close is the car behind me", "who is behind me",
                "is anyone close behind", "gap to the guy behind", "how far back is the next car", "what is the gap to the driver behind", "who is chasing me",
                "is he catching me", "how close is the car on my tail", "gap to car behind", "distance to the car behind", "how far behind is the next driver", "who's on my gearbox")
            add(Intent.POSITION, "what position am I in", "where am I", "what place am I", "what's my position", "what position am I running", "am I on the podium",
                "which place are we in", "position check", "what is my race position", "what lap are we on", "how am I placed", "where are we running", "what's the order",
                "which position are we", "what lap is it", "am I in the points")
            add(Intent.LAP_TIME, "what was my last lap time", "how fast was that lap", "what is my best lap", "last lap", "my lap time", "what was the lap time",
                "how was that lap", "best lap time", "what was my fastest lap", "how quick was that lap", "lap times", "what time did I do", "was that a good lap",
                "what's my pace", "how's my pace", "how is the pace")
            add(Intent.SECTORS, "what are my sector times", "sector times", "best sectors", "optimal lap", "what is my theoretical best", "ideal lap time", "which sector am I slow in",
                "how are the sectors", "what's my best sector one", "sector breakdown", "purple sectors", "which sector is my weakest", "where am I slow, which sector",
                "what is my optimal lap")
            add(Intent.DELTA, "what is my delta", "am I up or down", "how am I doing against my best lap", "am I faster than my best", "what is the live delta", "delta to best lap",
                "am I ahead of my best lap", "am I up on my best", "am I on for a good lap", "is this a good lap", "what lap time am I on for", "predicted lap time", "how's this lap going")
            add(Intent.PIT_NOW, "should I box", "should I pit", "is it time to pit", "when should I pit", "do I stop now", "pit window", "should I come in", "box this lap",
                "when is the pit stop", "do we pit", "what is the strategy", "what's the plan for the stop", "should we stop now", "how long until I pit",
                "is the stop worth it", "pit strategy", "strategy")
            add(Intent.PIT_REJOIN, "where would I rejoin", "where do I come out if I pit", "what position will I be after the stop", "what happens if I pit now",
                "rejoin position", "who will I come out behind", "traffic after the stop", "how much do I lose in the pits", "what is the pit loss", "if I box where do I come out",
                "where would I come out", "will I lose places if I pit", "how many places do I lose in the pits", "pit loss time", "where do I rejoin after the pit stop")
            add(Intent.WEATHER, "what's the weather", "is it going to rain", "rain forecast", "weather forecast", "will it rain", "when is the rain coming", "do I need inters",
                "is the track drying", "track temperature", "what is the track temp", "air temperature", "should I switch to wets", "how is the weather looking", "any rain coming",
                "do we need intermediates", "is it raining")
            add(Intent.DAMAGE, "how is the car damage", "any damage", "damage report", "is my wing ok", "how bad is the damage", "what damage do I have", "is the car ok",
                "check the damage", "how is the front wing", "is the floor damaged", "engine wear", "how is the engine", "car health", "is anything broken", "wing damage")
            add(Intent.ENERGY, "how is the battery", "ers status", "how much energy do I have", "battery level", "can I use overtake mode", "is overtake mode available",
                "how is the energy", "do I have ers", "how's the deployment", "what ers mode should I use", "battery status", "do I have drs", "can I attack with the battery",
                "energy store", "is drs available", "how much battery is left")
            add(Intent.IMPROVE, "how can I go faster", "how can I improve", "what should I work on", "where am I slow", "give me some tips", "how do I get quicker",
                "what am I doing wrong", "help me improve", "coach me", "how can I be faster", "what should I focus on", "any advice", "how's my driving", "where can I find time",
                "what do I need to improve", "tips to improve my lap", "where am I losing time", "what's my biggest mistake", "how is my driving style")
            add(Intent.CORNERS, "which corner am I losing time", "worst corner", "where did I lose time that lap", "what corner is my weakest", "how was turn three", "how did I do in the last corner",
                "which turn is costing me the most", "corner by corner", "where am I losing time on track", "braking points", "how are my braking points",
                "which corner should I work on", "what turn do I lose most time", "how's my braking into the corners", "my best corner", "show me the corners")
            add(Intent.BRAKES, "how are the brakes", "brake temperatures", "are the brakes ok", "brake temp", "are my brakes overheating", "brake bias", "what brake bias should I run",
                "brakes too hot", "how hot are the brakes", "should I change the brake bias", "brake status", "are the brakes cold", "brake wear", "lock ups", "am I locking up")
            add(Intent.PENALTY, "do I have a penalty", "any penalties", "how many warnings do I have", "track limit warnings", "am I going to get a penalty", "penalty time",
                "how many track limits warnings", "do I have to serve a penalty", "what is my penalty", "do I need to serve a drive through", "stop go penalty", "am I in trouble with the stewards",
                "warnings", "how many warnings")
            add(Intent.LAPS_LEFT, "how many laps left", "how many laps to go", "laps remaining", "how long is the race", "when does the race end", "how many more laps",
                "how much time is left", "how far to the flag", "laps to the end", "how long is left in the session", "what lap is the end", "how many laps remain",
                "time remaining")
            add(Intent.SAFETY_CAR, "is there a safety car", "safety car status", "why is there a safety car", "is the safety car out", "is it a virtual safety car", "are we under yellow",
                "what is the flag", "is there a yellow flag", "any flags", "why are we slow", "is the race neutralised", "is there a red flag", "is the track green", "what flags are out",
                "is it a vsc", "when does the safety car come in")
            add(Intent.RADIO_CHECK, "radio check", "can you hear me", "are you there", "hello engineer", "hey", "hello", "do you read me", "testing", "engineer are you there", "check one two",
                "can you read me", "anybody there", "hi", "good morning", "ready")

            add(Intent.PUSH_OR_SAVE, "should I push", "should I push to catch him", "can I catch the car in front", "do I push or save the tyres", "should I close the gap", "should I try to catch the car ahead",
                "do I attack or save tyres", "is it worth pushing", "should I speed up", "should I back off", "push or manage", "should I push now", "can I catch him before the pit stop", "how hard should I push",
                "should I lessen the gap", "should I reduce the gap to the car ahead", "should I increase the gap", "is it worth chasing him")
            add(Intent.UNDERCUT, "can I undercut", "is the undercut on", "can I make the undercut", "should I undercut him", "undercut window", "can I jump him in the pits", "will an undercut work",
                "can I get him in the pit stop", "can we undercut", "is there an undercut", "should I pit to jump him", "does the overcut work", "overcut or undercut", "can I overcut him")
            add(Intent.STAY_OUT, "can I stay out", "should I stay out", "can I go longer", "can I extend the stint", "can I make it to the end on these tyres", "do I need to stop", "can I do without a stop",
                "is it ok to stay out", "can I stay out longer", "can we stay out", "will I make it without stopping", "can I go to the end", "stay out or box", "how long can I extend this stint")
            add(Intent.DEFEND, "should I defend", "should I let him by", "should I let him through", "how do I defend", "he is right behind me what do I do", "should I fight him", "defend or let him go",
                "can I hold him off", "is he going to pass me", "how do I hold him off", "should I cover the inside", "defend the position", "should I let the car behind pass", "who is attacking me")
            add(Intent.ATTACK, "can I overtake", "how do I overtake", "can I pass him", "how do I pass the car ahead", "can I attack", "is it time to attack", "can I get past", "how do I get past him",
                "should I attack now", "is the overtake possible", "can I use drs to pass", "how do I get him on the straight", "when should I attack", "can I get him at the next corner")
            add(Intent.TYRE_MANAGE, "how do I save the tyres", "how do I look after my tyres", "how can I manage the tyres", "tyre management tips", "how do I reduce tyre wear", "how can I make my tyres last",
                "how do I keep the tyres alive", "how do I stop the tyres overheating", "how do I stop graining", "how do I warm the tyres", "tyre saving tips", "what is wearing the tyres", "which tyre is the worst", "which corner is the front left")
            add(Intent.FUEL_SAVE, "how do I save fuel", "should I save fuel", "lift and coast", "do I need to lift and coast", "how do I save fuel in the race", "fuel saving tips", "can I use the rich mix",
                "should I lean the mixture", "do I need to lean off", "can I go rich", "am I using too much fuel", "how much fuel to save", "how much do I need to save", "fuel target")
            add(Intent.ERS_PLAN, "how should I use the ers", "ers plan", "where should I deploy", "when should I use the battery", "how much energy do I need to attack", "how much energy should I keep to defend",
                "how do I use the battery", "when do I harvest", "what mode should I use", "ers strategy for this lap", "how do I use overtake mode", "when should I use overtake", "how much battery should I save", "deployment plan")
            add(Intent.COMPOUND, "what tyre should I put on", "which tyre next", "what compound for the next stint", "which tyres should I take", "what tyres do I use next", "soft or medium", "should I go for hards",
                "what compound do I need", "do I need to change compound", "which compound next stop", "medium or hard next", "what tyre is best now", "what tyre should I use for the last stint", "tyre choice")
            add(Intent.RACE_PACE, "how is my pace compared to the others", "am I faster than the car ahead", "am I quicker than him", "how is the car behind's pace", "who is quicker", "pace compared to the car in front",
                "how is his pace", "is he faster than me", "are they faster than me", "pace comparison", "how am I doing against the others", "am I faster than the car behind", "compare my pace", "relative pace")
            add(Intent.STINT_PLAN, "what's the strategy", "how many stops", "how many stops do I need", "what is the plan", "stint plan", "what is the race plan", "how many more stops", "what's the plan for the stops",
                "how many pit stops left", "one stop or two", "strategy plan", "when are my stops", "give me the strategy", "plan the stops")
            add(Intent.FASTEST_LAP, "who has the fastest lap", "who has the purple lap", "what's the fastest lap", "who's fastest", "who set the fastest lap", "fastest lap of the race", "who has the best lap",
                "what is the benchmark lap", "who is the quickest", "what's the lap record in this race", "who holds the fastest lap", "fastest lap holder")
            add(Intent.CONSISTENCY, "am I consistent", "how consistent am I", "how consistent are my laps", "are my laps consistent", "lap consistency", "how steady is my pace", "is my pace stable",
                "how much do my lap times vary", "am I consistent enough", "how are my lap times varying")
            add(Intent.TRACK_TIPS, "give me tips for this track", "tips for this circuit", "where can I overtake here", "track tips", "where is the overtaking spot", "tell me about this track", "what should I know about this track",
                "where are the overtaking places", "any advice for this circuit", "circuit notes", "what's special about this track", "track notes", "where do I pass here", "how do I drive this track")
            add(Intent.THANKS, "thanks", "thank you", "cheers", "copy that", "understood", "okay thanks", "got it", "nice one", "good call", "great thanks", "will do", "perfect", "appreciate it",
                "ok", "roger")
        }
    }
}
