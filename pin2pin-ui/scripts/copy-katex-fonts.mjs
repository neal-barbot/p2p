import { cp, mkdir } from "node:fs/promises";
import { fileURLToPath } from "node:url";

const packageRoot = fileURLToPath(new URL("../", import.meta.url));
const source = fileURLToPath(new URL("../node_modules/katex/dist/fonts/", import.meta.url));
const destination = fileURLToPath(
  new URL("../../src/main/resources/static/pin2pin-v2/assets/fonts/", import.meta.url),
);

await mkdir(destination, { recursive: true });
await cp(source, destination, { recursive: true });

console.log(`Copied KaTeX fonts from ${source.slice(packageRoot.length)}.`);
