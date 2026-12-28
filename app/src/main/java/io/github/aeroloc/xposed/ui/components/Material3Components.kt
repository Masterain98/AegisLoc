package io.github.aeroloc.xposed.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width

data class M3PageColors(val title: Color, val summary: Color, val card: Color)

@Composable
fun m3PageColors() = M3PageColors(
    title = MaterialTheme.colorScheme.onSurface,
    summary = MaterialTheme.colorScheme.onSurfaceVariant,
    card = MaterialTheme.colorScheme.surfaceContainer
)

@Composable
fun M3Card(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    cornerRadius: Dp = 12.dp,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val colors = CardDefaults.cardColors(
        containerColor = if (elevated) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow
    )
    if (elevated) {
        ElevatedCard(modifier = modifier, shape = shape, colors = colors) {
            Column(Modifier.padding(contentPadding), content = content)
        }
    } else {
        Card(modifier = modifier, shape = shape, colors = colors) {
            Column(Modifier.padding(contentPadding), content = content)
        }
    }
}

@Composable
fun M3StatusChip(text: String, dotColor: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
        Text(text, style = MaterialTheme.typography.labelLarge, color = dotColor)
    }
}

@Composable
fun M3SectionHeading(title: String, supportingText: String? = null, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        supportingText?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

enum class M3ButtonStyle { Primary, Secondary, Transparent }

@Composable
fun M3Button(
    modifier: Modifier = Modifier,
    style: M3ButtonStyle = M3ButtonStyle.Primary,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit
) {
    when (style) {
        M3ButtonStyle.Primary -> Button(modifier = modifier, enabled = enabled, contentPadding = contentPadding, onClick = onClick, content = content)
        M3ButtonStyle.Secondary -> FilledTonalButton(modifier = modifier, enabled = enabled, contentPadding = contentPadding, onClick = onClick, content = content)
        M3ButtonStyle.Transparent -> TextButton(modifier = modifier, enabled = enabled, contentPadding = contentPadding, onClick = onClick, content = content)
    }
}

@Composable
fun M3Switch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = modifier)
}

@Composable
fun M3Group(
    title: String?,
    footer: String? = null,
    colors: M3PageColors = m3PageColors(),
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        title?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.titleMedium, color = colors.title, modifier = Modifier.padding(horizontal = 4.dp))
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = colors.card)
        ) { Column(content = content) }
        footer?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.summary, modifier = Modifier.padding(horizontal = 4.dp)) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun M3Item(
    title: @Composable () -> Unit,
    summary: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    leadingCenterVertically: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = ListItemDefaults.ContentPadding
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null || onLongClick != null) {
                    Modifier
                        .combinedClickable(
                            onClick = onClick ?: {},
                            onLongClick = onLongClick
                        )
                        .semantics { role = Role.Button }
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        if (leading != null) {
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .then(
                        if (leadingCenterVertically) {
                            Modifier.align(Alignment.CenterVertically)
                        } else {
                            Modifier.padding(top = 2.dp)
                        }
                    ),
                contentAlignment = Alignment.TopCenter
            ) {
                leading()
            }
            Spacer(Modifier.width(16.dp))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            title()
            summary?.invoke()
        }
        if (trailing != null) {
            Box(
                modifier = Modifier
                    .padding(start = 12.dp)
                    .align(Alignment.CenterVertically)
            ) {
                trailing()
            }
        }
    }
}

@Composable fun M3Divider() { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }

@Composable
fun M3TextField(
    modifier: Modifier = Modifier,
    value: String,
    onValueChange: (String) -> Unit,
    title: String? = null,
    placeholder: String? = null,
    minLines: Int = 1,
    maxLines: Int = Int.MAX_VALUE,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    OutlinedTextField(
        modifier = modifier,
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        label = title?.let { { Text(it) } },
        placeholder = placeholder?.let { { Text(it) } },
        minLines = minLines,
        maxLines = maxLines,
        singleLine = maxLines == 1,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun M3SegmentedControl(modifier: Modifier = Modifier, labels: List<String>, selectedIndex: Int, onSelected: (Int) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        labels.forEachIndexed { index, label ->
            SegmentedButton(
                selected = index == selectedIndex,
                onClick = { onSelected(index) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = labels.size),
                label = { Text(label, maxLines = 1) }
            )
        }
    }
}

@Composable
fun M3Slider(modifier: Modifier = Modifier, value: Float, onValueChange: (Float) -> Unit, onValueChangeFinished: (() -> Unit)? = null, valueRange: ClosedFloatingPointRange<Float>) {
    Slider(modifier = modifier, value = value, onValueChange = onValueChange, onValueChangeFinished = onValueChangeFinished, valueRange = valueRange)
}

@Composable
fun M3ProgressBar(modifier: Modifier = Modifier, progress: Float, playing: Boolean = false) {
    LinearProgressIndicator(modifier = modifier, progress = { progress.coerceIn(0f, 1f) })
}

data class M3DialogAction(val text: String, val onClick: () -> Unit)
object M3DialogDefaults { val contentPadding: Dp = 24.dp }

@Composable
fun M3Dialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    title: String,
    message: String,
    content: (@Composable () -> Unit)? = null,
    confirmAction: M3DialogAction,
    dismissAction: M3DialogAction,
    material: Any? = null,
    backdrop: Any? = null
) {
    if (visible) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodyMedium)
                    content?.invoke()
                }
            },
            confirmButton = { TextButton(onClick = confirmAction.onClick) { Text(confirmAction.text) } },
            dismissButton = { TextButton(onClick = dismissAction.onClick) { Text(dismissAction.text) } }
        )
    }
}

fun Modifier.m3VerticalScroll(state: androidx.compose.foundation.ScrollState): Modifier = verticalScroll(state)
