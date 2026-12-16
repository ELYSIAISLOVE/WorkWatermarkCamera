package com.watermark.camera.ui.camera

/** Surface rotations are quarter-turn constants [0,3]. */
internal fun cameraLabelStartAngle(previous: Int, current: Int): Float =
    (((previous - current + 6) % 4) - 2) * 90f
