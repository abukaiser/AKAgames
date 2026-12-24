package com.akagames.app.games.hazari

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Every word Hazari shows, in English and Bangla. The app itself has no translation system, so
 * Hazari keeps its own here (picked in Hazari's settings); the rules engine holds no text at all.
 * The combination labels (TROY, COLOUR RUN …) and UP stay the same in both languages, as players
 * in Bangladesh call them.
 */
class HazariText(lang: HazariLanguage) {
    val bangla = lang == HazariLanguage.Bangla
    private fun t(en: String, bn: String) = if (bangla) bn else en

    /** Numbers in Bangla digits when the language is Bangla. */
    fun n(value: Number): String {
        val s = value.toString()
        if (!bangla) return s
        return buildString { s.forEach { ch -> append(if (ch in '0'..'9') "০১২৩৪৫৬৭৮৯"[ch - '0'] else ch) } }
    }

    // Titles and the mode screen
    val title = t("Hazari", "হাজারী")
    val subtitle = "হাজারী"
    val tagline = t(
        "The Bangladeshi card game: arrange 13 cards into 3 + 3 + 3 + 4 and be first to the target.",
        "বাংলাদেশের জনপ্রিয় তাসের খেলা: ১৩টি তাস ৩ + ৩ + ৩ + ৪ গ্রুপে সাজান, আর সবার আগে লক্ষ্যে পৌঁছান।",
    )
    val play = t("Play", "খেলুন")
    val playComputer = t("Play with Computer", "কম্পিউটারের সাথে খেলুন")
    val playFriends = t("Play with Friends", "বন্ধুদের সাথে খেলুন")
    val newGame = t("New Game", "নতুন খেলা")
    val resumeGame = t("Resume Game", "খেলা চালিয়ে যান")
    val howToPlay = t("How to play", "খেলার নিয়ম")
    val gameRules = t("Game Rules", "বিস্তারিত নিয়ম")
    val settings = t("Settings", "সেটিংস")
    val back = t("Back", "ফিরে যান")
    val done = t("Done", "ঠিক আছে")
    val cancel = t("Cancel", "বাতিল")
    val on = t("On", "চালু")
    val off = t("Off", "বন্ধ")

    // Setup
    val yourName = t("Your name", "আপনার নাম")
    val yourPicture = t("Your picture", "আপনার ছবি")
    val changePicture = t("Change your picture", "আপনার ছবি বদলান")
    val choosePhoto = t("Choose from gallery", "গ্যালারি থেকে বাছুন")
    val photoFailed = t("That photo couldn't be opened. Try another one.", "ছবিটি খোলা গেল না। অন্য একটি ছবি বাছুন।")
    val noPicture = t("No picture", "ছবি নেই")
    fun faceOf(name: String) = t("Face $name", "$name-এর মুখ")
    val you = t("You", "আপনি")
    val difficulty = t("Computer difficulty", "কম্পিউটারের দক্ষতা")
    fun level(l: HazariLevel) = when (l) {
        HazariLevel.Easy -> t("Easy", "সহজ")
        HazariLevel.Medium -> t("Medium", "মাঝারি")
        HazariLevel.Expert -> t("Expert", "দক্ষ")
    }
    fun levelNote(l: HazariLevel) = when (l) {
        HazariLevel.Easy -> t("Strongest group first, and the odd slip.", "সবচেয়ে শক্ত গ্রুপ আগে, মাঝে মাঝে ভুল করে।")
        HazariLevel.Medium -> t("Weighs every way to split its cards.", "তাস ভাগ করার সব উপায় বিচার করে।")
        HazariLevel.Expert -> t("Reads the odds of every round and learns from this match.", "প্রতি রাউন্ডের সম্ভাবনা হিসাব করে, এই ম্যাচ থেকে শেখে।")
    }
    val winningScore = t("Winning score", "জয়ের পয়েন্ট")
    val arrangeTime = t("Arrangement time", "সাজানোর সময়")
    fun seconds(s: Int) = if (s == 0) t("No limit", "সীমা নেই") else t("${s}s", "${n(s)} সে.")
    val soundEffects = t("Sound effects", "শব্দ")
    val volume = t("Volume", "ভলিউম")
    val vibration = t("Vibration", "কম্পন")
    val animationSpeed = t("Animation speed", "অ্যানিমেশনের গতি")
    fun speed(s: HazariSpeed) = when (s) {
        HazariSpeed.Slow -> t("Slow", "ধীর")
        HazariSpeed.Normal -> t("Normal", "স্বাভাবিক")
        HazariSpeed.Fast -> t("Fast", "দ্রুত")
        HazariSpeed.Off -> t("Off", "বন্ধ")
    }
    val startGame = t("Start game", "খেলা শুরু করুন")

    // Arranging
    val arrangeTitle = t("Arrange your cards", "আপনার তাস সাজান")
    fun group(i: Int) = t("Group ${i + 1}", "গ্রুপ ${n(i + 1)}")
    val yourCards = t("Your cards", "আপনার তাস")
    fun sortLabel(s: HazariSort) = when (s) {
        HazariSort.Rank -> t("By rank", "মান")
        HazariSort.Suit -> t("By suit", "রং")
    }
    val sort = t("Sort", "ক্রম")
    val auto = t("Auto", "অটো")
    val clear = t("Reset", "আবার")
    val undo = t("Undo", "ফেরত")
    val hint = t("Hint", "ইঙ্গিত")
    val up = "UP"
    fun stronger(stronger: Int, weaker: Int) = t(
        "${group(stronger)} is stronger than ${group(weaker)}. Each group must be weaker than or equal to the one before.",
        "${group(stronger)}, ${group(weaker)}-এর চেয়ে শক্তিশালী। প্রতিটি গ্রুপ আগেরটির সমান বা দুর্বল হতে হবে।",
    )
    val placeAll = t("Place all 13 cards: 3, 3, 3 and 4.", "১৩টি তাসই সাজান: ৩, ৩, ৩ ও ৪।")
    val ready = t("Ready! Press UP to lock your groups.", "প্রস্তুত! গ্রুপগুলো পাকা করতে UP চাপুন।")
    val tapHelp = t("Tap a card, then tap a group, or drag it there.", "একটি তাস ছুঁয়ে তারপর একটি গ্রুপ ছুঁয়ে দিন, অথবা টেনে নিন।")
    fun hintText(group: Int) = t("Hint: the glowing cards go in ${group(group)}.", "ইঙ্গিত: জ্বলজ্বলে তাসগুলো ${group(group)}-এ যাবে।")
    val hintNone = t("Your groups already match the suggestion.", "আপনার সাজানো প্রস্তাবের সাথে মিলে গেছে।")
    val timeLeft = t("Time left", "সময় বাকি")
    val thinking = t("Thinking…", "ভাবছে…")
    val arranging = t("Arranging…", "সাজাচ্ছে…")
    val readyShort = t("Ready", "প্রস্তুত")
    val waitingOthers = t("Locked. Waiting for the others…", "পাকা হয়েছে। অন্যদের জন্য অপেক্ষা…")
    val strongerArrow = t("strongest", "শক্তিশালী")
    val weakerArrow = t("weakest", "দুর্বল")

    // The table
    val round = t("Round", "রাউন্ড")
    fun roundOf(r: Int) = t("Round ${r + 1} of 4", "রাউন্ড ${n(r + 1)} / ${n(4)}")
    fun deal(d: Int) = t("Deal $d", "ডিল ${n(d)}")
    val dealer = t("Dealer", "ডিলার")
    val score = t("Score", "পয়েন্ট")
    val playButton = t("PLAY", "খেলুন")
    val yourTurn = t("Your turn: play your group.", "আপনার পালা: আপনার গ্রুপ খেলুন।")
    fun isPlaying(name: String) = t("$name is playing…", "$name খেলছে…")
    fun winsRound(name: String, round: Int, points: Int) = t("$name wins round ${round + 1} (+$points)", "$name রাউন্ড ${n(round + 1)} জিতেছে (+${n(points)})")
    fun youWinRound(round: Int, points: Int) = t("You win round ${round + 1} (+$points)", "আপনি রাউন্ড ${n(round + 1)} জিতেছেন (+${n(points)})")
    val scoreboard = t("Scoreboard", "স্কোরবোর্ড")
    val menu = t("Menu", "মেনু")
    fun cardsLeft(n: Int) = t("$n cards", "${n(n)} তাস")
    val winner = t("Winner", "বিজয়ী")
    val leading = t("Leading", "এগিয়ে")
    val history = t("Rounds this deal", "এই ডিলের রাউন্ড")
    val playedRounds = t("Played rounds", "খেলা হওয়া রাউন্ড")
    val noRoundsYet = t("No groups played yet this deal.", "এই ডিলে এখনও কোনো গ্রুপ খেলা হয়নি।")
    val viewRounds = t("See every group played", "সব গ্রুপ দেখুন")
    val thisDeal = t("This deal", "এই ডিল")
    val cardsNotKept = t("This deal was played before the app kept its cards.", "এই ডিলের তাস রাখা হয়নি, কারণ এটি অ্যাপের আগের সংস্করণে খেলা।")
    val inPlay = t("Being played", "খেলা চলছে")
    val led = t("led", "প্রথমে")
    val youTookIt = t("You took it", "আপনি নিয়েছেন")
    fun tookIt(name: String) = t("$name took it", "$name নিয়েছে")

    // Deal and match results
    fun dealResults(d: Int) = t("Deal $d results", "ডিল ${n(d)}-এর ফলাফল")
    val player = t("Player", "খেলোয়াড়")
    val dealPoints = t("Deal", "ডিল")
    val total = t("Total", "মোট")
    val nextDeal = t("Next deal", "পরের ডিল")
    val waitingHost = t("Waiting for the host to deal…", "হোস্ট ডিল করার অপেক্ষায়…")
    val all360 = t("All 360 points handed out", "৩৬০ পয়েন্টই বণ্টন হয়েছে")
    fun target(t0: Int) = t("Target $t0", "লক্ষ্য ${n(t0)}")
    fun winsMatch(name: String) = t("$name wins the match!", "$name ম্যাচ জিতেছে!")
    val youWinMatch = t("You win the match!", "আপনি ম্যাচ জিতেছেন!")
    val sharedVictory = t("Shared victory!", "যৌথ বিজয়!")
    fun sharedBy(names: String) = t("$names share the win with equal top scores.", "$names সমান সর্বোচ্চ পয়েন্টে যৌথভাবে জিতেছেন।")
    val finalScores = t("Final scores", "চূড়ান্ত পয়েন্ট")
    val dealsPlayed = t("Deals played", "খেলা ডিল")
    val pointsCollected = t("Points collected", "সংগৃহীত পয়েন্ট")
    val matchTime = t("Match time", "খেলার সময়")
    val playAgain = t("Play again", "আবার খেলুন")
    val backToGames = t("Back to games", "গেমসে ফিরে যান")
    fun duration(ms: Long): String {
        val min = ms / 60_000
        val sec = (ms / 1000) % 60
        return t("${min}m ${sec}s", "${n(min)} মি. ${n(sec)} সে.")
    }
    val matchesWon = t("Matches won", "জেতা ম্যাচ")

    // Menu and settings
    val resume = t("Resume", "চালিয়ে যান")
    val leave = t("Leave", "বের হন")
    val leaveConfirm = t("Leave the match? It is saved, so you can resume it later.", "ম্যাচ ছেড়ে যাবেন? এটি সংরক্ষিত থাকবে, পরে চালিয়ে যেতে পারবেন।")
    val newGameConfirm = t("Start a new match? The current one will be lost.", "নতুন ম্যাচ শুরু করবেন? বর্তমান ম্যাচটি মুছে যাবে।")
    val language = t("Language", "ভাষা")
    val tableTheme = t("Table theme", "টেবিলের থিম")
    val cardBack = t("Card back", "তাসের পিঠ")
    val cardStyle = t("Card style", "তাসের ধরন")
    val cardSorting = t("Card sorting", "তাস সাজানোর ক্রম")
    val autoArrangeHelp = t("Auto-arrange assistance", "স্বয়ংক্রিয় সাজানোর সাহায্য")
    val autoArrangeNote = t("Start each deal with suggested groups", "প্রতি ডিলে প্রস্তাবিত গ্রুপ দিয়ে শুরু")
    val hints = t("Hints", "ইঙ্গিত")
    val autoPlay = t("Play my groups automatically", "আমার গ্রুপ নিজে থেকে খেলুক")
    val music = t("Background music", "পটভূমির সংগীত")
    val musicNote = t("Not available in AKAgames", "AKAgames-এ নেই")
    val gameplay = t("Gameplay", "খেলা")

    // Custom Game Rules
    val customRules = t("Custom Game Rules", "কাস্টম খেলার নিয়ম")
    val customRulesNote = t(
        "These apply from your next new match. With friends, everyone plays by the host's rules.",
        "পরের নতুন ম্যাচ থেকে চালু হবে। বন্ধুদের সাথে খেললে সবাই হোস্টের নিয়মে খেলবে।",
    )
    val tieRule = t("Tie between equal groups", "সমান গ্রুপে টাই হলে")
    val tieLast = t("Last played wins", "শেষে খেলা জেতে")
    val tieFirst = t("First played wins", "আগে খেলা জেতে")
    val aceRun = t("A-2-3 run", "A-2-3 রান")
    val aceHigh = t("Second highest", "দ্বিতীয় সর্বোচ্চ")
    val aceLow = t("Lowest", "সবচেয়ে নিচে")
    val groupOrder = t("Group order", "গ্রুপের ক্রম")
    val strongestFirst = t("Strongest first", "শক্তিশালী আগে")
    val anyOrder = t("Any order", "যেকোনো ক্রম")
    val firstLeader = t("Who leads round 1", "রাউন্ড ১ কে শুরু করবে")
    val afterDealer = t("After the dealer", "ডিলারের পরের জন")
    val randomPlayer = t("Random player", "যেকোনো একজন")
    val direction = t("Direction of play", "খেলার দিক")
    val counterClockwise = t("Counter-clockwise", "ঘড়ির উল্টো দিকে")
    val clockwise = t("Clockwise", "ঘড়ির দিকে")
    val standardRules = t("Back to standard rules", "সাধারণ নিয়মে ফিরুন")
    val groupPriority = t("Group priority", "গ্রুপের অগ্রাধিকার")
    val groupPriorityNote = t(
        "Number 1 beats all the others. Use the arrows to move a group up or down. Applies from your next new match.",
        "১ নম্বর বাকি সবাইকে হারায়। তীর চেপে গ্রুপ উপরে বা নিচে নিন। পরের নতুন ম্যাচ থেকে চালু হবে।",
    )
    val standardOrder = t("Back to the standard order", "সাধারণ ক্রমে ফিরুন")
    fun moveUp(combo: String) = t("Move $combo up", "$combo উপরে নিন")
    fun moveDown(combo: String) = t("Move $combo down", "$combo নিচে নিন")

    /** What each combination is, in a few words. */
    fun comboNote(c: HazariCombo) = when (c) {
        HazariCombo.Troy -> t("Three of the same rank", "একই মানের তিনটি")
        HazariCombo.ColourRun -> t("Three in a row, same suit", "একই রঙের পরপর তিনটি")
        HazariCombo.Run -> t("Three in a row", "পরপর তিনটি")
        HazariCombo.Colour -> t("Three of the same suit", "একই রঙের তিনটি")
        HazariCombo.Pair -> t("Two of the same rank", "একই মানের দুটি")
        HazariCombo.Indi -> t("Anything else", "অন্য যেকোনো তাস")
    }
    val standardRulesShort = t("Standard rules", "সাধারণ নিয়ম")

    /** The rules that differ from the standard game, for a room's lobby. */
    fun houseRules(r: HazariRuleSet): String {
        if (r.standard) return standardRulesShort
        val parts = buildList {
            if (r.firstWinsTie) add("$tieRule: $tieFirst")
            if (r.lowAceRun) add("$aceRun: $aceLow")
            if (r.order != HazariRuleSet.STANDARD_ORDER) add("$groupPriority: " + r.order.joinToString(" > ") { comboLabel(it) })
            if (r.freeOrder) add("$groupOrder: $anyOrder")
            if (r.randomLeader) add("$firstLeader: $randomPlayer")
            if (r.clockwise) add("$direction: $clockwise")
        }
        return "${customRules}: " + parts.joinToString(" · ")
    }
    val look = t("Look", "দেখতে")
    val sound = t("Sound", "শব্দ")

    // Friends
    val friendsIntro = t(
        "Play on phones that are on the same Wi-Fi, or connected to one phone's hotspot. No internet is needed. Empty seats are played by the computer.",
        "একই ওয়াই-ফাই বা একটি ফোনের হটস্পটে যুক্ত ফোনগুলোতে খেলুন। ইন্টারনেট লাগে না। খালি আসনে কম্পিউটার খেলবে।",
    )
    val internetNote = t(
        "Playing over the internet from different places needs an online game server, which this version of AKAgames does not have.",
        "দূরে থেকে ইন্টারনেটে খেলতে অনলাইন গেম সার্ভার দরকার, যা AKAgames-এর এই সংস্করণে নেই।",
    )
    val hostRoom = t("Create private room", "প্রাইভেট রুম খুলুন")
    val joinRoom = t("Join a room", "রুমে যোগ দিন")
    val roomCode = t("Room code", "রুম কোড")
    val shareInvite = t("Share invitation", "আমন্ত্রণ পাঠান")
    fun inviteText(code: String, host: String) = t(
        "$host invites you to play Hazari in AKAgames. Join on the same Wi-Fi: open Hazari › Play with Friends › Join a room, and enter room code $code.",
        "$host আপনাকে AKAgames-এ হাজারী খেলতে ডাকছে। একই ওয়াই-ফাইতে থেকে হাজারী › বন্ধুদের সাথে খেলুন › রুমে যোগ দিন-এ গিয়ে রুম কোড $code দিন।",
    )
    val computer = t("Computer", "কম্পিউটার")
    val emptySeat = t("Empty seat", "খালি আসন")
    val connected = t("Connected", "সংযুক্ত")
    val disconnected = t("Reconnecting… computer is playing", "সংযোগ নেই… কম্পিউটার খেলছে")
    val host = t("Host", "হোস্ট")
    val onlyHostStarts = t("Waiting for the host to start the game…", "হোস্ট খেলা শুরু করার অপেক্ষায়…")
    val roomsNearby = t("Rooms nearby", "কাছের রুম")
    val searching = t("Looking for rooms on this Wi-Fi…", "এই ওয়াই-ফাইতে রুম খোঁজা হচ্ছে…")
    val enterCode = t("Room code (or address)", "রুম কোড (বা ঠিকানা)")
    val join = t("Join", "যোগ দিন")
    val connecting = t("Connecting…", "সংযোগ হচ্ছে…")
    val cantReach = t("Couldn't reach the room. Check that both phones are on the same Wi-Fi and the code is right.", "রুমে পৌঁছানো যায়নি। দুটি ফোন একই ওয়াই-ফাইতে আছে এবং কোড ঠিক আছে কিনা দেখুন।")
    val badCode = t("That room code isn't right.", "রুম কোডটি সঠিক নয়।")
    val noNetwork = t("This phone isn't on a Wi-Fi network or hotspot.", "এই ফোনটি কোনো ওয়াই-ফাই বা হটস্পটে নেই।")
    val leaveRoom = t("Leave room", "রুম ছাড়ুন")
    val closeRoom = t("Close room", "রুম বন্ধ করুন")
    val roomClosed = t("The room was closed.", "রুমটি বন্ধ হয়ে গেছে।")
    val lostConnection = t("Connection lost. Reconnecting…", "সংযোগ বিচ্ছিন্ন। আবার যুক্ত হচ্ছে…")
    val makeComputer = t("Computer", "কম্পিউটার")
    val removePlayer = t("Remove", "সরান")
    val players = t("Players", "খেলোয়াড়")
    val waitingPlayers = t("Friends who join take the empty seats.", "যারা যোগ দেবে তারা খালি আসনে বসবে।")
    val gameFull = t("This room is full.", "এই রুমে জায়গা নেই।")
    val gameStarted = t("This game has already started.", "এই খেলা শুরু হয়ে গেছে।")
    val updateNeeded = t("Both phones need the same version of AKAgames.", "দুই ফোনেই AKAgames-এর একই সংস্করণ দরকার।")
    val cantHost = t("Couldn't open a room on this phone. Check that Wi-Fi or the hotspot is on.", "এই ফোনে রুম খোলা যায়নি। ওয়াই-ফাই বা হটস্পট চালু আছে কিনা দেখুন।")
    val connectionGone = t("The connection to the room was lost.", "রুমের সাথে সংযোগ বিচ্ছিন্ন হয়ে গেছে।")
    val notAccepted = t("The room didn't accept this phone.", "রুমটি এই ফোনকে গ্রহণ করেনি।")
    val orTypeCode = t("Or type the room code shown on the host's phone", "অথবা হোস্টের ফোনে দেখানো রুম কোড লিখুন")
    val noRoomsYet = t("No rooms found yet. The host must create a room first.", "এখনো কোনো রুম পাওয়া যায়নি। আগে হোস্টকে রুম খুলতে হবে।")
    val codeHelp = t("Friends on the same Wi-Fi enter this code", "একই ওয়াই-ফাইয়ের বন্ধুরা এই কোড দেবে")
    val address = t("Address", "ঠিকানা")
    val noCodeYet = t("No Wi-Fi address yet. Turn on Wi-Fi or the hotspot, then create the room again.", "এখনো ওয়াই-ফাই ঠিকানা নেই। ওয়াই-ফাই বা হটস্পট চালু করে আবার রুম খুলুন।")
    val backToRooms = t("Back", "ফিরে যান")
    val yourSeat = t("You", "আপনি")
    val waitingFriend = t("Open for a friend, or the computer plays", "বন্ধুর জন্য খোলা, নইলে কম্পিউটার খেলবে")
    val sendAway = t("Replace with computer", "কম্পিউটার দিয়ে বদলান")
    val closeRoomConfirm = t("Close the room for everyone?", "সবার জন্য রুম বন্ধ করবেন?")
    val leaveRoomConfirm = t("Leave this room? The computer will take your seat.", "এই রুম ছেড়ে যাবেন? আপনার আসনে কম্পিউটার খেলবে।")

    /** The short How to Play guide. */
    val howTo: List<String> = if (bangla) listOf(
        "# এক নজরে",
        "চারজন খেলোয়াড়, ৫২টি তাস, প্রত্যেকে ১৩টি।",
        "আপনার ১৩টি তাস চারটি গ্রুপে সাজান: ৩ + ৩ + ৩ + ৪। প্রথম গ্রুপ সবচেয়ে শক্ত, প্রতিটি পরের গ্রুপ আগেরটির সমান বা দুর্বল।",
        "সাজানো শেষ হলে UP চাপুন। এরপর আর বদলানো যায় না।",
        "চার রাউন্ডে সবাই একে একে নিজের গ্রুপ খেলে। যার গ্রুপ সবচেয়ে শক্ত, সে ওই রাউন্ডের সব তাস নেয়।",
        "A, K, Q, J, 10 = ১০ পয়েন্ট; 9 থেকে 2 = ৫ পয়েন্ট। প্রতি ডিলে মোট ৩৬০ পয়েন্ট।",
        "প্রথমে যে ১০০০ (বা বেছে নেওয়া লক্ষ্য) পয়েন্টে পৌঁছায় সে জেতে।",
        "# সাজানোর কৌশল",
        "একটি তাস ছুঁয়ে তারপর একটি গ্রুপ ছুঁয়ে দিন, অথবা টেনে নিন। দুটি গ্রুপের তাস ছুঁয়ে অদলবদল করা যায়।",
        "অটো সবচেয়ে ভালো সাজানো প্রস্তাব করে, ইঙ্গিত একটি গ্রুপ দেখায়, ফেরত শেষ পরিবর্তন বাতিল করে।",
        "গ্রুপের ক্রম ভুল হলে লাল সতর্কবার্তা দেখাবে, তখন UP চাপা যাবে না।",
    ) else listOf(
        "# At a glance",
        "Four players, a 52-card deck, 13 cards each.",
        "Arrange your 13 cards into four groups: 3 + 3 + 3 + 4. The first group is your strongest; each later group must be weaker than or equal to the one before.",
        "Press UP when you're happy. Your groups are then locked.",
        "Four rounds follow. Everyone plays one group per round, in turn; the strongest group takes all the cards of that round.",
        "A, K, Q, J and 10 are worth 10 points; 9 down to 2 are worth 5. Every deal hands out 360 points.",
        "The first player to reach 1000 points (or the target you chose) wins.",
        "# Arranging",
        "Tap a card, then tap a group to move it there, or drag it. Tap cards in two different groups to swap them.",
        "Auto fills in the best arrangement found, Hint shows one group to fix, and Undo takes back your last move.",
        "If a later group is stronger than an earlier one you'll see a red warning, and UP stays off until it's fixed.",
    )

    /** The complete rules, as played here. */
    val rules: List<String> = if (bangla) listOf(
        "# তাস ও পয়েন্ট",
        "তাসের মান উঁচু থেকে নিচু: A, K, Q, J, 10, 9, 8, 7, 6, 5, 4, 3, 2। কোনো রং অন্য রঙের চেয়ে বড় নয়।",
        "A, K, Q, J, 10 প্রতিটি ১০ পয়েন্ট; 9 থেকে 2 প্রতিটি ৫ পয়েন্ট; পুরো প্যাকেট ৩৬০ পয়েন্ট।",
        "# কম্বিনেশন (শক্ত থেকে দুর্বল)",
        "TROY (ট্রয়): একই মানের তিনটি তাস। A-A-A সবচেয়ে বড়, 2-2-2 সবচেয়ে ছোট। যেকোনো ট্রয় নিচের সব কিছুকে হারায়।",
        "COLOUR RUN (কালার রান): একই রঙের পরপর তিনটি তাস। A-K-Q সবচেয়ে বড়, তারপর A-2-3, তারপর K-Q-J … 4-3-2।",
        "RUN (রান): পরপর তিনটি তাস, সব একই রঙের নয়। কালার রানের মতো একই ক্রম।",
        "COLOUR (কালার): একই রঙের তিনটি তাস, পরপর নয়। প্রথমে সবচেয়ে বড় তাস, তারপর দ্বিতীয়, তারপর তৃতীয় তুলনা।",
        "PAIR (পেয়ার): একই মানের দুটি তাস ও একটি ভিন্ন। আগে জোড়ার মান, সমান হলে তৃতীয় তাস তুলনা।",
        "INDI (ইন্ডি): উপরের কোনোটি নয়। প্রথমে সবচেয়ে বড় তাস, তারপর দ্বিতীয়, তারপর তৃতীয়।",
        "টেক্কা (A) A-K-Q তে উপরে বা A-2-3 তে নিচে বসতে পারে, কিন্তু দুই দিকে একসাথে নয়: K-A-2 রান নয়।",
        "চার তাসের গ্রুপের শক্তি হলো তার ভেতরের সেরা তিন তাসের কম্বিনেশন।",
        "# ডিল ও সাজানো",
        "প্রতি ডিলে প্যাকেট ফেটে ডিলারের পরের জন থেকে ঘড়ির কাঁটার উল্টো দিকে একটি করে তাস দেওয়া হয়। প্রতি ডিলে ডিলার বদলায়।",
        "সবাই তাস সাজায় ৩ + ৩ + ৩ + ৪। প্রতিটি গ্রুপ আগেরটির সমান বা দুর্বল হতে হবে, আর চার তাসের গ্রুপের সেরা তিন তাস তৃতীয় গ্রুপের চেয়ে শক্ত হতে পারবে না।",
        "সময়সীমা চালু থাকলে, সময় শেষে না সাজানো তাস প্রস্তাবিত গ্রুপে সাজিয়ে পাকা করা হয়।",
        "# রাউন্ড",
        "রাউন্ড ১ শুরু করে ডিলারের পরের জন; প্রতি রাউন্ডে বিজয়ী পরের রাউন্ড শুরু করে। খেলা চলে ঘড়ির কাঁটার উল্টো দিকে।",
        "রাউন্ড ১-এ সবাই প্রথম গ্রুপ, রাউন্ড ২-এ দ্বিতীয়, রাউন্ড ৩-এ তৃতীয় এবং রাউন্ড ৪-এ চার তাসের গ্রুপ খেলে।",
        "সবচেয়ে শক্ত গ্রুপ রাউন্ডের সব তাস নেয় (১২টি, শেষ রাউন্ডে ১৬টি)। সমান শক্তি হলে, সমানদের মধ্যে যে পরে খেলেছে সে জেতে।",
        "# পয়েন্ট ও জয়",
        "চার রাউন্ড শেষে প্রত্যেকে তার নেওয়া তাসের পয়েন্ট পায়; সবার মিলিয়ে ঠিক ৩৬০।",
        "কেউ লক্ষ্যে (১০০০, বা আপনার বেছে নেওয়া পয়েন্ট) পৌঁছালে ম্যাচ শেষ। একাধিক জন পৌঁছালে সর্বোচ্চ পয়েন্টধারী জেতে; সর্বোচ্চ পয়েন্ট সমান হলে তারা যৌথভাবে বিজয়ী।",
        "# কাস্টম খেলার নিয়ম",
        "সেটিংস › কাস্টম খেলার নিয়ম থেকে বদলানো যায়: জয়ের পয়েন্ট (৩০০, ৫০০, ১০০০ বা ২০০০), টাই হলে আগে না শেষে খেলা গ্রুপ জেতে, A-2-3 দ্বিতীয় সর্বোচ্চ না সবচেয়ে নিচের রান, গ্রুপ শক্তিশালী আগে না যেকোনো ক্রমে, রাউন্ড ১ ডিলারের পরের জন না যেকোনো একজন শুরু করবে, আর খেলার দিক। সেটিংস › গ্রুপের অগ্রাধিকার থেকে ছয়টি কম্বিনেশন যেকোনো ক্রমে সাজানো যায়। উপরের নিয়মগুলো সাধারণ খেলার।",
    ) else listOf(
        "# Cards and points",
        "Card rank, high to low: A, K, Q, J, 10, 9, 8, 7, 6, 5, 4, 3, 2. No suit ranks above another.",
        "A, K, Q, J and 10 are worth 10 points each; 9 down to 2 are worth 5 each; the whole deck is worth 360.",
        "# Combinations, strongest first",
        "TROY: three cards of the same rank. A-A-A is the highest, 2-2-2 the lowest. Any Troy beats everything below it.",
        "COLOUR RUN: three cards in sequence in one suit. A-K-Q is the highest, then A-2-3, then K-Q-J down to 4-3-2.",
        "RUN: three cards in sequence, not all one suit, ranked the same way as Colour Runs.",
        "COLOUR: three cards of one suit, not in sequence. Compare the highest card, then the second, then the third.",
        "PAIR: two cards of the same rank and one other. Compare the pair, then the odd card.",
        "INDI: anything else. Compare the highest card, then the second, then the third.",
        "The ace is high in A-K-Q or low in A-2-3, never both: K-A-2 is not a run.",
        "A four-card group is as strong as the best three-card combination inside it.",
        "# Dealing and arranging",
        "Each deal the deck is shuffled and dealt one card at a time, counter-clockwise, starting with the player after the dealer. The deal moves on one player every deal.",
        "Everyone arranges 3 + 3 + 3 + 4. Each group must be weaker than or equal to the group before it, and the best three cards of the four-card group may not beat the third group.",
        "With an arrangement time set, anyone not finished when it runs out gets the suggested groups, locked for them.",
        "# Rounds",
        "The player after the dealer leads round 1; each round's winner leads the next. Play goes counter-clockwise.",
        "Round 1: everyone plays their first group; round 2 the second; round 3 the third; round 4 the four-card group.",
        "The strongest group takes all the cards of the round (12, or 16 in round 4). If groups are equally strong, the one played last of them wins.",
        "# Points and winning",
        "After four rounds everyone scores the points of the cards they took; together that is always exactly 360.",
        "The match ends when someone reaches the target (1000, or the score you chose). If several do, the highest total wins; players level on the highest total share the victory.",
        "# Custom Game Rules",
        "Settings › Custom Game Rules can change: the winning score (300, 500, 1000 or 2000), whether the first or last of equal groups wins, whether A-2-3 is the second highest or the lowest run, whether groups go strongest first or in any order, whether the player after the dealer or a random player leads round 1, and the direction of play. Settings › Group priority puts the six combinations in any order. The rules above are the standard game.",
    )

    /** How to play with friends, step by step. */
    val friendsGuide: List<String> = if (bangla) listOf(
        "# বন্ধুদের সাথে",
        "২ থেকে ৪টি অ্যান্ড্রয়েড ফোন, প্রতিটিতে AKAgames-এর একই সংস্করণ, সবগুলো একই ওয়াই-ফাইতে বা একটি ফোনের হটস্পটে।",
        "1. একজন প্রাইভেট রুম খোলেন। স্ক্রিনে রুম কোড দেখাবে; আমন্ত্রণ পাঠান দিয়ে কোডটি শেয়ার করা যায়।",
        "2. অন্যরা রুমে যোগ দিন চাপেন: কাছের রুম তালিকা থেকে বেছে নিন, বা রুম কোড লিখুন।",
        "3. হোস্ট খেলা শুরু করেন। খালি আসনে কম্পিউটার খেলে।",
        "সংযোগ হারালে ফোন নিজে থেকে আবার যুক্ত হয়; ততক্ষণ কম্পিউটার আপনার হয়ে খেলে। হোস্ট অ্যাপ বন্ধ করলে খেলা শেষ হয়।",
    ) else listOf(
        "# With friends",
        "2 to 4 Android phones with the same version of AKAgames, all on the same Wi-Fi or on one phone's hotspot.",
        "1. One player taps Create private room. A room code appears; Share invitation sends it to friends.",
        "2. The others tap Join a room, then pick the room under Rooms nearby or type the room code.",
        "3. The host taps Start game. Empty seats are played by the computer.",
        "If a phone loses its connection it reconnects by itself, and the computer plays for it meanwhile. If the host closes the app, the game ends for everyone.",
    )
}

/** The words for the current Hazari language. */
val LocalHazariText = staticCompositionLocalOf { HazariText(HazariLanguage.English) }
