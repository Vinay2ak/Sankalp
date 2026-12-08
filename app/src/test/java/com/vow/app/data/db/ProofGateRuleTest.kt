package com.vow.app.data.db

import com.vow.app.data.db.entity.ProofGateEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProofGateRuleTest {

    private val gate = ProofGateEntity(taskId = 1, requiredFocusMinutes = 60, minWordCount = 180)

    @Test fun focusDoneWithoutNotesIsEnough() =
        assertTrue(gate.copy(loggedFocusMinutes = 60, currentWordCount = 0).meetsRequirements())

    @Test fun focusNotDoneIsNotEnoughEvenWithNotes() =
        assertFalse(gate.copy(loggedFocusMinutes = 59, currentWordCount = 500).meetsRequirements())

    @Test fun requiredPhotoStillCounts() {
        val photo = gate.copy(loggedFocusMinutes = 60, requiresArtifact = true)
        assertFalse(photo.meetsRequirements())
        assertTrue(photo.copy(artifactUri = "proofs/1.jpg").meetsRequirements())
    }
}
