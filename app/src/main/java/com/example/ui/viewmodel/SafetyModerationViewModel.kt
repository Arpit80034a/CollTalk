package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AccountRestrictionDoc
import com.example.data.model.ModerationAppealDoc
import com.example.data.model.ModerationReportDoc
import com.example.data.model.ReportTargetType
import com.example.data.repository.SafetyModerationRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SafetyModerationUiState(
    val isModerator: Boolean = false,
    val myRestrictions: List<AccountRestrictionDoc> = emptyList(),
    val myAppeals: List<ModerationAppealDoc> = emptyList(),
    val moderatorReports: List<ModerationReportDoc> = emptyList(),
    val moderatorAppeals: List<ModerationAppealDoc> = emptyList(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

class SafetyModerationViewModel(
    private val repository: SafetyModerationRepository,
    private val currentUid: String,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SafetyModerationUiState())
    val uiState: StateFlow<SafetyModerationUiState> = _uiState.asStateFlow()

    private var modReportsJob: Job? = null
    private var modAppealsJob: Job? = null

    init {
        viewModelScope.launch {
            repository.observeMyRestrictions(currentUid).collect { items ->
                _uiState.update { it.copy(myRestrictions = items) }
            }
        }
        viewModelScope.launch {
            repository.observeMyAppeals(currentUid).collect { items ->
                _uiState.update { it.copy(myAppeals = items) }
            }
        }
        refreshModeratorAccess()
    }

    fun refreshModeratorAccess() {
        viewModelScope.launch {
            val isMod = repository.hasModeratorPrivileges()
            _uiState.update { it.copy(isModerator = isMod) }
            if (isMod) {
                modReportsJob?.cancel()
                modAppealsJob?.cancel()
                modReportsJob = launch {
                    repository.observeModeratorReportsQueue().collect { reports ->
                        _uiState.update { it.copy(moderatorReports = reports) }
                    }
                }
                modAppealsJob = launch {
                    repository.observeModeratorAppealsQueue().collect { appeals ->
                        _uiState.update { it.copy(moderatorAppeals = appeals) }
                    }
                }
            }
        }
    }

    fun submitReport(
        targetType: ReportTargetType,
        targetId: String,
        parentTargetId: String = "",
        institutionId: String = "",
        category: String,
        reason: String,
        details: String = "",
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            repository.submitReport(
                targetType = targetType,
                targetId = targetId,
                parentTargetId = parentTargetId,
                institutionId = institutionId,
                category = category,
                reason = reason,
                details = details,
            ).onSuccess { (_, priority) ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = "Report submitted (${priority.label} priority · ${priority.targetSla}) for human moderator review. Your identity is kept confidential from the reported account.",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = err.localizedMessage ?: "Unable to submit report right now.",
                    )
                }
            }
        }
    }

    fun submitAppeal(restrictionId: String, targetType: String, targetId: String, reason: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            repository.submitAppeal(
                restrictionId = restrictionId,
                targetType = targetType,
                targetId = targetId,
                reason = reason,
            ).onSuccess {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = "Appeal submitted for human moderator review.",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = err.localizedMessage ?: "Unable to submit appeal.",
                    )
                }
            }
        }
    }

    fun resolveReport(reportId: String, status: String, action: String, note: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            repository.resolveReportAsModerator(reportId, status, action, note)
                .onSuccess {
                    _uiState.update { it.copy(isBusy = false, statusMessage = "Report updated ($status · $action).") }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isBusy = false, errorMessage = err.localizedMessage ?: "Moderation update failed.") }
                }
        }
    }

    fun resolveAppeal(appealId: String, decision: String, note: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            repository.resolveAppealAsModerator(appealId, decision, note)
                .onSuccess {
                    _uiState.update { it.copy(isBusy = false, statusMessage = "Appeal $decision.") }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isBusy = false, errorMessage = err.localizedMessage ?: "Appeal review failed.") }
                }
        }
    }

    fun clearBanners() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }
}
