// How many times the app was asked for, by day (Moscow) and by the way people came. Nothing about the person is kept:
// no address, no cookie, no book. The table is in stats.sql, the database is DB of wrangler.toml.

// home, book: the buttons of the app's page and of a sent book's; qr, book-qr: the same pages opened by the app's QR codes
const SOURCES = ['home', 'book', 'qr', 'book-qr'];
const ROBOT = /bot\b|crawl|spider|preview|facebookexternalhit|whatsapp|vkshare|curl|wget|python|^$/i;

/** Adds one download; never throws, the download itself matters more. */
export async function countDownload(env, request) {
  const { headers } = request;
  if (!env.DB || ROBOT.test(headers.get('user-agent') || '') || /prefetch/i.test(headers.get('sec-purpose') || '')) return;
  const from = new URL(request.url).searchParams.get('from');
  const day = new Date(Date.now() + 3 * 3600 * 1000).toISOString().slice(0, 10);
  try {
    await env.DB.prepare('INSERT INTO downloads (day, source, count) VALUES (?, ?, 1) '
      + 'ON CONFLICT (day, source) DO UPDATE SET count = count + 1')
      .bind(day, SOURCES.includes(from) ? from : 'other').run();
  } catch (e) {
    console.error('download not counted', e);
  }
}
