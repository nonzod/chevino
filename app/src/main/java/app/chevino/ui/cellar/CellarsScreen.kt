package app.chevino.ui.cellar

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.data.db.UserEntity
import app.chevino.core.data.repo.CellarRepository
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.ConfirmDialog
import app.chevino.ui.common.PixelButton
import app.chevino.ui.common.PixelCard
import app.chevino.ui.common.PixelCheckbox
import app.chevino.ui.common.PixelDialog
import app.chevino.ui.common.PixelIcon
import app.chevino.ui.common.PixelIconButton
import app.chevino.ui.common.PixelTextField
import app.chevino.ui.common.PixelTopBar
import app.chevino.ui.common.PxIcon
import app.chevino.ui.common.pixelFrame
import app.chevino.ui.theme.Px

@Composable
fun CellarsScreen(onBack: () -> Unit, viewModel: CellarsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = Px.Cream,
        topBar = { PixelTopBar(stringResource(R.string.cellars_title), onBack, backDescription = stringResource(R.string.back)) },
        floatingActionButton = {
            PixelButton(
                text = stringResource(R.string.cellar_new_shared),
                onClick = { creating = true },
                icon = PxIcon.Plus,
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
            items(state.cellars, key = { it.cellar.id }) { item ->
                CellarCard(item, state.friends, viewModel)
            }
            item {
                Row(Modifier.padding(end = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PixelIcon(PxIcon.Sparkle, null, Modifier.padding(top = 4.dp), size = 12.dp, tint = Px.GoldText)
                    Text(stringResource(R.string.cellar_shared_help), style = Px.BodySmall.copy(color = Px.Muted))
                }
            }
        }
    }

    if (creating) {
        NameDialog(
            title = stringResource(R.string.cellar_new_shared),
            initial = "",
            onConfirm = viewModel::createShared,
            onDismiss = { creating = false },
        )
    }
}

@Composable
private fun CellarCard(item: CellarItem, friends: List<UserEntity>, viewModel: CellarsViewModel) {
    val c = item.cellar
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val memberIds = item.members.map { it.userId }.toSet()

    PixelCard(contentPadding = PaddingValues(2.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(
            Modifier.fillMaxWidth().background(if (c.shared) Px.BordeauxDark else Px.Paper).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(44.dp).pixelFrame(if (c.shared) Px.Bordeaux else Px.Cream, border = if (c.shared) Px.GoldLight else Px.Ink),
                contentAlignment = Alignment.Center,
            ) {
                PixelIcon(if (c.shared) PxIcon.People else PxIcon.Lock, null, tint = if (c.shared) Px.GoldLight else Px.Bordeaux)
            }
            Column(Modifier.weight(1f)) {
                Text(c.name, style = Px.ItemTitle.copy(fontSize = 19.sp, color = if (c.shared) Px.Cream else Px.Ink))
                if (c.shared) {
                    CapsText(stringResource(R.string.cellar_shared), color = Px.GoldLight)
                } else {
                    Text(stringResource(R.string.cellar_personal), style = Px.Secondary)
                }
            }
            PixelIconButton(PxIcon.Edit, stringResource(R.string.cellar_rename), { renaming = true }, background = Px.Cream, shadow = 0.dp)
            if (c.shared) {
                PixelIconButton(PxIcon.Trash, stringResource(R.string.delete), { deleting = true }, background = Px.Cream, shadow = 0.dp)
            }
        }
        if (c.shared) {
            Box(Modifier.fillMaxWidth().height(2.dp).background(Px.Ink))
            Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                CapsText(stringResource(R.string.cellar_members), color = Px.Ink, modifier = Modifier.padding(bottom = 4.dp))
                Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) { PixelIcon(PxIcon.Check, null, size = 12.dp, tint = Px.Bordeaux) }
                    Text(stringResource(R.string.cellar_you), style = Px.Body)
                }
                if (friends.isEmpty()) {
                    Text(stringResource(R.string.cellar_no_friends), style = Px.Secondary)
                }
                friends.forEach { f ->
                    val checked = f.id in memberIds
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PixelCheckbox(checked, { viewModel.setMember(c.id, f.id, it) })
                        Text(f.displayName, style = Px.Body)
                    }
                }
            }
        }
    }

    if (renaming) {
        NameDialog(
            title = stringResource(R.string.cellar_rename),
            initial = c.name,
            onConfirm = { viewModel.rename(c.id, it) },
            onDismiss = { renaming = false },
        )
    }
    if (deleting) {
        ConfirmDialog(
            title = stringResource(R.string.cellar_delete_title, c.name),
            text = stringResource(R.string.cellar_delete_body),
            onConfirm = { viewModel.delete(c.id) },
            onDismiss = { deleting = false },
        )
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    PixelDialog(
        title = title,
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.save),
        onConfirm = { onConfirm(name); onDismiss() },
        confirmEnabled = name.isNotBlank(),
        dismissLabel = stringResource(R.string.cancel),
    ) {
        PixelTextField(
            value = name,
            onValueChange = { name = it.take(CellarRepository.MAX_NAME) },
            label = stringResource(R.string.cellar_name),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
