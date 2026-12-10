package com.ctfly.app.ui.customer.cafe

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ctfly.app.database.remote.obj
import com.ctfly.app.database.remote.rows
import com.ctfly.app.database.remote.categoryId
import com.ctfly.app.database.remote.orderId
import com.ctfly.app.database.remote.productId
import com.ctfly.app.database.remote.text
import com.ctfly.app.domain.dateLabel
import com.ctfly.app.domain.money
import com.ctfly.app.state.AppViewModel
import com.ctfly.app.ui.common.tr
import com.ctfly.app.ui.common.AppIcon
import com.ctfly.app.ui.common.AppText
import com.ctfly.app.ui.common.Aqua
import com.ctfly.app.ui.common.EmptyState
import com.ctfly.app.ui.common.Eyebrow
import com.ctfly.app.ui.common.FilterRow
import com.ctfly.app.ui.common.Ink
import com.ctfly.app.ui.common.Input
import com.ctfly.app.ui.common.Lime
import com.ctfly.app.ui.common.Muted
import com.ctfly.app.ui.common.Orange
import com.ctfly.app.ui.common.Panel
import com.ctfly.app.ui.common.ProductImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONObject

fun AppViewModel.openCafeOrders() {
    set("page", "Bookings")
    set("bookingTab", "Orders")
}

fun AppViewModel.openPickup(order: JSONObject) {
    openCafeOrders()
    set("selectedOrder", order.orderId())
    set("dialog", "pickupQr")
}

@Composable
fun CafeScreen(vm: AppViewModel) {
    val compactLandscape = LocalConfiguration.current.screenHeightDp < 500
    val query = vm.field("search")
    val category = vm.field("category", "All")
    val categories = listOf("All", "Favorites") + vm.rows("categories").map { it.text("name") }
    val favorites = vm.rows("favorites").map { it.text("product_id") }.toSet()
    val products =
        vm.rows("products").filter { p ->
            p.optBoolean("active", true) &&
                p.text("name").contains(query, true) &&
                (category == "All" ||
                    category == "Favorites" && p.productId() in favorites ||
                    vm.rows("categories").any {
                        it.categoryId() == p.text("category_id") && it.text("name") == category
                    })
        }
    val quantity = vm.cart().values.sum()
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns =
                GridCells.Adaptive(if (LocalDensity.current.fontScale > 1.3f) 190.dp else 148.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    bottom = if (quantity > 0) 84.dp else 16.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!compactLandscape) {
                        Eyebrow("THE PIT STOP", Orange)
                        AppText(
                            "Play hungry? Never.",
                            style = MaterialTheme.typography.headlineMedium,
                        )
                    }
                    Input("Search drinks & bites", query, { vm.set("search", it) })
                    FilterRow(categories, category) { vm.set("category", it) }
                }
            }
            items(products, key = { it.productId() }) { p ->
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Panel),
                ) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        ProductImage(
                            p.text("image"),
                            Modifier.fillMaxWidth().height((maxWidth / 1.25f).coerceAtMost(180.dp)),
                            p.text("name"),
                        )
                        IconButton(
                            onClick = { vm.action("favorite", obj("id" to p.productId())) },
                            modifier = Modifier.align(Alignment.TopEnd),
                        ) {
                            AppIcon(
                                if (p.productId() in favorites) Icons.Outlined.Favorite
                                else Icons.Outlined.FavoriteBorder,
                                "Favorite",
                                tint = Lime,
                            )
                        }
                    }
                    Column(
                        Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AppText(p.text("name"), fontWeight = FontWeight.Bold, minLines = 2)
                        AppText(
                            money(p.optInt("price")),
                            color = Orange,
                            fontWeight = FontWeight.Bold,
                        )
                        val qty = vm.cart()[p.productId()] ?: 0
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            if (qty > 0) {
                                IconButton(onClick = { vm.cartChange(p.productId(), -1) }) {
                                    AppIcon(Icons.Outlined.Remove, "Remove one")
                                }
                                AppText(qty.toString())
                            } else {
                                AppText(
                                    if (p.optInt("stock") == 0) "Sold out"
                                    else "${p.optInt("stock")} available",
                                    fontSize = 11.sp,
                                    color = Muted,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            FilledIconButton(
                                onClick = { vm.cartChange(p.productId(), 1) },
                                enabled = p.optInt("stock") > qty,
                            ) {
                                AppIcon(Icons.Outlined.Add, "Add ${p.text("name")}")
                            }
                        }
                    }
                }
            }
            if (products.isEmpty())
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState("Nothing here yet", "Try another search or category.")
                }
        }
        if (quantity > 0) {
            SmallFloatingActionButton(
                onClick = { if (!vm.busy) vm.set("dialog", "cart") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                containerColor = Lime,
                contentColor = Ink,
            ) {
                BadgedBox(
                    badge = { Badge { AppText(quantity.toString()) } },
                    modifier = Modifier.padding(8.dp),
                ) {
                    AppIcon(Icons.Outlined.ShoppingCart, "Review & pay")
                }
            }
        }
    }
}

@Composable
fun OrderPickupDetails(vm: AppViewModel, order: JSONObject) {
    when (order.text("status")) {
        "Ready" -> {
            AppText("Your order is ready!", color = Lime, fontWeight = FontWeight.Bold)
            AppText(
                "Please come to the café counter. Show your pickup QR to staff to collect your order.",
                fontSize = 13.sp,
                color = Muted,
            )
            Button(
                onClick = { vm.openPickup(order) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                AppIcon(Icons.Outlined.QrCode2, null)
                Spacer(Modifier.width(8.dp))
                AppText("Show pickup QR")
            }
        }
        "Received",
        "Delivered" -> {
            AppText("Collected. Enjoy your food!", color = Aqua)
            if (order.text("received_at").isNotBlank())
                AppText(dateLabel(order.text("received_at")), color = Muted, fontSize = 12.sp)
        }
        "Preparing" ->
            AppText(
                "We’re preparing your order. We’ll let you know when it’s ready.",
                color = Muted,
                fontSize = 13.sp,
            )
    }
}

@Composable
fun PickupQrContent(vm: AppViewModel) {
    val order = vm.rows("orders").find { it.orderId() == vm.field("selectedOrder") }
    if (order == null || !order.optBoolean("paid") || order.text("status") != "Ready") {
        EmptyState(
            if (order?.text("status") in listOf("Received", "Delivered")) "Order collected"
            else "Pickup QR is not available yet",
            "Your pickup QR appears when your paid order is ready.",
        )
        return
    }
    AppText("Order #${order.orderId().take(8)}", fontWeight = FontWeight.Bold)
    AppText("Your order is ready!", color = Lime)
    val token = order.text("pickup_token")
    if (token.isBlank()) {
        AppText("Pickup is being updated. Please ask staff for help.", color = Orange)
        return
    }
    val bitmap =
        remember(token) {
            val qr = QRCodeWriter().encode("ctfly-pickup:$token", BarcodeFormat.QR_CODE, 512, 512)
            Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
                .apply {
                    setPixels(
                        IntArray(512 * 512) { i ->
                            if (qr[i % 512, i / 512]) android.graphics.Color.BLACK
                            else android.graphics.Color.WHITE
                        },
                        0,
                        512,
                        0,
                        0,
                        512,
                        512,
                    )
                }
                .asImageBitmap()
        }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val qrSize = (LocalConfiguration.current.screenHeightDp - 230).coerceIn(128, 300).dp
        Image(
            bitmap,
            tr("Order pickup QR code"),
            Modifier.widthIn(max = qrSize).fillMaxWidth().aspectRatio(1f),
        )
    }
    AppText(
        "Show this QR to staff at the café counter. Staff will scan it before handing over your order. This code can only be used once.",
        color = Muted,
        fontSize = 13.sp,
    )
    vm.rows("order_items")
        .filter { it.text("order_id") == order.orderId() }
        .forEach { AppText("${it.optInt("qty")} × ${it.text("name")}") }
}
