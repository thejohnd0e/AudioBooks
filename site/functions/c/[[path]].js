// /c/<host>/<path>: the cover of a sent book, asked from its site as that site's own page would ask. Only pictures of the
// app's sources pass. When the site does not give the picture, the browser is sent to it and tries by itself.
import { coverUrl, refererOf } from '../../lib/sites.js';

const PICTURE = /^image\/(jpeg|png|webp|avif|gif)\b/i; // not SVG: it can carry a script
const MAX_BYTES = 5 * 1024 * 1024;

export async function onRequestGet({ request }) {
  const page = new URL(request.url);
  const cover = coverUrl(page.pathname.slice('/c/'.length) + page.search, '');
  if (!cover) return new Response('Not found', { status: 404 });
  try {
    const answer = await fetch(cover, {
      headers: {
        'user-agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36',
        accept: 'image/avif,image/webp,image/*,*/*;q=0.8',
        referer: refererOf(cover.hostname),
      },
      signal: AbortSignal.timeout(7000),
      cf: { cacheEverything: true, cacheTtlByStatus: { '200-299': 604800, '300-599': 0 } },
    });
    const [type] = PICTURE.exec(answer.headers.get('content-type') || '') || []; // one site sends two types at once
    if (answer.ok && type && Number(answer.headers.get('content-length') || 0) <= MAX_BYTES) {
      return new Response(answer.body, {
        headers: {
          'content-type': type,
          'cache-control': 'public, max-age=604800',
          'x-content-type-options': 'nosniff',
          'x-robots-tag': 'noindex',
        },
      });
    }
  } catch (e) {
    // the site did not answer in time: the redirect below
  }
  return new Response(null, {
    status: 302,
    headers: { location: cover.href, 'cache-control': 'no-store', 'referrer-policy': 'no-referrer' },
  });
}
