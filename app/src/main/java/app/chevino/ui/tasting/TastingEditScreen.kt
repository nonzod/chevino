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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.data.repo.DescriptorRepository
import app.chevino.core.model.DescriptorKind
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.ConfirmDialog
import app.chevino.ui.common.InfoCard
import app.chevino.ui.common.Ornament
import app.chevino.ui.common.PixelButton
import app.chevino.ui.common.PixelCard
import app.chevino.ui.common.PixelChip
import app.chevino.ui.common.PixelDropdownMenu
import app.chevino.ui.common.PixelIcon
import app.chevino.ui.common.PixelIconButton
import app.chevino.ui.common.PixelMenuItem
import app.chevino.ui.common.PixelSnackbarHost
import app.chevino.ui.common.PixelSwitch
import app.chevino.ui.common.PixelTextButton
import app.chevino.ui.common.PixelTextField
import app.chevino.ui.common.PixelTopBar
import app.chevino.ui.common.PxIcon
import app.chevino.ui.common.RatingBar
import app.chevino.ui.common.YearDialog
import app.chevino.ui.common.dither
import app.chevino.ui.common.isItalian
import app.chevino.ui.common.pixelFrame
import app.chevino.ui.common.yearLabel
import app.chevino.ui.theme.Px
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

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
        containerColor = Px.Cream,
        topBar = {
            PixelTopBar(
                title = stringResource(if (f.isNew) R.string.tasting_new_title else R.string.tasting_edit_title),
                onBack = onBack,
                backDescription = stringResource(R.string.back),
                actions = {
                    if (!f.readOnly && !f.isNew) {
                        PixelIconButton(PxIcon.Trash, stringResource(R.string.delete), { confirmDelete = true })
                    }
                    if (!f.readOnly) {
                        PixelButton(
                            text = stringResource(R.string.save),
                            onClick = { viewModel.save(onBack) },
                            enabled = f.loaded && !f.saving,
                            height = 44.dp,
                        )
                    }
                },
            )
        },
        snackbarHost = { PixelSnackbarHost(snackbar) },
    ) { padding ->
        if (!f.loaded) return@Scaffold
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (f.readOnly) {
                InfoCard(
                    PxIcon.Lock,
                    stringResource(R.string.tasting_read_only, f.authorName ?: stringResource(R.string.author_unknown)),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                VintageSelector(state, viewModel, Modifier.weight(1f))
                DateField(f.date, enabled = !f.readOnly, onChange = viewModel::setDate, modifier = Modifier.weight(1f))
            }
            if (!f.readOnly) BottleSection(state, viewModel)

            RatingPanel(f.rating, readOnly = f.readOnly, onChange = viewModel::setRating)

            Ornament()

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

            Ornament()

            PixelTextField(
                value = f.review,
                onValueChange = viewModel::setReview,
                label = stringResource(R.string.tasting_review),
                readOnly = f.readOnly,
                singleLine = false,
                minLines = 4,
                textStyle = Px.Review.copy(fontSize = 16.sp, lineHeight = 24.sp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            PixelTextField(
                value = f.place,
                onValueChange = viewModel::setPlace,
                label = stringResource(R.string.tasting_place),
                readOnly = f.readOnly,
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

/** Voto: riquadro bordeaux scuro con retino e, dentro, un riquadro crema con le stelle. */
@Composable
private fun RatingPanel(rating: app.chevino.core.model.Rating, readOnly: Boolean, onChange: (app.chevino.core.model.Rating) -> Unit) {
    Column(
        Modifier
            .padding(end = 4.dp, bottom = 4.dp)
            .fillMaxWidth()
            .pixelFrame(Px.BordeauxDark, shadow = 4.dp)
            .dither(Px.GoldLight.copy(alpha = 0.18f))
            .padding(horizontal = 12.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CapsText(
            stringResource(if (readOnly) R.string.tasting_rating else R.string.detail_rating_hint),
            color = Px.CreamDim,
            style = Px.Caps.copy(letterSpacing = 0.09.em),
        )
        Box(Modifier.pixelFrame(Px.Cream).padding(horizontal = 10.dp, vertical = 8.dp)) {
            RatingBar(rating, onChange = onChange, starSize = 36.dp)
        }
    }
}

/** Riquadro cliccabile con etichetta sopra: Annata e Data. */
@Composable
private fun FieldBox(
    label: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    isError: Boolean = false,
    errorText: String? = null,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CapsText(label, color = if (isError) Px.Error else Px.Ink)
        var m = Modifier.fillMaxWidth().pixelFrame(Px.Paper, border = if (isError) Px.Error else Px.Ink)
        if (onClick != null) m = m.clickable(onClick = onClick)
        Row(
            m.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
        if (errorText != null) Text(errorText, style = Px.Secondary.copy(color = Px.Error))
    }
}

@Composable
private fun VintageSelector(state: TastingEditUiState, viewModel: TastingEditViewModel, modifier: Modifier = Modifier) {
    val f = state.form
    var expanded by remember { mutableStateOf(false) }
    var showYearDialog by rememberSaveable { mutableStateOf(false) }
    val current = state.vintages.firstOrNull { it.id == f.vintageId }
    val error = f.showErrors && current == null

    Box(modifier) {
        FieldBox(
            label = stringResource(R.string.tasting_vintage),
            onClick = if (f.readOnly) null else ({ expanded = true }),
            isError = error,
            errorText = if (error) stringResource(R.string.tasting_choose_vintage) else null,
        ) {
            Text(
                current?.let { yearLabel(it.year) } ?: "",
                style = Px.ItemTitle,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            if (!f.readOnly) PixelIcon(PxIcon.ChevDown, null, size = 12.dp, tint = Px.Ink)
        }
        PixelDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            state.vintages.forEach { v ->
                PixelMenuItem(yearLabel(v.year), onClick = { viewModel.setVintage(v.id); expanded = false })
            }
            PixelMenuItem(
                stringResource(R.string.tasting_new_vintage),
                icon = PxIcon.Plus,
                onClick = { expanded = false; showYearDialog = true },
            )
        }
    }
    if (showYearDialog) {
        YearDialog(onConfirm = viewModel::addVintage, onDismiss = { showYearDialog = false })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BottleSection(state: TastingEditUiState, viewModel: TastingEditViewModel) {
    val f = state.form
    val options = state.cellarOptions
    val selectedId = options.firstOrNull { it.cellar.id == f.bottleCellarId }?.cellar?.id ?: options.firstOrNull()?.cellar?.id
    PixelCard(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PixelIcon(PxIcon.Bottle, null, tint = Px.Bordeaux)
            Text(stringResource(R.string.tasting_from_cellar), style = Px.Body, modifier = Modifier.weight(1f))
            PixelSwitch(
                checked = f.takeBottle && options.isNotEmpty(),
                enabled = options.isNotEmpty(),
                onCheckedChange = viewModel::setTakeBottle,
            )
        }
        if (options.isEmpty()) {
            Text(stringResource(R.string.tasting_from_cellar_none), style = Px.Secondary)
        } else if (f.takeBottle && options.size > 1) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { o ->
                    PixelChip(
                        text = "${o.cellar.name} (${o.available})",
                        selected = o.cellar.id == selectedId,
                        onClick = { viewModel.setBottleCellar(o.cellar.id) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(date: LocalDate, enabled: Boolean, onChange: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    val text = remember(date) { date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)) }
    FieldBox(
        label = stringResource(R.string.tasting_date),
        modifier = modifier,
        onClick = if (enabled) ({ open = true }) else null,
    ) {
        Text(text, style = Px.BodySmall.copy(fontSize = 15.sp, lineHeight = 18.sp), maxLines = 2, modifier = Modifier.weight(1f))
        PixelIcon(PxIcon.Calendar, null, size = 12.dp, tint = Px.Bordeaux)
    }
    if (open) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                PixelTextButton(stringResource(R.string.ok), onClick = {
                    pickerState.selectedDateMillis?.let {
                        onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    open = false
                })
            },
            dismissButton = { PixelTextButton(stringResource(R.string.cancel), onClick = { open = false }) },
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
    // Una sola categoria aperta alla volta: il suo riquadro compare sotto la griglia.
    var openKey by rememberSaveable(kind) { mutableStateOf<String?>(null) }
    var custom by rememberSaveable(kind) { mutableStateOf("") }
    val allItems = remember(groups) { groups.flatMap { it.items } }
    val chosen = allItems.filter { it.id in selected }
    val customLabel = stringResource(R.string.tasting_custom_category)
    fun labelOf(g: DescriptorGroup) = when {
        g.category.key == DescriptorRepository.CUSTOM -> customLabel
        italian -> g.category.labelIt
        else -> g.category.labelEn
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = Px.TitleBar)
        if (chosen.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                chosen.forEach { d ->
                    PixelChip(
                        text = if (italian) d.labelIt else d.labelEn,
                        selected = true,
                        enabled = !readOnly,
                        onClick = { onToggle(d.id) },
                    )
                }
            }
        }
        if (readOnly) return@Column

        // Griglia a due colonne di categorie.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            groups.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { g ->
                        val isOpen = g.category.key == openKey
                        val count = g.items.count { it.id in selected }
                        Row(
                            Modifier
                                .weight(1f)
                                .pixelFrame(if (isOpen) Px.Sand else Px.Paper)
                                .clickable { openKey = if (isOpen) null else g.category.key }
                                .heightIn(min = 44.dp)
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(labelOf(g), style = Px.BodySmall, modifier = Modifier.weight(1f), maxLines = 2)
                            if (count > 0) {
                                Box(
                                    Modifier.widthIn(min = 20.dp).heightIn(min = 20.dp).pixelFrame(Px.Bordeaux, border = androidx.compose.ui.graphics.Color.Transparent),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("$count", style = Px.Caps.copy(fontSize = 10.sp, color = Px.Paper, textAlign = TextAlign.Center))
                                }
                            }
                            PixelIcon(if (isOpen) PxIcon.ChevUp else PxIcon.ChevDown, null, size = 12.dp, tint = Px.Ink)
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        groups.firstOrNull { it.category.key == openKey }?.let { g ->
            Column(
                Modifier.fillMaxWidth().pixelFrame(Px.Sand).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CapsText(labelOf(g), color = Px.Ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    g.items.forEach { d ->
                        PixelChip(
                            text = if (italian) d.labelIt else d.labelEn,
                            selected = d.id in selected,
                            onClick = { onToggle(d.id) },
                        )
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PixelTextField(
                value = custom,
                onValueChange = { custom = it.take(40) },
                placeholder = stringResource(R.string.tasting_custom_tag),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onAddCustom(kind, custom); custom = "" }),
                modifier = Modifier.weight(1f),
            )
            PixelIconButton(
                PxIcon.Plus,
                stringResource(R.string.tasting_custom_tag),
                onClick = { onAddCustom(kind, custom); custom = "" },
                enabled = custom.isNotBlank(),
                iconSize = 12.dp,
            )
        }
    }
}
