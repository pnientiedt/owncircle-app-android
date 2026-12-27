package de.pnientiedt.owncircle.ui

import de.pnientiedt.owncircle.FakeBackend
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
    fun `an inaccurate or missing position gives a hint and can be tried again`() = runBlocking {
        fix = Places.fix(0.0, accuracy = 51f)
        val model = model()

        model.startNewPlace()
        assertNull(model.draft)
        assertEquals(R.string.hint_position, model.message)

        fix = null
        model.startNewPlace()
        assertNull(model.draft)

        fix = Places.fix(0.0, accuracy = 50f)
        model.startNewPlace()
        assertNotNull(model.draft)
        assertNull(model.message)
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
