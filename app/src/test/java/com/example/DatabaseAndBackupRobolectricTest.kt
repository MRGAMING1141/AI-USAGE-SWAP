package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.BackupManager
import com.example.data.local.ClaudeSwitchDatabase
import com.example.data.local.ConversationRepository
import com.example.data.local.DiagnosticLogRepository
import com.example.data.local.ProfileRepository
import com.example.domain.model.ChatMessage
import com.example.domain.model.Conversation
import com.example.domain.model.DiagnosticLevel
import com.example.domain.model.MessageRole
import com.example.domain.model.ProviderProfile
import com.example.domain.model.ProviderType
import com.example.security.InMemoryAesCredentialVault
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DatabaseAndBackupRobolectricTest {

    private lateinit var db: ClaudeSwitchDatabase
    private lateinit var convRepo: ConversationRepository
    private lateinit var profileRepo: ProfileRepository
    private lateinit var diagRepo: DiagnosticLogRepository
    private lateinit var backupManager: BackupManager
    private lateinit var vault: InMemoryAesCredentialVault

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, ClaudeSwitchDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        vault = InMemoryAesCredentialVault()
        convRepo = ConversationRepository(db.conversationDao(), db.messageDao())
        profileRepo = ProfileRepository(db.providerProfileDao(), vault)
        diagRepo = DiagnosticLogRepository(db.diagnosticLogDao())
        backupManager = BackupManager(db.conversationDao(), db.messageDao(), db.providerProfileDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `Room persists offline conversations, supports search, rename, and cascade delete`() = runTest {
        val conv = Conversation(id = "conv-1", title = "Architecture Notes")
        convRepo.upsertConversation(conv)
        convRepo.saveMessage(
            ChatMessage(
                id = "m-1",
                conversationId = "conv-1",
                role = MessageRole.USER,
                content = "How do Room foreign keys work offline?",
            )
        )
        convRepo.saveMessage(
            ChatMessage(
                id = "m-2",
                conversationId = "conv-1",
                role = MessageRole.ASSISTANT,
                content = "ON DELETE CASCADE removes child messages automatically.",
                providerType = ProviderType.GEMINI,
                providerDisplayName = "Gemini Primary",
            )
        )

        val searchResults = convRepo.searchConversations("CASCADE").first()
        assertEquals(1, searchResults.size)
        assertEquals("conv-1", searchResults.first().id)

        convRepo.renameConversation("conv-1", "Room SQLite Notes")
        assertEquals("Room SQLite Notes", convRepo.getConversation("conv-1")?.title)

        convRepo.deleteConversation("conv-1")
        assertNull(convRepo.getConversation("conv-1"))
        assertTrue(convRepo.getMessages("conv-1").isEmpty())
    }

    @Test
    fun `Backup export NEVER contains API keys and imports cleanly`() = runTest {
        val secretKey = "AIzaSySuperSecretLiveKeyNeverExported99"
        val profile = ProviderProfile(
            id = "p-1",
            name = "My Gemini Key",
            providerType = ProviderType.GEMINI,
            selectedModelId = "gemini-2.5-flash",
            priority = 1,
        )
        profileRepo.saveProfile(profile, newApiKey = secretKey)

        convRepo.upsertConversation(Conversation(id = "c-exp", title = "Export Test"))
        convRepo.saveMessage(
            ChatMessage(id = "m-exp", conversationId = "c-exp", role = MessageRole.USER, content = "Backup me")
        )

        val exportedJson = backupManager.exportToJson()
        assertTrue(exportedJson.contains("Export Test"))
        assertTrue(exportedJson.contains("Backup me"))
        assertFalse("API key must NEVER appear in backup export!", exportedJson.contains(secretKey))

        // Clear conversations and re-import
        convRepo.clearAllConversations()
        assertTrue(convRepo.observeConversations().first().isEmpty())

        val importResult = backupManager.importFromJson(exportedJson)
        assertTrue(importResult.isSuccess)
        assertEquals(1, importResult.getOrNull())
        assertEquals("Backup me", convRepo.getMessages("c-exp").single().content)

        // Deleting profile must erase key from vault
        profileRepo.deleteProfile("p-1")
        assertFalse(vault.hasApiKey("p-1"))
    }

    @Test
    fun `DiagnosticLogRepository automatically redacts leaked secrets before storing`() = runTest {
        diagRepo.log(
            DiagnosticLevel.ERROR,
            "Test",
            "Auth failure with sk-ant-api03-secret1234567890"
        )
        val logs = diagRepo.observeLogs().first()
        assertEquals(1, logs.size)
        assertFalse(logs.first().message.contains("sk-ant-api03"))
        assertTrue(logs.first().message.contains("[REDACTED_CLAUDE_KEY]"))
    }
}
