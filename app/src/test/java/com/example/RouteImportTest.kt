package com.example

import com.example.data.routes.AddressFileReader
import com.example.data.routes.AddressImport
import com.example.data.routes.ArrivalDetector
import com.example.data.routes.RouteClustering
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RouteImportTest {

    @Test fun plainListWithSectionsAndNames() {
        val items = AddressImport.parse(
            """
            Trasa 1:
            1. Sklep Kowalski; ul. Długa 5, Kraków
            2) Piekarnia – Rynek 3, Wieliczka

            # Trasa 2
            ul. Polna 12, Skawina
            50.0614, 19.9366
            """.trimIndent()
        )
        assertEquals(4, items.size)
        assertEquals("Sklep Kowalski", items[0].name)
        assertEquals("ul. Długa 5, Kraków", items[0].address)
        assertEquals("Trasa 1", items[0].group)
        assertEquals("Piekarnia", items[1].name)
        assertEquals("Rynek 3, Wieliczka", items[1].address)
        assertEquals("Trasa 2", items[2].group)
        assertEquals("ul. Polna 12", items[2].name)
        assertNull(items[2].latitude)
        assertEquals(50.0614, items[3].latitude!!, 1e-9)
        assertEquals(19.9366, items[3].longitude!!, 1e-9)
    }

    @Test fun houseNumberRangeIsNotSplitIntoName() {
        val items = AddressImport.parse("ul. Długa 5 - 7, Kraków")
        assertEquals(1, items.size)
        assertEquals("ul. Długa 5 - 7, Kraków", items[0].address)
    }

    @Test fun csvWithHeaderSemicolonAndQuotes() {
        val csv = "Nazwa;Ulica;Kod;Miasto;Trasa;Uwagi\n" +
            "\"Kowalski; Jan\";Długa 5;30-001;Kraków;Trasa A;dzwonić\n" +
            "Nowak;Polna 2;;Skawina;;\n"
        val items = AddressImport.parse(csv)
        assertEquals(2, items.size)
        assertEquals("Kowalski; Jan", items[0].name)
        assertEquals("Długa 5, 30-001 Kraków", items[0].address)
        assertEquals("Trasa A", items[0].group)
        assertEquals("dzwonić", items[0].note)
        assertNull(items[1].group)
        assertEquals("Polna 2, Skawina", items[1].address)
    }

    @Test fun csvWithCoordinatesAndDecimalComma() {
        val items = AddressImport.parse("Nazwa\tAdres\tLat\tLon\nA\tRynek 1\t50,0614\t19,9366\nB\t\t52.2297\t21.0122")
        assertEquals(2, items.size)
        assertEquals(50.0614, items[0].latitude!!, 1e-9)
        assertEquals(21.0122, items[1].longitude!!, 1e-9)
        assertTrue(items[1].address.isNotBlank())
    }

    @Test fun plainAddressesWithCommasAreNotTakenAsCsv() {
        val items = AddressImport.parse("ul. Długa 5, Kraków\nul. Krótka 1, Kraków")
        assertEquals(2, items.size)
        assertEquals("ul. Krótka 1, Kraków", items[1].address)
    }

    @Test fun xlsxFirstSheetIsRead() {
        val bytes = zip(
            "xl/workbook.xml" to """<workbook xmlns:r="r"><sheets><sheet name="Adresy" sheetId="1" r:id="rId1"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<Relationships><Relationship Id="rId1" Target="worksheets/sheet1.xml"/></Relationships>""",
            "xl/sharedStrings.xml" to """<sst><si><t>Nazwa</t></si><si><t>Adres</t></si><si><t>Trasa</t></si><si><r><t>Sklep </t></r><r><t>Jan</t></r></si><si><t>Długa 5, Kraków</t></si><si><t>Trasa 1</t></si></sst>""",
            "xl/worksheets/sheet1.xml" to """<worksheet><sheetData>
                <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c><c r="C1" t="s"><v>2</v></c></row>
                <row r="2"><c r="A2" t="s"><v>3</v></c><c r="B2" t="s"><v>4</v></c><c r="D2"><v>7</v></c><c r="C2" t="s"><v>5</v></c></row>
                <row r="3"><c r="A3" t="inlineStr"><is><t>Bez trasy</t></is></c><c r="B3" t="inlineStr"><is><t>Rynek 1, Wieliczka</t></is></c></row>
            </sheetData></worksheet>"""
        )
        val items = AddressImport.parse(AddressFileReader.toText(bytes))
        assertEquals(2, items.size)
        assertEquals("Sklep Jan", items[0].name)
        assertEquals("Długa 5, Kraków", items[0].address)
        assertEquals("Trasa 1", items[0].group)
        assertEquals("Rynek 1, Wieliczka", items[1].address)
        assertNull(items[1].group)
        assertEquals(27, AddressFileReader.columnIndex("AB12"))
    }

    @Test fun windows1250CsvIsDecoded() {
        val bytes = "Nazwa;Adres\nŁódź;ul. Żółta 3".toByteArray(charset("windows-1250"))
        val items = AddressImport.parse(AddressFileReader.toText(bytes))
        assertEquals("Łódź", items[0].name)
        assertEquals("ul. Żółta 3", items[0].address)
    }

    @Test fun arrivalWithinRadius() {
        val stop = ArrivalDetector.Target(1, 52.2297, 21.0122)
        // ok. 15 m na północ
        val hit = ArrivalDetector.detect(null, null, 52.22983, 21.0122, listOf(stop), 20.0)
        assertEquals(1, hit.size)
        assertTrue(hit[0].distanceMeters in 12.0..18.0)
        // ok. 30 m – za daleko
        assertTrue(ArrivalDetector.detect(null, null, 52.22997, 21.0122, listOf(stop), 20.0).isEmpty())
    }

    @Test fun driveByBetweenTwoFixesIsDetected() {
        val stop = ArrivalDetector.Target(7, 52.2297, 21.0122)
        // Odczyty 60 m przed i 60 m za punktem, 10 m obok niego
        val lonOffset = 60.0 / (111_320.0 * Math.cos(Math.toRadians(52.2297)))
        val latSide = 10.0 / 111_320.0
        val hits = ArrivalDetector.detect(
            52.2297 + latSide, 21.0122 - lonOffset,
            52.2297 + latSide, 21.0122 + lonOffset,
            listOf(stop), 20.0
        )
        assertEquals(listOf(7L), hits.map { it.id })
        assertEquals(10.0, hits[0].distanceMeters, 0.5)
        // Gdy trzeba się zatrzymać, przejazd obok się nie liczy
        assertTrue(
            ArrivalDetector.detect(
                52.2297 + latSide, 21.0122 - lonOffset, 52.2297 + latSide, 21.0122 + lonOffset,
                listOf(stop), 20.0, requireStop = true, speedKmh = 45.0
            ).isEmpty()
        )
        // Zatrzymanie 10 m od punktu
        assertEquals(1, ArrivalDetector.detect(null, null, 52.2297 + latSide, 21.0122, listOf(stop), 20.0, requireStop = true, speedKmh = 3.0).size)
    }

    @Test fun gpsGapDoesNotCreateLongSegment() {
        val stop = ArrivalDetector.Target(1, 52.2297, 21.0122)
        // Poprzedni odczyt 2 km wcześniej (przerwa w sygnale) – punkt na tej linii nie powinien się zaliczyć
        val hits = ArrivalDetector.detect(52.2297, 20.9830, 52.2297, 21.0410, listOf(stop), 20.0)
        assertTrue(hits.isEmpty())
    }

    @Test fun clusteringSplitsTwoTownsWestToEast() {
        val krakow = List(5) { 50.06 + it * 0.002 to 19.94 + it * 0.002 }
        val tarnow = List(4) { 50.01 + it * 0.002 to 20.98 + it * 0.002 }
        val points = (tarnow + krakow)
        val assign = RouteClustering.split(points, 2)
        assertArrayEquals(intArrayOf(1, 1, 1, 1, 0, 0, 0, 0, 0), assign)
        assertNotEquals(assign.first(), assign.last())
        assertArrayEquals(IntArray(3), RouteClustering.split(points.take(3), 1))
    }

    @Test fun nearestNeighbourOrderFromStart() {
        val pts = listOf(50.0 to 20.3, 50.0 to 20.1, 50.0 to 20.2)
        assertEquals(listOf(1, 2, 0), RouteClustering.nearestNeighbourOrder(pts, 50.0, 20.0))
    }

    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            files.forEach { (name, content) ->
                z.putNextEntry(ZipEntry(name))
                z.write(content.toByteArray())
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
