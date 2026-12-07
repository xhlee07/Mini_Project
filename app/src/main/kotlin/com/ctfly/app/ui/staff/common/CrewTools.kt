package com.ctfly.app.ui.staff.common

import android.content.Intent
import com.ctfly.app.database.remote.profileId
import com.ctfly.app.database.remote.rows
import com.ctfly.app.database.remote.text
import com.ctfly.app.domain.CafeZone
import com.ctfly.app.state.AppViewModel
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import org.json.JSONObject

private fun JSONObject.scheduleStaffKey(): String =
    listOf("profile_id", "staff_id", "user_id", "id").firstNotNullOfOrNull { key ->
        text(key).takeIf { it.isNotBlank() }
    }.orEmpty()

private fun JSONObject.activeCrew(): Boolean {
    if (text("role") != "staff") return false
    if (has("active") && !isNull("active") && !optBoolean("active", true)) return false
    return true
}

/** Staff the existing schedule and weekly-roster checks can accept. */
fun AppViewModel.assignableStaff(): List<Pair<String, String>> {
    val listed =
        rows("people").mapNotNull { person ->
            if (!person.activeCrew()) return@mapNotNull null
            val id = person.scheduleStaffKey()
            if (id.isBlank()) null else id to person.text("name").ifBlank { "Staff" }
        }
    val self = signedInProfileId
    val yourself =
        if (self.isNotBlank() && role == "staff")
            listOf(self to profile.text("name").ifBlank { "You" })
        else emptyList()
    return (yourself + listed).distinctBy { it.first }
}

fun AppViewModel.chosenStaffId(picked: String): String {
    val choices = assignableStaff()
    return choices.firstOrNull { it.first == picked }?.first
        ?: choices.firstOrNull { it.first == signedInProfileId }?.first
        ?: choices.firstOrNull()?.first
        .orEmpty()
}

private fun rosterIncludes(date: LocalDate, pattern: String): Boolean =
    when (pattern) {
        "Weekdays" -> date.dayOfWeek.value <= 5
        "Weekend" -> date.dayOfWeek.value >= 6
        else -> true
    }

/** First week start whose included shifts are still in the future. */
fun futureRosterDay(
    day: LocalDate,
    pattern: String,
    start: LocalTime,
    now: ZonedDateTime = ZonedDateTime.now(CafeZone),
): LocalDate {
    val today = now.toLocalDate()
    var candidate = if (day.isBefore(today)) today else day
    repeat(8) {
        val past =
            (0L..6L).any { offset ->
                val date = candidate.plusDays(offset)
                rosterIncludes(date, pattern) &&
                    ZonedDateTime.of(date, start, CafeZone).toInstant().isBefore(now.toInstant())
            }
        if (!past) return candidate
        candidate = candidate.plusDays(1)
    }
    return candidate
}

private fun AppViewModel.prefillStaff(form: JSONObject) {
    val id = chosenStaffId(form.text("staff_id"))
    if (id.isNotBlank()) form.put("staff_id", id)
}

fun AppViewModel.openForm(type: String, initial: JSONObject = JSONObject()) {
    clearProductPreview()
    val form = JSONObject(initial.toString())
    if (type == "schedule") {
        prefillStaff(form)
        if (form.text("starts_at").isBlank()) {
            val start =
                ZonedDateTime.now(CafeZone).plusDays(1).withHour(18).withMinute(0).withSecond(0).withNano(0)
            form.put("starts_at", start.toOffsetDateTime().toString())
            form.put("ends_at", start.plusHours(4).toOffsetDateTime().toString())
        }
    }
    if (type == "weekly_roster") {
        prefillStaff(form)
        if (form.text("pattern").isBlank()) form.put("pattern", "Weekdays")
        if (form.text("start_time").isBlank()) form.put("start_time", "09:00")
        if (form.text("end_time").isBlank()) form.put("end_time", "17:00")
        val start =
            runCatching { LocalTime.parse(form.text("start_time")) }.getOrDefault(LocalTime.of(9, 0))
        val day =
            runCatching { LocalDate.parse(form.text("day")) }
                .getOrElse { LocalDate.now(CafeZone).plusDays(1) }
        form.put("day", futureRosterDay(day, form.text("pattern", "Weekdays"), start).toString())
    }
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
