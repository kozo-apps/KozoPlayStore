package io.github.kozoapps.kozoplaystore.installer

import android.content.Intent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

enum class InstallFailureKind {
    SIGNING_CONFLICT,
    INCOMPATIBLE,
    ABORTED,
    STORAGE,
    INVALID_APK,
    BLOCKED,
    UNKNOWN,
}

sealed interface InstallCallbackEvent {
    val repoFullName: String
    val packageName: String?

    data class PendingUserAction(
        override val repoFullName: String,
        override val packageName: String?,
        val confirmationIntent: Intent,
    ) : InstallCallbackEvent

    data class Success(
        override val repoFullName: String,
        override val packageName: String?,
    ) : InstallCallbackEvent

    data class Failure(
        override val repoFullName: String,
        override val packageName: String?,
        val kind: InstallFailureKind,
        val message: String,
    ) : InstallCallbackEvent
}

object InstallEventBus {
    private val _events = MutableSharedFlow<InstallCallbackEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<InstallCallbackEvent> = _events.asSharedFlow()

    fun emit(event: InstallCallbackEvent): Boolean = _events.tryEmit(event)
}
