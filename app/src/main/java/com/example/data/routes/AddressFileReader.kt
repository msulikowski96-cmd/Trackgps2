package com.example.data.routes

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Zamienia plik z bazą adresów na tekst do [AddressImport.parse]:
 * - XLSX (Excel) – pierwszy arkusz jako wiersze rozdzielone tabulatorem,
 * - CSV/TXT – w UTF-8 albo w polskim kodowaniu Windows (tak zapisuje starszy Excel).
 */
object AddressFileReader {

    fun toText(bytes: ByteArray): String {
        if (bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            return xlsxFirstSheet(bytes) ?: throw IllegalArgumentException("Nie udało się odczytać arkusza Excel")
        }
        return decodeText(bytes)
    }

    internal fun decodeText(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1250"))
        }
    }

    /** Minimalny odczyt XLSX: wspólne teksty + pierwszy arkusz (bez formatowania i formuł). */
    internal fun xlsxFirstSheet(bytes: ByteArray): String? {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                val name = e.name.removePrefix("/")
                if (name == "xl/sharedStrings.xml" || name == "xl/workbook.xml" ||
                    name == "xl/_rels/workbook.xml.rels" || name.startsWith("xl/worksheets/sheet")
                ) {
                    entries[name] = zip.readBytes()
                }
                e = zip.nextEntry
            }
        }

        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isExpandEntityReferences = false
            try { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) } catch (_: Exception) {}
        }
        fun parse(data: ByteArray) = factory.newDocumentBuilder().parse(ByteArrayInputStream(data)).documentElement

        val shared = entries["xl/sharedStrings.xml"]?.let { data ->
            val si = parse(data).getElementsByTagName("si")
            List(si.length) { i -> textOf(si.item(i) as Element) }
        } ?: emptyList()

        val sheetPath = firstSheetPath(entries, ::parse)
            ?: entries.keys.filter { it.matches(Regex("xl/worksheets/sheet\\d+\\.xml")) }
                .minByOrNull { it.filter(Char::isDigit).toIntOrNull() ?: Int.MAX_VALUE }
            ?: return null
        val sheet = parse(entries[sheetPath] ?: return null)

        val rows = sheet.getElementsByTagName("row")
        val out = StringBuilder()
        for (r in 0 until rows.length) {
            val row = rows.item(r) as Element
            val cells = row.getElementsByTagName("c")
            val values = sortedMapOf<Int, String>()
            var nextCol = 0
            for (c in 0 until cells.length) {
                val cell = cells.item(c) as Element
                val col = cell.getAttribute("r").takeIf { it.isNotBlank() }?.let(::columnIndex) ?: nextCol
                nextCol = col + 1
                val type = cell.getAttribute("t")
                val raw = when (type) {
                    "inlineStr" -> (cell.getElementsByTagName("is").item(0) as? Element)?.let(::textOf) ?: ""
                    else -> cell.getElementsByTagName("v").item(0)?.textContent ?: ""
                }
                val value = when (type) {
                    "s" -> raw.trim().toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
                    "b" -> if (raw == "1") "TAK" else "NIE"
                    else -> raw
                }
                values[col] = value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()
            }
            if (values.values.all { it.isBlank() }) continue
            val last = values.lastKey()
            out.append((0..last).joinToString("\t") { values[it] ?: "" }).append('\n')
        }
        return out.toString()
    }

    private fun firstSheetPath(entries: Map<String, ByteArray>, parse: (ByteArray) -> Element): String? = try {
        val workbook = entries["xl/workbook.xml"]?.let(parse) ?: return null
        val rels = entries["xl/_rels/workbook.xml.rels"]?.let(parse) ?: return null
        val sheet = workbook.getElementsByTagName("sheet").item(0) as? Element ?: return null
        val relId = sheet.getAttribute("r:id")
        val relList = rels.getElementsByTagName("Relationship")
        val target = (0 until relList.length).map { relList.item(it) as Element }
            .firstOrNull { it.getAttribute("Id") == relId }?.getAttribute("Target") ?: return null
        val path = if (target.startsWith("/")) target.removePrefix("/") else "xl/" + target.removePrefix("./")
        path.takeIf { it in entries }
    } catch (_: Exception) {
        null
    }

    /** Tekst komórki/wspólnego tekstu: wszystkie <t> razem (także tekst z formatowaniem). */
    private fun textOf(element: Element): String {
        val ts = element.getElementsByTagName("t")
        if (ts.length == 0) return element.textContent ?: ""
        return (0 until ts.length).joinToString("") { ts.item(it).textContent ?: "" }
    }

    /** „C7” → 2 (kolumny od zera). */
    internal fun columnIndex(ref: String): Int {
        var n = 0
        for (ch in ref) {
            if (!ch.isLetter()) break
            n = n * 26 + (ch.uppercaseChar() - 'A' + 1)
        }
        return (n - 1).coerceAtLeast(0)
    }
}
