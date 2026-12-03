package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AiChatMessage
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

data class AiAssistantUiState(
    val messages: List<AiChatMessage> = listOf(
        AiChatMessage(
            id = "ai_welcome",
            fromUser = false,
            text = "Hi! I'm your CollTalk AI Academic Assistant, powered live by Gemini via Firebase AI Logic.\n\nAsk me for research roadmaps, Computer Vision / TerraVue architecture feedback, internship prep, or summaries of campus notices."
        )
    ),
    val isGenerating: Boolean = false
)

class AiAssistantViewModel(
    private val repository: AiAssistantRepository = AiAssistantRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AiAssistantUiState())
    val uiState: StateFlow<AiAssistantUiState> = _uiState.asStateFlow()

    private val history = mutableListOf<Content>()

    val suggestedPrompts = listOf(
        "Create a 6-week roadmap for Computer Vision & 3D Reconstruction",
        "How should I prepare my TerraVue portfolio for research internships?",
        "Summarize what to double-check before End Semester exams",
        "Suggest hackathon project ideas combining Robotics and Edge AI"
    )

    fun sendPrompt(prompt: String, contextSummary: String = "") {
        val clean = prompt.trim()
        if (clean.isEmpty() || _uiState.value.isGenerating) return

        val userMsgId = "u_${System.currentTimeMillis()}"
        val modelMsgId = "m_${System.currentTimeMillis() + 1}"

        _uiState.update { state ->
            state.copy(
                isGenerating = true,
                messages = state.messages +
                    AiChatMessage(id = userMsgId, fromUser = true, text = clean) +
                    AiChatMessage(id = modelMsgId, fromUser = false, text = "", isStreaming = true)
            )
        }

        val enrichedPrompt = if (contextSummary.isNotBlank() && history.isEmpty()) {
            "[Student Context: $contextSummary]\n\nQuestion: $clean"
        } else {
            clean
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
        _uiState.value = AiAssistantUiState()
    }
}
