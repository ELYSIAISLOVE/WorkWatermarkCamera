package com.watermark.camera.data.local

import android.app.Application
import android.content.Context
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkTemplate
import com.watermark.camera.data.project.WorkProject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], application = Application::class)
class WatermarkAppearancePersistenceTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Before fun clear() {
        assertTrue(context.getSharedPreferences("watermark_config", Context.MODE_PRIVATE).edit().clear().commit())
    }

    @Test fun restores_legacy_values_including_saved_size() = runBlocking {
        val prefs = context.getSharedPreferences("watermark_config", Context.MODE_PRIVATE)
        assertTrue(prefs.edit().putString("watermark_config_json", """{"fontScale":1.7,"transparency":0.42}""").commit())
        val restored = WatermarkConfigDataSource(context).loadConfig()
        assertEquals(1.7f, restored.fontScale, 0f)
        assertEquals(0.42f, restored.transparency, 0f)
    }

    @Test fun latest_slide_survives_reopen_and_an_older_configuration_write() = runBlocking {
        val before = WatermarkConfigDataSource(context)
        val old = before.loadConfig()
        repeat(40) {
            before.rememberSize(0.5f + it * 0.04f)
            before.rememberOpacity(0.3f + it * 0.01f)
        }
        before.rememberSize(1.63f)
        before.rememberOpacity(0.58f)
        assertTrue(before.saveConfig(old.copy(remark = "保留原配置内容")))
        val reopened = WatermarkConfigDataSource(context).loadConfig()
        assertEquals(1.63f, reopened.fontScale, 0f)
        assertEquals(0.58f, reopened.transparency, 0f)
        assertEquals("保留原配置内容", reopened.remark)
        val project = WorkProject("p1", "巡检", "一号楼", WatermarkTemplate.default()).applyTo(reopened)
        assertEquals(1.63f, project.fontScale, 0f)
        assertEquals(0.58f, project.transparency, 0f)
        assertEquals("巡检", project.projectName)
        assertEquals("", project.remark)
    }

    @Test fun resets_both_values_and_filters_invalid_input() = runBlocking {
        val store = WatermarkConfigDataSource(context)
        store.rememberSize(5f)
        store.rememberOpacity(0.44f)
        store.rememberSize(Float.NaN)
        store.rememberOpacity(Float.NEGATIVE_INFINITY)
        assertEquals(5f, store.loadConfig().fontScale, 0f)
        assertEquals(0.44f, store.loadConfig().transparency, 0f)
        assertTrue(store.resetConfig())
        assertEquals(WatermarkConfig(), WatermarkConfigDataSource(context).loadConfig())
    }
}
