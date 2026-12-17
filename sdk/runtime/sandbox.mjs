/**
 * Anima QuickJS WASM Sandbox (`quickjs-emscripten`)
 *
 * Boots compiled `dist/*.mjs` bundles in an isolated QuickJS VM with ZERO
 * Node.js or browser globals (`fetch`, `URL`, `Buffer`, `process`, `atob`,
 * `btoa`, `TextEncoder`, `WebAssembly`, etc.). All I/O flows exclusively
 * through `globalThis.AnimaHost` (`apiVersion = 1`).
 */

import fs from "node:fs";
import { getQuickJS } from "quickjs-emscripten";

let runtimePromise = null;
const moduleRegistry = new Map();
let moduleSeq = 0;

async function getSharedRuntime() {
  if (!runtimePromise) {
    runtimePromise = getQuickJS().then((QuickJS) => {
      const runtime = QuickJS.newRuntime();
      runtime.setMemoryLimit(256 * 1024 * 1024);
      runtime.setMaxStackSize(2 * 1024 * 1024);
      runtime.setModuleLoader((reqName) => {
        const src = moduleRegistry.get(reqName);
        if (src !== undefined) return src;
        throw new Error(`QuickJS sandbox forbids external module imports: "${reqName}"`);
      });
      return runtime;
    });
  }
  return runtimePromise;
}

function drainPendingJobs(runtime) {
  for (let i = 0; i < 4096; i += 1) {
    const res = runtime.executePendingJobs(1);
    if (res.error) {
      const dumped = res.error.context.dump(res.error);
      res.error.dispose();
      throw new Error(`QuickJS pending job failed: ${JSON.stringify(dumped)}`);
    }
    if (res.value === 0) break;
  }
}

function injectHostBridge(vm, runtime, host, activeSinks, pendingDeferreds) {
  const makeSyncFn = (name, fn) =>
    vm.newFunction(name, (...handles) => {
      const args = handles.map((h) => vm.dump(h));
      const result = fn(...args);
      if (result === undefined) return vm.undefined;
      return vm.newString(JSON.stringify(result));
    });

  const makeAsyncFn = (name, fn) =>
    vm.newFunction(name, (...handles) => {
      const args = handles.map((h) => vm.dump(h));
      const deferred = vm.newPromise();
      pendingDeferreds.add(deferred);

      Promise.resolve()
        .then(() => fn(...args))
        .then(
          (val) => {
            if (!pendingDeferreds.delete(deferred) || !vm.alive) return;
            try {
              const handle = val === undefined ? vm.undefined : vm.newString(JSON.stringify(val));
              deferred.resolve(handle);
              if (handle !== vm.undefined) handle.dispose();
              deferred.dispose();
              drainPendingJobs(runtime);
            } catch {
              // VM disposed while async call was in flight
            }
          },
          (err) => {
            if (!pendingDeferreds.delete(deferred) || !vm.alive) return;
            try {
              const errHandle = vm.newError(err instanceof Error ? err.message : String(err));
              deferred.reject(errHandle);
              errHandle.dispose();
              deferred.dispose();
              drainPendingJobs(runtime);
            } catch {
              // VM disposed
            }
          }
        );

      return deferred.handle;
    });

  const bridgeFns = {
    __anima_caps: makeSyncFn("__anima_caps", () => host.capabilities),
    __anima_http_request: makeAsyncFn("__anima_http_request", (url, optsJson) =>
      host.http.request(url, optsJson ? JSON.parse(optsJson) : {})
    ),
    __anima_crypto_aes_utf8: makeAsyncFn("__anima_crypto_aes_utf8", (c, k, iv, m) =>
      host.crypto.aesDecryptUtf8(c, k, iv, m || "AES-CBC")
    ),
    __anima_crypto_aes_b64: makeAsyncFn("__anima_crypto_aes_b64", (c, k, iv, m) =>
      host.crypto.aesDecryptBase64(c, k, iv, m || "AES-CBC")
    ),
    __anima_crypto_aes_enc_b64: makeAsyncFn("__anima_crypto_aes_enc_b64", (p, k, iv, m) =>
      host.crypto.aesEncryptBase64(p, k, iv, m || "AES-GCM")
    ),
    __anima_crypto_hash_utf8: makeAsyncFn("__anima_crypto_hash_utf8", (alg, input, enc) =>
      host.crypto.hashUtf8(alg, input, enc || "hex")
    ),
    __anima_crypto_hash_b64: makeAsyncFn("__anima_crypto_hash_b64", (alg, input, enc) =>
      host.crypto.hashBase64(alg, input, enc || "hex")
    ),
    __anima_crypto_hmac: makeAsyncFn("__anima_crypto_hmac", (sec, msg, enc) =>
      host.crypto.hmacSha256(sec, msg, enc || "hex")
    ),
    __anima_crypto_pbkdf2: makeAsyncFn("__anima_crypto_pbkdf2", (pw, salt, iter, len) =>
      host.crypto.pbkdf2Sha256Base64(pw, salt, iter, len)
    ),
    __anima_crypto_hkdf: makeAsyncFn("__anima_crypto_hkdf", (ikm, salt, info, len) =>
      host.crypto.hkdfSha256Base64(ikm, salt, info, len)
    ),
    __anima_crypto_b64_enc: makeSyncFn("__anima_crypto_b64_enc", (utf8) =>
      host.crypto.base64EncodeUtf8(utf8)
    ),
    __anima_crypto_b64_dec: makeSyncFn("__anima_crypto_b64_dec", (b64) =>
      host.crypto.base64DecodeToUtf8(b64)
    ),
    __anima_compress_gunzip: makeAsyncFn("__anima_compress_gunzip", (b64) =>
      host.compress.gunzipBase64ToUtf8(b64)
    ),
    __anima_compress_xor_gunzip: makeAsyncFn("__anima_compress_xor_gunzip", (b64, key) =>
      host.compress.xorAndGunzipToUtf8(b64, key)
    ),
    __anima_compress_inflate: makeAsyncFn("__anima_compress_inflate", (b64) =>
      host.compress.inflateBase64ToUtf8(b64)
    ),
    __anima_html_select: makeSyncFn("__anima_html_select", (html, sel) =>
      host.html.select(html, sel)
    ),
    __anima_html_select_one: makeSyncFn("__anima_html_select_one", (html, sel) =>
      host.html.selectOne(html, sel)
    ),
    __anima_cache_get: makeAsyncFn("__anima_cache_get", (key) => host.cache.get(key)),
    __anima_cache_get_entry: makeAsyncFn("__anima_cache_get_entry", (key) => host.cache.getEntry(key)),
    __anima_cache_set: makeAsyncFn("__anima_cache_set", (key, val, ttl, swr) =>
      host.cache.set(key, val, ttl, swr)
    ),
    __anima_cache_del: makeAsyncFn("__anima_cache_del", (key) => host.cache.delete(key)),
    __anima_mirrors_get: makeSyncFn("__anima_mirrors_get", (serviceId) =>
      host.mirrors ? host.mirrors.get(serviceId) : []
    ),
    __anima_webview_available: makeSyncFn("__anima_webview_available", () =>
      Boolean(host.webview && host.webview.available)
    ),
    __anima_webview_solve: makeAsyncFn("__anima_webview_solve", (url, optsJson) => {
      if (!host.webview || !host.webview.available) {
        return {
          ok: false,
          status: 0,
          url,
          userAgent: "",
          cookieHeader: "",
          cookies: {},
          error: "WebView unavailable",
        };
      }
      return host.webview.solveChallenge(url, optsJson ? JSON.parse(optsJson) : {});
    }),
    __anima_is_cancelled: makeSyncFn("__anima_is_cancelled", (token) =>
      Boolean(host.isCancelled && host.isCancelled(token))
    ),
    __anima_log: makeSyncFn("__anima_log", (level, msg, dataJson) => {
      host.log(level, msg, dataJson ? JSON.parse(dataJson) : undefined);
      return null;
    }),
    __anima_emit_sink: makeSyncFn("__anima_emit_sink", (sinkId, eventJson) => {
      const sink = activeSinks.get(sinkId);
      if (sink && typeof sink.emit === "function") {
        sink.emit(JSON.parse(eventJson));
      }
      return null;
    }),
  };

  for (const [name, fnHandle] of Object.entries(bridgeFns)) {
    vm.setProp(vm.global, name, fnHandle);
    fnHandle.dispose();
  }

  const bootstrap = `
    (function () {
      const parse = (raw) => (raw === undefined ? undefined : JSON.parse(raw));
      const parseAsync = (p) => Promise.resolve(p).then(parse);
      const webviewAvailable = parse(__anima_webview_available());
      globalThis.AnimaHost = {
        apiVersion: 1,
        capabilities: parse(__anima_caps()),
        http: {
          request: (url, opts) => parseAsync(__anima_http_request(String(url), opts ? JSON.stringify(opts) : ""))
        },
        crypto: {
          aesDecryptUtf8: (c, k, iv, m) => parseAsync(__anima_crypto_aes_utf8(c, k, iv, m || "AES-CBC")),
          aesDecryptBase64: (c, k, iv, m) => parseAsync(__anima_crypto_aes_b64(c, k, iv, m || "AES-CBC")),
          aesEncryptBase64: (p, k, iv, m) => parseAsync(__anima_crypto_aes_enc_b64(p, k, iv, m || "AES-GCM")),
          hashUtf8: (a, i, e) => parseAsync(__anima_crypto_hash_utf8(a, i, e || "hex")),
          hashBase64: (a, i, e) => parseAsync(__anima_crypto_hash_b64(a, i, e || "hex")),
          hmacSha256: (s, m, e) => parseAsync(__anima_crypto_hmac(s, m, e || "hex")),
          pbkdf2Sha256Base64: (p, s, it, l) => parseAsync(__anima_crypto_pbkdf2(p, s, it, l)),
          hkdfSha256Base64: (ikm, s, info, l) => parseAsync(__anima_crypto_hkdf(ikm, s || "", info || "", l)),
          base64EncodeUtf8: (u) => parse(__anima_crypto_b64_enc(String(u))),
          base64DecodeToUtf8: (b) => parse(__anima_crypto_b64_dec(String(b)))
        },
        compress: {
          gunzipBase64ToUtf8: (b) => parseAsync(__anima_compress_gunzip(String(b))),
          xorAndGunzipToUtf8: (b, k) => parseAsync(__anima_compress_xor_gunzip(String(b), String(k))),
          inflateBase64ToUtf8: (b) => parseAsync(__anima_compress_inflate(String(b)))
        },
        html: {
          select: (html, sel) => parse(__anima_html_select(String(html), String(sel))),
          selectOne: (html, sel) => parse(__anima_html_select_one(String(html), String(sel)))
        },
        cache: {
          get: (k) => parseAsync(__anima_cache_get(String(k))),
          getEntry: (k) => parseAsync(__anima_cache_get_entry(String(k))),
          set: (k, v, t, s) => parseAsync(__anima_cache_set(String(k), String(v), Number(t), Number(s || 0))),
          delete: (k) => parseAsync(__anima_cache_del(String(k)))
        },
        mirrors: {
          get: (id) => parse(__anima_mirrors_get(String(id)))
        },
        webview: webviewAvailable ? {
          available: true,
          solveChallenge: (u, o) => parseAsync(__anima_webview_solve(String(u), o ? JSON.stringify(o) : ""))
        } : undefined,
        isCancelled: (t) => parse(__anima_is_cancelled(t || "")),
        log: (lvl, msg, data) => { __anima_log(String(lvl), String(msg), data ? JSON.stringify(data) : ""); }
      };
    })();
  `;

  const res = vm.evalCode(bootstrap, "anima-host-bridge.js");
  if (res.error) {
    const err = vm.dump(res.error);
    res.error.dispose();
    throw new Error(`Failed to initialize AnimaHost in QuickJS: ${JSON.stringify(err)}`);
  }
  res.value.dispose();
}

export async function loadAddonInQuickJS(bundlePathOrCode, host, opts = {}) {
  const runtime = await getSharedRuntime();
  const vm = runtime.newContext();
  const activeSinks = new Map();
  const pendingDeferreds = new Set();
  let sinkCounter = 0;

  injectHostBridge(vm, runtime, host, activeSinks, pendingDeferreds);

  const code = opts.isRawCode ? bundlePathOrCode : fs.readFileSync(bundlePathOrCode, "utf8");
  const baseName = opts.moduleName || (opts.isRawCode ? "inline-addon.mjs" : bundlePathOrCode);
  const moduleKey = `anima-mod-${++moduleSeq}:${baseName}`;
  moduleRegistry.set(moduleKey, code);

  const entrySource = `
    import addon from ${JSON.stringify(moduleKey)};
    globalThis.__ANIMA_ADDON__ = addon;
  `;

  const evalRes = vm.evalCode(entrySource, "anima-loader.mjs", { type: "module" });
  moduleRegistry.delete(moduleKey);
  if (evalRes.error) {
    const err = vm.dump(evalRes.error);
    evalRes.error.dispose();
    vm.dispose();
    throw new Error(`QuickJS module load failed (${baseName}): ${JSON.stringify(err)}`);
  }
  evalRes.value.dispose();
  drainPendingJobs(runtime);

  const introspectRes = vm.evalCode(
    `JSON.stringify((() => {
      const a = globalThis.__ANIMA_ADDON__;
      if (!a || typeof a !== "object") return null;
      const methods = {};
      for (const m of [
        "getSettingsSchema", "getCatalogs", "getCatalog", "getCatalogBatch",
        "getSchedule", "getMeta", "resolveMappings", "getEpisodes",
        "getSkipMarkers", "resolveStreams", "resolveSubtitles"
      ]) {
        methods[m] = typeof a[m] === "function";
      }
      return {
        apiVersion: a.apiVersion,
        id: a.id,
        name: a.name,
        version: a.version,
        resources: Array.isArray(a.resources) ? a.resources : [],
        idPrefixes: Array.isArray(a.idPrefixes) ? a.idPrefixes : [],
        methods,
        catalogs: typeof a.getCatalogs === "function" ? a.getCatalogs() : undefined,
        settingsSchema: typeof a.getSettingsSchema === "function" ? a.getSettingsSchema() : undefined
      };
    })())`,
    "anima-introspect.js"
  );
  if (introspectRes.error) {
    const err = vm.dump(introspectRes.error);
    introspectRes.error.dispose();
    vm.dispose();
    throw new Error(`QuickJS introspection failed (${baseName}): ${JSON.stringify(err)}`);
  }
  const descriptor = JSON.parse(vm.dump(introspectRes.value));
  introspectRes.value.dispose();

  if (!descriptor) {
    vm.dispose();
    throw new Error(`Bundle "${baseName}" did not export a default AnimaAddon object`);
  }

  let callSeq = 0;

  async function call(methodName, arg) {
    if (!vm.alive) throw new Error(`QuickJS sandbox for "${descriptor.id}" has been disposed`);
    if (!descriptor.methods[methodName]) {
      throw new Error(`Addon "${descriptor.id}" does not implement ${methodName}()`);
    }

    let sinkId = null;
    let payloadArg = arg;
    if (arg && typeof arg === "object" && arg.sink && typeof arg.sink.emit === "function") {
      sinkId = `sink:${++sinkCounter}`;
      activeSinks.set(sinkId, arg.sink);
      const { sink: _stripped, ...rest } = arg;
      payloadArg = rest;
    }

    const callId = `call_${++callSeq}`;
    const argJson = payloadArg === undefined ? "undefined" : JSON.stringify(payloadArg);

    return new Promise((resolve, reject) => {
      const doneFn = vm.newFunction(`__anima_done_${callId}`, (okHandle, payloadHandle) => {
        const ok = vm.dump(okHandle);
        const payload = vm.dump(payloadHandle);
        if (sinkId) activeSinks.delete(sinkId);
        if (ok) {
          resolve(payload === "" ? undefined : JSON.parse(payload));
        } else {
          reject(new Error(payload || `QuickJS call ${descriptor.id}.${methodName} failed`));
        }
        return vm.undefined;
      });
      vm.setProp(vm.global, `__anima_done_${callId}`, doneFn);
      doneFn.dispose();

      const invokeCode = `
        (function () {
          const arg = ${argJson === "undefined" ? "undefined" : `JSON.parse(${JSON.stringify(argJson)})`};
          ${
            sinkId
              ? `if (arg && typeof arg === "object") { arg.sink = { emit: (ev) => __anima_emit_sink(${JSON.stringify(sinkId)}, JSON.stringify(ev)) }; }`
              : ""
          }
          Promise.resolve()
            .then(() => globalThis.__ANIMA_ADDON__[${JSON.stringify(methodName)}](arg))
            .then(
              (val) => {
                const cb = globalThis[${JSON.stringify(`__anima_done_${callId}`)}];
                delete globalThis[${JSON.stringify(`__anima_done_${callId}`)}];
                cb(true, val === undefined ? "" : JSON.stringify(val));
              },
              (err) => {
                const cb = globalThis[${JSON.stringify(`__anima_done_${callId}`)}];
                delete globalThis[${JSON.stringify(`__anima_done_${callId}`)}];
                const msg = err && typeof err === "object"
                  ? ((err.name ? err.name + ": " : "") + (err.message || String(err)) + (err.stack ? "\\n" + err.stack : ""))
                  : String(err);
                cb(false, msg);
              }
            );
        })();
      `;

      const exec = vm.evalCode(invokeCode, `anima-call-${methodName}.js`);
      if (exec.error) {
        if (sinkId) activeSinks.delete(sinkId);
        const err = vm.dump(exec.error);
        exec.error.dispose();
        reject(new Error(`QuickJS invoke error: ${JSON.stringify(err)}`));
        return;
      }
      exec.value.dispose();
      try {
        drainPendingJobs(runtime);
      } catch (err) {
        if (sinkId) activeSinks.delete(sinkId);
        reject(err);
      }
    });
  }

  function dispose() {
    activeSinks.clear();
    for (const deferred of pendingDeferreds) {
      pendingDeferreds.delete(deferred);
      try {
        if (vm.alive) {
          const errHandle = vm.newError("Sandbox disposed");
          deferred.reject(errHandle);
          errHandle.dispose();
        }
      } catch {
        // ignore if already settled/disposed
      }
      try {
        deferred.dispose();
      } catch {
        // ignore
      }
    }
    if (vm.alive) {
      try {
        drainPendingJobs(runtime);
      } catch {
        // ignore pending rejection during teardown
      }
      vm.dispose();
    }
  }

  return { descriptor, call, dispose };
}
