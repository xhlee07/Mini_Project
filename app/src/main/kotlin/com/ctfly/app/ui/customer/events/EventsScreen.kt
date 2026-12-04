package com.ctfly.app.ui.customer.events

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ctfly.app.database.remote.eventId
import com.ctfly.app.database.remote.obj
import com.ctfly.app.database.remote.registrationId
import com.ctfly.app.database.remote.text
import com.ctfly.app.domain.money
import com.ctfly.app.domain.parseFormTimestamp
import com.ctfly.app.state.AppViewModel
import com.ctfly.app.ui.admin.events.EventInformation
import com.ctfly.app.ui.admin.events.EventPoster
import com.ctfly.app.ui.common.AppText
import com.ctfly.app.ui.common.Aqua
import com.ctfly.app.ui.common.Chip
import com.ctfly.app.ui.common.EmptyState
import com.ctfly.app.ui.common.Hero
import com.ctfly.app.ui.common.Lime
import com.ctfly.app.ui.common.Muted
import com.ctfly.app.ui.common.Orange
import com.ctfly.app.ui.common.SectionTitle
import com.ctfly.app.ui.common.SurfaceCard
import com.ctfly.app.ui.common.Violet
import com.ctfly.app.ui.payment.PayButton
import kotlinx.coroutines.launch

@Composable
fun EventsScreen(vm: AppViewModel) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(vm.userId) { vm.refresh(silent = true) }
    val events = vm.rows("events").filter { it.text("status") !in listOf("Cancelled", "Draft") }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Hero(
                "THE ARENA",
                "Small stage.\nBig moments.",
                "Join the bracket. Find your rivals. Play for the story.",
                "tournament_banner",
                Violet,
            )
        }
        item {
            SectionTitle(
                "Upcoming & live",
                "One team. One shot.",
                action = if (events.isNotEmpty()) "View competitions" else "",
            ) {
                scope.launch { listState.animateScrollToItem(2) }
            }
        }
        items(events, key = { it.eventId() }) { e ->
            SurfaceCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Chip(e.text("game"), Violet)
                    Chip(e.text("status"), Aqua)
                }
                EventPoster(e.text("poster_url"), Modifier.fillMaxWidth().height(170.dp))
                AppText(e.text("name"), style = MaterialTheme.typography.titleLarge)
                EventInformation(e)
                AppText(
                    "${money(e.optInt("fee"))} / team · ${e.optInt("capacity")} slots",
                    color = Violet,
                )
                val mine =
                    vm.rows("registrations").find {
                        it.text("event_id") == e.eventId() && it.text("status") == "Registered"
                    }
                if (mine == null && e.text("status") == "Open") {
                    val cutoff = parseFormTimestamp(
                        e.text("registration_closes_at").ifBlank { e.text("starts_at") }
                    )
                    if (cutoff != null && cutoff.toEpochMilli() <= vm.nowMillis) {
                        Chip("Registration closed", Orange)
                    } else {
                        Button(
                            onClick = {
                                vm.set("selectedEvent", e.eventId())
                                vm.set("dialog", "event")
                            },
                            enabled = !vm.busy,
                        ) {
                            AppText("Enter tournament →")
                        }
                    }
                }
                if (mine != null) {
                    AppText("Your team: ${mine.text("team")}", color = Lime)
                    if (
                        vm.rows("test_payments").any {
                            it.text("source_id") == mine.registrationId() &&
                                it.text("status") == "Succeeded"
                        }
                    )
                        Chip("Online payment", Aqua)
                    if (!mine.optBoolean("paid")) {
                        AppText("Entry fee payable at counter", color = Orange)
                        PayButton(vm, "Event", mine.registrationId())
                        TextButton(
                            onClick = { vm.action("withdraw_event", obj("id" to mine.registrationId())) },
                            enabled = !vm.busy,
                        ) {
                            AppText("Withdraw entry")
                        }
                    }
                }
                val matches = vm.rows("matches").filter { it.text("event_id") == e.eventId() }
                if (matches.isNotEmpty()) {
                    HorizontalDivider()
                    AppText("Tournament bracket", fontWeight = FontWeight.Bold)
                    matches.forEach { m ->
                        AppText(
                            "R${m.optInt("round")} · ${m.text("team_a","TBD")}  vs  ${m.text("team_b","Bye / TBD")}" +
                                (if (m.optBoolean("done")) "  → ${m.text("team_winner", m.text("winner"))}" else ""),
                            fontSize = 12.sp,
                            color = Muted,
                        )
                    }
                }
            }
        }
        if (events.isEmpty())
            item { EmptyState("The next match is coming", "Check back for new tournaments.") }
    }
}
