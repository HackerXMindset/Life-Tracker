package com.lifetracker.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceLookupTest {
    @Test
    fun overpassNamesComeNearestFirst() {
        val json = """{"elements":[
            {"type":"way","id":1,"center":{"lat":28.6105,"lon":77.2100},"tags":{"name":"City Library","amenity":"library"}},
            {"type":"node","id":2,"lat":28.61002,"lon":77.2100,"tags":{"name":"Chai Corner","amenity":"cafe"}},
            {"type":"node","id":3,"lat":28.6100,"lon":77.2100,"tags":{"amenity":"bench"}}
        ]}"""
        val out = PlaceLookup.parseOverpass(json, 28.6100, 77.2100)
        assertEquals(listOf("Chai Corner", "City Library"), out.map { it.name })
        assertTrue(out[0].distanceM < out[1].distanceM)
    }

    @Test
    fun overpassGarbageGivesNothing() {
        assertTrue(PlaceLookup.parseOverpass("oops", 0.0, 0.0).isEmpty())
        assertTrue(PlaceLookup.parseOverpass("""{"elements":[]}""", 0.0, 0.0).isEmpty())
    }

    @Test
    fun nominatimPrefersTheNameThenTheRoad() {
        assertEquals("Sunrise Hostel", PlaceLookup.parseNominatim("""{"name":"Sunrise Hostel","address":{"road":"MG Road"}}"""))
        assertEquals("MG Road, Indiranagar", PlaceLookup.parseNominatim("""{"name":"","address":{"road":"MG Road","suburb":"Indiranagar"}}"""))
        assertEquals("MG Road", PlaceLookup.parseNominatim("""{"address":{"road":"MG Road"}}"""))
        assertEquals("12, Some Street", PlaceLookup.parseNominatim("""{"display_name":"12, Some Street, City, India","address":{}}"""))
        assertNull(PlaceLookup.parseNominatim("not json"))
    }

    @Test
    fun keysGroupSpotsAboutElevenMetresWide() {
        assertEquals("28.6100_77.2100", PlaceLookup.key(28.61001, 77.21002))
        assertEquals(PlaceLookup.key(28.61001, 77.21002), PlaceLookup.key(28.61004, 77.20996))
    }

    @Test
    fun googlePlacesComeNearestFirstWithTheirKind() {
        val json = """{"places":[
            {"displayName":{"text":"Sharma Medical","languageCode":"en"},"primaryTypeDisplayName":{"text":"Pharmacy"},"location":{"latitude":28.6105,"longitude":77.2100}},
            {"displayName":{"text":"Chai Corner"},"primaryTypeDisplayName":{"text":"Cafe"},"location":{"latitude":28.61002,"longitude":77.2100}},
            {"displayName":{"text":"chai corner"},"location":{"latitude":28.6101,"longitude":77.2100}},
            {"displayName":{"text":""},"location":{"latitude":28.6100,"longitude":77.2100}}
        ]}"""
        val out = GooglePlaces.parse(json, 28.6100, 77.2100)
        assertEquals(listOf("Chai Corner", "Sharma Medical"), out.map { it.name })
        assertEquals("Cafe", out[0].kind)
        assertEquals("Chai Corner (Cafe)", out[0].label())
    }

    @Test
    fun googlePlacesGarbageOrNoneGivesNothing() {
        assertTrue(GooglePlaces.parse("oops", 0.0, 0.0).isEmpty())
        assertTrue(GooglePlaces.parse("{}", 0.0, 0.0).isEmpty())
    }

    @Test
    fun googleRequestAsksForTheClosestWithinTheRadius() {
        val o = org.json.JSONObject(GooglePlaces.requestBody(28.61, 77.21, "en"))
        assertEquals("DISTANCE", o.getString("rankPreference"))
        assertEquals("en", o.getString("languageCode"))
        val circle = o.getJSONObject("locationRestriction").getJSONObject("circle")
        assertEquals(GooglePlaces.RADIUS_M, circle.getDouble("radius"), 0.001)
        assertEquals(28.61, circle.getJSONObject("center").getDouble("latitude"), 0.0001)
        assertTrue(!org.json.JSONObject(GooglePlaces.requestBody(1.0, 2.0, "")).has("languageCode"))
    }

    @Test
    fun googleErrorsAreShortAndSayWhy() {
        val body = """{"error":{"code":403,"message":"Places API (New) has not been used in project 123 before or it is disabled.\nEnable it by visiting..."}}"""
        assertEquals("Google said 403: Places API (New) has not been used in project 123 before or it is disabled.", GooglePlaces.errorText(403, body))
        assertEquals("Google said 500", GooglePlaces.errorText(500, "<html>"))
    }

    private fun sug(name: String, kind: String = "", d: Double = 10.0) = PlaceNames.Suggestion(name, PlaceNames.Source.NEARBY, d, kind)

    @Test
    fun aiOrderUsesOnlyNumbersThatExistAndKeepsEveryPlace() {
        val list = listOf(sug("A"), sug("B"), sug("C"), sug("D"))
        val out = PlaceNameAi.reorder(list, "Sure! {\"order\":[3, 9, 3, 1, 0, -2]} done")!!
        assertEquals(listOf("C", "A", "B", "D"), out.map { it.name })
    }

    @Test
    fun aiOrderGarbageKeepsThePlainOrder() {
        val list = listOf(sug("A"), sug("B"))
        assertNull(PlaceNameAi.reorder(list, "I think A"))
        assertNull(PlaceNameAi.reorder(list, "{\"order\":[]}"))
        assertNull(PlaceNameAi.reorder(list, "{\"order\":[7]}"))
        assertNull(PlaceNameAi.reorder(list, "{\"names\":[\"Z\"]}"))
    }

    @Test
    fun aiPromptListsNumberedPlacesAndNoCoordinates() {
        val facts = PlaceNameAi.Facts(listOf(9, 10), listOf(25, 40), listOf(1, 3))
        val text = PlaceNameAi.prompt(listOf(sug("Chai Corner", "Cafe", 12.0), sug("City Library", "", 40.0)), facts)
        assertTrue(text.contains("1. Chai Corner (Cafe), 12 m away"))
        assertTrue(text.contains("2. City Library, 40 m away"))
        assertTrue(text.contains("Started at hours (24h, local): 9, 10"))
        assertTrue(text.contains("Weekdays: Mon, Wed"))
        assertTrue(text.contains("never invent"))
    }

    @Test
    fun aiPromptSendsAtMostTwelvePlaces() {
        val many = (1..20).map { sug("P$it") }
        val text = PlaceNameAi.prompt(many, null)
        assertTrue(text.contains("12. P12"))
        assertTrue(!text.contains("13. P13"))
    }
}
