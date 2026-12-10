@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.ctfly.app.ui.dialog

import android.content.ContentResolver
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ctfly.app.database.remote.profileId
import com.ctfly.app.database.remote.rows
import com.ctfly.app.database.remote.categoryId
import com.ctfly.app.database.remote.productId
import com.ctfly.app.database.remote.rewardId
import com.ctfly.app.database.remote.text
import com.ctfly.app.domain.CafeZone
import com.ctfly.app.domain.VenueDirectory
import com.ctfly.app.domain.moneyInputSen
import com.ctfly.app.domain.parseFormTimestamp
import com.ctfly.app.domain.similarNameTaken
import com.ctfly.app.domain.validateFormFields
import com.ctfly.app.state.AppViewModel
import com.ctfly.app.ui.staff.common.assignableStaff
import com.ctfly.app.ui.staff.common.chosenStaffId
import com.ctfly.app.ui.staff.common.futureRosterDay
import com.ctfly.app.ui.admin.events.EventPoster
import com.ctfly.app.ui.common.AppText
import com.ctfly.app.ui.common.Panel
import com.ctfly.app.ui.common.ProductImage
import com.ctfly.app.ui.common.productPhotoSource
import com.ctfly.app.ui.common.uploadedProductImage
import com.ctfly.app.ui.common.DateFields
import com.ctfly.app.ui.common.Input
import com.ctfly.app.ui.common.Select
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime
import org.json.JSONObject

@Composable
fun TimeFields(label: String, value: String, onChange: (String) -> Unit) {
    val t = runCatching { LocalTime.parse(value) }.getOrDefault(LocalTime.of(18, 0))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Select(
            "$label · hour",
            t.hour.toString(),
            (0..23).map { it.toString() to "%02d".format(it) },
            { onChange(t.withHour(it.toInt()).toString()) },
            Modifier.weight(1f),
        )
        Select(
            "Minute",
            t.minute.toString(),
            (0..59).map { it.toString() to "%02d".format(it) },
            { onChange(t.withMinute(it.toInt()).toString()) },
            Modifier.weight(1f),
        )
    }
}

data class FormField(
    val key: String,
    val label: String,
    val kind: String = "text",
    val options: List<Pair<String, String>> = emptyList(),
    val default: String = "",
    val optional: Boolean = false,
)

fun choices(vararg values: String) = values.map { it to it }

@Composable
fun EditorDialog(vm: AppViewModel, onPickProductPhoto: (String) -> Unit = {}) {
    val type = vm.field("formType")
    val current = runCatching { JSONObject(vm.field("formData", "{}")) }.getOrDefault(JSONObject())
    val originalDates = if (type == "save_event") {
        val original = JSONObject(vm.field("formOriginalDates", "{}"))
        original.keys().asSequence().associateWith { original.text(it) }
    } else emptyMap()
    val staff =
        vm.rows("people")
            .filter { it.text("role") in listOf("staff", "admin") }
            .map { it.profileId() to it.text("name") }
    val fields =
        when (type) {
            "save_resource" ->
                listOf(
                    FormField("name", "Space name"),
                    FormField(
                        "kind",
                        "Type",
                        "select",
                        VenueDirectory.kinds.map { it to VenueDirectory.label(it) },
                        "PC",
                    ),
                    FormField(
                        "zone",
                        "Zone",
                        "select",
                        choices(
                            "Standard",
                            "VIP",
                            "Solo",
                            "Duo",
                            "Squad",
                            "Social",
                            "Lounge",
                            "Simulator",
                        ),
                        "Standard",
                    ),
                    FormField("description", "Specifications / description"),
                    FormField("capacity", "Player capacity", "number", default = "1"),
                    FormField("rate", "Hourly rate (sen: RM 6 = 600)", "number"),
                    FormField(
                        "status",
                        "Availability",
                        "select",
                        choices("Available", "Maintenance", "Retired"),
                        "Available",
                    ),
                )
            "save_product" ->
                listOf(
                    FormField("name", "Product name"),
                    FormField(
                        "category_id",
                        "Category",
                        "select",
                        vm.rows("categories").map { it.categoryId() to it.text("name") },
                    ),
                    FormField("price", "Price (sen: RM 6 = 600)", "number"),
                    FormField("threshold", "Low stock threshold", "number", default = "5"),
                    FormField(
                        "active",
                        "On sale",
                        "select",
                        listOf("true" to "Yes", "false" to "No"),
                        "true",
                    ),
                )
            "restock" ->
                listOf(
                    FormField("quantity", "Quantity", "number"),
                    FormField("reason", "Supplier / restock note"),
                )
            "save_category" -> listOf(FormField("name", "Category name"))
            "save_event" ->
                listOf(
                    FormField("name", "Competition name"),
                    FormField("game", "Game"),
                    FormField("description", "Details / rules", "multiline", optional = true),
                    FormField("starts_at", "Starts", "datetime"),
                    FormField("ends_at", "Ends", "datetime"),
                    FormField("registration_closes_at", "Registration closes", "datetime"),
                    FormField("fee_rm", "Entry fee (RM)", "money", default = "0.00"),
                    FormField("capacity", "Team slots (2–64)", "number", default = "8"),
                    FormField(
                        "prize_first",
                        "First prize",
                        "multiline",
                        default = "To be announced",
                    ),
                    FormField(
                        "prize_second",
                        "Second prize",
                        "multiline",
                        default = "To be announced",
                    ),
                    FormField(
                        "prize_third",
                        "Third prize",
                        "multiline",
                        default = "To be announced",
                    ),
                    FormField(
                        "prize_consolation",
                        "Consolation prize",
                        "multiline",
                        default = "No consolation prize",
                    ),
                    FormField(
                        "status",
                        "Status",
                        "select",
                        choices("Draft", "Open", "Cancelled"),
                        "Open",
                    ),
                )
            "save_promotion" ->
                listOf(
                    FormField("code", "Promo code"),
                    FormField("title", "Promo title"),
                    FormField(
                        "scope",
                        "Applies to",
                        "select",
                        choices("All", "Booking", "Order", "Event"),
                        "Booking",
                    ),
                    FormField(
                        "benefit",
                        "Benefit",
                        "select",
                        choices("Percentage", "Fixed", "Free"),
                        "Percentage",
                    ),
                ) +
                    (when (current.text("benefit", "Percentage")) {
                        "Fixed" ->
                            listOf(
                                FormField("amount_rm", "Discount (RM)", "money", default = "5.00")
                            )
                        "Free" -> emptyList()
                        else ->
                            listOf(FormField("percent", "Discount (%)", "number", default = "10"))
                    }) +
                    listOf(
                        FormField(
                            "resource_kind",
                            "Booking activity",
                            "select",
                            choices(
                                "All",
                                "PC",
                                "VIPRoom",
                                "Console",
                                "Racing",
                                "Arcade",
                                "GoKart",
                                "Pool",
                                "Snooker",
                            ),
                            "All",
                        ),
                        FormField(
                            "max_minutes",
                            "Maximum minutes (0 = any)",
                            "number",
                            default = "0",
                        ),
                        FormField("starts_at", "Valid from", "datetime"),
                        FormField("ends_at", "Expires", "datetime"),
                        FormField("usage_limit", "Total uses", "number", default = "50"),
                        FormField("per_user_limit", "Uses per customer", "number", default = "1"),
                        FormField(
                            "target_user",
                            "Customer (optional)",
                            "select",
                            listOf("" to "Any customer") +
                                vm.rows("people")
                                    .filter { it.text("role") == "customer" }
                                    .map { it.profileId() to it.text("name") },
                            optional = true,
                        ),
                        FormField(
                            "active",
                            "Enabled",
                            "select",
                            listOf("true" to "Yes", "false" to "No"),
                            "true",
                        ),
                    )
            "save_reward" ->
                listOf(
                    FormField("name", "Reward name"),
                    FormField("points", "Points required", "number"),
                    FormField("stock", "Available quantity", "number"),
                    FormField(
                        "active",
                        "Available",
                        "select",
                        listOf("true" to "Yes", "false" to "No"),
                        "true",
                    ),
                )
            "void_bill" -> listOf(FormField("reason", "Reason / cash refund note", "multiline"))
            "member_profile" ->
                listOf(FormField("name", "Member name"), FormField("phone", "Phone number"))
            "weekly_roster" ->
                listOf(
                    FormField("staff_id", "Staff member", "select", vm.assignableStaff()),
                    FormField("day", "Week begins", "date"),
                    FormField(
                        "pattern",
                        "Working days",
                        "select",
                        choices("Weekdays", "Every day", "Weekend"),
                        "Weekdays",
                    ),
                    FormField("start_time", "Start time", "time", default = "09:00"),
                    FormField("end_time", "End time", "time", default = "17:00"),
                )
            "schedule" ->
                listOf(
                    FormField("staff_id", "Staff member", "select", vm.assignableStaff()),
                    FormField("starts_at", "Shift start", "datetime"),
                    FormField("ends_at", "Shift end", "datetime"),
                )
            "task" ->
                (if (vm.admin) listOf(FormField("staff_id", "Assigned to", "select", staff))
                else emptyList()) +
                    listOf(FormField("title", "Mission"), FormField("day", "Due date", "date"))
            "leave" ->
                listOf(
                    FormField("day", "Leave date", "date"),
                    FormField("reason", "Reason", "multiline"),
                )
            "handover" ->
                listOf(
                    FormField(
                        "category",
                        "Category",
                        "select",
                        choices("Opening", "Closing", "Stock", "General"),
                        "General",
                    ),
                    FormField("title", "Title"),
                    FormField("note", "Handover details", "multiline"),
                )
            "ticket" ->
                listOf(
                    FormField("asset", "PC / equipment name"),
                    FormField("title", "What needs attention?", "multiline"),
                    FormField(
                        "priority",
                        "Priority",
                        "select",
                        choices("Low", "Normal", "Urgent"),
                        "Normal",
                    ),
                )
            "resolve" -> listOf(FormField("resolution", "What was fixed?", "multiline"))
            "extend_booking" ->
                listOf(
                    FormField(
                        "minutes",
                        "Extra time",
                        "select",
                        listOf("30" to "30 minutes", "60" to "60 minutes"),
                        "30",
                    )
                )
            else -> emptyList()
        }
    val initialTime = remember {
        ZonedDateTime.now(CafeZone).plusDays(1).withHour(18).withMinute(0).withSecond(0).withNano(0)
    }
    fun default(f: FormField) =
        when (f.kind) {
            "date" ->
                if (type == "weekly_roster" && f.key == "day")
                    LocalDate.now(CafeZone).plusDays(1).toString()
                else LocalDate.now(CafeZone).toString()
            "datetime" ->
                (if (type == "save_promotion") {
                        if (f.key == "ends_at") initialTime.plusDays(30)
                        else java.time.Instant.ofEpochMilli(vm.nowMillis).atZone(CafeZone)
                    } else if (f.key == "ends_at") initialTime.plusHours(4) else initialTime)
                    .toInstant()
                    .toString()
            "select" -> f.default.ifBlank { f.options.firstOrNull()?.first.orEmpty() }
            else -> f.default
        }
    fun fieldValue(f: FormField): String {
        if (f.kind != "datetime") {
            val stored = current.text(f.key, default(f))
            if (
                type in listOf("schedule", "weekly_roster") &&
                    f.key == "staff_id" &&
                    f.options.none { it.first == stored }
            )
                return f.options.firstOrNull()?.first.orEmpty()
            return stored
        }
        val stored = current.text(f.key)
        val value =
            if (f.key == "registration_closes_at" && stored.isBlank())
                current.text("starts_at").ifBlank { default(f) }
            else stored.ifBlank { default(f) }
        return parseFormTimestamp(value)?.toString() ?: value
    }
    fun update(key: String, value: String) {
        vm.set("formData", JSONObject(current.toString()).put(key, value).toString())
    }
    DialogFrame(
        when (type) {
            "save_event" -> "Competition details"
            "save_promotion" -> "Promo code details"
            else -> type.replace('_', ' ').replaceFirstChar { it.uppercase() }
        },
        vm,
    ) {
        if (type == "save_event")
            ProductImageField(
                vm,
                current.text("poster_url"),
                "poster_url",
                { onPickProductPhoto("poster_url") },
            )
        if (type == "save_product")
            ProductImageField(vm, current.text("image"), "image", { onPickProductPhoto("image") })
        fields.forEach { f ->
            val value = fieldValue(f)
            when (f.kind) {
                "select" -> {
                    Select(f.label, value, f.options, { update(f.key, it) })
                    if (type == "save_event" && f.key == "status")
                        AppText("Open competitions are visible to customers.", fontSize = 12.sp)
                }
                "date" -> DateFields(f.label, value, { update(f.key, it) })
                "time" -> TimeFields(f.label, value, { update(f.key, it) })
                "datetime" -> {
                    val dt = parseFormTimestamp(value)?.atZone(CafeZone) ?: initialTime
                    DateFields(
                        "${f.label} · Malaysia time",
                        dt.toLocalDate().toString(),
                        {
                            update(
                                f.key,
                                LocalDateTime.of(LocalDate.parse(it), dt.toLocalTime())
                                    .atZone(CafeZone)
                                    .toInstant()
                                    .toString(),
                            )
                        },
                    )
                    TimeFields(
                        f.label,
                        dt.toLocalTime().toString(),
                        {
                            update(
                                f.key,
                                LocalDateTime.of(dt.toLocalDate(), LocalTime.parse(it))
                                    .atZone(CafeZone)
                                    .toInstant()
                                    .toString(),
                            )
                        },
                    )
                }
                else ->
                    Input(
                        f.label,
                        value,
                        { update(f.key, it) },
                        numeric = f.kind == "number",
                        decimal = f.kind == "money",
                        multiline = f.kind == "multiline",
                    )
            }
        }
        Button(
            onClick = {
                val payload = JSONObject(current.toString())
                fields.forEach { f -> payload.put(f.key, fieldValue(f)) }
                if (type == "schedule" || type == "weekly_roster") {
                    val staffId = vm.chosenStaffId(payload.text("staff_id"))
                    if (staffId.isBlank()) {
                        vm.invalid("Choose an active staff member.")
                        return@Button
                    }
                    payload.put("staff_id", staffId)
                    payload.put("user_id", staffId)
                }
                if (type == "schedule") {
                    for (key in listOf("starts_at", "ends_at")) {
                        val zoned = parseFormTimestamp(payload.text(key))?.atZone(CafeZone) ?: continue
                        payload.put(key, zoned.toOffsetDateTime().toString())
                    }
                }
                if (type == "weekly_roster") {
                    val pattern = payload.text("pattern").ifBlank { "Weekdays" }
                    val start =
                        runCatching { LocalTime.parse(payload.text("start_time")) }
                            .getOrDefault(LocalTime.of(9, 0))
                    val day =
                        runCatching { LocalDate.parse(payload.text("day")) }
                            .getOrElse { LocalDate.now(CafeZone).plusDays(1) }
                    payload.put("pattern", pattern)
                    payload.put("start_time", start.toString())
                    payload.put("day", futureRosterDay(day, pattern, start).toString())
                }
                val errors =
                    validateFormFields(
                        type,
                        fields.associate { it.key to payload.text(it.key) },
                        fields,
                        originalDates = originalDates,
                    )
                val addingProduct =
                    type == "save_product" && payload.text("product_id").isBlank()
                val duplicateName =
                    when (type) {
                        "save_category" ->
                            similarNameTaken(
                                vm.rows("categories").map { it.categoryId() to it.text("name") },
                                payload.text("name"),
                                payload.text("category_id"),
                            )
                        "save_product" ->
                            similarNameTaken(
                                vm.rows("products")
                                    .filter { it.optBoolean("active", true) }
                                    .map { it.productId() to it.text("name") },
                                payload.text("name"),
                                payload.text("product_id"),
                            )
                        "save_reward" ->
                            similarNameTaken(
                                vm.rows("rewards").map { it.rewardId() to it.text("name") },
                                payload.text("name"),
                                payload.text("reward_id"),
                            )
                        else -> false
                    }
                if (addingProduct && !uploadedProductImage(payload.text("image")))
                    vm.invalid("Upload a product photo from your phone.")
                else if (errors.isNotEmpty()) vm.invalid(errors.joinToString("\n"))
                else if (duplicateName)
                    vm.invalid(
                        when (type) {
                            "save_product" ->
                                "Product name: this name or code is already in use. Choose another."
                            "save_reward" ->
                                "Reward name: this name or code is already in use. Choose another."
                            else ->
                                "Category name: this name or code is already in use. Choose another."
                        }
                    )
                else {
                    if (type == "save_product")
                        payload.put("stock", payload.optInt("stock").toString())
                    if (type == "save_event")
                        payload.put("fee", moneyInputSen(payload.text("fee_rm")))
                    if (type == "save_promotion")
                        payload.put(
                            "amount",
                            when (payload.text("benefit")) {
                                "Free" -> 0
                                "Fixed" -> moneyInputSen(payload.text("amount_rm"))
                                else -> payload.text("percent").toInt()
                            },
                        )
                    vm.action(type, payload) {
                        vm.set("dialog", "")
                        vm.set("formData", "{}")
                    }
                }
            },
            enabled = !vm.busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            AppText("Save")
        }
    }
}

@Composable
private fun ProductImageField(
    vm: AppViewModel,
    value: String,
    field: String,
    onPick: () -> Unit,
) {
    val uploaded = field == "poster_url" && value.isNotBlank() || uploadedProductImage(value)
    val picked = vm.productPreview
    val source = productPhotoSource(value)
    val cropping = vm.productCropping && vm.productPhotoField == field && picked != null
    if (cropping && picked != null) {
        CropFrame(picked, enabled = !vm.busy) { left, top, right, bottom ->
            vm.cropAndUploadProductPhoto(left, top, right, bottom)
        }
    } else if (field == "poster_url") {
        val frame = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(16.dp))
        if (picked != null && vm.productPhotoField == field) {
            Image(
                picked.asImageBitmap(),
                "Competition poster",
                frame,
                contentScale = ContentScale.Crop,
            )
        } else EventPoster(value, frame)
        if (value.isNotBlank())
            TextButton(
                onClick = {
                    vm.clearProductPreview()
                    vm.set(
                        "formData",
                        JSONObject(vm.field("formData", "{}")).put("poster_url", "").toString(),
                    )
                },
                enabled = !vm.busy,
            ) {
                AppText("Use default poster")
            }
    } else {
        val frame = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(16.dp))
        val image = remember(picked) { picked?.asImageBitmap() }
        when {
            image != null ->
                Image(image, "Product image", frame, contentScale = ContentScale.Crop)
            source.isNotBlank() -> ProductImage(value, frame, "Product image")
            else -> Box(frame.background(Color(0xFF1C2622)))
        }
    }
    AppText(
        when {
            cropping -> vm.productPhotoMessage.ifBlank { "Drag the frame, then tap Crop photo" }
            field == "poster_url" && value.isNotBlank() -> "Poster uploaded"
            field == "poster_url" -> "Default competition poster"
            uploaded -> "Photo uploaded"
            vm.productPhotoField == field && vm.productPhotoMessage.isNotBlank() ->
                vm.productPhotoMessage
            else -> "Upload a photo from your phone"
        }
    )
    OutlinedButton(onClick = onPick, enabled = !vm.busy) {
        AppText("Upload from phone")
    }
}

private enum class CropHandle {
    Move,
    TopLeft,
    TopRight,
    BottomLeft,
    BottomRight,
}

private data class CropFractions(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    fun drag(handle: CropHandle, dx: Float, dy: Float): CropFractions {
        val min = 0.18f
        return when (handle) {
            CropHandle.Move -> {
                val width = right - left
                val height = bottom - top
                val nextLeft = (left + dx).coerceIn(0f, 1f - width)
                val nextTop = (top + dy).coerceIn(0f, 1f - height)
                CropFractions(nextLeft, nextTop, nextLeft + width, nextTop + height)
            }
            CropHandle.TopLeft ->
                CropFractions(
                    (left + dx).coerceIn(0f, right - min),
                    (top + dy).coerceIn(0f, bottom - min),
                    right,
                    bottom,
                )
            CropHandle.TopRight ->
                CropFractions(
                    left,
                    (top + dy).coerceIn(0f, bottom - min),
                    (right + dx).coerceIn(left + min, 1f),
                    bottom,
                )
            CropHandle.BottomLeft ->
                CropFractions(
                    (left + dx).coerceIn(0f, right - min),
                    top,
                    right,
                    (bottom + dy).coerceIn(top + min, 1f),
                )
            CropHandle.BottomRight ->
                CropFractions(
                    left,
                    top,
                    (right + dx).coerceIn(left + min, 1f),
                    (bottom + dy).coerceIn(top + min, 1f),
                )
        }
    }
}

@Composable
private fun CropFrame(
    bitmap: Bitmap,
    enabled: Boolean,
    onCrop: (Float, Float, Float, Float) -> Unit,
) {
    val crop = remember(bitmap) { mutableStateOf(CropFractions(0.08f, 0.08f, 0.92f, 0.92f)) }
    val frame = Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(16.dp))
    Box(
        frame.pointerInput(bitmap, enabled) {
            if (!enabled) return@pointerInput
            var handle: CropHandle? = null
            detectDragGestures(
                onDragStart = { start ->
                    handle = cropHandle(start, crop.value, bitmap, size)
                },
                onDrag = { change, drag ->
                    val active = handle ?: return@detectDragGestures
                    val shown = shownPhoto(bitmap, size)
                    if (shown.width <= 0f || shown.height <= 0f) return@detectDragGestures
                    crop.value =
                        crop.value.drag(active, drag.x / shown.width, drag.y / shown.height)
                    change.consume()
                },
            )
        }
    ) {
        Image(
            bitmap.asImageBitmap(),
            "Product image",
            Modifier.matchParentSize(),
            contentScale = ContentScale.Fit,
        )
        Canvas(Modifier.matchParentSize()) {
            val shown = shownPhoto(bitmap, androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()))
            val current = crop.value
            val cropLeft = shown.left + current.left * shown.width
            val cropTop = shown.top + current.top * shown.height
            val cropRight = shown.left + current.right * shown.width
            val cropBottom = shown.top + current.bottom * shown.height
            val dim = Color.Black.copy(alpha = 0.55f)
            drawRect(dim, Offset.Zero, Size(size.width, cropTop))
            drawRect(dim, Offset(0f, cropBottom), Size(size.width, size.height - cropBottom))
            drawRect(dim, Offset(0f, cropTop), Size(cropLeft, cropBottom - cropTop))
            drawRect(
                dim,
                Offset(cropRight, cropTop),
                Size(size.width - cropRight, cropBottom - cropTop),
            )
            drawRect(
                Color.White,
                Offset(cropLeft, cropTop),
                Size(cropRight - cropLeft, cropBottom - cropTop),
                style = Stroke(width = 3f),
            )
            val mark = 14f
            listOf(
                Offset(cropLeft, cropTop),
                Offset(cropRight, cropTop),
                Offset(cropLeft, cropBottom),
                Offset(cropRight, cropBottom),
            ).forEach { corner ->
                drawRect(
                    Color.White,
                    Offset(corner.x - mark / 2f, corner.y - mark / 2f),
                    Size(mark, mark),
                )
            }
        }
    }
    AppText("Drag inside the frame to move it. Drag a corner to resize.")
    Button(
        onClick = {
            val current = crop.value
            onCrop(current.left, current.top, current.right, current.bottom)
        },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    ) {
        AppText("Crop photo")
    }
}

private data class ShownPhoto(val left: Float, val top: Float, val width: Float, val height: Float)

private fun shownPhoto(bitmap: Bitmap, box: androidx.compose.ui.unit.IntSize): ShownPhoto {
    val scale =
        minOf(
            box.width / bitmap.width.toFloat().coerceAtLeast(1f),
            box.height / bitmap.height.toFloat().coerceAtLeast(1f),
        )
    val width = bitmap.width * scale
    val height = bitmap.height * scale
    return ShownPhoto((box.width - width) / 2f, (box.height - height) / 2f, width, height)
}

private fun cropHandle(
    start: Offset,
    crop: CropFractions,
    bitmap: Bitmap,
    box: androidx.compose.ui.unit.IntSize,
): CropHandle? {
    val shown = shownPhoto(bitmap, box)
    val left = shown.left + crop.left * shown.width
    val top = shown.top + crop.top * shown.height
    val right = shown.left + crop.right * shown.width
    val bottom = shown.top + crop.bottom * shown.height
    val slop = 48f
    val nearLeft = kotlin.math.abs(start.x - left) <= slop
    val nearRight = kotlin.math.abs(start.x - right) <= slop
    val nearTop = kotlin.math.abs(start.y - top) <= slop
    val nearBottom = kotlin.math.abs(start.y - bottom) <= slop
    return when {
        nearLeft && nearTop -> CropHandle.TopLeft
        nearRight && nearTop -> CropHandle.TopRight
        nearLeft && nearBottom -> CropHandle.BottomLeft
        nearRight && nearBottom -> CropHandle.BottomRight
        start.x in left..right && start.y in top..bottom -> CropHandle.Move
        else -> null
    }
}

fun readPickedPhoto(resolver: ContentResolver, uri: Uri): ByteArray {
    runCatching {
        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val bytes =
        resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("The photo could not be read. Choose it again.")
    require(bytes.isNotEmpty()) { "The photo could not be read. Choose it again." }
    require(bytes.size <= 20 * 1024 * 1024) { "Choose a photo smaller than 20 MB." }
    return bytes
}
