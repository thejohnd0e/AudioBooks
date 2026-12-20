// /s/<STATS_KEY>: the owner's page with the counts of downloads. The key is a secret of the Pages project, never in the
// code; with any other key there is no such page. The counts of GitHub are asked by the browser: GitHub limits
// anonymous requests by address, and Cloudflare's addresses are shared by everybody.
import { SOURCES, readDownloads } from '../../lib/stats.js';

const NAMES = {
  home: 'Главная страница',
  book: 'Страница книги',
  qr: 'QR-код приложения',
  'book-qr': 'QR-код книги',
  other: 'Остальное',
};
const PERIODS = ['today', 'week', 'month', 'total'];

const number = (n) => Number(n || 0).toLocaleString('ru-RU');

function table(rows) {
  const bySource = Object.fromEntries(rows.map((row) => [row.source, row]));
  const cells = (row) => PERIODS.map((p) => `<td>${number(row[p])}</td>`).join('');
  const all = Object.fromEntries(PERIODS.map((p) => [p, rows.reduce((sum, row) => sum + row[p], 0)]));
  return `<table>
<thead><tr><th scope="col"><span class="off">Откуда</span></th><th scope="col">Сегодня</th><th scope="col">7 дней</th><th scope="col">30 дней</th><th scope="col">Всего</th></tr></thead>
<tbody><tr class="all"><th scope="row">Все скачивания</th>${cells(all)}</tr>
${[...SOURCES, 'other'].map((s) => `<tr><th scope="row">${NAMES[s]}</th>${cells(bySource[s] || {})}</tr>`).join('\n')}</tbody>
</table>`;
}

const SCRIPT = `(async function(){
var box=document.getElementById('github'),list=[];
try{
for(var page=1;page<=20;page++){
var answer=await fetch('https://api.github.com/repos/thejohnd0e/AudioBooks/releases?per_page=100&page='+page);
if(!answer.ok)throw new Error(answer.status);
var part=await answer.json();list=list.concat(part);if(part.length<100)break}
var rows=list.filter(function(r){return !r.draft}).map(function(r){return{name:r.tag_name.replace(/^v/,''),
day:new Date(r.published_at).toLocaleDateString('ru-RU'),
count:r.assets.reduce(function(n,a){return /\\.apk$/i.test(a.name)?n+a.download_count:n},0)}});
var total=rows.reduce(function(n,r){return n+r.count},0);
function add(to,tag,text,cls){var e=document.createElement(tag);e.textContent=text;if(cls)e.className=cls;to.appendChild(e);return e}
function fill(part){var t=document.createElement('table'),b=add(t,'tbody','');part.forEach(function(r){var tr=add(b,'tr','',r.cls);
add(tr,'th',r.name).scope='row';add(tr,'td',r.day,'day');add(tr,'td',r.count.toLocaleString('ru-RU'))});return t}
box.textContent='';
box.appendChild(fill([{name:'Все версии',day:'',count:total,cls:'all'}].concat(rows.slice(0,10))));
if(rows.length>10){var more=document.createElement('details');add(more,'summary','Прежние версии: '+(rows.length-10));more.appendChild(fill(rows.slice(10)));box.appendChild(more)}
}catch(e){box.textContent='GitHub сейчас не ответил. Обновите страницу через несколько минут.'}
})()`;

export async function onRequestGet({ params, env }) {
  if (!env.STATS_KEY || params.key !== env.STATS_KEY) return new Response('Not found', { status: 404 });
  let site;
  try {
    site = table(await readDownloads(env));
  } catch (e) {
    console.error('counts not read', e);
    site = '<p>Счётчик сайта сейчас не ответил. Обновите страницу через несколько минут.</p>';
  }
  const time = new Date().toLocaleString('ru-RU', { timeZone: 'Europe/Moscow', dateStyle: 'long', timeStyle: 'short' });
  return new Response(`<!DOCTYPE html>
<html lang="ru">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex,nofollow">
<title>ABooks++: скачивания</title>
<link rel="icon" href="/img/mark.svg">
<style>
:root{color-scheme:light dark;--ink:#24252D;--paper:#fff;--soft:#565863;--line:#E2E4E9;--all:#EEF2F6}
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
</style>
</head>
<body>
<main>
<h1>Скачивания ABooks++</h1>
<p>${time} по Москве</p>
<h2>С сайта</h2>
<p>Нажатия «Скачать» на abooks.intertop.link, считаются с 20 декабря 2026 г.</p>
${site}
<h2>С GitHub, по версиям</h2>
<p>Все скачивания APK: с сайта, со страницы выпуска и обновления из приложения. Один человек мог скачать несколько версий.</p>
<div id="github"><p>Загружаю…</p></div>
</main>
<script>${SCRIPT}</script>
</body>
</html>`, {
    headers: {
      'content-type': 'text/html; charset=utf-8',
      'cache-control': 'no-store',
      'x-robots-tag': 'noindex, nofollow',
      'referrer-policy': 'no-referrer', // the address is the key
    },
  });
}
