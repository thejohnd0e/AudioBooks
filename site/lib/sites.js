// Only these sites (the app's sources, checked by ShareLinkTest): the pages must not serve as a link to anything else.
export const SITES = [
  'akniga.org', 'knigavuhe.org', 'izib.uk', 'audiobook-mp3.com', 'baza-knig.top', 'knigoblud.club', 'audioboo.org',
  'otrub.in', 'poleknig.com', 'uknig.com', 'audioknigi.fun', 's2.aknig.xyz', 'audiokniga.life', 'aknigi24.com',
  'lis10book.com', 'audiokniga.one', 'biblus.org', 'audiokniga-online.ru', 'slushat-knigi.com', 'audioknigi.pro',
  'bookish.site', 'golosknig.com', 'golosom.org', 'yakniga.org', 'bookinfo.net', 'audio-kniga.biz', 'baza-knig.info',
  '4read.org', 'akniga.me', 'azbyka.ru', 'staroeradio.ru',
];

// Where they keep covers besides their own hosts, and the site such a host must see as the Referer.
const COVERS = {
  'audioknigi.xyz': 'golosom.org',
  'redirectto.cc': 'audio-kniga.biz',
  'frontroute.org': 'audio-kniga.biz',
  'bibliovk.ru': 'biblus.org',
};

const under = (host, site) => host === site || host.endsWith('.' + site);

export const isOf = (host, sites) => sites.some((site) => under(host, site));

/** The address of a cover: `cover` is a path on the book's own host or host/path; null unless it is of these sites. */
export function coverUrl(cover, bookHost) {
  if (!cover) return null;
  try {
    const url = new URL('https://' + (cover.startsWith('/') ? bookHost : '') + cover);
    return isOf(url.hostname, [...SITES, ...Object.keys(COVERS)]) && !url.port && !url.username ? url : null;
  } catch (e) {
    return null;
  }
}

/** The page a cover's host expects its pictures to be asked from. */
export function refererOf(host) {
  const shared = Object.keys(COVERS).find((site) => under(host, site));
  return `https://${shared ? COVERS[shared] : SITES.find((site) => under(host, site))}/`;
}
