package io.github.offlineglass.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.MaterialTheme
import io.github.offlineglass.ui.ManagerMaterialText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp

internal const val PROJECT_GITHUB_URL = OWN_REPO_URL

@Composable
internal fun AuthorInfoPage(padding: PaddingValues) {
    ManagerAboutPage(padding = padding, miuix = false)
}

@Composable
internal fun AuthorInfoContent(miuix: Boolean = false) {
    val uriHandler = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        InfoLinkCard(
            miuix = miuix,
            title = "LiquidTab · GitHub",
            summary = OWN_REPO_URL,
            onClick = { uriHandler.openUri(OWN_REPO_URL) },
        )
    }
}

/** Use the same preference layout and trailing arrow as the other home cards. */
@Composable
internal fun InfoLinkCard(
    miuix: Boolean,
    title: String,
    summary: String,
    onClick: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
) {
    if (miuix) {
        ManagerStyleCard(Modifier.fillMaxWidth()) {
            ManagerArrowPreference(
                title = title,
                summary = summary,
                startAction = leading,
                onClick = onClick,
            )
        }
    } else {
        ManagerMaterialCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = onClick,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        ) {
            androidx.compose.material3.ListItem(
                headlineContent = { Text(title) },
                supportingContent = { Text(summary) },
                leadingContent = leading,
                trailingContent = {
                    androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.Filled.ChevronRight,
                        null,
                    )
                },
            )
        }
    }
}
