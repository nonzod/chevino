package app.chevino.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Data nel formato medio della lingua corrente, calcolata una volta per data (non a ogni ricomposizione). */
@Composable
fun mediumDate(date: LocalDate): String {
    val locales = LocalConfiguration.current.locales
    return remember(date, locales) {
        date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locales[0]))
    }
}
