package com.watermark.camera.util

internal data class FirstGuideState(val onboardingSeen: Boolean, val pending: Boolean) {
    enum class Entry { PERMISSION_INTRO, GUIDE, CAMERA }

    val entry: Entry get() = when {
        !onboardingSeen -> Entry.PERMISSION_INTRO
        pending -> Entry.GUIDE
        else -> Entry.CAMERA
    }

    fun completePermissions(firstInstallTime: Long, lastUpdateTime: Long): FirstGuideState =
        if (onboardingSeen) this else FirstGuideState(
            onboardingSeen = true,
            pending = firstInstallTime > 0L && firstInstallTime == lastUpdateTime,
        )

    fun dismissGuide(): FirstGuideState = copy(pending = false)
}
