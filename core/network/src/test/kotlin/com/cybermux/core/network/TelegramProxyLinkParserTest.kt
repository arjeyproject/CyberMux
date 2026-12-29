package com.cybermux.core.network

import com.cybermux.core.model.TelegramProxyKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramProxyLinkParserTest {

    @Test
    fun `parses tg proxy scheme link`() {
        val result = TelegramProxyLinkParser.parse(
            "tg://proxy?server=proxy.example.com&port=443&secret=ddaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        )
        assertEquals(1, result.entries.size)
        assertEquals(0, result.errorCount)
        assertNull(result.firstError)
        val ep = result.entries.first()
        assertEquals(TelegramProxyKind.MTPROTO, ep.kind)
        assertEquals("proxy.example.com", ep.server)
        assertEquals(443, ep.port)
        assertEquals("ddaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", ep.secret)
    }

    @Test
    fun `parses https tme proxy link and lowercases secret`() {
        val result = TelegramProxyLinkParser.parse(
            "https://t.me/proxy?server=1.2.3.4&port=8443&secret=DDAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
        )
        assertEquals(1, result.entries.size)
        val ep = result.entries.first()
        assertEquals("1.2.3.4", ep.server)
        assertEquals(8443, ep.port)
        assertEquals("ddaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", ep.secret)
        assertEquals("https://t.me/proxy?server=1.2.3.4&port=8443&secret=DDAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", ep.rawLink)
    }

    @Test
    fun `accepts 32 and 66 hex char secrets and rejects wrong lengths`() {
        val ok32 = TelegramProxyLinkParser.parse(
            "https://t.me/proxy?server=a.example.com&port=443&secret=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        )
        assertEquals(1, ok32.entries.size)

        val bad = TelegramProxyLinkParser.parse(
            "https://t.me/proxy?server=a.example.com&port=443&secret=abcdef"
        )
        assertEquals(0, bad.entries.size)
        assertEquals(1, bad.errorCount)
        assertTrue(bad.firstError!!.contains("secret"))
    }

    @Test
    fun `rejects non hex secrets`() {
        val result = TelegramProxyLinkParser.parse(
            "https://t.me/proxy?server=a.example.com&port=443&secret=zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz"
        )
        assertEquals(0, result.entries.size)
        assertTrue(result.firstError!!.contains("hex"))
    }

    @Test
    fun `parses tg socks, tme socks, and socks5 links into SOCKS5 category`() {
        val tgSocks = TelegramProxyLinkParser.parse("tg://socks?server=1.2.3.4&port=1080&user=alice&pass=bob")
        assertEquals(1, tgSocks.entries.size)
        val ep = tgSocks.entries.first()
        assertEquals(TelegramProxyKind.SOCKS5, ep.kind)
        assertEquals("1.2.3.4", ep.server)
        assertEquals(1080, ep.port)
        assertEquals("alice", ep.username)
        assertEquals("bob", ep.password)

        val tmeSocks = TelegramProxyLinkParser.parse("https://t.me/socks?server=socks.example.net&port=1081")
        assertEquals(1, tmeSocks.entries.size)
        assertEquals(TelegramProxyKind.SOCKS5, tmeSocks.entries.first().kind)

        val uriSocks = TelegramProxyLinkParser.parse("socks5://u:p@5.6.7.8:1080")
        assertEquals(1, uriSocks.entries.size)
        assertEquals(TelegramProxyKind.SOCKS5, uriSocks.entries.first().kind)
        assertEquals("u", uriSocks.entries.first().username)
    }

    @Test
    fun `parses MTProto ee Fake-TLS secret with SNI domain, Base64url secret, and host port secret`() {
        // ee + 16-byte key (32 hex) + hex("cloudflare.com")
        val domainHex = "cloudflare.com".toByteArray().joinToString("") { "%02x".format(it) }
        val eeSecret = "ee" + "a".repeat(32) + domainHex
        val fakeTls = TelegramProxyLinkParser.parse("tg://proxy?server=198.51.100.10&port=443&secret=$eeSecret")
        assertEquals(1, fakeTls.entries.size)
        val ep = fakeTls.entries.first()
        assertEquals(TelegramProxyKind.MTPROTO, ep.kind)
        assertEquals("ee-faketls", ep.secretVariant)
        assertEquals("cloudflare.com", ep.fakeTlsSni)

        val compact = TelegramProxyLinkParser.parse("198.51.100.11:8443:${"b".repeat(32)}")
        assertEquals(1, compact.entries.size)
        assertEquals(TelegramProxyKind.MTPROTO, compact.entries.first().kind)
        assertEquals("198.51.100.11", compact.entries.first().server)
    }

    @Test
    fun `parses http-proxy entries into HTTP_HTTPS category`() {
        val res = TelegramProxyLinkParser.parse("http-proxy://proxy.example.org:8080")
        assertEquals(1, res.entries.size)
        val ep = res.entries.first()
        assertEquals(TelegramProxyKind.HTTP_HTTPS, ep.kind)
        assertEquals("proxy.example.org", ep.server)
        assertEquals(8080, ep.port)
    }

    @Test
    fun `stores other https urls as web entries with default port`() {
        val result = TelegramProxyLinkParser.parse("https://webproxy.example.net/path")
        assertEquals(1, result.entries.size)
        val ep = result.entries.first()
        assertEquals(TelegramProxyKind.WEB, ep.kind)
        assertEquals("webproxy.example.net", ep.server)
        assertEquals(443, ep.port)
    }

    @Test
    fun `parses multi line mixed input and reports per line errors`() {
        val raw = """
            tg://proxy?server=first.example.com&port=443&secret=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
            https://t.me/proxy?server=second.example.com&port=8443&secret=bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb
            not a link
            tg://proxy?server=bad&port=99999&secret=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
        """.trimIndent()
        val result = TelegramProxyLinkParser.parse(raw, sourceLabel = "pasted")
        assertEquals(2, result.entries.size)
        assertEquals(2, result.errorCount)
        assertEquals("pasted", result.entries.first().sourceLabel)
    }

    @Test
    fun `blank input yields empty result with no crash`() {
        val result = TelegramProxyLinkParser.parse("   \n  \n")
        assertEquals(0, result.entries.size)
        assertEquals(0, result.errorCount)
        assertNull(result.firstError)
    }
}
