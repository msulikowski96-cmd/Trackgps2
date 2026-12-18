package com.example.androidauto.screens

import android.Manifest
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.ParkedOnlyOnClickListener
import androidx.car.app.model.Template
import com.example.R
import com.example.androidauto.AutoCarDataBridge

/**
 * Ekran prośby o uprawnienia lokalizacji GPS wymagane przez Android Auto.
 */
class AutoPermissionsScreen(
    carContext: CarContext,
    private val bridge: AutoCarDataBridge
) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val grantAction = Action.Builder()
            .setTitle("Nadaj GPS na telefonie")
            .setBackgroundColor(CarColor.PRIMARY)
            .setOnClickListener(
                ParkedOnlyOnClickListener.create {
                    carContext.requestPermissions(
                        listOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    ) { granted, _ ->
                        if (granted.isNotEmpty()) {
                            bridge.showCarToast("Uprawnienia GPS nadane")
                            screenManager.pop()
                        } else {
                            bridge.showCarToast("Otwórz aplikację na telefonie, aby nadać GPS")
                        }
                    }
                }
            )
            .build()

        val skipAction = Action.Builder()
            .setTitle("Kontynuuj bez GPS")
            .setOnClickListener { screenManager.pop() }
            .build()

        return MessageTemplate.Builder(
            "Aby rejestrować trasę, wyświetlać mapę oraz ostrzegać przed fotoradarami, zaakceptuj dostęp do lokalizacji na ekranie telefonu."
        )
            .setTitle("Wymagany dostęp do GPS")
            .setIcon(carIcon(carContext, R.drawable.ic_car_recenter))
            .addAction(grantAction)
            .addAction(skipAction)
            .build()
    }
}
