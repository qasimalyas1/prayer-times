// Looks for new timetable images on alhabib.co.uk, reads them and updates times.json.
// "node update.mjs --check" only says whether there is something new.
import { execFileSync } from "node:child_process";
import { appendFileSync, existsSync, mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { parseSheet } from "./sheet.mjs";

const API = "https://alhabib.co.uk/wp-json/wp/v2/media?per_page=20&_fields=date,source_url,mime_type";
const load = (f, d) => (existsSync(f) ? JSON.parse(readFileSync(f, "utf8")) : d);
const get = async url => {
  const r = await fetch(url, { headers: { "User-Agent": "Mozilla/5.0 (prayer times widget)" }, signal: AbortSignal.timeout(60000) });
  if (!r.ok) throw new Error(`${url}: HTTP ${r.status}`);
  return r;
};
const state = load("state.json", { seen: {} }), times = load("times.json", { days: {} });
const since = Date.now() - 75 * 864e5;
const fresh = (await (await get(API)).json())
  .filter(m => /^image\/(jpeg|png|webp)$/.test(m.mime_type) && Date.parse(m.date) > since && !state.seen[m.source_url])
  .sort((a, b) => a.date.localeCompare(b.date)); // the newest is last, so it wins

if (process.argv.includes("--check")) {
  console.log(`${fresh.length} new image(s)`);
  if (process.env.GITHUB_OUTPUT) appendFileSync(process.env.GITHUB_OUTPUT, `new=${fresh.length > 0}\n`);
  process.exit(0);
}
const dir = mkdtempSync(join(tmpdir(), "sheet-"));
let problems = 0;
for (const [i, m] of fresh.entries()) {
  const file = join(dir, `${i}.img`);
  writeFileSync(file, Buffer.from(await (await get(m.source_url)).arrayBuffer()));
  let result;
  try {
    const raw = JSON.parse(execFileSync(process.env.READER || "./read-sheet", [file], { encoding: "utf8", maxBuffer: 1e8, stdio: ["ignore", "pipe", "pipe"] }));
    const s = parseSheet(raw, m.date);
    Object.assign(times.days, s.days);
    result = `added ${s.first} to ${s.last}`;
    s.notes.forEach(n => console.log(`  note: ${n}`));
  } catch (e) {
    const why = String(e.stderr || e.message).trim();
    result = /^not a timetable/.test(why) ? "skipped: not a timetable" : `NOT ADDED: ${why}`;
    if (result.startsWith("NOT")) problems++;
  }
  console.log(`${m.source_url}: ${result}`);
  state.seen[m.source_url] = result;
}
if (fresh.length) {
  const old = new Date(Date.now() - 40 * 864e5).toISOString().slice(0, 10);
  times.days = Object.fromEntries(Object.entries(times.days).filter(([d]) => d >= old).sort());
  writeFileSync("times.json", JSON.stringify(times, null, 0).replaceAll('],"', '],\n"') + "\n");
  writeFileSync("state.json", JSON.stringify(state, null, 1) + "\n");
}
if (problems) writeFileSync(join(process.env.RUNNER_TEMP || dir, "problem"), "1"); // the workflow then fails, and GitHub emails the owner
