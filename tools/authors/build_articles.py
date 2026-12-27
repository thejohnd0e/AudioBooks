"""Builds app/src/main/assets/people/articles.bin: which article of the Russian Wikipedia is about an author
(policy/AuthorArticles.java; the card «Об авторе»).

    python tools/authors/build_articles.py --fetch   # the people's pictures and what they are, Wikidata (CC0)
                                                     # -> raw/photos.tsv, raw/descriptions.tsv
    python tools/authors/build_articles.py --pages   # the numbers of the pages, the dump of ru.wikipedia.org -> raw/pages.tsv
                                                     # (62 MB, kept in raw/; delete it to take a newer one)
    python tools/authors/build_articles.py           # raw/ + build_authors.build() -> articles.bin

Who an author's name belongs to is decided by build_authors.py, so the article, the years and the country are always of one
person. A name two equals share has no article here. One hardly anybody has heard of, with a common surname and no book
Wikidata knows, has none either: on the sites it is as likely a namesake's, and a stranger's life is worse than nothing.
AuthorFacts.UNSURE still asks for a known book in the app; so does BOOK here: the person isn't a writer by Wikidata's short
description (a singer, a general: the sites' author is as likely a namesake), or another writer of that name is known nearly
as well. articles.txt corrects both ways.

The page's number outlives its renaming, and one request brings the article by it. The free image
Wikipedia shows for the page may be a signature, a grave or somebody else, so it counts as the person's photo only when
Wikidata calls it that or its name tells of the person. A page without one (often it shows a photo that isn't free) gets the
picture Wikidata has, by its name: those are kept on Wikimedia Commons, where everything is free. Without that one either it
is the photo the article itself shows, though Wikipedia has it only as fair use (the owner's decision of 28.12.2026).

Format ART2, big-endian: "ART2", int n; n x int hashes of the names' keys (AuthorFacts.hash), ascending as unsigned;
n x int the page's number, with the top bit (PHOTO) when its free image is the person's photo and the next one (BOOK) when
the article is only for a book known as theirs, and the third (ANY) when its photo is the one that isn't free; int m; m x (int page, short length, the picture's name in UTF-8).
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
PHOTO, BOOK, ANY = 1 << 31, 1 << 30, 1 << 29
WORDS = re.compile(r'автограф|подпись|signature|autograph|могил|grave|tomb|надгроб|памятник|monument|memorial|plaque|доска|'
                   r'бюст|bust|statue|coat|герб(?!ерт)|\.svg$|stamp|марка|Kozhevnikova2|cemet|cementi|friedhof|кладбищ|cover|обложк|титул|title', re.I)


WRITER = re.compile(r'писател|поэт|прозаик|фантаст|драматург|романист|беллетрист|сказочни|новеллист|литератор|сценарист|автор|'
                    r'эссеист|публицист|журналист|мемуарист|философ|историк|филолог|переводчик|богослов|психолог|writer|'
                    r'novelist|poet|author|playwright|journalist|historian|philosopher|essayist|screenwriter', re.I)


def trust():
    import ssl
    import certifi
    return ssl.create_default_context(cafile=certifi.where())


def fetch():
    people = f'{{ SELECT DISTINCT ?p WHERE {{ VALUES ?o {{ {authors.JOBS} }} ?p wdt:P106 ?o }} }}'
    keys, _, sites = chosen()
    named_so = {p for people_of_name in rivals(keys, sites).values() for p, _ in people_of_name}
    ours = ' '.join(sorted(named_so | {keys[k] for k in map(authors.person_key, sites) if k in keys}))
    queries = {
        'descriptions': f'PREFIX schema: <http://schema.org/> SELECT ?p ?d WHERE {{ VALUES ?p {{ {ours} }} '
                        f'?p schema:description ?d . FILTER(LANG(?d) = "ru" || LANG(?d) = "en") }}',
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
    """Which page is of which item of Wikidata, its free image and the other one: from the dump, as the API gives ten answers a minute."""
    dump = os.path.join(authors.RAW, 'page_props.sql.gz')
    if not os.path.exists(dump):
        with urllib.request.urlopen(urllib.request.Request(DUMP, headers=AGENT), timeout=60, context=trust()) as answer, \
                open(dump + '.part', 'wb') as f:
            shutil.copyfileobj(answer, f, 1 << 20)
        os.replace(dump + '.part', dump)
    keys, _, _ = chosen()
    wanted = {p.strip('<>').rsplit('/', 1)[1] for p in keys.values()}
    item, image, other, lists = {}, {}, {}, set()
    row = re.compile(rb"\((\d+),'(wikibase_item|page_image_free|page_image|disambiguation)','((?:[^'\\]|\\.)*)'")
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
                elif name == b'page_image':
                    other[int(number)] = value
                else:
                    image[int(number)] = value
    with open(PAGES, 'w', encoding='utf-8', newline='\n') as f:
        for q, number in sorted(item.items()):
            if number not in lists:
                shown = '\t'.join(re.sub(rb'\\(.)', rb'\1', x.get(number, b'')).decode('utf-8', 'replace').replace('_', ' ')
                                  for x in (image, other))
                f.write(f'{q}\t{number}\t{shown}\n')
    print(len(wanted), 'people,', len(item), 'pages,', sum(1 for n in item.values() if n in image), 'with a free image')


LATIN = dict(zip('абвгдежзийклмнопрстуфхцчшщъыьэюя',
                 'a b v g d e zh z i i k l m n o p r s t u f h c ch sh sh - i - e u a'.replace('-', '').split(' ')))


def rivals(keys, sites):
    """{key of a name on the sites: [(another person whose main name it is, in how many Wikipedias)]}."""
    wanted = {authors.person_key(n) for n in sites} & keys.keys()
    links = {row[0]: int(row[1]) for row in authors.rows('people')}
    out = {}
    for p, name in authors.rows('labels'):
        key = authors.person_key(re.sub(r'\([^)]*\)', ' ', authors.text(name)))
        if key in wanted and p != keys[key]:
            out.setdefault(key, []).append((p, links.get(p, 0)))
    return out


def by_a_known_book(keys, sites):
    """The names whose article is shown only for a book Wikidata knows as the person's."""
    links = {row[0]: int(row[1]) for row in authors.rows('people')}
    written = {row[1] for row in authors.rows('works') if len(row) > 1}
    about = {}
    for p, text in authors.rows('descriptions'):
        about[p] = about.get(p, '') + ' ' + text
    with open(os.path.join(authors.HERE, 'articles.txt'), encoding='utf-8') as f:
        hand = {authors.person_key(line[1:]): line[0] for line in f if line[0] in '?+'}
    sure = {k for k, mark in hand.items() if mark == '+'} | authors.corrected().keys()
    others = rivals(keys, sites)
    out = {k for k, mark in hand.items() if mark == '?'}
    for key in {authors.person_key(n) for n in sites} & keys.keys() - sure:
        p, known = keys[key], links.get(keys[key], 0)
        writer = p not in about or bool(WRITER.search(about[p]))
        if not writer and not (known >= 40 and p in written) and known < 100:
            out.add(key)
        elif any(n * 3 > known if writer else True for q, n in others.get(key, ()) if WRITER.search(about.get(q, ''))):
            out.add(key)
    return out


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
            item, number, image, unfree = line.rstrip('\n').split('\t')
            page[item] = int(number), image, unfree
    photos = {}
    for p, image in authors.rows('photos'):
        photos.setdefault(p, set()).add(last(image))
    out, clash, other, photo, pictures, fair = {}, 0, [], 0, {}, 0
    asks = by_a_known_book(keys, sites)
    for key, p in keys.items():
        number, image, unfree = page.get(p.strip('<>').rsplit('/', 1)[1], (0, '', ''))
        if not number:
            continue
        own = photos.get(p, ())
        good = bool(image) and not WORDS.search(image) and (image in own or named(image, key, own))
        if image and not good:
            other.append((key, image, sorted(own)[:1]))
        photo += good
        theirs = min((i for i in own if not WORDS.search(i)), default='')
        if theirs and not good:
            pictures[number] = theirs
        seen = not good and not theirs and bool(unfree) and not WORDS.search(unfree)
        fair += seen
        h, value = authors.hash32(key), number | good * PHOTO | (key in asks) * BOOK | seen * ANY
        clash += out.get(h, value) != value
        out[h] = value
    items = sorted(out.items())
    data = b'ART2' + struct.pack('>i', len(items)) + struct.pack(f'>{len(items)}I', *(h for h, _ in items)) \
        + struct.pack(f'>{len(items)}I', *(v for _, v in items)) + struct.pack('>i', len(pictures))
    for number, name in sorted(pictures.items()):
        data += struct.pack('>iH', number, len(name.encode())) + name.encode()
    with open(OUT, 'wb') as f:
        f.write(data)
    covered = {n: k for n, k in sites.items() if authors.hash32(authors.person_key(n) or '') in out}
    print(f'{len(items)} names with an article, {photo} with a photo, {len(pictures)} pages with a picture of Wikidata, {fair} with one that is not free, {clash} clashes, '
          f'{len(asks & keys.keys())} by a known book only, '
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
