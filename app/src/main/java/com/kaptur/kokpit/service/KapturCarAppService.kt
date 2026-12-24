package com.kaptur.kokpit.service

import android.content.Intent
import android.util.Log
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import com.kaptur.kokpit.KapturApp
import com.kaptur.kokpit.ui.MainActivity

/**
 * Android Auto Car App Library integration so Kaptur Kokpit appears on Android Auto
 * with quick access to Radio, TV, Prayer Times, Saved Locations (Ev / İş / Araba), and Voice Assistant.
 */
class KapturCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = KapturMainCarScreen(carContext)
    }
}

class KapturMainCarScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        // A bad preference value or an unavailable app singleton must not take down
        // the complete Android Auto surface. Keep a minimal, valid fallback screen.
        return try {
            buildMainTemplate()
        } catch (error: Exception) {
            Log.e("KapturCarApp", "Android Auto template failed", error)
            ListTemplate.Builder()
                .setTitle("Kaptur Kokpit")
                .setHeaderAction(Action.APP_ICON)
                .setSingleList(
                    ItemList.Builder()
                        .addItem(
                            Row.Builder()
                                .setTitle("Kokpit şu anda açılamadı")
                                .addText("Telefondan uygulamayı açıp tekrar deneyin.")
                                .build()
                        )
                        .build()
                )
                .build()
        }
    }

    private fun buildMainTemplate(): Template {
        val prefs = KapturApp.instance.prefs
        val list = ItemList.Builder()

        list.addItem(
            Row.Builder()
                .setTitle("📻 Canlı Radyo")
                .addText("KRAL FM, TRT FM, Power POP ve fazlası")
                .setOnClickListener { openPhoneScreen("RADIO") }
                .build()
        )
        list.addItem(
            Row.Builder()
                .setTitle("📺 Canlı TV & IPTV")
                .addText("mola.m3u Türkçe kanallar")
                .setOnClickListener { openPhoneScreen("TV") }
                .build()
        )
        list.addItem(
            Row.Builder()
                .setTitle("🕌 Namaz Vakitleri")
                .addText("${prefs.prayerCity} • Ezan: ${if (prefs.ezanEnabled) "Açık" else "Kapalı"}")
                .setOnClickListener { openPhoneScreen("DASHBOARD") }
                .build()
        )
        prefs.getPlace("home")?.let { home ->
            list.addItem(
                Row.Builder()
                    .setTitle("🏠 Eve Git (${home.label})")
                    .addText("Rota başlat")
                    .setOnClickListener { openPhoneScreen("MAP") }
                    .build()
            )
        }
        prefs.getPlace("car")?.let { car ->
            list.addItem(
                Row.Builder()
                    .setTitle("🚗 Arabam (${car.label})")
                    .addText("Park konumuna git")
                    .setOnClickListener { openPhoneScreen("MAP") }
                    .build()
            )
        }
        list.addItem(
            Row.Builder()
                .setTitle("🎙️ Sesli Komut (${prefs.wakeWord})")
                .addText("AI Asistanı başlat")
                .setOnClickListener { openPhoneScreen("VOICE") }
                .build()
        )

        return ListTemplate.Builder()
            .setTitle("${prefs.brandName} Kokpit")
            .setHeaderAction(Action.APP_ICON)
            .setSingleList(list.build())
            .build()
    }

    private fun openPhoneScreen(screen: String) {
        val intent = Intent(carContext, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("open_screen", screen)
        }
        try {
            carContext.startActivity(intent)
        } catch (error: Exception) {
            Log.e("KapturCarApp", "Unable to open phone screen: $screen", error)
            invalidate()
        }
    }
}
