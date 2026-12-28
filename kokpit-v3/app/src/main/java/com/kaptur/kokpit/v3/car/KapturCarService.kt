package com.kaptur.kokpit.v3.car

import androidx.car.app.CarAppService
import androidx.car.app.Session
import androidx.car.app.Screen
import androidx.car.app.validation.HostValidator
import androidx.car.app.CarContext
import androidx.car.app.model.*
import androidx.car.app.navigation.model.NavigationTemplate

class KapturCarService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    override fun onCreateSession(): Session = KapturSession()
}
private class KapturSession : Session() {
    override fun onCreateScreen(intent: android.content.Intent): Screen = KapturHomeScreen(carContext)
}
private class KapturHomeScreen(context: CarContext) : Screen(context) {
    override fun onGetTemplate(): Template {
        val pane = Pane.Builder()
            .addRow(Row.Builder().setTitle("Kaptur Kokpit").addText("Araç içi medya ve sesli asistan").build())
            .addRow(Row.Builder().setTitle("Radyo").addText("Türkçe radyo istasyonları").setBrowsable(true).setOnClickListener { screenManager.push(KapturInfoScreen(carContext, "Radyo", "Radyo istasyonları medya oturumundan oynatılır.")) }.build())
            .addRow(Row.Builder().setTitle("TV / IPTV").addText("Medya kaynakları").setBrowsable(true).setOnClickListener { screenManager.push(KapturInfoScreen(carContext, "TV / IPTV", "Video içerikleri araç hareket halindeyken gösterilmez.")) }.build())
            .addRow(Row.Builder().setTitle("Sesli Asistan").addText("Gemini destekli asistan telefondan kullanılabilir").build())
            .build()
        return PaneTemplate.Builder(pane).setTitle("KAPTUR KOKPİT").setHeaderAction(Action.APP_ICON).build()
    }
}
private class KapturInfoScreen(context: CarContext, private val title: String, private val detail: String) : Screen(context) {
    override fun onGetTemplate(): Template = PaneTemplate.Builder(Pane.Builder().addRow(Row.Builder().setTitle(detail).build()).build()).setTitle(title).setHeaderAction(Action.BACK).build()
}
