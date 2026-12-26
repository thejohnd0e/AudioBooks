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
- `namesakes.txt`: names of the past that on the sites belong to a writer of our days; a `!` marks the opposite.
