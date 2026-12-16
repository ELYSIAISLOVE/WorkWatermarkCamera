package com.watermark.camera.data.collage

/** Draw literal user text, without hidden line breaks, overrides or invalid surrogate halves. */
internal fun collageLabel(value: String, limit: Int): String {
    val out = StringBuilder(limit + 4)
    var i = 0
    var n = 0
    // Input can be pasted or imported independently of the visual editor; cap scan work too.
    val stop = minOf(value.length, maxOf(64, limit * 6))
    while (i < stop && n < limit) {
        val cp = value.codePointAt(i)
        i += Character.charCount(cp)
        when {
            cp in 0xd800..0xdfff || cp in 0x202a..0x202e || cp in 0x2066..0x2069 ||
                cp == 0x200e || cp == 0x200f || cp == 0x061c || cp == 0xfeff -> Unit
            Character.isWhitespace(cp) -> { out.append(' '); n++ }
            !Character.isISOControl(cp) -> { out.appendCodePoint(cp); n++ }
        }
    }
    return out.toString()
}

internal fun CollageHeading.bounded(): CollageHeading = CollageHeading(
    collageLabel(title, 32), collageLabel(project, 38), collageLabel(note, 38), collageLabel(date, 24),
)
