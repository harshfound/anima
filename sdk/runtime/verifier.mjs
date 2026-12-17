/**
 * Anima Media3 + ass-media Strict Header-Only Verifier
 *
 * Proves a stream or subtitle track is genuinely playable on Android by sending
 * ONLY the exact `headers` declared by the addon — never injecting implicit
 * Referer, Origin, or User-Agent headers — and validating real media/subtitle bytes.
 */

import dns from "node:dns";
import net from "node:net";

// Prefer IPv4 in dual-stack containers where IPv6 routes may time out in undici
dns.setDefaultResultOrder?.("ipv4first");
net.setDefaultAutoSelectFamilyAttemptTimeout?.(1500);

async function fetchStrict(url, headers, timeoutMs = 10_000, extraHeaders = {}) {
  const startedAt = Date.now();
  if (typeof url === "string" && url.startsWith("data:")) {
    const comma = url.indexOf(",");
    if (comma > 0) {
      const meta = url.slice(5, comma);
      const payload = url.slice(comma + 1);
      const bytes = meta.includes(";base64")
        ? Buffer.from(payload, "base64")
        : Buffer.from(decodeURIComponent(payload), "utf8");
      return {
        ok: true,
        status: 200,
        url,
        contentType: meta.split(";")[0] || "application/vnd.apple.mpegurl",
        bytes,
        elapsedMs: Date.now() - startedAt,
      };
    }
  }
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(url, {
      method: "GET",
      headers: { ...(headers || {}), ...extraHeaders },
      redirect: "follow",
      signal: controller.signal,
    });
    const buf = Buffer.from(await res.arrayBuffer());
    return {
      ok: res.ok,
      status: res.status,
      url: res.url || url,
      contentType: res.headers.get("content-type") || "",
      bytes: buf,
      elapsedMs: Date.now() - startedAt,
    };
  } catch (err) {
    return {
      ok: false,
      status: 0,
      url,
      contentType: "",
      bytes: Buffer.alloc(0),
      elapsedMs: Date.now() - startedAt,
      error: err instanceof Error ? err.message : String(err),
    };
  } finally {
    clearTimeout(timer);
  }
}

function resolveHref(base, rel) {
  if (typeof rel === "string" && (rel.startsWith("data:") || /^https?:\/\//i.test(rel))) return rel;
  return new URL(rel, base).toString();
}

function detectSegmentFormat(buf, encrypted = false) {
  if (!buf || buf.length < 16) return null;
  if (buf[0] === 0x47 && (buf.length < 189 || buf[188] === 0x47)) return "mpeg-ts";
  const box = buf.subarray(4, 8).toString("ascii");
  if (box === "ftyp" || box === "styp" || box === "moof" || box === "moov" || box === "sidx") {
    return `fmp4:${box}`;
  }
  if (buf[0] === 0x1a && buf[1] === 0x45 && buf[2] === 0xdf && buf[3] === 0xa3) return "webm";
  // Some CDNs disguise MPEG-TS segments with a fake PNG/GIF header before 0x47 sync bytes
  for (let i = 0; i < Math.min(buf.length - 189, 512); i += 1) {
    if (buf[i] === 0x47 && buf[i + 188] === 0x47) return `mpeg-ts@offset:${i}`;
  }
  if (encrypted && buf.length >= 188 && buf.length % 16 === 0) return "aes-128-segment";
  return null;
}

function pickBestVariant(masterText, masterUrl) {
  const lines = masterText.replace(/\r\n/g, "\n").split("\n");
  const variants = [];
  for (let i = 0; i < lines.length; i += 1) {
    const line = lines[i].trim();
    if (!line.startsWith("#EXT-X-STREAM-INF:")) continue;
    const bw = Number.parseInt(line.match(/BANDWIDTH=(\d+)/)?.[1] || "0", 10);
    for (let j = i + 1; j < lines.length; j += 1) {
      const next = lines[j].trim();
      if (!next || next.startsWith("#")) continue;
      variants.push({ url: resolveHref(masterUrl, next), bw });
      i = j;
      break;
    }
  }
  variants.sort((a, b) => b.bw - a.bw);
  return variants[0]?.url || null;
}

function extractFirstMediaSegment(mediaText, mediaUrl) {
  const lines = mediaText.replace(/\r\n/g, "\n").split("\n");
  let keyUrl = null;
  let initMapUrl = null;
  for (const raw of lines) {
    const line = raw.trim();
    if (!line) continue;
    if (line.startsWith("#EXT-X-KEY:") && line.includes("METHOD=AES-128")) {
      const m = line.match(/URI="([^"]+)"/);
      if (m?.[1]) keyUrl = resolveHref(mediaUrl, m[1]);
    } else if (line.startsWith("#EXT-X-MAP:")) {
      const m = line.match(/URI="([^"]+)"/);
      if (m?.[1]) initMapUrl = resolveHref(mediaUrl, m[1]);
    } else if (!line.startsWith("#")) {
      return { segmentUrl: resolveHref(mediaUrl, line), keyUrl, initMapUrl };
    }
  }
  return { segmentUrl: null, keyUrl, initMapUrl };
}

export async function verifyStreamPlayability(source, opts = {}) {
  const timeoutMs = opts.timeoutMs ?? 12_000;
  const startedAt = Date.now();
  const headers = source.headers || {};

  if (source.format === "mp4") {
    const res = await fetchStrict(source.url, headers, timeoutMs, { Range: "bytes=0-65535" });
    const magic = detectSegmentFormat(res.bytes, false);
    const ok = (res.status === 200 || res.status === 206) && Boolean(magic);
    return {
      ok,
      format: "mp4",
      status: res.status,
      segmentMagic: magic,
      bytesChecked: res.bytes.length,
      elapsedMs: Date.now() - startedAt,
      reason: ok ? "MP4 header bytes verified" : `MP4 probe failed (HTTP ${res.status})`,
    };
  }

  // HLS playlist check (supports inlinePlaylist or remote master/media m3u8)
  let playlistText = source.inlinePlaylist || "";
  let playlistUrl = source.url;

  if (!playlistText) {
    const plRes = await fetchStrict(source.url, headers, timeoutMs);
    if (!plRes.ok) {
      return {
        ok: false,
        format: "hls",
        status: plRes.status,
        elapsedMs: Date.now() - startedAt,
        reason: `Playlist fetch failed (HTTP ${plRes.status})`,
      };
    }
    playlistText = plRes.bytes.toString("utf8");
    playlistUrl = plRes.url;
  }

  if (!playlistText.trimStart().startsWith("#EXTM3U")) {
    return {
      ok: false,
      format: "hls",
      status: 200,
      elapsedMs: Date.now() - startedAt,
      reason: "Response is not a valid #EXTM3U playlist",
    };
  }

  // Follow best variant if this is a master playlist
  let mediaText = playlistText;
  let mediaUrl = playlistUrl;
  if (playlistText.includes("#EXT-X-STREAM-INF:")) {
    const variantUrl = pickBestVariant(playlistText, playlistUrl);
    if (!variantUrl) {
      return {
        ok: false,
        format: "hls",
        status: 200,
        elapsedMs: Date.now() - startedAt,
        reason: "Master playlist contained no resolvable variants",
      };
    }
    const varRes = await fetchStrict(variantUrl, headers, timeoutMs);
    if (!varRes.ok) {
      return {
        ok: false,
        format: "hls",
        status: varRes.status,
        elapsedMs: Date.now() - startedAt,
        reason: `Variant playlist failed (HTTP ${varRes.status})`,
      };
    }
    mediaText = varRes.bytes.toString("utf8");
    mediaUrl = varRes.url;
  }

  const { segmentUrl, keyUrl, initMapUrl } = extractFirstMediaSegment(mediaText, mediaUrl);
  if (!segmentUrl) {
    return {
      ok: false,
      format: "hls",
      status: 200,
      elapsedMs: Date.now() - startedAt,
      reason: "Media playlist contained no segments",
    };
  }

  if (keyUrl) {
    const keyRes = await fetchStrict(keyUrl, headers, timeoutMs);
    if (!keyRes.ok || keyRes.bytes.length !== 16) {
      return {
        ok: false,
        format: "hls",
        status: keyRes.status,
        elapsedMs: Date.now() - startedAt,
        reason: `AES-128 key fetch failed (HTTP ${keyRes.status}, ${keyRes.bytes.length} bytes)`,
      };
    }
  }

  const probeUrl = initMapUrl || segmentUrl;
  const segRes = await fetchStrict(probeUrl, headers, timeoutMs);
  if (!segRes.ok) {
    return {
      ok: false,
      format: "hls",
      status: segRes.status,
      elapsedMs: Date.now() - startedAt,
      reason: `Media segment fetch failed (HTTP ${segRes.status})`,
    };
  }

  const magic = detectSegmentFormat(segRes.bytes, Boolean(keyUrl));
  const ok = Boolean(magic);
  return {
    ok,
    format: "hls",
    status: segRes.status,
    segmentMagic: magic,
    bytesChecked: segRes.bytes.length,
    encrypted: Boolean(keyUrl),
    elapsedMs: Date.now() - startedAt,
    reason: ok ? `Verified ${magic} (${segRes.bytes.length} bytes)` : "Segment bytes did not match MPEG-TS/fMP4/WebM",
  };
}

export async function verifySubtitlePlayability(track, opts = {}) {
  const timeoutMs = opts.timeoutMs ?? 10_000;
  const startedAt = Date.now();
  const res = await fetchStrict(track.url, track.headers || {}, timeoutMs);
  if (!res.ok) {
    return {
      ok: false,
      status: res.status,
      elapsedMs: Date.now() - startedAt,
      reason: `Subtitle fetch failed (HTTP ${res.status})`,
    };
  }

  const text = res.bytes.toString("utf8").replace(/^\uFEFF/, "").trimStart();
  const isAss = text.includes("[Script Info]") || text.includes("Dialogue:");
  const isVtt = text.startsWith("WEBVTT");
  const isSrt = /^\d+\r?\n\d{2}:\d{2}:\d{2}/.test(text) || text.includes("-->");
  const ok = isAss || isVtt || isSrt;
  const detected = isAss ? "ass" : isVtt ? "vtt" : isSrt ? "srt" : "unknown";

  return {
    ok,
    status: res.status,
    detectedFormat: detected,
    bytesChecked: res.bytes.length,
    elapsedMs: Date.now() - startedAt,
    reason: ok ? `Verified ${detected} (${res.bytes.length} bytes)` : "Response did not match ASS/VTT/SRT syntax",
  };
}
