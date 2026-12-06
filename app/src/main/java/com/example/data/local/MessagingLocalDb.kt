package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/**
 * Durable local outbox item scoped strictly to [ownerUid].
 *
 * Uses [clientMessageId] as primary key AND as the Firestore message document ID so retries,
 * reconnects, and process recreations remain strictly idempotent (zero duplicate sends).
 */
@Entity(tableName = "outgoing_messages")
data class OutgoingMessageEntity(
    @PrimaryKey val clientMessageId: String,
    val ownerUid: String,
    val conversationId: String,
    val text: String = "",
    val messageType: String = "text",
    val localMediaUri: String = "",
    val attachmentTitle: String = "",
    val attachmentSubtitle: String = "",
    val attachmentMimeType: String = "",
    val attachmentSizeBytes: Long = 0L,
    val attachmentDurationMs: Long = 0L,
    val attachmentRefId: String = "",
    val replyToMessageId: String = "",
    val replyToPreview: String = "",
    val status: String = "QUEUED", // QUEUED | SENDING | FAILED
    val errorMessage: String = "",
    val retryCount: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Authorized local cache of messages belonging to [ownerUid]'s active conversations.
 * Strictly purged on logout or account switch so Account B never sees Account A's cached chats.
 */
@Entity(tableName = "cached_messages")
data class CachedMessageEntity(
    @PrimaryKey val cacheKey: String, // "$ownerUid:$conversationId:$messageId"
    val ownerUid: String,
    val messageId: String,
    val conversationId: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val messageType: String,
    val clientMessageId: String,
    val replyToMessageId: String,
    val replyToPreview: String,
    val attachmentStoragePath: String,
    val attachmentUrl: String,
    val attachmentTitle: String,
    val attachmentSubtitle: String,
    val attachmentRefId: String,
    val attachmentMimeType: String,
    val attachmentDurationMs: Long,
    val deleted: Boolean,
    val deletedForSelf: Boolean = false,
    val editedAtMs: Long,
    val createdAtMs: Long,
    val reactionsEncoded: String,
    val deliveryState: String
)

/**
 * Authorized local cache of conversation list summaries scoped strictly to [ownerUid].
 */
@Entity(tableName = "cached_conversations")
data class CachedConversationEntity(
    @PrimaryKey val cacheKey: String, // "$ownerUid:$conversationId"
    val ownerUid: String,
    val conversationId: String,
    val type: String,
    val title: String,
    val avatarUrl: String,
    val lastMessagePreview: String,
    val lastMessageSenderId: String,
    val lastMessageAtMs: Long,
    val memberCount: Int,
    val pinnedMessageText: String
)

@Dao
interface MessagingDao {

    // --- Outbox ---

    @Query("SELECT * FROM outgoing_messages WHERE ownerUid = :ownerUid AND conversationId = :conversationId ORDER BY createdAtMs ASC")
    fun observeOutboxForConversation(ownerUid: String, conversationId: String): Flow<List<OutgoingMessageEntity>>

    @Query("SELECT * FROM outgoing_messages WHERE ownerUid = :ownerUid ORDER BY createdAtMs ASC")
    fun observeAllOutbox(ownerUid: String): Flow<List<OutgoingMessageEntity>>

    @Query("SELECT * FROM outgoing_messages WHERE ownerUid = :ownerUid AND status = 'QUEUED' ORDER BY createdAtMs ASC")
    suspend fun getQueuedOutbox(ownerUid: String): List<OutgoingMessageEntity>

    @Query("SELECT * FROM outgoing_messages WHERE clientMessageId = :clientMessageId AND ownerUid = :ownerUid LIMIT 1")
    suspend fun getOutboxItem(ownerUid: String, clientMessageId: String): OutgoingMessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOutbox(item: OutgoingMessageEntity)

    @Query("UPDATE outgoing_messages SET status = :status, errorMessage = :errorMessage, retryCount = :retryCount, updatedAtMs = :updatedAtMs WHERE clientMessageId = :clientMessageId AND ownerUid = :ownerUid")
    suspend fun updateOutboxStatus(
        ownerUid: String,
        clientMessageId: String,
        status: String,
        errorMessage: String,
        retryCount: Int,
        updatedAtMs: Long
    )

    @Query("DELETE FROM outgoing_messages WHERE clientMessageId = :clientMessageId AND ownerUid = :ownerUid")
    suspend fun deleteOutboxItem(ownerUid: String, clientMessageId: String)

    // --- Cached Messages ---

    @Query("SELECT * FROM cached_messages WHERE ownerUid = :ownerUid AND conversationId = :conversationId AND deletedForSelf = 0 ORDER BY createdAtMs ASC")
    fun observeCachedMessages(ownerUid: String, conversationId: String): Flow<List<CachedMessageEntity>>

    @Query("SELECT messageId FROM cached_messages WHERE ownerUid = :ownerUid AND conversationId = :conversationId AND deletedForSelf = 1")
    fun observeDeletedForSelfIds(ownerUid: String, conversationId: String): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCachedMessages(items: List<CachedMessageEntity>)

    @Query("UPDATE cached_messages SET deletedForSelf = 1 WHERE ownerUid = :ownerUid AND conversationId = :conversationId AND messageId = :messageId")
    suspend fun markDeletedForSelf(ownerUid: String, conversationId: String, messageId: String)

    @Query("SELECT * FROM cached_messages WHERE ownerUid = :ownerUid AND conversationId = :conversationId AND messageId = :messageId LIMIT 1")
    suspend fun getCachedMessage(ownerUid: String, conversationId: String, messageId: String): CachedMessageEntity?

    // --- Cached Conversations ---

    @Query("SELECT * FROM cached_conversations WHERE ownerUid = :ownerUid ORDER BY lastMessageAtMs DESC")
    fun observeCachedConversations(ownerUid: String): Flow<List<CachedConversationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCachedConversations(items: List<CachedConversationEntity>)

    // --- Strict Isolation & Logout Purge ---

    @Query("DELETE FROM outgoing_messages WHERE ownerUid != :activeUid")
    suspend fun purgeOutboxForOtherUsers(activeUid: String)

    @Query("DELETE FROM cached_messages WHERE ownerUid != :activeUid")
    suspend fun purgeMessagesForOtherUsers(activeUid: String)

    @Query("DELETE FROM cached_conversations WHERE ownerUid != :activeUid")
    suspend fun purgeConversationsForOtherUsers(activeUid: String)

    @Query("DELETE FROM outgoing_messages")
    suspend fun clearAllOutbox()

    @Query("DELETE FROM cached_messages")
    suspend fun clearAllCachedMessages()

    @Query("DELETE FROM cached_conversations")
    suspend fun clearAllCachedConversations()
}

/**
 * Local Room-backed draft for CollTalk Content Creator Studio.
 * Scoped strictly to [ownerUid] and purged on logout / account switch.
 */
@Entity(tableName = "post_drafts")
data class PostDraftEntity(
    @PrimaryKey val draftId: String,
    val ownerUid: String,
    val contentType: String = "text",
    val caption: String = "",
    val category: String = "Campus Life",
    val topicsCsv: String = "",
    val skillsCsv: String = "",
    val repoLink: String = "",
    val visibility: String = "public",
    val communityId: String = "",
    val mediaUrisEncoded: String = "",
    val mediaMimeTypesEncoded: String = "",
    val pollOptionsEncoded: String = "",
    val status: String = "DRAFT", // DRAFT | PUBLISHING | FAILED
    val errorMessage: String = "",
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Dao
interface PostDraftDao {
    @Query("SELECT * FROM post_drafts WHERE ownerUid = :ownerUid ORDER BY updatedAtMs DESC")
    fun observeDrafts(ownerUid: String): Flow<List<PostDraftEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDraft(draft: PostDraftEntity)

    @Query("DELETE FROM post_drafts WHERE draftId = :draftId AND ownerUid = :ownerUid")
    suspend fun deleteDraft(ownerUid: String, draftId: String)

    @Query("DELETE FROM post_drafts WHERE ownerUid != :activeUid")
    suspend fun purgeDraftsForOtherUsers(activeUid: String)

    @Query("DELETE FROM post_drafts")
    suspend fun clearAllDrafts()
}

@Database(
    entities = [
        OutgoingMessageEntity::class,
        CachedMessageEntity::class,
        CachedConversationEntity::class,
        PostDraftEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class MessagingLocalDb : RoomDatabase() {
    abstract fun messagingDao(): MessagingDao
    abstract fun postDraftDao(): PostDraftDao

    suspend fun purgeAllUserData() {
        val dao = messagingDao()
        dao.clearAllOutbox()
        dao.clearAllCachedMessages()
        dao.clearAllCachedConversations()
        postDraftDao().clearAllDrafts()
    }

    suspend fun purgeOtherAccounts(activeUid: String) {
        val dao = messagingDao()
        dao.purgeOutboxForOtherUsers(activeUid)
        dao.purgeMessagesForOtherUsers(activeUid)
        dao.purgeConversationsForOtherUsers(activeUid)
        postDraftDao().purgeDraftsForOtherUsers(activeUid)
    }

    companion object {
        @Volatile
        private var INSTANCE: MessagingLocalDb? = null

        fun getInstance(context: Context): MessagingLocalDb {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MessagingLocalDb::class.java,
                    "colltalk_messaging_cache.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
