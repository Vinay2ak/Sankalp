package com.vow.app.data.repository

/** A write the contract rules forbid. Repositories throw these; the UI layer shows them. */
sealed class VowRuleViolation(message: String) : IllegalStateException(message) {
    class PlanFrozen(contractId: Long) :
        VowRuleViolation("Contract $contractId is frozen; its configuration can no longer change.")

    class DayClosed(dayNumber: Int) :
        VowRuleViolation("Day $dayNumber is already closed.")

    class DayNotArmed(dayNumber: Int) :
        VowRuleViolation("Day $dayNumber is not on active duty.")

    class TaskListLocked(dayNumber: Int) :
        VowRuleViolation("Day $dayNumber is armed; tasks can be added but not removed.")

    class GatesIncomplete(verified: Int, total: Int) :
        VowRuleViolation("Only $verified of $total proof gates are verified.")

    class OverrideStatementMismatch(expected: String) :
        VowRuleViolation("Statement must be typed exactly: \"$expected\"")

    class OverrideCountdownNotElapsed(remainingSeconds: Long) :
        VowRuleViolation("Override countdown still running: ${remainingSeconds}s left.")

    class PreviousDayOpen(dayNumber: Int) :
        VowRuleViolation("Day ${dayNumber - 1} must be closed before Day $dayNumber can be armed.")

    class ProofRequirementsUnmet(taskTitle: String) :
        VowRuleViolation("\"$taskTitle\" has not met its proof-of-work requirements yet.")

    class EmptyPlan(dayNumber: Int) :
        VowRuleViolation("Day $dayNumber needs at least one task before the contract can be armed.")

    class NotFound(what: String) : VowRuleViolation("$what not found.")
}
