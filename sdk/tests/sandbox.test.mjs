/**
 * Anima SDK Sandbox, Purity, Manifest & Mirror Registry Tests
 *
 * Verifies:
 * 1. Every compiled `dist/*.mjs` matches manifest.json SHA-256 and passes QuickJS purity.
 * 2. Zero Node/browser globals exist inside the QuickJS WASM sandbox.
 * 3. `mirrors.json` overrides propagate live into addons without rebuilding bundles.
 * 4. All 5 legal API SDK bundles boot cleanly inside isolated QuickJS WASM sandboxes.
 */

import assert from "node:assert/strict";
import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { describe, it } from "node:test";
import { scanQuickJsPurity, validateMirrorRegistry } from "../runtime/build.mjs";
import { createAnimaHost, loadMirrorRegistry, ROOT_DIR } from "../runtime/host.mjs";
import { loadAddonInQuickJS } from "../runtime/sandbox.mjs";

const manifest = JSON.parse(fs.readFileSync(path.join(ROOT_DIR, "manifest.json"), "utf8"));

describe("Anima SDK Manifest, Mirrors & QuickJS WASM Purity", () => {
  it("validates manifest.json v1.2.0 schema, 5 SDK API addons, resourceIndex, and SHA-256 digests", () => {
    assert.equal(manifest.schemaVersion, 1);
    assert.equal(manifest.minHostApi, 1);
    assert.equal(manifest.version, "1.2.0");
    assert.equal(manifest.addons.length, 5, `Expected 5 legal SDK addons (got ${manifest.addons.length})`);

    const expectedIds = ["anilist", "kitsu", "anizip", "aniskip", "opensubtitles"];
    for (const id of expectedIds) {
      assert.ok(
        manifest.addons.some((a) => a.id === id),
        `Missing required SDK addon "${id}" from manifest.json`
      );
    }

    assert.ok(manifest.resourceIndex.catalog.includes("anilist"));
    assert.ok(manifest.resourceIndex.mappings.includes("anizip"));
    assert.ok(manifest.resourceIndex.skip.includes("aniskip"));
    assert.ok(manifest.resourceIndex.subtitles.includes("opensubtitles"));

    for (const addon of manifest.addons) {
      const fullPath = path.join(ROOT_DIR, addon.bundlePath);
      const buf = fs.readFileSync(fullPath);
      const actualSha = crypto.createHash("sha256").update(buf).digest("hex");
      assert.equal(actualSha, addon.sha256, `SHA-256 mismatch for ${addon.id}`);
      assert.deepEqual(scanQuickJsPurity(buf.toString("utf8"), addon.bundlePath), []);

      if (addon.logoPath) {
        const logoFullPath = path.join(ROOT_DIR, addon.logoPath);
        assert.ok(fs.existsSync(logoFullPath), `Missing logo file for ${addon.id} at ${addon.logoPath}`);
      }
    }
  });

  it("validates mirrors.json schema and rejects forbidden globals inside QuickJS WASM", async () => {
    const registry = loadMirrorRegistry(true);
    validateMirrorRegistry(registry);

    const host = createAnimaHost();
    const probeCode = `
      export default {
        apiVersion: 1,
        id: "probe",
        name: "Probe",
        version: "1.1.0",
        resources: ["meta"],
        idPrefixes: ["*"],
        async getMeta() {
          const forbidden = ["fetch", "URL", "URLSearchParams", "Buffer", "process", "TextEncoder", "atob", "btoa", "WebAssembly", "window", "document"];
          const leaked = forbidden.filter((g) => typeof globalThis[g] !== "undefined");
          const hkdfOut = await AnimaHost.crypto.hkdfSha256Base64("AQIDBA==", "", "api-seal|v1", 32);
          return { data: { leaked, kitsuMirrors: AnimaHost.mirrors.get("kitsu"), hkdfLen: hkdfOut.length }, diagnostics: [], elapsedMs: 0 };
        }
      };
    `;
    const sb = await loadAddonInQuickJS(probeCode, host, { isRawCode: true });
    try {
      const res = await sb.call("getMeta", { id: "probe:1" });
      assert.deepEqual(res.data.leaked, []);
      assert.ok(res.data.hkdfLen > 30, "Expected HKDF-SHA256 bridge to return base64 32-byte key");
      assert.deepEqual(res.data.kitsuMirrors, ["https://kitsu.io/api/edge", "https://kitsu.app/api/edge"]);
    } finally {
      sb.dispose();
    }
  });

  it("boots all 5 compiled SDK bundles cleanly inside isolated QuickJS WASM sandboxes", async () => {
    for (const addon of manifest.addons) {
      const host = createAnimaHost({ addonScope: addon.id });
      const sb = await loadAddonInQuickJS(path.join(ROOT_DIR, addon.bundlePath), host);
      try {
        assert.equal(sb.descriptor.apiVersion, 1);
        assert.equal(sb.descriptor.id, addon.id);
        assert.equal(sb.descriptor.version, addon.version);
      } finally {
        sb.dispose();
      }
    }
  });
});
