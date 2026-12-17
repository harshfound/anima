/**
 * Anima Local OTA Registry & QuickJS Inspector Server (Port 3000)
 *
 * Serves OTA artifacts (`manifest.json`, `mirrors.json`, `dist/*.mjs`) and
 * provides a lightweight live inspector backed by the real QuickJS WASM
 * orchestrator and header-only Media3 verifier.
 */

import fs from "node:fs";
import http from "node:http";
import path from "node:path";
import { loadMirrorRegistry, ROOT_DIR } from "./host.mjs";
import { createOrchestrator } from "./orchestrator.mjs";
import { verifyStreamPlayability, verifySubtitlePlayability } from "./verifier.mjs";

const PORT = Number(process.env.PORT) || 3000;
const HOST = "0.0.0.0";
const MANIFEST_PATH = path.join(ROOT_DIR, "manifest.json");
const DIST_DIR = path.join(ROOT_DIR, "dist");
const LOGOS_DIR = path.join(ROOT_DIR, "assets", "logos");
const LOGO_MIME = {
  ".png": "image/png",
  ".svg": "image/svg+xml",
  ".webp": "image/webp",
};

let orchestrator = null;

function getOrchestrator() {
  if (!orchestrator) orchestrator = createOrchestrator();
  return orchestrator;
}

function readManifest() {
  return JSON.parse(fs.readFileSync(MANIFEST_PATH, "utf8"));
}

function sendJson(res, status, data) {
  const body = JSON.stringify(data, null, 2);
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Access-Control-Allow-Origin": "*",
    "Cache-Control": "no-store",
  });
  res.end(body);
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let total = 0;
    req.on("data", (chunk) => {
      total += chunk.length;
      if (total > 1024 * 1024) {
        reject(new Error("Request body too large"));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on("end", () => {
      try {
        resolve(chunks.length ? JSON.parse(Buffer.concat(chunks).toString("utf8")) : {});
      } catch {
        reject(new Error("Invalid JSON body"));
      }
    });
    req.on("error", reject);
  });
}

function escapeHtml(value) {
  return String(value ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function renderHtml(manifest, mirrors) {
  const addonRows = manifest.addons
    .map((a) => {
      const tierColor =
        a.healthTier === "verified" ? "#34d399" : a.healthTier === "residential_only" ? "#fbbf24" : "#f87171";
      const initials = a.name
        .split(/\s+/)
        .map((w) => w[0] || "")
        .join("")
        .slice(0, 2)
        .toUpperCase();
      const iconHtml = a.logoPath
        ? `<img class="addon-logo" src="/${escapeHtml(a.logoPath)}" alt="${escapeHtml(a.name)} logo" width="36" height="36" />`
        : `<div class="addon-logo addon-logo-fallback" aria-label="${escapeHtml(a.name)}">${escapeHtml(initials)}</div>`;
      return `<tr>
        <td>
          <div class="addon-cell">
            ${iconHtml}
            <div class="addon-meta">
              <div class="addon-title"><strong>${escapeHtml(a.name)}</strong> <code>${escapeHtml(a.id)}</code></div>
              <div class="sub addon-desc">${escapeHtml(a.description || "")}</div>
            </div>
          </div>
        </td>
        <td><code>v${escapeHtml(a.version)}</code></td>
        <td>${a.resources.map((r) => `<span class="tag">${escapeHtml(r)}</span>`).join(" ")}</td>
        <td><span style="color:${tierColor};font-weight:600">${escapeHtml(a.healthTier)}</span></td>
        <td class="num">${(a.sizeBytes / 1024).toFixed(1)} KB</td>
        <td><a href="/${escapeHtml(a.bundlePath)}" target="_blank"><code>${escapeHtml(a.sha256.slice(0, 12))}</code></a></td>
      </tr>`;
    })
    .join("");

  const mirrorRows = Object.entries(mirrors.services)
    .map(
      ([id, m]) => `<tr>
        <td><strong>${id}</strong></td>
        <td><code>${m.primary}</code></td>
        <td>${m.fallbacks.length ? m.fallbacks.map((f) => `<code>${f}</code>`).join("<br>") : '<span class="sub">—</span>'}</td>
      </tr>`
    )
    .join("");

  return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>Anima v${manifest.version} — Composable QuickJS Anime Addon Platform</title>
  <style>
    :root { color-scheme: dark; --bg:#0b0d12; --panel:#131722; --line:#23293a; --text:#e6ebf5; --muted:#8e98ad; --accent:#60a5fa; }
    * { box-sizing: border-box; }
    body { margin:0; font:14px/1.5 ui-sans-serif,system-ui,-apple-system,sans-serif; background:var(--bg); color:var(--text); }
    .wrap { max-width: 1080px; margin: 0 auto; padding: 32px 20px 64px; }
    header { display:flex; justify-content:space-between; align-items:baseline; gap:16px; flex-wrap:wrap; border-bottom:1px solid var(--line); padding-bottom:18px; margin-bottom:28px; }
    h1 { margin:0; font-size:24px; letter-spacing:-0.02em; }
    h2 { margin:28px 0 12px; font-size:15px; text-transform:uppercase; letter-spacing:0.06em; color:var(--muted); }
    .links a { color:var(--accent); text-decoration:none; margin-left:14px; font-family:ui-monospace,monospace; font-size:13px; }
    .links a:hover { text-decoration:underline; }
    .panel { background:var(--panel); border:1px solid var(--line); border-radius:10px; overflow:hidden; }
    table { width:100%; border-collapse:collapse; }
    th, td { padding:10px 14px; text-align:left; border-bottom:1px solid var(--line); vertical-align:top; }
    th { font-size:12px; text-transform:uppercase; letter-spacing:0.05em; color:var(--muted); background:#0f131d; }
    tr:last-child td { border-bottom:none; }
    .num { text-align:right; font-variant-numeric:tabular-nums; white-space:nowrap; }
    .sub { color:var(--muted); font-size:12px; }
    .addon-cell { display:flex; align-items:flex-start; gap:12px; }
    .addon-logo { width:36px; height:36px; flex:0 0 36px; border-radius:8px; object-fit:cover; background:#090b10; border:1px solid var(--line); }
    .addon-logo-fallback { display:flex; align-items:center; justify-content:center; font-size:12px; font-weight:700; color:var(--accent); letter-spacing:0.04em; }
    .addon-meta { min-width:0; }
    .addon-title { display:flex; align-items:baseline; gap:8px; flex-wrap:wrap; }
    .addon-desc { margin-top:2px; line-height:1.4; max-width:440px; }
    code { font-family:ui-monospace,SFMono-Regular,Menlo,monospace; font-size:12.5px; color:#cbd5e1; }
    a { color:var(--accent); }
    .tag { display:inline-block; padding:1px 7px; border-radius:4px; background:#1c2333; border:1px solid #2b354d; font-size:11.5px; margin:1px 2px 1px 0; }
    .probe { padding:16px; display:flex; gap:10px; flex-wrap:wrap; align-items:center; }
    input, select, button { font:inherit; padding:8px 11px; border-radius:6px; border:1px solid var(--line); background:#0c1018; color:var(--text); }
    button { background:#2563eb; border-color:#2563eb; font-weight:600; cursor:pointer; }
    button.secondary { background:#1c2333; border-color:#2b354d; }
    button:disabled { opacity:0.55; cursor:wait; }
    pre { margin:0; padding:14px 16px; border-top:1px solid var(--line); background:#090b10; overflow:auto; max-height:460px; font:12.5px/1.45 ui-monospace,monospace; color:#cbd5e1; white-space:pre-wrap; word-break:break-word; }
  </style>
</head>
<body>
  <div class="wrap">
    <header>
      <div>
        <h1>Anima <code>v${manifest.version}</code></h1>
        <div class="sub">Composable QuickJS-Native Anime Addon Platform · Host API v${manifest.minHostApi} · ${manifest.addons.length} Verified Bundles</div>
      </div>
      <div class="links">
        <a href="/manifest.json">/manifest.json</a>
        <a href="/mirrors.json">/mirrors.json</a>
        <a href="/api/status">/api/status</a>
      </div>
    </header>

    <h2>Live QuickJS Sandbox Composition &amp; Media3 Probe</h2>
    <div class="panel">
      <div class="probe">
        <input id="cid" aria-label="Canonical anime ID" value="anilist:154587" placeholder="CanonicalId (e.g. anilist:154587)" style="width:168px" />
        <input id="ep" aria-label="Episode number" type="number" min="1" value="1" style="width:64px" />
        <select id="cat" aria-label="Audio category">
          <option value="all" selected>All (Sub + Dub)</option>
          <option value="sub">Sub</option>
          <option value="dub">Dub</option>
        </select>
        <label style="display:flex;align-items:center;gap:6px;font-size:13px;color:var(--muted)">
          <input id="withStreams" type="checkbox" checked /> Streams
        </label>
        <button id="runBtn">Compose in QuickJS</button>
        <button id="homeBtn" class="secondary">Home SWR</button>
        <button id="verifyBtn" class="secondary" disabled>Verify Top Stream</button>
      </div>
      <pre id="out">Ready. Click "Compose in QuickJS" to run cross-addon Catalog → Mappings → Meta → Filler → Streams + Subtitles + Skip inside QuickJS WASM.</pre>
    </div>

    <h2>OTA Addon Bundles (<code>manifest.json</code>)</h2>
    <div class="panel">
      <table>
        <thead>
          <tr><th>Addon</th><th>Version</th><th>Resources</th><th>Health Tier</th><th class="num">Size</th><th>SHA-256</th></tr>
        </thead>
        <tbody>${addonRows}</tbody>
      </table>
    </div>

    <h2>OTA Mirror Registry (<code>mirrors.json</code>)</h2>
    <div class="panel">
      <table>
        <thead><tr><th>Service</th><th>Primary</th><th>Fallbacks</th></tr></thead>
        <tbody>${mirrorRows}</tbody>
      </table>
    </div>
  </div>

  <script>
    const out = document.getElementById("out");
    const runBtn = document.getElementById("runBtn");
    const homeBtn = document.getElementById("homeBtn");
    const verifyBtn = document.getElementById("verifyBtn");
    let lastSources = [];

    function prettyJson(obj) {
      return JSON.stringify(obj, (k, v) => {
        if (k === "inlinePlaylist" && typeof v === "string" && v.length > 240) {
          return "[inline HLS playlist · " + v.length + " chars]";
        }
        return v;
      }, 2);
    }

    async function run(fn) {
      runBtn.disabled = homeBtn.disabled = verifyBtn.disabled = true;
      try { await fn(); } catch (e) { out.textContent = "Error: " + e.message; }
      finally {
        runBtn.disabled = homeBtn.disabled = false;
        verifyBtn.disabled = lastSources.length === 0;
      }
    }

    runBtn.onclick = () => run(async () => {
      const id = document.getElementById("cid").value.trim() || "anilist:154587";
      const ep = document.getElementById("ep").value || "1";
      const cat = document.getElementById("cat").value || "all";
      const streams = document.getElementById("withStreams").checked ? "1" : "0";
      out.textContent = "Running 12-addon QuickJS WASM composition for " + id + " (ep " + ep + ", " + cat + ")...";
      const res = await fetch("/api/compose?id=" + encodeURIComponent(id) + "&ep=" + encodeURIComponent(ep) + "&category=" + encodeURIComponent(cat) + "&streams=" + streams);
      const data = await res.json();
      lastSources = Array.isArray(data.playback?.sources) ? data.playback.sources : [];
      out.textContent = prettyJson(data);
    });

    homeBtn.onclick = () => run(async () => {
      out.textContent = "Loading batched AniList home rails inside QuickJS WASM...";
      const res = await fetch("/api/home");
      const data = await res.json();
      out.textContent = prettyJson(data);
    });

    verifyBtn.onclick = () => run(async () => {
      if (lastSources.length === 0) return;
      out.textContent = "Verifying real Media3 segment bytes with exact declared headers only...";
      // Verify the first playable candidate (reporting any datacenter-blocked candidates honestly)
      const attempts = [];
      for (const candidate of lastSources.slice(0, 4)) {
        const res = await fetch("/api/verify", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ source: candidate })
        });
        const verification = await res.json();
        attempts.push({ addonId: candidate.addonId, server: candidate.server, presentation: candidate.presentation, quality: candidate.quality, verification });
        if (verification.ok) break;
      }
      out.textContent = prettyJson({ verified: attempts.some((a) => a.verification.ok), attempts });
    });
  </script>
</body>
</html>`;
}

const server = http.createServer(async (req, res) => {
  const parsed = new URL(req.url || "/", `http://${req.headers.host || "localhost"}`);
  const pathname = parsed.pathname;

  if (req.method === "OPTIONS") {
    res.writeHead(204, {
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type",
    });
    res.end();
    return;
  }

  try {
    if (pathname === "/" || pathname === "/index.html") {
      const html = renderHtml(readManifest(), loadMirrorRegistry());
      res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
      res.end(html);
      return;
    }

    if (pathname === "/manifest.json") {
      sendJson(res, 200, readManifest());
      return;
    }

    if (pathname === "/mirrors.json") {
      sendJson(res, 200, loadMirrorRegistry(true));
      return;
    }

    if (pathname.startsWith("/dist/") && pathname.endsWith(".mjs")) {
      const fileName = path.basename(pathname);
      const filePath = path.join(DIST_DIR, fileName);
      if (!fs.existsSync(filePath)) {
        sendJson(res, 404, { error: `Bundle not found: ${fileName}` });
        return;
      }
      res.writeHead(200, {
        "Content-Type": "text/javascript; charset=utf-8",
        "Access-Control-Allow-Origin": "*",
      });
      res.end(fs.readFileSync(filePath, "utf8"));
      return;
    }

    if (pathname.startsWith("/assets/logos/")) {
      const fileName = path.basename(pathname);
      const ext = path.extname(fileName).toLowerCase();
      const mime = LOGO_MIME[ext];
      const filePath = path.resolve(LOGOS_DIR, fileName);
      if (!mime || !filePath.startsWith(path.resolve(LOGOS_DIR) + path.sep) || !fs.existsSync(filePath)) {
        sendJson(res, 404, { error: `Logo not found: ${fileName}` });
        return;
      }
      res.writeHead(200, {
        "Content-Type": mime,
        "Access-Control-Allow-Origin": "*",
        "Cache-Control": "public, max-age=3600",
      });
      res.end(fs.readFileSync(filePath));
      return;
    }

    if (pathname === "/api/status") {
      sendJson(res, 200, {
        status: "ok",
        manifest: readManifest(),
        mirrors: loadMirrorRegistry(),
      });
      return;
    }

    if (pathname === "/api/home") {
      const limit = Math.max(1, Math.min(20, Number(parsed.searchParams.get("limit")) || 6));
      const home = await getOrchestrator().loadHome({ limit });
      sendJson(res, 200, {
        addonId: home.addonId,
        cache: home.cache,
        elapsedMs: home.elapsedMs,
        rails: Object.fromEntries(
          Object.entries(home.rails).map(([k, v]) => [
            k,
            { count: v.items.length, titles: v.items.slice(0, 5).map((i) => `${i.title} (${i.id})`) },
          ])
        ),
        diagnostics: home.diagnostics,
      });
      return;
    }

    if (pathname === "/api/compose") {
      const id = parsed.searchParams.get("id") || "anilist:154587";
      const ep = Math.max(1, Number.parseInt(parsed.searchParams.get("ep") || "1", 10) || 1);
      const category = parsed.searchParams.get("category") || "all";
      const withStreams = parsed.searchParams.get("streams") !== "0";
      const addonsParam = parsed.searchParams.get("addons");
      const filterAddons = addonsParam
        ? addonsParam.split(",").map((s) => s.trim()).filter(Boolean)
        : ["animex", "gotaku", "reanime", "kickassanime", "anikoto"];

      const orch = getOrchestrator();
      const detail = await orch.composeAnimeDetail(id, { includeFillerTags: true });
      const fillerTaggedCount = (detail.episodes?.episodes || []).filter((e) => Boolean(e.fillerStatus)).length;
      const payload = {
        elapsedMs: detail.elapsedMs,
        metaAddonId: detail.metaAddonId,
        metaCache: detail.metaCache,
        logoUrl: detail.meta?.logoUrl || null,
        identity: detail.identity,
        ids: detail.ids,
        episodeSummary: {
          totalRegular: detail.episodes?.totalRegular ?? 0,
          totalSpecials: detail.episodes?.totalSpecials ?? 0,
          fillerTagged: fillerTaggedCount,
        },
        diagnostics: detail.diagnostics,
      };

      if (withStreams) {
        const playback = await orch.resolvePlayback(detail.identity, ep, {
          episodes: detail.episodes,
          addons: filterAddons,
          category,
        });
        payload.playback = {
          episode: playback.episode,
          ttfsMs: playback.ttfsMs,
          elapsedMs: playback.elapsedMs,
          perAddonTimings: playback.perAddonTimings,
          sourceCount: playback.sources.length,
          subtitleCount: playback.subtitles.length,
          nativeSubtitleCount: playback.subtitles.filter((s) => !s.isExternal).length,
          externalSubtitleCount: playback.subtitles.filter((s) => s.isExternal).length,
          skipMarkers: playback.skipMarkers,
          sources: playback.sources.slice(0, 12),
          subtitles: playback.subtitles.slice(0, 10),
          diagnostics: playback.diagnostics,
        };
      }

      sendJson(res, 200, payload);
      return;
    }

    if (pathname === "/api/verify" && req.method === "POST") {
      const body = await readJsonBody(req);
      if (body.source) {
        const result = await verifyStreamPlayability(body.source);
        sendJson(res, 200, result);
        return;
      }
      if (body.subtitle) {
        const result = await verifySubtitlePlayability(body.subtitle);
        sendJson(res, 200, result);
        return;
      }
      sendJson(res, 400, { error: "Provide `source` or `subtitle` in JSON body" });
      return;
    }

    sendJson(res, 404, { error: "Not found" });
  } catch (err) {
    sendJson(res, 500, { error: err instanceof Error ? err.message : String(err) });
  }
});

server.listen(PORT, HOST, () => {
  console.log(`Anima OTA & QuickJS Inspector listening on http://${HOST}:${PORT}`);
});

function shutdown() {
  if (orchestrator) orchestrator.dispose();
  server.close(() => process.exit(0));
}

process.on("SIGINT", shutdown);
process.on("SIGTERM", shutdown);
