// The error reports the app's users send with «Отправить отчёт». Kept 90 days, without the sender's address: a report
// holds what the app's window showed before sending. Same errors are one row of report_kinds with a count. The tables
// are in reports.sql, the database is DB of wrangler.toml.

const KEEP_DAYS = 90;
const MAX_BODY = 40000; // bytes of a request: a long stack trace in Russian text
const PER_SENDER = 30; // a day from one address, which many people may share; the app itself stops at 10
const PER_DAY = 1000; // from everybody: past it something floods us
const LIMITS = { version: 40, android: 60, device: 80, url: 600, error: 300, place: 160, note: 1000, body: 16000 };
const KINDS = { book: 'Книга не открылась', list: 'Список не загрузился', crash: 'Программа упала' };

export const dayOf = (daysAgo) => new Date(Date.now() + (3 - 24 * daysAgo) * 3600 * 1000).toISOString().slice(0, 10);

const text = (value, limit) => (typeof value === 'string'
  // eslint-disable-next-line no-control-regex
  ? value.replace(/[\u0000-\u0008\u000b-\u001f\u007f]/g, '').trim().slice(0, limit) : '');

/** The report of a request's JSON, every field a string within its limit; null when it is not a report of the app. */
export function readReport(json) {
  if (!json || typeof json !== 'object' || !Object.hasOwn(KINDS, json.kind) || !Number.isInteger(json.code) || json.code < 1) return null;
  const report = { kind: json.kind, code: json.code };
  for (const [field, limit] of Object.entries(LIMITS)) report[field] = text(json[field], limit);
  if (!/^\d+\.\d+/.test(report.version) || !report.error) return null;
  if (!/^https?:\/\//.test(report.url)) report.url = '';
  return report;
}

const siteOf = (url) => {
  try {
    return new URL(url).hostname.replace(/^www\./, '');
  } catch (e) {
    return '';
  }
};

/** What makes two reports the same error: where it happened and its text without the numbers and addresses of one book. */
export function signatureOf(report) {
  const error = report.error.replace(/https?:\/\/\S+/g, '<link>').replace(/"[^"]*"|«[^»]*»/g, '<text>').replace(/\d+/g, '#');
  return [report.kind, siteOf(report.url), error, report.place].join('|');
}

export function titleOf(report) {
  return `${siteOf(report.url) || KINDS[report.kind]}: ${report.error}`.slice(0, 200);
}

export const kindName = (signature) => KINDS[signature.split('|')[0]] || '';

/** The sender's address as a mark of one day: it only counts the reports of a day and cannot be turned back. */
async function senderMark(env, request, day) {
  const address = request.headers.get('cf-connecting-ip') || '';
  const bytes = new TextEncoder().encode(`${env.STATS_KEY || ''}|${day}|${address}`);
  const hash = new Uint8Array(await crypto.subtle.digest('SHA-256', bytes));
  return [...hash.slice(0, 12)].map((b) => b.toString(16).padStart(2, '0')).join('');
}

async function overQuota(env, request, day) {
  const add = (who) => env.DB.prepare('INSERT INTO report_quota (day, who, count) VALUES (?, ?, 1) '
    + 'ON CONFLICT (day, who) DO UPDATE SET count = count + 1 RETURNING count').bind(day, who);
  const [one, all] = await env.DB.batch([add(await senderMark(env, request, day)), add('all')]);
  return one.results[0].count > PER_SENDER || all.results[0].count > PER_DAY;
}

/** Stores a report. news: 'new' for an error not seen before, 'back' for one marked fixed that a later version met. */
export async function saveReport(env, report) {
  const day = dayOf(0);
  const signature = signatureOf(report);
  const known = await env.DB.prepare('SELECT id, fixed_code FROM report_kinds WHERE signature = ?').bind(signature).first();
  const back = known && known.fixed_code !== null && report.code > known.fixed_code;
  const kind = await env.DB.prepare('INSERT INTO report_kinds (signature, title, first_day, last_day, count, last_code, last_version) '
    + 'VALUES (?1, ?2, ?3, ?3, 1, ?4, ?5) ON CONFLICT (signature) DO UPDATE SET count = count + 1, last_day = ?3, '
    + 'last_version = CASE WHEN ?4 >= last_code THEN ?5 ELSE last_version END, last_code = MAX(last_code, ?4), '
    + 'fixed_code = CASE WHEN ?4 > fixed_code THEN NULL ELSE fixed_code END RETURNING id')
    .bind(signature, titleOf(report), day, report.code, report.version).first();
  const saved = await env.DB.prepare('INSERT INTO reports (kind_id, day, version, android, device, url, note, body) '
    + 'VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id')
    .bind(kind.id, day, report.version, report.android, report.device, report.url, report.note, report.body).first();
  return { id: saved.id, news: !known ? 'new' : back ? 'back' : null };
}

async function forgetOld(env) {
  const last = dayOf(KEEP_DAYS);
  await env.DB.batch([
    env.DB.prepare('DELETE FROM reports WHERE day < ?').bind(last),
    env.DB.prepare('DELETE FROM report_kinds WHERE last_day < ?').bind(last),
    env.DB.prepare('DELETE FROM report_quota WHERE day < ?').bind(dayOf(0)),
  ]);
}

/** Tells the owner in Telegram; without the bot's secrets, or when Telegram fails, the page still has it all. */
async function tellOwner(env, report, saved) {
  if (!env.REPORT_BOT_TOKEN || !env.REPORT_CHAT) return;
  const lines = [
    saved.news === 'back' ? '🔁 Исправленная ошибка вернулась' : '🐞 Новая ошибка',
    titleOf(report),
    `${KINDS[report.kind]}. ABooks++ ${report.version}, ${report.device}, Android ${report.android}`,
    report.note && `«${report.note.slice(0, 300)}»`,
    report.url,
    `Отчёт ${saved.id}`,
  ];
  const answer = await fetch(`https://api.telegram.org/bot${env.REPORT_BOT_TOKEN}/sendMessage`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ chat_id: env.REPORT_CHAT, text: lines.filter(Boolean).join('\n'), link_preview_options: { is_disabled: true } }),
    signal: AbortSignal.timeout(8000),
  });
  if (!answer.ok) console.error('Telegram answered', answer.status);
}

const reply = (status, json) => new Response(JSON.stringify(json), {
  status, headers: { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' },
});

/** Answers {"id": 127}, the number the user may name on the forum. */
export async function takeReport({ request, env, waitUntil }) {
  if (!/^application\/json\b/i.test(request.headers.get('content-type') || '')) return reply(415, { error: 'json' });
  if (Number(request.headers.get('content-length') || 0) > MAX_BODY) return reply(413, { error: 'size' });
  const raw = await request.arrayBuffer();
  if (raw.byteLength > MAX_BODY) return reply(413, { error: 'size' });
  let report = null;
  try {
    report = readReport(JSON.parse(new TextDecoder().decode(raw)));
  } catch (e) {
    // not JSON
  }
  if (!report) return reply(400, { error: 'report' });
  try {
    if (await overQuota(env, request, dayOf(0))) return reply(429, { error: 'limit' });
    const saved = await saveReport(env, report);
    waitUntil(forgetOld(env).catch((e) => console.error('old reports not deleted', e)));
    if (saved.news) waitUntil(tellOwner(env, report, saved).catch((e) => console.error('owner not told', String(e.name))));
    return reply(200, { id: saved.id });
  } catch (e) {
    console.error('report not saved', e);
    return reply(500, { error: 'save' });
  }
}

const SHOWN_REPORTS = 5;

/** The errors, those not fixed first by how many reports of the last 7 days they have, each with its newest reports. */
export async function readReports(env) {
  const [kinds, reports] = await env.DB.batch([
    env.DB.prepare('SELECT k.*, (SELECT COUNT(*) FROM reports r WHERE r.kind_id = k.id AND r.day >= ?) AS week '
      + 'FROM report_kinds k ORDER BY k.fixed_code IS NOT NULL, week DESC, k.last_day DESC, k.id DESC LIMIT 200').bind(dayOf(6)),
    env.DB.prepare('SELECT * FROM (SELECT r.*, ROW_NUMBER() OVER (PARTITION BY kind_id ORDER BY id DESC) AS n FROM reports r) '
      + 'WHERE n <= ? ORDER BY id DESC LIMIT 1000').bind(SHOWN_REPORTS),
  ]);
  return kinds.results.map((kind) => ({ ...kind, reports: reports.results.filter((r) => r.kind_id === kind.id) }));
}

/** Marks an error fixed after the newest version that met it: only a later version brings it back. */
export async function markFixed(env, id, fixed) {
  await env.DB.prepare(`UPDATE report_kinds SET fixed_code = ${fixed ? 'last_code' : 'NULL'} WHERE id = ?`).bind(id).run();
}

export async function findReport(env, id) {
  return env.DB.prepare('SELECT r.*, k.title FROM reports r JOIN report_kinds k ON k.id = r.kind_id WHERE r.id = ?').bind(id).first();
}
