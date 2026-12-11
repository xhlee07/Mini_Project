@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.ctfly.app.ui.dialog

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ctfly.app.database.remote.bookingId
import com.ctfly.app.database.remote.obj
import com.ctfly.app.database.remote.resourceId
import com.ctfly.app.database.remote.rows
import com.ctfly.app.database.remote.eventId
import com.ctfly.app.database.remote.productId
import com.ctfly.app.database.remote.shiftId
import com.ctfly.app.database.remote.staffId
import com.ctfly.app.database.remote.text
import com.ctfly.app.domain.CafeZone
import com.ctfly.app.domain.onStaffDay
import com.ctfly.app.domain.VenueDirectory
import com.ctfly.app.domain.bookingInputError
import com.ctfly.app.domain.bookingPrice
import com.ctfly.app.domain.money
import com.ctfly.app.state.AppViewModel
import com.ctfly.app.ui.admin.events.CompetitionEntriesDialog
import com.ctfly.app.ui.admin.events.EventMatchesDialog
import com.ctfly.app.ui.common.AppText
import com.ctfly.app.ui.common.Aqua
import com.ctfly.app.ui.common.Chip
import com.ctfly.app.ui.common.DateFields
import com.ctfly.app.ui.common.EmptyState
import com.ctfly.app.ui.common.Ink
import com.ctfly.app.ui.common.Input
import com.ctfly.app.ui.common.Lime
import com.ctfly.app.ui.common.Muted
import com.ctfly.app.ui.common.Orange
import com.ctfly.app.ui.common.Select
import com.ctfly.app.ui.common.Stat
import com.ctfly.app.ui.customer.cafe.PickupQrContent
import com.ctfly.app.ui.payment.receipt.ReceiptContent
import com.ctfly.app.ui.staff.operations.StaffPickupContent
import com.ctfly.app.ui.staff.operations.StaffQrKind
import com.ctfly.app.ui.staff.operations.confirmStaffCode
import com.ctfly.app.ui.staff.operations.staffQrKind
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONObject

@Composable
fun AppDialogs(vm: AppViewModel, onPickProductPhoto: (String) -> Unit = {}) {
    val dialog = vm.field("dialog")
    val context = LocalContext.current
    val closePayment = {
        vm.set(
            "dialog",
            when {
                dialog == "pay" && vm.field("paymentKind") == "Event" -> "competitionEntries"
                dialog == "winner" && vm.field("matchesEvent").isNotBlank() -> "eventMatches"
                else -> ""
            },
        )
    }
    when (dialog) {
        "book" ->
            DialogFrame("Make it your time.", vm) {
                val r = vm.rows("resources").find { it.resourceId() == vm.field("selectedResource") }
                if (r != null) {
                    AppText(r.text("name"), fontWeight = FontWeight.Bold)
                    AppText(r.text("description"), color = Muted)
                    val initial = run {
                        java.time.Instant.ofEpochMilli(vm.nowMillis)
                            .atZone(CafeZone)
                            .withSecond(0)
                            .withNano(0)
                    }
                    val date = vm.field("bookDate", initial.toLocalDate().toString())
                    val time = vm.field("bookTime", initial.toLocalTime().toString())
                    val durations = VenueDirectory.durations(r.text("kind"))
                    val defaultMinutes = 30
                    val mins =
                        vm.field("bookMinutes", defaultMinutes.toString())
                            .toIntOrNull()
                            .let { if (it in durations) it!! else defaultMinutes }
                            .toString()
                    val guests =
                        vm.field("bookGuests", vm.field("roomPlayers", "1"))
                            .toIntOrNull()
                            ?.coerceIn(1, r.optInt("capacity")) ?: 1
                    DateFields("Reservation date · Malaysia time", date, { vm.set("bookDate", it) })
                    TimeFields("Start time", time, { vm.set("bookTime", it) })
                    Select(
                        "Duration",
                        mins,
                        durations.map { it.toString() to "$it minutes" },
                        { vm.set("bookMinutes", it) },
                    )
                    Select(
                        "Players",
                        guests.toString(),
                        (1..r.optInt("capacity")).map { it.toString() to "$it player(s)" },
                        { vm.set("bookGuests", it) },
                    )
                    AppText(
                        money(bookingPrice(r.optInt("rate"), mins.toInt())),
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = Lime,
                    )
                    if (r.text("kind") == "VIPRoom")
                        AppText(
                            "Whole private room · ${r.optInt("capacity")} gaming PCs · $guests guest(s). The room price stays the same for fewer guests.",
                            color = Aqua,
                            fontSize = 12.sp,
                        )
                    AppText(
                        "Complete payment within 10 minutes. Your session still ends at the scheduled time.",
                        color = Muted,
                        fontSize = 12.sp,
                    )
                    Button(
                        onClick = {
                            val error =
                                bookingInputError(
                                    date,
                                    time,
                                    mins.toInt(),
                                    guests,
                                    r.optInt("capacity"),
                                    vm.nowMillis,
                                )
                            if (error != null) {
                                vm.invalid(error)
                                return@Button
                            }
                            val start =
                                LocalDateTime.of(LocalDate.parse(date), LocalTime.parse(time))
                                    .atZone(CafeZone)
                                    .toInstant()
                                    .toString()
                            vm.action(
                                "book",
                                obj(
                                    "resource_id" to r.resourceId().toLong(),
                                    "starts_at" to start,
                                    "minutes" to mins.toInt(),
                                    "guests" to guests,
                                ),
                                onResult = {
                                    if (vm.onlineCheckoutAvailable && it.text("id").isNotBlank()) {
                                        vm.openCheckout("Booking", it.text("id"))
                                    } else {
                                        vm.set("page", "Bookings")
                                        vm.set("bookingTab", "Spaces")
                                    }
                                },
                            ) {
                                vm.set("dialog", "")
                            }
                        },
                        enabled = !vm.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        AppText("Confirm reservation")
                    }
                }
            }
        "cart" ->
            DialogFrame("Your pit stop order", vm) {
                val cart = vm.cart()
                var total = 0
                cart.forEach { (id, qty) ->
                    val p = vm.rows("products").find { it.productId() == id }
                    if (p != null) {
                        total += p.optInt("price") * qty
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                AppText(p.text("name"), fontWeight = FontWeight.Bold)
                                AppText(money(p.optInt("price") * qty), color = Orange)
                            }
                            TextButton(onClick = { vm.cartChange(id, -1) }, enabled = !vm.busy) {
                                AppText("−")
                            }
                            AppText(qty.toString())
                            TextButton(onClick = { vm.cartChange(id, 1) }, enabled = !vm.busy) {
                                AppText("+")
                            }
                        }
                    }
                }
                if (cart.isEmpty())
                    EmptyState("Your bag is empty", "Add something tasty from Café.")
                else {
                    AppText(
                        "Counter pickup · Collect with your order QR when ready",
                        color = Aqua,
                        fontSize = 13.sp,
                    )
                    AppText("Total ${money(total)}", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    AppText(
                        "Complete payment within 10 minutes. The café starts preparing your order after confirmation.",
                        color = Muted,
                        fontSize = 12.sp,
                    )
                    Button(
                        onClick = { vm.checkout() },
                        enabled = !vm.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        AppText("Continue to payment")
                    }
                }
            }
        "event" ->
            DialogFrame("Enter the tournament", vm) {
                val e = vm.rows("events").find { it.eventId() == vm.field("selectedEvent") }
                AppText(e?.text("name") ?: "Tournament", fontWeight = FontWeight.Bold)
                Input("Team / player name", vm.field("teamName"), { vm.set("teamName", it) })
                AppText(
                    if (vm.onlineCheckoutAvailable) "Continue to checkout after registering."
                    else "Entry fee payable at the counter.",
                    color = Muted,
                    fontSize = 12.sp,
                )
                Button(
                    onClick = {
                        vm.action(
                            "register_event",
                            obj(
                                "event_id" to vm.field("selectedEvent"),
                                "team" to vm.field("teamName"),
                            ),
                            onResult = {
                                if (vm.onlineCheckoutAvailable && it.text("id").isNotBlank())
                                    vm.openCheckout("Event", it.text("id"))
                            },
                        ) {
                            vm.set("dialog", "")
                        }
                    },
                    enabled = !vm.busy && vm.field("teamName").isNotBlank(),
                ) {
                    AppText("Register team")
                }
            }
        "pickupQr" -> DialogFrame("Collect your order", vm) { PickupQrContent(vm) }
        "pickupScan" -> DialogFrame("Verify café pickup", vm) { StaffPickupContent(vm) }
        "qr" ->
            DialogFrame("Your entry pass", vm) {
                val b = vm.rows("bookings").find { it.bookingId() == vm.field("selectedBooking") }
                if (b != null && b.optBoolean("paid") && b.text("status") == "Confirmed") {
                    val token = "ctfly:${b.text("token")}"
                    val bitmap =
                        remember(token) {
                            val matrix =
                                QRCodeWriter().encode(token, BarcodeFormat.QR_CODE, 640, 640)
                            Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888)
                                .apply {
                                    setPixels(
                                        IntArray(640 * 640) { i ->
                                            if (matrix[i % 640, i / 640])
                                                android.graphics.Color.BLACK
                                            else android.graphics.Color.WHITE
                                        },
                                        0,
                                        640,
                                        0,
                                        0,
                                        640,
                                        640,
                                    )
                                }
                                .asImageBitmap()
                        }
                    Image(bitmap, "Entry QR code", Modifier.fillMaxWidth().aspectRatio(1f))
                    AppText(
                        "Show this to the crew when your session begins. This code can only be checked in once.",
                        color = Muted,
                        fontSize = 12.sp,
                    )
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        AppText(token, fontSize = 11.sp)
                    }
                } else
                    AppText(
                        "This pass is no longer available. Refresh your bookings.",
                        color = Orange,
                    )
            }
        "scan" ->
            DialogFrame("Verify QR code", vm) {
                Input("Entry or pickup code", vm.field("scanToken"), { vm.set("scanToken", it) })
                AppText(
                    "Entry passes check booking time and payment. Pickup codes check payment, readiness and prior collection.",
                    color = Muted,
                    fontSize = 12.sp,
                )
                Button(onClick = { vm.confirmStaffCode() }, enabled = !vm.busy) {
                    AppText(
                        if (staffQrKind(vm.field("scanToken")) == StaffQrKind.ENTRY)
                            "Verify & check in"
                        else "Verify code"
                    )
                }
            }
        "profile" ->
            DialogFrame("Make it yours", vm) {
                Input(
                    "Name",
                    vm.field("profileName", vm.profile.text("name")),
                    { vm.set("profileName", it) },
                )
                Input(
                    "Phone",
                    vm.field("profilePhone", vm.profile.text("phone")),
                    { vm.set("profilePhone", it) },
                )
                Button(
                    onClick = {
                        vm.action(
                            "profile",
                            obj(
                                "name" to vm.field("profileName", vm.profile.text("name")),
                                "phone" to vm.field("profilePhone", vm.profile.text("phone")),
                            ),
                        ) {
                            vm.set("dialog", "")
                        }
                    },
                    enabled = !vm.busy,
                ) {
                    AppText("Save profile")
                }
            }
        "receipt" -> DialogFrame("Payment receipt", vm) { ReceiptContent(vm) }
        "checkoutRefund" ->
            DialogFrame("Request refund", vm) {
                AppText(
                    if (vm.currentCheckoutPayment().optBoolean("member_points_credited"))
                        "Confirming a refund cancels the booking and reverses its member points."
                    else "Confirming a refund cancels the service and reverses the checkout points."
                )
                AppText(
                    "Services already started or prepared cannot be refunded here.",
                    color = Muted,
                )
                Button(
                    onClick = { vm.refundCheckoutPayment() },
                    enabled = !vm.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    AppText("Confirm refund")
                }
            }
        "attendance" -> AttendanceDialog(vm)
        "deleteItem" -> {
            val action = vm.field("deleteAction")
            val cancellingLeave = action == "delete_leave"
            DialogFrame(
                if (cancellingLeave) "Cancel this leave request?"
                else "Delete ${vm.field("deleteLabel")}?",
                vm,
            ) {
                AppText(
                    when (action) {
                        "save_resource" ->
                            "This space leaves the manager list and is marked Retired. A space with a reserved, confirmed, or active booking stays until those bookings are resolved."
                        "delete_category" -> "This category is removed from the list."
                        "save_product" ->
                            "This product leaves the inventory list. Past stock records stay."
                        "save_event" ->
                            "This competition leaves the list and is marked Cancelled. A competition with an entry stays until that entry is resolved."
                        "delete_reward" ->
                            "This reward leaves the rewards list. Customers can no longer redeem it."
                        "delete_promotion" ->
                            "This promo code leaves the list. Customers can no longer use it."
                        "delete_ticket" -> "This issue leaves the equipment list."
                        "delete_handover" ->
                            "This note leaves the shift journal, including who has read it."
                        else ->
                            "This pending request leaves your list and the manager's decisions."
                    },
                    color = Muted,
                )
                Button(
                    onClick = {
                        val body =
                            runCatching { JSONObject(vm.field("deleteBody", "{}")) }
                                .getOrDefault(JSONObject())
                        vm.action(action, body) { vm.set("dialog", "") }
                    },
                    enabled = !vm.busy && action.isNotBlank(),
                ) {
                    AppText(if (cancellingLeave) "Cancel request" else "Delete")
                }
            }
        }
        "form" -> EditorDialog(vm, onPickProductPhoto)
        "competitionEntries" -> CompetitionEntriesDialog(vm)
        "eventMatches" -> EventMatchesDialog(vm)
        "logout",
        "cancelBooking",
        "end",
        "winner",
        "pay",
        "extendPaid" -> {
            val cancelTarget =
                vm.rows("bookings").find { it.bookingId() == vm.field("cancelBooking") }
            val cancelPaid =
                cancelTarget?.text("status") == "Confirmed" && cancelTarget.optBoolean("paid")
            val cancelOnline =
                cancelPaid &&
                    vm.rows("test_payments").any {
                        it.text("kind") == "Booking" &&
                            it.text("source_id") == cancelTarget?.bookingId() &&
                            it.text("status") == "Succeeded"
                    }
            DialogFrame(
                when (dialog) {
                    "logout" -> "See you next session?"
                    "cancelBooking" ->
                        if (cancelPaid) "Cancel this booking?" else "Cancel this reservation?"
                    "end" -> "End this session?"
                    "winner" -> "Confirm match winner?"
                    "extendPaid" -> "Add time to this session"
                    else -> "Confirm cash received"
                },
                vm,
                onClose = closePayment,
            ) {
                if (dialog == "pay" || dialog == "extendPaid") {
                    if (dialog == "extendPaid")
                        Select(
                            "Extra time",
                            vm.field("paymentKind"),
                            listOf("Extension30" to "30 minutes", "Extension60" to "60 minutes"),
                            { vm.set("paymentKind", it) },
                        )
                    LaunchedEffect(vm.field("paymentId"), vm.field("paymentKind")) {
                        vm.quotePayment()
                    }
                    if (
                        (vm.paymentQuote.text("id") == vm.field("paymentId") &&
                            vm.paymentQuote.text("kind") == vm.field("paymentKind"))
                    ) {
                        AppText(
                            money(vm.paymentQuote.optInt("total")),
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = Lime,
                        )
                        AppText(
                            "Subtotal ${money(vm.paymentQuote.optInt("subtotal"))} · Tier discount ${money(vm.paymentQuote.optInt("discount"))}",
                            color = Muted,
                            fontSize = 12.sp,
                        )
                    }
                }
                AppText(
                    when (dialog) {
                        "logout" -> "Sign out of this account."
                        "cancelBooking" ->
                            when {
                                cancelOnline ->
                                    "The booking is cancelled and the checkout payment is refunded. Points from this payment are removed."
                                cancelPaid ->
                                    "The booking is cancelled. Collect the cash refund at the counter. Points from this payment are removed."
                                else -> "Your unpaid space will be released."
                            }
                        "end" -> "The prepaid package charge remains unchanged."
                        "winner" -> "${vm.field("winName")} will advance. Results are final."
                        "extendPaid" ->
                            "Confirm after receiving cash. Extra time is added only if the space remains available; otherwise no payment is recorded."
                        else ->
                            "Confirm only after receiving cash at the counter. The server applies the member’s current tier discount. This records an actual counter payment."
                    },
                    color = Muted,
                )
                Button(
                    onClick = {
                        when (dialog) {
                            "logout" -> {
                                vm.set("dialog", "")
                                vm.logout()
                            }
                            "cancelBooking" ->
                                vm.action(
                                    "cancel_booking",
                                    obj("id" to vm.field("cancelBooking")),
                                ) {
                                    vm.set("dialog", "")
                                }
                            "end" ->
                                vm.action("end_session", obj("id" to vm.field("endBooking"))) {
                                    vm.set("dialog", "")
                                }
                            "winner" ->
                                vm.action(
                                    "winner",
                                    obj(
                                        "match_id" to vm.field("winMatch"),
                                        "winner" to vm.field("winTeam"),
                                    ),
                                ) {
                                    vm.set(
                                        "dialog",
                                        if (vm.field("matchesEvent").isNotBlank()) "eventMatches"
                                        else "",
                                    )
                                }
                            "extendPaid" ->
                                vm.action(
                                    "extend_paid",
                                    obj(
                                        "id" to vm.field("paymentId"),
                                        "minutes" to
                                            if (vm.field("paymentKind") == "Extension30") 30
                                            else 60,
                                        "expected_total" to vm.paymentQuote.optInt("total"),
                                    ),
                                ) {
                                    vm.set("dialog", "")
                                }
                            else ->
                                vm.action(
                                    "pay",
                                    obj(
                                        "kind" to vm.field("paymentKind"),
                                        "id" to vm.field("paymentId"),
                                        "expected_total" to vm.paymentQuote.optInt("total"),
                                    ),
                                    onSuccess = closePayment,
                                )
                        }
                    },
                    enabled =
                        !vm.busy &&
                            (dialog !in listOf("pay", "extendPaid") ||
                                (vm.paymentQuote.text("id") == vm.field("paymentId") &&
                                    vm.paymentQuote.text("kind") == vm.field("paymentKind"))),
                ) {
                    AppText("Confirm")
                }
            }
        }
    }
}

@Composable
private fun AttendanceDialog(vm: AppViewModel) {
    val selected = vm.field("managerStaffHistoryDay")
    val dayLabel =
        if (selected.isBlank()) "All dates"
        else
            runCatching {
                    LocalDate.parse(selected)
                        .format(DateTimeFormatter.ofPattern("EEE, dd MMM yyyy", Locale.ENGLISH))
                }
                .getOrDefault(selected)
    val shifts =
        vm.rows("shifts")
            .filter { it.staffId() == vm.field("attendanceStaff") }
            .onStaffDay(vm, "managerStaffHistoryDay", "starts_at")
            .sortedBy { it.text("starts_at") }
    DialogFrame(vm.field("attendanceName").ifBlank { "Attendance" }, vm) {
        AppText(dayLabel, color = Muted, fontSize = 12.sp, localize = selected.isBlank())
        if (shifts.isEmpty()) {
            EmptyState("No shift on this date", "Choose another date on the Staff page.")
        } else {
            shifts.forEach { shift ->
                AttendanceShift(shift, vm.rows("attendance").find { it.text("shift_id") == shift.shiftId() })
            }
        }
    }
}

@Composable
private fun AttendanceShift(shift: JSONObject, record: JSONObject?) {
    val clockOut = record?.text("clock_out").orEmpty()
    val status = if (record == null) "Not clocked in" else if (clockOut.isBlank()) "Still in" else "Clocked out"
    val statusColor = if (record == null) Orange else if (clockOut.isBlank()) Aqua else Lime
    Column(
        Modifier.fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
            .background(Ink)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AppText("Scheduled shift", Modifier.weight(1f), color = Muted, fontSize = 12.sp)
            Chip(status, statusColor)
        }
        AppText(venueWhen(shift.text("starts_at")), fontWeight = FontWeight.Bold, localize = false)
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppText("Until ", color = Muted, fontSize = 13.sp)
            AppText(venueClock(shift.text("ends_at")), color = Muted, fontSize = 13.sp, localize = false)
        }
        if (record == null) {
            AppText("No clock record for this shift.", color = Muted, fontSize = 13.sp)
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AttendanceClock("Clock in", venueClock(record.text("clock_in")), Modifier.weight(1f))
                AttendanceClock(
                    "Clock out",
                    if (clockOut.isBlank()) "Still in" else venueClock(clockOut),
                    Modifier.weight(1f),
                    localizeValue = clockOut.isBlank(),
                )
            }
            val late = record.optInt("late_minutes")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat(
                    "$late",
                    "Late minutes",
                    if (late > 0) Orange else Aqua,
                    Modifier.weight(1f),
                )
                Stat(
                    if (clockOut.isBlank()) "—" else "${record.optInt("minutes")}",
                    "Worked minutes",
                    Lime,
                    Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun AttendanceClock(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    localizeValue: Boolean = false,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AppText(label, color = Muted, fontSize = 11.sp, letterSpacing = 1.sp)
        AppText(value, fontWeight = FontWeight.SemiBold, localize = localizeValue)
    }
}

private fun venueWhen(iso: String): String = venueFormat(iso, "EEE, dd MMM · h:mm a")

private fun venueClock(iso: String): String = venueFormat(iso, "h:mm a")

private fun venueFormat(iso: String, pattern: String): String =
    runCatching {
            OffsetDateTime.parse(iso.replace(' ', 'T'))
                .atZoneSameInstant(CafeZone)
                .format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))
        }
        .getOrDefault(iso.take(16))
