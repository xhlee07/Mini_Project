package com.ctfly.app

import com.ctfly.app.domain.bookingInputError
import com.ctfly.app.domain.moneyInputSen
import com.ctfly.app.domain.parseFormTimestamp
import com.ctfly.app.domain.validateFormFields
import com.ctfly.app.ui.dialog.FormField
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class FormValidationTest {
    private val now=Instant.parse("2026-10-11T02:35:40Z").toEpochMilli()
    @Test fun bookingUsesCurrentMinuteAndRejectsEachWrongField() {
        assertNull(bookingInputError("2026-10-11","10:35",30,1,1,now))
        assertTrue(bookingInputError("2026-10-10","10:35",30,1,1,now)!!.contains("date"))
        assertTrue(bookingInputError("2026-10-11","10:34",30,1,1,now)!!.contains("time"))
        assertTrue(bookingInputError("2026-10-11","10:35",15,1,1,now)!!.contains("30"))
        assertTrue(bookingInputError("2026-10-11","10:35",30,2,1,now)!!.contains("Players"))
    }
    @Test fun moneyRequiresTwoDecimalPlacesAndNoSilentRounding() {
        assertEquals(550,moneyInputSen("5.50"));assertEquals(0,moneyInputSen("0"))
        assertNull(moneyInputSen("5.555"));assertNull(moneyInputSen("-1"));assertNull(moneyInputSen("99999999"))
    }
    @Test fun formReportsEveryRequiredAndMalformedField() {
        val fields=listOf(FormField("name","Competition name"),FormField("fee_rm","Entry fee (RM)","money"),FormField("capacity","Team slots","number"),FormField("description","Details","multiline",optional=true))
        val errors=validateFormFields("save_event",mapOf("name" to "","fee_rm" to "bad","capacity" to "65"),fields)
        assertEquals(3,errors.size);assertTrue(errors.any{it.contains("Competition name")});assertTrue(errors.any{it.contains("Entry fee")});assertTrue(errors.any{it.contains("Team slots")})
    }

    @Test fun competitionEditKeepsStoredDatesAfterRegistrationCloses() {
        val fields = listOf(
            FormField("starts_at", "Starts", "datetime"),
            FormField("ends_at", "Ends", "datetime"),
            FormField("registration_closes_at", "Registration closes", "datetime"),
        )
        val stored = mapOf(
            "starts_at" to "2026-12-11 18:00:00+08:00",
            "ends_at" to "2026-12-11T22:00:00+08",
            "registration_closes_at" to "2026-12-01 18:00:00+08:00",
        )
        val now = Instant.parse("2026-12-04T00:00:00Z")
        val canonical = stored.mapValues { parseFormTimestamp(it.value)!!.toString() }
        assertEquals("2026-12-11T10:00:00Z", canonical["starts_at"])
        assertEquals("2026-12-11T14:00:00Z", canonical["ends_at"])
        assertTrue(validateFormFields("save_event", canonical, fields, stored, now).isEmpty())
        assertTrue(
            validateFormFields(
                "save_event",
                canonical + ("registration_closes_at" to "2026-11-30T10:00:00Z"),
                fields,
                stored,
                now,
            ).any { it.contains("Registration closing") },
        )
    }
}
