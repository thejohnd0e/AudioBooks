# Years and countries of the authors

`build_authors.py` makes `app/src/main/assets/people/authors.bin` for the app's filter by years and country (see
"Years and countries" in [`docs/howto.md`](../../docs/howto.md)). The data are from Wikidata (CC0).

```bash
python tools/authors/build_authors.py --fetch   # downloads the tables to raw/ (about 210 MB, not in git)
python tools/authors/build_authors.py           # builds the file
```

`--fetch` needs the `certifi` package and may take a few minutes: the server asks to wait between large requests.
After a rebuild run `EraTest`. A person Wikidata describes wrongly is corrected in `KNOWN` of the script.

Kept by hand, one name a line; rebuild after a change:

- `russian.txt`: authors who write in Russian under a foreign-looking name and are not in Wikidata.
- `spellings.txt`: names the sites spell a letter apart from Wikidata ("Лернет-Холениа"), and who is meant.
- `namesakes.txt`: names of the past that on the sites belong to a writer of our days; a `!` marks the opposite.

## Their articles in Wikipedia

`build_articles.py` makes `app/src/main/assets/people/articles.bin`: which article of the Russian Wikipedia the card
«Об авторе» on a book's page opens. It goes by the same tables, so run it after `build_authors.py`.

```bash
python tools/authors/build_articles.py --fetch   # the people's pictures and descriptions, Wikidata (CC0)
python tools/authors/build_articles.py --pages   # the pages' numbers, a dump of Wikipedia (62 MB, kept in raw/)
python tools/authors/build_articles.py           # builds the file
```

`articles.txt` is kept by hand: whose the name is when a better known namesake would get it, and who is asked for a known
book. New people in it need `--pages` again. After a rebuild run `AuthorArticlesTest`. The app itself asks Wikipedia for the article and the photo when a book is opened.
