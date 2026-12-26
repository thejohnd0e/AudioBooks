// The frame of the owner's pages under /s/<STATS_KEY>: the counts of downloads and the error reports.

const STYLE = `:root{color-scheme:light dark;--ink:#24252D;--paper:#fff;--soft:#565863;--line:#E2E4E9;--all:#EEF2F6}
@media (prefers-color-scheme:dark){:root{--ink:#E2E4E9;--paper:#1B1C22;--soft:#A3A7B3;--line:#363843;--all:#2A2F38}}
*{box-sizing:border-box}
body{margin:0;background:var(--paper);color:var(--ink);font:400 17px/1.5 system-ui,sans-serif;-webkit-text-size-adjust:100%}
main{max-width:720px;margin:0 auto;padding:28px 16px 56px}
h1{font-size:27px;line-height:1.2;margin:0}
h2{font-size:21px;line-height:1.3;margin:40px 0 4px}
p{margin:0 0 12px;color:var(--soft);font-size:15px}
table{width:100%;border-collapse:collapse;font-variant-numeric:tabular-nums}
th,td{padding:11px 6px;border-bottom:1px solid var(--line);text-align:right;font-weight:400}
th:first-child{text-align:left;padding-left:10px}
td:last-child,th:last-child{padding-right:10px}
thead th{font-size:14px;color:var(--soft);white-space:nowrap}
.all{background:var(--all)}
.all th,.all td{font-weight:700;font-size:19px}
.day{color:var(--soft);font-size:15px}
summary{padding:14px 10px;cursor:pointer}
.off{position:absolute;clip-path:inset(50%);width:1px;height:1px;overflow:hidden}
@media (max-width:480px){body{font-size:15px}.all th,.all td{font-size:16px}thead th{font-size:12px}th,td{padding-inline:4px}}
nav{display:flex;gap:20px;margin:0 0 20px;font-size:15px}
nav a{color:inherit;padding:6px 0}
nav a[aria-current]{font-weight:700;text-decoration:none}
.kind{border-top:1px solid var(--line);padding:18px 0}
.kind h2{font-size:18px;margin:0 0 4px;overflow-wrap:anywhere}
.kind p,.report p{margin:0 0 6px}
.kind .n{color:var(--ink);font-weight:700}
.kind summary{padding:8px 0;font-size:15px}
.report{border-left:3px solid var(--line);padding:2px 0 2px 12px;margin:0 0 16px}
.report a{color:inherit;overflow-wrap:anywhere}
.note{color:var(--ink);white-space:pre-wrap;overflow-wrap:anywhere}
pre{margin:0;padding:10px;background:var(--all);font-size:12px;line-height:1.45;overflow:auto;max-height:340px}
input{font:inherit;padding:7px 10px;border:1px solid var(--soft);border-radius:8px;background:none;color:inherit}
button{font:inherit;font-size:15px;padding:8px 14px;border:1px solid var(--soft);border-radius:8px;background:none;color:inherit;cursor:pointer}
`;

/** True when the address holds the owner's key; without it there is no such page. */
export const isOwner = (params, env) => Boolean(env.STATS_KEY) && params.key === env.STATS_KEY;

export const notFound = () => new Response('Not found', { status: 404 });

export const escapeHtml = (value) => String(value ?? '').replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);

/** The whole page; body and script are HTML and code of ours, everything from outside in them already escaped. */
export function ownerPage(key, here, title, body, script = '') {
  const link = (name, path, label) => `<a href="/s/${encodeURIComponent(key)}${path}"${name === here ? ' aria-current="page"' : ''}>${label}</a>`;
  return new Response(`<!DOCTYPE html>
<html lang="ru">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex,nofollow">
<title>ABooks++: ${title}</title>
<link rel="icon" href="/img/mark.svg">
<style>
${STYLE}</style>
</head>
<body>
<main>
<nav>${link('downloads', '', 'Скачивания')}${link('reports', '/reports', 'Отчёты об ошибках')}</nav>
${body}</main>
${script && `<script>${script}</script>\n`}</body>
</html>`, {
    headers: {
      'content-type': 'text/html; charset=utf-8',
      'cache-control': 'no-store',
      'x-robots-tag': 'noindex, nofollow',
      'referrer-policy': 'no-referrer', // the address is the key
    },
  });
}
