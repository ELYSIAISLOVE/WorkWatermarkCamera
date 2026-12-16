package com.watermark.camera.ui.gallery

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GalleryDateRangeTest {
    @Test fun filtersUseCalendarDaysAcrossDaylightSavingChanges() {
        val today = GregorianCalendar(TimeZone.getTimeZone("America/New_York")).apply {
            clear()
            set(2026, Calendar.MARCH, 8, 12, 0, 0)
        }
        val bounds = requireNotNull(galleryDateRange(GalleryDateFilter.TODAY, today))
        assertEquals(23L * 3600 * 1000, bounds.second - bounds.first)
        assertEquals(12, today.get(Calendar.HOUR_OF_DAY))
        val week = requireNotNull(galleryDateRange(GalleryDateFilter.LAST_WEEK, today))
        assertEquals(bounds.second, week.second)
        assertEquals(7L * 24 * 3600 * 1000 - 3600 * 1000, week.second - week.first)
        assertNull(galleryDateRange(GalleryDateFilter.ALL, today))
    }
}
