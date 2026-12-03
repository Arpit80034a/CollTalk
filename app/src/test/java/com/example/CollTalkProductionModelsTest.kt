package com.example

import com.example.data.model.ConversationIdFactory
import com.example.data.model.SharedMessageDoc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CollTalkProductionModelsTest {

    @Test
    fun `direct conversation ID is deterministic regardless of participant order`() {
        val idAB = ConversationIdFactory.directId("uid_alice", "uid_bob")
        val idBA = ConversationIdFactory.directId("uid_bob", "uid_alice")
        assertEquals(idAB, idBA)
        assertEquals("dm_uid_alice_uid_bob", idAB)
    }

    @Test
    fun `username normalization strips invalid characters and lowercases`() {
        assertEquals("student.research_28", ConversationIdFactory.normalizeUsername("  @Student.Research_28!! "))
    }

    @Test
    fun `message ownership is strictly determined by comparing senderId to current UID`() {
        val msg = SharedMessageDoc(
            id = "m1",
            conversationId = "dm_a_b",
            senderId = "uid_alice",
            text = "Hello from Alice"
        )
        assertTrue(msg.isOwnedBy("uid_alice"))
        assertFalse(msg.isOwnedBy("uid_bob"))
        assertFalse(msg.isOwnedBy(""))
    }
}
