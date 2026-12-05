package com.kinetism.app.ui.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kinetism.app.ui.common.KScaffold
import com.kinetism.app.ui.common.ago
import com.kinetism.data.backend.Timestamps
import com.kinetism.data.model.NotificationRow
import com.kinetism.data.repo.KinetismRepository
import com.kinetism.ui.components.EmptyState
import com.kinetism.ui.components.KCard
import com.kinetism.ui.theme.Kin
import kotlinx.coroutines.launch

/** Short, non-clinical text for each notification type (push payloads carry no clinical detail). */
fun notificationTitle(n: NotificationRow): String = when (n.type) {
    NotificationRow.TYPE_PLAN_PENDING -> "A new exercise plan needs your review"
    NotificationRow.TYPE_APPROVAL_DECISION -> "Your physiotherapist decided on your exercise plan"
    NotificationRow.TYPE_PLAN_CHANGE -> "Your exercise plan changed"
    NotificationRow.TYPE_REMINDER -> "Reminder from your physiotherapist"
    NotificationRow.TYPE_MESSAGE -> "New message"
    else -> "Kinetism update"
}

@Composable
fun NotificationsScreen(
    repository: KinetismRepository,
    onBack: (() -> Unit)?,
    onOpenPlan: (planId: String) -> Unit,
    title: String = "Notifications",
) {
    val items by repository.notifications().collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    KScaffold(title = title, onBack = onBack, largeTitle = onBack == null) {
        if (items.isEmpty()) {
            EmptyState("No notifications", "Plan decisions and reminders from your physiotherapist appear here.")
        }
        for (n in items) {
            val unread = n.readAt == null
            KCard(
                highlight = unread,
                onClick = {
                    scope.launch { repository.markNotificationRead(n) }
                    if (n.relatedTable == "exercise_plans" && n.relatedId != null) onOpenPlan(n.relatedId!!)
                },
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    if (unread) {
                        Surface(Modifier.size(10.dp), shape = CircleShape, color = Kin.Accent) {}
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(notificationTitle(n), style = MaterialTheme.typography.titleSmall, fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium)
                        n.body?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        Timestamps.parse(n.createdAt)?.let { Text(ago(it), style = MaterialTheme.typography.bodySmall, color = Kin.Faint) }
                    }
                }
            }
        }
    }
}
