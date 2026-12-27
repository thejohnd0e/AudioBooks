"""Builds app/src/main/assets/people/articles.bin: which article of the Russian Wikipedia is about an author
(policy/AuthorArticles.java; the card «Об авторе»).

    python tools/authors/build_articles.py --fetch   # the people's pictures, Wikidata (CC0) -> raw/photos.tsv
    python tools/authors/build_articles.py --pages   # the numbers of the pages, the dump of ru.wikipedia.org -> raw/pages.tsv
                                                     # (62 MB, kept in raw/; delete it to take a newer one)
    python tools/authors/build_articles.py           # raw/ + build_authors.build() -> articles.bin

Who an author's name belongs to is decided by build_authors.py, so the article, the years and the country are always of one
person. A name two equals share has no article here. One hardly anybody has heard of, with a common surname and no book
Wikidata knows, has none either: on the sites it is as likely a namesake's, and a stranger's life is worse than nothing.
AuthorFacts.UNSURE still asks for a known book in the app.

The page's number outlives its renaming, and one request brings the article by it. The free image
Wikipedia shows for the page may be a signature, a grave or somebody else, so it counts as the person's photo only when
Wikidata calls it that or its name tells of the person.

Format ART1, big-endian: "ART1", int n; n x int hashes of the names' keys (AuthorFacts.hash), ascending as unsigned;
n x int the page's number, with the top bit when its free image is the person's photo.
"""
import difflib
import gzip
import os
import re
import shutil
import struct
import sys
import unicodedata
import urllib.parse
import urllib.request
import zlib

sys.dont_write_bytecode = True
import build_authors as authors

OUT = os.path.join(authors.ASSETS, 'articles.bin')
PAGES = os.path.join(authors.RAW, 'pages.tsv')
DUMP = 'https://dumps.wikimedia.org/ruwiki/latest/ruwiki-latest-page_props.sql.gz'
AGENT = {'User-Agent': 'authors-table-builder/1.0'}
PHOTO = 1 << 31
WORDS = re.compile(r'автограф|подпись|signature|autograph|могил|grave|tomb|надгроб|памятник|monument|memorial|plaque|доска|'
                   r'coat|герб|\.svg$|stamp|марка|cemet|cementi|friedhof|кладбищ|cover|обложк|титул|title', re.I)


def trust():
    import ssl
    import certifi
    return ssl.create_default_context(cafile=certifi.where())


def fetch():
    people = f'{{ SELECT DISTINCT ?p WHERE {{ VALUES ?o {{ {authors.JOBS} }} ?p wdt:P106 ?o }} }}'
    queries = {
        'photos': f'SELECT ?p ?i WHERE {{ {people} ?p wdt:P18 ?i }}'}
    for name, query in queries.items():
        request = urllib.request.Request('https://qlever.dev/api/wikidata', (authors.PREFIX + query).encode(), {
            'Content-Type': 'application/sparql-query', 'Accept': 'text/tab-separated-values', **AGENT})
        with urllib.request.urlopen(request, timeout=200, context=trust()) as answer:
            data = answer.read()
        with open(os.path.join(authors.RAW, name + '.tsv'), 'wb') as f:
            f.write(data)
        print(name, len(data), data.count(b'\n'))


def last(url):
    return urllib.parse.unquote(url.strip('<>').rsplit('/', 1)[1]).replace('_', ' ')


def chosen():
    """{name's key: Wikidata's person}, the names left out as doubtful, the authors of the sites."""
    facts, books, _, sites, _ = authors.build()
    links = {row[0]: int(row[1]) for row in authors.rows('people')}
    written = {row[1] for row in authors.rows('works') if len(row) > 1}
    label, surnames = {}, {}
    for p, name in authors.rows('labels'):
        words = authors.tokens(authors.SOFT_SIGN.sub('', re.sub(r'\([^)]*\)', ' ', authors.text(name)).split(',')[0]))
        if words and (len(words) > 1 or ',' in name):
            label[p] = words[-1]
            surnames[words[-1]] = surnames.get(words[-1], 0) + 1
    certain = authors.listed('namesakes.txt', '!')
    out, doubtful = {}, []
    for key, fact in facts.items():
        p = fact[0]
        if not p:
            continue
        if links.get(p, 0) <= 2 and p not in written and surnames.get(label.get(p), 0) >= 5 and key not in certain:
            doubtful.append(key)
            continue
        out[key] = p
    return out, doubtful, sites


def pages():
    """Which page is of which item of Wikidata, and its free image: from the dump, as the API gives ten answers a minute."""
    dump = os.path.join(authors.RAW, 'page_props.sql.gz')
    if not os.path.exists(dump):
        with urllib.request.urlopen(urllib.request.Request(DUMP, headers=AGENT), timeout=60, context=trust()) as answer, \
                open(dump + '.part', 'wb') as f:
            shutil.copyfileobj(answer, f, 1 << 20)
        os.replace(dump + '.part', dump)
    keys, _, _ = chosen()
    wanted = {p.strip('<>').rsplit('/', 1)[1] for p in keys.values()}
    item, image, lists = {}, {}, set()
    row = re.compile(rb"\((\d+),'(wikibase_item|page_image_free|disambiguation)','((?:[^'\\]|\\.)*)'")
    with gzip.open(dump, 'rb') as f:
        for line in f:
            if not line.startswith((b'INSERT', b'(')):
                continue
            for number, name, value in row.findall(line):
                if name == b'wikibase_item':
                    if value.decode() in wanted:
                        item[value.decode()] = int(number)
                elif name == b'disambiguation':
                    lists.add(int(number))
                else:
                    image[int(number)] = value
    with open(PAGES, 'w', encoding='utf-8', newline='\n') as f:
        for q, number in sorted(item.items()):
            if number not in lists:
                shown = re.sub(rb'\\(.)', rb'\1', image.get(number, b'')).decode('utf-8', 'replace').replace('_', ' ')
                f.write(f'{q}\t{number}\t{shown}\n')
    print(len(wanted), 'people,', len(item), 'pages,', sum(1 for n in item.values() if n in image), 'with a free image')


LATIN = dict(zip('абвгдежзийклмнопрстуфхцчшщъыьэюя',
                 'a b v g d e zh z i i k l m n o p r s t u f h c ch sh sh - i - e u a'.replace('-', '').split(' ')))


def words(text):
    text = ''.join(c for c in unicodedata.normalize('NFD', text.lower()) if not unicodedata.combining(c))
    return [w for w in re.findall('[a-z]+', ''.join(LATIN.get(c, c) for c in text)) if len(w) > 2]


def named(image, key, own):
    """Whether the file's name tells of the person: as the name does, or as the picture Wikidata has."""
    mine = words(os.path.splitext(image)[0])
    his = words(key) + [w for other in own for w in words(os.path.splitext(other)[0])]
    return any(a[:4] == b[:4] or len(a) > 4 and a in b or len(b) > 4 and b in a
               or difflib.SequenceMatcher(None, a, b).ratio() > .66 for a in mine for b in his)


def build():
    keys, doubtful, sites = chosen()
    page = {}
    with open(PAGES, encoding='utf-8') as f:
        for line in f:
            item, number, image = line.rstrip('\n').split('\t')
            page[item] = int(number), image
    photos = {}
    for p, image in authors.rows('photos'):
        photos.setdefault(p, set()).add(last(image))
    out, clash, other, photo = {}, 0, [], 0
    for key, p in keys.items():
        number, image = page.get(p.strip('<>').rsplit('/', 1)[1], (0, ''))
        if not number:
            continue
        own = photos.get(p, ())
        good = bool(image) and not WORDS.search(image) and (image in own or named(image, key, own))
        if image and not good:
            other.append((key, image, sorted(own)[:1]))
        photo += good
        h = authors.hash32(key)
        clash += out.get(h, number | good << 31) != number | good << 31
        out[h] = number | good << 31
    items = sorted(out.items())
    data = b'ART1' + struct.pack('>i', len(items)) + struct.pack(f'>{len(items)}I', *(h for h, _ in items)) \
        + struct.pack(f'>{len(items)}I', *(v for _, v in items))
    with open(OUT, 'wb') as f:
        f.write(data)
    covered = {n: k for n, k in sites.items() if authors.hash32(authors.person_key(n) or '') in out}
    print(f'{len(items)} names with an article, {photo} with a photo, {len(other)} with another image, {clash} clashes, '
          f'{len(doubtful)} left out as doubtful; {len(data)} bytes, {len(zlib.compress(data, 9))} in the APK')
    print(f'authors of the sites: {len(covered)} of {len(sites)}; by their books '
          f'{sum(covered.values()) * 100 // sum(sites.values())} %')
    return out, other, doubtful


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8')
    if '--fetch' in sys.argv:
        fetch()
    elif '--pages' in sys.argv:
        pages()
    else:
        build()
