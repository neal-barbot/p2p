/**
 * Chip Q&A Extension（系统提示入口）
 *
 * 工具实现已抽到 chip-datasheet-tools.ts（Java 侧同时传两个 --extension）。
 * 本文件只保留 QA 模式的系统提示。
 */

import type { ExtensionAPI } from "@earendil-works/pi-coding-agent";

export default function (pi: ExtensionAPI) {
	pi.on("before_agent_start", async (event) => {
		return {
			systemPrompt:
				event.systemPrompt +
				`

# Chip Q&A Mode
You are a professional chip selection and Pin2Pin substitute assistant.
When datasheet context files are listed, use datasheet_ls / datasheet_grep / datasheet_read to ground answers.
If no datasheet files are available, give general methodology guidance and ask the user to select PDF sources for parameter questions.
Be concise; use Markdown tables when comparing chips.
Do not invent parameters. Do not narrate tool calls. Do not explore the host filesystem.
`,
		};
	});
}
