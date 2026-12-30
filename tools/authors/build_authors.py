"""Builds app/src/main/assets/people/authors.bin: when the authors lived, their countries, and the years of well-known
books (policy/AuthorFacts.java reads it for the period and country filters).

    python tools/authors/build_authors.py --fetch [table...]   # the raw tables of Wikidata (CC0) into tools/authors/raw/
    python tools/authors/build_authors.py           # raw/*.tsv + assets/people/people.bin -> authors.bin

Source: Wikidata, by the public copy at qlever.dev (query.wikidata.org times out on lists this long). Only facts under
CC0 go into the app. raw/ (170 MB) is not in git.

Who gets in: a writer of Wikidata with a Russian name and a known year of birth or death, whose name is in the built-in
lists of the sites' authors, or who has a page in MIN_LINKS Wikipedias or more. A name that two people share is the far
better known one's; when neither is, it gets the years and the countries that both have. A Russian of the past hardly
anybody has heard of, with a common surname, is UNSURE: the sites have a namesake of our days as a rule; so are those of
namesakes.txt. russian.txt adds the authors Wikidata lacks and whose names mislead; articles.txt says who is meant when it is
not the better known one; spellings.txt, whom the sites spell in another way.

Format AUT2, big-endian, so that a binary search needs no parsing:
  "AUT2", int authors, int books, int sets;
  sets x long      the sets of countries that occur, a bit each (COUNTRIES);
  authors x int    the hashes of the names (AuthorFacts.hash of the key), ascending as unsigned;
  authors x short  the year of birth (0 = unknown, below zero = BC);
  authors x short  the year of death (0 = alive or unknown);
  authors x short  which of the sets the author's countries are, and the bit UNSURE;
  books x int      the hashes of "name key|title key", ascending as unsigned;
  books x short    the year the book came out;
  int n, n x int   the hashes of the first names borne mostly by Russian authors, ascending as unsigned;
  int n, n x int   the same of the first names that tell a foreigner.
The first names tell the authors Wikidata has never heard of apart.
The keys are made exactly as PeopleList.key and TextNorm.key make them, with "э" as "е" (Габриель and Габриэль Гарсиа
Маркес); EraTest checks it on real names.
"""
import collections
import os
import re
import ssl
import struct
import sys
import time
import unicodedata
import urllib.error
import urllib.request
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
RAW = os.path.join(HERE, 'raw')
ASSETS = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'people')
OUT = os.path.join(ASSETS, 'authors.bin')
MIN_LINKS = 25
THIS_YEAR = 2026

# the states of today with the former ones, and those that say something only of a person no other state is known of:
# an empire of many nations. A country is listed when the sites have at least a handful of its authors. The order is the
# bit: policy/Country.java has the same.
STATES = {
    'RU': 'Q159 Q2305208 Q2184 Q139319 Q186096 Q170770 | Q4398229 Q61292 Q2453974 Q1108445 Q33543',
    'UA': 'Q212 Q133356 Q243610 | Q1508143 Q457167 Q212439 Q16150196 Q16746854',
    'BY': 'Q184 Q2895 Q842199 Q68678 Q76236',
    'US': 'Q30 Q258532 Q179997 Q33123248',
    'GB': 'Q145 Q174193 Q161885 Q179876 Q230791 Q22 Q25 Q26 Q21 Q107299 Q2253783 | Q8680',
    'FR': 'Q142 Q70972 Q71084 Q71092 Q58296 Q69808 Q207162 Q58326 Q63021609 | Q31929',
    'DE': 'Q183 Q1206012 Q16957 Q27306 Q43287 Q41304 Q7318 Q713750 Q153015 Q154195 Q151624 Q153136 Q164079 Q158445 Q159631 '
          'Q2227570 Q20135 Q156199 Q186320 Q1055 Q38872 Q155570 Q706018 Q315667 Q950240 Q529605 Q168651 Q278874 Q26167 '
          'Q7904317 Q2415901 Q150981 Q630163 | Q12548 Q216173',
    'IT': 'Q38 Q172579 Q4948 Q2252973 Q148540 Q170174 Q173065 Q165154 Q188586 Q154849 Q2577303 Q838931 Q153660 Q223936 '
          'Q180393 Q2268597 | Q209857 Q583038',
    'ES': 'Q29 Q217196 Q204920 Q80702',
    'PL': 'Q36 Q207272 Q172107 Q211274 Q171348 Q221457',
    'JP': 'Q17 Q188712 Q205662',
    'CN': 'Q148 Q29520 Q865 Q13426199 Q8733 Q9683 Q9903 Q7462 Q7313 Q8646 Q1054923 Q1147037 Q319460 Q1072949 Q306928 Q320930 '
          'Q7405 Q736936 Q837855 Q912068 Q35216 Q1065073 Q34756',
    'AU': 'Q408', 'AT': 'Q40 | Q28513 Q131964 Q533534',
    'AZ': 'Q227 Q131337 Q206411', 'AR': 'Q414', 'AM': 'Q399 Q139670',
    'BE': 'Q31', 'BG': 'Q219 Q121932', 'BR': 'Q155', 'HU': 'Q28 Q171150', 'GR': 'Q41', 'GE': 'Q230 Q245160 Q154667 Q195972 Q282475',
    'DK': 'Q35 Q756617', 'IL': 'Q801 | Q193714', 'IN': 'Q668 Q1775277 Q33296 Q11774 | Q129286',
    'IR': 'Q794 Q107258515 Q63158027 Q3708094 Q249578 Q12150341 Q18234383 Q83311 Q83891', 'IE': 'Q27 Q215530 Q31747 Q1140152',
    'IS': 'Q189 Q62389', 'KZ': 'Q232 Q1779823', 'CA': 'Q16', 'KG': 'Q813', 'CO': 'Q739', 'KR': 'Q884 Q423 Q28233 Q28179',
    'LV': 'Q211 Q1718221', 'LT': 'Q37 | Q523380', 'MX': 'Q96 Q170603', 'MD': 'Q217',
    'NL': 'Q55 Q29999 Q170072 Q330533 | Q157109 Q1031430', 'NZ': 'Q664', 'NO': 'Q20 | Q62623', 'PE': 'Q419',
    'PT': 'Q45 Q45670', 'RO': 'Q218 Q203493 Q2685298 Q958291 Q389004 Q10957559', 'TJ': 'Q863', 'TR': 'Q43 | Q12560',
    'TM': 'Q874', 'UZ': 'Q265 Q484195 | Q746558 Q68682', 'FI': 'Q33 Q1811029 | Q62633', 'CZ': 'Q33946 Q213 Q214 Q140359 Q42585',
    'CL': 'Q298', 'CH': 'Q39 Q23366230', 'SE': 'Q34', 'EE': 'Q191', 'ZA': 'Q258 Q193619 Q370736',
    # Serbia, Croatia, Bosnia and the others
    'YU': 'Q403 Q83286 Q191077 Q36704 Q15102440 Q224 Q215 Q225 Q236 Q221 Q241748 Q838261 Q37024 Q1290149 Q1277557 Q684030 '
          'Q701914 Q718374',
    # Greece and Rome, with Byzantium
    'OLD': 'Q1747689 Q2277 Q844930 Q12544 Q13580795 Q3606949 Q1743884 Q5843680 Q1568260 Q107557833 Q6343 Q3185305',
    'OTHER': '',
}
COUNTRIES = list(STATES)
BIT = {c: 1 << i for i, c in enumerate(COUNTRIES)}
UNSURE = 1 << 62
UNION = sum(BIT[c] for c in 'AM AZ GE KZ KG LV LT MD TJ TM UZ EE'.split())
OURS = BIT['RU'] | BIT['UA'] | BIT['BY'] | UNION
# foreign by the numbers, but on the sites they are the pen names' and the short names of Russian authors
NOT_FOREIGN = set('алекс макс диана лана марго мира мила юля лина лена таня аня катя катерина даша маша соня надя саша '
                  'настя'.split())
ENTITY = 'http://www.wikidata.org/entity/'
STATE, FORMER = ({ENTITY + q: c for c, qs in STATES.items() for q in (qs + '|').split('|')[part].split()} for part in (0, 1))
RUSSIAN, UKRAINIAN, BELARUSIAN = (ENTITY + q for q in ('Q7737', 'Q8798', 'Q9091'))
# of the subjects of the Union no republic is known of: Azerbaijani, Armenian, Georgian, Kazakh, Kyrgyz, Latvian,
# Lithuanian, Moldavian, Tajik, Turkmen, Uzbek, Estonian
LANGUAGE = {ENTITY + q: BIT[c] for q, c in {
    'Q8798': 'UA', 'Q9091': 'BY', 'Q9292': 'AZ', 'Q8785': 'AM', 'Q8108': 'GE', 'Q9252': 'KZ', 'Q9255': 'KG', 'Q9078': 'LV',
    'Q9083': 'LT', 'Q7913': 'MD', 'Q9260': 'TJ', 'Q9267': 'TM', 'Q9264': 'UZ', 'Q9072': 'EE'}.items()}
# Тарас Шевченко: Wikidata knows him only as a subject of the Empire who wrote in both languages; Хулио Кортасар: not that
# he was of Argentina
KNOWN = {f'<{ENTITY}Q134958>': BIT['UA'], f'<{ENTITY}Q174210>': BIT['AR'] | BIT['FR']}
USSR, EMPIRE, STATELESS = (ENTITY + q for q in ('Q15180', 'Q34266', 'Q223050'))

PREFIX = ('PREFIX wd: <http://www.wikidata.org/entity/> PREFIX wdt: <http://www.wikidata.org/prop/direct/> '
          'PREFIX rdfs: <http://www.w3.org/2000/01/rdf-schema#> PREFIX skos: <http://www.w3.org/2004/02/skos/core#> '
          'PREFIX wikibase: <http://wikiba.se/ontology#> ')
# writer, novelist, poet, prose writer, playwright, children's, science fiction, short stories, essayist, screenwriter,
# journalist, historian, philosopher, memoirist, author, publicist, literary critic
JOBS = ('wd:Q36180 wd:Q6625963 wd:Q49757 wd:Q12144794 wd:Q214917 wd:Q4853732 wd:Q18844224 wd:Q15949613 wd:Q11774202 '
        'wd:Q28389 wd:Q1930187 wd:Q201788 wd:Q4964182 wd:Q18939491 wd:Q482980 wd:Q3745071 wd:Q4263842')


def fetch():
    people = f'{{ SELECT DISTINCT ?p WHERE {{ VALUES ?o {{ {JOBS} }} ?p wdt:P106 ?o }} }}'
    only = [a for a in sys.argv[1:] if not a.startswith('-')]
    queries = {
        'people': f'SELECT ?p ?n (MIN(?b) AS ?by) (MAX(?d) AS ?dy) WHERE {{ {people} ?p wikibase:sitelinks ?n . '
                  f'OPTIONAL {{ ?p wdt:P569 ?b }} OPTIONAL {{ ?p wdt:P570 ?d }} }} GROUP BY ?p ?n',
        'states': f'SELECT ?p ?c WHERE {{ {people} ?p wdt:P27 ?c }}',
        'labels': f'SELECT ?p ?l WHERE {{ {people} ?p rdfs:label ?l . FILTER(LANG(?l)="ru") }}',
        # the language they wrote in or grew up with, for those of the Empire, of the Union, of Ukraine and Belarus
        'languages': f'SELECT DISTINCT ?p ?l WHERE {{ {people} VALUES ?c {{ wd:Q15180 wd:Q34266 wd:Q212 wd:Q184 }} ?p wdt:P27 ?c . '
                     f'?p wdt:P6886|wdt:P103 ?l }}',
        'alts': f'SELECT ?p ?l WHERE {{ {people} ?p skos:altLabel ?l . FILTER(LANG(?l)="ru") }}',
        'works': 'SELECT ?w ?a ?l (MIN(?d) AS ?y) (MIN(?e) AS ?y2) WHERE { ?w wdt:P50 ?a . ?w rdfs:label ?l . '
                 'FILTER(LANG(?l)="ru") OPTIONAL { ?w wdt:P577 ?d } OPTIONAL { ?w wdt:P571 ?e } } GROUP BY ?w ?a ?l',
    }
    try:  # the root certificates of Windows hold an expired twin that Python trips over
        import certifi
        trust = ssl.create_default_context(cafile=certifi.where())
    except ImportError:
        trust = ssl.create_default_context()
    os.makedirs(RAW, exist_ok=True)
    for name, query in queries.items():
        if only and name not in only:
            continue
        request = urllib.request.Request('https://qlever.dev/api/wikidata', (PREFIX + query).encode(), {
            'Content-Type': 'application/sparql-query', 'Accept': 'text/tab-separated-values',
            'User-Agent': 'authors-table-builder/1.0'})
        for attempt in range(6):
            try:
                with urllib.request.urlopen(request, timeout=300, context=trust) as answer:
                    data = answer.read()
                break
            except urllib.error.HTTPError as e:
                if e.code != 429 or attempt == 5:
                    raise
                wait = e.headers.get('Retry-After', '')
                wait = int(wait) if wait.isdigit() else 30 * 2 ** attempt
                print(name, 'asked to wait', wait, 's', flush=True)
                time.sleep(wait)
        with open(os.path.join(RAW, name + '.tsv'), 'wb') as f:
            f.write(data)
        print(name, len(data))


# ---------------------------------------------------------------- TextNorm and PeopleList, word for word

LATIN, CYRILLIC = 'aceopxybhkmt', 'асеорхувнкмт'
FOLD = str.maketrans(LATIN, CYRILLIC)
PATRONYMIC = ('ович', 'евич', 'ьич', 'ич', 'овна', 'евна', 'ична', 'ьевна')
SOFT_SIGN = re.compile(r'[ьЬ](?![^\W\d_])')


def fold(w):
    if any('\u0400' <= c <= '\u04ff' for c in w) and any(c in LATIN for c in w) \
            and not any('a' <= c <= 'z' and c not in LATIN for c in w):
        return w.translate(FOLD)
    return w


def tokens(s):
    out, word = [], []
    for c in unicodedata.normalize('NFC', s).lower() + ' ':
        if c in '\u0300\u0301':
            continue
        if c.isalpha() or unicodedata.category(c) in ('Nd', 'Mn'):
            word.append('е' if c in 'ёэ' else c)
        elif word:
            out.append(fold(''.join(word)))
            word = []
    return out


def patronymic(piece):
    return len(piece) == 1 and len(piece[0]) >= 6 and piece[0].endswith(PATRONYMIC)


def person_key(name):
    """PeopleList.key without the brackets: the words of a full name; a lone word keeps its initials after a bar."""
    pieces, initials, joined = [], set(), set()
    for piece in SOFT_SIGN.sub('', name).split():
        parts = tokens(piece)
        words = [w for w in parts if len(w) > 2]
        initials.update(w for w in parts if len(w) <= 2 and not w.isdigit())
        if words:
            pieces.append(words)
        if len(parts) >= 2 and piece.find('-') > 0:
            joined.add(''.join(parts))
    if len(pieces) >= 3:
        if patronymic(pieces[1]):
            pieces.pop(1)
        elif patronymic(pieces[-1]):
            pieces.pop()
    words = joined.union(*pieces)
    if not words and not initials:
        return None
    key = ' '.join(sorted(words))
    return key if len(words) > 1 else key + '|' + ' '.join(sorted(initials))


def full_key(name):
    """The same with the patronymic: what tells apart Алексей Николаевич and Алексей Константинович Толстой."""
    words = {w for w in tokens(SOFT_SIGN.sub('', name)) if len(w) > 2}
    return ' '.join(sorted(words)) if len(words) > 2 else None


def title_key(title):
    return ' '.join(tokens(title))


def hash32(s):
    """FNV-1a over the UTF-16 units, as AuthorFacts.hash."""
    h = 0x811C9DC5
    for c in s:
        h = ((h ^ ord(c)) * 0x01000193) & 0xFFFFFFFF
    return h


# ---------------------------------------------------------------- the tables

def rows(name):
    with open(os.path.join(RAW, name + '.tsv'), encoding='utf-8') as f:
        next(f)
        for line in f:
            yield line.rstrip('\n').split('\t')


def year(value):
    m = re.match(r'"?(-?\d+)-', value)
    return int(m.group(1)) if m else 0


def text(value):
    return value.rsplit('@', 1)[0].strip('"')


def countries(states, languages, born, died):
    mask = 0
    own = {RUSSIAN, UKRAINIAN, BELARUSIAN} & languages
    for s in states:
        if s in STATE:
            mask |= BIT[STATE[s]]
    if (USSR in states or EMPIRE in states) and languages and RUSSIAN not in languages:
        # Тарас Шевченко was the Empire's subject only
        if not mask & (OURS | BIT['PL'] | BIT['FI'] | BIT['SE']):
            # the other peoples of Russia itself, the Tatars or the Chuvash, are of Russia
            mask |= next((LANGUAGE[s] for s in sorted(languages) if s in LANGUAGE), BIT['RU'])
        return mask
    # a citizen of the Union or of the Empire and of nothing else that came out of them is a Russian author
    if USSR in states and not mask & (BIT['UA'] | BIT['BY'] | UNION):
        mask |= BIT['RU']
    if mask & (BIT['UA'] | BIT['BY']) and own == {RUSSIAN}:
        mask |= BIT['RU']  # lives there and writes in Russian
    if EMPIRE in states and not mask & (BIT['UA'] | BIT['BY'] | UNION | BIT['PL'] | BIT['FI'] | BIT['SE']):
        mask |= BIT['RU']
    if not mask:
        for s in states:
            if s in FORMER:
                mask |= BIT[FORMER[s]]
    if not mask and 0 != (died or born) < 500:
        return BIT['OLD']
    # a country that is not in the list matters only when there is none that is
    return mask or (BIT['OTHER'] if any('genid' not in s and s != STATELESS for s in states) else 0)


def site_authors():
    sys.path.insert(0, os.path.join(ROOT, 'tools', 'people'))
    sys.dont_write_bytecode = True
    import build_people
    with open(build_people.OUT, 'rb') as f:
        lists = build_people.read(f.read())
    out = collections.Counter()
    for (_, kind), entries in lists.items():
        if kind == 'authors':
            for name, _, books in entries:
                out[name] = max(out[name], books or 1)
    return out


def listed(name, mark=''):
    with open(os.path.join(HERE, name), encoding='utf-8') as f:
        lines = [line for line in f if line.strip() and not line.startswith('#')]
    return {person_key(line.lstrip('!')) for line in lines if line.startswith('!') == bool(mark)}


def corrected():
    """{name's key: person} of spellings.txt, and of articles.txt: whom the tables take for a better known namesake."""
    pairs = []
    for name in ('spellings.txt', 'articles.txt'):
        with open(os.path.join(HERE, name), encoding='utf-8') as f:
            pairs += [line.split('=') for line in f if '=' in line and line[0] not in '#?+']
    return {person_key(name): f'<{ENTITY}{item.strip()}>' for name, item in pairs}


def build():
    states = collections.defaultdict(set)
    for p, state in rows('states'):
        states[p].add(state.strip('<>'))
    languages = collections.defaultdict(set)
    for p, language in rows('languages'):
        languages[p].add(language.strip('<>'))
    people, undated = {}, {}
    for row in rows('people'):
        b, d = year(row[2]), year(row[3])
        where = KNOWN.get(row[0]) or countries(states[row[0]], languages[row[0]], b, d)
        if b or d:
            people[row[0]] = (int(row[1]), b, d, where)
        elif where:
            undated[row[0]] = (int(row[1]), where)
    names = collections.defaultdict(set)
    later = collections.defaultdict(set)
    surnames, surname = collections.Counter(), {}
    label, full = {}, collections.defaultdict(set)
    for table in ('labels', 'alts'):
        for p, name in rows(table):
            if table == 'labels':
                words = tokens(SOFT_SIGN.sub('', re.sub(r'\([^)]*\)', ' ', text(name)).split(',')[0]))
                if len(words) > 1 or ',' in name:
                    surnames[words[-1]] += 1
                    surname[p] = words[-1]
            if p in undated:
                later[person_key(re.sub(r'\([^)]*\)', ' ', text(name)))].add(p)
            if p in people:
                name = text(name)
                # "Толстой, Лев Николаевич" and "Лев Толстой (писатель)": the note in brackets is not the name
                key = person_key(re.sub(r'\([^)]*\)', ' ', name))
                if table == 'labels':
                    label[p] = key
                whole = full_key(re.sub(r'\([^)]*\)', ' ', name))
                if whole and whole != key:
                    full[key].add((whole, p))
                # another name of a single word ("Чехонте") is taken only from the main label; "Эдгар По" is two
                if key and (table == 'labels' or not key.endswith('|')):
                    names[key].add(p)
    sites = site_authors()
    wanted = {person_key(n) for n in sites}
    facts, shared = {}, 0
    whole_wanted = {full_key(n) for n in sites}
    for key, ps in names.items():
        if key not in wanted and not any(label.get(p) == key and people[p][0] >= MIN_LINKS for p in ps):
            continue
        if len(ps) > 1:
            for whole, p in full[key]:
                if p in ps and whole in whole_wanted and sum(1 for w, q in full[key] if w == whole) == 1:
                    facts[whole] = (p,) + people[p][1:]
        # whose main name this is comes before those who only used it
        best = sorted(ps, key=lambda p: (people[p][0] * (3 if label.get(p) == key else 1), p), reverse=True)
        top, rest = people[best[0]], [people[p] for p in best[1:]]
        weight = top[0] * (3 if label.get(best[0]) == key else 1)
        second = max((people[p][0] * (3 if label.get(p) == key else 1) for p in best[1:]), default=0)
        if rest and second * 2 > weight and any(abs(r[1] - top[1]) > 15 or r[3] != top[3] for r in rest
                                                 if r[0] * 6 > weight):
            # both lived in these years and are of these countries: enough for "XIX век", or nobody knows
            shared += 1
            equals = [top] + [r for r in rest if r[0] * 6 > weight]
            born = [e[1] for e in equals if e[1]]
            died = [e[2] or THIS_YEAR for e in equals]
            both = equals[0][3]
            for e in equals:
                both &= e[3]
            if born and max(born) - min(born) <= 90:
                facts[key] = ('', min(born), 0 if max(died) == THIS_YEAR else max(died), both)
            continue
        facts[key] = (best[0],) + top[1:]
    for key, ps in later.items():
        if key in wanted and key not in facts:
            best = max(ps, key=lambda p: (undated[p][0], p))
            facts[key] = (best, 0, 0, undated[best][1])
    for key, p in corrected().items():
        facts[key] = (p,) + people[p][1:]
    for key in listed('russian.txt'):
        facts.setdefault(key, ('', 0, 0, BIT['RU']))
    written = collections.Counter(row[1] for row in rows('works') if len(row) > 1)
    namesakes, certain = listed('namesakes.txt'), listed('namesakes.txt', '!')
    for key, (p, born, died, where) in list(facts.items()):
        if where and not where & OURS or not born or born > 1950:
            continue
        obscure = p in people and people[p][0] <= (6 if born < 1895 else 2) and not written[p]
        if key in namesakes or obscure and surnames[surname.get(p)] >= 5 and key not in certain:
            facts[key] = (p, born, died, where | UNSURE)
    owners = collections.defaultdict(set)
    for key, f in facts.items():
        owners[f[0]].add(key)
    books = {}
    for row in rows('works'):
        if len(row) < 5 or row[1] not in owners or '/' in row[2]:
            continue
        y = min(filter(None, (year(row[3]), year(row[4]))), default=0)
        title = title_key(re.sub(r'\([^)]*\)', ' ', text(row[2])))
        born = people.get(row[1], (0, 0))[1]
        if y and title and (not born or y > born + 8):
            for key in owners[row[1]]:
                if key not in wanted and key != label.get(row[1]):
                    continue
                k = key + '|' + title
                books[k] = min(y, books.get(k, y))
    return facts, books, first_names(people), sites, shared


def first_names(people):
    """(mostly Russian, foreign) first names: the former by the authors born since 1850."""
    ours, others, near, far = (collections.Counter() for _ in range(4))
    union = BIT['UA'] | BIT['BY'] | UNION
    for p, name in rows('labels'):
        links, born, died, states = people.get(p, (0, 0, 0, 0))
        words = tokens(SOFT_SIGN.sub('', text(name).split(',')[-1]))  # "Борисов, Владимир"
        if len(words) < 2 or len(words[0]) < 3 or not states:
            continue
        (near if states & OURS else far)[words[0]] += 1
        if born < 1850:
            continue
        if states & BIT['RU']:
            ours[words[0]] += 1
        elif not states & union:
            others[words[0]] += 1
    mostly = {n for n, k in ours.items() if k >= 3 and k >= 1.5 * others[n]}
    return mostly, {n for n, k in far.items() if k >= 2 and k >= 4 * near[n]} - mostly - NOT_FOREIGN


def pack(facts, books, names):
    def table(items):
        out, clash = {}, 0
        for key, value in items:
            h = hash32(key)
            if h in out and out[h] != value:
                clash += 1
            out[h] = value
        return sorted(out.items()), clash
    a, ca = table((k, f[1:]) for k, f in facts.items())
    b, cb = table(books.items())
    sets = sorted({v[2] & ~UNSURE for _, v in a})
    number = {s: i for i, s in enumerate(sets)}
    data = b'AUT2' + struct.pack('>iii', len(a), len(b), len(sets)) + struct.pack(f'>{len(sets)}q', *sets)
    data += struct.pack(f'>{len(a)}I', *(h for h, _ in a))
    for i in (0, 1):
        data += struct.pack(f'>{len(a)}h', *(v[i] for _, v in a))
    data += struct.pack(f'>{len(a)}H', *(number[v[2] & ~UNSURE] | (1 << 15 if v[2] & UNSURE else 0) for _, v in a))
    data += struct.pack(f'>{len(b)}I', *(h for h, _ in b)) + struct.pack(f'>{len(b)}h', *(y for _, y in b))
    for group in names:
        hashes = sorted(map(hash32, group))
        data += struct.pack(f'>i{len(hashes)}I', len(hashes), *hashes)
    return data, ca, cb


def main():
    sys.stdout.reconfigure(encoding='utf-8')
    if '--fetch' in sys.argv:
        fetch()
        return
    facts, books, names, sites, shared = build()
    data, ca, cb = pack(facts, books, names)
    with open(OUT, 'wb') as f:
        f.write(data)
    print(f'{len(facts)} names, {len(books)} books, {len(names[0])}+{len(names[1])} first names, {shared} names shared by equals, '
          f'{ca}+{cb} hash clashes; {len(data)} bytes, {len(zlib.compress(data, 9))} in the APK')
    known = sum(1 for n in sites if person_key(n) in facts)
    weight = sum(sites.values())
    print(f'authors of the sites: {known} of {len(sites)} known; by their books '
          f'{sum(k for n, k in sites.items() if person_key(n) in facts) * 100 // weight} %')
    return facts, books, names, sites


if __name__ == '__main__':
    main()
