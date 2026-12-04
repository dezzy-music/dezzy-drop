package com.mochyy.mochymusic.connect

import com.mochyy.mochymusic.connect.link.DesktopLink
import com.mochyy.mochymusic.p2p.crypto.Nip44
import com.mochyy.mochymusic.p2p.crypto.Secp256k1
import com.mochyy.mochymusic.p2p.crypto.toHex
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DezzyConnectTest {
    @Test fun `form sent by the device wins`() {
        assertEquals(DeviceForm.Tv, DeviceForm.resolve("tv", "phone", "Living room"))
        assertEquals(DeviceForm.Tablet, DeviceForm.resolve("tablet", "phone", "Pixel"))
        assertEquals(DeviceForm.Desktop, DeviceForm.resolve("desktop", "pc", "Laptop de Ana"))
    }

    @Test fun `a phone without a form is a phone`() {
        assertEquals(DeviceForm.Phone, DeviceForm.resolve(null, "phone", "laptop"))
        assertEquals(DeviceForm.Phone, DeviceForm.resolve("fridge", "phone", "Pixel 9"))
    }

    @Test fun `a pc is a laptop only when its name says so`() {
        assertEquals(DeviceForm.Laptop, DeviceForm.resolve(null, "pc", "Laptop-Ana"))
        assertEquals(DeviceForm.Laptop, DeviceForm.resolve(null, "pc", "LAPTOP"))
        assertEquals(DeviceForm.Laptop, DeviceForm.resolve(null, "pc", "Ana's MacBook Pro"))
        assertEquals(DeviceForm.Laptop, DeviceForm.resolve(null, "pc", "my-notebook"))
        assertEquals(DeviceForm.Laptop, DeviceForm.resolve(null, "pc", "ThinkPad X1"))
        assertEquals(DeviceForm.Desktop, DeviceForm.resolve(null, "pc", "DESKTOP-4F2K"))
        assertEquals(DeviceForm.Desktop, DeviceForm.resolve("", "pc", ""))
    }

    @Test fun `derived keys match a known vector`() {
        val (disc, auth) = DezzyConnect.deriveKeys(ByteArray(32) { it.toByte() })
        assertEquals("71d2e38a1420bdf9751b02234b2ebe4cae28731e73a938e8318f69568aad12d6", disc.toHex())
        assertEquals("a89a767a3cac5b28a99fb3ddab1dc25a40f4e06cc9119f57702782c0bfcbc185", auth.toHex())
    }

    @Test fun `an encrypted notice makes the round trip`() {
        val (disc, other) = DezzyConnect.deriveKeys(ByteArray(32) { (it * 3).toByte() })
        val body = buildJsonObject {
            put("v", 1)
            put("t", "here")
            put("name", "Ana's Pixel")
            put("form", "phone")
        }.toString().toByteArray()
        val packet = DezzyConnect.sealNotice(disc, body)
        val opened = DezzyConnect.openNotice(disc, packet)
        assertNotNull(opened)
        assertEquals("Ana's Pixel", opened!!["name"]?.jsonPrimitive?.contentOrNull)
        assertEquals("phone", opened["form"]?.jsonPrimitive?.contentOrNull)
        // another group's key, or a damaged packet, opens nothing
        assertNull(DezzyConnect.openNotice(other, packet))
        packet[packet.size - 1] = (packet[packet.size - 1].toInt() xor 1).toByte()
        assertNull(DezzyConnect.openNotice(disc, packet))
    }

    @Test fun `link code derivation matches a known vector`() {
        val secrets = DesktopLink.derive("ABCD1234")
        assertEquals("550b96e96491f6364f982d29aff01e9d", secrets.lookup)
        assertEquals("3c1eee40e1993e7880cd4f5d4e94df8e4680220ef806b2924d15c9e00289603b", secrets.auth.toHex())
    }

    @Test fun `link codes are read loosely and from the qr link`() {
        assertEquals("ABCD1234", DesktopLink.parseCode("abcd-1234"))
        assertEquals("ABCD1234", DesktopLink.parseCode("dezzy://link?c=ABCD1234"))
        assertEquals("00001111", DesktopLink.parseCode("OOOO-ILIL"))
        assertNull(DesktopLink.parseCode("short"))
    }

    @Test fun `a link payload makes the round trip between two keys`() {
        val a = Secp256k1.generatePrivateKey()
        val b = Secp256k1.generatePrivateKey()
        val ab = Nip44.conversationKey(a, Secp256k1.xOnlyPublicKey(b))
        val ba = Nip44.conversationKey(b, Secp256k1.xOnlyPublicKey(a))
        val text = """{"v":1,"type":"sessions","connect":{"key":"${"ab".repeat(32)}"}}"""
        assertEquals(text, Nip44.decrypt(Nip44.encrypt(text, ab), ba))
    }
}
