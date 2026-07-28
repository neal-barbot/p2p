export function isPin2PinComparisonIntent(prompt: string): boolean {
  const normalized = prompt.toLowerCase().replace(/[\s_-]+/g, "");
  const mentionsComparedItems =
    /pin(?:2|to)pin/.test(normalized) ||
    /芯片|器件|物料|型号/.test(prompt);
  const requestsComparison = /对比|比较|替代|替换|兼容/.test(prompt);
  const requestsReport = /报告|分析|生成|输出|做/.test(prompt);
  return mentionsComparedItems && requestsComparison && requestsReport;
}
