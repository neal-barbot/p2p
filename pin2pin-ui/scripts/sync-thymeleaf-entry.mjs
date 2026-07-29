import { readFile, writeFile } from "node:fs/promises";

const root = new URL("../../", import.meta.url);
const indexPath = new URL("src/main/resources/static/pin2pin-v2/index.html", root);
const templatePath = new URL("src/main/resources/templates/pin2pin_v2.html", root);
const index = await readFile(indexPath, "utf8");
const scriptPath = index.match(/src="(\/pin2pin-v2\/assets\/pin2pin-ui\.[^"]+\.js)"/)?.[1];
const stylesheetPath = index.match(/href="(\/pin2pin-v2\/assets\/pin2pin-ui\.[^"]+\.css)"/)?.[1];

if (!scriptPath || !stylesheetPath) {
  throw new Error("Pin2Pin Vite entry assets were not found in the generated index.");
}

const cacheBust = `?v=${new Date().toISOString().slice(0, 10).replace(/-/g, "")}`;
const template = await readFile(templatePath, "utf8");
const updated = template
  .replace(
    /href="\/static\/pin2pin-v2\/assets\/pin2pin-ui[^"]*\.css[^"]*"/,
    `href="/static${stylesheetPath}${cacheBust}"`,
  )
  .replace(
    /src="\/static\/pin2pin-v2\/assets\/pin2pin-ui[^"]*\.js[^"]*"/,
    `src="/static${scriptPath}${cacheBust}"`,
  );

if (
  !updated.includes(`href="/static${stylesheetPath}${cacheBust}"`) ||
  !updated.includes(`src="/static${scriptPath}${cacheBust}"`)
) {
  throw new Error("Pin2Pin Thymeleaf asset references were not updated.");
}

await writeFile(templatePath, updated, "utf8");
