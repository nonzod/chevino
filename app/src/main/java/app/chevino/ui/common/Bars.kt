package app.chevino.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chevino.ui.theme.Tokens

// ---------------------------------------------------------------------------------------------
// Barre
// ---------------------------------------------------------------------------------------------

/**
 * Top bar delle schermate secondarie: freccia Indietro, titolo (e sottotitolo), azioni a destra,
 * filo sotto. [dark] = variante sopra la fotocamera.
 */
@Composable
fun AppTopBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    dark: Boolean = false,
    backDescription: String = "",
    actions: @Composable RowScope.() -> Unit = {},
) {
    val bg = if (dark) Tokens.Night else Tokens.Background
    val fg = if (dark) Tokens.OnDark else Tokens.Ink
    if (dark) LightStatusBarIcons()
    Column(modifier.fillMaxWidth().background(bg)) {
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (onBack != null) {
                if (dark) {
                    AppIconButton(Glyph.Back, backDescription, onBack, background = Tokens.NightRaised, tint = Tokens.OnDark, border = Tokens.AccentOnDark, shadow = 0.dp)
                } else {
                    AppIconButton(Glyph.Back, backDescription, onBack)
                }
            }
            Column(Modifier.weight(1f)) {
                ShrinkText(title, style = Tokens.TitleBar.copy(color = fg), maxLines = 2, minFontSize = 12.sp)
                if (subtitle != null) Text(subtitle, style = Tokens.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            CompositionLocalProvider(LocalContentColor provides fg) { actions() }
        }
        Box(Modifier.fillMaxWidth().height(Tokens.shapes.border).background(if (dark) Tokens.Accent else Tokens.Outline))
    }
}

/** Intestazione delle schede della Home: riquadro col colore del marchio e icona, "CHEVINO", titolo grande. */
@Composable
fun HomeHeader(icon: Glyph, title: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Column(modifier.fillMaxWidth().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.padding(end = 3.dp, bottom = 3.dp).size(44.dp).frame(Tokens.Primary, shadow = 3.dp),
                contentAlignment = Alignment.Center,
            ) { GlyphIcon(icon, null, tint = Tokens.OnDark) }
            Column(Modifier.weight(1f)) {
                CapsText("Chevino", color = Tokens.AccentText)
                Text(title, style = Tokens.TitleLarge)
            }
            trailing()
        }
        Ornament(Modifier.padding(horizontal = 16.dp))
    }
}

data class AppTab(val icon: Glyph, val label: String)

/** Barra delle schede in basso: marchio scuro, filo d'accento sopra, scheda attiva sul colore di fondo. */
@Composable
fun AppTabBar(tabs: List<AppTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(Tokens.PrimaryDark)) {
        Box(Modifier.fillMaxWidth().height(Tokens.shapes.border * 2).background(Tokens.Accent))
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            tabs.forEachIndexed { i, t ->
                val on = i == selected
                Column(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 2.dp, vertical = 4.dp)
                        .then(if (on) Modifier.frame(Tokens.Background, shadow = 0.dp) else Modifier)
                        .selectable(on, role = Role.Tab) { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    val c = if (on) Tokens.PrimaryDark else Tokens.OnDarkMuted
                    GlyphIcon(t.icon, null, tint = c)
                    // Su una riga sola: con caratteri grandi rimpicciolisce invece di spezzare la parola.
                    ShrinkText(Tokens.label(t.label), style = Tokens.Caps.copy(color = c), minFontSize = 7.sp)
                }
            }
        }
    }
}

/** Snackbar (fondo inchiostro, bordo e ombra d'accento). */
@Composable
fun AppSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(hostState, modifier) { data ->
        Row(
            Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .padding(end = 4.dp, bottom = 4.dp)
                .fillMaxWidth()
                .frame(Tokens.Ink, border = Tokens.Accent, shadow = 4.dp, shadowColor = Tokens.Accent)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlyphIcon(Glyph.Check, null, size = 12.dp, tint = Tokens.AccentOnDark)
            Text(data.visuals.message, style = Tokens.BodySmall.copy(color = Tokens.OnDark))
        }
    }
}
