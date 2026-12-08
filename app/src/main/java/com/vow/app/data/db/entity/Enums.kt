package com.vow.app.data.db.entity

/** Lifecycle of a single contract day. Room persists enums by [name]. */
enum class DayStatus {
    /** Future day, not yet reached. */
    LOCKED,

    /** Active duty: phone restrictions enforced until every proof gate passes. */
    ARMED,

    /** All gates verified; leisure window earned. */
    UNLOCKED,

    /** Emergency override used; permanent amber scar on the 30-day grid. */
    SCARRED,
}

/** Notion-style block kinds available inside a task. */
enum class BlockType {
    /** Plain paragraph: the default block for execution notes. */
    TEXT,
    HEADING,
    TODO,
    CHECKLIST,
    CODE,
    CALLOUT,
    TIMER,
    PROOF,
    ;

    /** Blocks whose text counts toward a proof gate's execution-note word count. */
    val countsTowardWords: Boolean
        get() = this != TIMER && this != PROOF
}

/** Strict 3-app UPI whitelist. No other source can ever be persisted. */
enum class UpiSource(val packageName: String, val tag: String) {
    PHONEPE("com.phonepe.app", "PHONEPE"),
    PAYTM("net.one97.paytm", "PAYTM"),
    GPAY("com.google.android.apps.nbu.paisa.user", "GPAY"),

    /** Only for payments typed in by hand. Never matched against a notification. */
    OTHER("manual", "OTHER"),
    ;

    companion object {
        fun fromPackage(packageName: String): UpiSource? =
            entries.firstOrNull { it.packageName == packageName }
    }
}

enum class TxDirection { DEBIT, CREDIT }
