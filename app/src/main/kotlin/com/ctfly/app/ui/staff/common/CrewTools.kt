package com.ctfly.app.ui.staff.common

import android.content.Intent
import com.ctfly.app.database.remote.profileId
import com.ctfly.app.database.remote.rows
import com.ctfly.app.database.remote.text
import com.ctfly.app.state.AppViewModel
import org.json.JSONObject

fun AppViewModel.openForm(type: String, initial: JSONObject = JSONObject()) {
    val form = JSONObject(initial.toString())
    if (type == "save_event") {
        if (!form.has("fee_rm") && form.has("fee"))
            form.put("fee_rm", String.format(java.util.Locale.US, "%.2f", form.optInt("fee") / 100.0))
        val originalDates = JSONObject()
        for (key in listOf("starts_at", "registration_closes_at")) {
            originalDates.put(key, form.text(key))
        }
        set("formOriginalDates", originalDates.toString())
    }
    set("formType", type)
    set("formData", form.toString())
    set("dialog", "form")
}

fun AppViewModel.person(id: String) =
    rows("people").find { it.profileId() == id }?.text("name") ?: id.take(8)

fun shareText(context: android.content.Context, title: String, text: String) {
    context.startActivity(
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, text)
            },
            title,
        )
    )
}
