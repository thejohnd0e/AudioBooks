"""Builds app/src/main/assets/people/order.bin: what tells the first name from the surname (policy/PersonNames.java).

Run after people.bin or authors.bin changes, with python 3 and no packages:
    python -I tools/people/build_order.py

A half of the sites write "Стивен Кинг", the other half "Кинг Стивен", each much the same way all through. So a person
found on several sites has votes for both parts of the name. The names most sites agree on teach which words are first
names; those the rules of PersonNames then get wrong or cannot tell are kept one by one.

Format ORD1, big-endian: "ORD1"; int n, n x int: the hashes (FNV-1a) of the first names, ascending as unsigned; int n,
n x int: the same of "first name|surname" of the names kept one by one. norm(), core() and rule() are the twins of the
Java ones: keep them in step.
"""
import collections
import os
import re
import struct
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import build_people  # noqa: E402

ASSETS = os.path.dirname(build_people.OUT)
OUT = os.path.join(ASSETS, 'order.bin')

PARTICLES = set('де ди да дю дел делла ла ле ван вон фон тен тер ел ал бен ибн мак сан сент дос ден дер'.split())  # by norm()
SURNAMES = ('ов', 'ев', 'ова', 'ева', 'ский', 'ская', 'цкий', 'цкая', 'енко', 'дзе', 'швили', 'чук')
ADJECTIVES = ('ый', 'ий', 'ой', 'ая', 'яя')
PATRONYMIC = ('ович', 'евич', 'ьич', 'овна', 'евна', 'ична', 'инична', 'ыч')
NOBODY = ('неизвест', 'народн', 'сборник', 'коллектив', 'фольклор', 'автор', 'разные', 'подборк', 'антологи', 'писател',
          'театр', 'студи', 'групп', 'радио', 'клуб', 'проект', 'журнал', 'издател', 'команд', 'артист', 'актер', 'сказк', 'искусственн')
NICK = {'чтец', 'диктор', 'голос', 'книг', 'ии', 'просто', 'тетя', 'дядя', 'дед', 'баба', 'мастер', 'доктор', 'отец', 'кот'}


def hash32(text):
    h = 0x811C9DC5
    for c in text:
        h = ((h ^ ord(c)) * 0x01000193) & 0xFFFFFFFF
    return h


def norm(word):
    word = word.lower().replace('ё', 'е').replace('э', 'е')
    word = ''.join(c for c in word if c.isalpha() or c == '-').strip('-')
    return word[:-1] if word.endswith('ь') else word


def is_initial(token):
    parts = [p for p in re.split(r'[.\-]', token) if p]
    return len(token) == 1 or '.' in token and all(len(p) <= 2 for p in parts)


def core(name):
    """The words that make the order out: no initials, no patronymic; None when it is not a person's name."""
    tokens = name.split()
    if not 1 < len(tokens) < 7 or any(c.isdigit() or c in '()[]"«»:' for c in name):
        return None
    words = [norm(t) for t in tokens if not is_initial(t)]
    if not words or not all(words) or any(w in NICK or w.startswith(NOBODY) for w in words) or not re.search('[а-я]', words[0]):
        return None
    if len(words) == 3:
        for i in (1, 2):
            if len(words[i]) > 5 and words[i].endswith(PATRONYMIC):
                del words[i]
                break
    return words


def splits(words, surname_first):
    """The (first name, surname) pairs a name written in that order may mean."""
    for i in range(1, len(words)):
        a, b = ' '.join(words[:i]), ' '.join(words[i:])
        yield (b, a) if surname_first else (a, b)


def nick(words, first):
    """"Пожилой Ксеноморф", but not "Чёрный Саша"."""
    return len(words) == 2 and any(len(w) > 4 and w.endswith(ADJECTIVES) and not w.endswith(SURNAMES) and not first(w) and not first(o)
                                   for w, o in (words, words[::-1]))


def rule(words, first):
    """(first name, surname) by the rules alone, or None."""
    units = []
    for w in reversed(words):  # "ле гуин" is one word
        if w in PARTICLES and units:
            units[0] = w + ' ' + units[0]
        else:
            units.insert(0, w)
    if len(units) < 2:
        return None
    given = [first(u) for u in units]
    if len(units) == 2:
        if given[0] != given[1]:
            return (units[0], units[1]) if given[0] else (units[1], units[0])
        ends = [len(u) > 4 and u.endswith(SURNAMES) for u in units]
        if not given[0] and ends[0] != ends[1]:
            return (units[1], units[0]) if ends[0] else (units[0], units[1])
        return None
    if given[0] and not given[-1]:
        return ' '.join(units[:-1]), units[-1]
    if not given[0] and all(given[1:]):
        return ' '.join(units[1:]), units[0]
    start = rule(units[:2], first)
    if start and start[1] == units[0]:  # "Толкин Джон" of "Толкин Джон Рональд Руэл"
        return ' '.join(units[1:]), units[0]
    return None


def wikidata():
    """The hashes of the first names of authors.bin."""
    d = open(os.path.join(ASSETS, 'authors.bin'), 'rb').read()
    authors, books, sets = struct.unpack('>iii', d[4:16])
    at, out = 16 + 8 * sets + 10 * authors + 6 * books, set()
    for _ in range(2):
        n, = struct.unpack_from('>i', d, at)
        out.update(struct.unpack_from(f'>{n}I', d, at + 4))
        at += 4 + 4 * n
    return out


def main():
    known = wikidata()
    lists = build_people.read(open(build_people.OUT, 'rb').read())
    names = collections.defaultdict(collections.Counter)  # row -> the names of both of its lists, with their books
    for (row, _), entries in lists.items():
        for name, _, books in entries:
            names[row][name] += max(books, 1)
    votes = collections.defaultdict(lambda: collections.defaultdict(lambda: [0, 0]))
    for row, those in sorted(names.items()):
        spelt = collections.defaultdict(collections.Counter)  # person -> the orders of the words -> books
        for name, books in those.items():
            words = core(name)
            if words and len(words) > 1:
                spelt[tuple(sorted(words))][tuple(words)] += books
        # "Чайлд Ли" of one book is a slip beside "Ли Чайлд" of eighty: a site votes once
        cores = [c for ways in spelt.values() for c, books in ways.items() if 2 * books > max(ways.values())]
        both = collections.Counter((hash32(c[0]) in known, hash32(c[1]) in known) for c in cores if len(c) == 2)
        surname_first = both[False, True] > both[True, False]
        print(f'{row:18} {"Кинг Стивен" if surname_first else "Стивен Кинг"} '
              f'{max(both[False, True], both[True, False]) / (both[False, True] + both[True, False]):.1%}')
        for c in cores:
            for pair in splits(c, surname_first):
                votes[tuple(sorted(c))][pair][surname_first] += 1
    sure = {}
    for person, pairs in votes.items():
        ranked = sorted(pairs.items(), key=lambda p: (-sum(p[1]), p[0][1].count(' '), p[0]))
        (best, (a, b)), rest = ranked[0], ranked[1:]
        second = max((sum(v) for _, v in rest), default=0)
        # seen both ways round, by the habits of two sites: a proof by itself; "a b|c" and "a|b c" share the votes of one
        if a + b >= 3 * second and (a + b >= 3 or a and b) or len(person) > 2 and a and b and (
                a + b > second or ' ' not in best[1]):
            sure[person] = best, a + b
    with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'order.txt'), encoding='utf-8') as f:
        for line in f:
            if '|' in line and line[0] != '#':
                pair = tuple(' '.join(map(norm, part.split())) for part in line.strip().split('|'))
                sure[tuple(sorted(' '.join(pair).split()))] = pair, 9
    given, family = collections.Counter(), collections.Counter()
    for (g, s), _ in sure.values():
        if ' ' not in g + s:
            given[g] += 1
            family[s] += 1
    words = set(given) | set(family) | {w for p in votes for w in p}
    first = {w for w in words if (given[w] > 1 or hash32(w) in known) and given[w] >= 2 * family[w]}
    hashes = {hash32(w) for w in first} | (known - {hash32(w) for w in words})
    count, kept = collections.Counter(), set()
    for person, (best, n) in sure.items():
        if nick(person, lambda w: hash32(w) in hashes):
            count['nicknames'] += 1
            continue
        got = rule([*best[0].split(), *best[1].split()], lambda w: hash32(w) in hashes)
        back = rule([*best[1].split(), *best[0].split()], lambda w: hash32(w) in hashes)
        if got == best and back == best:
            count['by the rules'] += 1
        else:
            count['unsure' if got is None else 'wrong'] += 1
            kept.add(hash32('|'.join(best)))
    print(len(sure), 'sure names:', dict(count), '; first names', len(hashes))
    rest = collections.Counter()
    for person, pairs in votes.items():
        if person not in sure:
            best = max(pairs, key=lambda p: sum(pairs[p]))
            got = rule(best[0].split() + best[1].split(), lambda w: hash32(w) in hashes)
            rest['unsure' if got is None else 'agree' if got == best else 'other'] += 1
    print('the rest, against the habit of their site:', dict(rest))
    data = b'ORD1' + b''.join(struct.pack(f'>i{len(s)}I', len(s), *sorted(s)) for s in (hashes, kept))
    with open(OUT, 'wb') as f:
        f.write(data)
    print(OUT, len(data), 'bytes')
    return sure, votes, hashes


if __name__ == '__main__':
    main()
