import { describe, expect, it } from "vitest";
import {
  extractReportMarkdown,
  IncrementalReportMarkdown,
  normalizeReportMarkdown,
} from "../src/report-markdown";

describe("report markdown", () => {
  it("extracts markdown from the structured report model instead of serializing JSON", () => {
    const report = {
      version: 1,
      markdown: "# 报告\n\n| 引脚 | 功能 |\n| --- | --- |\n| 1 | GND |",
      blocks: [],
    };

    expect(extractReportMarkdown(report)).toBe(report.markdown);
  });

  it("repairs headings and a table header that the model joined onto one line", () => {
    const malformed = [
      "#芯片 Pin2Pin替代分析技术报告##1.产品定义|参数 | TI-LM3478Q-Q1 | AMC1311-Q1 |",
      "|---|---|---|",
      "|产品类型|控制器|隔离放大器|",
      "##2.结论",
      "两款芯片不可直接替代。",
    ].join("\n");

    expect(normalizeReportMarkdown(malformed)).toBe([
      "# 芯片 Pin2Pin替代分析技术报告",
      "",
      "## 1.产品定义",
      "",
      "|参数 | TI-LM3478Q-Q1 | AMC1311-Q1 |",
      "|---|---|---|",
      "|产品类型|控制器|隔离放大器|",
      "## 2.结论",
      "两款芯片不可直接替代。",
    ].join("\n"));
  });

  it("decodes literal line breaks only for an otherwise single-line report", () => {
    expect(extractReportMarkdown({ markdown: "# 报告\\n\\n正文" })).toBe(
      "# 报告\n\n正文",
    );
  });

  it("uses streamed markdown when an older report model has no markdown field", () => {
    expect(
      extractReportMarkdown({ summary: "legacy" }, "#临时报告\n正文"),
    ).toBe("# 临时报告\n正文");
  });

  it("buffers incomplete lines and only streams normalized Markdown", () => {
    const stream = new IncrementalReportMarkdown();
    const chunks = [
      "#芯片 Pin2Pin替代",
      "分析技术报告##1.产品定义|参数 | A | B |",
      "\n|---|---|---|\n|产品类型|控制器|隔离放大器",
      "|\n##2.结论\n完成",
    ];
    let rendered = "";

    expect(stream.push(chunks[0])).toBe("");
    expect(stream.push(chunks[1])).toBe("");
    for (const chunk of chunks.slice(2)) {
      rendered += stream.push(chunk);
    }
    rendered += stream.finish();

    expect(rendered).toBe(normalizeReportMarkdown(chunks.join("")));
    expect(rendered).toContain("# 芯片 Pin2Pin替代分析技术报告\n\n## 1.产品定义");
    expect(rendered).toContain("\n\n|参数 | A | B |\n|---|---|---|");
  });
});
