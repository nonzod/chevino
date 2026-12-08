package app.chevino.core.data.db

import android.util.Log
import androidx.room.TypeConverter
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal class Converters {
    @TypeConverter
    fun stringListToJson(value: List<String>): String = Json.encodeToString(value)

    /** Un valore illeggibile diventa una lista vuota invece di far fallire la lettura della riga. */
    @TypeConverter
    fun jsonToStringList(value: String): List<String> =
        if (value.isBlank()) emptyList()
        else try {
            Json.decodeFromString(value)
        } catch (e: SerializationException) {
            Log.w("ChevinoDb", "lista non valida: $value", e)
            emptyList()
        } catch (e: IllegalArgumentException) {
            Log.w("ChevinoDb", "lista non valida: $value", e)
            emptyList()
        }
}
