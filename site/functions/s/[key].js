// /s/<STATS_KEY>: the owner's page with the counts of downloads. The key is a secret of the Pages project, never in the
// code; with any other key there is no such page. The counts of GitHub are asked by the browser: GitHub limits
// anonymous requests by address, and Cloudflare's addresses are shared by everybody.
import { escapeHtml, isOwner, notFound, ownerPage } from '../../lib/owner.js';
import { SOURCES, readDownloads, readPlaces } from '../../lib/stats.js';

const NAMES = {
  home: 'Главная страница',
  book: 'Страница книги',
  qr: 'QR-код приложения',
  'book-qr': 'QR-код книги',
  other: 'Остальное',
};
const PERIODS = ['today', 'week', 'month', 'total'];

const number = (n) => Number(n || 0).toLocaleString('ru-RU');

/** The rows are pairs of a name and its counts; the first line of the table is their sum. */
function table(rows) {
  const line = (name, row, cls = '') => `<tr${cls}><th scope="row">${escapeHtml(name)}</th>${PERIODS.map((p) => `<td>${number(row[p])}</td>`).join('')}</tr>`;
  const all = Object.fromEntries(PERIODS.map((p) => [p, rows.reduce((sum, [, row]) => sum + (row[p] || 0), 0)]));
  return `<table>
<thead><tr><th scope="col"><span class="off">Откуда</span></th><th scope="col">Сегодня</th><th scope="col">7 дней</th><th scope="col">30 дней</th><th scope="col">Всего</th></tr></thead>
<tbody>${line('Все скачивания', all, ' class="all"')}
${rows.map(([name, row]) => line(name, row)).join('\n')}</tbody>
</table>`;
}

function buttons(rows) {
  const bySource = Object.fromEntries(rows.map((row) => [row.source, row]));
  return table([...SOURCES, 'other'].map((s) => [NAMES[s], bySource[s] || {}]));
}

const places = (rows) => (rows.length ? table(rows.map((row) => [row.place || 'Неизвестно', row])) : '<p>Пока ни одного скачивания.</p>');

/** One table, or the words that it was not read: the other one must be seen all the same. */
async function shown(read, draw) {
  try {
    return draw(await read);
  } catch (e) {
    console.error('counts not read', e);
    return '<p>Счётчик сайта сейчас не ответил. Обновите страницу через несколько минут.</p>';
  }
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
  if (!isOwner(params, env)) return notFound();
  const [site, from] = await Promise.all([shown(readDownloads(env), buttons), shown(readPlaces(env), places)]);
  const time = new Date().toLocaleString('ru-RU', { timeZone: 'Europe/Moscow', dateStyle: 'long', timeStyle: 'short' });
  return ownerPage(params.key, 'downloads', 'скачивания', `<h1>Скачивания ABooks++</h1>
<p>${time} по Москве</p>
<h2>С сайта</h2>
<p>Нажатия «Скачать» на abooks.intertop.link, считаются с 20 декабря 2026 г.</p>
${site}
<h2>Откуда пришли</h2>
<p>С какого сайта человек попал к нам, считается с 28 декабря 2026 г. Записывается только название сайта. «Неизвестно»: набрали адрес сами, открыли из приложения или сайт себя не назвал.</p>
${from}
<h2>С GitHub, по версиям</h2>
<p>Все скачивания APK: с сайта, со страницы выпуска и обновления из приложения. Один человек мог скачать несколько версий.</p>
<div id="github"><p>Загружаю…</p></div>
`, SCRIPT);
}
