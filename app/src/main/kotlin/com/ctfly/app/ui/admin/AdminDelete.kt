package com.ctfly.app.ui.admin

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ctfly.app.database.remote.text
import com.ctfly.app.state.AppViewModel
import com.ctfly.app.ui.common.AppIcon
import org.json.JSONObject

@Composable
fun RubbishButton(
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = modifier.size(40.dp)) {
        AppIcon(Icons.Outlined.Delete, "Delete", Modifier.size(22.dp), Color(0xFFFF3B30))
    }
}

fun AppViewModel.confirmDelete(label: String, action: String, row: JSONObject) {
    val body = JSONObject(row.toString())
    val serverAction =
        when (action) {
            "save_reward" -> "delete_reward"
            else -> action
        }
    when (action) {
        "save_resource" -> {
            body.put("status", "Retired")
            if (body.text("description").length < 3)
                body.put(
                    "description",
                    body.text("description").padEnd(3, '.').ifBlank { "Retired space" },
                )
        }
        "save_product" -> body.put("active", false)
        "save_event" -> body.put("status", "Cancelled")
    }
    set("deleteLabel", label)
    set("deleteAction", serverAction)
    set("deleteBody", body.toString())
    set("dialog", "deleteItem")
}
