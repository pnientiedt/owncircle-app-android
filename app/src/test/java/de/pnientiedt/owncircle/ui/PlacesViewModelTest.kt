package de.pnientiedt.owncircle.ui

import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.tracking.WifiSuggestion
import de.pnientiedt.owncircle.domain.GeoPoint
import de.pnientiedt.owncircle.api.SearchHit
import de.pnientiedt.owncircle.api.ApiException
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.domain.PlaceIcon
import de.pnientiedt.owncircle.tracking.Fix
import de.pnientiedt.owncircle.tracking.PlaceWifi
import de.pnientiedt.owncircle.tracking.Places
import de.pnientiedt.owncircle.tracking.WifiId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlacesViewModelTest {
    private val backend = FakeBackend()
    private var fix: Fix? = Places.fix(0.0, accuracy = 20f)
    private var wifi: WifiId? = Places.homeWifi
    private var changes = 0

    private fun model(vararg places: de.pnientiedt.owncircle.tracking.Place): PlacesViewModel {
        backend.circle(places = places.toList())
        return PlacesViewModel(backend, { fix }, { wifi }, { changes++ }).also { runBlocking { it.load() } }
    }

    private fun stored() = backend.circles.single().places

    @Test
    fun `a new place takes the fresh position, 100 m and the connected wifi`() = runBlocking {
        val model = model()

        model.startNewPlace()
        model.draft = model.draft!!.copy(name = "Home")
        model.save()

        val place = stored().single()
        assertEquals("Home", place.name)
        assertEquals(Places.LAT, place.lat, 1e-9)
        assertEquals(100.0, place.radius, 0.0)
        assertEquals(listOf(PlaceWifi("HomeNet", listOf(Places.homeWifi.bssid))), place.wifis)
        assertNull(model.draft)
        assertEquals(listOf("Home"), model.places.map { it.name })
        assertEquals(1, changes)
    }

    @Test
    fun `the suggested wifi can be left out`() = runBlocking {
        val model = model()

        model.startNewPlace()
        model.draft = model.draft!!.copy(name = "Office", useWifi = false)
        model.save()

        assertEquals(emptyList<PlaceWifi>(), stored().single().wifis)
    }

    @Test
    fun `without a good position a new place starts at an overview of the circle, not at a hint`() = runBlocking {
        val far = Places.home("a").copy(lat = Places.LAT + 0.1)
        for (bad in listOf(Places.fix(0.0, accuracy = 51f), null)) {
            fix = bad
            backend.circles.clear()
            val model = model(far, Places.home("b"))

            model.startNewPlace()

            val draft = model.draft!!
            assertEquals(Places.LAT + 0.05, draft.lat, 1e-9)
            // 11 km have to fit on a phone.
            assertTrue("${draft.scale}", draft.scale > 20)
            assertNull(model.message)
            assertNull(draft.connected)
        }
    }

    @Test
    fun `without places and position the overview shows the people, or the rough position`() = runBlocking {
        fix = null
        val model = model()

        model.startNewPlace("c1", emptyList(), listOf(GeoPoint(11.0, 21.0), GeoPoint(11.2, 21.0)))
        assertEquals(11.1, model.draft!!.lat, 1e-9)

        fix = Places.fix(0.0, accuracy = 900f)
        model.startNewPlace()
        assertEquals(Places.LAT, model.draft!!.lat, 1e-9)
    }

    @Test
    fun `the connected wifi is offered for a new place only while the own position lies within its radius`() = runBlocking {
        val model = model()
        model.startNewPlace()
        assertEquals(Places.homeWifi, model.draft!!.connected)

        model.move(Places.fix(300.0).lat, Places.LON, 1.0)
        assertNull(model.draft!!.connected)
        model.radius(350.0)
        assertEquals(Places.homeWifi, model.draft!!.connected)

        model.radius(100.0)
        model.draft = model.draft!!.copy(name = "Office")
        model.save()
        assertEquals(emptyList<PlaceWifi>(), stored().single().wifis)
    }

    @Test
    fun `a place at somebody starts where they are, with who it is, and no wifi from far away`() = runBlocking {
        val model = model()
        val origin = Origin("Anna", 5_000, 12f)

        model.startPlaceAt("c1", emptyList(), 11.0, 21.0, origin)

        val draft = model.draft!!
        assertEquals(11.0 to 21.0, draft.lat to draft.lon)
        assertEquals(origin, draft.origin)
        assertEquals("", draft.name)
        assertTrue(model.isNew(draft))
        assertNull(draft.connected)

        model.startPlaceAt("c1", emptyList(), Places.LAT, Places.LON)
        assertEquals(Places.homeWifi, model.draft!!.connected)
    }

    @Test
    fun `the search asks only when told to and a chosen hit moves the pin, the name stays empty`() = runBlocking {
        val model = model()
        model.startNewPlace()
        backend.hits = listOf(SearchHit("Sample Street 12", "12345 Sampletown", 12.0, 22.0))

        model.query = "Sample Street 12"
        assertEquals(emptyList<String>(), backend.searches)
        model.search("en")

        assertEquals(listOf("en Sample Street 12"), backend.searches)
        assertEquals(Search.Hits(backend.hits), model.found)

        model.choose(backend.hits.single())

        assertNull(model.found)
        assertEquals(12.0 to 22.0, model.draft!!.lat to model.draft!!.lon)
        assertEquals("", model.draft!!.name)
    }

    @Test
    fun `a search without hit, over the limit or without connection says so and keeps the form`() = runBlocking {
        val model = model()
        model.startNewPlace()
        model.query = "Nowhere"

        model.search("en")
        assertEquals(Search.Hits(emptyList()), model.found)

        backend.searchFailure = ApiException(429, "too_many_requests")
        model.search("en")
        assertEquals(Search.Failed(busy = true), model.found)

        backend.searchFailure = IOException("offline")
        model.search("en")
        assertEquals(Search.Failed(busy = false), model.found)
        assertNotNull(model.draft)

        model.clearSearch()
        assertNull(model.found)
        assertEquals("", model.query)
    }

    @Test
    fun `an empty search asks nothing, and a late answer does not reach the next place`() = runBlocking {
        val model = model()
        model.startNewPlace()
        model.query = "  "
        model.search("en")
        assertEquals(emptyList<String>(), backend.searches)

        val gate = CompletableDeferred<Unit>()
        backend.searchGate = gate
        model.query = "Sample Street"
        val searching = launch(start = CoroutineStart.UNDISPATCHED) { model.search("en") }
        model.close()
        gate.complete(Unit)
        searching.join()

        assertNull(model.found)
        assertEquals("", model.query)
    }

    private val suggested = Places.home("w").copy(
        name = "Work",
        wifis = emptyList(),
        suggestions = listOf(
            WifiSuggestion("Guest-Net", listOf("cc:01", "cc:02"), 3, 5),
            WifiSuggestion("Hotspot", listOf("dd:01"), 1, 4),
        ),
    )

    @Test
    fun `adding and ignoring suggestions counts only once saved and can be taken back`() = runBlocking {
        wifi = null
        val model = model(suggested)
        model.edit(model.places.single())

        model.choose("Guest-Net", true)
        model.choose("Hotspot", false)
        assertTrue(backend.calls.isEmpty())
        model.choose("Hotspot", null)
        assertEquals(mapOf("Guest-Net" to true), model.draft!!.choices)
        model.choose("Hotspot", false)
        model.save()

        assertEquals(listOf(PlaceWifi("Guest-Net", listOf("cc:01", "cc:02"))), backend.lastPlace!!.wifis)
        assertEquals(listOf("Hotspot"), backend.lastPlace!!.ignoreWifis)
    }

    @Test
    fun `with suggestions the map is smaller, and the circle still fits into it`() = runBlocking {
        val model = model(suggested.copy(radius = 150.0))

        model.edit(model.places.single())

        assertEquals(2.5, model.draft!!.scale, 1e-9)
    }

    @Test
    fun `the radius keeps the overview and the smaller scale of the suggestions`() = runBlocking {
        fix = null
        val far = model(Places.home("a").copy(lat = Places.LAT + 0.1), Places.home("b"))
        far.startNewPlace()
        val overview = far.draft!!.scale
        far.radius(300.0)
        assertEquals(overview, far.draft!!.scale, 1e-9)

        backend.circles.clear()
        val model = model(suggested.copy(radius = 150.0))
        model.edit(model.places.single())
        model.radius(300.0)
        assertEquals(5.0, model.draft!!.scale, 1e-9)
        // and back with the circle
        model.radius(150.0)
        assertEquals(2.5, model.draft!!.scale, 1e-9)
    }

    @Test
    fun `without a choice nothing of the suggestions is sent`() = runBlocking {
        wifi = null
        val model = model(suggested)
        model.edit(model.places.single())

        model.save()

        assertEquals(emptyList<PlaceWifi>(), backend.lastPlace!!.wifis)
        assertEquals(emptyList<String>(), backend.lastPlace!!.ignoreWifis)
    }

    @Test
    fun `marking a home takes the mark from the previous one`() = runBlocking {
        val model = model(Places.home("a").copy(home = true), Places.home("b").copy(name = "Cabin"))

        model.edit(model.places.single { it.id == "b" })
        model.draft = model.draft!!.copy(home = true)
        model.save()

        assertEquals(listOf("b"), model.places.filter { it.home }.map { it.id })
        assertEquals(2, model.places.size)
    }

    @Test
    fun `editing keeps position and networks and adds the connected access point`() = runBlocking {
        wifi = Places.foreignBssid
        val model = model(Places.home())

        model.edit(model.places.single())
        model.draft = model.draft!!.copy(name = "Flat", radius = 200.0)
        model.save()

        val place = stored().single()
        assertEquals("home" to "Flat", place.id to place.name)
        assertEquals(200.0, place.radius, 0.0)
        assertEquals(listOf(Places.homeWifi.bssid, Places.foreignBssid.bssid), place.wifis.single().bssids)
    }

    @Test
    fun `deleting asks first`() = runBlocking {
        val model = model(Places.home())

        model.askDelete(model.places.single())
        assertTrue(backend.calls.isEmpty())
        model.cancel()
        assertNull(model.confirmation)

        model.askDelete(model.places.single())
        model.confirm()

        assertEquals(listOf("deletePlace home"), backend.calls)
        assertEquals(emptyList<Any>(), model.places)
    }

    @Test
    fun `only a newly chosen symbol is sent, so the stored one stays`() = runBlocking {
        val model = model(Places.home().copy(icon = "car"))

        model.edit(model.places.single())
        assertEquals(PlaceIcon.CAR, model.draft!!.symbol)
        model.save()
        assertNull(backend.lastPlace!!.icon)
        model.edit(model.places.single())
        model.draft = model.draft!!.copy(home = true)
        model.save()
        assertNull(backend.lastPlace!!.icon)
        assertEquals("car", stored().single().icon)

        model.edit(model.places.single())
        model.draft = model.draft!!.copy(picked = PlaceIcon.CAFE)
        model.save()
        assertEquals("cafe", backend.lastPlace!!.icon)
    }

    @Test
    fun `a place opened while the position is awaited stays open`() = runBlocking {
        val position = CompletableDeferred<Fix?>()
        backend.circle(places = listOf(Places.home("a")))
        val model = PlacesViewModel(backend, { position.await() }, { wifi }, {})
        model.load()

        val starting = launch(start = CoroutineStart.UNDISPATCHED) { model.startNewPlace() }
        model.edit(model.places.single())
        model.draft = model.draft!!.copy(name = "Renamed")
        position.complete(Places.fix(0.0, accuracy = 20f))
        starting.join()

        assertEquals("Renamed", model.draft?.name)
    }

    @Test
    fun `a place opened and closed meanwhile is not followed by a new one`() = runBlocking {
        val position = CompletableDeferred<Fix?>()
        backend.circle(places = listOf(Places.home("a")))
        val model = PlacesViewModel(backend, { position.await() }, { wifi }, {})
        model.load()

        val starting = launch(start = CoroutineStart.UNDISPATCHED) { model.startNewPlace() }
        model.edit(model.places.single())
        model.close()
        position.complete(Places.fix(0.0, accuracy = 20f))
        starting.join()

        assertNull(model.draft)
    }

    @Test
    fun `a new place does not appear after the circle was switched while the position was awaited`() = runBlocking {
        val position = CompletableDeferred<Fix?>()
        backend.circle(places = emptyList())
        backend.circle("c2", owner = "me")
        val model = PlacesViewModel(backend, { position.await() }, { wifi }, {})
        model.load()

        val starting = launch(start = CoroutineStart.UNDISPATCHED) { model.startNewPlace() }
        model.select("c2")
        position.complete(Places.fix(0.0, accuracy = 20f))
        starting.join()

        assertNull(model.draft)
    }
}
