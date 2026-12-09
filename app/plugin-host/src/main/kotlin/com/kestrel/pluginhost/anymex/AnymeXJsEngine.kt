// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.anymex

import com.kestrel.pluginhost.nuvio.JsExecutionLane
import com.kestrel.pluginhost.nuvio.NuvioJsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class AnymeXSourceDescriptor(
    val id: String,
    val name: String,
    val lang: String = "en",
    val baseUrl: String = "",
    val apiUrl: String = "",
    val iconUrl: String? = null,
    val version: String = "1.0.0",
    val itemType: Int = 1, // 0 = Manga, 1 = Anime/Video, 2 = Novel
    val format: String = "MANGAYOMI", // "MANGAYOMI" or "SORA"
    val sourceCodeUrl: String,
    val isNsfw: Boolean = false
)

@Serializable
data class AnymeXMediaItem(
    val name: String,
    val link: String,
    val imageUrl: String? = null
)

@Serializable
data class AnymeXChapterItem(
    val name: String,
    val url: String,
    val dateUpload: String? = null,
    val scanlator: String? = null
)

@Serializable
data class AnymeXDetailResult(
    val name: String,
    val imageUrl: String? = null,
    val description: String? = null,
    val author: String? = null,
    val artist: String? = null,
    val status: Int = 0,
    val genre: List<String> = emptyList(),
    val chapters: List<AnymeXChapterItem> = emptyList()
)

@Serializable
data class AnymeXVideoItem(
    val url: String,
    val originalUrl: String = url,
    val quality: String = "Auto",
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<AnymeXSubtitleItem> = emptyList()
)

@Serializable
data class AnymeXSubtitleItem(
    val file: String,
    val label: String = "English"
)

@Serializable
data class AnymeXPageItem(
    val url: String,
    val headers: Map<String, String> = emptyMap()
)

/**
 * Dual-model AnymeX Extension Runtime Engine for Kestrel (:plugin-host) running on QuickJS.
 * - Model 1 (Sora): executes ES2022 async Sora JS modules (`searchResults`, `extractDetails`,
 *   `extractEpisodes`, `extractStreamUrl`) with full `fetchv2`, `soraFetch`, `fetch`, `cheerio`, `CryptoJS`.
 * - Model 2 (AnymeX / Mangayomi / Kegareta): executes full ES2022 `class DefaultExtension extends MProvider`
 *   scripts with native `async`/`await`, `Client`, Jsoup `Document`/`Element`, `SharedPreferences`,
 *   `getSourcePreferences()` defaults, `CryptoJS` AES/CBC/HMAC, and WAF WebView fallback.
 */
@Singleton
class AnymeXJsEngine @Inject constructor(
    private val nuvioJsEngine: NuvioJsEngine,
    private val json: Json
) {
    suspend fun getPopular(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        page: Int
    ): List<AnymeXMediaItem> = withContext(Dispatchers.IO) {
        if (descriptor.format.equals("SORA", ignoreCase = true)) {
            val queries = listOf("a", "one", "love", "2025")
            var lastErr: Throwable? = null
            for (q in queries) {
                val attempt = runCatching { search(descriptor, scriptCode, q, page) }
                attempt.onSuccess { items ->
                    if (items.isNotEmpty()) return@withContext items
                }.onFailure { lastErr = it }
            }
            if (lastErr != null) throw lastErr
            return@withContext emptyList()
        }
        val res = invokeMangayomiMethod(
            descriptor = descriptor,
            scriptCode = scriptCode,
            methodName = "getPopular",
            argsJson = JSONArray().put(page).toString(),
            lane = JsExecutionLane.INTERACTIVE
        )
        extractErrorIfFatal(res)?.let { throw IllegalStateException(it) }
        parseMediaList(res.opt("data"), descriptor.baseUrl)
    }

    suspend fun getLatest(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        page: Int
    ): List<AnymeXMediaItem> = withContext(Dispatchers.IO) {
        if (descriptor.format.equals("SORA", ignoreCase = true)) {
            return@withContext runCatching { search(descriptor, scriptCode, "new", page) }
                .getOrDefault(emptyList())
        }
        val res = invokeMangayomiMethod(
            descriptor = descriptor,
            scriptCode = scriptCode,
            methodName = "getLatestUpdates",
            argsJson = JSONArray().put(page).toString(),
            lane = JsExecutionLane.INTERACTIVE
        )
        if (res.has("unsupported") && res.optBoolean("unsupported", false)) {
            return@withContext emptyList()
        }
        val err = res.optString("error").trim()
        if (err.isNotBlank()) {
            val items = parseMediaList(res.opt("data"), descriptor.baseUrl)
            if (items.isNotEmpty()) return@withContext items
            return@withContext emptyList()
        }
        parseMediaList(res.opt("data"), descriptor.baseUrl)
    }

    suspend fun search(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        query: String,
        page: Int
    ): List<AnymeXMediaItem> = withContext(Dispatchers.IO) {
        if (descriptor.format.equals("SORA", ignoreCase = true)) {
            val res = invokeSoraMethod(
                descriptor = descriptor,
                scriptCode = scriptCode,
                fnName = "searchResults",
                argsJson = JSONArray().put(query).toString()
            )
            extractErrorIfFatal(res)?.let { throw IllegalStateException(it) }
            return@withContext parseSoraSearch(res.opt("data"), descriptor.baseUrl)
        }
        val args = JSONArray().put(query).put(page).put(JSONArray())
        val res = invokeMangayomiMethod(
            descriptor = descriptor,
            scriptCode = scriptCode,
            methodName = "search",
            argsJson = args.toString(),
            lane = JsExecutionLane.INTERACTIVE
        )
        extractErrorIfFatal(res)?.let { throw IllegalStateException(it) }
        parseMediaList(res.opt("data"), descriptor.baseUrl)
    }

    suspend fun getDetail(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        url: String
    ): AnymeXDetailResult = withContext(Dispatchers.IO) {
        if (descriptor.format.equals("SORA", ignoreCase = true)) {
            val detailRes = runCatching {
                invokeSoraMethod(descriptor, scriptCode, "extractDetails", JSONArray().put(url).toString())
            }.getOrNull()
            val epsRes = runCatching {
                invokeSoraMethod(descriptor, scriptCode, "extractEpisodes", JSONArray().put(url).toString())
            }.getOrNull()
            return@withContext parseSoraDetail(url, detailRes?.opt("data"), epsRes?.opt("data"), descriptor.baseUrl)
        }
        val res = invokeMangayomiMethod(
            descriptor = descriptor,
            scriptCode = scriptCode,
            methodName = "getDetail",
            argsJson = JSONArray().put(url).toString(),
            lane = JsExecutionLane.INTERACTIVE
        )
        extractErrorIfFatal(res)?.let { throw IllegalStateException(it) }
        parseDetail(res.opt("data"), url, descriptor.baseUrl)
    }

    suspend fun getVideoList(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        episodeUrl: String
    ): List<AnymeXVideoItem> = withContext(Dispatchers.IO) {
        if (descriptor.format.equals("SORA", ignoreCase = true)) {
            val res = invokeSoraMethod(
                descriptor = descriptor,
                scriptCode = scriptCode,
                fnName = "extractStreamUrl",
                argsJson = JSONArray().put(episodeUrl).toString()
            )
            extractErrorIfFatal(res)?.let { throw IllegalStateException(it) }
            return@withContext parseSoraStreams(res.opt("data"), descriptor.baseUrl)
        }
        val res = invokeMangayomiMethod(
            descriptor = descriptor,
            scriptCode = scriptCode,
            methodName = "getVideoList",
            argsJson = JSONArray().put(episodeUrl).toString(),
            lane = JsExecutionLane.INTERACTIVE
        )
        extractErrorIfFatal(res)?.let { throw IllegalStateException(it) }
        parseVideoList(res.opt("data"), descriptor.baseUrl)
    }

    suspend fun getPageList(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        chapterUrl: String
    ): List<AnymeXPageItem> = withContext(Dispatchers.IO) {
        val res = invokeMangayomiMethod(
            descriptor = descriptor,
            scriptCode = scriptCode,
            methodName = "getPageList",
            argsJson = JSONArray().put(chapterUrl).toString(),
            lane = JsExecutionLane.INTERACTIVE
        )
        extractErrorIfFatal(res)?.let { throw IllegalStateException(it) }
        parsePageList(res.opt("data"), descriptor.baseUrl)
    }

    suspend fun getHtmlContent(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        name: String,
        url: String
    ): String = withContext(Dispatchers.IO) {
        val res = invokeMangayomiMethod(
            descriptor = descriptor,
            scriptCode = scriptCode,
            methodName = "getHtmlContent",
            argsJson = JSONArray().put(name).put(url).toString(),
            lane = JsExecutionLane.INTERACTIVE
        )
        val raw = res.opt("data")?.takeIf { it != JSONObject.NULL }?.let { d ->
            when (d) {
                is String -> d
                else -> d.toString()
            }
        }.orEmpty()
        if (raw.isBlank() || raw == "null") {
            val err = res.optString("error").trim()
            if (err.isNotBlank()) throw IllegalStateException(err)
            return@withContext ""
        }
        val cleanedRes = runCatching {
            invokeMangayomiMethod(
                descriptor = descriptor,
                scriptCode = scriptCode,
                methodName = "cleanHtmlContent",
                argsJson = JSONArray().put(raw).toString(),
                lane = JsExecutionLane.INTERACTIVE
            )
        }.getOrNull()
        val cleaned = cleanedRes?.opt("data")?.takeIf { it != JSONObject.NULL }?.toString()
        if (!cleaned.isNullOrBlank() && cleaned != "null") cleaned else raw
    }

    private suspend fun invokeMangayomiMethod(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        methodName: String,
        argsJson: String,
        lane: JsExecutionLane
    ): JSONObject {
        val callScript = """
            (async function() {
              try {
                var args = $argsJson;
                var inst = globalThis.__resolveMangayomiExtension();
                if (!inst) {
                  __nuvioResult({ error: 'Could not instantiate AnymeX extension class (${descriptor.name})' });
                  return;
                }
                if (typeof inst.__initPrefs === 'function') {
                  try { inst.__initPrefs(); } catch (_pe) {}
                }
                if ('$methodName' === 'getLatestUpdates' && inst.supportsLatest === false) {
                  __nuvioResult({ data: { list: [], hasNextPage: false }, unsupported: true });
                  return;
                }
                var fn = inst['$methodName'];
                if (typeof fn !== 'function') {
                  __nuvioResult({ data: null, unsupported: true });
                  return;
                }
                var res = await fn.apply(inst, args);
                __nuvioResult({ data: res === undefined ? null : res });
              } catch (e) {
                var msg = (e && e.message) ? String(e.message) : String(e || 'Execution error');
                __nuvioResult({ error: msg });
              }
            })();
        """.trimIndent()

        return nuvioJsEngine.evaluateCustomScript(
            pluginId = descriptor.id,
            scraperId = "anymex_${descriptor.id}",
            setupScript = buildAnymeXSetupScript(descriptor),
            scriptCode = sanitizeScriptForQuickJs(scriptCode),
            callScript = callScript,
            timeoutMs = 30_000L,
            lane = lane
        )
    }

    private suspend fun invokeSoraMethod(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        fnName: String,
        argsJson: String
    ): JSONObject {
        val callScript = """
            (async function() {
              try {
                var args = $argsJson;
                var target = (typeof module !== 'undefined' && module.exports) ? module.exports : globalThis;
                var fn = globalThis['$fnName'] || target['$fnName'] || (target.default && target.default['$fnName']);
                if (typeof fn !== 'function') {
                  __nuvioResult({ data: [], unsupported: true });
                  return;
                }
                var res = await fn.apply(globalThis, args);
                if (typeof res === 'string') {
                  try {
                    var parsed = JSON.parse(res);
                    __nuvioResult({ data: parsed });
                    return;
                  } catch (_e) {}
                }
                __nuvioResult({ data: res === undefined ? [] : res });
              } catch (e) {
                var msg = (e && e.message) ? String(e.message) : String(e || 'Sora execution error');
                __nuvioResult({ error: msg });
              }
            })();
        """.trimIndent()

        return nuvioJsEngine.evaluateCustomScript(
            pluginId = descriptor.id,
            scraperId = "sora_${descriptor.id}",
            setupScript = buildAnymeXSetupScript(descriptor),
            scriptCode = sanitizeScriptForQuickJs(scriptCode),
            callScript = callScript,
            timeoutMs = 30_000L,
            lane = JsExecutionLane.INTERACTIVE
        )
    }

    private fun extractErrorIfFatal(res: JSONObject): String? {
        if (res.optBoolean("unsupported", false)) return null
        val err = res.optString("error").trim()
        if (err.isBlank()) return null
        val hasData = res.has("data") && !res.isNull("data")
        return if (!hasData) err else null
    }

    /**
     * Rewrites ES module top-level `export` statements into QuickJS classic script globals
     * without touching modern ES2022 syntax (`class`, `async`, `await`, `?.`, `??`, etc.).
     */
    private fun sanitizeScriptForQuickJs(raw: String): String = raw
        .replace(Regex("""^\s*import\s+[\s\S]*?from\s+['"][^'"]+['"]\s*;?\s*$""", RegexOption.MULTILINE), "")
        .replace(Regex("""^\s*export\s+default\s+class\s+""", RegexOption.MULTILINE), "globalThis.__kestrelExportClass = class ")
        .replace(Regex("""^\s*export\s+default\s+""", RegexOption.MULTILINE), "globalThis.__kestrelExportDefault = ")
        .replace(Regex("""^\s*export\s+(?=(?:async\s+)?(?:class|function|const|let|var)\b)""", RegexOption.MULTILINE), "")
        .replace(Regex("""^\s*export\s*\{[^}]*\}\s*;?\s*$""", RegexOption.MULTILINE), "")

    private fun buildAnymeXSetupScript(descriptor: AnymeXSourceDescriptor): String {
        val sourceObj = JSONObject()
            .put("id", descriptor.id)
            .put("name", descriptor.name)
            .put("lang", descriptor.lang)
            .put("baseUrl", descriptor.baseUrl)
            .put("apiUrl", descriptor.apiUrl)
            .put("itemType", descriptor.itemType)
            .toString()

        return """
            (function(global) {
              var __source = $sourceObj;
              global.__kestrelSource = __source;
              global.module = global.module || { exports: {} };
              global.exports = global.module.exports;

              var __prefsStore = Object.assign({}, global.SCRAPER_SETTINGS || {});
              var __prefsInitialized = false;

              function __seedPrefsFromExtension(inst) {
                if (__prefsInitialized || !inst) return;
                __prefsInitialized = true;
                if (typeof inst.getSourcePreferences !== 'function') return;
                try {
                  var prefs = inst.getSourcePreferences();
                  if (!Array.isArray(prefs)) return;
                  for (var i = 0; i < prefs.length; i++) {
                    var p = prefs[i];
                    if (!p || !p.key) continue;
                    var k = String(p.key);
                    if (Object.prototype.hasOwnProperty.call(__prefsStore, k)) continue;
                    if (p.editTextPreference && p.editTextPreference.value !== undefined) {
                      __prefsStore[k] = p.editTextPreference.value;
                    } else if (p.listPreference && Array.isArray(p.listPreference.entryValues)) {
                      var idx = Number(p.listPreference.valueIndex || 0);
                      if (idx >= 0 && idx < p.listPreference.entryValues.length) {
                        __prefsStore[k] = p.listPreference.entryValues[idx];
                      } else if (p.listPreference.entryValues.length > 0) {
                        __prefsStore[k] = p.listPreference.entryValues[0];
                      }
                    } else if (p.multiSelectListPreference && Array.isArray(p.multiSelectListPreference.values)) {
                      __prefsStore[k] = p.multiSelectListPreference.values.slice();
                    } else if (p.checkBoxPreference && p.checkBoxPreference.value !== undefined) {
                      __prefsStore[k] = Boolean(p.checkBoxPreference.value);
                    } else if (p.switchPreferenceCompat && p.switchPreferenceCompat.value !== undefined) {
                      __prefsStore[k] = Boolean(p.switchPreferenceCompat.value);
                    }
                  }
                } catch (_e) {}
              }

              class SharedPreferences {
                get(key, defaultValue) {
                  var k = String(key || '');
                  if (Object.prototype.hasOwnProperty.call(__prefsStore, k)) {
                    var v = __prefsStore[k];
                    return (v === undefined || v === null) ? (defaultValue !== undefined ? defaultValue : '') : v;
                  }
                  if (defaultValue !== undefined) return defaultValue;
                  if (k.toLowerCase().indexOf('override_base_url') !== -1) return '';
                  if (k.toLowerCase().indexOf('baseurl') !== -1) return __source.baseUrl || '';
                  return '';
                }
                getString(key, defaultValue) {
                  var v = this.get(key, defaultValue);
                  return (v === undefined || v === null) ? '' : String(v);
                }
                getBoolean(key, defaultValue) {
                  var v = this.get(key, defaultValue);
                  if (typeof v === 'boolean') return v;
                  if (v === 'true') return true;
                  if (v === 'false') return false;
                  return Boolean(defaultValue);
                }
                getInt(key, defaultValue) {
                  var n = Number(this.get(key, defaultValue));
                  return isNaN(n) ? Number(defaultValue || 0) : n;
                }
                getStringSet(key, defaultValue) {
                  var v = this.get(key, defaultValue);
                  return Array.isArray(v) ? v : (defaultValue || []);
                }
                set(key, value) { __prefsStore[String(key)] = value; }
                putString(key, value) { __prefsStore[String(key)] = String(value); }
              }
              global.SharedPreferences = SharedPreferences;

              class MProvider {
                get source() { return __source; }
                set source(v) { __source = v; }
                get supportsLatest() { return true; }
                get headers() { return {}; }
                getHeaders(url) { return this.headers || {}; }
                getPreference(key) { return new SharedPreferences().get(key); }
                getSourcePreferences() { return []; }
                __initPrefs() { __seedPrefsFromExtension(this); }
              }
              global.MProvider = MProvider;

              function __resolveTargetUrl(rawUrl) {
                var u = String(rawUrl || '').trim();
                if (!u) return '';
                if (/^https?:\/\//i.test(u)) return u;
                if (u.indexOf('//') === 0) return 'https:' + u;
                var base = String(__source.baseUrl || __source.apiUrl || '').trim().replace(/\/+$/, '');
                if (!base) return u;
                return base + '/' + u.replace(/^\/+/, '');
              }

              async function __anyRequest(method, rawUrl, headersArg, bodyArg) {
                var targetUrl = __resolveTargetUrl(rawUrl);
                var reqHeaders = {};
                if (headersArg && typeof headersArg === 'object') {
                  for (var hk in headersArg) {
                    if (Object.prototype.hasOwnProperty.call(headersArg, hk) && headersArg[hk] !== undefined && headersArg[hk] !== null) {
                      reqHeaders[hk] = String(headersArg[hk]);
                    }
                  }
                }
                var hasUa = false, hasRef = false;
                for (var k in reqHeaders) {
                  var low = k.toLowerCase();
                  if (low === 'user-agent') hasUa = true;
                  if (low === 'referer') hasRef = true;
                }
                if (!hasUa) {
                  reqHeaders['User-Agent'] = ${JSONObject.quote(DEFAULT_UA)};
                }
                if (!hasRef && __source.baseUrl) {
                  reqHeaders['Referer'] = String(__source.baseUrl).replace(/\/+$/, '') + '/';
                }
                var opts = {
                  method: String(method || 'GET').toUpperCase(),
                  headers: reqHeaders
                };
                if (bodyArg !== undefined && bodyArg !== null && opts.method !== 'GET' && opts.method !== 'HEAD') {
                  if (typeof bodyArg === 'string') {
                    opts.body = bodyArg;
                  } else if (typeof bodyArg === 'object') {
                    var ct = '';
                    for (var ck in reqHeaders) {
                      if (ck.toLowerCase() === 'content-type') ct = reqHeaders[ck].toLowerCase();
                    }
                    if (ct.indexOf('application/x-www-form-urlencoded') !== -1) {
                      var pairs = [];
                      for (var bk in bodyArg) {
                        if (Object.prototype.hasOwnProperty.call(bodyArg, bk)) {
                          pairs.push(encodeURIComponent(bk) + '=' + encodeURIComponent(String(bodyArg[bk])));
                        }
                      }
                      opts.body = pairs.join('&');
                    } else {
                      opts.body = JSON.stringify(bodyArg);
                      if (!ct) reqHeaders['Content-Type'] = 'application/json';
                    }
                  }
                }

                var resp = await global.fetch(targetUrl, opts);
                var status = Number((resp && resp.status) || 0);
                var bodyStr = '';
                try { bodyStr = resp ? await resp.text() : ''; } catch (_te) { bodyStr = ''; }

                var looksCf = (status === 403 || status === 503 || status === 429) ||
                  (bodyStr && (bodyStr.indexOf('Just a moment...') !== -1 || bodyStr.indexOf('cf-browser-verification') !== -1));
                if (looksCf && opts.method === 'GET') {
                  try {
                    var cfResp = await global.fetch(targetUrl, Object.assign({}, opts, { browser: true }));
                    if (cfResp && Number(cfResp.status || 0) > 0) {
                      var cfBody = await cfResp.text();
                      if (cfBody && cfBody.length > 0 && cfBody.indexOf('cf-browser-verification') === -1) {
                        resp = cfResp;
                        status = Number(cfResp.status || 200);
                        bodyStr = cfBody;
                      }
                    }
                  } catch (_cfErr) {}
                }

                var hdrMap = {};
                if (resp && resp.headers && typeof resp.headers.forEach === 'function') {
                  try {
                    resp.headers.forEach(function(val, key) { hdrMap[key] = val; });
                  } catch (_he) {}
                } else if (resp && resp.headers && typeof resp.headers === 'object') {
                  hdrMap = resp.headers;
                }
                return {
                  statusCode: status,
                  status: status,
                  ok: status >= 200 && status < 300,
                  body: bodyStr,
                  url: String((resp && resp.url) || targetUrl),
                  headers: hdrMap,
                  request: { url: String((resp && resp.url) || targetUrl) },
                  text: function() { return bodyStr; },
                  json: function() { try { return JSON.parse(bodyStr); } catch (_je) { return {}; } }
                };
              }

              class Client {
                constructor(source) {
                  this._source = source || __source;
                  this._baseUrl = (this._source && this._source.baseUrl) || __source.baseUrl || '';
                }
                get(url, headers) { return __anyRequest('GET', url, headers || {}, null); }
                post(url, headers, body) { return __anyRequest('POST', url, headers || {}, body); }
                put(url, headers, body) { return __anyRequest('PUT', url, headers || {}, body); }
                delete(url, headers, body) { return __anyRequest('DELETE', url, headers || {}, body); }
                head(url, headers) { return __anyRequest('HEAD', url, headers || {}, null); }
              }
              global.Client = Client;

              global.fetchv2 = function(url, headers, method, body) {
                return __anyRequest(method || 'GET', url, headers || {}, body);
              };
              global.soraFetch = function(url, options) {
                options = options || {};
                return __anyRequest(options.method || 'GET', url, options.headers || {}, options.body || null);
              };

              var __PLACEHOLDER_RE = /(blank\.gif|loading\.gif|placeholder|1x1|data:image\/svg\+xml)/i;
              function __pickBestImgAttr(attrs) {
                if (!attrs) return '';
                var keys = ['data-src', 'data-lazy-src', 'data-original', 'data-cfsrc', 'data-url', 'src', 'poster'];
                for (var i = 0; i < keys.length; i++) {
                  var v = attrs[keys[i]];
                  if (v && String(v).trim() && !__PLACEHOLDER_RE.test(String(v))) {
                    return String(v).trim();
                  }
                }
                var srcset = attrs['data-srcset'] || attrs['srcset'];
                if (srcset) {
                  var first = String(srcset).split(',')[0].trim().split(/\s+/)[0];
                  if (first && !__PLACEHOLDER_RE.test(first)) return first;
                }
                return String(attrs['src'] || '').trim();
              }

              function __wrapDomNode(raw, docId) {
                if (!raw || typeof raw !== 'object') return null;
                var attrs = raw.attrs || {};
                var nodeId = Number(raw.nodeId || -1);
                var _innerCache = null;
                var _outerCache = null;
                return {
                  _nodeId: nodeId,
                  _docId: docId,
                  tagName: String(raw.tagName || ''),
                  get text() { return String(raw.text || ''); },
                  get ownText() { return String(raw.text || ''); },
                  get className() { return String(attrs['class'] || ''); },
                  get id() { return String(attrs['id'] || ''); },
                  get innerHtml() {
                    if (_innerCache === null) {
                      if (nodeId >= 0) {
                        var r = JSON.parse(__nuvioCall(JSON.stringify({ op: 'domReadHtml', nodeId: nodeId, outer: false })) || '{}');
                        _innerCache = String(r.html || '');
                      } else _innerCache = '';
                    }
                    return _innerCache;
                  },
                  get html() { return this.innerHtml; },
                  get outerHtml() {
                    if (_outerCache === null) {
                      if (nodeId >= 0) {
                        var r = JSON.parse(__nuvioCall(JSON.stringify({ op: 'domReadHtml', nodeId: nodeId, outer: true })) || '{}');
                        _outerCache = String(r.html || '');
                      } else _outerCache = '';
                    }
                    return _outerCache;
                  },
                  get getHref() { return String(attrs['href'] || attrs['data-href'] || '').trim(); },
                  get getSrc() { return __pickBestImgAttr(attrs); },
                  attr: function(name) {
                    var n = String(name || '');
                    if (Object.prototype.hasOwnProperty.call(attrs, n)) return String(attrs[n] || '');
                    var low = n.toLowerCase();
                    for (var ak in attrs) {
                      if (ak.toLowerCase() === low) return String(attrs[ak] || '');
                    }
                    return '';
                  },
                  hasAttr: function(name) {
                    var n = String(name || '');
                    if (Object.prototype.hasOwnProperty.call(attrs, n)) return true;
                    var low = n.toLowerCase();
                    for (var ak in attrs) {
                      if (ak.toLowerCase() === low) return true;
                    }
                    return false;
                  },
                  select: function(sel) {
                    if (nodeId < 0 || !sel) return [];
                    var list = JSON.parse(__nuvioCall(JSON.stringify({
                      op: 'domSelect',
                      docId: docId,
                      selector: String(sel),
                      contextNodeIds: [nodeId]
                    })) || '[]');
                    var out = [];
                    for (var i = 0; i < list.length; i++) {
                      var w = __wrapDomNode(list[i], docId);
                      if (w) out.push(w);
                    }
                    return out;
                  },
                  selectFirst: function(sel) {
                    var arr = this.select(sel);
                    return arr.length > 0 ? arr[0] : null;
                  },
                  getElementsByTag: function(tag) { return this.select(String(tag || '')); },
                  getElementsByClass: function(cls) { return this.select('.' + String(cls || '').trim().replace(/\s+/g, '.')); },
                  getElementById: function(id) { return this.selectFirst('#' + String(id || '')); },
                  get children() {
                    if (nodeId < 0) return [];
                    var list = JSON.parse(__nuvioCall(JSON.stringify({ op: 'domTraverse', kind: 'children', nodeIds: [nodeId] })) || '[]');
                    var out = [];
                    for (var i = 0; i < list.length; i++) {
                      var w = __wrapDomNode(list[i], docId);
                      if (w) out.push(w);
                    }
                    return out;
                  },
                  get parent() {
                    if (nodeId < 0) return null;
                    var list = JSON.parse(__nuvioCall(JSON.stringify({ op: 'domTraverse', kind: 'parent', nodeIds: [nodeId] })) || '[]');
                    return list.length > 0 ? __wrapDomNode(list[0], docId) : null;
                  },
                  get nextElementSibling() {
                    if (nodeId < 0) return null;
                    var list = JSON.parse(__nuvioCall(JSON.stringify({ op: 'domTraverse', kind: 'next', nodeIds: [nodeId] })) || '[]');
                    return list.length > 0 ? __wrapDomNode(list[0], docId) : null;
                  },
                  get previousElementSibling() {
                    if (nodeId < 0) return null;
                    var list = JSON.parse(__nuvioCall(JSON.stringify({ op: 'domTraverse', kind: 'prev', nodeIds: [nodeId] })) || '[]');
                    return list.length > 0 ? __wrapDomNode(list[0], docId) : null;
                  }
                };
              }

              class Document {
                constructor(html) {
                  this._rawHtml = String(html || '');
                  var loaded = JSON.parse(__nuvioCall(JSON.stringify({ op: 'domLoad', html: this._rawHtml })) || '{}');
                  this._docId = Number(loaded.docId || 0);
                }
                get html() { return this._rawHtml; }
                get outerHtml() { return this._rawHtml; }
                get innerHtml() { return this._rawHtml; }
                get text() {
                  var res = JSON.parse(__nuvioCall(JSON.stringify({ op: 'htmlText', html: this._rawHtml })) || '{}');
                  return String(res.text || '');
                }
                get body() { return this.selectFirst('body'); }
                select(sel) {
                  if (!sel) return [];
                  var list = JSON.parse(__nuvioCall(JSON.stringify({
                    op: 'domSelect',
                    docId: this._docId,
                    selector: String(sel),
                    html: this._rawHtml
                  })) || '[]');
                  var out = [];
                  for (var i = 0; i < list.length; i++) {
                    var w = __wrapDomNode(list[i], this._docId);
                    if (w) out.push(w);
                  }
                  return out;
                }
                selectFirst(sel) {
                  var arr = this.select(sel);
                  return arr.length > 0 ? arr[0] : null;
                }
                getElementsByTag(tag) { return this.select(String(tag || '')); }
                getElementsByClass(cls) { return this.select('.' + String(cls || '').trim().replace(/\s+/g, '.')); }
                getElementById(id) { return this.selectFirst('#' + String(id || '')); }
                querySelector(sel) { return this.selectFirst(sel); }
                querySelectorAll(sel) { return this.select(sel); }
                attr() { return ''; }
              }
              global.Document = Document;

              class DOMParser {
                parseFromString(html, mime) { return new Document(html); }
              }
              global.DOMParser = DOMParser;

              global.substringAfter = function(s, d) {
                var str = String(s || '');
                var idx = str.indexOf(String(d));
                return idx === -1 ? str : str.slice(idx + String(d).length);
              };
              global.substringBefore = function(s, d) {
                var str = String(s || '');
                var idx = str.indexOf(String(d));
                return idx === -1 ? str : str.slice(0, idx);
              };
              global.substringBetween = function(s, a, b) {
                var str = String(s || '');
                var i = str.indexOf(String(a));
                if (i === -1) return '';
                var start = i + String(a).length;
                var j = str.indexOf(String(b), start);
                return j === -1 ? '' : str.slice(start, j);
              };

              global.__resolveMangayomiExtension = function() {
                if (global.__kestrelDefaultInstance) return global.__kestrelDefaultInstance;
                var inst = null;
                if (typeof DefaultExtension === 'function') {
                  inst = new DefaultExtension();
                } else if (typeof global.__kestrelExportClass === 'function') {
                  inst = new global.__kestrelExportClass();
                } else if (global.__kestrelExportDefault) {
                  var d = global.__kestrelExportDefault;
                  inst = (typeof d === 'function') ? new d() : d;
                } else if (global.module && global.module.exports) {
                  var m = global.module.exports;
                  if (typeof m === 'function') inst = new m();
                  else if (typeof m.DefaultExtension === 'function') inst = new m.DefaultExtension();
                  else if (m.default) inst = (typeof m.default === 'function') ? new m.default() : m.default;
                  else if (typeof m.getPopular === 'function' || typeof m.search === 'function') inst = m;
                }
                if (inst) {
                  if (!inst.source) inst.source = __source;
                  __seedPrefsFromExtension(inst);
                  global.__kestrelDefaultInstance = inst;
                }
                return inst;
              };
            })(globalThis);
        """.trimIndent()
    }

    private fun parseMediaList(dataAny: Any?, baseUrl: String): List<AnymeXMediaItem> {
        if (dataAny == null || dataAny == JSONObject.NULL) return emptyList()
        val parsed = runCatching { json.parseToJsonElement(dataAny.toString()) }.getOrNull()
            ?: return emptyList()
        val arr = when (parsed) {
            is JsonArray -> parsed
            is JsonObject -> (parsed["list"] as? JsonArray)
                ?: (parsed["items"] as? JsonArray)
                ?: (parsed["results"] as? JsonArray)
                ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        return arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val name = (obj.str("name") ?: obj.str("title"))?.trim()?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val rawLink = (obj.str("link") ?: obj.str("url") ?: obj.str("path"))?.trim()?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val rawImg = (obj.str("imageUrl") ?: obj.str("cover") ?: obj.str("poster") ?: obj.str("image"))
                ?.trim()?.takeIf { it.isNotBlank() }
            AnymeXMediaItem(
                name = name,
                link = resolveUrl(baseUrl, rawLink),
                imageUrl = rawImg?.let { resolveUrl(baseUrl, it) }
            )
        }
    }

    private fun parseSoraSearch(dataAny: Any?, baseUrl: String): List<AnymeXMediaItem> {
        if (dataAny == null || dataAny == JSONObject.NULL) return emptyList()
        val parsed = runCatching { json.parseToJsonElement(dataAny.toString()) }.getOrNull() ?: return emptyList()
        val arr = when (parsed) {
            is JsonArray -> parsed
            is JsonObject -> (parsed["results"] as? JsonArray) ?: (parsed["list"] as? JsonArray) ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        return arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val title = obj.str("title") ?: obj.str("name") ?: return@mapNotNull null
            val href = obj.str("href") ?: obj.str("url") ?: obj.str("link") ?: return@mapNotNull null
            val img = (obj.str("image") ?: obj.str("poster") ?: obj.str("imageUrl"))?.let { resolveUrl(baseUrl, it) }
            AnymeXMediaItem(name = title.trim(), link = resolveUrl(baseUrl, href.trim()), imageUrl = img)
        }
    }

    private fun parseDetail(dataAny: Any?, fallbackUrl: String, baseUrl: String): AnymeXDetailResult {
        if (dataAny == null || dataAny == JSONObject.NULL) return AnymeXDetailResult(name = fallbackUrl)
        val obj = runCatching { json.parseToJsonElement(dataAny.toString()) as? JsonObject }.getOrNull()
            ?: return AnymeXDetailResult(name = fallbackUrl)
        val chaptersArr = (obj["chapters"] as? JsonArray)
            ?: (obj["episodes"] as? JsonArray)
            ?: (obj["list"] as? JsonArray)
            ?: JsonArray(emptyList())
        val chapters = chaptersArr.mapNotNull { chEl ->
            val cObj = chEl as? JsonObject ?: return@mapNotNull null
            val cUrl = (cObj.str("url") ?: cObj.str("link") ?: cObj.str("href"))?.trim()?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            AnymeXChapterItem(
                name = (cObj.str("name") ?: cObj.str("title") ?: "Chapter").trim(),
                url = resolveUrl(baseUrl, cUrl),
                dateUpload = cObj.str("dateUpload") ?: (cObj["dateUpload"] as? JsonPrimitive)?.contentOrNull,
                scanlator = cObj.str("scanlator")
            )
        }
        val genreList = when (val g = obj["genre"]) {
            is JsonArray -> g.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotBlank) }
            is JsonPrimitive -> g.contentOrNull.orEmpty().split(',').map { it.trim() }.filter { it.isNotBlank() }
            else -> emptyList()
        }
        val rawImg = (obj.str("imageUrl") ?: obj.str("cover") ?: obj.str("poster"))?.trim()?.takeIf { it.isNotBlank() }
        return AnymeXDetailResult(
            name = (obj.str("name") ?: obj.str("title") ?: "Unknown").trim(),
            imageUrl = rawImg?.let { resolveUrl(baseUrl, it) },
            description = obj.str("description") ?: obj.str("synopsis"),
            author = obj.str("author"),
            artist = obj.str("artist"),
            status = (obj["status"] as? JsonPrimitive)?.intOrNull ?: 0,
            genre = genreList,
            chapters = chapters
        )
    }

    private fun parseSoraDetail(
        fallbackUrl: String,
        detailAny: Any?,
        epsAny: Any?,
        baseUrl: String
    ): AnymeXDetailResult {
        val detailsEl = detailAny?.takeIf { it != JSONObject.NULL }?.let {
            runCatching { json.parseToJsonElement(it.toString()) }.getOrNull()
        }
        val dObj = when (detailsEl) {
            is JsonArray -> detailsEl.firstOrNull() as? JsonObject
            is JsonObject -> detailsEl
            else -> null
        }
        val epsEl = epsAny?.takeIf { it != JSONObject.NULL }?.let {
            runCatching { json.parseToJsonElement(it.toString()) }.getOrNull()
        }
        val epsArr = when (epsEl) {
            is JsonArray -> epsEl
            is JsonObject -> (epsEl["episodes"] as? JsonArray) ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        val chapters = epsArr.mapIndexedNotNull { index, epEl ->
            val eo = epEl as? JsonObject ?: return@mapIndexedNotNull null
            val epHref = (eo.str("href") ?: eo.str("url") ?: eo.str("link"))?.trim() ?: return@mapIndexedNotNull null
            val num = (eo["number"] as? JsonPrimitive)?.contentOrNull ?: (index + 1).toString()
            val title = eo.str("title")?.takeIf { it.isNotBlank() } ?: "Episode $num"
            AnymeXChapterItem(name = title, url = resolveUrl(baseUrl, epHref))
        }
        val rawImg = dObj?.let { it.str("image") ?: it.str("poster") ?: it.str("imageUrl") }
        return AnymeXDetailResult(
            name = dObj?.str("title") ?: dObj?.str("name") ?: "Anime",
            imageUrl = rawImg?.let { resolveUrl(baseUrl, it) },
            description = dObj?.str("description") ?: dObj?.str("synopsis"),
            chapters = chapters
        )
    }

    private fun parseVideoList(dataAny: Any?, baseUrl: String): List<AnymeXVideoItem> {
        if (dataAny == null || dataAny == JSONObject.NULL) return emptyList()
        val parsed = runCatching { json.parseToJsonElement(dataAny.toString()) }.getOrNull() ?: return emptyList()
        val arr = when (parsed) {
            is JsonArray -> parsed
            is JsonObject -> (parsed["videos"] as? JsonArray) ?: (parsed["list"] as? JsonArray) ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val url = (o.str("url") ?: o.str("file") ?: o.str("src") ?: o.str("streamUrl"))?.trim()
                ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val headers = (o["headers"] as? JsonObject)?.mapNotNull { (k, v) ->
                (v as? JsonPrimitive)?.contentOrNull?.let { k to it }
            }?.toMap().orEmpty().ifEmpty {
                if (baseUrl.isNotBlank()) mapOf("Referer" to baseUrl) else emptyMap()
            }
            val subs = (o["subtitles"] as? JsonArray).orEmpty().mapNotNull { s ->
                val so = s as? JsonObject ?: return@mapNotNull null
                val f = so.str("file") ?: so.str("url") ?: return@mapNotNull null
                AnymeXSubtitleItem(file = f, label = so.str("label") ?: so.str("lang") ?: "Subtitle")
            }
            AnymeXVideoItem(
                url = url,
                originalUrl = o.str("originalUrl") ?: url,
                quality = o.str("quality") ?: o.str("label") ?: "Auto",
                headers = headers,
                subtitles = subs
            )
        }
    }

    private fun parseSoraStreams(dataAny: Any?, baseUrl: String): List<AnymeXVideoItem> {
        if (dataAny == null || dataAny == JSONObject.NULL) return emptyList()
        val raw = dataAny.toString().trim()
        if (raw.startsWith("http://") || raw.startsWith("https://")) {
            return listOf(AnymeXVideoItem(url = raw, quality = "Auto", headers = mapOf("Referer" to baseUrl)))
        }
        val parsed = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return emptyList()
        return when (parsed) {
            is JsonPrimitive -> parsed.contentOrNull?.takeIf { it.startsWith("http") }?.let {
                listOf(AnymeXVideoItem(url = it, quality = "Auto", headers = mapOf("Referer" to baseUrl)))
            }.orEmpty()
            is JsonObject -> {
                val streamsArr = parsed["streams"] as? JsonArray
                val subtitles = (parsed["subtitles"] as? JsonArray).orEmpty().mapNotNull { s ->
                    when (s) {
                        is JsonPrimitive -> s.contentOrNull?.let { AnymeXSubtitleItem(it, "Subtitle") }
                        is JsonObject -> (s.str("url") ?: s.str("file"))?.let {
                            AnymeXSubtitleItem(it, s.str("label") ?: s.str("lang") ?: "Subtitle")
                        }
                        else -> null
                    }
                }
                if (streamsArr != null) {
                    streamsArr.mapNotNull { s ->
                        val so = s as? JsonObject ?: return@mapNotNull null
                        val u = so.str("streamUrl") ?: so.str("url") ?: return@mapNotNull null
                        AnymeXVideoItem(
                            url = u,
                            quality = so.str("title") ?: so.str("quality") ?: "Auto",
                            headers = mapOf("Referer" to baseUrl),
                            subtitles = subtitles
                        )
                    }
                } else {
                    val u = parsed.str("stream") ?: parsed.str("streamUrl") ?: parsed.str("url")
                    if (!u.isNullOrBlank()) {
                        listOf(AnymeXVideoItem(url = u, quality = "Auto", headers = mapOf("Referer" to baseUrl), subtitles = subtitles))
                    } else emptyList()
                }
            }
            is JsonArray -> parsed.mapNotNull { el ->
                when (el) {
                    is JsonPrimitive -> el.contentOrNull?.takeIf { it.startsWith("http") }?.let {
                        AnymeXVideoItem(url = it, quality = "Auto", headers = mapOf("Referer" to baseUrl))
                    }
                    is JsonObject -> (el.str("streamUrl") ?: el.str("url"))?.let {
                        AnymeXVideoItem(url = it, quality = el.str("title") ?: el.str("quality") ?: "Auto", headers = mapOf("Referer" to baseUrl))
                    }
                    else -> null
                }
            }
        }
    }

    private fun parsePageList(dataAny: Any?, baseUrl: String): List<AnymeXPageItem> {
        if (dataAny == null || dataAny == JSONObject.NULL) return emptyList()
        val arr = runCatching {
            val el = json.parseToJsonElement(dataAny.toString())
            when (el) {
                is JsonArray -> el
                is JsonObject -> (el["list"] as? JsonArray) ?: (el["pages"] as? JsonArray) ?: JsonArray(emptyList())
                else -> JsonArray(emptyList())
            }
        }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { el ->
            when (el) {
                is JsonPrimitive -> el.contentOrNull?.takeIf { it.isNotBlank() }?.let {
                    AnymeXPageItem(
                        url = resolveUrl(baseUrl, it),
                        headers = if (baseUrl.isNotBlank()) mapOf("Referer" to baseUrl) else emptyMap()
                    )
                }
                is JsonObject -> {
                    val u = (el.str("url") ?: el.str("imageUrl") ?: el.str("src"))?.trim()?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    val headers = (el["headers"] as? JsonObject)?.mapNotNull { (k, v) ->
                        (v as? JsonPrimitive)?.contentOrNull?.let { k to it }
                    }?.toMap().orEmpty().ifEmpty {
                        if (baseUrl.isNotBlank()) mapOf("Referer" to baseUrl) else emptyMap()
                    }
                    AnymeXPageItem(url = resolveUrl(baseUrl, u), headers = headers)
                }
                else -> null
            }
        }
    }

    private fun resolveUrl(baseUrl: String, target: String): String {
        val clean = target.trim()
        if (clean.isBlank()) return ""
        if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) return clean
        if (clean.startsWith("//")) return "https:$clean"
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) return clean
        return "$cleanBase/${clean.trimStart('/')}"
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private companion object {
        const val DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}
