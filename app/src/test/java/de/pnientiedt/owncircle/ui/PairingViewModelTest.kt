package de.pnientiedt.owncircle.ui

import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.pairing.Handover
import de.pnientiedt.owncircle.pairing.PairingCode
import de.pnientiedt.owncircle.pairing.Vector
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog
import java.io.IOException

const val SCANNED = "owncircle://pair?v=1&u=http%3A%2F%2F192.168.1.10%3A8097%2Fpair&k=${Vector.KEY}"

@RunWith(RobolectricTestRunner::class)
class PairingViewModelTest {
    private val backend = FakeBackend()
    private val log = backend.calls
    private val sent = mutableListOf<String>()
    private var answer: suspend () -> Handover = { Handover.PAIRED }

    private fun model() = CircleViewModel(backend, "https://server.example", {}) { code: PairingCode, url, key ->
        sent += "${code.targets.single().host} $url $key"
        answer()
    }.also { runBlocking { it.load() } }

    private fun scanned(): CircleViewModel {
        backend.circle()
        return model().also { it.scanned(SCANNED) }
    }

    @Test
    fun `scanning alone creates no key`() {
        val model = scanned()

        assertEquals("c1", model.pairRequest?.circleId)
        assertTrue(log.isEmpty())
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `after consent a key is created and handed over`() = runBlocking {
        val model = scanned()

        model.pair()

        assertEquals(listOf("createAdapterKey ioBroker"), log)
        assertEquals(listOf("192.168.1.10 https://server.example oca_secret"), sent)
        assertEquals(R.string.pair_done, model.pairNotice?.text)
        assertNull(model.pairRequest)
        // The key is for the adapter only, it is not put on the screen.
        assertNull(model.newKey)
        assertEquals(listOf("ioBroker"), model.circle?.adapterKeys?.map { it.label })
    }

    @Test
    fun `declining creates nothing`() = runBlocking {
        val model = scanned()

        model.cancelPairing()
        model.pair()

        assertNull(model.pairRequest)
        assertTrue(log.isEmpty())
    }

    @Test
    fun `the key is for the chosen circle`() = runBlocking {
        backend.circle("c1", "me")
        backend.circle("c2", "me")
        val model = model()
        model.scanned(SCANNED)

        model.choosePairCircle("c2")
        model.pair()

        assertEquals("c2", model.circle?.id)
        assertEquals(1, backend.circles.single { it.id == "c2" }.adapterKeys.size)
        assertEquals(0, backend.circles.single { it.id == "c1" }.adapterKeys.size)
    }

    @Test
    fun `a key is named apart from those there are`() = runBlocking {
        backend.circle()
        backend.createAdapterKey("c1", "ioBroker")
        log.clear()
        val model = model()
        model.scanned(SCANNED)

        model.pair()

        assertEquals(listOf("createAdapterKey ioBroker 2"), log)
    }

    private fun failedHandover(result: Handover, message: Int) = runBlocking {
        val model = scanned()
        answer = { result }

        model.pair()

        assertEquals(listOf("createAdapterKey ioBroker", "revokeAdapterKey a1"), log)
        assertEquals(message, model.pairNotice?.text)
        assertTrue(model.circle!!.adapterKeys.isEmpty())
    }

    @Test
    fun `an adapter that cannot be reached costs the key`() =
        failedHandover(Handover.UNREACHABLE, R.string.pair_unreachable)

    @Test
    fun `a refusal costs the key`() = failedHandover(Handover.REFUSED, R.string.pair_refused)

    @Test
    fun `a missing confirmation costs the key`() = failedHandover(Handover.UNCONFIRMED, R.string.pair_unconfirmed)

    @Test
    fun `an unexpected failure of the handover costs the key`() = runBlocking {
        val model = scanned()
        answer = { throw SecurityException("no") }

        model.pair()

        assertEquals(listOf("createAdapterKey ioBroker", "revokeAdapterKey a1"), log)
        assertEquals(R.string.pair_unconfirmed, model.pairNotice?.text)
    }

    @Test
    fun `a key that cannot be revoked is named and stays in the list`() = runBlocking {
        val model = scanned()
        answer = {
            backend.failure = IOException("offline")
            Handover.UNREACHABLE
        }

        model.pair()

        assertEquals(R.string.pair_not_revoked, model.pairNotice?.text)
        assertEquals("ioBroker", model.pairNotice?.name)
        assertEquals(listOf("a1"), model.circle?.adapterKeys?.map { it.keyId })
    }

    @Test
    fun `without a key nothing is sent`() = runBlocking {
        val model = scanned()
        backend.failure = IOException("offline")

        model.pair()

        assertTrue(sent.isEmpty())
        assertEquals(R.string.error_network, model.message)
        assertNull(model.pairNotice)
    }

    @Test
    fun `a double tap pairs once, also while the circle is loaded again`() = runBlocking {
        val model = scanned()
        val gate = CompletableDeferred<Handover>()
        answer = { gate.await() }

        val first = launch(start = CoroutineStart.UNDISPATCHED) { model.pair() }
        model.load()
        assertTrue(model.pairing)
        model.scanned(SCANNED)
        val second = launch(start = CoroutineStart.UNDISPATCHED) { model.pair() }
        gate.complete(Handover.PAIRED)
        listOf(first, second).joinAll()

        assertEquals(listOf("createAdapterKey ioBroker"), log)
        assertEquals(false, model.pairing)
    }

    @Test
    fun `a cancelled screen still revokes the key`() = runBlocking {
        val model = scanned()
        val gate = CompletableDeferred<Handover>()
        answer = { gate.await() }

        val pairing = launch(start = CoroutineStart.UNDISPATCHED) { model.pair() }
        pairing.cancel()
        gate.complete(Handover.UNREACHABLE)
        pairing.join()

        assertEquals(listOf("createAdapterKey ioBroker", "revokeAdapterKey a1"), log)
    }

    @Test
    fun `other codes are refused with a reason`() {
        backend.circle()
        val model = model()

        model.scanned("https://example.com")
        assertEquals(R.string.pair_unknown_code, model.pairNotice?.text)
        model.scanned(SCANNED.replace("192.168.1.10", "203.0.113.7"))
        assertEquals(R.string.pair_not_local, model.pairNotice?.text)

        assertNull(model.pairRequest)
        model.dismissPairNotice()
        assertNull(model.pairNotice)
        model.scanFailed()
        assertNotNull(model.pairNotice)
    }

    @Test
    fun `neither key nor code is written to the log`() = runBlocking {
        val model = scanned()
        answer = { Handover.UNREACHABLE }

        model.pair()

        assertTrue(ShadowLog.getLogs().none { "oca_secret" in it.msg || Vector.KEY in it.msg })
    }
}
