package com.vow.app.lock

/**
 * Picks the line SANKALP shows on its lock page, Zomato-style: it changes with the app you
 * tried to open, the time of day, what your goal is about, how far into the 30 days you are,
 * and how many tasks are left. Every line exists in English and Hinglish.
 *
 * Pure Kotlin, no Android types, so it is fully unit-tested. The lines are original SANKALP
 * copy, not quotes from real people, so nothing is misattributed.
 */
object QuoteEngine {

    enum class AppKind { SOCIAL, VIDEO, GAME, OTHER }
    enum class TimeSlot { MORNING, AFTERNOON, EVENING, NIGHT, LATE_NIGHT }
    enum class Interest { CODING, EXAM, FITNESS, BUSINESS, GENERAL }
    enum class Lang { ENGLISH, HINGLISH }

    data class Context(
        val appLabel: String,
        val appPackage: String,
        val hour: Int,
        val dayNumber: Int,
        val tasksLeft: Int,
        val goal: String,
    )

    data class Line(val title: String, val body: String)

    data class Quote(val emoji: String, val english: Line, val hinglish: Line) {
        fun line(lang: Lang): Line = if (lang == Lang.ENGLISH) english else hinglish
    }

    private val SOCIAL = setOf(
        "com.instagram.android", "com.facebook.katana", "com.facebook.lite", "com.snapchat.android",
        "com.twitter.android", "in.mohalla.sharechat", "com.whatsapp", "org.telegram.messenger",
        "com.pinterest", "com.reddit.frontpage", "com.linkedin.android", "com.instagram.barcelona",
    )
    private val VIDEO = setOf(
        "com.google.android.youtube", "in.mohalla.video", "com.eterno.shortvideos", "com.netflix.mediaclient",
        "com.amazon.avod.thirdpartyclient", "in.startv.hotstar", "com.jio.media.ondemand", "com.mxtech.videoplayer.ad",
        "story.tv.drama.reels", "com.graymatrix.did", "app.mooviplay.app",
    )
    private val GAME_HINTS = listOf("game", "games", "ludo", "garena", "kiloo", "king.", "supercell", "pubg", "chess", "puzzle")

    fun appKind(pkg: String): AppKind = when {
        pkg in SOCIAL -> AppKind.SOCIAL
        pkg in VIDEO -> AppKind.VIDEO
        GAME_HINTS.any { it in pkg.lowercase() } -> AppKind.GAME
        else -> AppKind.OTHER
    }

    fun timeSlot(hour: Int): TimeSlot = when (hour) {
        in 5..11 -> TimeSlot.MORNING
        in 12..16 -> TimeSlot.AFTERNOON
        in 17..20 -> TimeSlot.EVENING
        in 21..23 -> TimeSlot.NIGHT
        else -> TimeSlot.LATE_NIGHT
    }

    private val INTEREST_WORDS = linkedMapOf(
        Interest.CODING to listOf(
            "code", "coding", "dev", "developer", "fullstack", "full stack", "frontend", "backend", "app", "software",
            "dsa", "leetcode", "react", "android", "python", "java", "web", "project", "programming",
        ),
        Interest.EXAM to listOf(
            "exam", "jee", "neet", "upsc", "ssc", "gate", "cat", "board", "study", "padhai", "rank", "mock", "syllabus",
            "ca ", "clat", "nda", "bank",
        ),
        Interest.FITNESS to listOf("gym", "fit", "fitness", "weight", "workout", "run", "abs", "muscle", "diet", "yoga"),
        Interest.BUSINESS to listOf("business", "startup", "sales", "client", "revenue", "money", "earn", "brand", "freelanc"),
    )

    fun interest(goal: String): Interest {
        val g = " ${goal.lowercase()} "
        return INTEREST_WORDS.entries.firstOrNull { (_, words) -> words.any { it in g } }?.key ?: Interest.GENERAL
    }

    /**
     * Best match for [ctx]: every line scores points for each condition it matches (app kind,
     * time, interest) and is ruled out if it names a condition that does not hold. Among the
     * top-scoring lines, [rotation] picks one, so repeated opens do not show the same line.
     */
    fun pick(ctx: Context, rotation: Int): Quote {
        val kind = appKind(ctx.appPackage)
        val slot = timeSlot(ctx.hour)
        val topic = interest(ctx.goal)
        val scored = TEMPLATES.mapNotNull { t ->
            if (t.app != null && t.app != kind) return@mapNotNull null
            if (t.time != null && t.time != slot) return@mapNotNull null
            if (t.interest != null && t.interest != topic) return@mapNotNull null
            if (t.needsTasksLeft && ctx.tasksLeft <= 0) return@mapNotNull null
            val score = (if (t.app != null) 2 else 0) + (if (t.interest != null) 2 else 0) + (if (t.time != null) 1 else 0)
            t to score
        }
        val best = scored.maxOf { it.second }
        // Keep a few near-best lines in the pool so repeated opens rotate instead of repeating.
        val pool = scored.filter { it.second >= best - 2 }.map { it.first }
        val chosen = pool[Math.floorMod(rotation, pool.size)]
        return chosen.render(ctx, topic)
    }

    private class Template(
        val emoji: String,
        val enTitle: String,
        val enBody: String,
        val hiTitle: String,
        val hiBody: String,
        val app: AppKind? = null,
        val time: TimeSlot? = null,
        val interest: Interest? = null,
        val needsTasksLeft: Boolean = false,
    ) {
        fun render(ctx: Context, topic: Interest): Quote {
            fun fill(s: String, english: Boolean) = s
                .replace("{app}", ctx.appLabel)
                .replace("{goal}", ctx.goal.trim().ifBlank { goalWord(topic, english) })
                .replace("{tasks}", tasksText(ctx.tasksLeft, english = true))
                .replace("{kaam}", tasksText(ctx.tasksLeft, english = false))
                .replace("{day}", ctx.dayNumber.toString())
                .replace("{left}", (30 - ctx.dayNumber).coerceAtLeast(0).toString())
            return Quote(
                emoji,
                Line(fill(enTitle, true), fill(enBody, true)),
                Line(fill(hiTitle, false), fill(hiBody, false)),
            )
        }
    }

    private fun tasksText(n: Int, english: Boolean): String = when {
        english && n == 1 -> "1 task"
        english -> "$n tasks"
        n == 1 -> "bas 1 kaam"
        else -> "$n kaam"
    }

    private fun goalWord(topic: Interest, english: Boolean): String = when (topic) {
        Interest.CODING -> if (english) "your code" else "tera code"
        Interest.EXAM -> if (english) "your exam" else "tera exam"
        Interest.FITNESS -> if (english) "your body" else "teri body"
        Interest.BUSINESS -> if (english) "your business" else "tera business"
        Interest.GENERAL -> if (english) "your goal" else "tera goal"
    }

    private val TEMPLATES: List<Template> = listOf(
        // ── Social apps ───────────────────────────────────────────────
        Template(
            "📵", "{app} will still be there tonight.", "Today's {tasks} won't do themselves. The feed can wait, your goal can't.",
            "{app} raat ko bhi wahin milega.", "Aaj ke {kaam} khud nahi honge. Feed ruk sakti hai, goal nahi.",
            app = AppKind.SOCIAL, needsTasksLeft = true,
        ),
        Template(
            "🪞", "Everyone you're about to scroll past is building something.", "Close {app}. Build yours first.",
            "Jinki reels dekhne ja raha hai, woh khud kuch bana rahe hain.", "{app} band kar. Pehle apna bana.",
            app = AppKind.SOCIAL,
        ),
        Template(
            "🧠", "One reel turns into forty minutes.", "You know this. That's why you made the sankalp.",
            "Ek reel kab 40 minute ban jaati hai, pata bhi nahi chalta.", "Tujhe pata hai. Isiliye toh sankalp liya tha.",
            app = AppKind.SOCIAL,
        ),
        Template(
            "👀", "Likes fade by tomorrow. Skills don't.", "{tasks} between you and {app}. Go get them.",
            "Likes kal tak bhool jaayenge, skills nahi.", "{app} aur tere beech bas {kaam} hai. Jaa, khatam kar.",
            app = AppKind.SOCIAL, needsTasksLeft = true,
        ),
        Template(
            "🌅", "Don't hand your best hours to {app}.", "Mornings are for {goal}. Scroll later, if you still want to.",
            "Subah ke best ghante {app} ko mat de.", "Subah {goal} ke liye hai. Scroll baad mein, agar mann ho toh.",
            app = AppKind.SOCIAL, time = TimeSlot.MORNING,
        ),
        Template(
            "🌙", "11pm scrolling steals tomorrow's energy.", "Sleep now, win the morning. {app} isn't going anywhere.",
            "Raat ka scroll kal ki energy kha jaata hai.", "Abhi so ja, subah jeet. {app} kahin nahi bhaag raha.",
            app = AppKind.SOCIAL, time = TimeSlot.NIGHT,
        ),
        Template(
            "🦉", "Nothing good on {app} at this hour.", "Put the phone down. Day {day} needs you awake tomorrow.",
            "Is time {app} pe kuch kaam ka nahi milega.", "Phone rakh de. Day {day} ko kal tu fresh chahiye.",
            app = AppKind.SOCIAL, time = TimeSlot.LATE_NIGHT,
        ),
        Template(
            "💻", "Stories can wait. Your commits can't.", "Push one commit, then scroll if you still care.",
            "Stories ruk sakti hain, tere commits nahi.", "Ek commit push kar, phir scroll kar agar mann ho.",
            app = AppKind.SOCIAL, interest = Interest.CODING,
        ),
        Template(
            "📚", "Your rank isn't on {app}.", "It's in the chapter you were about to skip.",
            "Teri rank {app} pe nahi milegi.", "Woh us chapter mein hai jo tu skip karne wala tha.",
            app = AppKind.SOCIAL, interest = Interest.EXAM,
        ),
        Template(
            "💪", "Scrolling fitness reels isn't a workout.", "Do your own set. Then watch theirs.",
            "Gym reels dekhna workout nahi hai.", "Pehle apna set laga. Phir unka dekh.",
            app = AppKind.SOCIAL, interest = Interest.FITNESS,
        ),
        Template(
            "📈", "Your customers aren't scrolling your feed yet.", "Build the thing they'd stop scrolling for.",
            "Tere customers abhi teri feed nahi dekh rahe.", "Woh cheez bana jiske liye woh scroll rok dein.",
            app = AppKind.SOCIAL, interest = Interest.BUSINESS,
        ),

        // ── Video apps ────────────────────────────────────────────────
        Template(
            "🎬", "Watching others win is not winning.", "Day {day} of 30. Write your own episode today.",
            "Doosron ko jeet-te dekhna jeetna nahi hai.", "30 mein se Day {day}. Aaj apna episode likh.",
            app = AppKind.VIDEO,
        ),
        Template(
            "⏳", "\"Just one video\" is how the evening disappears.", "Finish {tasks}, then watch guilt-free.",
            "\"Bas ek video\" se hi poori shaam gaayab hoti hai.", "Pehle {kaam} khatam kar, phir bina guilt ke dekh.",
            app = AppKind.VIDEO, needsTasksLeft = true,
        ),
        Template(
            "🧑‍💻", "Tutorials feel like progress. Building is progress.", "Close the video. Open your editor.",
            "Tutorial dekhna progress jaisa lagta hai. Banana asli progress hai.", "Video band kar. Editor khol.",
            app = AppKind.VIDEO, interest = Interest.CODING,
        ),
        Template(
            "📝", "Lectures at 2x still need you at 1x.", "Solve the questions. That's where marks come from.",
            "Lecture 2x pe chale, padhna tujhe 1x pe hi padega.", "Questions solve kar. Marks wahin se aate hain.",
            app = AppKind.VIDEO, interest = Interest.EXAM,
        ),
        Template(
            "🍿", "The series will end. Your 30 days won't wait.", "{left} days left in your sankalp. Use today.",
            "Series khatam ho jaayegi, tere 30 din ruk nahi jaayenge.", "Sankalp ke {left} din bache hain. Aaj ka din use kar.",
            app = AppKind.VIDEO, time = TimeSlot.EVENING,
        ),

        // ── Games ─────────────────────────────────────────────────────
        Template(
            "🎮", "Level up in real life first.", "{tasks} left. That's today's boss fight.",
            "Pehle real life mein level up kar.", "{kaam} bacha hai. Aaj ka boss fight wahi hai.",
            app = AppKind.GAME, needsTasksLeft = true,
        ),
        Template(
            "🏆", "Ranked matches reset. Your streak doesn't have to.", "Protect day {day}. Play after you win it.",
            "Ranked match reset ho jaate hain, tera streak nahi hona chahiye.", "Day {day} bacha. Jeet ke phir khel.",
            app = AppKind.GAME,
        ),

        // ── Any app, by time of day ───────────────────────────────────
        Template(
            "☀️", "Win the morning, win the day.", "The first hour decides the rest. Spend it on {goal}.",
            "Subah jeeti, din jeeta.", "Pehla ghanta baaki din decide karta hai. Use {goal} pe laga.",
            time = TimeSlot.MORNING,
        ),
        Template(
            "🔋", "The afternoon slump is real.", "Don't feed it with a feed. Knock out one task instead.",
            "Dopahar ki susti real hai.", "Usse feed se mat bhar. Ek task khatam kar de.",
            time = TimeSlot.AFTERNOON,
        ),
        Template(
            "🌆", "The day isn't over yet.", "{tasks} left. Close today strong.",
            "Din abhi khatam nahi hua.", "{kaam} bacha hai. Aaj ko strong finish de.",
            time = TimeSlot.EVENING, needsTasksLeft = true,
        ),
        Template(
            "😴", "Tired brains scroll. Rested brains build.", "Sleep is part of the plan. Go to bed.",
            "Thaka dimaag scroll karta hai, fresh dimaag kuch banata hai.", "Neend bhi plan ka hissa hai. So ja.",
            time = TimeSlot.LATE_NIGHT,
        ),

        // ── Any app, by interest ──────────────────────────────────────
        Template(
            "🚀", "{goal} won't build itself.", "Every bug you fix today is one less tomorrow.",
            "{goal} apne aap nahi banega.", "Aaj jo bug fix karega, kal woh nahi aayega.",
            interest = Interest.CODING,
        ),
        Template(
            "🎯", "Every question you solve today is one less surprise in the exam.", "Back to the desk.",
            "Aaj jo question solve karega, exam mein woh surprise nahi dega.", "Wapas desk pe chal.",
            interest = Interest.EXAM,
        ),
        Template(
            "🔥", "Discipline is doing it when you don't feel like it.", "You promised yourself 30 days. This is one of them.",
            "Discipline matlab mann na ho tab bhi karna.", "Tune khud se 30 din ka vaada kiya tha. Yeh unme se ek hai.",
            interest = Interest.FITNESS,
        ),
        Template(
            "💰", "Nobody pays you to scroll.", "Do the work that pays. Then relax.",
            "Scroll karne ke koi paise nahi deta.", "Woh kaam kar jo paisa laaye. Phir aaram kar.",
            interest = Interest.BUSINESS,
        ),

        // ── Anyone, any time ──────────────────────────────────────────
        Template(
            "🙏", "Remember why you started.", "Day {day}: your sankalp is \"{goal}\". Keep your word.",
            "Yaad kar, shuru kyun kiya tha.", "Day {day}: tera sankalp hai \"{goal}\". Apni baat rakh.",
        ),
        Template(
            "✊", "Your 9am self made a promise.", "Don't let the bored version of you break it.",
            "Subah wale tune ek vaada kiya tha.", "Bore hone wale tu ko use todne mat de.",
        ),
        Template(
            "⚡", "Small wins, every day, for 30 days.", "{tasks} left today. That's all it takes.",
            "Roz chhoti jeet, 30 din tak.", "Aaj bas {kaam} bacha hai. Itna hi chahiye.",
            needsTasksLeft = true,
        ),
        Template(
            "🌱", "You're on day {day}. Most people quit by day 3.", "Be the one who doesn't.",
            "Tu Day {day} pe hai. Zyada log Day 3 tak chhod dete hain.", "Tu unme se mat ban.",
        ),
    )
}
