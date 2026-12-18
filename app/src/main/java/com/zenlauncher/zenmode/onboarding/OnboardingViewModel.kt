package com.zenlauncher.zenmode.onboarding

import android.app.Application
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.zenlauncher.zenmode.AppGridPreferences
import com.zenlauncher.zenmode.DistractingApps
import com.zenlauncher.zenmode.HomeGuidePreferences
import com.zenlauncher.zenmode.LauncherActivities
import com.zenlauncher.zenmode.coreapi.PromisePreferences
import com.zenlauncher.zenmode.coreapi.UsageRepository
import com.zenlauncher.zenmode.coreapi.services.ServiceLocator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

data class OnboardingUiState(
    val steps: List<OnboardingStep>,
    val index: Int,
    val isReturningUser: Boolean,
    val isSignedIn: Boolean,
    val userCode: String?,
    val promiseHours: Int,
    val granted: Set<ZenPermission>,
    val isDefaultLauncher: Boolean,
    val apps: List<HomeAppOption>? = null,
    val selectedApps: List<String> = emptyList(),
    val connectedBuddyName: String? = null,
    val signingIn: Boolean = false,
    val signInOnly: Boolean = false,
    /** Onboarding is saved and done; only the optional Widgets epilogue may still be showing. */
    val saved: Boolean = false,
    /** Onboarding is saved; hand over to the home screen (which plays "Entering ZenMode"). */
    val finished: Boolean = false
) {
    val step: OnboardingStep get() = steps[index]

    /**
     * Where [of] sits among the steps that show a progress bar (everything but Welcome).
     * Taken per step so a screen animating out keeps its own position.
     */
    fun progressFor(of: OnboardingStep): StepProgress =
        StepProgress(segments = OnboardingFlow.progressSteps(steps).size, currentIndex = OnboardingFlow.progressIndex(steps, of))
}

class OnboardingViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    companion object {
        /** Intent extra: open just the sign-in step (home's "Sign in"), then return home. */
        const val EXTRA_SIGN_IN_ONLY = "sign_in_only"
        /**
         * Survives process death: onboarding was saved at "Maybe later" and the Widgets epilogue
         * was showing. The epilogue sends people to their own home screen, where a low-memory
         * phone may kill the app; coming back must not start onboarding over.
         */
        private const val KEY_SAVED_AT_WIDGETS = "saved_at_widgets"
    }

    private val context: Context get() = getApplication()
    private val repository = UsageRepository(application, ServiceLocator.analyticsManager)

    private val _uiState: MutableStateFlow<OnboardingUiState>
    val uiState: StateFlow<OnboardingUiState> get() = _uiState.asStateFlow()

    init {
        if (repository.getOnboardingStartTime() == 0L) {
            repository.setOnboardingStartTime(System.currentTimeMillis())
        }
        val signInOnly = savedStateHandle.get<Boolean>(EXTRA_SIGN_IN_ONLY) == true &&
            repository.isOnboardingComplete() && repository.isOsOnboardingComplete()
        val flowContext = currentContext(isReturningUser = repository.isOnboardingComplete())
            .copy(signInOnly = signInOnly)
        val steps = OnboardingFlow.steps(flowContext)
        _uiState = MutableStateFlow(
            OnboardingUiState(
                steps = steps,
                index = OnboardingFlow.restoreIndex(steps, repository.getOnboardingCurrentStep()),
                isReturningUser = flowContext.isReturningUser,
                isSignedIn = flowContext.isSignedIn,
                userCode = currentUserCode(),
                promiseHours = OnboardingDraft.getPromiseHours(application) ?: PromisePreferences.getDailyHours(application),
                granted = ZenPermission.grantedSet(application),
                isDefaultLauncher = isDefaultLauncher(),
                signInOnly = signInOnly
            )
        )
        if (savedStateHandle.get<Boolean>(KEY_SAVED_AT_WIDGETS) == true) {
            // Already saved: finish to home, as Done on the epilogue would.
            _uiState.update { it.copy(saved = true, finished = true) }
        } else if (!signInOnly) {
            loadApps()
        }
    }

    // ── Navigation ────────────────────────────────────────────────

    fun next() {
        val state = _uiState.value
        if (state.step == OnboardingStep.WELCOME && !repository.isOnboardingStartedTracked()) {
            ServiceLocator.analyticsTracker.trackOnboardingStarted()
            ServiceLocator.analyticsTracker.trackOnboardingStartedV3("organic")
            repository.setOnboardingStartedTracked(true)
        }
        if (state.step == OnboardingStep.PROMISE) {
            ServiceLocator.analyticsTracker.trackOnboardingGoalSelected("${state.promiseHours}_hours")
        }
        if (state.index < state.steps.lastIndex) moveTo(state.index + 1)
    }

    /** Returns false at the first step so the host can let the system handle back. */
    fun back(): Boolean {
        val state = _uiState.value
        // Once saved there is nothing to go back to: the epilogue's back finishes.
        if (state.saved) {
            complete()
            return true
        }
        if (state.index == 0) return false
        moveTo(state.index - 1)
        return true
    }

    private fun moveTo(index: Int) {
        _uiState.update { it.copy(index = index) }
        val step = _uiState.value.step
        if (!_uiState.value.saved) repository.setOnboardingCurrentStep(step.name)
        ServiceLocator.analyticsTracker.trackOnboardingStepViewed(step.name, index + 1)
        if (step == OnboardingStep.PERMISSIONS) {
            ServiceLocator.analyticsTracker.trackPermissionScreenViewed("checklist")
            ServiceLocator.analyticsTracker.trackOnboardingPermissionRequested("checklist")
        }
        if (step == OnboardingStep.HOME_APPS) {
            ServiceLocator.analyticsTracker.trackPermissionScreenViewed("launcher_set_default")
            ServiceLocator.analyticsTracker.trackOnboardingPermissionRequested("launcher_set_default")
        }
    }

    /**
     * Re-reads everything that can change behind the app's back — grants, default home,
     * sign-in — and re-plans the flow around the current step. Call on every resume.
     */
    fun refreshDeviceState() {
        val before = _uiState.value
        val granted = ZenPermission.grantedSet(context)
        (granted - before.granted).forEach { permission ->
            ServiceLocator.analyticsTracker.trackPermissionGranted(permission.analyticsKey)
            ServiceLocator.analyticsTracker.trackOnboardingPermissionGrantedV3(permission.analyticsKey)
            ServiceLocator.analyticsTracker.trackScreentimePermissionGranted(permission.analyticsKey)
            repository.recordPermissionGranted(permission.analyticsKey)
        }
        val signedIn = ServiceLocator.authProvider.isSignedIn()
        // Once the checklist is in the plan it stays for the session, so the user sees every
        // row tick and can step back to it; it's only added if it wasn't planned.
        val flowContext = OnboardingContext(
            isReturningUser = before.isReturningUser,
            isSignedIn = signedIn,
            hasRequiredPermissions = OnboardingStep.PERMISSIONS !in before.steps &&
                ZenPermission.hasAllRequired(granted),
            signInOnly = before.signInOnly
        )
        val (steps, index) = OnboardingFlow.reconcile(before.steps, before.step, flowContext)
        _uiState.update {
            it.copy(
                steps = steps,
                index = index,
                isSignedIn = signedIn,
                userCode = currentUserCode(),
                granted = granted,
                isDefaultLauncher = isDefaultLauncher()
            )
        }
        if (steps[index] != before.step) repository.setOnboardingCurrentStep(steps[index].name)

        // Becoming the home app restarts onboarding in a new home task, dropping the result
        // callback; the draft flag lets that fresh instance's first resume finish the job.
        if (OnboardingDraft.isAwaitingDefaultLauncher(context) && _uiState.value.isDefaultLauncher) {
            complete()
        }
    }

    /** The user asked to make ZenMode the home app; finish as soon as that's true. */
    fun onDefaultLauncherRequested() {
        OnboardingDraft.setAwaitingDefaultLauncher(context, true)
    }

    // ── Sign in ───────────────────────────────────────────────────

    fun setSigningIn(signingIn: Boolean) = _uiState.update { it.copy(signingIn = signingIn) }

    /** Signed in: the sign-in step drops out of the plan, landing the user on the next one. */
    fun onSignedIn() {
        _uiState.update { it.copy(signingIn = false, finished = it.signInOnly) }
        refreshDeviceState()
    }

    // ── Promise, circle, apps ─────────────────────────────────────

    fun setPromiseHours(hours: Int) {
        OnboardingDraft.setPromiseHours(context, hours)
        _uiState.update { it.copy(promiseHours = hours) }
    }

    fun onBuddyConnected(name: String) = _uiState.update { it.copy(connectedBuddyName = name) }

    fun toggleApp(key: String) {
        _uiState.update { it.copy(selectedApps = HomeAppSuggestions.toggle(it.selectedApps, key)) }
        OnboardingDraft.setSelectedApps(context, _uiState.value.selectedApps)
    }

    private fun loadApps() {
        viewModelScope.launch {
            val (apps, suggested) = withContext(Dispatchers.IO) { queryLaunchableApps() }
            _uiState.update { state ->
                // v2 pins (max 4) keep their places up front; suggestions fill the rest.
                val installed = apps.map { it.key }.toSet()
                val restored = OnboardingDraft.getSelectedApps(context)?.filter { it in installed }
                val existingPins = repository.getPinnedApps().filter { it in installed }
                state.copy(
                    apps = apps,
                    selectedApps = restored
                        ?: (existingPins + suggested).distinct().take(HomeAppSuggestions.HOME_APP_LIMIT)
                )
            }
            if (!_uiState.value.saved) OnboardingDraft.setSelectedApps(context, _uiState.value.selectedApps)
        }
    }

    private fun queryLaunchableApps(): Pair<List<HomeAppOption>, List<String>> {
        val pm = context.packageManager
        val iconPx = (48 * context.resources.displayMetrics.density).toInt()
        val activities = LauncherActivities.query(pm)
        val apps = activities
            .asSequence()
            .filter { it.activityInfo.packageName != context.packageName }
            .map { info ->
                HomeAppOption(
                    packageName = info.activityInfo.packageName,
                    label = info.loadLabel(pm).toString(),
                    icon = info.loadIcon(pm).toBitmap(iconPx, iconPx).asImageBitmap(),
                    key = LauncherActivities.selectionKey(info, activities)
                )
            }
            .sortedBy { it.label.lowercase() }
            .toList()

        val distracting = apps.map { it.packageName }
            .filter { DistractingApps.isDistracting(pm, it) }
            .toSet()
        val suggested = HomeAppSuggestions.suggest(
            installed = apps.map { HomeAppSuggestions.Candidate(it.packageName, it.label, it.key) },
            distracting = distracting,
            usageMinutes = weeklyUsageMinutes()
        )
        return apps to suggested
    }

    /** Big feed apps plus anything Android files under social, video or games. Kept out of the home suggestions. */
    /** Last 7 days of foreground minutes per app, or empty without usage access. */
    private fun weeklyUsageMinutes(): Map<String, Long> {
        if (ZenPermission.USAGE_ACCESS !in _uiState.value.granted) return emptyMap()
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
        val end = System.currentTimeMillis()
        return runCatching {
            usm.queryAndAggregateUsageStats(end - TimeUnit.DAYS.toMillis(7), end)
                .mapValues { TimeUnit.MILLISECONDS.toMinutes(it.value.totalTimeInForeground) }
        }.getOrDefault(emptyMap())
    }

    // ── Finish ────────────────────────────────────────────────────

    /** Saves everything the flow collected (once) and hands over to the home screen. */
    fun complete() {
        if (_uiState.value.finished || !save()) return
        _uiState.update { it.copy(finished = true) }
    }

    /**
     * Home apps' "Maybe later": the person keeps their own home screen. Onboarding is saved and
     * done here, so leaving to follow the Widgets how-to doesn't leave it half finished; the
     * Widgets epilogue follows.
     */
    fun keepOwnHomeScreen() {
        if (!save()) return
        savedStateHandle[KEY_SAVED_AT_WIDGETS] = true
        moveTo(_uiState.value.steps.indexOf(OnboardingStep.WIDGETS))
    }

    /**
     * Saves everything the flow collected and queues the celebration on the home screen, once.
     * False when a required grant went missing, which sends the person back to Permissions.
     */
    private fun save(): Boolean {
        val state = _uiState.value
        if (state.saved) return true
        // Grants can be revoked behind the app's back; never finish without the required ones.
        if (!ZenPermission.hasAllRequired(ZenPermission.grantedSet(context))) {
            returnToPermissions()
            return false
        }

        PromisePreferences.setDailyHours(context, state.promiseHours)
        // A fresh instance may finish before its app list loads; the draft has the picks.
        val selectedApps = state.selectedApps.ifEmpty { OnboardingDraft.getSelectedApps(context).orEmpty() }
        if (selectedApps.isNotEmpty()) {
            repository.savePinnedApps(selectedApps)
            if (AppGridPreferences.getAppCount(context) < selectedApps.size) {
                AppGridPreferences.setAppCount(context, HomeAppSuggestions.HOME_APP_LIMIT)
            }
        }

        if (state.isDefaultLauncher) {
            repository.recordPermissionGranted("launcher_set_default")
            ServiceLocator.analyticsTracker.trackPermissionGranted("launcher_set_default")
            ServiceLocator.analyticsTracker.trackOnboardingPermissionGrantedV3("launcher_set_default")
        }
        val startTime = repository.getOnboardingStartTime()
        val timeTakenSec = if (startTime > 0) ((System.currentTimeMillis() - startTime) / 1000).toInt() else 0
        ServiceLocator.analyticsTracker.trackSetupCompleted(timeTakenSec, repository.getGrantedPermissionsCount())
        ServiceLocator.analyticsTracker.trackOnboardingCompleted(timeTakenSec.toLong())
        repository.clearOnboardingMetrics()

        repository.setOnboardingComplete(true)
        repository.setOsOnboardingComplete(true)
        repository.clearOnboardingCurrentStep()
        repository.setEnteringCelebrationPending(true)
        HomeGuidePreferences.setPending(context, true)
        OnboardingDraft.clear(context)

        _uiState.update { it.copy(saved = true) }
        return true
    }

    private fun returnToPermissions() {
        val steps = OnboardingFlow.steps(
            currentContext(isReturningUser = _uiState.value.isReturningUser)
                .copy(hasRequiredPermissions = false)
        )
        _uiState.update { it.copy(steps = steps, granted = ZenPermission.grantedSet(context)) }
        moveTo(steps.indexOf(OnboardingStep.PERMISSIONS))
    }

    // ── Device reads ──────────────────────────────────────────────

    private fun currentContext(isReturningUser: Boolean) = OnboardingContext(
        isReturningUser = isReturningUser,
        isSignedIn = ServiceLocator.authProvider.isSignedIn(),
        hasRequiredPermissions = ZenPermission.hasAllRequired(ZenPermission.grantedSet(context))
    )

    private fun currentUserCode(): String? =
        repository.getUserUid() ?: ServiceLocator.authProvider.getCurrentUserId()

    fun isDefaultLauncher(): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val info = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return info?.activityInfo?.packageName == context.packageName
    }
}
