// /b/<address of a book>?_=<name, author, reader, cover>: the page of a book somebody sent from the app. The link is
// made by ShareLink.java, which describes it; nothing is stored here. What the book is about is not in the link: it is read
// from the book's site while the page opens. Links stay in chats for years, so the old ones must keep working.

import { descriptionOf } from '../../lib/description.js';
import { SITES, coverUrl, isOf } from '../../lib/sites.js';

const PACKAGE = 'link.intertop.audiobooks';

const PREVIEW = /bot\b|facebookexternalhit|whatsapp|vkshare|preview/i; // a messenger takes only the head
const LONG = 220; // about what fits into the lines shown before "Читать дальше"

const esc = (s) => s.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);

function about(data) {
  try {
    const code = data.slice(1, data.length % 4 === 2 ? -1 : undefined); // a lost character must not lose the rest
    const bytes = Uint8Array.from(atob(code.replace(/-/g, '+').replace(/_/g, '/')), (c) => c.charCodeAt(0));
    const text = new TextDecoder(data[0] === '1' ? 'windows-1251' : 'utf-8').decode(bytes);
    const [name = '', author = '', reader = '', cover = ''] = text.split('\n').map((s) => s.trim().slice(0, 300));
    return { name, author, reader, cover };
  } catch (e) {
    return { name: '', author: '', reader: '', cover: '' }; // a link cut on its way still opens the book
  }
}

const lines = (text) => esc(text).replace(/\n/g, '<br>');

function plot(text) {
  if (!text) return '';
  return text.length <= LONG ? `<p class="plot">${lines(text)}</p>`
    : `<details class="plot"><summary><span class="text">${lines(text)}</span><span class="more"></span></summary></details>`;
}

export function onRequestGet({ request, waitUntil }) {
  const page = new URL(request.url);
  const data = page.searchParams.get('_') || '';
  const query = page.search.slice(1).split('&').filter((p) => p && !p.startsWith('_=')).join('&');
  let book;
  try {
    book = new URL('https://' + page.pathname.slice('/b/'.length) + (query ? '?' + query : ''));
  } catch (e) {
    return Response.redirect(page.origin + '/', 302);
  }
  if (!isOf(book.hostname, SITES) || book.port || book.username || book.pathname === '/') {
    return Response.redirect(page.origin + '/', 302);
  }

  const { name, author, reader, cover } = about(data);
  const title = name || 'Аудиокнига';
  const from = coverUrl(cover, book.hostname);
  // through this site (functions/c): some sites and browsers refuse a picture another site's page asks for
  const image = from && `${page.origin}/c/${from.host}${from.pathname}${from.search}`;
  const people = [author && `Автор: ${author}.`, reader && `Читает: ${reader}.`].filter(Boolean).join(' ');
  const android = /Android/i.test(request.headers.get('user-agent') || '');
  // the book's own address, not this page's: the versions before 8.9.13 open it too
  const open = `intent://${book.host}${book.pathname}${book.search}#Intent;scheme=https;package=${PACKAGE};`
    + `S.browser_fallback_url=${encodeURIComponent(page.origin + page.pathname + page.search + '#no')};end`;

  const steps = android ? `
   <ol>
    <li><h2>Установите ABooks++</h2><p>Это бесплатное приложение для аудиокниг. Скачайте файл, откройте его и разрешите установку.</p>
     <a class="get" href="/download">Скачать ABooks++</a></li>
    <li><h2>Вернитесь сюда и откройте книгу</h2><p>Если приложение уже установлено, сразу нажимайте эту кнопку.</p>
     <a class="get" href="${esc(open)}">Открыть книгу</a>
     <p id="no" role="status">Приложение не открылось. Сначала установите ABooks++ по кнопке выше, затем нажмите «Открыть книгу» ещё раз.</p></li>
   </ol>` : `
   <div class="other"><h2>Книга открывается в приложении ABooks++</h2>
    <p>Оно бесплатное и работает на телефонах, планшетах и телевизорах с Android. Откройте эту ссылку на таком устройстве.</p>
    <a class="get" href="/">Узнать о приложении</a></div>`;

  const head = `<!DOCTYPE html>
<html lang="ru">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(title)}: слушать в ABooks++</title>
<meta name="robots" content="noindex">
<meta property="og:type" content="website">
<meta property="og:site_name" content="ABooks++">
<meta property="og:title" content="${esc(title)}">
<meta property="og:description" content="${esc((people + ' Слушайте бесплатно в приложении ABooks++.').trim())}">
<meta property="og:image" content="${esc(image || page.origin + '/img/share.png')}">
<meta name="twitter:card" content="${image ? 'summary' : 'summary_large_image'}">
<meta name="theme-color" content="#24252D">
<link rel="icon" href="/img/icon.png">
<style>
@font-face{font-family:Unbounded;src:url(/fonts/unbounded-cyrillic.woff2) format("woff2");font-weight:200 900;font-display:swap;unicode-range:U+0301,U+0400-045F,U+0490-0491,U+04B0-04B1,U+2116}
@font-face{font-family:Unbounded;src:url(/fonts/unbounded-latin.woff2) format("woff2");font-weight:200 900;font-display:swap;unicode-range:U+0000-00FF,U+2000-206F}
@font-face{font-family:Golos;src:url(/fonts/golos-text-cyrillic.woff2) format("woff2");font-weight:400 900;font-display:swap;unicode-range:U+0301,U+0400-045F,U+0490-0491,U+04B0-04B1,U+2116}
@font-face{font-family:Golos;src:url(/fonts/golos-text-latin.woff2) format("woff2");font-weight:400 900;font-display:swap;unicode-range:U+0000-00FF,U+2000-206F}
*{box-sizing:border-box}
body{margin:0;min-height:100vh;background:#24252D;color:#fff;font:400 18px/1.55 Golos,system-ui,sans-serif;-webkit-text-size-adjust:100%}
main{max-width:980px;margin:0 auto;padding:24px 20px 56px}
h1,h2,p,ol{margin:0;padding:0}
h1,h2,.get,.home{font-family:Unbounded,system-ui,sans-serif}
.home{display:inline-flex;align-items:center;gap:12px;color:#fff;text-decoration:none;font-weight:700;font-size:18px}
.home img{width:44px;height:44px}
.book{display:grid;grid-template-columns:minmax(110px,32%) 1fr;gap:20px;margin-top:28px;align-items:center}
/* the cover lies over the app's mark, which stays when there is no cover or it does not load */
.cover{aspect-ratio:2/3;border-radius:10px;background:#33353F url(/img/mark.svg) center/60% no-repeat}
.cover[style]{background-size:cover,60%}
h1{font-weight:700;font-size:clamp(20px,5.4vw,40px);line-height:1.2;letter-spacing:-.02em;overflow-wrap:anywhere}
.who{margin-top:12px;color:#CFD2DA;overflow-wrap:anywhere}
.plot{margin-top:28px;max-width:68ch;color:#E2E4E9;overflow-wrap:anywhere}
summary{display:block;cursor:pointer;list-style:none}
summary::-webkit-details-marker{display:none}
.text{display:-webkit-box;-webkit-box-orient:vertical;-webkit-line-clamp:4;overflow:hidden}
[open] .text{display:block}
.more{display:inline-block;padding:10px 0;color:#A9C0D6;font-weight:600}
.more::before{content:"Читать дальше"}
[open] .more::before{content:"Свернуть"}
ol{list-style:none;counter-reset:s;margin-top:40px;display:grid;gap:36px}
li{counter-increment:s}
h2{font-weight:600;font-size:20px;line-height:1.3}
li h2::before{content:counter(s) ". "}
li p,.other p{margin-top:8px;color:#CFD2DA;max-width:52ch}
.get{display:block;margin-top:18px;padding:19px 28px;border-radius:99px;background:#E2E4E9;color:#24252D;font-weight:600;font-size:17px;line-height:1.2;text-align:center;text-decoration:none}
li+li .get{background:#8AA3BC}
.get:hover{background:#fff!important}
:focus-visible{outline:3px solid #8AA3BC;outline-offset:4px;border-radius:8px}
#no{display:none;color:#fff;border-left:4px solid #8AA3BC;padding-left:14px;margin-top:18px}
#no:target{display:block}
.other{margin-top:40px}
@media (min-width:760px){main{padding:40px 40px 72px}.book{grid-template-columns:240px 1fr;gap:44px;margin-top:48px}ol{grid-template-columns:1fr 1fr;gap:48px}.get{display:inline-block}}
</style>
</head>
<body>
<main>
 <a class="home" href="/"><img src="/img/mark.svg" alt="">ABooks++</a>
 <div class="book">
  <div class="cover"${image ? ` style="background-image:url(&quot;${esc(image)}&quot;),url(/img/mark.svg)"` : ''}></div>
  <div><h1>${esc(title)}</h1>${author ? `<p class="who">Автор: ${esc(author)}</p>` : ''}${reader ? `<p class="who">Читает: ${esc(reader)}</p>` : ''}</div>
 </div>`;
  const foot = `${steps}
</main>
</body>
</html>`;

  // the cover and the name are shown at once, the buttons after the text has come or run out of its time
  const { readable, writable } = new TransformStream();
  const writer = writable.getWriter();
  const utf8 = new TextEncoder();
  waitUntil((async () => {
    await writer.write(utf8.encode(head));
    const text = PREVIEW.test(request.headers.get('user-agent') || '') ? '' : await descriptionOf(book);
    await writer.write(utf8.encode(plot(text) + foot));
    await writer.close();
  })().catch(() => {})); // the reader has left
  return new Response(readable, {
    headers: {
      'content-type': 'text/html; charset=utf-8',
      'cache-control': 'private, max-age=300',
      'content-security-policy': "default-src 'none'; img-src https: 'self'; style-src 'unsafe-inline'; font-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
      'referrer-policy': 'no-referrer',
      'x-robots-tag': 'noindex',
      'x-content-type-options': 'nosniff',
    },
  });
}
