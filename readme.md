# ABooks++

**English** · [Русский](readme.ru.md)

[![Build](https://github.com/thejohnd0e/AudioBooks/actions/workflows/build.yml/badge.svg?branch=master)](https://github.com/thejohnd0e/AudioBooks/actions/workflows/build.yml)
[![Latest release](https://img.shields.io/github/v/release/thejohnd0e/AudioBooks?sort=semver&label=release)](https://github.com/thejohnd0e/AudioBooks/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/thejohnd0e/AudioBooks/total?label=downloads&logo=github)](https://github.com/thejohnd0e/AudioBooks/releases)
[![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B%20%2F%20TV-3DDC84?logo=android&logoColor=white)](#requirements)
[![Catalogs](https://img.shields.io/badge/catalogs-31%20sources-007ACC)](#book-sources)

**Make room for books in your everyday life.** ABooks++ is a free Android app for discovering and listening to audiobooks from 31 online catalogs. Enjoy a story on your commute, download a book before a trip, or fall asleep listening with a sleep timer.

[Website](https://abooks.intertop.link/) · [Download](https://github.com/thejohnd0e/AudioBooks/releases/latest) · [Report an issue](https://github.com/thejohnd0e/AudioBooks/issues)

## Video

<a href="https://thejohnd0e.github.io/abooks-video/overview.mp4"><img src="docs/assets/screenshots/video.webp" width="220" alt="Watch the overview of ABooks++"></a>

[Watch the two-minute overview](https://thejohnd0e.github.io/abooks-video/overview.mp4) (in Russian): search, the player, the sleep timer, downloads, shelves, and sharing a book with a friend. Everything the app can do is in the [full tour, 6 minutes](https://thejohnd0e.github.io/abooks-video/full.mp4).

## Screenshots

<table>
  <tr>
    <th>Book catalog</th>
    <th>Book page</th>
    <th>Player</th>
  </tr>
  <tr>
    <td><a href="docs/assets/screenshots/books_list.png"><img src="docs/assets/screenshots/books_list.png" width="220" alt="Audiobook catalog with covers, titles, authors, narrators, and durations; the book in the player at the bottom"></a></td>
    <td><a href="docs/assets/screenshots/book_page.png"><img src="docs/assets/screenshots/book_page.png" width="220" alt="Book page: how much is listened to, the Continue button, download, share, the synopsis and an article about the author"></a></td>
    <td><a href="docs/assets/screenshots/player.png"><img src="docs/assets/screenshots/player.png" width="220" alt="Player: a large cover, seeking, sleep timer, sound, speed, bookmark and car mode"></a></td>
  </tr>
  <tr>
    <th>Main menu</th>
    <th>Source management</th>
    <th>Settings</th>
  </tr>
  <tr>
    <td valign="top"><a href="docs/assets/screenshots/main_menu.png"><img src="docs/assets/screenshots/main_menu.png" width="220" alt="Navigation drawer to books, genres, authors, narrators, sources, favorites, history, and downloads"></a></td>
    <td valign="top"><a href="docs/assets/screenshots/available_sources.png"><img src="docs/assets/screenshots/available_sources.png" width="220" alt="Source list with response times, health status, and proxy toggle"></a></td>
    <td valign="top"><a href="docs/assets/screenshots/settings.png"><img src="docs/assets/screenshots/settings.png" width="220" alt="Settings grouped into appearance, playback, sources, downloads, favorites, backup, and general"></a></td>
  </tr>
</table>

<details>
<summary>Contents</summary>

- [Video](#video)
- [Screenshots](#screenshots)
- [What you can do](#what-you-can-do)
- [Book sources](#book-sources)
- [Requirements](#requirements)
- [Credits](#credits)

</details>

## What you can do

<!-- Checked against ABooks++ 9.1.1 -->

- **Explore 31 audiobook catalogs.** Browse by genre, author, or narrator; search across as many of them as you like at once (13 are on by default); explore series, other narrations, mirrors, and recommendations where available.
- **Only what interests you.** In **Settings → Hide** (`Настройки → Не показывать`) you can hide for good genres, authors, narrators, series, single books, books with unwanted words, and the ones you have finished: they leave the catalogs, the tops, and the new releases. You see how many books are hidden and why, favorite authors can always be shown, and one checkbox turns the whole filter off for a while. Favorites, history, and downloads stay as they are.
- **Pick by time and country.** «Фильтр → Время и страна» in the catalogs and in the list of authors leaves only the 19th century or France, for example. The year is the book's own; when it is unknown, the app goes by the author's lifetime.
- **Only what can be listened to.** The app checks the books by itself: those taken down, and those of which a site keeps only a trial, stay out of the catalogs, the search, the new releases and the list of recordings. The search keeps only what you asked for and understands typos, words in any case and names in Latin letters. When a book has been taken down by the rights holder, **Find on other sites** (`Найти на других сайтах`) looks for it elsewhere in one tap, from favorites too.
- **Whole series.** Download a series in one tap, with progress, pause, and resume, or put all of it on a shelf at once. When a book of a series ends, the player offers the next one (on sites that number the books of a series); it never starts by itself. The card shows the book's number, and sorting by series puts the books in order.
- **Book reviews from LitRes, FantLab & LiveLib.** Dedicated **Reviews** (`Рецензии`) tab on the book screen showing text-book reviews with matched book title, rating, collapsible long reviews, and pagination — kept separate from audiobook **Comments** (`Комментарии`). Configure source priority and toggles in **Settings → Sources & network → Book reviews**.
- **Cloud synchronization & backup.** Seamlessly sync your library between devices via **Google Drive** — syncs favorites with their shelves, history, exact playback positions (chapter and second), bookmarks, listened marks, favorite authors and narrators, chapter durations, and app settings. You sign in with a short code on Google's site, so the sync **works without Google services too**: on Huawei phones, car head units, and TV boxes without Google Play. You can also enable an auto-updating visible list of finished books in `AudioBooks/` on Google Drive (CSV, Markdown, or TXT), plus offline local JSON backup and restore, with your place in the books; a backup of the old AudioBooks 7 app is accepted too. The equalizer and the volume boost stay each device's own.
- **Listen online or offline.** Stream directly or download full audiobooks in one tap (or save specific chapters, with auto-export to MP3/M4A). Downloads are sorted into folders by a ready or your own pattern: author, narrator, series, title. Dedicated «Downloaded» section and offline filter to listen with zero internet connection.
- **Your own audiobooks.** Put each book in its own folder inside the download folder (**Settings → Downloads**) and it appears in the «Downloaded» section with the cover from that folder; chapter titles, author, and narrator come from the file tags when there are any. The chapters inside an m4b file are listed one by one; opus and mka files play too.
- **Network folders.** Play books straight from a computer or NAS in the home network (SMB 2/3), without downloading them: the app finds the servers itself, folders open as in a file manager, a folder with audio is a book, and the search finds books and authors in all the connected folders at once. Any of them can be downloaded to listen away from home, or deleted from the server with a long press.
- **Radio.** Live streams of the Staroe Radio site: radio plays and readings, children's tales, and music of past years. It plays with the screen off, has its own sleep timer, and shares the equalizer with the books; the book pauses meanwhile. The section can be removed from the menu.
- **Shelves & new releases.** Mark a book, its author, narrator and series with a star on the book's page. Sort Favorites into shelves of your own and download a whole shelf at once. Follow authors, narrators, and series: their new books appear on the Continue screen.
- **Continue listening, bookmarks & listening stats.** Track listened/remaining progress right on the book card, mark books as listened manually, save bookmarks with one tap in the player (a long press opens all the bookmarks of the book), dismiss items from Continue Listening (including Android TV home channel), see new-release counts for favorite authors and narrators, and view listening statistics with a clickable list of finished books (including completion dates) and manual export (finished books or full history) to CSV, Markdown (`.md`), or TXT via Save or Share.
- **Notes and a diary.** Add a note to any book: whether you liked it, who recommended it. It is shown on the book's page and in the lists, the search in Favorites and History looks through it, and it goes into the exported list of books.
- **Modern, polished interface.** Calm cards: the title, the author, the narrator, and how much is listened to, shown by a tint and a percent. A list or a 2-column grid. The book you are listening to always stays at the bottom of the screen: one tap opens the player, another pauses it. Names of authors and narrators are in one order everywhere, first name or surname first, as you choose in the settings. Lists, articles and windows slide open smoothly; on an old device the animation can be turned off.
- **The book's page & player.** The page has one main button that tells the place you will continue from, with Download and Share at its sides. It shows how much is listened to and how much is left, and the synopsis folds. In the player the whole cover is a Play/Pause button on a background in its own colors, while the chapters, the bookmarks, the speed and the sleep timer open upwards, right under the thumb. Below the synopsis are series cards and a «Similar books» row (with separate rows for the author's other books, the narrator's other books and the series when the site splits them).
- **About the author.** On a phone and a tablet an article about the author from Wikipedia stands under the synopsis: its beginning is seen at once, a tap opens all of it right on the page. What you have read opens offline too. The article or just the photo can be turned off in the settings.
- **AI helper.** The «Ask AI» button on the book's page opens a list of questions: «About the book» tells about it without spoilers, «Similar books» suggests six similar ones, and «What else to listen to or read?» in Favorites picks books from your list, and on a shelf the AI suggests what else to add to it. Add **questions of your own** or take ready ones (the reading order of the series, the characters without spoilers, the author), each with an AI of your choice. ChatGPT, Claude, Grok, Perplexity, Gemini, DeepSeek, Qwen or Kimi can answer; the list marks which are installed and which work without a VPN; your pick is remembered and can be changed in the same window; only the title and the author of the book go into the question. **To get an answer, sign in to your account in the AI app or on its website in the browser first.**
- **Comfortable playback bar & smart audio controls.** Bottom player bar (76dp) with enlarged touch targets (44×44dp and 48×48dp Play/Pause button with accent circle), top chapter progress indicator, the time in large digits while the bar is dragged, playback speed up to 4× and **voice pitch** (lower or higher without changing the pace) with − and + buttons for fine steps (from 0.01), kept for each book (a new book starts at 1×) or one speed for all books, the exact time of the whole book (played, total, and left), configurable seek step (10 / 20 / 30 / 45 s) and long-seek buttons (1 / 2 / 5 min), a way back after an accidental chapter change, seeking instead of changing the chapter with the buttons of headphones, a steering wheel, and a remote, skip silence, flip face-down to pause, a sleep timer with the time left on the player's button and in a notification, a stop after long playing untouched (1–4 hours). Car mode: a large cover, a background in its colors, the percent and the time left in the book, big buttons, and a bar to seek with.
- **Sound made for a voice.** The built-in equalizer sounds the same on every device: the Voice Boost preset makes words clearer, the boost makes a quiet recording up to 3.5 times as loud to the ear without crackling and is kept for each book, leveling brings quiet and loud places closer, and «3D» adds the sound of a room or a hall. While the equalizer is off, another one installed on the device can process the book.
- **Color palettes.** A dark interface with four calming palettes (**Sage**, **Umber**, **Steel**, **Onyx**), plus a full color wheel picker for completely custom background, surface, and accent colors.
- **Choose the cover.** Book menu ⋮ → «Сменить обложку» (Change cover): covers of the same book from other sites, a Yandex or Google image search, or a picture from your gallery; the original is one tap away. Covers found on sites or on the web also reach your other devices through the cloud.
- **Share a book.** The Share button stands on the book's page beside Listen (and in the ⋮ menu): your friend gets the title, the author and a link to a page with the cover, where they can install ABooks++ and open that very book. With the app installed, the link opens the book in it. A book and the app itself can also be shown as a QR code, from a TV screen too.
- **Reach blocked catalogs.** Your own proxy for catalog pages, audio streaming, downloads, and book covers when sources are restricted in your country, complete with live latency and reachability status per source.
- **Clear errors.** When a book or a catalog does not open, the app says why in a few words and offers to try again or to choose another site. An error report is sent only when you tap the button, its whole text is shown first, and there is no name or email in it.
- **Updates, widgets & parental controls.** Direct GitHub updates with a concise «What's New» changelog, launcher widget support, and PIN-protected parental controls for settings and 18+ content.
- **Big screens & Android TV.** Fully adapted for Android smartphones (screens from 3.4″, 480×800), tablets (portrait and landscape layouts), and Android TV with full D-pad remote navigation.

## Book sources

The app connects to **31 audiobook catalogs**:

> **Akniga**, **Книга в ухе**, **ИзиБук**, **AudioBook-mp3**, **База Книг**, **Книгоблуд**, **Audioboo**, **Отрубин**, **Полекниг**, **уКниг**, **Аудиокниги.fun**, **Aknig.xyz**, **Аудиокнига Life**, **Aknigi24**, **Lis10book**, **Audiokniga.one**, **Библус**, **Audiokniga-online**, **Slushat-knigi**, **Audioknigi.pro**, **Bookish**, **Golosknig**, **Голосом**, **ЯКнига**, **BookInfo**, **Audio-kniga.biz**, **База Книг (info)**, **4Read (укр)**, **Akniga.me**, **Азбука веры**, and **Старое радио**.

- Switch the browsing catalog in **Drawer → Sources** (`Источники`) or **Settings → Sources & network** (`Настройки → Источники и сеть`).
- Choose and order the sources for simultaneous search in **Settings → Sources & network → Manage sources** (`Управление источниками`): 13 are on by default, and you can turn on all 31.
- Check catalog response times and server health in the **Sources** screen.

## Requirements

| | |
|---|---|
| **Device** | Android phone, tablet, or TV running **Android 7.0 or later** (API 24+) |
| **Network** | Internet connection for browsing, streaming, and downloading books |
| **Storage** | Sufficient free storage for offline audiobooks |
| **App language** | Russian |
| **Package name** | `link.intertop.audiobooks` (debug: `link.intertop.audiobooks.debug`) |

## Credits

Developed and maintained by [thejohnd0e](https://github.com/thejohnd0e).
