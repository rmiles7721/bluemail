package io.github.rmiles7721.bluemail.nodelist

import java.io.ByteArrayInputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipInputStream

/** One system from a FidoNet-style (FTS-5000) nodelist. */
data class Node(
    val zone: Int,
    val net: Int,
    val node: Int,
    /** "" for a normal node, else Zone, Region, Host, Hub, Pvt, Hold or Down. */
    val kind: String,
    val system: String,
    val location: String,
    val sysop: String,
    /** Which nodelist it came from, e.g. "FSXNET". */
    val network: String,
) {
    val address get() = "$zone:$net/$node"
    val sysopName get() = sysop.replace('_', ' ')
    val systemName get() = system.replace('_', ' ')
    val locationName get() = location.replace('_', ' ')
}

object NodelistParser {
    /**
     * Parse nodelist text. Zone/Region/Host lines set the zone and net and are node 0
     * of that net; other lines are nodes in the current net. Comment lines start with ';'.
     */
    fun parse(text: String, network: String): List<Node> {
        val out = ArrayList<Node>()
        var zone = 0
        var net = 0
        for (raw in text.lineSequence()) {
            val line = raw.trimEnd('\r', '\u001A', ' ')
            if (line.isEmpty() || line.startsWith(";")) continue
            val f = line.split(',')
            if (f.size < 5) continue
            val kind = f[0].trim()
            val num = f[1].trim().toIntOrNull() ?: continue
            val node: Int
            when (kind.lowercase(Locale.ROOT)) {
                "zone" -> { zone = num; net = num; node = 0 }
                "region", "host" -> { net = num; node = 0 }
                else -> node = num
            }
            if (zone == 0) continue
            out += Node(zone, net, node, kind, f[2].trim(), f[3].trim(), f[4].trim(), network)
        }
        return out
    }

    /** A downloaded nodelist: either a ZIP with one nodelist inside, or the plain text itself. */
    fun parseFile(bytes: ByteArray, network: String): List<Node> {
        val text = if (bytes.size > 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
                var e = z.nextEntry
                while (e != null && e.isDirectory) e = z.nextEntry
                requireNotNull(e) { "empty ZIP" }
                String(z.readBytes(), Charsets.ISO_8859_1)
            }
        } else String(bytes, Charsets.ISO_8859_1)
        return parse(text, network)
    }

    /** "NODELIST.Z45" -> "NODELIST", "FSX_NODE/FSXNET.Z*" -> "FSXNET" */
    fun networkName(fileName: String): String =
        fileName.substringAfterLast('/').substringBefore('.').ifBlank { fileName }
}

/** The merged nodelist for one BBS, stored as tab-separated text. */
object NodelistStore {
    fun save(file: File, nodes: List<Node>) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.bufferedWriter().use { w ->
            for (n in nodes) {
                w.append("${n.zone}\t${n.net}\t${n.node}\t${n.kind}\t${clean(n.system)}\t${clean(n.location)}\t${clean(n.sysop)}\t${n.network}\n")
            }
        }
        tmp.renameTo(file)
    }

    fun load(file: File): List<Node> {
        if (!file.exists()) return emptyList()
        return file.readLines().mapNotNull { l ->
            val f = l.split('\t')
            if (f.size < 8) null
            else Node(f[0].toIntOrNull() ?: return@mapNotNull null, f[1].toInt(), f[2].toInt(), f[3], f[4], f[5], f[6], f[7])
        }
    }

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')
}

object NodelistSearch {
    /**
     * Find systems by sysop name, BBS name, location or address. "1:3634" or "21:1/100"
     * matches addresses starting with that; everything else matches words in any order.
     */
    fun search(nodes: List<Node>, query: String, limit: Int = 200): List<Node> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        if (Regex("^\\d+:\\d*(/\\d*)?$").matches(q)) {
            return nodes.filter { it.address.startsWith(q) }.sortedWith(order).take(limit)
        }
        val words = q.lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
        return nodes.filter { n ->
            val hay = (n.sysopName + " " + n.systemName + " " + n.locationName + " " + n.address).lowercase(Locale.ROOT)
            words.all { hay.contains(it) }
        }.sortedWith(compareByDescending<Node> { n ->
            // exact sysop name first, then sysop starts-with
            val s = n.sysopName.lowercase(Locale.ROOT)
            val ql = q.lowercase(Locale.ROOT)
            when { s == ql -> 2; s.startsWith(ql) -> 1; else -> 0 }
        }.then(order)).take(limit)
    }

    private val order = compareBy<Node>({ it.kind.equals("Down", true) }, { it.zone }, { it.net }, { it.node })
}
