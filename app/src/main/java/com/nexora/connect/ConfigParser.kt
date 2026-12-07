package com.nexora.connect

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.util.UUID

sealed class ParseResult {
    data class Ok(val p: Profile) : ParseResult()
    data class Err(val key: String, val arg: String = "") : ParseResult()
}

object ConfigParser {
    private val UUID_RE = Regex("^[0-9a-fA-F]{8}-([0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}$")
    private val TRANSPORTS = setOf("tcp", "ws", "grpc", "http", "h2", "httpupgrade")
    private val SECURITIES = setOf("none", "tls", "reality")
    private val CIPHERS = setOf(
        "aes-128-gcm", "aes-192-gcm", "aes-256-gcm",
        "chacha20-ietf-poly1305", "xchacha20-ietf-poly1305",
        "2022-blake3-aes-128-gcm", "2022-blake3-aes-256-gcm", "2022-blake3-chacha20-poly1305"
    )
    private val SKIP = setOf(
        "direct", "freedom", "block", "blackhole", "dns", "dns-out",
        "selector", "urltest", "loopback"
    )

    private class Parts(
        val user: String,
        val host: String,
        val port: Int,
        val query: Map<String, String>,
        val fragment: String
    )

    // Percent-decoding only; '+' is kept as '+' so passwords are never altered.
    private fun pdec(s: String): String = try {
        URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")
    } catch (e: Exception) {
        s
    }

    private fun b64(s: String): String? {
        val t = s.trim().replace('-', '+').replace('_', '/')
        val padded = t + "=".repeat((4 - t.length % 4) % 4)
        return try {
            String(Base64.decode(padded, Base64.DEFAULT), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    private fun splitUri(s: String): Parts? {
        val after = s.substringAfter("://")
        val fragRaw = if (after.contains('#')) after.substringAfter('#') else ""
        val noFrag = after.substringBefore('#')
        val queryRaw = if (noFrag.contains('?')) noFrag.substringAfter('?') else ""
        val auth = noFrag.substringBefore('?').substringBefore('/')
        val user = if (auth.contains('@')) auth.substringBeforeLast('@') else ""
        val hp = auth.substringAfterLast('@')
        val host: String
        val portStr: String
        if (hp.startsWith("[")) {
            val end = hp.indexOf(']')
            if (end < 0) return null
            host = hp.substring(1, end)
            portStr = hp.substring(end + 1).removePrefix(":")
        } else {
            val i = hp.lastIndexOf(':')
            if (i < 0) return null
            host = hp.substring(0, i)
            portStr = hp.substring(i + 1)
        }
        val port = portStr.toIntOrNull() ?: return null
        val q = HashMap<String, String>()
        for (kv in queryRaw.split('&')) {
            if (kv.isEmpty()) continue
            q[pdec(kv.substringBefore('=')).lowercase()] = pdec(kv.substringAfter('=', ""))
        }
        return Parts(pdec(user), host, port, q, pdec(fragRaw))
    }

    private fun hostPortError(host: String, port: Int): String? {
        if (host.isEmpty() || host.any { it.isWhitespace() }) return "pr_host"
        if (port < 1 || port > 65535) return "pr_port"
        return null
    }

    private fun profile(name: String, proto: String, host: String, port: Int, raw: String): Profile =
        Profile(
            UUID.randomUUID().toString(),
            if (name.isBlank()) host + ":" + port else name,
            "uri", proto, host, port, raw
        )

    fun parseLink(line: String): ParseResult {
        val s = line.trim()
        val scheme = s.substringBefore("://", "").lowercase()
        if (scheme.isEmpty()) return ParseResult.Err("pr_not_config")
        return when (scheme) {
            "vless", "trojan" -> parseVlessTrojan(s, scheme)
            "vmess" -> parseVmess(s)
            "ss" -> parseSs(s)
            "socks", "socks5" -> parseSocks(s)
            else -> ParseResult.Err("pr_scheme", scheme.take(12))
        }
    }

    private fun parseVlessTrojan(s: String, scheme: String): ParseResult {
        val u = splitUri(s) ?: return ParseResult.Err("pr_uri")
        val he = hostPortError(u.host, u.port)
        if (he != null) return ParseResult.Err(he)
        if (scheme == "vless") {
            if (!UUID_RE.matches(u.user)) return ParseResult.Err("pr_uuid")
            val enc = u.query["encryption"]
            if (enc != null && enc != "none") return ParseResult.Err("pr_param", "encryption")
        } else if (u.user.isEmpty()) {
            return ParseResult.Err("pr_param", "password")
        }
        val type = (u.query["type"] ?: "tcp").lowercase()
        val sec = (u.query["security"] ?: (if (scheme == "trojan") "tls" else "none")).lowercase()
        if (type !in TRANSPORTS) return ParseResult.Err("pr_transport", type.take(16))
        if (sec !in SECURITIES) return ParseResult.Err("pr_security", sec.take(16))
        if (sec == "reality" && u.query["pbk"].isNullOrEmpty()) return ParseResult.Err("pr_param", "pbk")
        return ParseResult.Ok(profile(u.fragment, scheme, u.host, u.port, s))
    }

    private fun parseVmess(s: String): ParseResult {
        val body = b64(s.substringAfter("://").substringBefore('#')) ?: return ParseResult.Err("pr_uri")
        val j = try {
            JSONObject(body)
        } catch (e: Exception) {
            return ParseResult.Err("pr_uri")
        }
        val host = j.optString("add").trim()
        val port = j.optString("port").trim().toIntOrNull() ?: -1
        val he = hostPortError(host, port)
        if (he != null) return ParseResult.Err(he)
        if (j.optString("id").isBlank()) return ParseResult.Err("pr_param", "id")
        val net = j.optString("net", "tcp").ifBlank { "tcp" }.lowercase()
        if (net !in TRANSPORTS) return ParseResult.Err("pr_transport", net.take(16))
        return ParseResult.Ok(profile(j.optString("ps"), "vmess", host, port, s))
    }

    private fun parseSs(s: String): ParseResult {
        val after = s.substringAfter("://")
        val frag = pdec(after.substringAfter('#', ""))
        val main = after.substringBefore('#')
        val core = main.substringBefore('?').trimEnd('/')
        val query = main.substringAfter('?', "")
        if (query.contains("plugin", ignoreCase = true)) return ParseResult.Err("pr_param", "plugin")
        val cred: String
        val hp: String
        if (core.contains('@')) {
            val ui = core.substringBeforeLast('@')
            hp = core.substringAfterLast('@')
            cred = if (ui.contains(':')) pdec(ui) else (b64(ui) ?: return ParseResult.Err("pr_uri"))
        } else {
            val d = b64(core) ?: return ParseResult.Err("pr_uri")
            if (!d.contains('@')) return ParseResult.Err("pr_uri")
            cred = d.substringBeforeLast('@')
            hp = d.substringAfterLast('@')
        }
        if (!cred.contains(':')) return ParseResult.Err("pr_uri")
        val method = cred.substringBefore(':')
        if (method !in CIPHERS) return ParseResult.Err("pr_cipher", method.take(32))
        val host: String
        val portStr: String
        if (hp.startsWith("[")) {
            val e = hp.indexOf(']')
            if (e < 0) return ParseResult.Err("pr_uri")
            host = hp.substring(1, e)
            portStr = hp.substring(e + 1).removePrefix(":")
        } else {
            val i = hp.lastIndexOf(':')
            if (i < 0) return ParseResult.Err("pr_uri")
            host = hp.substring(0, i)
            portStr = hp.substring(i + 1)
        }
        val port = portStr.toIntOrNull() ?: -1
        val he = hostPortError(host, port)
        if (he != null) return ParseResult.Err(he)
        return ParseResult.Ok(profile(frag, "ss", host, port, s))
    }

    private fun parseSocks(s: String): ParseResult {
        val u = splitUri(s) ?: return ParseResult.Err("pr_uri")
        val he = hostPortError(u.host, u.port)
        if (he != null) return ParseResult.Err(he)
        return ParseResult.Ok(profile(u.fragment, "socks", u.host, u.port, s))
    }

    fun parseJson(text: String): ParseResult {
        val j = try {
            JSONObject(text)
        } catch (e: Exception) {
            return ParseResult.Err("pr_json")
        }
        val outs: JSONArray = j.optJSONArray("outbounds") ?: return ParseResult.Err("pr_no_outbound")
        for (i in 0 until outs.length()) {
            val o = outs.optJSONObject(i) ?: continue
            val proto = o.optString("protocol", o.optString("type", "")).lowercase()
            if (proto.isEmpty() || proto in SKIP) continue
            var host = o.optString("server", "")
            var port = o.optInt("server_port", 0)
            val settings = o.optJSONObject("settings")
            if (settings != null) {
                val node = settings.optJSONArray("vnext")?.optJSONObject(0)
                    ?: settings.optJSONArray("servers")?.optJSONObject(0)
                if (node != null) {
                    host = node.optString("address", host)
                    port = node.optInt("port", port)
                }
            }
            val fmt = if (o.has("type")) "singbox-json" else "xray-json"
            val name = j.optString("remarks", "").ifBlank { o.optString("tag", "") }
                .ifBlank { proto.uppercase() + " JSON" }
            return ParseResult.Ok(Profile(UUID.randomUUID().toString(), name, fmt, proto, host, port, text))
        }
        return ParseResult.Err("pr_no_outbound")
    }

    // Short label such as "VLESS · TLS". Never contains secrets.
    fun badge(p: Profile): String {
        val proto = p.protocol.uppercase()
        val extra = try {
            when {
                p.format == "uri" && (p.protocol == "vless" || p.protocol == "trojan") -> {
                    val u = splitUri(p.raw)
                    if (u == null) {
                        ""
                    } else {
                        val s = (u.query["security"] ?: (if (p.protocol == "trojan") "tls" else "none")).lowercase()
                        val t = (u.query["type"] ?: "tcp").lowercase()
                        if (s != "none") s.uppercase() else if (t != "tcp") t.uppercase() else ""
                    }
                }
                p.format == "uri" && p.protocol == "vmess" -> {
                    val j = JSONObject(b64(p.raw.substringAfter("://").substringBefore('#')) ?: "{}")
                    if (j.optString("tls") == "tls") "TLS" else j.optString("net", "").uppercase()
                }
                else -> ""
            }
        } catch (e: Exception) {
            ""
        }
        return if (extra.isEmpty()) proto else proto + " · " + extra
    }

    fun parseText(text: String): List<ParseResult> {
        val t = text.trim()
        if (t.isEmpty()) return emptyList()
        if (t.startsWith("{")) return listOf(parseJson(t))
        return t.split(Regex("[\\r\\n]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { parseLink(it) }
    }

    fun parseSubscriptionBody(body: String): List<ParseResult> {
        val t = body.trim()
        if (t.contains("://") || t.startsWith("{")) return parseText(t)
        val d = b64(t) ?: return emptyList()
        return parseText(d)
    }
}
