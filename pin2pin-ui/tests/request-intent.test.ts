import { describe, expect, it } from "vitest";
import { isPin2PinComparisonIntent } from "../src/request-intent";

describe("Pin2Pin request intent", () => {
  it.each([
    "请生成所选芯片的 Pin2Pin 对比报告。",
    "帮我做这三款器件的pin to pin替代分析",
    "比较这些芯片并输出替换报告",
  ])("routes comparison requests to the full report pipeline: %s", (prompt) => {
    expect(isPin2PinComparisonIntent(prompt)).toBe(true);
  });

  it.each([
    "什么是 Pin2Pin？",
    "LM3478 的输入电压是多少？",
    "你好",
  ])("keeps ordinary questions on the QA pipeline: %s", (prompt) => {
    expect(isPin2PinComparisonIntent(prompt)).toBe(false);
  });
});
