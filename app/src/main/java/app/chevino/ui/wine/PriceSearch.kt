package app.chevino.ui.wine

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import app.chevino.core.model.Wine
import java.net.URLEncoder

/**
 * Siti dove cercare il prezzo di un vino. Chevino non scarica nulla: apre il browser sulla
 * pagina di ricerca del sito, con produttore, nome e annata già scritti.
 */
enum class PriceSite(val label: String) {
    WineSearcher("Wine-Searcher"),
    Vivino("Vivino"),
    GoogleShopping("Google Shopping"),
    Tannico("Tannico"),
    Trovaprezzi("Trovaprezzi"),
}

/** Le parole da cercare: produttore e nome (senza ripeterli se uno contiene l'altro). */
internal fun priceTerms(wine: Wine): String {
    val producer = wine.producer.trim()
    val name = wine.name.trim()
    val parts = when {
        producer.isEmpty() -> listOf(name)
        name.isEmpty() -> listOf(producer)
        name.contains(producer, ignoreCase = true) -> listOf(name)
        producer.contains(name, ignoreCase = true) -> listOf(producer)
        else -> listOf(producer, name)
    }
    return parts.joinToString(" ").replace(Regex("\\s+"), " ").trim()
}

/** Testo completo della ricerca: produttore, nome e annata (se c'è). */
internal fun priceQuery(wine: Wine, year: Int?): String =
    listOfNotNull(priceTerms(wine).ifEmpty { null }, year?.toString()).joinToString(" ")

private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

/** URL della pagina di ricerca del sito. */
internal fun PriceSite.url(wine: Wine, year: Int?): String {
    val q = enc(priceQuery(wine, year))
    return when (this) {
        // Wine-Searcher vuole le parole nel percorso e l'annata come ultimo segmento.
        PriceSite.WineSearcher -> buildString {
            append("https://www.wine-searcher.com/find/")
            append(priceTerms(wine).split(' ').filter { it.isNotEmpty() }.joinToString("+") { enc(it) })
            if (year != null) append('/').append(year)
        }
        PriceSite.Vivino -> "https://www.vivino.com/search/wines?q=$q"
        PriceSite.GoogleShopping -> "https://www.google.com/search?tbm=shop&q=$q"
        PriceSite.Tannico -> "https://www.tannico.it/search?q=$q"
        PriceSite.Trovaprezzi -> "https://www.trovaprezzi.it/categoria.aspx?libera=$q&id=-1"
    }
}

/**
 * Apre [url] nel browser predefinito. Non lo lasciamo alle app dei siti (es. Vivino), che
 * intercettano i loro link ma ignorano la ricerca. Se non si trova un browser predefinito
 * (nessuno scelto, o solo il selettore di sistema) si apre il link normalmente.
 * Restituisce false se nessuna app può aprirlo.
 */
internal fun openInBrowser(context: Context, url: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        .addCategory(Intent.CATEGORY_BROWSABLE)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
    val browser = context.packageManager.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
        ?.activityInfo?.packageName
        ?.takeIf { it != "android" }
    return try {
        context.startActivity(if (browser != null) Intent(intent).setPackage(browser) else intent)
        true
    } catch (_: ActivityNotFoundException) {
        try { context.startActivity(intent); true } catch (_: ActivityNotFoundException) { false }
    }
}
