package com.example

import com.example.data.PhoneCountryResolver
import com.example.data.ProxyLineParser
import com.example.data.ProxyProtocol
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun phoneCountryResolver_resolvesExpectedIsoCodes() {
        assertEquals("bd", PhoneCountryResolver.resolveCountryIso("+8801712345678"))
        assertEquals("gn", PhoneCountryResolver.resolveCountryIso("22467001122"))
        assertEquals("id", PhoneCountryResolver.resolveCountryIso("628123456789"))
        assertEquals("us", PhoneCountryResolver.resolveCountryIso("12025550199"))
        assertEquals("ng", PhoneCountryResolver.resolveCountryIso("2348012345678"))
        assertEquals("gb", PhoneCountryResolver.resolveCountryIso("447400123456"))
    }

    @Test
    fun proxyLineParser_parsesFormatsAndAutoCountry() {
        val p1 = ProxyLineParser.parse("geo.iproyal.com:12321:myuser:pass_country-{cc}", ProxyProtocol.SOCKS5, "bd")
        assertNotNull(p1)
        assertEquals(ProxyProtocol.SOCKS5, p1!!.protocol)
        assertEquals("geo.iproyal.com", p1.host)
        assertEquals(12321, p1.port)
        assertEquals("myuser", p1.username)
        assertEquals("pass_country-bd", p1.password)

        val p2 = ProxyLineParser.parse("http://user-country-US:secret@pr.oxylabs.io:7777", ProxyProtocol.SOCKS5, "id")
        assertNotNull(p2)
        assertEquals(ProxyProtocol.HTTPS, p2!!.protocol)
        assertEquals("pr.oxylabs.io", p2.host)
        assertEquals(7777, p2.port)
        assertEquals("user-country-ID", p2.username)
        assertEquals("secret", p2.password)

        val p3 = ProxyLineParser.parse("192.168.1.10:1080", ProxyProtocol.SOCKS5, null)
        assertNotNull(p3)
        assertEquals("192.168.1.10", p3!!.host)
        assertEquals(1080, p3.port)
        assertEquals("", p3.username)

        // user:pass:host:port & smart residential Auto CN fallback
        val p4 = ProxyLineParser.parse("myuser:mypass:geo.iproyal.com:12321", ProxyProtocol.SOCKS5, "bd")
        assertNotNull(p4)
        assertEquals("geo.iproyal.com", p4!!.host)
        assertEquals(12321, p4.port)
        assertEquals("myuser", p4.username)
        assertEquals("mypass_country-bd", p4.password)

        // space / pipe separated
        val p5 = ProxyLineParser.parse("10.0.0.1 8080 u1 p1", ProxyProtocol.HTTPS, null)
        assertNotNull(p5)
        assertEquals("10.0.0.1", p5!!.host)
        assertEquals(8080, p5.port)
        assertEquals("u1", p5.username)
        assertEquals("p1", p5.password)
    }
}
