// How many times the app was asked for, by day (Moscow) and by the way people came. Nothing about the person is kept:
// no address, no cookie, no book; of the site they came from only its name. The tables are in stats.sql, the database is
// DB of wrangler.toml.

// home, book: the buttons of the app's page and of a sent book's; qr, book-qr: the same pages opened by the app's QR codes
export const SOURCES = ['home', 'book', 'qr', 'book-qr'];
const ROBOT = /bot\b|crawl|spider|preview|facebookexternalhit|whatsapp|vkshare|curl|wget|python|^$/i;

const dayOf = (daysAgo) => new Date(Date.now() + (3 - 24 * daysAgo) * 3600 * 1000).toISOString().slice(0, 10);

// the names of one and the same place, for the owner's page; the table keeps the hosts as they came
const PLACES = [
  ['4PDA', /(^|\.)4pda\.(to|ru)$|^ru\.(fourpda|forpdateam)\./],
  ['Telegram', /(^|\.)(telegram\.(org|me)|t\.me)$|^org\.telegram\./],
  ['ВКонтакте', /(^|\.)(vk\.(com|ru)|vk\.me)$|^com\.vk/],
  ['Яндекс', /(^|\.)(yandex\.[a-z.]{2,6}|ya\.ru|dzen\.ru)$|^(ru|com)\.yandex\./],
  ['Google', /(^|\.)google\.[a-z.]{2,6}$|^com\.google\./],
  ['YouTube', /(^|\.)(youtube\.com|youtu\.be)$/],
  ['GitHub', /(^|\.)github\.(com|io)$/],
];
const SITES_A_DAY = 200; // the name comes from the visitor's side, so nobody may fill the table with inventions

/** The host of an address or of a bare name; '' when there is none, or when it is this site itself. */
export function siteOf(value, own) {
  try {
    const host = new URL(/^[a-z][a-z.+-]*:/i.test(value) ? value : `https://${value}`).hostname.toLowerCase().replace(/^www\./, '');
    return host !== own && host.length <= 80 && /^[a-z0-9-]+(\.[a-z0-9-]+)+$/.test(host) ? host : '';
  } catch (e) {
    return '';
  }
}

export const placeOf = (site) => (PLACES.find(([, hosts]) => hosts.test(site)) || [site])[0];

/** Adds one download; never throws, the download itself matters more. */
export async function countDownload(env, request) {
  const { headers } = request;
  if (!env.DB || ROBOT.test(headers.get('user-agent') || '') || /prefetch/i.test(headers.get('sec-purpose') || '')) return;
  const url = new URL(request.url);
  const from = url.searchParams.get('from');
  try {
    await env.DB.prepare('INSERT INTO downloads (day, source, count) VALUES (?, ?, 1) '
      + 'ON CONFLICT (day, source) DO UPDATE SET count = count + 1')
      .bind(dayOf(0), SOURCES.includes(from) ? from : 'other').run();
  } catch (e) {
    console.error('download not counted', e);
  }
  const site = siteOf(url.searchParams.get('site') || headers.get('referer') || '', url.hostname);
  try {
    await env.DB.prepare('INSERT INTO sites (day, site, count) SELECT ?1, ?2, 1 '
      + 'WHERE (SELECT COUNT(*) FROM sites WHERE day = ?1) < ?3 OR EXISTS (SELECT 1 FROM sites WHERE day = ?1 AND site = ?2) '
      + 'ON CONFLICT (day, site) DO UPDATE SET count = count + 1')
      .bind(dayOf(0), site, SITES_A_DAY).run();
  } catch (e) {
    console.error('site not counted', e);
  }
}

const PERIODS = 'SUM(CASE WHEN day = ?1 THEN count ELSE 0 END) AS today, '
  + 'SUM(CASE WHEN day >= ?2 THEN count ELSE 0 END) AS week, SUM(CASE WHEN day >= ?3 THEN count ELSE 0 END) AS month, '
  + 'SUM(count) AS total';
const read = async (env, sql) => (await env.DB.prepare(sql).bind(dayOf(0), dayOf(6), dayOf(29)).all()).results;

/** The counts of every source that has any: today, the last 7 and 30 days (today among them), and all. */
export const readDownloads = (env) => read(env, `SELECT source, ${PERIODS} FROM downloads GROUP BY source`);

/** The same by the place people came from, the largest first; the place '' did not name itself. */
export async function readPlaces(env) {
  const places = new Map();
  for (const { site, ...counts } of await read(env, `SELECT site, ${PERIODS} FROM sites GROUP BY site`)) {
    const place = placeOf(site);
    const sum = places.get(place) || { place, today: 0, week: 0, month: 0, total: 0 };
    for (const period of Object.keys(counts)) sum[period] += counts[period];
    places.set(place, sum);
  }
  return [...places.values()].sort((a, b) => !a.place - !b.place || b.total - a.total);
}
