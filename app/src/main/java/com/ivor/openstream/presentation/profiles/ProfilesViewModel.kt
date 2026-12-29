package com.ivor.openstream.presentation.profiles

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivor.openstream.R
import com.ivor.openstream.data.images.ProfilePhotos
import com.ivor.openstream.data.repository.ProfileRepository
import com.ivor.openstream.data.settings.AppSettingsStore
import com.ivor.openstream.domain.model.Profile
import com.ivor.openstream.presentation.player.session.PlaybackSession
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Profiles for the picker, the Home avatar and Settings → Profiles. */
@HiltViewModel
class ProfilesViewModel @Inject constructor(
    private val repository: ProfileRepository,
    private val playbackSession: PlaybackSession,
    private val settings: AppSettingsStore,
    private val photos: ProfilePhotos,
    @ApplicationContext private val context: Context
) : ViewModel() {

    val profiles: StateFlow<List<Profile>> = repository.profiles
        .map { it.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val activeProfile: StateFlow<Profile?> = repository.activeProfile

    /** Set once someone is picked on launch; the picker isn't asked for again this run. */
    private val launchChoiceMade = MutableStateFlow(false)

    /** "Who's watching?" on launch: only when there is more than one profile to choose from. */
    val showLaunchPicker: StateFlow<Boolean> = combine(repository.profiles, launchChoiceMade) { list, chosen ->
        !chosen && (list?.size ?: 0) >= 2
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Whether the active profile may be looked at yet. */
    enum class Access { LOADING, LOCKED, OPEN }

    /** Profiles whose PIN isn't needed right now; leaving one takes it out again. */
    private val unlocked = MutableStateFlow(emptySet<Long>())

    /**
     * A profile with a PIN is locked until that is entered, once each time the app opens or someone
     * switches to it. However it became the active one: on launch, or because another was deleted.
     */
    val access: StateFlow<Access> = combine(repository.activeProfile, unlocked) { active, open ->
        when {
            active == null -> Access.LOADING
            active.hasPin && active.id !in open -> Access.LOCKED
            else -> Access.OPEN
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Access.LOADING)

    init {
        viewModelScope.launch {
            repository.activeProfile.filterNotNull().collect { active ->
                // One without a PIN counts as unlocked, so giving it one doesn't lock out who just did.
                unlocked.update { open -> if (!active.hasPin || active.id in open) setOf(active.id) else emptySet() }
            }
        }
    }

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** Makes [id] the active profile, its PIN already checked if it has one. Switching ends what's playing, since it belongs to the last one. */
    fun select(id: Long) {
        launchChoiceMade.value = true
        unlocked.update { it + id }
        if (repository.activeProfileId.value == id) return
        playbackSession.stop()
        repository.switchTo(id)
    }

    fun dismissLaunchPicker() {
        launchChoiceMade.value = true
    }

    /** Copies a picked photo into the app; its name, or null when it can't be opened. */
    suspend fun addPhoto(source: Uri): String? = photos.add(source)

    fun create(name: String, avatar: String, isKids: Boolean) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.create(name, avatar, isKids) }
    }

    /** Makes a profile and hands it over once it can be switched to. */
    fun create(name: String, avatar: String, isKids: Boolean, onCreated: (Profile) -> Unit) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = repository.create(name, avatar, isKids)
            onCreated(repository.profiles.filterNotNull().first { list -> list.any { it.id == id } }.first { it.id == id })
        }
    }

    fun update(id: Long, name: String, avatar: String, isKids: Boolean) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.update(id, name, avatar, isKids) }
    }

    fun delete(profile: Profile) {
        viewModelScope.launch {
            if (profile.id == repository.activeProfileId.value) playbackSession.stop()
            if (!repository.delete(profile.id)) _messages.tryEmit(context.getString(R.string.pf_keep_one))
            else _messages.tryEmit(context.getString(R.string.pf_deleted, profile.name))
        }
    }

    /** Stores a new PIN for [id]; emits pin_saved, or pin_mismatch when the code isn't 4-8 digits. */
    fun setPin(id: Long, pin: String) {
        viewModelScope.launch {
            if (repository.setPin(id, pin)) _messages.tryEmit(context.getString(R.string.pin_saved))
            else _messages.tryEmit(context.getString(R.string.pin_mismatch))
        }
    }

    fun clearPin(id: Long) {
        viewModelScope.launch {
            repository.clearPin(id)
            _messages.tryEmit(context.getString(R.string.pin_removed))
        }
    }

    /** Checks a PIN without emitting messages; the caller formats Locked/Wrong itself. */
    suspend fun checkPin(profile: Profile, pin: String): PinCheck {
        if (repository.verifyPin(profile, pin)) return PinCheck.Ok
        val secondsLeft = (settings.pinLockoutUntil(profile.id) - System.currentTimeMillis() + 999) / 1000
        return if (secondsLeft > 0) PinCheck.Locked(secondsLeft) else PinCheck.Wrong
    }

    /** True when a kids profile needs the parental PIN (set in Settings) to be left. */
    val hasKidsLock: StateFlow<Boolean> = settings.hasKidsLock

    /**
     * Checks the parental PIN, with the same lockout as a profile PIN: five wrong tries lock it
     * for a while, and the count survives restarts.
     */
    fun checkKidsLock(pin: String): PinCheck {
        val now = System.currentTimeMillis()
        val lockedUntil = settings.pinLockoutUntil(KIDS_LOCK_ID)
        if (lockedUntil > now) return PinCheck.Locked((lockedUntil - now + 999) / 1000)
        if (settings.verifyKidsLock(pin)) {
            settings.clearPinLockout(KIDS_LOCK_ID)
            return PinCheck.Ok
        }
        val attempts = settings.pinAttempts(KIDS_LOCK_ID) + 1
        return if (attempts >= KIDS_LOCK_MAX_ATTEMPTS) {
            settings.setPinAttempts(KIDS_LOCK_ID, 0)
            settings.setPinLockout(KIDS_LOCK_ID, now + KIDS_LOCK_LOCKOUT_MS)
            PinCheck.Locked(KIDS_LOCK_LOCKOUT_MS / 1000)
        } else {
            settings.setPinAttempts(KIDS_LOCK_ID, attempts)
            PinCheck.Wrong
        }
    }

    sealed interface PinCheck {
        data object Ok : PinCheck
        data object Wrong : PinCheck
        data class Locked(val secondsLeft: Long) : PinCheck
    }
}

/** Attempt counting for the parental PIN, kept apart from every real profile id. */
private const val KIDS_LOCK_ID = -1L
private const val KIDS_LOCK_MAX_ATTEMPTS = 5
private const val KIDS_LOCK_LOCKOUT_MS = 60_000L
