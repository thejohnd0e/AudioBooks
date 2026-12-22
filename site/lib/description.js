// What a sent book is about, read from the book's own page when the page of functions/b is opened. The rules repeat the
// app's parsers (parseDescription of each source); a site without an answer, a text or a rule is a page without it.

const TIMEOUT = 3000; // the page's buttons wait for the text
const MAX_BYTES = 3 * 1024 * 1024;
const MAX_LENGTH = 3000;
const MIN_LENGTH = 40;

const DLE = 'h1, h2, h3, h4, h5, h6, script, style, noscript, noindex';

// in: the block of the text (the first one on the page); skip: what it holds besides the text;
// own: only the text of the block itself, not of the elements in it. api: the site's record of the book instead.
const RULES = {
  'akniga.org': {
    in: '.description__article-main:not(.caption__article--about-block-samebook)',
    skip: '.content__main__book--item--caption, .spoiler, b',
  },
  'knigavuhe.org': { in: '[itemprop="description"]' },
  'izib.uk': { in: '[itemprop="description"]' },
  'audiobook-mp3.com': { in: '.abook-desc', own: true },
  'audio-kniga.biz': { in: '.abook-desc', own: true },
  'baza-knig.info': { in: '.book_description', own: true },
  'baza-knig.top': { in: '.short-text', own: true },
  'knigoblud.club': { in: '.BookDescriptionContent', own: true },
  // audioboo.org: no rule, its pages are behind a check that a person opens them
  'otrub.in': { in: 'div[itemprop="description"]', skip: 'div' }, // its heading and the series
  'poleknig.com': { in: 'div#description[itemprop="description"]' },
  'uknig.com': { in: '.book-details .description' },
  'audioknigi.fun': { in: '.book-content-main .full-text' },
  's2.aknig.xyz': { in: 'div.full-news-text.obr' },
  'audiokniga.life': { in: '.full_descr', skip: '.full_descr_title' },
  'aknigi24.com': { in: 'div[class="col-12 d-md-none"]' },
  'audiokniga.one': { in: 'div.fullstory' },
  'biblus.org': { in: '[itemprop="description"]' },
  'audiokniga-online.ru': { in: '.full-text .full-text', skip: '.nav-title' },
  'slushat-knigi.com': { in: '.page__text.js-hide-text' },
  'audioknigi.pro': { in: '.full-desc' },
  'bookish.site': { in: 'div.ftext.full-text', skip: '.attachment_position, .fsubtitle' },
  'golosknig.com': { in: 'article.topic .topic-content', skip: '.block-sametitle' },
  'golosom.org': { in: '#BookDescriptionContent .BookDescriptionContentInner' },
  '4read.org': { in: '.pmovie__book-description' },
  'azbyka.ru': {
    in: '.article-single-content',
    skip: '.playlist-total-time, .playlist-player, .player-footer, a.book, strong',
  },
  'staroeradio.ru': { in: '.audio .grid_6' },
  'lis10book.com': { api: ([, slug]) => ['/api/books/' + slug], text: (o) => o.description },
  'bookinfo.net': {
    api: ([, author, slug]) => [`/api/v1/books/${slug}/${author}`],
    text: (o) => o.book.description,
  },
  'yakniga.org': {
    api: ([a, b]) => ['/graphql', JSON.stringify({
      query: 'query($a:String,$b:String){x:book(aliasName:$b,authorAliasName:$a){description}}', variables: { a, b },
    })],
    text: (o) => o.data.x.description,
  },
  // the record is in the page itself, as the attribute its scripts read
  'akniga.me': { record: /data-page="([^"]+)"/, text: (o) => o.props.album.description },
};

const NAMED = {
  amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: ' ', laquo: '«', raquo: '»', mdash: '—', ndash: '–',
  hellip: '…', bdquo: '„', ldquo: '“', rdquo: '”', lsquo: '‘', rsquo: '’', shy: '', bull: '•', deg: '°', copy: '©',
};

const unescape = (s) => s.replace(/&(?:#(\d{1,7})|#x([\da-f]{1,6})|([a-z]+));/gi, (all, dec, hex, name) => {
  if (name) return NAMED[name] ?? all;
  const code = dec ? Number(dec) : parseInt(hex, 16);
  return code > 0 && code <= 0x10ffff ? String.fromCodePoint(code) : '';
});

/** The text of the rule's block, a line for each paragraph. */
export async function textOf(html, rule) {
  let block = 0; // 0 before it, 1 in it, 2 after it
  let skipped = 0;
  let depth = 0;
  let out = '';
  const each = (selector) => `${DLE}${rule.skip ? ', ' + rule.skip : ''}`.split(',').map((s) => `${selector} ${s.trim()}`);
  const skip = {
    element(e) {
      if (block !== 1) return;
      try {
        e.onEndTag(() => { skipped--; });
        skipped++;
      } catch (noEnd) {
        // <br>, <img>: nothing in it
      }
    },
  };
  let rewriter = new HTMLRewriter().on(rule.in, {
    element(e) {
      if (block === 1) depth++;
      if (block === 0) {
        block = 1;
        depth = 1;
      }
      if (block === 1) e.onEndTag(() => { if (--depth === 0) block = 2; });
    },
    text(t) {
      if (block === 1 && skipped === 0) out += t.text;
    },
  }).on(`${rule.in} br, ${rule.in} p, ${rule.in} div, ${rule.in} li`, {
    element() {
      if (block === 1 && skipped === 0) out += '\n';
    },
  });
  for (const selector of rule.own ? [`${rule.in} *`] : each(rule.in)) rewriter = rewriter.on(selector, skip);
  await rewriter.transform(new Response(html)).arrayBuffer();
  return unescape(out);
}

// what a site says about itself, not about the book
const PROMO = /^(слуша(ть|йте)|скача(ть|йте)) .*(онлайн|бесплатно)|^(описание|аннотация):?$/i;

/** The text in order, or nothing when it is not a text about a book. */
export function tidy(text) {
  const lines = unescape(text).split('\n').map((s) => s.replace(/[\s\u200b\ufeff]+/g, ' ')
    .replace(/([а-яё]{2}[.!?…]+)(?=[А-ЯЁ][а-яё])/g, '$1 ').trim())
    .filter((s) => s && !PROMO.test(s));
  const all = lines.join('\n');
  if (all.length < MIN_LENGTH) return '';
  if (all.length <= MAX_LENGTH) return all;
  return all.slice(0, MAX_LENGTH).replace(/\s+\S*$/, '') + '…';
}

function decoded(bytes, type) {
  const head = new TextDecoder('latin1').decode(bytes.slice(0, 2048));
  const charset = (/charset=["']?([\w-]+)/i.exec(type) || /charset=["']?([\w-]+)/i.exec(head) || [])[1];
  return new TextDecoder(charset || 'utf-8').decode(bytes);
}

/** What the book at `book` (a URL of one of SITES) is about; '' when its site does not say it in time. */
export async function descriptionOf(book) {
  const site = Object.keys(RULES).find((host) => book.hostname === host || book.hostname.endsWith('.' + host));
  const rule = RULES[site];
  if (!rule) return '';
  try {
    const [path, body] = rule.api ? rule.api(book.pathname.split('/').filter(Boolean)) : [book.pathname + book.search];
    const answer = await fetch(book.origin + path, {
      method: body ? 'POST' : 'GET',
      body,
      headers: {
        'user-agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36',
        accept: rule.api ? 'application/json' : 'text/html,application/xhtml+xml',
        'accept-language': 'ru-RU,ru;q=0.9',
        referer: book.origin + '/',
        ...(body && { 'content-type': 'application/json', origin: book.origin }),
      },
      signal: AbortSignal.timeout(TIMEOUT),
      cf: body ? {} : { cacheEverything: true, cacheTtlByStatus: { '200-299': 86400, '300-599': 0 } },
    });
    if (!answer.ok || Number(answer.headers.get('content-length') || 0) > MAX_BYTES) return '';
    const page = decoded(await answer.arrayBuffer(), answer.headers.get('content-type') || '');
    if (!rule.text) return tidy(await textOf(page, rule));
    const record = JSON.parse(rule.record ? unescape(rule.record.exec(page)[1]) : page);
    return tidy(await textOf(`<div id="d">${rule.text(record) || ''}</div>`, { in: '#d' }));
  } catch (e) {
    return ''; // no answer in time, or not the page the rule knows
  }
}
