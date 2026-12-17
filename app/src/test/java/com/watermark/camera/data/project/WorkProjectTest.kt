package com.watermark.camera.data.project

import android.app.Application
import androidx.room.Room
import com.watermark.camera.data.local.AppDatabase
import com.watermark.camera.data.model.WatermarkConfig
import com.watermark.camera.data.model.WatermarkTemplate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], application = Application::class)
class WorkProjectTest {
    @Test fun switchDoesNotCarryTransientFieldsOrLocation() {
        val original = WatermarkConfig(
            name = "巡检员", projectName = "A 店", customTitle = "A 店",
            remark = "A 店门窗已修", fieldsJson = """{"GENERAL_content":"A 店"}""",
            location = "A 店地址", transparency = 0.6f,
        )
        val next = WorkProject("b", "B 店", "", WatermarkTemplate.ENGINEERING).applyTo(original)
        assertEquals("B 店", next.projectName)
        assertEquals(WatermarkTemplate.ENGINEERING, next.template)
        assertEquals("", next.remark)
        assertEquals("", next.location)
        assertEquals("{}", next.fieldsJson)
        assertEquals(0.6f, next.transparency)
        assertEquals("A 店门窗已修", original.remark)
    }

    @Test fun persistsOnlyPresetAndRejectsDanglingSurrogate() {
        val store = WorkProjects(RuntimeEnvironment.getApplication())
        val preset = store.preset(" B 店 ", " 现场\n ", WatermarkTemplate.GENERAL)
        store.save(listOf(preset))
        assertEquals(listOf(preset), store.load())
        assertEquals("B 店", preset.name)
        assertEquals("现场", preset.place)
        val bounded = projectLabel("工".repeat(39) + "😀")
        assertEquals(39, bounded.length)
        assertFalse(bounded.any { Character.isSurrogate(it) })
    }

    @Test fun deletionFreezesProjectIdentityForAlbumsWithoutUsingAnActiveSlot() {
        val app = RuntimeEnvironment.getApplication()
        val store = WorkProjects(app)
        val original = store.preset("A 店", "门厅", WatermarkTemplate.GENERAL)
        val second = store.preset("B 店", "", WatermarkTemplate.ENGINEERING)
        store.save(listOf(original, second))
        assertTrue(store.remove(original.id))
        assertFalse(store.remove(original.id))
        assertEquals(listOf(second), WorkProjects(app).load())
        val archived = WorkProjects(app).load(includeRemoved = true).first()
        assertEquals(original.copy(removed = true), archived)
        assertNull(store.renameOrMove(original.id, "旧店", ""))
        val replacement = store.preset(original.name, "新地址", WatermarkTemplate.GENERAL)
        assertFalse(replacement.id == original.id)
        store.save(listOf(replacement) + store.load(includeRemoved = true))
        assertEquals(listOf(replacement, second), store.load())
        assertEquals(3, store.load(includeRemoved = true).size)
    }

    @Test fun editingKeepsProjectIdAndDoesNotOverwriteAnotherProject() {
        val store = WorkProjects(RuntimeEnvironment.getApplication())
        val a = store.preset("A 店", "", WatermarkTemplate.GENERAL)
        val b = store.preset("B 店", "", WatermarkTemplate.GENERAL)
        store.save(listOf(a, b))
        assertNull(store.renameOrMove(a.id, " B 店 ", "二楼"))
        assertEquals(listOf(a, b), store.load())
        assertEquals(a.copy(name = "南区店", place = "二楼"), store.renameOrMove(a.id, " 南区店 ", " 二楼 "))
        assertEquals(a.id, store.load().first().id)
    }

    @Test fun upgradesVersionOneWithoutLosingPhotosAndFiltersOnlyMatchingProjectAndDate() = runBlocking<Unit> {
        val app = RuntimeEnvironment.getApplication()
        val name = "project-test-${UUID.randomUUID()}.db"
        app.openOrCreateDatabase(name, 0, null).use { old ->
            old.execSQL("""
                CREATE TABLE photos (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                  uri TEXT NOT NULL, filePath TEXT, fileName TEXT NOT NULL, timestamp INTEGER NOT NULL,
                  width INTEGER NOT NULL, height INTEGER NOT NULL, hasWatermark INTEGER NOT NULL,
                  hasExifVerification INTEGER NOT NULL, latitude REAL, longitude REAL, watermarkConfigJson TEXT)
            """.trimIndent())
            old.execSQL("INSERT INTO photos(uri,fileName,timestamp,width,height,hasWatermark,hasExifVerification) VALUES('legacy','old.jpg',7,4,3,1,1)")
            old.version = 1
        }
        try {
            val db = Room.databaseBuilder(app, AppDatabase::class.java, name)
                .addMigrations(AppDatabase.MIGRATION_1_2).allowMainThreadQueries().build()
            try {
                    val dao = db.photoDao()
                    val old = requireNotNull(dao.getPhotoByUri("legacy"))
                    assertNull(old.workProjectId)
                    dao.insert(old.copy(id = 0, uri = "a-first", timestamp = 10, workProjectId = "a"))
                    dao.insert(old.copy(id = 0, uri = "b", timestamp = 11, workProjectId = "b"))
                    dao.insert(old.copy(id = 0, uri = "a-last", timestamp = 12, workProjectId = "a"))
                    assertEquals(listOf("a-first"), dao.orderedProjectUris("a", 10, 12))
                    assertEquals(listOf("a-last", "a-first"), dao.orderedProjectUris("a", 0, 20))
                    assertEquals(listOf("a-last", "b", "a-first", "legacy"), dao.orderedUris())
            } finally { db.close() }
        } finally {
            app.deleteDatabase(name)
        }
    }

    @Test fun projectFilterUsesProjectAndTimeIndex() = runBlocking<Unit> {
        val app = RuntimeEnvironment.getApplication()
        val room = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            val db = room.openHelper.writableDatabase
            val plan = "EXPLAIN QUERY PLAN SELECT uri FROM photos WHERE workProjectId = ? AND timestamp >= ? AND timestamp < ? ORDER BY timestamp DESC, id DESC"
            db.query(plan, arrayOf<Any>("a", 0L, 100L)).use { cursor ->
                val lines = buildList<String> {
                    while (cursor.moveToNext()) add(cursor.getString(cursor.columnCount - 1))
                }
                assertTrue(lines.toString(), lines.any { it.contains("index_photos_workProjectId_timestamp") })
            }
        } finally { room.close() }
    }

}
