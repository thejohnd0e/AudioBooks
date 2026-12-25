package link.intertop.audiobooks.interface_pacatge.book_content;

import com.arellomobile.mvp.MvpView;
import com.arellomobile.mvp.viewstate.strategy.AddToEndSingleStrategy;
import com.arellomobile.mvp.viewstate.strategy.OneExecutionStateStrategy;
import com.arellomobile.mvp.viewstate.strategy.SkipStrategy;
import com.arellomobile.mvp.viewstate.strategy.StateStrategyType;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.DescriptionPOJO;
import java.util.ArrayList;

public interface Description extends MvpView {

    @StateStrategyType(AddToEndSingleStrategy.class)
    void showProgress(boolean b);

    @StateStrategyType(AddToEndSingleStrategy.class)
    void showOtherBooks(ArrayList<BookPOJO> data);

    @StateStrategyType(AddToEndSingleStrategy.class)
    void showDescription(DescriptionPOJO description);

    @StateStrategyType(AddToEndSingleStrategy.class)
    void showOtherBooksLine(boolean b);

    @StateStrategyType(SkipStrategy.class)
    void showToast(int id);

    @StateStrategyType(SkipStrategy.class)
    void showLongToast(int id);

    /** Offers to pass the browser check of the book's site, which refused the app; the book loads again once passed. */
    @StateStrategyType(OneExecutionStateStrategy.class)
    void showSiteCheckOffer(link.intertop.audiobooks.search.Provider site);
}
