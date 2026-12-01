package io.github.lumiagg.gestureevo.sideappindex

import android.content.Context
import io.github.lumiagg.gestureevo.utils.readKey
import io.github.lumiagg.gestureevo.utils.saveKey
import io.github.lumiagg.gestureevo.utils.settingsStore

/**
 * Package allow-list for the side app index.
 *
 * An empty list means "no restriction", preserving the pre-whitelist behavior.
 */
object SideAppIndexWhitelist {
    const val KEY = "key_side_app_index_whitelist"

    @Volatile
    private var packages: Set<String> = emptySet()

    fun current(): Set<String> = packages

    fun isAllowed(packageName: String?): Boolean =
        packageName.isNullOrBlank() || packages.isEmpty() || packageName in packages

    suspend fun load(context: Context) {
        val raw = context.settingsStore.readKey(KEY, "")
        update(raw.lineSequence().map(String::trim).filter(String::isNotEmpty).toSet())
    }

    suspend fun save(context: Context, values: Collection<String>) {
        val normalized = values.map(String::trim).filter(String::isNotEmpty).toSet()
        update(normalized)
        context.settingsStore.saveKey(KEY, normalized.sorted().joinToString("\n"))
    }

    private fun update(values: Set<String>) {
        packages = values
    }
}
