// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.util

/** Keeps the most recently used entries up to [maxSize] (counted with [sizeOf], 1 per entry by default). */
open class LruCache<K : Any, V : Any>(private var maxSize: Int) {
    private val map = LinkedHashMap<K, V>(16, 0.75f, true)
    private var size = 0

    @Synchronized
    fun get(key: K): V? {
        map[key]?.let { return it }
        val created = create(key) ?: return null
        put(key, created)
        return created
    }

    @Synchronized
    fun put(key: K, value: V): V? {
        size += safeSizeOf(key, value)
        val previous = map.put(key, value)
        if (previous != null) {
            size -= safeSizeOf(key, previous)
            entryRemoved(false, key, previous, value)
        }
        trimToSize(maxSize)
        return previous
    }

    @Synchronized
    fun remove(key: K): V? = map.remove(key)?.also {
        size -= safeSizeOf(key, it)
        entryRemoved(false, key, it, null)
    }

    @Synchronized
    fun trimToSize(maxSize: Int) {
        val entries = map.entries.iterator()
        while (size > maxSize && entries.hasNext()) {
            val eldest = entries.next()
            entries.remove()
            size -= safeSizeOf(eldest.key, eldest.value)
            entryRemoved(true, eldest.key, eldest.value, null)
        }
    }

    fun evictAll() = trimToSize(-1)

    @Synchronized fun size(): Int = size
    @Synchronized fun maxSize(): Int = maxSize
    @Synchronized fun snapshot(): Map<K, V> = LinkedHashMap(map)

    @Synchronized
    open fun resize(maxSize: Int) {
        this.maxSize = maxSize
        trimToSize(maxSize)
    }

    protected open fun sizeOf(key: K, value: V): Int = 1
    protected open fun create(key: K): V? = null
    protected open fun entryRemoved(evicted: Boolean, key: K, oldValue: V, newValue: V?) {}

    private fun safeSizeOf(key: K, value: V): Int = sizeOf(key, value).also { check(it >= 0) { "Negative size: $key=$value" } }
}
