package com.lifetracker.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** The Google Maps link and where a new corner goes in a drawn area. */
class MapLinksTest {
    @Test
    fun googleMapsLinkHasThePinAtSixDecimals() {
        assertEquals("https://www.google.com/maps/search/?api=1&query=26.127430,85.895200", MapLinks.googleMaps(26.12743, 85.8952))
        assertEquals("https://www.google.com/maps/search/?api=1&query=-33.500000,151.250000", MapLinks.googleMaps(-33.5, 151.25))
    }

    // A square of about 100 m on a side near 26 N, corners in order: SW, SE, NE, NW.
    private val lat = 26.0
    private val lng = 85.0
    private val d = 0.0009
    private val square = listOf(lat to lng, lat to lng + d, lat + d to lng + d, lat + d to lng)

    @Test
    fun aNewCornerGoesNextToTheNearestEdge() {
        // just below the bottom edge (SW to SE): after corner 0
        assertEquals(1, PlaceShape.insertIndex(square, lat - 0.0002, lng + d / 2))
        // just right of the right edge (SE to NE): after corner 1
        assertEquals(2, PlaceShape.insertIndex(square, lat + d / 2, lng + d + 0.0002))
        // above the top edge (NE to NW): after corner 2
        assertEquals(3, PlaceShape.insertIndex(square, lat + d + 0.0002, lng + d / 2))
        // left of the left edge (NW back to SW): after the last corner
        assertEquals(4, PlaceShape.insertIndex(square, lat + d / 2, lng - 0.0002))
    }

    @Test
    fun withFewerThanThreeCornersItGoesAtTheEnd() {
        assertEquals(0, PlaceShape.insertIndex(emptyList(), lat, lng))
        assertEquals(2, PlaceShape.insertIndex(listOf(lat to lng, lat to lng + d), lat, lng))
    }
}
