package com.skindows.freeform

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.skindows.freeform.core.DeviceCapabilities
import com.skindows.freeform.core.WindowLaunchMode
import com.skindows.freeform.database.DatabaseMigrations
import com.skindows.freeform.database.MyDatabase
import com.skindows.freeform.database.WindowProfileEntity
import com.skindows.freeform.diagnostics.LocalLogRepository
import com.skindows.freeform.receiver.StartFreeformReceiver
import com.skindows.freeform.shizuku.ControlService
import com.skindows.freeform.shizuku.ShizukuCommandExecutor
import com.skindows.freeform.shizuku.ShizukuManager
import com.skindows.freeform.shizuku.ShizukuWindowBridge
import com.skindows.freeform.utils.PackageUtils
import com.skindows.freeform.window.FreeformLaunchBoundsHelper
import com.skindows.freeform.window.WindowController
import com.skindows.freeform.window.WindowRepository
import com.skindows.freeform.window.WindowState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w800dp-h1280dp-xhdpi")
class SkindowsCoreRobolectricTest {

    @Test
    fun `local log repository bounds entries to 200`() {
        val logs = LocalLogRepository(maxEntries = 200)
        repeat(260) { i ->
            logs.logInfo("Test", "Mensaje #$i")
        }
        val entries = logs.entries.value
        assertEquals(200, entries.size)
        assertTrue(entries.first().message.contains("#259"))
        assertTrue(entries.last().message.contains("#60"))
    }

    @Test
    fun `window repository tracks z order taskId lookup and top active window`() {
        val repo = WindowRepository()
        val c1 = FakeWindowController("w1", taskId = 101, "com.one")
        val c2 = FakeWindowController("w2", taskId = 102, "com.two")
        repo.register(c1)
        repo.register(c2)

        assertTrue(repo.isTopWindow("w2"))
        assertFalse(repo.isTopWindow("w1"))
        assertEquals("w1", repo.findByTaskId(101)?.windowId)
        assertEquals("w2", repo.findByTaskId(102)?.windowId)

        repo.markBroughtToFront("w1")
        assertTrue(repo.isTopWindow("w1"))
        assertEquals(listOf("w1", "w2"), repo.windows.value.map { it.windowId })

        c1.minimizeToBubble()
        assertTrue(repo.isTopWindow("w2"))

        repo.unregister("w1")
        assertNull(repo.findByTaskId(101))
    }

    @Test
    fun `launch bounds helper computes initial Rect only without forcing ratios`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val helper = FreeformLaunchBoundsHelper(context)

        val r0 = helper.computeSuggestedLaunchBounds(widthDp = 340, heightDp = 520, cascadeOffsetIndex = 0)
        val r1 = helper.computeSuggestedLaunchBounds(widthDp = 340, heightDp = 520, cascadeOffsetIndex = 1)
        assertTrue(r0.width() > 0 && r0.height() > 0)
        assertTrue(r1.left > r0.left)
        assertTrue(r1.top > r0.top)
    }

    @Test
    fun `shizuku window bridge builds native windowingMode 5 command with bounds`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val logs = LocalLogRepository()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val manager = ShizukuManager(context, logs, scope)
        val bridge = ShizukuWindowBridge(manager, ShizukuCommandExecutor(manager), logs)

        val cmd = bridge.buildNativeFreeformCommand(
            packageName = "com.android.gallery3d",
            activityName = "com.android.gallery3d.app.GalleryActivity",
            userId = 0,
            initialBounds = Rect(120, 180, 920, 1380),
            deepLinkUri = Uri.parse("https://example.com/item"),
            action = Intent.ACTION_VIEW
        )

        assertNotNull(cmd)
        assertTrue(cmd!!.contains("am start"))
        assertTrue(cmd.contains("--windowingMode 5"))
        assertTrue(cmd.contains("--bounds 120,180,920,1380"))
        assertTrue(cmd.contains("-n com.android.gallery3d/com.android.gallery3d.app.GalleryActivity"))

        assertNull(
            bridge.buildNativeFreeformCommand(
                packageName = "bad; rm -rf",
                activityName = "Main",
                userId = 0
            )
        )
    }

    @Test
    fun `device capabilities reports OEM notes and native freeform flags`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val logs = LocalLogRepository()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val manager = ShizukuManager(context, logs, scope)
        val caps = DeviceCapabilities(context, manager)

        Settings.Global.putInt(context.contentResolver, "enable_freeform_support", 1)
        Settings.Global.putInt(context.contentResolver, "force_resizable_activities", 1)

        val status = caps.inspect()
        assertTrue(status.hasFreeformSettingsFlag)
        assertTrue(status.forceResizableActivitiesEnabled)
        assertEquals(WindowLaunchMode.NATIVE_FREEFORM, status.recommendedLaunchMode)
        assertTrue(caps.buildOemCompatibilityNote("Xiaomi", Build.VERSION.SDK_INT, true, true, true).contains("MIUI"))
        assertTrue(caps.buildOemCompatibilityNote("Samsung", Build.VERSION.SDK_INT, true, true, true).contains("OneUI"))
    }

    @Test
    fun `package utils inspects ActivityInfo resizeMode compatibility`() {
        val unresizable = ActivityInfo().apply {
            val field = ActivityInfo::class.java.getField("resizeMode")
            field.setInt(this, 0)
        }
        val resizable = ActivityInfo().apply {
            val field = ActivityInfo::class.java.getField("resizeMode")
            field.setInt(this, 2)
        }
        assertFalse(PackageUtils.inspectActivityInfoResizable(unresizable))
        assertTrue(PackageUtils.inspectActivityInfoResizable(resizable))
    }

    @Test
    fun `migration 5 to 6 preserves existing freeform apps and creates window profiles`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "test_skindows_mig_5_6.db"
        context.deleteDatabase(dbName)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE `freeform_apps` (" +
                                "`package_name` TEXT NOT NULL, " +
                                "`user_id` INTEGER NOT NULL DEFAULT 0, " +
                                "`sort_num` INTEGER NOT NULL DEFAULT 0, " +
                                "`is_favorite` INTEGER NOT NULL DEFAULT 1, " +
                                "PRIMARY KEY(`package_name`, `user_id`))"
                        )
                        db.execSQL(
                            "CREATE TABLE `notification_apps` (" +
                                "`package_name` TEXT NOT NULL, " +
                                "`user_id` INTEGER NOT NULL DEFAULT 0, " +
                                "PRIMARY KEY(`package_name`, `user_id`))"
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val rawDb = helper.writableDatabase
        rawDb.execSQL(
            "INSERT INTO `freeform_apps` (`package_name`, `user_id`, `sort_num`, `is_favorite`) " +
                "VALUES ('com.example.preserved', 0, 3, 1)"
        )
        rawDb.close()
        helper.close()

        val migratedDb = Room.databaseBuilder(context, MyDatabase::class.java, dbName)
            .addMigrations(*DatabaseMigrations.ALL)
            .allowMainThreadQueries()
            .build()

        val preserved = migratedDb.freeFormAppsDao().getApp("com.example.preserved", 0)
        assertNotNull(preserved)
        assertEquals(3, preserved?.sortNum)
        assertEquals(true, preserved?.isFavorite)

        migratedDb.windowProfileDao().upsert(
            WindowProfileEntity(
                packageName = "com.example.preserved",
                userId = 0,
                widthDp = 360,
                heightDp = 580
            )
        )
        val profile = migratedDb.windowProfileDao().getProfile("com.example.preserved", 0)
        assertNotNull(profile)
        assertEquals(360, profile?.widthDp)

        migratedDb.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `start freeform receiver safely ignores invalid package names`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val receiver = StartFreeformReceiver()

        receiver.onReceive(
            context,
            Intent(StartFreeformReceiver.ACTION_START_FREEFORM).apply {
                putExtra(StartFreeformReceiver.EXTRA_PACKAGE_NAME, "bad package; rm -rf")
            }
        )
        receiver.onReceive(
            context,
            Intent("com.evil.WRONG_ACTION").apply {
                putExtra(StartFreeformReceiver.EXTRA_PACKAGE_NAME, "com.android.settings")
            }
        )
        receiver.onReceive(
            context,
            Intent(StartFreeformReceiver.ACTION_START_FREEFORM).apply {
                putExtra(StartFreeformReceiver.EXTRA_PACKAGE_NAME, "com.android.settings")
                putExtra(StartFreeformReceiver.EXTRA_ACTIVITY_NAME, "Main; reboot")
            }
        )
        receiver.onReceive(context, null)
    }

    @Test
    fun `control service runShellProcess drains large stdout without deadlocking and caps output`() {
        val service = ControlService()
        val (exitCode, output) = service.runShellProcess("seq 1 25000")
        assertEquals(0, exitCode)
        assertTrue("Output must be non-empty", output.isNotEmpty())
        assertTrue(
            "Captured output must be capped at 64KB, actual=${output.toByteArray(Charsets.UTF_8).size}",
            output.toByteArray(Charsets.UTF_8).size <= 64 * 1024
        )
    }

    private class FakeWindowController(
        override val windowId: String,
        taskId: Int,
        pkg: String
    ) : WindowController {
        private var state = WindowState(
            windowId = windowId,
            taskId = taskId,
            displayId = 0,
            packageName = pkg,
            appName = pkg,
            activityName = "$pkg.MainActivity",
            userId = 0,
            boundsLeft = 100,
            boundsTop = 200,
            boundsRight = 900,
            boundsBottom = 1400,
            launchMode = WindowLaunchMode.SHIZUKU_FREEFORM
        )

        override fun currentState(): WindowState = state
        override fun bringToFront() = Unit
        override fun minimizeToBubble() { state = state.copy(isMinimized = true) }
        override fun restoreFromBubble() { state = state.copy(isMinimized = false) }
        override fun setTemporarilyHidden(hidden: Boolean) = Unit
        override fun onScreenConfigurationChanged() = Unit
        override fun detachBarAndUntrack() = Unit
    }
}
