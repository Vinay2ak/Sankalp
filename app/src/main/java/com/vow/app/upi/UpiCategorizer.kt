package com.vow.app.upi

import com.vow.app.data.db.entity.MerchantCategoryRuleEntity
import com.vow.app.data.db.entity.TxDirection

/**
 * Merchant → category. The user's own rules (stored MerchantCategoryRuleEntity rows) always
 * win. Then a built-in map of common Indian merchants, then a person/business fallback.
 */
object UpiCategorizer {

    const val FOOD = "Food"
    const val GROCERIES = "Groceries"
    const val TRANSPORT = "Transport"
    const val SHOPPING = "Shopping"
    const val BILLS = "Bills"
    const val SUBSCRIPTIONS = "Subscriptions"
    const val HEALTH = "Health"
    const val ENTERTAINMENT = "Entertainment"
    const val PEER = "Peer Transfer"
    const val OTHER = "Other"

    /** Picker order in the UI. */
    val ALL: List<String> = listOf(FOOD, GROCERIES, TRANSPORT, SHOPPING, BILLS, SUBSCRIPTIONS, HEALTH, ENTERTAINMENT, PEER, OTHER)

    private val BUILT_IN: List<Pair<Regex, String>> = listOf(
        FOOD to listOf("swiggy", "zomato", "eatsure", "dominos", "domino's", "mcdonalds", "mcdonald's", "kfc", "starbucks", "burger king", "pizza hut", "box8", "faasos"),
        GROCERIES to listOf("blinkit", "zepto", "bigbasket", "instamart", "dmart", "jiomart", "grofers", "dunzo", "bb now", "more retail"),
        TRANSPORT to listOf("uber", "ola", "olacabs", "rapido", "irctc", "redbus", "namma yatri", "metro", "fastag", "indian oil", "iocl", "hpcl", "bharat petroleum"),
        SHOPPING to listOf("amazon", "flipkart", "myntra", "ajio", "meesho", "nykaa", "tata cliq", "croma", "reliance digital"),
        BILLS to listOf("jio", "airtel", "vodafone", "bsnl", "electricity", "bescom", "tata power", "adani electricity", "act fibernet", "broadband", "mahanagar gas", "indane", "bharat gas"),
        SUBSCRIPTIONS to listOf("netflix", "spotify", "hotstar", "disney", "prime video", "youtube premium", "sonyliv", "zee5", "apple services"),
        HEALTH to listOf("apollo", "pharmeasy", "netmeds", "1mg", "practo", "medplus"),
        ENTERTAINMENT to listOf("bookmyshow", "pvr", "inox", "steam"),
    ).flatMap { (category, keys) -> keys.map { k -> Regex("""\b${Regex.escape(k)}\b""") to category } }

    private val BUSINESS_WORDS = setOf(
        "store", "stores", "mart", "shop", "traders", "trading", "enterprises", "enterprise", "foods", "food",
        "restaurant", "cafe", "hotel", "medical", "medicals", "pharmacy", "chemist", "services", "solutions",
        "technologies", "tech", "agency", "agencies", "bakery", "kirana", "general", "center", "centre", "india",
        "petrol", "fuel", "station", "motors", "hospital", "clinic", "school", "college", "bank", "payments",
        "retail", "super", "supermarket", "dhaba", "sweets", "tea", "juice", "corner", "point", "co", "company",
        "industries", "limited", "ltd", "pvt", "merchant", "online", "digital",
    )

    /**
     * @param userRules the stored overrides; any order (re-ranked here by priority, then
     *   pattern length). Each pattern matches as a lowercase substring of the merchant.
     */
    fun categorize(merchantName: String, direction: TxDirection, userRules: List<MerchantCategoryRuleEntity>): String {
        val key = UpiNotificationParser.normalizeMerchant(merchantName)

        userRules
            .sortedWith(compareByDescending<MerchantCategoryRuleEntity> { it.priority }.thenByDescending { it.pattern.length })
            .firstOrNull { it.pattern.isNotBlank() && key.contains(it.pattern.lowercase()) }
            ?.let { return it.category }

        BUILT_IN.firstOrNull { (rx, _) -> rx.containsMatchIn(key) }?.let { return it.second }

        return if (looksLikePerson(key)) PEER else OTHER
    }

    /** 1–4 alphabetic words with no business vocabulary: "ramesh kumar", "priya". */
    fun looksLikePerson(normalized: String): Boolean {
        if (normalized == UpiNotificationParser.UNKNOWN_MERCHANT.lowercase()) return false
        val words = normalized.split(' ').filter { it.isNotEmpty() }
        if (words.size !in 1..4) return false
        return words.all { w -> w.all { it.isLetter() || it == '.' } && w !in BUSINESS_WORDS }
    }
}
