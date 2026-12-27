package link.intertop.audiobooks.model;


import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import link.intertop.audiobooks.AutorsSearchABMP3;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.interface_pacatge.searchable.SearchableModel;
import link.intertop.audiobooks.net.SiteHttp;
import link.intertop.audiobooks.pojo.GenrePOJO;
import link.intertop.audiobooks.pojo.SearcheblPOJO;
import link.intertop.audiobooks.pojo.SearchebleArrayPOJO;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.search.Sources;
import link.intertop.audiobooks.search.SearchUrls;
import io.reactivex.Observable;
import io.reactivex.Single;
import io.reactivex.schedulers.Schedulers;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

/** Author and series chips above the search results: every source independent, none blocks the others. */
public class SearchebleModel implements SearchableModel {

    /** As long as a site's book search may take: Книга в ухе needs two requests (its search, then all authors). */
    private static final long TIMEOUT_SECONDS = 20;

    @Override
    public Observable<SearcheblPOJO> chips(SharedPreferences preferences, String query) {
        List<Single<SearcheblPOJO>> sources = new ArrayList<>();
        if (Sources.isActive(Provider.KNIGAVUHE) && preferences.getBoolean(Provider.KNIGAVUHE.prefKey, true)) {
            sources.add(Single.fromCallable(() -> getSearcheblPOJO(
                    SearchUrls.url(Provider.KNIGAVUHE, SearchUrls.Category.BOOKS, query, 1))));
        }
        if (Sources.isActive(Provider.ABMP3) && preferences.getBoolean(Provider.ABMP3.prefKey, true)) {
            sources.add(Single.fromCallable(() -> abmp3Authors(query)));
        }
        List<Observable<SearcheblPOJO>> bounded = new ArrayList<>();
        for (Single<SearcheblPOJO> source : sources) {
            bounded.add(source.subscribeOn(Schedulers.io())
                    .timeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .onErrorReturnItem(new SearcheblPOJO())
                    .toObservable());
        }
        return Observable.merge(bounded);
    }

    private static SearcheblPOJO abmp3Authors(String query) throws IOException {
        SearcheblPOJO pojo = new SearcheblPOJO();
        ArrayList<SearchebleArrayPOJO> authors = new ArrayList<>();
        String url = SearchUrls.url(Provider.ABMP3, SearchUrls.Category.AUTHORS, query, 1);
        for (GenrePOJO genrePOJO : new AutorsSearchABMP3().getAutors(url, 1).items) {
            add(authors, genrePOJO.getName(), genrePOJO.getUrl());
        }
        pojo.setAutorsList(authors);
        return pojo;
    }

    /** Adds a chip unless its name or URL is unusable (the POJO constructor throws on both). */
    private static void add(ArrayList<SearchebleArrayPOJO> list, String name, String url) {
        try {
            list.add(new SearchebleArrayPOJO(name, url));
        } catch (RuntimeException ignored) {
        }
    }

    /** How a block's "show all" page is fetched; a test answers from memory. */
    interface Pages {
        Document get(String url) throws IOException;
    }

    /** The licensed catalog mixed into the site's own search: books for sale, nothing of theirs can be listened to. */
    private static boolean isPaid(String href) {
        return href.startsWith("/paid/");
    }

    public SearcheblPOJO getSearcheblPOJO(@NonNull String url) throws IOException {
        return blocks(SiteHttp.get(url), SiteHttp::get);
    }

    /** The authors, readers and series Книга в ухе lists above its results, without its paid ones. */
    static SearcheblPOJO blocks(Document doc, Pages pages) throws IOException {
        SearcheblPOJO searcheblPOJO = new SearcheblPOJO();
        Element root = doc.getElementById("search_blocks");
        if (root == null) {
            return searcheblPOJO;
        }
        for (Element block : root.getElementsByClass("search_block_wrap")) {
            Element titleElement = block.selectFirst(".search_block_title");
            if (titleElement == null) {
                continue;
            }
            String title = titleElement.text();
            ArrayList<SearchebleArrayPOJO> list = new ArrayList<>();
            Element allResults = block.selectFirst(".search_block_all_results_link");
            if (allResults == null || isPaid(allResults.attr("href"))) {
                for (Element item : block.getElementsByClass("search_block_item")) {
                    Element a = item.selectFirst("a");
                    if (a != null && !isPaid(a.attr("href"))) {
                        add(list, item.text(), Url.SERVER + a.attr("href") + "?page=");
                    }
                }
            } else {
                Document searchDoc = pages.get(Url.SERVER + allResults.attr("href"));
                Elements items = searchDoc.select(".common_list .common_list_item");
                for (Element item : items) {
                    Element a = item.selectFirst(".author_item_name");
                    if (a == null || isPaid(a.attr("href"))) {
                        continue;
                    }
                    String name = a.text();
                    Element subName = item.selectFirst(".author_item_subname");
                    if (subName != null) {
                        name += " " + subName.text().trim();
                    }
                    add(list, name, Url.SERVER + a.attr("href") + "?page=");
                }
            }
            if (title.contains("автор")) {
                searcheblPOJO.setAutorsList(list);
            } else if (title.contains("исполнител")) {
                searcheblPOJO.setReadersList(list);
            } else if (title.contains("цикл")) {
                searcheblPOJO.setSeriesList(list);
            }
        }
        return searcheblPOJO;
    }
}
