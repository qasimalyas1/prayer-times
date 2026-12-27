// Looks for new timetables on each masjid's website, reads them and updates the files the widgets use.
// "node update.mjs --check" only says whether there is something new.
import { execFileSync } from "node:child_process";
import { appendFileSync, existsSync, mkdirSync, mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { parsePdf, parseSheet } from "./sheet.mjs";

const FIELDS = "_fields=date,source_url,mime_type";
const MASJIDS = [
  {
    name: "Al-Habib", dir: ".", reader: process.env.READER || "./read-sheet", parse: parseSheet,
    api: `https://alhabib.co.uk/wp-json/wp/v2/media?per_page=20&${FIELDS}`,
    wanted: m => /^image\/(jpeg|png|webp)$/.test(m.mime_type),
  },
  {
    name: "Masjid al-Ummah, Smethwick", dir: "ummah", reader: process.env.PDF_READER || "./read-pdf", parse: parsePdf,
    api: `https://abrahamicfoundation.org.uk/wp-json/wp/v2/media?search=Ummah&per_page=20&${FIELDS}`,
    wanted: m => m.mime_type === "application/pdf" && /timetable.*ummah|ummah.*timetable/i.test(m.source_url),
    page: "https://abrahamicfoundation.org.uk/services/masjid-al-ummah-sandwell/", // its Timetable button, whatever the file is called
  },
];
const load = (f, d) => (existsSync(f) ? JSON.parse(readFileSync(f, "utf8")) : d);
async function get(url) {
  for (let i = 1; ; i++) {
    try {
      const r = await fetch(url, { headers: { "User-Agent": "Mozilla/5.0 (prayer times widget)" }, signal: AbortSignal.timeout(60000) });
      if (!r.ok) throw new Error(`HTTP ${r.status}`);
      return Buffer.from(await r.arrayBuffer());
    } catch (e) {
      if (i === 3) throw new Error(`${url}: ${e.cause?.message || e.message}`);
      await new Promise(ok => setTimeout(ok, 5000 * i));
    }
  }
}
const check = process.argv.includes("--check"), dir = mkdtempSync(join(tmpdir(), "sheet-"));
const since = Date.now() - 75 * 864e5;
let problems = 0, waiting = 0;
const jobs = [];
for (const s of MASJIDS) {
  try { // one site being down must not stop the other
    const state = load(join(s.dir, "state.json"), { seen: {} });
    let found = JSON.parse(await get(s.api)).filter(s.wanted);
    if (s.page) {
      const link = /href="([^"]+\.pdf)"[^>]*>\s*(?:<[^>]+>\s*)*Timetable/i.exec(String(await get(s.page)));
      if (!link) throw new Error("no Timetable link on the masjid's page");
      const url = new URL(link[1], s.page);
      if (url.hostname !== new URL(s.page).hostname) throw new Error("the Timetable link leaves the masjid's site");
      found = [...found.filter(m => m.source_url !== url.href), { source_url: url.href, date: new Date().toISOString() }];
    }
    const fresh = found.filter(m => Date.parse(m.date) > since && !state.seen[m.source_url])
      .sort((a, b) => a.date.localeCompare(b.date)); // the newest is last, so it wins
    waiting += fresh.length;
    console.log(`${s.name}: ${fresh.length} new`);
    if (check || !fresh.length) continue;
    // Download everything first: reading takes minutes, and an idle connection would be closed
    for (const [i, m] of fresh.entries()) writeFileSync(m.file = join(dir, `${jobs.length}-${i}`), await get(m.source_url));
    jobs.push({ ...s, state, fresh });
  } catch (e) {
    console.log(`${s.name}: ${e.message}`);
    if (!check) problems++;
  }
}
if (check) {
  if (process.env.GITHUB_OUTPUT) appendFileSync(process.env.GITHUB_OUTPUT, `new=${waiting > 0}\n`);
  process.exit(0);
}
for (const s of jobs) {
  const times = load(join(s.dir, "times.json"), { days: {} });
  for (const m of s.fresh) {
    let result;
    try {
      const raw = JSON.parse(execFileSync(s.reader, [m.file], { encoding: "utf8", maxBuffer: 1e8, stdio: ["ignore", "pipe", "pipe"] }));
      const r = s.parse(raw, m.date);
      Object.assign(times.days, r.days);
      if (r.info) times.info = { ...times.info, ...r.info };
      result = `added ${r.first} to ${r.last}`;
      for (const n of r.notes) { console.log(`  note: ${n}`); if (n.startsWith("PROBLEM")) problems++; }
    } catch (e) {
      const why = String(e.stderr || e.message).trim();
      result = /^not a timetable/.test(why) ? "skipped: not a timetable" : `NOT ADDED: ${why}`;
      if (result.startsWith("NOT")) problems++;
    }
    console.log(`${m.source_url}: ${result}`);
    s.state.seen[m.source_url] = result;
  }
  const old = new Date(Date.now() - 40 * 864e5).toISOString().slice(0, 10);
  times.days = Object.fromEntries(Object.entries(times.days).filter(([d]) => d >= old).sort());
  if (times.info) times.info = Object.fromEntries(Object.entries(times.info).filter(([m]) => m >= old.slice(0, 7)));
  mkdirSync(s.dir, { recursive: true });
  writeFileSync(join(s.dir, "times.json"), JSON.stringify(times).replaceAll('],"2', '],\n"2') + "\n");
  writeFileSync(join(s.dir, "state.json"), JSON.stringify(s.state, null, 1) + "\n");
}
if (problems) writeFileSync(join(process.env.RUNNER_TEMP || dir, "problem"), "1"); // the workflow then fails, and GitHub emails the owner
