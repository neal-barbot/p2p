/**
 * Chip Datasheet Tools（compare / QA 共用）
 *
 * Sandboxed datasheet filesystem tools (ls / read / grep).
 * Allowed paths: only files under a temporary pi-ctx-* directory written
 * by the Spring PiAgentService for this session.
 *
 * 系统提示入口见 chip-compare.ts / chip-qa.ts（--extension 多文件加载）。
 */

import { promises as fs } from "node:fs";
import path from "node:path";
import { Type } from "@earendil-works/pi-ai";
import { defineTool, type ExtensionAPI } from "@earendil-works/pi-coding-agent";

const MAX_READ_CHARS = 32_000;
const DEFAULT_READ_CHARS = 6_000;
const MAX_GREP_MATCHES = 40;
const MAX_SNIPPET = 400;
const CTX_FILE_RE = /[/\\]pi-ctx-[^/\\]+[/\\]ctx-\d+\.(txt|md)$/i;
const CTX_DIR_RE = /[/\\]pi-ctx-[^/\\]+[/\\]?$/i;

function assertAllowedFile(filePath: string): string {
	const resolved = path.resolve(filePath);
	if (!CTX_FILE_RE.test(resolved)) {
		throw new Error(`Path is outside allowed datasheet context: ${filePath}`);
	}
	return resolved;
}

function assertAllowedDir(dirPath: string): string {
	const resolved = path.resolve(dirPath);
	if (!CTX_DIR_RE.test(resolved)) {
		throw new Error(`Directory is outside allowed datasheet context: ${dirPath}`);
	}
	return resolved;
}

async function readTextFile(filePath: string): Promise<string> {
	return fs.readFile(assertAllowedFile(filePath), "utf8");
}

async function loadManifestEntries(): Promise<Array<{ chip: string; path: string; size?: number }>> {
	const envDir = process.env.PI_DATASHEET_CTX_DIR;
	if (!envDir) return [];
	const dir = assertAllowedDir(envDir);
	const manifestPath = path.join(dir, "manifest.json");
	try {
		const raw = await fs.readFile(manifestPath, "utf8");
		const parsed = JSON.parse(raw) as { files?: Array<{ chip?: string; label?: string; path: string }> };
		const files = Array.isArray(parsed.files) ? parsed.files : [];
		const out: Array<{ chip: string; path: string; size?: number }> = [];
		for (const item of files) {
			const filePath = assertAllowedFile(item.path);
			const st = await fs.stat(filePath);
			out.push({
				chip: item.chip || item.label || path.basename(filePath),
				path: filePath,
				size: st.size,
			});
		}
		return out;
	} catch {
		const dirents = await fs.readdir(dir);
		const out: Array<{ chip: string; path: string; size?: number }> = [];
		for (const name of dirents) {
			if (!/^ctx-\d+\.(txt|md)$/i.test(name)) continue;
			const filePath = path.join(dir, name);
			const st = await fs.stat(filePath);
			out.push({ chip: name, path: filePath, size: st.size });
		}
		return out;
	}
}

const lsTool = defineTool({
	name: "datasheet_ls",
	label: "Datasheet List",
	description:
		"List datasheet context files available for this session (chip label, path, size). Usually unnecessary — paths are already in the prompt.",
	promptSnippet: "List available datasheet context files",
	promptGuidelines: [
		"Call datasheet_ls, then datasheet_grep / datasheet_read as needed, then answer.",
		"Never invent parameters not present in datasheet files.",
		"Do not narrate tool calls.",
		"Do not use bash/read/edit/write builtin tools; use datasheet_* tools only.",
	],
	parameters: Type.Object({}),

	async execute() {
		const entries = await loadManifestEntries();
		const result = { entries };
		return {
			content: [{ type: "text", text: JSON.stringify(result, null, 2) }],
			details: result,
		};
	},
});

const readTool = defineTool({
	name: "datasheet_read",
	label: "Datasheet Read",
	description:
		"Read a datasheet context file by absolute path from the manifest. Supports offset/limit (character-based).",
	promptSnippet: "Read a slice of a datasheet context file",
	promptGuidelines: [
		"Pass path exactly as shown in 上下文文件 / datasheet_ls.",
		"Default limit is 6000 chars. Prefer grep first; do not re-read the same offset.",
		"At most 2 reads per chip file for a compare task.",
	],
	parameters: Type.Object({
		path: Type.String({ description: "Absolute path of ctx-*.md (or .txt) from the manifest" }),
		offset: Type.Optional(Type.Number({ description: "Character offset (default 0)" })),
		limit: Type.Optional(Type.Number({ description: "Max characters to return (default 6000, max 32000)" })),
	}),

	async execute(_toolCallId, params) {
		const payload = params as { path: string; offset?: number; limit?: number };
		const filePath = assertAllowedFile(payload.path);
		const full = await fs.readFile(filePath, "utf8");
		const offset = Math.max(0, Math.floor(payload.offset ?? 0));
		const limit = Math.min(MAX_READ_CHARS, Math.max(1, Math.floor(payload.limit ?? DEFAULT_READ_CHARS)));
		const slice = full.slice(offset, offset + limit);
		const truncated = offset + slice.length < full.length;
		const result = {
			path: filePath,
			offset,
			length: slice.length,
			totalLength: full.length,
			truncated,
			content: slice,
		};
		return {
			content: [{ type: "text", text: slice }],
			details: {
				path: result.path,
				offset: result.offset,
				length: result.length,
				totalLength: result.totalLength,
				truncated: result.truncated,
			},
		};
	},
});

const grepTool = defineTool({
	name: "datasheet_grep",
	label: "Datasheet Grep",
	description:
		"Search keywords inside allowed datasheet context files. Returns path, line number, and snippet.",
	promptSnippet: "Search datasheet context files for keywords",
	promptGuidelines: [
		"Use grep to locate electrical params, package, pin tables before reading larger slices.",
		"query can be a single keyword or space-separated terms.",
	],
	parameters: Type.Object({
		query: Type.String({ description: "Search keyword(s)" }),
		paths: Type.Optional(
			Type.Array(Type.String(), {
				description: "Optional subset of absolute ctx paths; default = all manifest files",
			}),
		),
		ignoreCase: Type.Optional(Type.Boolean()),
		maxMatches: Type.Optional(Type.Number()),
	}),

	async execute(_toolCallId, params) {
		const payload = params as {
			query: string;
			paths?: string[];
			ignoreCase?: boolean;
			maxMatches?: number;
		};
		const query = (payload.query || "").trim();
		if (!query) {
			throw new Error("query is required");
		}
		const ignoreCase = payload.ignoreCase !== false;
		const maxMatches = Math.min(MAX_GREP_MATCHES, Math.max(1, Math.floor(payload.maxMatches ?? MAX_GREP_MATCHES)));

		let targets: string[] = [];
		if (payload.paths && payload.paths.length > 0) {
			targets = payload.paths.map(assertAllowedFile);
		} else {
			targets = (await loadManifestEntries()).map((e) => e.path);
		}

		const terms = query
			.split(/[\s,，、|/]+/)
			.map((t) => t.trim())
			.filter((t) => t.length >= 2)
			.slice(0, 8);
		const searchTerms = terms.length > 0 ? terms : [query];

		const matches: Array<{ path: string; line: number; snippet: string; term: string }> = [];
		let truncated = false;

		for (const filePath of targets) {
			let text = "";
			try {
				text = await readTextFile(filePath);
			} catch {
				continue;
			}
			const lines = text.split(/\r?\n/);
			for (let i = 0; i < lines.length; i++) {
				const line = lines[i] ?? "";
				const hay = ignoreCase ? line.toLowerCase() : line;
				for (const term of searchTerms) {
					const needle = ignoreCase ? term.toLowerCase() : term;
					if (!hay.includes(needle)) continue;
					matches.push({
						path: filePath,
						line: i + 1,
						snippet: line.slice(0, MAX_SNIPPET),
						term,
					});
					if (matches.length >= maxMatches) {
						truncated = true;
						break;
					}
				}
				if (truncated) break;
			}
			if (truncated) break;
		}

		const result = { query, ignoreCase, matches, truncated, scannedFiles: targets.length };
		return {
			content: [{ type: "text", text: JSON.stringify(result, null, 2) }],
			details: result,
		};
	},
});

export default function (pi: ExtensionAPI) {
	pi.registerTool(lsTool);
	pi.registerTool(readTool);
	pi.registerTool(grepTool);
}
