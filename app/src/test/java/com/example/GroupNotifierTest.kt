package com.example

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.share.GroupEvent
import com.example.data.share.GroupInfo
import com.example.data.share.GroupMember
import com.example.data.share.GroupNotifier
import com.example.data.share.GroupSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GroupNotifierTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val nm get() = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private val members = listOf(
        GroupMember("me", "Marek", true, true, 52.0, 21.0, 5f, 0.0, 0f, 1),
        GroupMember("a", "Ania", false, true, 52.0, 21.0, 5f, 0.0, 0f, 1),
    )

    private fun snap(vararg events: GroupEvent) =
        GroupSnapshot(GroupInfo("g1", "Rodzina", "ABCDEF"), members, emptyList(), events.toList())

    private fun ev(id: Long, device: String, kind: GroupEvent.Kind = GroupEvent.Kind.ARRIVE, age: Int = 30) =
        GroupEvent(id, kind, device, if (device == "me") "Marek" else "Ania", "Dom", null, age)

    @Before fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.getSharedPreferences("group_notifier", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun firstRefreshOnlyRemembersThenNewEventsNotifyOnce() {
        GroupNotifier.process(app, snap(ev(1, "a")))
        assertEquals(0, shadowOf(nm).allNotifications.size)

        GroupNotifier.process(app, snap(ev(2, "a"), ev(1, "a")))
        assertEquals(1, shadowOf(nm).allNotifications.size)
        val title = shadowOf(shadowOf(nm).allNotifications.first()).contentTitle.toString()
        assertTrue(title, title.contains("Ania") && title.contains("Dom"))

        // To samo zdarzenie ponownie – bez nowego powiadomienia
        GroupNotifier.process(app, snap(ev(2, "a"), ev(1, "a")))
        assertEquals(1, shadowOf(nm).allNotifications.size)
    }

    @Test
    fun ownAndOldEventsDoNotNotify() {
        GroupNotifier.process(app, snap(ev(10, "a")))
        GroupNotifier.process(app, snap(ev(12, "me"), ev(11, "a", age = 3 * 3600), ev(10, "a")))
        assertEquals(0, shadowOf(nm).allNotifications.size)
    }
}
