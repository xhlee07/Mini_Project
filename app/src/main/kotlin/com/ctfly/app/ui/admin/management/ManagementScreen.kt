package com.ctfly.app.ui.admin.management

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ctfly.app.database.remote.obj
import com.ctfly.app.database.remote.profileId
import com.ctfly.app.database.remote.rows
import com.ctfly.app.database.remote.staffId
import com.ctfly.app.database.remote.billId
import com.ctfly.app.database.remote.categoryId
import com.ctfly.app.database.remote.eventId
import com.ctfly.app.database.remote.leaveRequestId
import com.ctfly.app.database.remote.orderId
import com.ctfly.app.database.remote.productId
import com.ctfly.app.database.remote.promotionId
import com.ctfly.app.database.remote.registrationId
import com.ctfly.app.database.remote.bookingId
import com.ctfly.app.database.remote.resourceId
import com.ctfly.app.database.remote.rewardId
import com.ctfly.app.database.remote.shiftId
import com.ctfly.app.database.remote.taskId
import com.ctfly.app.database.remote.text
import com.ctfly.app.domain.CafeZone
import com.ctfly.app.domain.VenueDirectory
import com.ctfly.app.domain.StaffDateFilter
import com.ctfly.app.domain.dateLabel
import com.ctfly.app.domain.historyDateLabel
import com.ctfly.app.domain.money
import com.ctfly.app.domain.onStaffDay
import com.ctfly.app.state.AppViewModel
import com.ctfly.app.ui.common.AppIcon
import com.ctfly.app.ui.common.AppText
import com.ctfly.app.ui.common.Aqua
import com.ctfly.app.ui.common.Chip
import com.ctfly.app.ui.common.EmptyState
import com.ctfly.app.ui.common.Eyebrow
import com.ctfly.app.ui.common.FilterRow
import com.ctfly.app.ui.common.Lime
import com.ctfly.app.ui.common.Muted
import com.ctfly.app.ui.common.Orange
import com.ctfly.app.ui.common.Panel
import com.ctfly.app.ui.common.SectionTitle
import com.ctfly.app.ui.common.Stat
import com.ctfly.app.ui.common.SurfaceCard
import com.ctfly.app.ui.common.Violet
import com.ctfly.app.ui.admin.RubbishButton
import com.ctfly.app.ui.admin.confirmDelete
import com.ctfly.app.ui.staff.common.openForm
import com.ctfly.app.ui.staff.common.person
import com.ctfly.app.ui.staff.common.shareText
import com.ctfly.app.ui.staff.history.StaffRecordFooter
import com.ctfly.app.ui.staff.history.rememberStaffRecords
import java.time.LocalDate
import org.json.JSONObject

@Composable
fun ManagementScreen(vm: AppViewModel) {
    val tab = vm.field("manageTab", "Spaces").ifBlank { "Spaces" }
    if (tab == "Modules") {
        AdminModulesScreen(vm)
        return
    }
    val context = LocalContext.current
    val report =
        if (tab == "Reports") rememberStaffRecords(vm, "Report", dayKey = "reportHistoryDay")
        else null
    val subModule = tab in listOf("Members", "Rewards", "Promo codes", "Reports")
    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Eyebrow("MANAGER CONSOLE", Violet)
            if (subModule) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { vm.set("manageTab", "Modules") }) {
                        AppIcon(Icons.AutoMirrored.Outlined.ArrowBack, "Back to modules")
                    }
                    AppText(
                        tab,
                        Modifier.weight(1f).padding(start = 4.dp),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                }
            } else {
                AppText(tab, style = MaterialTheme.typography.headlineMedium)
            }
        }
        when (tab) {
            "Spaces" -> {
                item {
                    Button(
                        onClick = {
                            vm.openForm(
                                "save_resource",
                                obj(
                                    "kind" to "PC",
                                    "zone" to "Standard",
                                    "capacity" to "1",
                                    "status" to "Available",
                                    "rate" to "600",
                                ),
                            )
                        }
                    ) {
                        AppText("Add PC / lounge space")
                    }
                }
                val spaces = vm.rows("resources").filter { it.text("status") != "Retired" }
                val kinds =
                    spaces
                        .map { it.text("kind") }
                        .filter { it.isNotBlank() }
                        .distinct()
                        .sortedBy { kind ->
                            val index = VenueDirectory.kinds.indexOf(kind)
                            if (index < 0) Int.MAX_VALUE else index
                        }
                val storedKind = vm.field("spaceKind", "All")
                val kind =
                    if (storedKind == "All" || storedKind in kinds) storedKind else "All"
                val visible = spaces.filter { kind == "All" || it.text("kind") == kind }
                item {
                    FilterRow(
                        listOf("All") + kinds.map { VenueDirectory.label(it) },
                        if (kind == "All") "All" else VenueDirectory.label(kind),
                    ) { label ->
                        vm.set(
                            "spaceKind",
                            if (label == "All") "All"
                            else kinds.find { VenueDirectory.label(it) == label } ?: "All",
                        )
                    }
                }
                if (visible.isEmpty()) {
                    item {
                        EmptyState(
                            "No spaces of this type",
                            "Choose another type, or add a space.",
                        )
                    }
                } else {
                    items(visible, key = { "space-${it.resourceId()}" }) { r ->
                    SurfaceCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            AppText(
                                r.text("name"),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            RubbishButton(!vm.busy) {
                                vm.confirmDelete(r.text("name"), "save_resource", r)
                            }
                        }
                        AppText(
                            "${VenueDirectory.label(r.text("kind"))} · ${money(r.optInt("rate"))}/hr · ${r.text("status")}",
                            color = Muted,
                        )
                        TextButton(onClick = { vm.openForm("save_resource", r) }) {
                            AppText("Edit space")
                        }
                    }
                    }
                }
            }
            "Inventory" -> {
                item {
                    Row {
                        Button(
                            onClick = {
                                vm.openForm(
                                    "save_product",
                                    obj(
                                        "category_id" to
                                            (vm.rows("categories").firstOrNull()?.categoryId()
                                                ?: "1"),
                                        "threshold" to "5",
                                        "active" to "true",
                                    ),
                                )
                            }
                        ) {
                            AppText("Add product")
                        }
                        TextButton(onClick = { vm.openForm("save_category") }) {
                            AppText("Add category")
                        }
                    }
                }
                val categories = vm.rows("categories")
                val categoryNames = categories.map { it.text("name") }
                item { SectionTitle("Categories") }
                items(categories, key = { "category-${it.categoryId()}" }) { category ->
                    val used =
                        vm.rows("products").any {
                            it.optBoolean("active", true) &&
                                it.text("category_id") == category.categoryId()
                        }
                    SurfaceCard {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppText(
                                category.text("name"),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            if (used) AppText("Used by products", color = Muted, fontSize = 12.sp)
                            else
                                RubbishButton(!vm.busy) {
                                    vm.confirmDelete(
                                        category.text("name"),
                                        "delete_category",
                                        category,
                                    )
                                }
                        }
                        TextButton(onClick = { vm.openForm("save_category", category) }) {
                            AppText("Edit")
                        }
                    }
                }
                val storedCategory = vm.field("inventoryCategory", "All")
                val category =
                    if (storedCategory == "All" || storedCategory in categoryNames) storedCategory
                    else "All"
                val categoryId = categories.find { it.text("name") == category }?.categoryId()
                val products =
                    vm.rows("products").filter { product ->
                        product.optBoolean("active", true) &&
                            (category == "All" || product.text("category_id") == categoryId)
                    }
                item {
                    FilterRow(listOf("All") + categoryNames, category) {
                        vm.set("inventoryCategory", it)
                    }
                }
                if (products.isEmpty()) {
                    item {
                        EmptyState(
                            "No products in this category",
                            "Choose another category, or add a product.",
                        )
                    }
                } else {
                    items(products, key = { "product-${it.productId()}" }) { p ->
                    val categoryName =
                        categories
                            .find { it.categoryId() == p.text("category_id") }
                            ?.text("name")
                            .orEmpty()
                    SurfaceCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            AppText(
                                p.text("name"),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            RubbishButton(!vm.busy) {
                                vm.confirmDelete(p.text("name"), "save_product", p)
                            }
                        }
                        AppText(
                            listOf(categoryName, money(p.optInt("price")), "${p.optInt("stock")} in stock")
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                            color = Muted,
                        )
                        if (p.optInt("stock") <= p.optInt("threshold")) Chip("Low stock", Orange)
                        Row {
                            TextButton(onClick = { vm.openForm("save_product", p) }) {
                                AppText("Edit")
                            }
                            TextButton(
                                onClick = {
                                    vm.openForm(
                                        "restock",
                                        obj(
                                            "id" to p.productId(),
                                            "quantity" to "10",
                                            "reason" to "Delivery",
                                        ),
                                    )
                                }
                            ) {
                                AppText("Restock")
                            }
                        }
                    }
                    }
                }
                val productIds =
                    vm.rows("products")
                        .filter { category == "All" || it.text("category_id") == categoryId }
                        .map { it.productId() }
                        .toSet()
                val movements =
                    vm.rows("stock_records")
                        .onStaffDay(vm, "stockHistoryDay", "created_at")
                        .filter { category == "All" || it.text("product_id") in productIds }
                val unitsIn = movements.sumOf { it.optInt("quantity").coerceAtLeast(0) }
                val unitsOut = movements.sumOf { (-it.optInt("quantity")).coerceAtLeast(0) }
                item {
                    SectionTitle("Stock movements", "Restocks, sales and returned stock")
                }
                item {
                    StaffDateFilter(vm, "stockHistoryDay", "Stock movement date · Malaysia time")
                }
                item {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Stat("$unitsIn", "Units in", Lime, Modifier.weight(1f))
                        Stat("$unitsOut", "Units out", Orange, Modifier.weight(1f))
                        Stat("${movements.size}", "Records", Aqua, Modifier.weight(1f))
                    }
                }
                if (movements.isEmpty()) {
                    item {
                        EmptyState(
                            "No stock movements",
                            if (category == "All") "Try another date, or restock a product."
                            else "No movements for this category on the selected date.",
                        )
                    }
                } else {
                    items(
                        movements,
                        key = {
                            "movement-" +
                                it.text("stock_id").ifBlank {
                                    "${it.text("product_id")}-${it.text("created_at")}-${it.optInt("quantity")}"
                                }
                        },
                    ) { record ->
                        StockMovementCard(vm, record)
                    }
                }
            }
            "Events" -> {
                item {
                    StaffDateFilter(
                        vm,
                        "managerEventHistoryDay",
                        "Competition start date · Malaysia time",
                    )
                }
                item {
                    Button(
                        onClick = {
                            vm.openForm(
                                "save_event",
                                obj("capacity" to "8", "fee" to "1500", "status" to "Open"),
                            )
                        }
                    ) {
                        AppText("Create tournament")
                    }
                }
                items(
                    vm.rows("events")
                        .filter { it.text("status") != "Cancelled" }
                        .onStaffDay(vm, "managerEventHistoryDay", "starts_at")
                ) { e ->
                    SurfaceCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            AppText(
                                e.text("name"),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            RubbishButton(!vm.busy) {
                                vm.confirmDelete(e.text("name"), "save_event", e)
                            }
                        }
                        AppText(
                            "${dateLabel(e.text("starts_at"))} · ${e.text("status")}",
                            color = Muted,
                        )
                        Row {
                            TextButton(onClick = { vm.openForm("save_event", e) }) {
                                AppText("Edit")
                            }
                            if (e.text("status") == "Open")
                                TextButton(
                                    onClick = {
                                        vm.action("bracket", obj("event_id" to e.eventId()))
                                    },
                                    enabled = !vm.busy,
                                ) {
                                    AppText("Generate bracket")
                                }
                        }
                        vm.rows("matches")
                            .filter { it.text("event_id") == e.eventId() }
                            .forEach { m ->
                                AppText(
                                    "R${m.optInt("round")} · ${m.text("team_a","TBD")} vs ${m.text("team_b","Bye / TBD")}",
                                    fontSize = 12.sp,
                                )
                                if (m.optBoolean("done"))
                                    AppText(
                                        "Winner: ${m.text("team_winner", m.text("winner"))}",
                                        color = Lime,
                                        fontSize = 12.sp,
                                    )
                                else if (m.text("team_a").isNotEmpty() && m.text("team_b").isNotEmpty())
                                    Row {
                                        listOf("team_a", "team_b").forEach { nameKey ->
                                            val teamName = m.text(nameKey)
                                            TextButton(
                                                onClick = {
                                                    vm.set("winMatch", m.text("id"))
                                                    vm.set("winTeam", teamName)
                                                    vm.set("winName", teamName)
                                                    vm.set("dialog", "winner")
                                                }
                                            ) {
                                                AppText(
                                                    "$teamName wins",
                                                    fontSize = 11.sp,
                                                )
                                            }
                                        }
                                    }
                            }
                    }
                }
            }
            "Staff" -> {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Button(
                            onClick = { vm.openForm("schedule") },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            AppText("Assign shift", fontSize = 13.sp, maxLines = 1, softWrap = false)
                        }
                        TextButton(
                            onClick = { vm.openForm("weekly_roster") },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        ) {
                            AppText("Weekly roster", fontSize = 13.sp, maxLines = 1, softWrap = false)
                        }
                        TextButton(
                            onClick = {
                                vm.openForm(
                                    "task",
                                    obj("day" to LocalDate.now(CafeZone).toString()),
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        ) {
                            AppText("Assign task", fontSize = 13.sp, maxLines = 1, softWrap = false)
                        }
                    }
                }
                item { StaffDateFilter(vm, "managerStaffHistoryDay", "") }
                items(
                    vm.rows("people").filter { it.text("role") != "customer" },
                    key = { "crew-${it.profileId()}" },
                ) { p ->
                    SurfaceCard {
                        AppText(p.text("name"), fontWeight = FontWeight.Bold)
                        Chip(p.text("role"), Aqua)
                        TextButton(
                            onClick = {
                                vm.set("attendanceStaff", p.profileId())
                                vm.set("attendanceName", p.text("name"))
                                vm.set("dialog", "attendance")
                            }
                        ) {
                            AppText("Check attendance")
                        }
                    }
                }
                item { SectionTitle("Roster") }
                items(vm.rows("shifts").onStaffDay(vm, "managerStaffHistoryDay", "starts_at")) { s
                    ->
                    SurfaceCard {
                        AppText(vm.person(s.staffId()), fontWeight = FontWeight.Bold)
                        AppText(
                            "${dateLabel(s.text("starts_at"))} → ${dateLabel(s.text("ends_at"))}",
                            color = Muted,
                            fontSize = 12.sp,
                        )
                        Chip(s.text("status"))
                        if (s.text("status") == "Scheduled")
                            TextButton(
                                onClick = {
                                    vm.action("cancel_shift", obj("shift_id" to s.shiftId()))
                                },
                                enabled = !vm.busy,
                            ) {
                                AppText("Cancel shift")
                            }
                    }
                }
                item { SectionTitle("Leave decisions") }
                val leaveDecisions =
                    vm.rows("leave_requests").onStaffDay(vm, "managerStaffHistoryDay", "day")
                if (leaveDecisions.isEmpty())
                    item {
                        EmptyState(
                            "No leave requests",
                            "Staff leave requests show here for the selected date.",
                        )
                    }
                else
                    items(leaveDecisions, key = { "leave-${it.leaveRequestId()}" }) { l ->
                        SurfaceCard {
                            AppText(
                                "${vm.person(l.staffId())} · ${l.text("day")}",
                                fontWeight = FontWeight.Bold,
                            )
                            AppText(l.text("reason"), color = Muted)
                            Chip(l.text("status"))
                            if (l.text("status") == "Pending")
                                Row {
                                    listOf("Approved", "Declined").forEach { status ->
                                        TextButton(
                                            onClick = {
                                                vm.action(
                                                    "leave_decision",
                                                    obj(
                                                        "leave_id" to l.leaveRequestId(),
                                                        "status" to status,
                                                    ),
                                                )
                                            },
                                            enabled = !vm.busy,
                                        ) {
                                            AppText(status)
                                        }
                                    }
                                }
                        }
                    }
                item { SectionTitle("Tasks assigned") }
                val assignedTasks =
                    vm.rows("tasks")
                        .filter { task ->
                            val assigner = task.text("assigned_by")
                            assigner.isNotBlank() &&
                                vm.rows("people").any {
                                    it.profileId() == assigner && it.text("role") == "admin"
                                }
                        }
                        .onStaffDay(vm, "managerStaffHistoryDay", "day")
                if (assignedTasks.isEmpty())
                    item {
                        EmptyState(
                            "No assigned tasks",
                            "Tasks an admin assigns show here for the selected date.",
                        )
                    }
                else
                    items(assignedTasks, key = { "assigned-${it.taskId()}" }) { t ->
                        SurfaceCard {
                            AppText(t.text("title"), fontWeight = FontWeight.Bold)
                            AppText(
                                "${vm.person(t.staffId())} · ${t.text("day")}",
                                color = Muted,
                                fontSize = 12.sp,
                            )
                            Chip(if (t.optBoolean("done")) "Done" else "Open", Aqua)
                        }
                    }
            }
            "Members" ->
                items(
                    vm.rows("people").filter { it.text("role") == "customer" },
                    key = { "member-${it.profileId()}" },
                ) { p ->
                    SurfaceCard {
                        AppText(p.text("name"), fontWeight = FontWeight.Bold)
                        AppText(p.text("phone"), color = Muted)
                        TextButton(
                            onClick = {
                                vm.openForm(
                                    "member_profile",
                                    obj(
                                        "profile_id" to p.profileId(),
                                        "name" to p.text("name"),
                                        "phone" to p.text("phone"),
                                    ),
                                )
                            }
                        ) {
                            AppText("Edit member")
                        }
                        TextButton(
                            onClick = {
                                vm.action(
                                    "member_status",
                                    obj(
                                        "profile_id" to p.profileId(),
                                        "active" to !p.optBoolean("active"),
                                    ),
                                )
                            },
                            enabled = !vm.busy,
                        ) {
                            AppText(
                                if (p.optBoolean("active")) "Deactivate account"
                                else "Reactivate account"
                            )
                        }
                    }
                }
            "Promo codes" -> {
                item {
                    StaffDateFilter(
                        vm,
                        "managerPromoHistoryDay",
                        "Promo start date · Malaysia time",
                    )
                }
                item {
                    Button(onClick = { vm.openForm("save_promotion", obj("active" to "true")) }) {
                        AppText("Create promo code")
                    }
                }
                val promos = vm.rows("promotions").onStaffDay(vm, "managerPromoHistoryDay", "starts_at")
                if (promos.isEmpty())
                    item {
                        EmptyState(
                            "No promo codes",
                            "Create an offer and share its code with customers.",
                        )
                    }
                else
                    items(promos, key = { "promo-${it.promotionId()}" }) { p ->
                        SurfaceCard {
                            AppText(
                                p.text("code"),
                                fontWeight = FontWeight.Bold,
                                color = Lime,
                                localize = false,
                            )
                            AppText(p.text("title"))
                            AppText(
                                "${p.text("scope")} · " +
                                    when (p.text("benefit")) {
                                        "Free" -> "Free"
                                        "Fixed" -> money(p.optInt("amount"))
                                        else -> "${p.optInt("amount")}% off"
                                    }
                            )
                            AppText(
                                "${dateLabel(p.text("starts_at"))} → ${dateLabel(p.text("ends_at"))}",
                                color = Muted,
                                fontSize = 12.sp,
                            )
                            AppText(
                                "${p.optInt("used")} / ${p.optInt("usage_limit")} used · ${p.optInt("per_user_limit")} per customer",
                                color = Muted,
                                fontSize = 12.sp,
                            )
                            if (p.text("target_user").isNotBlank())
                                AppText("Customer: ${vm.person(p.text("target_user"))}", color = Muted)
                            Chip(if (p.optBoolean("active")) "Enabled" else "Disabled", Aqua)
                            TextButton(
                                onClick = {
                                    vm.openForm(
                                        "save_promotion",
                                        JSONObject(p.toString())
                                            .put("percent", p.optInt("amount"))
                                            .put(
                                                "amount_rm",
                                                "%.2f".format(
                                                    java.util.Locale.US,
                                                    p.optInt("amount") / 100.0,
                                                ),
                                            ),
                                    )
                                }
                            ) {
                                AppText("Edit promo code")
                            }
                        }
                    }
            }
            "Rewards" -> {
                item {
                    Button(
                        onClick = {
                            vm.openForm(
                                "save_reward",
                                obj("stock" to "10", "points" to "100", "active" to "true"),
                            )
                        }
                    ) {
                        AppText("Create reward")
                    }
                }
                items(
                    vm.rows("rewards").filter { !it.optBoolean("removed") },
                    key = { "reward-${it.rewardId()}" },
                ) { r ->
                    SurfaceCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            AppText(
                                r.text("name"),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            RubbishButton(!vm.busy) {
                                vm.confirmDelete(r.text("name"), "save_reward", r)
                            }
                        }
                        AppText(
                            "${r.optInt("points")} points · ${r.optInt("stock")} left",
                            color = Muted,
                        )
                        if (!r.optBoolean("active", true)) Chip("Unavailable", Orange)
                        TextButton(onClick = { vm.openForm("save_reward", r) }) {
                            AppText("Edit reward")
                        }
                    }
                }
            }
            else -> {
                item {
                    StaffDateFilter(
                        vm,
                        "reportHistoryDay",
                        "Payment / session / attendance date · Malaysia time",
                    )
                }
                val paidBills =
                    vm.rows("bills").onStaffDay(vm, "reportHistoryDay", "created_at").filter {
                        it.text("status", "Paid") == "Paid"
                    }
                val summary = report?.rows?.firstOrNull()
                val totals =
                    if (summary?.has("revenue_total") == true)
                        listOf(
                            "Booking" to summary.optInt("revenue_booking"),
                            "Order" to summary.optInt("revenue_order"),
                            "Event" to summary.optInt("revenue_event"),
                            "Extension" to summary.optInt("revenue_extension"),
                        )
                    else
                        listOf("Booking", "Order", "Event", "Extension").map { kind ->
                            kind to paidBills.filter { it.text("kind") == kind }.sumOf { it.optInt("total") }
                        }
                val revenue =
                    if (summary?.has("revenue_total") == true) summary.optInt("revenue_total")
                    else paidBills.sumOf { it.optInt("total") }
                item {
                    Stat(
                        money(revenue),
                        if (vm.field("reportHistoryDay").isBlank()) "Paid revenue · all time"
                        else "Paid revenue · selected date",
                        Lime,
                        Modifier.fillMaxWidth(),
                    )
                }
                item {
                    SurfaceCard {
                        AppText("Revenue mix", fontWeight = FontWeight.Bold)
                        totals.forEachIndexed { i, (kind, value) ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                AppText(kind, color = Muted)
                                AppText(money(value))
                            }
                            LinearProgressIndicator(
                                progress = {
                                    if (totals.sumOf { it.second } == 0) 0f
                                    else value.toFloat() / totals.sumOf { it.second }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                color = listOf(Lime, Orange, Violet, Aqua)[i],
                            )
                        }
                    }
                }
                item {
                    SurfaceCard {
                        AppText("Operations", fontWeight = FontWeight.Bold)
                        if (report != null) StaffRecordFooter(report)
                        AppText(
                            "${report?.rows?.firstOrNull()?.optInt("completed_sessions") ?: "—"} completed sessions"
                        )
                        AppText(
                            "${vm.rows("products").count{it.optBoolean("active", true) && it.optInt("stock")<=it.optInt("threshold")}} low-stock products now"
                        )
                        AppText(
                            "${report?.rows?.firstOrNull()?.optInt("worked_minutes") ?: "—"} worked minutes · ${report?.rows?.firstOrNull()?.optInt("late_minutes") ?: "—"} late minutes"
                        )
                    }
                }
                item { SectionTitle("Recent 10 bills") }
                val recentBills =
                    vm.rows("bills")
                        .onStaffDay(vm, "reportHistoryDay", "created_at")
                        .sortedByDescending { it.text("created_at") }
                        .take(10)
                if (recentBills.isEmpty())
                    item {
                        EmptyState(
                            "No bills",
                            "Counter and checkout payments show here for the selected date.",
                        )
                    }
                else
                    items(recentBills, key = { "bill-${it.billId()}" }) { b ->
                        SurfaceCard {
                            AppText(
                                "${b.text("kind")} · ${money(b.optInt("total"))}",
                                fontWeight = FontWeight.Bold,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Chip(b.text("status", "Paid"))
                                Chip(
                                    if (b.text("environment") == "test") "Checkout" else "Counter",
                                    Aqua,
                                )
                            }
                            AppText(
                                historyDateLabel(b.text("created_at")),
                                color = Muted,
                                fontSize = 12.sp,
                            )
                            if (vm.canVoidBill(b))
                                TextButton(
                                    onClick = {
                                        vm.openForm("void_bill", obj("bill_id" to b.billId()))
                                    }
                                ) {
                                    AppText("Void unfulfilled payment")
                                }
                        }
                    }
                item { SectionTitle("Best sellers") }
                val sellers = reportSellers(summary, vm)
                if (sellers.isEmpty())
                    item {
                        EmptyState(
                            "No sales",
                            "Paid café orders show here for the selected date.",
                        )
                    }
                else
                    item {
                        val top = sellers.maxOf { it.second }.coerceAtLeast(1)
                        SurfaceCard {
                            AppText(
                                "${sellers.sumOf { it.second }} items sold",
                                color = Muted,
                                fontSize = 13.sp,
                            )
                            sellers.forEachIndexed { index, (name, qty) ->
                                val accent = listOf(Lime, Orange, Violet).getOrElse(index) { Aqua }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Chip("${index + 1}", accent)
                                    Column(
                                        Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            AppText(
                                                name,
                                                Modifier.weight(1f),
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            AppText("$qty sold", color = Muted, fontSize = 12.sp)
                                        }
                                        LinearProgressIndicator(
                                            progress = { qty.toFloat() / top },
                                            modifier = Modifier.fillMaxWidth(),
                                            color = accent,
                                            trackColor = accent.copy(alpha = .16f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                item {
                    Button(
                        onClick = {
                            shareText(
                                context,
                                "CTFLY revenue report",
                                "Kind,Revenue (RM)\n" +
                                    totals.joinToString("\n") {
                                        "${it.first},${"%.2f".format(java.util.Locale.US,it.second/100.0)}"
                                    },
                            )
                        }
                    ) {
                        AppText("Share revenue report")
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminModulesScreen(vm: AppViewModel) {
    val modules =
        listOf(
            Triple("Members", Icons.Outlined.People, "Edit member profiles and account status."),
            Triple("Rewards", Icons.Outlined.CardGiftcard, "Create and update loyalty rewards."),
            Triple("Promo codes", Icons.Outlined.LocalOffer, "Create and update customer promo codes."),
            Triple("Reports", Icons.Outlined.Assessment, "Revenue mix, operations and recent bills."),
        )
    LazyVerticalGrid(
        columns = GridCells.Adaptive(280.dp),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Eyebrow("MANAGER CONSOLE", Violet)
                AppText("Modules", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(4.dp))
            }
        }
        items(modules) { (target, icon, description) ->
            Card(
                onClick = { vm.set("manageTab", target) },
                colors = CardDefaults.cardColors(containerColor = Panel),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    AppIcon(icon, null, tint = Violet)
                    AppText(
                        target,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    AppText(description, color = Muted)
                    AppText("Open module", color = Violet)
                }
            }
        }
    }
}

@Composable
private fun StockMovementCard(vm: AppViewModel, record: JSONObject) {
    val qty = record.optInt("quantity")
    val inbound = qty >= 0
    val product =
        vm.rows("products")
            .find { it.productId() == record.text("product_id") }
            ?.text("name")
            .orEmpty()
            .ifBlank { "Unknown product" }
    SurfaceCard {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(if (inbound) "Stock in" else "Stock out", if (inbound) Lime else Orange)
                AppText(product, fontWeight = FontWeight.Bold)
                AppText(stockReasonLabel(record.text("reason")), color = Muted, fontSize = 13.sp)
                AppText(
                    historyDateLabel(record.text("created_at")),
                    color = Muted,
                    fontSize = 12.sp,
                )
            }
            AppText(
                if (inbound) "+$qty" else "$qty",
                color = if (inbound) Lime else Orange,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                localize = false,
            )
        }
    }
}

private fun stockReasonLabel(reason: String): String {
    val cleaned = reason.replace("Released test checkout hold", "Released checkout hold")
    return when {
        cleaned.startsWith("Order ") ->
            "Sold · order #${cleaned.removePrefix("Order ").trim().take(8)}"
        cleaned == "Cancelled order" -> "Returned · cancelled order"
        cleaned == "Released checkout hold" -> "Returned · checkout hold released"
        cleaned == "Opening stock" -> "Opening stock"
        cleaned.isBlank() -> "Restock"
        else -> "Restock · $cleaned"
    }
}

private fun reportSellers(summary: JSONObject?, vm: AppViewModel): List<Pair<String, Int>> {
    val listed = summary?.optJSONArray("best_sellers")
    if (summary?.has("best_sellers") == true && listed != null) {
        return (0 until listed.length()).mapNotNull { index ->
            listed.optJSONObject(index)?.let { item -> item.text("name") to item.optInt("qty") }
        }
    }
    return vm.rows("order_items")
        .filter { item ->
            vm.rows("orders").any { order ->
                order.orderId() == item.text("order_id") &&
                    onStaffDay(order.text("created_at"), vm.field("reportHistoryDay")) &&
                    order.optBoolean("paid") &&
                    order.text("status") != "Cancelled"
            }
        }
        .groupBy { it.text("name") }
        .map { (name, lines) -> name to lines.sumOf { it.optInt("qty") } }
        .sortedByDescending { it.second }
}

private fun AppViewModel.canVoidBill(bill: JSONObject): Boolean {
    if (bill.text("status", "Paid") != "Paid" || bill.text("environment") == "test") return false
    val source = bill.text("source_id")
    if (source.isBlank()) return false
    return when (bill.text("kind")) {
        "Booking" -> {
            val booking = rows("bookings").find { it.bookingId() == source } ?: return false
            booking.text("status") == "Confirmed" && startsLater(booking.text("starts_at"))
        }
        "Order" -> rows("orders").find { it.orderId() == source }?.text("status") == "Pending"
        "Event" -> {
            val registration =
                rows("registrations").find { it.registrationId() == source } ?: return false
            rows("events").find { it.eventId() == registration.eventId() }?.text("status") == "Open"
        }
        else -> false
    }
}

private fun startsLater(value: String): Boolean {
    val text = value.trim().replace(' ', 'T')
    val instant =
        runCatching { java.time.OffsetDateTime.parse(text).toInstant() }
            .recoverCatching { java.time.Instant.parse(text) }
            .getOrNull() ?: return false
    return instant.isAfter(java.time.Instant.now())
}
