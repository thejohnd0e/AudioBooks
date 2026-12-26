// /s/<STATS_KEY>/reports: the errors the app's users reported, the most frequent of the week first. «Исправлено» puts an
// error away until a later version meets it again; ?id=127 finds the report whose number a user named.
import { escapeHtml as esc, isOwner, notFound, ownerPage } from '../../../lib/owner.js';
import { findReport, kindName, markFixed, readReports } from '../../../lib/reports.js';

const day = (iso) => iso.split('-').reverse().join('.');

function times(n) {
  const few = n % 10 > 1 && n % 10 < 5 && (n % 100 < 10 || n % 100 > 20);
  return `${Number(n).toLocaleString('ru-RU')} ${few ? 'раза' : 'раз'}`;
}

const reportHtml = (r) => `<div class="report">
<p>Отчёт ${r.id}, ${day(r.day)}. ${esc(r.version)}, ${esc(r.device)}, Android ${esc(r.android)}</p>
${r.note && `<p class="note">«${esc(r.note)}»</p>\n`}${r.url && `<p><a href="${esc(r.url)}" rel="noreferrer noopener">${esc(r.url)}</a></p>\n`}<pre>${esc(r.body)}</pre>
</div>`;

const kindHtml = (k) => `<section class="kind">
<h2>${esc(k.title)}</h2>
<p>${kindName(k.signature)}. <span class="n">${times(k.count)}</span>, за 7 дней: ${k.week}. Последний ${day(k.last_day)}, версия ${esc(k.last_version)}</p>
<details><summary>Последние отчёты</summary>
${k.reports.map(reportHtml).join('\n')}
</details>
<form method="post"><input type="hidden" name="kind" value="${k.id}"><button name="fixed" value="${k.fixed_code === null ? 1 : 0}">${k.fixed_code === null ? 'Исправлено' : 'Вернуть в список'}</button></form>
</section>`;

export async function onRequestGet({ request, params, env }) {
  if (!isOwner(params, env)) return notFound();
  let body;
  try {
    const id = Number(new URL(request.url).searchParams.get('id') || 0);
    const kinds = await readReports(env);
    const open = kinds.filter((k) => k.fixed_code === null);
    const fixed = kinds.filter((k) => k.fixed_code !== null);
    const found = id > 0 ? await findReport(env, id) : null;
    body = `${id > 0 ? found ? `<h2>${esc(found.title)}</h2>\n${reportHtml(found)}\n` : `<p>Отчёта ${id} нет: номер другой, или прошло 90 дней.</p>\n` : ''}${open.length ? open.map(kindHtml).join('\n') : '<p>Новых ошибок нет.</p>'}
${fixed.length ? `<details><summary>Исправленные: ${fixed.length}</summary>\n${fixed.map(kindHtml).join('\n')}\n</details>\n` : ''}`;
  } catch (e) {
    console.error('reports not read', e);
    body = '<p>Отчёты сейчас не прочитались. Обновите страницу через несколько минут.</p>\n';
  }
  return ownerPage(params.key, 'reports', 'отчёты об ошибках', `<h1>Отчёты об ошибках</h1>
<p>Их присылают из приложения кнопкой «Отправить отчёт». Хранятся 90 дней.</p>
<form method="get"><p><label>Номер отчёта <input name="id" inputmode="numeric" size="8"></label> <button>Найти</button></p></form>
${body}`);
}

export async function onRequestPost({ request, params, env }) {
  if (!isOwner(params, env)) return notFound();
  const form = await request.formData();
  const kind = Number(form.get('kind'));
  if (Number.isInteger(kind) && kind > 0) await markFixed(env, kind, form.get('fixed') === '1');
  return new Response(null, { status: 303, headers: { location: new URL(request.url).pathname } });
}
