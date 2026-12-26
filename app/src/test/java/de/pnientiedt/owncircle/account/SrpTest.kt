package de.pnientiedt.owncircle.account

import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigInteger
import java.util.Base64

/**
 * Against values that Amazon's Amplify library (the web app's sign in) computes for the same invented
 * account: user, password, salt and the two secret numbers a = 1f1f... and b = 2e2e...
 */
class SrpTest {
    private val srp = Srp("AbCdEf123", BigInteger("1f".repeat(128), 16))
    private val user = "11111111-2222-3333-4444-555555555555"
    private val serverB = BigInteger(
        "8f0a53a065707295a1f4cca57a0214325655251b04e83283d4c7190875cf93398ac3151c6e283c6edffa1722a9c0d87f7394" +
        "f44317b8d83d647894a9ae48c4745953ac403ba07ffbb39f54febc57150671a54b864bb1ba27381d195d641251312047ee92" +
        "7f85d708ac5addff81493b9a94e4ea66cfe32701379c7fa8d05f8249e0697062e6e75aba489cb386e3e36db5fc82e80e2be0" +
        "e954aad02170e791013ac8e8c897e6514148891b488273eb3f5c99cd61b6cf8ae973d277502647ebd3ca2c178e1556ac03a2" +
        "657465d6b0568a5b82a38f26b906f0c3444bf498616e1455d4f0630443bcd8cc166964f37cac8816282b6050d352c8e0c474" +
        "43dcb6e730d953f92da332e29a96c080352a783c40c7e8790a018de0655d0cee58238dac4c0c6ec4be26f406b58868e269b0" +
        "2c7e81b0ee8c95e6ad123f3ac3287197696cf382d74e017cc40518119e1fe2136a0d17688a7052281f10f76866febf13c9bd" +
        "4dd52d02d5b99673f3b0b8b6464cb16f01ea41f67a64f519a3e54da7c28412321544",
        16,
    )

    private fun key() = srp.key(user, "Correct-Horse-12", BigInteger("c3a1f0e29d8b7c6a5f4e3d2c1b0a9988", 16), serverB)

    @Test
    fun `the public value is the one of the reference`() {
        assertEquals(
            BigInteger(
                "3714ef8f70efe61f13883ff4e72a78800cd35f06408cf73ea95be7aaa2d5433358ee2a183671056eb0e7df43cfbf170822c0" +
        "de6b25419c0be60eb73c523591ce833eeb26553ea8fc54ce0603e12449559add504fed167258450f91786fc2298b4b1f40e6" +
        "4c621fb2b5e31717a3bb09e6c3cc3d9ef02df6874188342e3f287aadff35c9206fc59bb09497191c28985547660ac59f65c2" +
        "7640c30c9cc2ae9db1498138f7d7e3c37924d59b1154946239486b64a3306e3d6689267b64a9f1fd46cdc3fbc8b49330ff29" +
        "8c60d482ce580f9d363c6d87ed25ed8dd13fcba66b3cb6fcb61b39fcccd5de0760a60f68017a26db78c24c6fc01b974d980e" +
        "d841aa6713dbce8d62d4e66ef59d26033d19235f54376a7614211660d57071cc499ff0c42a644ce66e5b16581c42218313c1" +
        "e697ec72aa611b28638cd129f43783c083954d714da2c13c97b788dffc67262b2aca005ee083e07099521488a13ced637217" +
        "ffa693b191cad920332295afb3fed00da11b20a3fcf01733da18e51719796cbaba9c",
                16,
            ),
            srp.publicValue,
        )
    }

    @Test
    fun `key and signature are the ones of the reference`() {
        val key = key()

        assertEquals("6b58b71c35a1ed5e1dd2aecf01afd276", key.joinToString("") { "%02x".format(it) })
        val secret = Base64.getDecoder().decode("aW52ZW50ZWQgc2VjcmV0IGJsb2Nr")
        assertEquals("tIuKD4Ygz3dy905kxYMWOEBFYRyJsj4dc8jZ/4v1P5U=", srp.signature(key, user, secret, "Sat Dec 6 07:08:09 UTC 2025"))
    }
}
