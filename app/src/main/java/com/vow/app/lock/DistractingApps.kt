package com.vow.app.lock

/**
 * The apps SANKALP offers to block: social media, short video, streaming, games and dating,
 * the usual time sinks for Indian students and young professionals. Offered whether or not
 * they are installed, so a list set today also covers an app installed next week.
 *
 * Messaging (WhatsApp), calls, maps, banking and UPI apps are deliberately not here.
 */
object DistractingApps {

    enum class Kind(val title: String) {
        SOCIAL("Social media"),
        SHORT_VIDEO("Reels & short video"),
        STREAMING("Streaming & OTT"),
        GAMES("Games"),
        DATING("Dating"),
    }

    data class Entry(val packageName: String, val label: String, val kind: Kind)

    val ALL: List<Entry> = listOf(
        Entry("com.instagram.android", "Instagram", Kind.SOCIAL),
        Entry("com.facebook.katana", "Facebook", Kind.SOCIAL),
        Entry("com.facebook.lite", "Facebook Lite", Kind.SOCIAL),
        Entry("com.snapchat.android", "Snapchat", Kind.SOCIAL),
        Entry("com.twitter.android", "X (Twitter)", Kind.SOCIAL),
        Entry("com.instagram.barcelona", "Threads", Kind.SOCIAL),
        Entry("in.mohalla.sharechat", "ShareChat", Kind.SOCIAL),
        Entry("com.reddit.frontpage", "Reddit", Kind.SOCIAL),
        Entry("com.pinterest", "Pinterest", Kind.SOCIAL),
        Entry("com.discord", "Discord", Kind.SOCIAL),
        Entry("org.telegram.messenger", "Telegram", Kind.SOCIAL),
        Entry("com.tumblr", "Tumblr", Kind.SOCIAL),

        Entry("com.google.android.youtube", "YouTube", Kind.SHORT_VIDEO),
        Entry("in.mohalla.video", "Moj", Kind.SHORT_VIDEO),
        Entry("com.eterno.shortvideos", "Josh", Kind.SHORT_VIDEO),
        Entry("com.roposo.android", "Roposo", Kind.SHORT_VIDEO),
        Entry("com.zhiliaoapp.musically", "TikTok", Kind.SHORT_VIDEO),

        Entry("com.netflix.mediaclient", "Netflix", Kind.STREAMING),
        Entry("in.startv.hotstar", "JioHotstar", Kind.STREAMING),
        Entry("com.jio.media.ondemand", "JioCinema", Kind.STREAMING),
        Entry("com.amazon.avod.thirdpartyclient", "Prime Video", Kind.STREAMING),
        Entry("com.graymatrix.did", "ZEE5", Kind.STREAMING),
        Entry("com.sonyliv", "SonyLIV", Kind.STREAMING),
        Entry("com.mxtech.videoplayer.ad", "MX Player", Kind.STREAMING),

        Entry("com.pubg.imobile", "BGMI", Kind.GAMES),
        Entry("com.dts.freefireth", "Free Fire", Kind.GAMES),
        Entry("com.dts.freefiremax", "Free Fire MAX", Kind.GAMES),
        Entry("com.activision.callofduty.shooter", "Call of Duty Mobile", Kind.GAMES),
        Entry("com.supercell.clashofclans", "Clash of Clans", Kind.GAMES),
        Entry("com.supercell.clashroyale", "Clash Royale", Kind.GAMES),
        Entry("com.ludo.king", "Ludo King", Kind.GAMES),
        Entry("com.kiloo.subwaysurf", "Subway Surfers", Kind.GAMES),
        Entry("com.king.candycrushsaga", "Candy Crush Saga", Kind.GAMES),
        Entry("com.miniclip.eightballpool", "8 Ball Pool", Kind.GAMES),
        Entry("com.mojang.minecraftpe", "Minecraft", Kind.GAMES),
        Entry("com.roblox.client", "Roblox", Kind.GAMES),
        Entry("com.chess", "Chess.com", Kind.GAMES),

        Entry("com.tinder", "Tinder", Kind.DATING),
        Entry("com.bumble.app", "Bumble", Kind.DATING),
        Entry("co.hinge.app", "Hinge", Kind.DATING),
    )

    private val byPackage = ALL.associateBy { it.packageName }

    fun find(packageName: String): Entry? = byPackage[packageName]
}
