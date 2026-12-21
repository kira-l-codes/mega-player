package com.kiralcodes.megaplayer.data

import android.content.Context
import java.io.File
import java.security.MessageDigest

/**
 * The provider's catalogue, kept on the phone so the next start shows it at once instead of waiting
 * for the server. One file per account and per kind, in a plain tab separated form that reads back
 * far faster than the original JSON: a warm start builds the lists from here in a fraction of a
 * second even with tens of thousands of items.
 */
class CatalogueStore(context: Context) {

    data class Item(
        val id: String,
        val name: String,
        val image: String?,
        val extra: String?,
        val categoryId: String,
        val added: Long? = null,
        val container: String? = null,
        val rating: Double? = null,
        val year: String? = null,
        val genre: String? = null,
        val plot: String? = null
    )

    data class Cached(
        val savedAt: Long,
        val categories: List<Category>,
        val items: List<Item>
    )

    private val root = File(context.applicationContext.filesDir, "catalogue")

    fun accountKey(server: String, username: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest("$server|$username".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }

    private fun file(key: String, section: String) = File(File(root, key), "$section.txt")

    fun exists(key: String, section: String): Boolean = file(key, section).isFile

    fun savedAt(key: String, section: String): Long {
        val f = file(key, section)
        if (!f.isFile) return 0L
        return runCatching {
            f.bufferedReader().use { reader ->
                val header = reader.readLine().orEmpty().split('\t')
                header.getOrNull(1)?.toLongOrNull() ?: 0L
            }
        }.getOrDefault(0L)
    }

    fun load(key: String, section: String): Cached? {
        val f = file(key, section)
        if (!f.isFile) return null
        return runCatching {
            val categories = ArrayList<Category>()
            val items = ArrayList<Item>()
            f.bufferedReader().use { reader ->
                var savedAt = 0L
                var line = reader.readLine()
                while (line != null) {
                    val parts = line.split('\t')
                    when (parts.firstOrNull()) {
                        "v1", "v2", "v3", "v4" -> savedAt = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                        "C" -> if (parts.size >= 3) {
                            categories.add(Category(parts[1], parts[2]))
                        }

                        "I" -> if (parts.size >= 6) {
                            items.add(
                                Item(
                                    id = parts[1],
                                    name = parts[2],
                                    image = parts[3].ifBlank { null },
                                    extra = parts[4].ifBlank { null },
                                    categoryId = parts[5],
                                    added = parts.getOrNull(6)?.toLongOrNull()?.takeIf { it > 0L },
                                    container = parts.getOrNull(7)?.ifBlank { null },
                                    rating = parts.getOrNull(8)?.toDoubleOrNull()?.takeIf { it.isFinite() },
                                    year = parts.getOrNull(9)?.ifBlank { null },
                                    genre = parts.getOrNull(10)?.ifBlank { null },
                                    plot = parts.getOrNull(11)?.ifBlank { null }
                                )
                            )
                        }
                    }
                    line = reader.readLine()
                }
                Cached(savedAt, categories, items)
            }
        }.getOrNull()
    }

    fun save(key: String, section: String, categories: List<Category>, items: List<Item>) {
        val dir = File(root, key)
        if (!dir.isDirectory && !dir.mkdirs()) return
        val target = file(key, section)
        val temp = File(dir, "$section.tmp")
        runCatching {
            temp.bufferedWriter().use { writer ->
                writer.write("v4\t" + System.currentTimeMillis() + "\n")
                for (category in categories) {
                    writer.write("C\t" + clean(category.id) + "\t" + clean(category.name) + "\n")
                }
                for (item in items) {
                    writer.write(
                        "I\t" + clean(item.id) + "\t" + clean(item.name) + "\t" +
                            clean(item.image.orEmpty()) + "\t" + clean(item.extra.orEmpty()) + "\t" +
                            clean(item.categoryId) + "\t" + (item.added ?: 0L) + "\t" +
                            clean(item.container.orEmpty()) + "\t" +
                            (item.rating?.toString() ?: "") + "\t" +
                            clean(item.year.orEmpty()) + "\t" +
                            clean(item.genre.orEmpty()) + "\t" +
                            clean(item.plot.orEmpty()) + "\n"
                    )
                }
            }
            if (target.exists()) target.delete()
            temp.renameTo(target)
        }.onFailure { temp.delete() }
    }

    /** Everything goes when the account changes or the credentials stop working. */
    fun clear() {
        runCatching { root.deleteRecursively() }
    }

    /** Drops the saved lists of one account, for Refresh playlist. */
    fun clear(key: String) {
        runCatching { File(root, key).deleteRecursively() }
    }

    fun keepOnly(key: String) {
        val dirs = root.listFiles() ?: return
        for (dir in dirs) {
            if (dir.name != key) runCatching { dir.deleteRecursively() }
        }
    }

    private fun clean(value: String): String =
        value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
}
