type ReportModel = {
  markdown?: unknown;
  report_markdown?: unknown;
};

export function extractReportMarkdown(
  report: unknown,
  streamedMarkdown = "",
): string {
  let candidate = "";
  if (typeof report === "string") {
    candidate = report;
  } else if (isReportModel(report)) {
    if (typeof report.markdown === "string") {
      candidate = report.markdown;
    } else if (typeof report.report_markdown === "string") {
      candidate = report.report_markdown;
    }
  }
  return normalizeReportMarkdown(candidate || streamedMarkdown);
}

export function normalizeReportMarkdown(markdown: string): string {
  let normalized = markdown.replace(/\r\n?/g, "\n");
  if (!normalized.includes("\n") && /\\(?:r\\n|n|r)/.test(normalized)) {
    normalized = normalized
      .replace(/\\r\\n/g, "\n")
      .replace(/\\n/g, "\n")
      .replace(/\\r/g, "\n");
  }

  // Pi/LLM output occasionally joins a section heading to the previous line
  // without a newline, e.g. "# 报告##1. 定义" or "对比### LTC1042引脚".
  // Match any inline ## not at start of a line, followed by a non-# non-space char.
  normalized = normalized.replace(
    /([^\n])(?=#{2,6}[^\s#])/gu,
    "$1\n\n",
  );
  normalized = normalized.replace(/(^|\n)(#{1,6})(?=\S)/g, "$1$2 ");

  const lines = normalized.split("\n");
  const repaired: string[] = [];
  for (let index = 0; index < lines.length; index += 1) {
    const line = lines[index];
    const nextLine = lines[index + 1];
    const firstPipe = line.indexOf("|");
    if (
      firstPipe > 0 &&
      (isMarkdownTableDivider(nextLine) || /^\s*#{1,6}\s/.test(line)) &&
      line.slice(firstPipe).split("|").length >= 3
    ) {
      repaired.push(line.slice(0, firstPipe).trimEnd(), "", line.slice(firstPipe));
    } else {
      repaired.push(line);
    }
  }
  return normalizeEmphasisMarkers(repaired.join("\n"));
}

/**
 * CommonMark treats CJK punctuation as Unicode punctuation. When a closing
 * `**` is preceded by e.g. `。` and followed by a letter (`**结论。**因此`),
 * the closer is not right-flanking and bold renders as literal asterisks.
 *
 * Move trailing punctuation outside paired emphasis only. Do not use an
 * unbound opener regex — that can treat a previous closer as an opener and
 * turn `不同，**无法替代**` into `不同**，无法替代**`.
 */
const EMPHASIS_TRAILING_PUNCT = "。！？；：，、.…!?;:,";
const TRAILING_PUNCT_IN_EMPHASIS = new RegExp(
  `^([\\s\\S]*?)([${EMPHASIS_TRAILING_PUNCT}]+)$`,
);

export function normalizeEmphasisMarkers(markdown: string): string {
  return mapOutsideInlineCode(markdown, (segment) => {
    let normalized = segment.replace(/\\([*_])/g, "$1");
    for (let pass = 0; pass < 8; pass += 1) {
      const next = moveTrailingPunctuationOutsidePairedEmphasis(normalized);
      if (next === normalized) {
        break;
      }
      normalized = next;
    }
    return normalized;
  });
}

function moveTrailingPunctuationOutsidePairedEmphasis(text: string): string {
  const replacePaired = (pattern: RegExp, wrap: (inner: string) => string) =>
    text.replace(pattern, (match, content: string, offset: number, full: string) => {
      const trailing = content.match(TRAILING_PUNCT_IN_EMPHASIS);
      if (!trailing) {
        return match;
      }
      const after = full[offset + match.length];
      if (!after || !/\S/.test(after)) {
        return match;
      }
      return `${wrap(trailing[1])}${trailing[2]}`;
    });

  // Strong first, then emphasis, so ** is not eaten as two * pairs.
  let next = replacePaired(/\*\*([^*]+)\*\*/g, (inner) => `**${inner}**`);
  next = next.replace(/__([^_]+)__/g, (match, content: string, offset: number, full: string) => {
    const trailing = content.match(TRAILING_PUNCT_IN_EMPHASIS);
    if (!trailing) {
      return match;
    }
    const after = full[offset + match.length];
    if (!after || !/\S/.test(after)) {
      return match;
    }
    return `__${trailing[1]}__${trailing[2]}`;
  });
  return next;
}

function mapOutsideInlineCode(
  markdown: string,
  transform: (segment: string) => string,
): string {
  return markdown
    .split(/(```[\s\S]*?```|`[^`\n]+`)/g)
    .map((part) => {
      if (part.startsWith("```") || (part.startsWith("`") && part.endsWith("`"))) {
        return part;
      }
      return transform(part);
    })
    .join("");
}

export class IncrementalReportMarkdown {
  private pending = "";
  private rendered = "";

  push(delta: string): string {
    this.pending += delta;
    const lastLineBreak = this.pending.lastIndexOf("\n");
    if (lastLineBreak < 0) {
      return "";
    }
    const completeLines = this.pending.slice(0, lastLineBreak + 1);
    this.pending = this.pending.slice(lastLineBreak + 1);
    const normalized = normalizeReportMarkdown(completeLines);
    this.rendered += normalized;
    return normalized;
  }

  finish(): string {
    const normalized = normalizeReportMarkdown(this.pending);
    this.pending = "";
    this.rendered += normalized;
    return normalized;
  }

  get content(): string {
    return this.rendered;
  }
}

function isReportModel(value: unknown): value is ReportModel {
  return typeof value === "object" && value !== null;
}

function isMarkdownTableDivider(line: string | undefined): boolean {
  if (!line) {
    return false;
  }
  const cells = line
    .trim()
    .replace(/^\|/, "")
    .replace(/\|$/, "")
    .split("|")
    .map((cell) => cell.trim());
  return cells.length >= 2 && cells.every((cell) => /^:?-{3,}:?$/.test(cell));
}
