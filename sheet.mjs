// Turns the raw reading of one sheet into checked times. Anything doubtful throws, so a wrong time is never published.
const MONTHS = ["january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december"];
const DAYS = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
export const COLS = ["fajr", "fajrJ", "sunrise", "zuhr", "asr", "asrJ", "sunset", "maghrib", "isha", "ishaJ"];
const DAY = 864e5;
const iso = t => new Date(t).toISOString().slice(0, 10);

function minutes(text, col) {
  const m = /^(\d{1,2})[:.](\d{2})$/.exec(text);
  if (!m || +m[1] < 1 || +m[1] > 12 || +m[2] > 59) throw new Error(`"${text}" is not a time`);
  const h = +m[1], morning = ["fajr", "fajrJ", "sunrise"].includes(col) || (col === "zuhr" && h === 11);
  return (morning || h === 12 ? h : h + 12) * 60 + +m[2];
}

// The weekdays, the day numbers and the month in the title must all point to the same dates
function findStart(raw, uploaded) {
  const month = MONTHS.findIndex(m => new RegExp(`\\b${m}\\b`, "i").test(raw.title.split("\n").slice(0, 3).join(" ")));
  const year = +(/\b(20\d\d)\b/.exec(raw.title) || [])[1] || 0;
  const near = Date.parse(uploaded.slice(0, 10)), fits = [];
  for (let k = -60; k <= 100; k++) {
    const start = near + k * DAY, first = new Date(start);
    if (month >= 0 && (first.getUTCMonth() !== month || (year && first.getUTCFullYear() !== year))) continue;
    let seen = 0, ok = true;
    raw.rows.forEach((r, i) => {
      const d = new Date(start + i * DAY), n = String(d.getUTCDate());
      if (![r[1].a, r[1].b].includes(DAYS[d.getUTCDay()])) ok = false;
      if (r[0].a === n || r[0].b === n) seen++;
      else if (r[0].a.length === 2 && r[0].a === r[0].b) ok = false;
    });
    if (ok && seen >= raw.rows.length * 0.7) fits.push(start);
  }
  if (!fits.length) throw new Error("the dates and weekdays do not fit any month");
  return fits.sort((a, b) => Math.abs(a - near) - Math.abs(b - near))[0];
}

// Islamic dates only ever count up, then start again at 1 after 29 or 30
function islamic(rows) {
  let best = { score: -1 };
  for (let s = 30; s >= 1; s--) for (const len of [[29, 29], [29, 30], [30, 29], [30, 30]]) {
    if (s > len[0]) continue;
    let d = s, m = 0, score = 0;
    const list = rows.map(r => {
      const now = d;
      if (r[2].a === String(now) || r[2].b === String(now)) score++;
      if (++d > len[Math.min(m, 1)]) { d = 1; m++; }
      return now;
    });
    if (score > best.score) best = { score, list };
  }
  return best.score >= rows.length * 0.7 ? best.list : rows.map(() => 0);
}

const lastSunday = (y, m) => { const d = new Date(Date.UTC(y, m + 1, 0)); return d.getTime() - d.getUTCDay() * DAY; };

export function parseSheet(raw, uploaded) {
  const start = findStart(raw, uploaded), end = start + (raw.rows.length - 1) * DAY, hijri = islamic(raw.rows);
  const T = "(\\d{1,2}[:.]\\d{2})\\s*PM";
  const foot = [...raw.footer.matchAll(new RegExp(`ZUHR\\s+SALAH\\s+${T}[^\\n]*?SPEECH\\s+${T}[^\\n]*?SALAH\\s+${T}`, "gi"))]
    .map(m => ({ zuhrJ: minutes(m[1], "zuhrJ"), speech: minutes(m[2], "speech"), jumua: minutes(m[3], "jumua") }));
  // Two sets of footer times are only understood when the clocks change during the sheet
  const y = new Date(start).getUTCFullYear(), change = [lastSunday(y, 2), lastSunday(y, 9)].find(t => t > start && t <= end);
  if (foot.length < 1 || foot.length > 2) throw new Error(`${foot.length} sets of Zuhr and Jumu'a times in the footer`);
  if ((foot.length === 2) !== (change !== undefined)) throw new Error("the footer's Zuhr times do not fit the clock change");
  if (change && !new RegExp(`\\b${new Date(change).getUTCDate()}\\s*(st|nd|rd|th)\\b`, "i").test(raw.footer)) throw new Error("the footer does not name the clock change day");

  const days = {}, notes = [];
  let prev = null;
  raw.rows.forEach((r, i) => {
    const t = start + i * DAY, date = iso(t), d = {};
    COLS.forEach((c, k) => {
      const cell = r[k + 3], looks = /^\d{1,2}[:.]\d{2}$/.test(cell.a);
      if (cell.ditto) {
        if (looks || !prev) throw new Error(`${date} ${c}: unclear ditto mark`);
        d[c] = prev[c];
        return;
      }
      if (cell.a.replace(".", ":") !== cell.b.replace(".", ":")) throw new Error(`${date} ${c}: read as "${cell.a}" and "${cell.b}"`);
      try { d[c] = minutes(cell.a, c); } catch (e) { throw new Error(`${date} ${c}: ${e.message}`); }
      if (c.endsWith("J") && d[c] % 5) throw new Error(`${date} ${c}: ${cell.a} is an unusual jamaat time`);
    });
    if (prev && t !== change) for (const c of COLS) {
      if (!c.endsWith("J") && Math.abs(d[c] - prev[c]) > 15) throw new Error(`${date} ${c}: jumps ${d[c] - prev[c]} minutes in a day`);
    }
    const f = change && t >= change ? foot[1] : foot[0], friday = new Date(t).getUTCDay() === 5;
    const zuhrJ = friday ? f.jumua : f.zuhrJ;
    const order = [d.fajr, d.fajrJ, d.sunrise, d.zuhr, zuhrJ, d.asr, d.asrJ, d.sunset, d.maghrib, d.isha, d.ishaJ];
    if (order.some((x, j) => j && x < order[j - 1])) throw new Error(`${date}: the times are not in order`);
    if (d.maghrib - d.sunset > 10) notes.push(`${date}: Maghrib is ${d.maghrib - d.sunset} minutes after sunset on the sheet`);
    days[date] = [hijri[i], ...COLS.map(c => d[c]), zuhrJ, friday ? f.speech : 0];
    prev = d;
  });
  // Start times drift smoothly, so a time that sticks out from the days beside it is a misread digit
  const list = Object.keys(days), jump = change && iso(change);
  for (let i = 1; i < list.length - 1; i++) {
    if (list[i] === jump || list[i + 1] === jump) continue;
    for (const [k, limit] of [[1, 7], [3, 3], [4, 3], [5, 3], [7, 3], [9, 3]]) {
      const [a, b, c] = [i - 1, i, i + 1].map(j => days[list[j]][k]);
      if (Math.abs(b - (a + c) / 2) > limit) throw new Error(`${list[i]} ${COLS[k - 1]}: out of line with the days beside it`);
    }
  }
  return { days, notes, first: iso(start), last: iso(end) };
}
