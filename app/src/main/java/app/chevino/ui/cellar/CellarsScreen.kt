package app.chevino.ui.cellar

import app.chevino.ui.common.AppRule
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.model.Cellar
import app.chevino.core.model.Rack
import app.chevino.core.model.User
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.ConfirmDialog
import app.chevino.ui.common.AppButton
import app.chevino.ui.common.AppCard
import app.chevino.ui.common.AppCheckbox
import app.chevino.ui.common.AppDialog
import app.chevino.ui.common.GlyphIcon
import app.chevino.ui.common.AppIconButton
import app.chevino.ui.common.AppRadio
import app.chevino.ui.common.AppSwitch
import app.chevino.ui.common.AppTextButton
import app.chevino.ui.common.AppTextField
import app.chevino.ui.common.AppTopBar
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.frame
import app.chevino.ui.theme.Tokens

@Composable
fun CellarsScreen(onBack: () -> Unit, viewModel: CellarsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = Tokens.Background,
        topBar = { AppTopBar(stringResource(R.string.cellars_title), onBack, backDescription = stringResource(R.string.back)) },
        floatingActionButton = {
            AppButton(
                text = stringResource(R.string.cellar_new),
                onClick = { creating = true },
                icon = Glyph.Plus,
                height = 56.dp,
                shadow = 4.dp,
                modifier = Modifier.padding(end = 4.dp, bottom = 4.dp),
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 12.dp, top = padding.calculateTopPadding() + 20.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            items(state.cellars, key = { it.cellar.id.value }) { item ->
                CellarCard(item, state.friends, canDelete = state.cellars.size > 1, viewModel)
            }
            item {
                Row(Modifier.padding(end = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlyphIcon(Glyph.Sparkle, null, Modifier.padding(top = 4.dp), size = 12.dp, tint = Tokens.AccentText)
                    Text(stringResource(R.string.cellar_shared_help), style = Tokens.BodySmall.copy(color = Tokens.Muted))
                }
            }
        }
    }

    if (creating) {
        NewCellarDialog(onConfirm = viewModel::create, onDismiss = { creating = false })
    }
}

@Composable
private fun CellarCard(item: CellarItem, friends: List<User>, canDelete: Boolean, actions: CellarsActions) {
    val c = item.cellar
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val others = item.members.filter { !it.isSelf }
    val memberIds = others.map { it.userId }.toSet()
    // Un membro può non essere (ancora) tra gli amici: va mostrato lo stesso, per poterlo togliere.
    val unknown = stringResource(R.string.author_unknown)
    val people = friends.map { it.id to it.displayName } +
        others.filter { m -> friends.none { it.id == m.userId } }.map { it.userId to (it.displayName ?: unknown) }

    AppCard(contentPadding = PaddingValues(2.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(
            Modifier.fillMaxWidth().background(if (c.shared) Tokens.PrimaryDark else Tokens.Surface).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(44.dp).frame(if (c.shared) Tokens.Primary else Tokens.Background, border = if (c.shared) Tokens.AccentOnDark else Tokens.Outline),
                contentAlignment = Alignment.Center,
            ) {
                GlyphIcon(if (c.shared) Glyph.People else Glyph.Lock, null, tint = if (c.shared) Tokens.AccentOnDark else Tokens.Primary)
            }
            Column(Modifier.weight(1f)) {
                Text(c.name, style = Tokens.ItemTitle.copy(fontSize = 19.sp, color = if (c.shared) Tokens.OnDark else Tokens.Ink))
                if (c.shared) {
                    CapsText(stringResource(R.string.cellar_shared), color = Tokens.AccentOnDark)
                } else {
                    Text(stringResource(R.string.cellar_personal), style = Tokens.Secondary)
                }
            }
            AppIconButton(Glyph.Edit, stringResource(R.string.cellar_rename), { renaming = true }, background = Tokens.Background, shadow = 0.dp)
            // L'ultima cantina non si elimina: servirebbe subito un'altra.
            if (canDelete) {
                AppIconButton(Glyph.Trash, stringResource(R.string.delete), { deleting = true }, background = Tokens.Background, shadow = 0.dp)
            }
        }
        AppRule()
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.cellar_share_switch), style = Tokens.Body)
                if (others.isNotEmpty()) Text(stringResource(R.string.cellar_share_locked), style = Tokens.Secondary)
            }
            AppSwitch(
                c.shared,
                { actions.setShared(c.id, it) },
                enabled = others.isEmpty() || !c.shared,
            )
        }
        AppRule()
        RacksSection(item, actions)
        if (c.shared) {
            AppRule()
            Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                CapsText(stringResource(R.string.cellar_members), color = Tokens.Ink, modifier = Modifier.padding(bottom = 4.dp))
                Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) { GlyphIcon(Glyph.Check, null, size = 12.dp, tint = Tokens.Primary) }
                    Text(stringResource(R.string.cellar_you), style = Tokens.Body)
                }
                if (people.isEmpty()) {
                    Text(stringResource(R.string.cellar_no_friends), style = Tokens.Secondary)
                }
                people.forEach { (id, name) ->
                    val checked = id in memberIds
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AppCheckbox(checked, { actions.setMember(c.id, id, it) })
                        Text(name, style = Tokens.Body)
                    }
                }
            }
        }
    }

    if (renaming) {
        NameDialog(
            title = stringResource(R.string.cellar_rename),
            initial = c.name,
            onConfirm = { actions.rename(c.id, it) },
            onDismiss = { renaming = false },
        )
    }
    if (deleting) {
        ConfirmDialog(
            title = stringResource(R.string.cellar_delete_title, c.name),
            text = stringResource(R.string.cellar_delete_body),
            onConfirm = { actions.delete(c.id) },
            onDismiss = { deleting = false },
        )
    }
}

/** Portabottiglie della cantina: uno per riga (nome, dimensioni, occupazione), più "Aggiungi". */
@Composable
private fun RacksSection(item: CellarItem, actions: CellarsActions) {
    val layout = item.layout
    var editing by remember { mutableStateOf<Rack?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Rack?>(null) }

    Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlyphIcon(Glyph.Rack, null, size = 12.dp, tint = Tokens.Primary)
            CapsText(stringResource(R.string.racks_title), color = Tokens.Ink)
        }
        if (layout.racks.isEmpty()) {
            Text(stringResource(R.string.racks_none), style = Tokens.Secondary)
        }
        layout.racks.forEach { r ->
            val used = r.rows * r.cols - layout.freeSlots(r.id)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(r.name, style = Tokens.Body)
                    Text(
                        stringResource(R.string.rack_size, r.rows, r.cols) + " · " + stringResource(R.string.rack_fill, used, r.rows * r.cols),
                        style = Tokens.Secondary,
                    )
                }
                AppIconButton(Glyph.Edit, stringResource(R.string.rack_edit), { editing = r }, background = Tokens.Background, shadow = 0.dp, iconSize = 12.dp)
                AppIconButton(Glyph.Trash, stringResource(R.string.delete), { deleting = r }, background = Tokens.Background, shadow = 0.dp, iconSize = 12.dp)
            }
        }
        AppTextButton(stringResource(R.string.rack_add), onClick = { adding = true }, icon = Glyph.Plus)
    }

    if (adding) {
        RackDialog(
            cellarId = item.cellar.id,
            rack = null,
            layout = layout,
            defaultName = stringResource(R.string.rack_default_name, layout.racks.size + 1),
            onConfirm = { name, rows, cols -> actions.createRack(item.cellar.id, name, rows, cols) },
            onDismiss = { adding = false },
        )
    }
    editing?.let { r ->
        RackDialog(
            cellarId = item.cellar.id,
            rack = r,
            layout = layout,
            defaultName = r.name,
            onConfirm = { name, rows, cols -> actions.updateRack(r.id, name, rows, cols) },
            onDismiss = { editing = null },
        )
    }
    deleting?.let { r ->
        ConfirmDialog(
            title = stringResource(R.string.rack_delete_title, r.name),
            text = stringResource(R.string.rack_delete_body),
            onConfirm = { actions.deleteRack(r.id) },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AppDialog(
        title = title,
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.save),
        onConfirm = { onConfirm(name); onDismiss() },
        confirmEnabled = name.isNotBlank(),
        dismissLabel = stringResource(R.string.cancel),
    ) {
        AppTextField(
            value = name,
            onValueChange = { name = it.take(Cellar.MAX_NAME) },
            label = stringResource(R.string.cellar_name),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Nome e tipo della cantina nuova: personale o condivisa si decide subito (e si può cambiare dopo). */
@Composable
private fun NewCellarDialog(onConfirm: (name: String, shared: Boolean) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var shared by rememberSaveable { mutableStateOf(false) }
    AppDialog(
        title = stringResource(R.string.cellar_new),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.save),
        onConfirm = { onConfirm(name, shared); onDismiss() },
        confirmEnabled = name.isNotBlank(),
        dismissLabel = stringResource(R.string.cancel),
    ) {
        AppTextField(
            value = name,
            onValueChange = { name = it.take(Cellar.MAX_NAME) },
            label = stringResource(R.string.cellar_name),
            modifier = Modifier.fillMaxWidth(),
        )
        Column(Modifier.selectableGroup()) {
            KindOption(R.string.cellar_kind_personal, R.string.cellar_kind_personal_desc, !shared) { shared = false }
            KindOption(R.string.cellar_shared, R.string.cellar_kind_shared_desc, shared) { shared = true }
        }
    }
}

@Composable
private fun KindOption(@StringRes label: Int, @StringRes description: Int, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AppRadio(selected, onClick = null)
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(stringResource(label), style = Tokens.Body)
            Text(stringResource(description), style = Tokens.Secondary)
        }
    }
}
