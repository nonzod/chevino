package app.chevino.ui.tasting

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Liquor
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.data.repo.DescriptorRepository
import app.chevino.core.model.DescriptorKind
import app.chevino.ui.common.ConfirmDialog
import app.chevino.ui.common.RatingBar
import app.chevino.ui.common.YearDialog
import app.chevino.ui.common.isItalian
import app.chevino.ui.common.yearLabel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TastingEditScreen(
    onBack: () -> Unit,
    viewModel: TastingEditViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val f = state.form
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val noBottles = stringResource(R.string.tasting_no_bottles)
    LaunchedEffect(Unit) {
        viewModel.events.collect { e -> if (e == TastingEvent.NoBottles) snackbar.showSnackbar(noBottles) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (f.isNew) R.string.tasting_new_title else R.string.tasting_edit_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
                actions = {
                    if (!f.readOnly && !f.isNew) {
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
                    }
                    if (!f.readOnly) {
                        TextButton(enabled = f.loaded && !f.saving, onClick = { viewModel.save(onBack) }) {
                            Text(stringResource(R.string.save))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (!f.loaded) return@Scaffold
        Column(
            Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (f.readOnly) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.tasting_read_only, f.authorName ?: stringResource(R.string.author_unknown)))
                    }
                }
            }

            VintageSelector(state, viewModel)
            DateField(f.date, enabled = !f.readOnly, onChange = viewModel::setDate)
            if (!f.readOnly) BottleSection(state, viewModel)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.tasting_rating), style = MaterialTheme.typography.titleSmall)
                RatingBar(f.rating, onChange = viewModel::setRating)
            }

            DescriptorSection(
                title = stringResource(R.string.tasting_smells),
                kind = DescriptorKind.ODORE,
                groups = state.smells,
                selected = f.selected,
                readOnly = f.readOnly,
                onToggle = viewModel::toggle,
                onAddCustom = viewModel::addCustom,
            )
            DescriptorSection(
                title = stringResource(R.string.tasting_tastes),
                kind = DescriptorKind.SAPORE,
                groups = state.tastes,
                selected = f.selected,
                readOnly = f.readOnly,
                onToggle = viewModel::toggle,
                onAddCustom = viewModel::addCustom,
            )

            OutlinedTextField(
                value = f.review,
                onValueChange = viewModel::setReview,
                label = { Text(stringResource(R.string.tasting_review)) },
                readOnly = f.readOnly,
                minLines = 4,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = f.place,
                onValueChange = viewModel::setPlace,
                label = { Text(stringResource(R.string.tasting_place)) },
                readOnly = f.readOnly,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.tasting_delete_title),
            onConfirm = { viewModel.delete(onBack) },
            onDismiss = { confirmDelete = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VintageSelector(state: TastingEditUiState, viewModel: TastingEditViewModel) {
    val f = state.form
    var expanded by remember { mutableStateOf(false) }
    var showYearDialog by rememberSaveable { mutableStateOf(false) }
    val current = state.vintages.firstOrNull { it.id == f.vintageId }
    val error = f.showErrors && current == null

    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (!f.readOnly) expanded = it }) {
        OutlinedTextField(
            value = current?.let { yearLabel(it.year) } ?: "",
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.tasting_vintage)) },
            trailingIcon = { if (!f.readOnly) ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            isError = error,
            supportingText = if (error) {
                { Text(stringResource(R.string.tasting_choose_vintage)) }
            } else null,
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            state.vintages.forEach { v ->
                DropdownMenuItem(
                    text = { Text(yearLabel(v.year)) },
                    onClick = { viewModel.setVintage(v.id); expanded = false },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.tasting_new_vintage)) },
                leadingIcon = { Icon(Icons.Outlined.Add, null) },
                onClick = { expanded = false; showYearDialog = true },
            )
        }
    }
    if (showYearDialog) {
        YearDialog(onConfirm = viewModel::addVintage, onDismiss = { showYearDialog = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BottleSection(state: TastingEditUiState, viewModel: TastingEditViewModel) {
    val f = state.form
    val options = state.cellarOptions
    val selectedId = options.firstOrNull { it.cellar.id == f.bottleCellarId }?.cellar?.id ?: options.firstOrNull()?.cellar?.id
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Liquor, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.tasting_from_cellar), modifier = Modifier.weight(1f))
            Switch(
                checked = f.takeBottle && options.isNotEmpty(),
                enabled = options.isNotEmpty(),
                onCheckedChange = viewModel::setTakeBottle,
            )
        }
        if (options.isEmpty()) {
            Text(
                stringResource(R.string.tasting_from_cellar_none),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (f.takeBottle && options.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { o ->
                    FilterChip(
                        selected = o.cellar.id == selectedId,
                        onClick = { viewModel.setBottleCellar(o.cellar.id) },
                        label = { Text("${o.cellar.name} (${o.available})") },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(date: LocalDate, enabled: Boolean, onChange: (LocalDate) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val text = remember(date) { date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)) }
    Box {
        OutlinedTextField(
            value = text,
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.tasting_date)) },
            trailingIcon = { Icon(Icons.Outlined.CalendarMonth, null) },
            modifier = Modifier.fillMaxWidth(),
        )
        // Strato trasparente sopra il campo: il TextField in sola lettura non riceve i click.
        if (enabled) Box(Modifier.matchParentSize().clickable { open = true })
    }
    if (open) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let {
                        onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    open = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(pickerState) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DescriptorSection(
    title: String,
    kind: DescriptorKind,
    groups: List<DescriptorGroup>,
    selected: Set<String>,
    readOnly: Boolean,
    onToggle: (String) -> Unit,
    onAddCustom: (DescriptorKind, String) -> Unit,
) {
    val italian = isItalian()
    var expanded by rememberSaveable(kind) { mutableStateOf(setOf<String>()) }
    var custom by rememberSaveable(kind) { mutableStateOf("") }
    val allItems = remember(groups) { groups.flatMap { it.items } }
    val chosen = allItems.filter { it.id in selected }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (chosen.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                chosen.forEach { d ->
                    FilterChip(
                        selected = true,
                        enabled = !readOnly,
                        onClick = { onToggle(d.id) },
                        label = { Text(if (italian) d.labelIt else d.labelEn) },
                    )
                }
            }
        }
        if (readOnly) return@Column

        groups.forEach { g ->
            val key = g.category.key
            val isOpen = key in expanded
            val count = g.items.count { it.id in selected }
            val label = when {
                key == DescriptorRepository.CUSTOM -> stringResource(R.string.tasting_custom_category)
                italian -> g.category.labelIt
                else -> g.category.labelEn
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { expanded = if (isOpen) expanded - key else expanded + key }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                if (count > 0) Badge { Text("$count") }
                Spacer(Modifier.width(8.dp))
                Icon(if (isOpen) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
            }
            if (isOpen) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    g.items.forEach { d ->
                        FilterChip(
                            selected = d.id in selected,
                            onClick = { onToggle(d.id) },
                            label = { Text(if (italian) d.labelIt else d.labelEn) },
                        )
                    }
                }
            }
            HorizontalDivider()
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = custom,
                onValueChange = { custom = it.take(40) },
                label = { Text(stringResource(R.string.tasting_custom_tag)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onAddCustom(kind, custom); custom = "" }),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedButton(enabled = custom.isNotBlank(), onClick = { onAddCustom(kind, custom); custom = "" }) {
                Icon(Icons.Outlined.Add, stringResource(R.string.tasting_custom_tag))
            }
        }
    }
}
