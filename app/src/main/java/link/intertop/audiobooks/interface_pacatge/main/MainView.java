package link.intertop.audiobooks.interface_pacatge.main;

import android.content.Intent;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import com.arellomobile.mvp.MvpView;
import com.arellomobile.mvp.viewstate.strategy.SkipStrategy;
import com.arellomobile.mvp.viewstate.strategy.StateStrategyType;
import link.intertop.audiobooks.pojo.BookPOJO;

public interface MainView extends MvpView {

    @StateStrategyType(SkipStrategy.class)
    void openActivity(@NonNull Intent intent);

    @StateStrategyType(SkipStrategy.class)
    void showFragment(@NonNull Fragment fragment, String tag);

    @StateStrategyType(SkipStrategy.class)
    void showToast(int id);

    @StateStrategyType(SkipStrategy.class)
    void setBattaryOptimizeDisenbled(boolean b);

    @StateStrategyType(SkipStrategy.class)
    void showBooksActivity(BookPOJO bookPOJO);

    /** The book playing now, on its player. */
    @StateStrategyType(SkipStrategy.class)
    void showPlayer(BookPOJO bookPOJO);

}
