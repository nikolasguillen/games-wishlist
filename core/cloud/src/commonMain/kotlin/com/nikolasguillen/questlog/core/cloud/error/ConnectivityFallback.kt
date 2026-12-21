package com.nikolasguillen.questlog.core.cloud.error

/**
 * Reports a failure nothing could explain as a connectivity failure when the device is offline.
 *
 * Credential Manager documents no exception type for "the network dropped", so the type of a failure cannot tell a
 * lost connection from any other fault. The device's connection at the moment of the failure is the signal the app
 * controls. "Nothing could explain" means [CloudException.Unknown], or an exception that is not a [CloudException] at
 * all: every classified outcome (a cancel, no account, a timeout, a collision, ...) already says what went wrong and is
 * returned untouched, and so is every failure while the device is online.
 *
 * The caller rethrows `CancellationException` before this runs, as `toCloudException()` does, so one is never passed in.
 *
 * @param isOnline whether the device could reach the internet when the failure arrived.
 * @return a [CloudException.Connectivity] wrapping this failure, or this failure itself.
 */
internal fun Throwable.reclassifyWhenOffline(isOnline: Boolean): Throwable = when {
    isOnline -> this
    this is CloudException && this !is CloudException.Unknown -> this
    else -> CloudException.Connectivity("Offline: ${this::class.simpleName}", this)
}
