package com.solene.app.ui.pregnancy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.solene.app.data.datastore.UserPreferencesRepository
import com.solene.app.data.pregnancy.BodyFrame
import com.solene.app.data.pregnancy.BodyParams
import com.solene.app.data.pregnancy.PregnancyDates
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/** Null [week] means there is no active pregnancy, so nothing is drawn. */
data class BellyUiState(
    val week: Int? = null,
    val params: BodyParams = BodyParams(),
)

@HiltViewModel
class BellyViewModel @Inject constructor(
    private val userPrefs: UserPreferencesRepository,
    clock: Clock,
) : ViewModel() {

    val uiState: StateFlow<BellyUiState?> = userPrefs.userProfile
        .map { profile ->
            BellyUiState(
                week = profile.activePregnancy?.let { PregnancyDates.gestationalAge(it, LocalDate.now(clock))?.weeks ?: 0 },
                params = BodyParams(profile.heightCm, profile.weightKg, profile.bodyFrame),
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setFrame(frame: BodyFrame) {
        viewModelScope.launch { userPrefs.updateBodyFrame(frame) }
    }
}
