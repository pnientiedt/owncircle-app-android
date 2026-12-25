package de.pnientiedt.owncircle.pairing

/** The test vector of the adapter; every value is made up. */
object Vector {
    const val KEY = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"
    val key = ByteArray(32) { it.toByte() }
    val nonce = ByteArray(12) { (0xa0 + it).toByte() }
    const val SERVER_URL = "https://owncircle.example.com"
    val adapterKey = "oca_0123456789abcdef_" + "0".repeat(64)
    const val BODY = "oKGio6SlpqeoqaqrnToPSDe9Z803F-vxPVioqgTcKiq9mC0b8m1P9BzHEC-3DiaS3042EzzzaeolWOicPjl8ag2zeyFxbzltkEWzh4yF5A1TwYGGq9LPKL_-_Ir9O5uU9fGpSt5FDqqBqn2kv7QbmzOev6uu6zZgtbjdGBRgUZ7uBasMH__ulIRlwn31IYBP43KwJwd7gwdjlMbTmJzpc5NdZ8Flecg"
}
