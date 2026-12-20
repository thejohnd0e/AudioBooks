// How many times the app was asked for, by day (Moscow) and by the way people came. Nothing about the person is kept:
// no address, no cookie, no book. The table is in stats.sql, the database is DB of wrangler.toml.

// home, book: the buttons of the app's page and of a sent book's; qr, book-qr: the same pages opened by the app's QR codes
export const SOURCES = ['home', 'book', 'qr', 'book-qr'];
const ROBOT = /bot\b|crawl|spider|preview|facebookexternalhit|whatsapp|vkshare|curl|wget|python|^$/i;

const dayOf = (daysAgo) => new Date(Date.now() + (3 - 24 * daysAgo) * 3600 * 1000).toISOString().slice(0, 10);

/** Adds one download; never throws, the download itself matters more. */
export async function countDownload(env, request) {
  const { headers } = request;
  if (!env.DB || ROBOT.test(headers.get('user-agent') || '') || /prefetch/i.test(headers.get('sec-purpose') || '')) return;
  const from = new URL(request.url).searchParams.get('from');
  try {
    await env.DB.prepare('INSERT INTO downloads (day, source, count) VALUES (?, ?, 1) '
      + 'ON CONFLICT (day, source) DO UPDATE SET count = count + 1')
      .bind(dayOf(0), SOURCES.includes(from) ? from : 'other').run();
  } catch (e) {
    console.error('download not counted', e);
  }
}

/** The counts of every source that has any: today, the last 7 and 30 days (today among them), and all. */
export async function readDownloads(env) {
  const { results } = await env.DB.prepare('SELECT source, SUM(CASE WHEN day = ?1 THEN count ELSE 0 END) AS today, '
    + 'SUM(CASE WHEN day >= ?2 THEN count ELSE 0 END) AS week, SUM(CASE WHEN day >= ?3 THEN count ELSE 0 END) AS month, '
    + 'SUM(count) AS total FROM downloads GROUP BY source')
    .bind(dayOf(0), dayOf(6), dayOf(29)).all();
  return results;
}
