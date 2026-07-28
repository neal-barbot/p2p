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

  // Pi/LLM output occasionally joins a numbered section heading to the
  // previous heading, e.g. "# 报告##1. 定义".
  normalized = normalized.replace(
    /([^\n])(?=#{2,6}(?:\d|[\u3400-\u9fff]))/gu,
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
  return repaired.join("\n");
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
