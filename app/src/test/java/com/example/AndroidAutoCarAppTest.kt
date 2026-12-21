package com.example

import android.app.Application
import android.content.Intent
import androidx.car.app.model.MessageTemplate
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.PaneTemplate
import androidx.car.app.testing.SessionController
import androidx.car.app.testing.TestCarContext
import androidx.test.core.app.ApplicationProvider
import com.example.androidauto.AutoCarAppService
import com.example.androidauto.AutoCarDataBridge
import com.example.androidauto.AutoCarSession
import com.example.androidauto.AutoMapSurfaceRenderer
import com.example.androidauto.AutoNavTarget
import com.example.androidauto.screens.AutoDashboardMenuScreen
import com.example.androidauto.screens.AutoDayDetailScreen
import com.example.androidauto.screens.AutoDriversScreen
import com.example.androidauto.screens.AutoGarageScreen
import com.example.androidauto.screens.AutoGroupScreen
import com.example.androidauto.screens.AutoHistoryScreen
import com.example.androidauto.screens.AutoNavigationHomeScreen
import com.example.androidauto.screens.AutoParkingScreen
import com.example.androidauto.screens.AutoPermissionsScreen
import com.example.androidauto.screens.AutoRadarScreen
import com.example.androidauto.screens.AutoRoutePickerScreen
import com.example.androidauto.screens.AutoRoutesScreen
import com.example.androidauto.screens.AutoStopDetailScreen
import com.example.androidauto.screens.AutoTrackingStatsScreen
import com.example.data.model.DaySessionEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AndroidAutoCarAppTest {

    @Test
    fun carAppServiceCreatesHostValidatorAndSession() {
        val service = Robolectric.setupService(AutoCarAppService::class.java)
        val validator = service.createHostValidator()
        assertNotNull(validator)

        val app = ApplicationProvider.getApplicationContext<Application>()
        val testCarContext = TestCarContext.createCarContext(app)
        val controller = SessionController(AutoCarSession(), testCarContext, Intent())
        assertNotNull(controller.session)
    }

    @Test
    fun allAndroidAutoTemplatesBuildWithoutHostConstraintViolations() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val carContext = TestCarContext.createCarContext(app)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val bridge = AutoCarDataBridge(carContext, scope)
        val renderer = AutoMapSurfaceRenderer(carContext, bridge)

        try {
            val perms = AutoPermissionsScreen(carContext, bridge).onGetTemplate()
            assertTrue(perms is MessageTemplate)

            val homeScreen = AutoNavigationHomeScreen(carContext, bridge, renderer)
            assertTrue(homeScreen.onGetTemplate() is NavigationTemplate)

            bridge.startNavigation(
                AutoNavTarget(
                    title = "Punkt testowy",
                    subtitle = "ul. Testowa 1",
                    latitude = 52.2297,
                    longitude = 21.0122
                )
            )
            assertTrue(homeScreen.onGetTemplate() is NavigationTemplate)
            bridge.stopNavigation()

            val menu = AutoDashboardMenuScreen(carContext, bridge).onGetTemplate()
            assertTrue(menu is GridTemplate)

            val tracking = AutoTrackingStatsScreen(carContext, bridge).onGetTemplate()
            assertTrue(tracking is PaneTemplate)

            val routes = AutoRoutesScreen(carContext, bridge).onGetTemplate()
            assertTrue(routes is ListTemplate)

            val routePicker = AutoRoutePickerScreen(carContext, bridge).onGetTemplate()
            assertTrue(routePicker is ListTemplate)

            val stopDetail = AutoStopDetailScreen(carContext, bridge, stopId = 1L).onGetTemplate()
            assertTrue(stopDetail is PaneTemplate)

            val radar = AutoRadarScreen(carContext, bridge).onGetTemplate()
            assertTrue(radar is ListTemplate)

            val parking = AutoParkingScreen(carContext, bridge).onGetTemplate()
            assertTrue(parking is PaneTemplate)

            val more = AutoDashboardMenuScreen(carContext, bridge, overflow = true).onGetTemplate() as GridTemplate
            assertTrue(more.singleList!!.items.isNotEmpty())

            val garage = AutoGarageScreen(carContext, bridge).onGetTemplate()
            assertTrue(garage is PaneTemplate)

            val group = AutoGroupScreen(carContext, bridge).onGetTemplate()
            assertTrue(group is ListTemplate)

            val history = AutoHistoryScreen(carContext, bridge).onGetTemplate()
            assertTrue(history is ListTemplate)

            val dayDetail = AutoDayDetailScreen(
                carContext,
                bridge,
                DaySessionEntity(
                    id = 1L,
                    dateString = "2026-12-18",
                    formattedDate = "18.12.2026",
                    startTime = 1700000000000L
                )
            ).onGetTemplate()
            assertTrue(dayDetail is PaneTemplate)

            val drivers = AutoDriversScreen(carContext, bridge).onGetTemplate()
            assertTrue(drivers is ListTemplate)
        } finally {
            renderer.destroy()
            bridge.destroy()
            scope.cancel()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
    }

    /** Lista trasy z numerami, ✓ i ✕ oraz karta celu muszą przejść kontrolę szablonów Android Auto. */
    @Test
    fun routeTemplatesWithStopsAreValid() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val routeRepo = com.example.data.routes.RouteRepository(app)
        val group = kotlinx.coroutines.runBlocking {
            routeRepo.importStops(
                List(5) { i -> com.example.data.routes.ImportedStop("Klient ${i + 1}", "ul. Długa ${i + 1}, Kraków", 50.06 + i * 0.01, 19.94, group = "Auto") },
                null, null
            )
            routeRepo.dao.getGroups().first { it.name == "Auto" }
        }
        com.example.data.routes.RoutePlanStore.setActiveGroup(app, group.id)
        val carContext = TestCarContext.createCarContext(app)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val bridge = AutoCarDataBridge(carContext, scope)
        val renderer = AutoMapSurfaceRenderer(carContext, bridge)
        try {
            val deadline = System.currentTimeMillis() + 10_000
            while (bridge.snapshot.value.allStops.count { it.groupId == group.id } < 5 && System.currentTimeMillis() < deadline) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                Thread.sleep(20)
            }
            val routes = AutoRoutesScreen(carContext, bridge).onGetTemplate() as ListTemplate
            assertTrue(routes.sectionedLists.size == 2)
            assertTrue(bridge.navigateToNextActiveRouteStop(group.id))
            val stop = bridge.snapshot.value.allStops.first { it.groupId == group.id }
            assertTrue(AutoStopDetailScreen(carContext, bridge, stop.id).onGetTemplate() is PaneTemplate)
            // Bez pozycji GPS karta celu pokazuje wczytywanie, a nie „1 m”
            val home = AutoNavigationHomeScreen(carContext, bridge, renderer).onGetTemplate() as NavigationTemplate
            val info = home.navigationInfo as androidx.car.app.navigation.model.RoutingInfo
            assertTrue(info.isLoading)
        } finally {
            com.example.data.routes.RoutePlanStore.setActiveGroup(app, null)
            renderer.destroy()
            bridge.destroy()
            scope.cancel()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
    }
}
