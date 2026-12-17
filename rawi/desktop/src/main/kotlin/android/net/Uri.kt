// Stand-in for the Android class of the same name, for extension code running on a desktop.
package android.net

import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder

/** A parsed URI, as lenient as Android's: nothing is validated. */
class Uri private constructor(
    val scheme: String?,
    val encodedAuthority: String?,
    val encodedPath: String?,
    val encodedQuery: String?,
    val encodedFragment: String?,
) : Comparable<Uri> {

    val authority: String? get() = encodedAuthority?.let(::decode)
    val host: String? get() = encodedAuthority?.substringAfterLast('@')?.let { a ->
        if (a.startsWith("[")) a.substringBefore(']') + "]" else a.substringBefore(':')
    }?.ifEmpty { null }
    val port: Int get() = encodedAuthority?.substringAfterLast('@')?.substringAfterLast(']')?.substringAfter(':', "")?.toIntOrNull() ?: -1
    val path: String? get() = encodedPath?.let(::decode)
    val query: String? get() = encodedQuery?.let(::decode)
    val fragment: String? get() = encodedFragment?.let(::decode)
    val pathSegments: List<String> get() = encodedPath.orEmpty().split("/").filter(String::isNotEmpty).map { decode(it)!! }
    val lastPathSegment: String? get() = pathSegments.lastOrNull()
    val isAbsolute: Boolean get() = scheme != null
    val isRelative: Boolean get() = scheme == null
    val isHierarchical: Boolean get() = scheme == null || encodedAuthority != null || encodedPath?.startsWith("/") == true
    val isOpaque: Boolean get() = !isHierarchical
    val schemeSpecificPart: String? get() = buildString {
        encodedAuthority?.let { append("//").append(it) }
        append(encodedPath.orEmpty())
        encodedQuery?.let { append('?').append(it) }
    }.let(::decode)

    private fun queryPairs(): List<Pair<String, String>> = encodedQuery.orEmpty().split('&').filter(String::isNotEmpty).map {
        decodeQuery(it.substringBefore('=')) to decodeQuery(it.substringAfter('=', ""))
    }

    fun getQueryParameter(key: String): String? = queryPairs().firstOrNull { it.first == key }?.second
    fun getQueryParameters(key: String): List<String> = queryPairs().filter { it.first == key }.map { it.second }
    fun getQueryParameterNames(): Set<String> = queryPairs().mapTo(LinkedHashSet()) { it.first }
    fun getBooleanQueryParameter(key: String, defaultValue: Boolean): Boolean =
        getQueryParameter(key)?.let { it != "false" && it != "0" } ?: defaultValue

    fun buildUpon(): Builder = Builder().also {
        it.scheme = scheme
        it.authority = encodedAuthority
        it.path = encodedPath
        it.query = encodedQuery
        it.fragment = encodedFragment
    }

    override fun toString(): String = buildString {
        scheme?.let { append(it).append(':') }
        encodedAuthority?.let { append("//").append(it) }
        append(encodedPath.orEmpty())
        encodedQuery?.let { append('?').append(it) }
        encodedFragment?.let { append('#').append(it) }
    }

    override fun equals(other: Any?): Boolean = other is Uri && other.toString() == toString()
    override fun hashCode(): Int = toString().hashCode()
    override fun compareTo(other: Uri): Int = toString().compareTo(other.toString())

    class Builder {
        internal var scheme: String? = null
        internal var authority: String? = null
        internal var path: String? = null
        internal var query: String? = null
        internal var fragment: String? = null

        fun scheme(scheme: String?) = apply { this.scheme = scheme }
        fun authority(authority: String?) = apply { this.authority = authority?.let { encode(it, "@:[]") } }
        fun encodedAuthority(authority: String?) = apply { this.authority = authority }
        fun path(path: String?) = apply { this.path = path?.let { encode(it, "/") } }
        fun encodedPath(path: String?) = apply { this.path = path }
        fun appendPath(segment: String?) = appendEncodedPath(segment?.let { encode(it) })
        fun appendEncodedPath(segment: String?) = apply {
            if (segment == null) return@apply
            val base = path.orEmpty()
            path = when {
                base.isEmpty() -> "/" + segment.removePrefix("/")
                base.endsWith("/") -> base + segment.removePrefix("/")
                else -> base + "/" + segment.removePrefix("/")
            }
        }
        fun query(query: String?) = apply { this.query = query?.let { encode(it, "=&") } }
        fun encodedQuery(query: String?) = apply { this.query = query }
        fun appendQueryParameter(key: String, value: String?) = apply {
            val pair = encode(key) + "=" + encode(value.orEmpty())
            query = if (query.isNullOrEmpty()) pair else "$query&$pair"
        }
        fun clearQuery() = apply { query = null }
        fun fragment(fragment: String?) = apply { this.fragment = fragment?.let { encode(it) } }
        fun encodedFragment(fragment: String?) = apply { this.fragment = fragment }
        fun opaquePart(part: String?) = apply { path = part }
        fun build(): Uri {
            val p = path?.let { if (authority != null && it.isNotEmpty() && !it.startsWith("/")) "/$it" else it }
            return Uri(scheme, authority, p, query, fragment)
        }
        override fun toString(): String = build().toString()
    }

    companion object {
        @JvmField val EMPTY: Uri = Uri(null, null, "", null, null)
        private const val UNRESERVED = "_-!.~'()*"

        @JvmStatic
        fun parse(uriString: String): Uri {
            var rest = uriString
            val fragment = rest.substringAfter('#', "").takeIf { '#' in rest }
            rest = rest.substringBefore('#')
            val schemeEnd = rest.indexOf(':')
            val scheme = if (schemeEnd > 0 && rest.substring(0, schemeEnd).all { it.isLetterOrDigit() || it in "+-." } &&
                rest[0].isLetter()
            ) rest.substring(0, schemeEnd) else null
            if (scheme != null) rest = rest.substring(schemeEnd + 1)
            val query = rest.substringAfter('?', "").takeIf { '?' in rest }
            rest = rest.substringBefore('?')
            var authority: String? = null
            if (rest.startsWith("//")) {
                val end = rest.indexOf('/', 2).let { if (it < 0) rest.length else it }
                authority = rest.substring(2, end)
                rest = rest.substring(end)
            }
            return Uri(scheme, authority, rest, query, fragment)
        }

        @JvmStatic
        fun fromFile(file: File): Uri = parse(file.toURI().toString())

        @JvmStatic
        fun fromParts(scheme: String, ssp: String, fragment: String?): Uri =
            Uri(scheme, null, encode(ssp, "/:@"), null, fragment?.let { encode(it) })

        @JvmStatic
        fun withAppendedPath(baseUri: Uri, pathSegment: String): Uri = baseUri.buildUpon().appendEncodedPath(pathSegment).build()

        @JvmStatic
        @JvmOverloads
        fun encode(s: String?, allow: String? = null): String? {
            if (s == null) return null
            val sb = StringBuilder()
            for (ch in s) {
                if ((ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '0'..'9') || ch in UNRESERVED || (allow != null && ch in allow)) {
                    sb.append(ch)
                } else {
                    ch.toString().toByteArray(Charsets.UTF_8).forEach { sb.append('%').append("%02X".format(it.toInt() and 0xff)) }
                }
            }
            return sb.toString()
        }

        @JvmStatic
        fun decode(s: String?): String? = s?.let { runCatching { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }.getOrDefault(it) }

        private fun decodeQuery(s: String): String = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

        @Suppress("unused")
        private fun encodeQuery(s: String): String = URLEncoder.encode(s, "UTF-8")
    }
}
