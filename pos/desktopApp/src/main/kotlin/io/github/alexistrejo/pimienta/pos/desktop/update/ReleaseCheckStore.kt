package io.github.alexistrejo.pimienta.pos.desktop.update

import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

/** Tiny key-value surface so release-check cache can be unit-tested without touching disk. */
interface ReleaseCheckStore {
    fun getLong(key: String, default: Long): Long

    fun getInt(key: String, default: Int): Int

    fun getString(key: String): String?

    fun edit(block: ReleaseCheckEditor.() -> Unit)
}

interface ReleaseCheckEditor {
    fun putLong(key: String, value: Long): ReleaseCheckEditor

    fun putInt(key: String, value: Int): ReleaseCheckEditor

    fun putString(key: String, value: String): ReleaseCheckEditor

    fun remove(key: String): ReleaseCheckEditor

    fun apply()
}

// Persists the last check in a properties file next to the register data.
class PropertiesReleaseCheckStore(private val file: Path) : ReleaseCheckStore {
    override fun getLong(key: String, default: Long): Long =
        load().getProperty(key)?.toLongOrNull() ?: default

    override fun getInt(key: String, default: Int): Int =
        load().getProperty(key)?.toIntOrNull() ?: default

    override fun getString(key: String): String? = load().getProperty(key)

    override fun edit(block: ReleaseCheckEditor.() -> Unit) {
        PropertiesReleaseCheckEditor(file, load()).also(block)
    }

    private fun load(): Properties {
        val properties = Properties()
        if (Files.exists(file)) {
            Files.newInputStream(file).use { properties.load(it) }
        }
        return properties
    }
}

private class PropertiesReleaseCheckEditor(
    private val file: Path,
    private val properties: Properties,
) : ReleaseCheckEditor {
    override fun putLong(key: String, value: Long) = apply { properties.setProperty(key, value.toString()) }

    override fun putInt(key: String, value: Int) = apply { properties.setProperty(key, value.toString()) }

    override fun putString(key: String, value: String) = apply { properties.setProperty(key, value) }

    override fun remove(key: String) = apply { properties.remove(key) }

    override fun apply() {
        file.parent?.let { Files.createDirectories(it) }
        Files.newOutputStream(file).use { properties.store(it, "Pimienta POS Desktop release check") }
    }
}

/** In-memory store for JVM unit tests. */
class MemoryReleaseCheckStore : ReleaseCheckStore {
    private val longs = mutableMapOf<String, Long>()
    private val ints = mutableMapOf<String, Int>()
    private val strings = mutableMapOf<String, String>()

    override fun getLong(key: String, default: Long): Long = longs[key] ?: default

    override fun getInt(key: String, default: Int): Int = ints[key] ?: default

    override fun getString(key: String): String? = strings[key]

    override fun edit(block: ReleaseCheckEditor.() -> Unit) {
        MemoryReleaseCheckEditor().also(block)
    }

    private inner class MemoryReleaseCheckEditor : ReleaseCheckEditor {
        override fun putLong(key: String, value: Long) = apply { longs[key] = value }

        override fun putInt(key: String, value: Int) = apply { ints[key] = value }

        override fun putString(key: String, value: String) = apply { strings[key] = value }

        override fun remove(key: String) =
            apply {
                longs.remove(key)
                ints.remove(key)
                strings.remove(key)
            }

        override fun apply() = Unit
    }
}
