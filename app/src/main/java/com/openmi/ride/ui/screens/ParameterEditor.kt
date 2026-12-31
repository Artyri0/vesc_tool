package com.openmi.ride.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.openmi.ride.R

@Composable
internal fun <T : Any> ParameterEditor(
    section: ConfigSection,
    pages: List<Page<T>>,
    firstPage: Int,
    current: T?,
    preview: T,
    defaults: T?,
    connected: Boolean,
    status: String,
    onRead: () -> Unit,
    onRequestDefaults: () -> Unit,
    onWrite: (T) -> Unit,
    validLimits: (T) -> Boolean = { true }
) {
    val cs = MaterialTheme.colorScheme
    var pageIndex by rememberSaveable { mutableIntStateOf(firstPage) }
    val page = pages[pageIndex]
    val baseline = current ?: preview
    // Keep partially entered decimals and minus signs while editing. An invalid field
    // blocks the entire write even if the user switches to a different category.
    var draft by remember(current) { mutableStateOf(baseline) }
    val inputs = remember(current) { mutableStateMapOf<Parameter<T>, String>() }
    val invalid = inputs.any { (p, text) -> (p.control as NumberControl).parse(text) == null }
    val limitsOk = validLimits(draft)
    var help by remember(current) { mutableStateOf<Parameter<T>?>(null) }
    var confirm by remember(current) { mutableStateOf(false) }
    val pending = status.startsWith("Waiting for ")
    val writable = connected && !pending && current != null && !invalid && limitsOk && draft != current
    val focus = LocalFocusManager.current

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilledTonalButton(
            onClick = onRead, enabled = connected && !pending, modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 8.dp)
        ) {
            Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.read_cfg))
        }
        Button(
            onClick = { focus.clearFocus(); confirm = true }, enabled = writable,
            modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)
        ) {
            Icon(Icons.Rounded.Upload, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.write_cfg))
        }
    }
    val reading = status.startsWith("Reading ")
    val noticeText = when {
        reading -> status
        invalid -> stringResource(R.string.pending_fields)
        !limitsOk -> stringResource(R.string.incorrect_limits)
        current == null -> stringResource(R.string.preview)
        pending -> stringResource(R.string.config_pending)
        status.startsWith("Write unconfirmed") -> stringResource(R.string.config_unconfirmed)
        status.endsWith("ACK OK") -> stringResource(R.string.config_written)
        section == ConfigSection.OPENMI -> stringResource(R.string.openmi_note)
        else -> null
    }
    if (noticeText != null) {
        Text(noticeText, style = MaterialTheme.typography.bodySmall,
            color = if (invalid || !limitsOk) cs.error else cs.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
    }
    if (pages.size > 1) {
        MenuButton(
            stringResource(page.name), pages.map { stringResource(it.name) },
            modifier = Modifier.fillMaxWidth(), heading = true,
            onSelect = { focus.clearFocus(); pageIndex = it }
        )
    }
    val modes: @Composable () -> Unit = {
        ModeTable(
            modes = page.modes, draft = draft, inputs = inputs,
            onChange = { field, n -> draft = field.edit(draft, n) },
            onHelp = { focus.clearFocus(); help = it }
        )
    }
    val controls: @Composable () -> Unit = {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stacked = maxWidth < 352.dp || LocalDensity.current.fontScale > 1.15f
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainerLow)) {
                page.fields.forEachIndexed { index, field ->
                    key(field) {
                        if (index > 0) HorizontalDivider(Modifier.padding(start = 40.dp))
                        val title = field.title(index)
                        val control = field.control
                        val value = field.read(draft)
                        val input = inputs[field]
                        val error = control is NumberControl && input != null && control.parse(input) == null
                        val onHelp = {
                            focus.clearFocus()
                            help = field
                            if (current != null && defaults == null) onRequestDefaults()
                        }
                        val showBelow = stacked && control !is Toggle
                        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(start = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(field.icon, null, Modifier.size(20.dp), tint = if (error) cs.error else cs.primary)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f).clickable(onClick = onHelp)
                                .heightIn(min = 48.dp).padding(vertical = 4.dp),
                                verticalArrangement = Arrangement.Center) {
                                Text(title, style = MaterialTheme.typography.labelLarge)
                                if (control is NumberControl && control.unit.isNotBlank()) {
                                    Text(control.unit, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                }
                            }
                            if (!showBelow) {
                                FieldControl(title, control, value, input, error, Modifier,
                                    onText = { inputs[field] = it },
                                    onChange = { draft = field.edit(draft, it) })
                            }
                            IconButton(onClick = onHelp) {
                                Icon(Icons.AutoMirrored.Rounded.HelpOutline, stringResource(R.string.help, title),
                                    modifier = Modifier.size(20.dp), tint = cs.onSurfaceVariant)
                            }
                        }
                        if (showBelow) {
                            FieldControl(title, control, value, input, error,
                                Modifier.fillMaxWidth().padding(start = 32.dp, end = 12.dp, bottom = 4.dp),
                                onText = { inputs[field] = it }, onChange = { draft = field.edit(draft, it) })
                        }
                        if (control is NumberControl && error) {
                            Text(stringResource(R.string.invalid_value, control.format(control.range.start),
                                control.format(control.range.endInclusive), control.unit),
                                style = MaterialTheme.typography.labelSmall, color = cs.error,
                                modifier = Modifier.padding(start = 38.dp, bottom = 6.dp))
                        }
                    }
                }
            }
        }
    }
    if (page.modes.isEmpty()) {
        controls()
    } else {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 720.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) { modes() }
                    Box(Modifier.weight(1f)) { controls() }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    modes()
                    controls()
                }
            }
        }
    }
    help?.let { field ->
        val index = page.fields.indexOf(field)
        val mode = page.modes.find { it.speed == field || it.current == field }
        val restore: (T) -> Unit = { source ->
            inputs.remove(field)
            draft = field.edit(draft, field.read(source))
            help = null
        }
        ParameterHelp(
            field, index, section, baseline, if (current == null) preview else defaults,
            preview = current == null, onRestore = restore, onDismiss = { help = null },
            mode = mode, onField = { help = it }
        )
    }
    if (confirm && writable) {
        ConfirmWrite(stringResource(section.label), onDismiss = { confirm = false }) {
            confirm = false
            onWrite(draft)
        }
    }
}

@Composable
private fun <T> ModeTable(
    modes: List<ModeLimits<T>>, draft: T, inputs: MutableMap<Parameter<T>, String>,
    onChange: (Parameter<T>, Float) -> Unit, onHelp: (Parameter<T>) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainerLow)
    ) {
        val scale = LocalDensity.current.fontScale
        val nameWidth = if (scale > 1.15f) 88.dp else 72.dp
        val steppers = maxWidth >= 386.dp && scale <= 1.1f
        Column {
            Row(Modifier.fillMaxWidth().background(cs.surfaceContainerHigh).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.mode), Modifier.width(nameWidth).padding(start = 10.dp),
                    style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                listOf("km/h", "A").forEach { unit ->
                    Text(unit, Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge, color = cs.primary)
                }
                Spacer(Modifier.width(48.dp))
            }
            modes.forEachIndexed { index, mode ->
                if (index != 0) HorizontalDivider()
                val label = stringResource(mode.label)
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.width(nameWidth).padding(start = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (scale <= 1.15f) Icon(mode.speed.icon, null, Modifier.size(17.dp), tint = cs.primary)
                        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                    listOf(mode.speed, mode.current).forEach { field ->
                        if (field == mode.current) VerticalDivider(Modifier.height(30.dp))
                        val control = field.control as NumberControl
                        val text = inputs[field]
                        val invalid = text != null && control.parse(text) == null
                        FieldControl(
                            field.title(index), control, field.read(draft), text, invalid,
                            Modifier.weight(1f).padding(horizontal = if (steppers) 0.dp else 6.dp),
                            onText = { inputs[field] = it }, onChange = { onChange(field, it) },
                            steppers = steppers
                        )
                    }
                    IconButton(onClick = { onHelp(mode.speed) }) {
                        Icon(Icons.AutoMirrored.Rounded.HelpOutline, stringResource(R.string.help, label),
                            Modifier.size(20.dp), tint = cs.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ConfirmWrite(label: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.confirm_write, label)) },
        text = { Text(stringResource(R.string.confirm_details)) },
        confirmButton = { Button(onClick = onConfirm) { Text(stringResource(R.string.write_cfg)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun FieldControl(
    title: String, control: Control, value: Float, input: String?, error: Boolean,
    modifier: Modifier, onText: (String) -> Unit, onChange: (Float) -> Unit,
    steppers: Boolean = true
) {
    val cs = MaterialTheme.colorScheme
    when (control) {
        Toggle -> Switch(checked = value != 0f, onCheckedChange = { onChange(if (it) 1f else 0f) },
            modifier = modifier.semantics { contentDescription = title })
        is Choice -> MenuButton(control.formatValue(value), stringArrayResource(control.items).toList(),
            modifier = modifier.width(166.dp), onSelect = { onChange(it.toFloat()) })
        is NumberControl -> {
            val focus = LocalFocusManager.current
            val text = input ?: control.format(value)
            fun step(delta: Float) {
                focus.clearFocus()
                val next = control.format((value + delta).coerceIn(control.range))
                onText(next)
                control.parse(next)?.let(onChange)
            }
            Row(modifier.width(174.dp), verticalAlignment = Alignment.CenterVertically) {
                if (steppers) IconButton(onClick = { step(-control.step) }) {
                    Icon(Icons.Rounded.Remove, stringResource(R.string.decrease, title), Modifier.size(18.dp))
                }
                BasicTextField(
                    value = text,
                    onValueChange = {
                        onText(it)
                        control.parse(it)?.let(onChange)
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        .semantics { contentDescription = title },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (control.range.start < 0f) KeyboardType.Text else KeyboardType.Decimal,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    cursorBrush = SolidColor(cs.primary),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = if (error) cs.onErrorContainer else cs.onSurface,
                        fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum",
                        textAlign = TextAlign.Center
                    ),
                    decorationBox = { inner ->
                        Box(Modifier.padding(vertical = 5.dp).background(
                            if (error) cs.errorContainer else cs.surfaceContainerHighest, RoundedCornerShape(10.dp)
                        ), contentAlignment = Alignment.Center) { inner() }
                    }
                )
                if (steppers) IconButton(onClick = { step(control.step) }) {
                    Icon(Icons.Rounded.Add, stringResource(R.string.increase, title), Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun MenuButton(
    selected: String, options: List<String>, modifier: Modifier = Modifier,
    heading: Boolean = false, onSelect: (Int) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clip(RoundedCornerShape(if (heading) 16.dp else 10.dp))
                .background(if (heading) cs.secondaryContainer else cs.surfaceContainerHigh)
                .clickable { expanded = true }.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(selected, Modifier.weight(1f),
                color = if (heading) cs.onSecondaryContainer else cs.onSurface,
                style = if (heading) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium)
            Icon(Icons.Rounded.ArrowDropDown, null)
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            options.forEachIndexed { i, option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { expanded = false; onSelect(i) })
            }
        }
    }
}

@Composable
private fun Parameter<*>.title(index: Int): String =
    if (label == R.string.param_foc_hall_table) "${stringResource(label)} $index" else stringResource(label)

@Composable
private fun Control.formatValue(value: Float): String = when (this) {
    is NumberControl -> "${format(value)} $unit".trim()
    is Choice -> stringArrayResource(items).getOrNull(value.toInt())
        ?: stringResource(R.string.unknown_option, value.toInt())
    Toggle -> stringResource(if (value == 0f) R.string.disabled else R.string.enabled)
}

@Composable
private fun <T : Any> ParameterHelp(
    field: Parameter<T>, index: Int, section: ConfigSection, baseline: T, defaults: T?,
    preview: Boolean, onRestore: (T) -> Unit, onDismiss: () -> Unit,
    mode: ModeLimits<T>?, onField: (Parameter<T>) -> Unit
) {
    val uri = LocalUriHandler.current
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(field.title(index), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = field == mode.speed, onClick = { onField(mode.speed) },
                            label = { Text(stringResource(R.string.speed)) })
                        FilterChip(selected = field == mode.current, onClick = { onField(mode.current) },
                            label = { Text(stringResource(R.string.current)) })
                    }
                }
                Text(stringResource(field.help))
                val control = field.control
                if (control is NumberControl) {
                    Text(stringResource(R.string.number_hint, control.format(control.range.start),
                        control.format(control.range.endInclusive), control.unit), color = cs.onSurfaceVariant)
                }
                if (field.sourceLine != null) {
                    val xml = if (section == ConfigSection.MOTOR) "mcconf" else "appconf"
                    val path = "https://github.com/vedderb/vesc_tool/blob/release_7_00/res/config/7.00/"
                    TextButton(onClick = { uri.openUri("${path}parameters_$xml.xml#L${field.sourceLine}") }) {
                        Text(stringResource(R.string.vesc_source))
                    }
                } else {
                    Text(stringResource(R.string.firmware_source), color = cs.onSurfaceVariant)
                }
                if (preview) Text(stringResource(R.string.preview_values), style = MaterialTheme.typography.bodySmall)
                listOf(R.string.current to baseline, R.string.default_value to defaults).forEach { (label, source) ->
                    FilledTonalButton(
                        onClick = { source?.let(onRestore) }, enabled = source != null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(label))
                        Spacer(Modifier.width(10.dp))
                        Text(if (source != null) control.formatValue(field.read(source)) else "—",
                            textAlign = TextAlign.End)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )
}
