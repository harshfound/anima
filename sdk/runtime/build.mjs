/**
 * Anima Build Pipeline & Manifest Generator
 *
 * 1. Validates package.json SemVer, CHANGELOG.md Keep a Changelog, and mirrors.json schema.
 * 2. Compiles every addon under `src/addons/<id>/` to self-contained ESM (`dist/<id>.mjs`).
 * 3. Runs static QuickJS purity checks (rejects Node built-ins & forbidden browser/Node globals).
 * 4. Boots every bundle inside real QuickJS WASM to prove conformance & introspect capabilities.
 * 5. Writes SHA-256 verified `manifest.json` (`schemaVersion: 1`) and prunes stale bundles.
 */

import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import * as esbuild from "esbuild";
import JavaScriptObfuscator from "javascript-obfuscator";
import { createAnimaHost, loadMirrorRegistry, ROOT_DIR } from "./host.mjs";
import { loadAddonInQuickJS } from "./sandbox.mjs";

const ADDONS_DIR = path.join(ROOT_DIR, "src", "addons");
const DIST_DIR = path.join(ROOT_DIR, "dist");
const MANIFEST_PATH = path.join(ROOT_DIR, "manifest.json");
const PKG_PATH = path.join(ROOT_DIR, "package.json");
const CHANGELOG_PATH = path.join(ROOT_DIR, "CHANGELOG.md");

const SEMVER_RE = /^\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?(?:\+[0-9A-Za-z.-]+)?$/;
const VALID_RESOURCES = new Set([
  "catalog",
  "meta",
  "episodes",
  "mappings",
  "schedule",
  "streams",
  "subtitles",
  "skip",
]);
const VALID_HEALTH_TIERS = new Set(["verified", "degraded", "residential_only"]);

const RESOURCE_METHOD_MAP = {
  catalog: "getCatalog",
  meta: "getMeta",
  episodes: "getEpisodes",
  mappings: "resolveMappings",
  schedule: "getSchedule",
  streams: "resolveStreams",
  subtitles: "resolveSubtitles",
  skip: "getSkipMarkers",
};

const FORBIDDEN_IMPORTS_RE =
  /(?:from\s*["'](?:node:|fs|path|http|http2|https|crypto|zlib|buffer|stream|url|os|net|tls)["']|require\s*\(\s*["'](?:node:|fs|path|http|http2|https|crypto|zlib|buffer)["']\s*\))/g;

const FORBIDDEN_GLOBAL_CHECKS = [
  { name: "fetch", re: /(?<![.$\w])fetch\s*\(/g },
  { name: "URL", re: /\bnew\s+URL\s*\(/g },
  { name: "URLSearchParams", re: /\bnew\s+URLSearchParams\s*\(/g },
  { name: "Buffer", re: /(?<![.$\w])Buffer\.(?:from|alloc|concat|isBuffer)\b/g },
  { name: "process", re: /(?<![.$\w])process\.(?:env|argv|cwd|exit|versions)\b/g },
  { name: "TextEncoder", re: /\bnew\s+TextEncoder\s*\(/g },
  { name: "TextDecoder", re: /\bnew\s+TextDecoder\s*\(/g },
  { name: "atob", re: /(?<![.$\w])atob\s*\(/g },
  { name: "btoa", re: /(?<![.$\w])btoa\s*\(/g },
  { name: "WebAssembly", re: /(?<![.$\w])WebAssembly\b/g },
  { name: "window", re: /(?<![.$\w])window\.(?:location|document|fetch)\b/g },
  { name: "document", re: /(?<![.$\w])document\.(?:querySelector|getElementById|createElement)\b/g },
];

export function scanQuickJsPurity(code, label) {
  const violations = [];
  if (FORBIDDEN_IMPORTS_RE.test(code)) {
    violations.push(`${label}: forbidden Node.js import detected`);
  }
  FORBIDDEN_IMPORTS_RE.lastIndex = 0;

  // Strip single-quoted and double-quoted string literals so regex/HTML patterns
  // like "window.__SSR_CONFIG__" never false-positive as global references.
  const stripped = code
    .replace(/"(?:\\.|[^"\\])*"/g, '""')
    .replace(/'(?:\\.|[^'\\])*'/g, "''")
    .replace(/`(?:\\.|[^`\\])*`/g, "``");

  for (const check of FORBIDDEN_GLOBAL_CHECKS) {
    check.re.lastIndex = 0;
    if (check.re.test(stripped)) {
      violations.push(`${label}: forbidden QuickJS global "${check.name}" referenced`);
    }
  }
  return violations;
}

export function validateMirrorRegistry(registry) {
  if (!registry || registry.schemaVersion !== 1) {
    throw new Error("mirrors.json: schemaVersion must be 1");
  }
  if (!registry.services || typeof registry.services !== "object") {
    throw new Error("mirrors.json: missing services map");
  }
  for (const [serviceId, entry] of Object.entries(registry.services)) {
    if (!entry || typeof entry.primary !== "string" || !/^https?:\/\//.test(entry.primary)) {
      throw new Error(`mirrors.json: service "${serviceId}" has invalid primary URL`);
    }
    if (!Array.isArray(entry.fallbacks)) {
      throw new Error(`mirrors.json: service "${serviceId}" fallbacks must be an array`);
    }
    for (const fb of entry.fallbacks) {
      if (typeof fb !== "string" || !/^https?:\/\//.test(fb)) {
        throw new Error(`mirrors.json: service "${serviceId}" has invalid fallback URL "${fb}"`);
      }
    }
  }
}

function validateChangelog(pkgVersion) {
  if (!fs.existsSync(CHANGELOG_PATH)) {
    throw new Error("Missing root CHANGELOG.md");
  }
  const md = fs.readFileSync(CHANGELOG_PATH, "utf8");
  if (!md.includes("## [Unreleased]")) {
    throw new Error("CHANGELOG.md must include an `## [Unreleased]` section");
  }
  const releaseRe = new RegExp(`## \\[${pkgVersion.replace(/\./g, "\\.")}\\] - \\d{4}-\\d{2}-\\d{2}`);
  if (!releaseRe.test(md)) {
    throw new Error(`CHANGELOG.md must include \`## [${pkgVersion}] - YYYY-MM-DD\``);
  }
}

function validateAddonDescriptor(dirName, meta, mirrorServices) {
  if (meta.id !== dirName) {
    throw new Error(`src/addons/${dirName}/addon.json: id "${meta.id}" must match folder "${dirName}"`);
  }
  if (!SEMVER_RE.test(String(meta.version || ""))) {
    throw new Error(`addon "${meta.id}": invalid SemVer version "${meta.version}"`);
  }
  if (!Array.isArray(meta.resources) || meta.resources.length === 0) {
    throw new Error(`addon "${meta.id}": resources must be a non-empty array`);
  }
  for (const r of meta.resources) {
    if (!VALID_RESOURCES.has(r)) throw new Error(`addon "${meta.id}": unknown resource "${r}"`);
  }
  if (!Array.isArray(meta.idPrefixes) || meta.idPrefixes.length === 0) {
    throw new Error(`addon "${meta.id}": idPrefixes must be non-empty`);
  }
  if (!VALID_HEALTH_TIERS.has(meta.healthTier)) {
    throw new Error(`addon "${meta.id}": invalid healthTier "${meta.healthTier}"`);
  }
  if (!Array.isArray(meta.mirrorServices) || meta.mirrorServices.length === 0) {
    throw new Error(`addon "${meta.id}": mirrorServices must list at least one mirrors.json service`);
  }
  for (const svc of meta.mirrorServices) {
    if (!mirrorServices[svc]) {
      throw new Error(`addon "${meta.id}": mirrorService "${svc}" is missing from mirrors.json`);
    }
  }
  if (meta.logoPath !== undefined) {
    if (typeof meta.logoPath !== "string" || !/^assets\/logos\/[a-z0-9-]+\.(?:png|svg|webp)$/i.test(meta.logoPath)) {
      throw new Error(`addon "${meta.id}": invalid logoPath "${meta.logoPath}"`);
    }
    const resolvedLogo = path.resolve(ROOT_DIR, meta.logoPath);
    if (!resolvedLogo.startsWith(path.resolve(ROOT_DIR)) || !fs.existsSync(resolvedLogo)) {
      throw new Error(`addon "${meta.id}": logo file not found at "${meta.logoPath}"`);
    }
  }
  if (meta.logo !== undefined && (typeof meta.logo !== "string" || !/^https:\/\//.test(meta.logo))) {
    throw new Error(`addon "${meta.id}": logo must be an https:// URL`);
  }
  if (meta.defaultEnabled !== undefined && typeof meta.defaultEnabled !== "boolean") {
    throw new Error(`addon "${meta.id}": defaultEnabled must be a boolean`);
  }
}

function obfuscateQuickJsBundle(code) {
  return JavaScriptObfuscator.obfuscate(code, {
    compact: true,
    controlFlowFlattening: true,
    controlFlowFlatteningThreshold: 0.4,
    deadCodeInjection: false,
    debugProtection: false,
    disableConsoleOutput: false,
    identifierNamesGenerator: "hexadecimal",
    numbersToExpressions: true,
    renameGlobals: false,
    selfDefending: false,
    simplify: true,
    splitStrings: true,
    splitStringsChunkLength: 8,
    stringArray: true,
    stringArrayCallsTransform: true,
    stringArrayEncoding: ["base64"],
    stringArrayRotate: true,
    stringArrayShuffle: true,
    stringArrayThreshold: 0.75,
    target: "browser-no-eval",
    transformObjectKeys: true,
    unicodeEscapeSequence: false,
  }).getObfuscatedCode();
}

export async function buildAll({ silent = false } = {}) {
  const pkg = JSON.parse(fs.readFileSync(PKG_PATH, "utf8"));
  if (!SEMVER_RE.test(String(pkg.version || ""))) {
    throw new Error(`package.json: invalid SemVer version "${pkg.version}"`);
  }
  validateChangelog(pkg.version);

  const registry = loadMirrorRegistry(true);
  validateMirrorRegistry(registry);

  fs.mkdirSync(DIST_DIR, { recursive: true });

  const repoSlug = process.env.ANIMA_REPO_SLUG || "rawsilex/anima-sdk";
  const repoBranch = process.env.ANIMA_REPO_BRANCH || "main";
  const publicBase = (process.env.ANIMA_PUBLIC_BASE_URL || "").replace(/\/+$/, "");
  const shouldObfuscate = process.env.ANIMA_OBFUSCATE === "1";
  const rawBase = publicBase || `https://raw.githubusercontent.com/${repoSlug}/${repoBranch}`;
  const cdnBase = publicBase ? null : `https://cdn.jsdelivr.net/gh/${repoSlug}@${repoBranch}`;

  const addonDirs = fs
    .readdirSync(ADDONS_DIR, { withFileTypes: true })
    .filter((d) => d.isDirectory())
    .map((d) => d.name)
    .sort();

  const builtAddons = [];
  const expectedFiles = new Set();

  for (const dirName of addonDirs) {
    const dirPath = path.join(ADDONS_DIR, dirName);
    const metaPath = path.join(dirPath, "addon.json");
    const entryPath = path.join(dirPath, "index.ts");

    if (!fs.existsSync(metaPath) || !fs.existsSync(entryPath)) {
      throw new Error(`Addon "${dirName}" must contain both addon.json and index.ts`);
    }

    const meta = JSON.parse(fs.readFileSync(metaPath, "utf8"));
    validateAddonDescriptor(dirName, meta, registry.services);

    const outFileName = `${meta.id}.mjs`;
    const outPath = path.join(DIST_DIR, outFileName);
    expectedFiles.add(outFileName);

    await esbuild.build({
      entryPoints: [entryPath],
      outfile: outPath,
      bundle: true,
      format: "esm",
      minify: true,
      target: "es2022",
      platform: "neutral",
      mainFields: ["module", "main"],
      legalComments: "none",
      define: {
        "process.env.NODE_ENV": '"production"',
      },
    });

    if (shouldObfuscate) {
      const rawBuilt = fs.readFileSync(outPath, "utf8");
      fs.writeFileSync(outPath, obfuscateQuickJsBundle(rawBuilt), "utf8");
    }

    const bundleCode = fs.readFileSync(outPath, "utf8");
    const violations = scanQuickJsPurity(bundleCode, `dist/${outFileName}`);
    if (violations.length > 0) {
      throw new Error(`QuickJS purity check failed:\n  - ${violations.join("\n  - ")}`);
    }

    // Boot inside real QuickJS WASM sandbox to verify runtime conformance
    const host = createAnimaHost({ addonScope: meta.id, platform: "node-quickjs" });
    const sandbox = await loadAddonInQuickJS(outPath, host);
    try {
      const desc = sandbox.descriptor;
      if (desc.apiVersion !== 1) {
        throw new Error(`Addon "${meta.id}" exported apiVersion=${desc.apiVersion} (expected 1)`);
      }
      if (desc.id !== meta.id || desc.version !== meta.version) {
        throw new Error(
          `Addon "${meta.id}" export mismatch: code(${desc.id}@${desc.version}) != addon.json(${meta.id}@${meta.version})`
        );
      }
      for (const res of meta.resources) {
        const requiredMethod = RESOURCE_METHOD_MAP[res];
        if (requiredMethod && !desc.methods[requiredMethod]) {
          throw new Error(`Addon "${meta.id}" declares resource "${res}" but does not implement ${requiredMethod}()`);
        }
      }

      const buf = fs.readFileSync(outPath);
      const sha256 = crypto.createHash("sha256").update(buf).digest("hex");
      const bundlePath = `dist/${outFileName}`;
      const logoRel = typeof meta.logoPath === "string" && meta.logoPath ? meta.logoPath : undefined;

      builtAddons.push({
        ...meta,
        apiVersion: 1,
        sha256,
        sizeBytes: buf.length,
        bundlePath,
        url: `${rawBase}/${bundlePath}`,
        mirrors: cdnBase ? [`${cdnBase}/${bundlePath}`] : [],
        ...(logoRel
          ? {
              logoPath: logoRel,
              logo: `${rawBase}/${logoRel}`,
              logoMirrors: cdnBase ? [`${cdnBase}/${logoRel}`] : [],
            }
          : {}),
        hasSettings: Boolean(desc.methods.getSettingsSchema && Array.isArray(desc.settingsSchema) && desc.settingsSchema.length > 0),
        supportsBatchCatalog: Boolean(desc.methods.getCatalogBatch),
        ...(Array.isArray(desc.catalogs) && desc.catalogs.length > 0 ? { catalogs: desc.catalogs } : {}),
      });

      if (!silent) {
        const kb = (buf.length / 1024).toFixed(1);
        console.log(`  ✓ ${meta.id.padEnd(14)} v${meta.version}  ${kb.padStart(6)} KB  [${meta.resources.join(", ")}]  sha256:${sha256.slice(0, 12)}`);
      }
    } finally {
      sandbox.dispose();
    }
  }

  // Prune stale dist/*.mjs files
  for (const existing of fs.readdirSync(DIST_DIR)) {
    if (existing.endsWith(".mjs") && !expectedFiles.has(existing)) {
      fs.unlinkSync(path.join(DIST_DIR, existing));
    }
  }

  builtAddons.sort((a, b) => a.priority - b.priority || a.id.localeCompare(b.id));

  const resourceIndex = {
    catalog: [],
    meta: [],
    episodes: [],
    mappings: [],
    schedule: [],
    streams: [],
    subtitles: [],
    skip: [],
  };
  for (const addon of builtAddons) {
    if (!addon.enabled) continue;
    for (const r of addon.resources) {
      resourceIndex[r].push(addon.id);
    }
  }

  const manifest = {
    schemaVersion: 1,
    minHostApi: 1,
    version: pkg.version,
    generatedBy: `anima-sdk@${pkg.version}`,
    repository: { slug: repoSlug, branch: repoBranch },
    mirrorsUrl: `${rawBase}/mirrors.json`,
    resourceIndex,
    addons: builtAddons,
  };

  fs.writeFileSync(MANIFEST_PATH, `${JSON.stringify(manifest, null, 2)}\n`, "utf8");
  return manifest;
}

if (import.meta.url === `file://${process.argv[1]}`) {
  console.log("Building Anima OTA addon bundles...");
  buildAll()
    .then((manifest) => {
      console.log(`\nBuilt ${manifest.addons.length} addons → manifest.json (schemaVersion=${manifest.schemaVersion}, v${manifest.version})`);
    })
    .catch((err) => {
      console.error(`\nBuild failed: ${err instanceof Error ? err.message : String(err)}`);
      process.exit(1);
    });
}
