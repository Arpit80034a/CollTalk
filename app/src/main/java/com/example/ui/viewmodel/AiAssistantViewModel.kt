package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.ReliabilityMonitor
import com.example.data.model.AiChatMessage
import com.example.data.model.AiContextGrounder
import com.example.data.model.AiDataPermissions
import com.example.data.model.AiGroundingSnapshot
import com.example.data.model.AiQuotaPolicy
import com.example.data.repository.AiAssistantRepository
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val AI_VM_TAG = "AiAssistantVM"
private const val AI_QUOTA_PREFS = "colltalk_ai_assistant_quota"

data class AiAssistantUiState(
    val messages: List<AiChatMessage> = listOf(
        AiChatMessage(
            id = "ai_welcome",
            fromUser = false,
            text = "Hi! I'm your CollTalk AI Academic Assistant, powered live by Gemini via Firebase AI Logic.\n\nI can ground my answers in your opt-in CollTalk academic profile, live opportunities, active projects, and verified campus notices. Private messages and verification documents are never sent to AI."
        )
    ),
    val isGenerating: Boolean = false,
    val permissions: AiDataPermissions = AiDataPermissions(),
    val promptsUsedToday: Int = 0,
    val dailyLimit: Int = AiQuotaPolicy.DAILY_PROMPT_LIMIT,
    val quotaNotice: String? = null,
) {
    val remainingToday: Int
        get() = AiQuotaPolicy.remainingForDay(promptsUsedToday)
}

class AiAssistantViewModel(
    private val repository: AiAssistantRepository = AiAssistantRepository(),
    private val appContext: Context? = null,
    private val userId: String = "anonymous",
) : ViewModel() {

    private val _uiState = MutableStateFlow(AiAssistantUiState(promptsUsedToday = readUsedCountToday()))
    val uiState: StateFlow<AiAssistantUiState> = _uiState.asStateFlow()

    private val history = mutableListOf<Content>()

    val suggestedPrompts = listOf(
        "Which live CollTalk opportunities match my skills and academic profile?",
        "Summarize the latest verified campus notices for me",
        "Suggest how I can contribute to active CollTalk projects",
        "Build a 4-week study and portfolio roadmap for my department"
    )

    fun updatePermissions(updated: AiDataPermissions) {
        _uiState.update { it.copy(permissions = updated) }
    }

    fun sendPrompt(
        prompt: String,
        groundingSnapshot: AiGroundingSnapshot,
    ) {
        val clean = prompt.trim()
        if (clean.isEmpty() || _uiState.value.isGenerating) return

        val usedToday = readUsedCountToday()
        if (!AiQuotaPolicy.canSend(usedToday)) {
            ReliabilityMonitor.recordEvent(
                category = ReliabilityMonitor.EventCategory.AI_QUOTA_REACHED,
                code = "daily_limit_${AiQuotaPolicy.DAILY_PROMPT_LIMIT}",
                path = "ai_assistant",
                severity = "info",
            )
            _uiState.update {
                it.copy(
                    promptsUsedToday = usedToday,
                    quotaNotice = "Daily AI usage limit (${AiQuotaPolicy.DAILY_PROMPT_LIMIT} prompts/day) reached. Quota resets tomorrow (UTC)."
                )
            }
            return
        }

        val nextUsed = incrementUsedCountToday()
        val userMsgId = "u_${System.currentTimeMillis()}"
        val modelMsgId = "m_${System.currentTimeMillis() + 1}"

        _uiState.update { state ->
            state.copy(
                isGenerating = true,
                promptsUsedToday = nextUsed,
                quotaNotice = null,
                messages = state.messages +
                    AiChatMessage(id = userMsgId, fromUser = true, text = clean) +
                    AiChatMessage(id = modelMsgId, fromUser = false, text = "", isStreaming = true)
            )
        }

        val authorizedContext = AiContextGrounder.buildAuthorizedContext(
            snapshot = groundingSnapshot,
            permissions = _uiState.value.permissions,
        )
        val enrichedPrompt = if (history.isEmpty()) {
            "$authorizedContext\n\nUser Question: $clean"
        } else {
            "[Updated Opt-In Context Summary]\n$authorizedContext\n\nFollow-up Question: $clean"
        }

        viewModelScope.launch {
            try {
                val finalReply = repository.streamReply(
                    history = history.toList(),
                    userPrompt = enrichedPrompt,
                    onChunk = { accumulated ->
                        _uiState.update { state ->
                            state.copy(
                                messages = state.messages.map { m ->
                                    if (m.id == modelMsgId) m.copy(text = accumulated, isStreaming = true) else m
                                }
                            )
                        }
                    }
                )
                if (finalReply.isNotBlank()) {
                    history.add(content("user") { text(enrichedPrompt) })
                    history.add(content("model") { text(finalReply) })
                    _uiState.update { state ->
                        state.copy(
                            isGenerating = false,
                            messages = state.messages.map { m ->
                                if (m.id == modelMsgId) m.copy(text = finalReply, isStreaming = false) else m
                            }
                        )
                    }
                } else {
                    setModelError(modelMsgId, "Gemini returned an empty response. Please try again.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(AI_VM_TAG, "AI Assistant timed out", e)
                setModelError(modelMsgId, "Request timed out after failover. Please check your connection and try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(AI_VM_TAG, "AI Assistant error", e)
                setModelError(modelMsgId, e.localizedMessage ?: "Unable to reach Gemini AI right now.")
            }
        }
    }

    private fun readUsedCountToday(): Int {
        val ctx = appContext ?: return _uiState.value.promptsUsedToday
        val prefs = ctx.getSharedPreferences(AI_QUOTA_PREFS, Context.MODE_PRIVATE)
        val key = "count_${userId}_${AiQuotaPolicy.utcDayKey()}"
        return prefs.getInt(key, 0)
    }

    private fun incrementUsedCountToday(): Int {
        val ctx = appContext ?: return _uiState.value.promptsUsedToday + 1
        val prefs = ctx.getSharedPreferences(AI_QUOTA_PREFS, Context.MODE_PRIVATE)
        val key = "count_${userId}_${AiQuotaPolicy.utcDayKey()}"
        val next = prefs.getInt(key, 0) + 1
        prefs.edit().putInt(key, next).apply()
        return next
    }

    private fun setModelError(modelMsgId: String, errorText: String) {
        _uiState.update { state ->
            state.copy(
                isGenerating = false,
                messages = state.messages.map { m ->
                    if (m.id == modelMsgId) {
                        m.copy(text = errorText, isStreaming = false, isError = true)
                    } else {
                        m
                    }
                }
            )
        }
    }

    fun clearConversation() {
        history.clear()
        val current = _uiState.value
        _uiState.value = AiAssistantUiState(
            permissions = current.permissions,
            promptsUsedToday = readUsedCountToday(),
        )
    }
}
