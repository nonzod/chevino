package app.chevino.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chevino.R
import app.chevino.core.model.WineColor
import app.chevino.ui.common.AppCard
import app.chevino.ui.common.AppRadio
import app.chevino.ui.common.AppTopBar
import app.chevino.ui.common.CapsText
import app.chevino.ui.theme.AppStyle
import app.chevino.ui.theme.ThemeId
import app.chevino.ui.theme.ThemeState
import app.chevino.ui.theme.Tokens

/** Impostazioni › Aspetto: scelta del tema grafico. Si applica subito e resta salvata. */
@Composable
fun ThemeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val current = ThemeState.id
    Scaffold(
        containerColor = Tokens.Background,
        topBar = { AppTopBar(stringResource(R.string.theme_title), onBack, backDescription = stringResource(R.string.back)) },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CapsText(stringResource(R.string.theme_choose))
            ThemeId.entries.forEach { theme ->
                val selected = theme == current
                AppCard(
                    Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) { ThemeState.select(context, theme) },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                ) {
                    ThemePreview(theme.style)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppRadio(selected = selected, onClick = null)
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(theme.label), style = Tokens.ItemTitle)
                            Text(stringResource(theme.description), style = Tokens.Secondary)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Anteprima di un tema con i SUOI valori (non quelli correnti): fondo, titolo nel suo carattere,
 * pulsante, stelle d'accento e i colori dei tipi di vino.
 */
@Composable
private fun ThemePreview(style: AppStyle) {
    val c = style.colors
    val t = style.type
    val r = RoundedCornerShape(style.shapes.smallCorner)
    Column(
        Modifier.fillMaxWidth().clip(r).background(c.background).border(style.shapes.border, c.outline, r).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (style.shapes.uppercaseLabels) "CHEVINO" else "Chevino",
                    style = t.caps.copy(color = c.accentText, fontSize = 10.sp),
                )
                Text("Barolo 2016", style = t.titleBar.copy(fontSize = 20.sp, lineHeight = 24.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                Modifier.height(32.dp).clip(RoundedCornerShape(style.shapes.smallCorner)).background(c.primary).padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (style.shapes.uppercaseLabels) "OK" else "Ok", style = t.button.copy(fontSize = 11.sp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WineColor.entries.forEach { color ->
                val tc = c.wineColor(color)
                Box(Modifier.weight(1f).height(22.dp).clip(RoundedCornerShape(style.shapes.smallCorner / 2)).background(tc.brush))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(5) { i ->
                Box(Modifier.size(width = 14.dp, height = 3.dp).background(if (i < 4) c.accent else c.track))
            }
            Box(Modifier.width(8.dp))
            Box(Modifier.weight(1f).height(3.dp).background(c.divider))
        }
    }
}
