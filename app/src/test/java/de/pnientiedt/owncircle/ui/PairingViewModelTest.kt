package de.pnientiedt.owncircle.ui

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.account.PendingPairing
import de.pnientiedt.owncircle.api.ApiException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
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

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = AppPrefs(app)

    private fun model() = CircleViewModel(
        backend, "https://server.example", {},
        { code: PairingCode, url, key ->
            sent += "${code.targets.single().host} $url $key"
            answer()
        },
        prefs,
    ).also { runBlocking { it.load() } }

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
        // The reason why the pairing failed is not lost.
        assertEquals(R.string.pair_unreachable, model.pairNotice?.reason)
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
        val second = try {
            model.load()
            assertTrue(model.pairing)
            model.scanned(SCANNED)
            launch(start = CoroutineStart.UNDISPATCHED) { model.pair() }
        } finally {
            gate.complete(Handover.PAIRED)
        }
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

    @Test
    fun `no Wi-Fi costs the key and says why`() = failedHandover(Handover.NO_WIFI, R.string.pair_no_wifi)

    @Test
    fun `a VPN in the way costs the key and says why`() = failedHandover(Handover.VPN_BLOCKED, R.string.pair_vpn)

    @Test
    fun `a key made by hand stays on the screen`() = runBlocking {
        backend.circle()
        val model = model()
        model.createAdapterKey("by hand")
        model.scanned(SCANNED)

        model.pair()

        assertEquals("oca_secret", model.newKey)
    }

    private fun stored() = app.getSharedPreferences("app", Context.MODE_PRIVATE).all.toString()

    @Test
    fun `while the handover runs only the id of the key is kept`() = runBlocking {
        val model = scanned()
        var during = emptyList<PendingPairing>()
        var text = ""
        answer = {
            during = prefs.pendingPairings()
            text = stored()
            Handover.PAIRED
        }

        model.pair()

        assertEquals(listOf(PendingPairing("c1", "a1", "ioBroker")), during)
        assertTrue("oca_secret" !in text && Vector.KEY !in text)
        assertTrue(prefs.pendingPairings().isEmpty())
    }

    @Test
    fun `a revoked key is forgotten, one that cannot be revoked is kept`() = runBlocking {
        val model = scanned()
        answer = { Handover.REFUSED }
        model.pair()
        assertTrue(prefs.pendingPairings().isEmpty())

        answer = {
            backend.failure = IOException("offline")
            Handover.REFUSED
        }
        model.scanned(SCANNED)
        model.pair()

        assertEquals(listOf(PendingPairing("c1", "a1", "ioBroker", failed = true)), prefs.pendingPairings())
    }

    @Test
    fun `at the next start a failed pairing is revoked`() = runBlocking {
        backend.circle()
        prefs.savePairing(PendingPairing("c1", "a1", "ioBroker", failed = true))
        val model = model()

        model.recoverPairings()

        assertEquals(listOf("revokeAdapterKey a1"), log)
        assertEquals(R.string.pair_leftover_revoked, model.leftover?.text)
        assertEquals("ioBroker", model.leftover?.name)
        assertTrue(prefs.pendingPairings().isEmpty())
        model.dismissLeftover()
        assertNull(model.leftover)
    }

    @Test
    fun `an interrupted pairing may have been confirmed, so the key is only named`() = runBlocking {
        backend.circle()
        prefs.savePairing(PendingPairing("c1", "a1", "ioBroker"))
        val model = model()

        model.recoverPairings()

        assertTrue(log.isEmpty())
        assertEquals(R.string.pair_interrupted, model.leftover?.text)
        assertEquals("ioBroker", model.leftover?.name)
        assertTrue(prefs.pendingPairings().isEmpty())
    }

    @Test
    fun `a confirmed key is left alone at the next start`() = runBlocking {
        val model = scanned()
        model.pair()
        log.clear()

        val next = model()
        next.recoverPairings()

        assertTrue(log.isEmpty())
        assertNull(next.leftover)
    }

    @Test
    fun `a leftover that still cannot be revoked is named and tried again`() = runBlocking {
        backend.circle()
        prefs.savePairing(PendingPairing("c1", "a1", "ioBroker", failed = true))
        val model = model()
        backend.failure = IOException("offline")

        model.recoverPairings()

        assertEquals(R.string.pair_not_revoked, model.leftover?.text)
        assertEquals(1, prefs.pendingPairings().size)
    }

    @Test
    fun `a leftover the server no longer knows is forgotten`() = runBlocking {
        backend.circle()
        prefs.savePairing(PendingPairing("c1", "a1", "ioBroker", failed = true))
        val model = model()
        backend.failure = ApiException(404, "not_found")

        model.recoverPairings()

        assertNull(model.leftover)
        assertTrue(prefs.pendingPairings().isEmpty())
    }

    @Test
    fun `a pairing under way is no leftover`() = runBlocking {
        val model = scanned()
        val gate = CompletableDeferred<Handover>()
        answer = { gate.await() }
        val running = launch(start = CoroutineStart.UNDISPATCHED) { model.pair() }
        // Until the key is with the handover.
        while (sent.isEmpty() && running.isActive) kotlinx.coroutines.yield()

        // A failing assertion must not leave the pairing waiting for ever.
        try {
            val other = model()
            other.recoverPairings()

            assertNull(other.leftover)
            assertEquals(1, prefs.pendingPairings().size)
        } finally {
            gate.complete(Handover.PAIRED)
        }
        running.join()
    }

    @Test
    fun `signing somebody else in forgets the leftovers`() {
        prefs.savePairing(PendingPairing("c1", "a1", "ioBroker"))

        prefs.clear()

        assertTrue(prefs.pendingPairings().isEmpty())
    }

    private class FakeScanner(var there: Boolean, var download: suspend () -> Unit = {}) : CodeScanner {
        var downloads = 0
        override suspend fun installed() = there
        override suspend fun install() {
            downloads++
            download()
            there = true
        }

        override fun scan(found: (String) -> Unit, failed: () -> Unit) = Unit
    }

    @Test
    fun `a scanner that is there opens at once`() = runBlocking {
        val model = model()
        val scanner = FakeScanner(there = true)

        model.prepareScan(scanner)

        assertEquals(CircleViewModel.Scanner.READY, model.scannerState)
        assertEquals(0, scanner.downloads)
        model.scannerOpened()
        assertEquals(CircleViewModel.Scanner.IDLE, model.scannerState)
    }

    @Test
    fun `a missing scanner is downloaded first, once`() = runBlocking {
        val model = model()
        val gate = CompletableDeferred<Unit>()
        val scanner = FakeScanner(there = false) { gate.await() }

        val first = launch(start = CoroutineStart.UNDISPATCHED) { model.prepareScan(scanner) }
        assertEquals(CircleViewModel.Scanner.DOWNLOADING, model.scannerState)
        model.prepareScan(scanner)
        gate.complete(Unit)
        first.join()

        assertEquals(1, scanner.downloads)
        assertEquals(CircleViewModel.Scanner.READY, model.scannerState)
    }

    @Test
    fun `a failed download can be tried again`() = runBlocking {
        val model = model()
        val scanner = FakeScanner(there = false) { throw IOException("blocked") }

        model.prepareScan(scanner)
        assertEquals(CircleViewModel.Scanner.FAILED, model.scannerState)

        scanner.download = {}
        model.prepareScan(scanner)
        assertEquals(CircleViewModel.Scanner.READY, model.scannerState)
    }

    @Test
    fun `a download that never ends is given up`() = runTest {
        val model = CircleViewModel(backend, "https://server.example", {}, { _, _, _ -> Handover.PAIRED }, prefs)

        model.prepareScan(FakeScanner(there = false) { awaitCancellation() })

        assertEquals(CircleViewModel.Scanner.FAILED, model.scannerState)
    }

    @Test
    fun `the scanner does not open for a screen that was left`() = runBlocking {
        val model = model()
        val gate = CompletableDeferred<Unit>()

        val download = launch(start = CoroutineStart.UNDISPATCHED) {
            model.prepareScan(FakeScanner(there = false) { gate.await() })
        }
        model.abandonScan()
        gate.complete(Unit)
        download.join()

        assertEquals(CircleViewModel.Scanner.IDLE, model.scannerState)
    }
}
