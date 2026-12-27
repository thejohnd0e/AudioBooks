package link.intertop.audiobooks.activity;

import android.app.Activity;
import android.app.SearchManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.search.PersonSearch;

/**
 * The books of a person over the search that found them: the same screen as an instance of its own, so that Back
 * returns to the results as they were. A query typed here goes back to that search.
 */
public final class PersonActivity extends SearchableActivity {

    static Intent intent(Context c, int kind, String name, PersonSearch.Trail trail) {
        return withTrail(personIntent(c, kind, name).setClass(c, PersonActivity.class), trail);
    }

    /** The search field sends a typed query as an intent to the search screen. */
    @Override
    public void startActivity(Intent intent, @Nullable Bundle options) {
        String query = Intent.ACTION_SEARCH.equals(intent.getAction()) && intent.getComponent() != null
                && SearchableActivity.class.getName().equals(intent.getComponent().getClassName())
                ? intent.getStringExtra(SearchManager.QUERY) : null;
        if (query != null) {
            searchTyped(query);
        } else {
            super.startActivity(intent, options);
        }
    }

    @Override
    protected void searchTyped(@NonNull String query) {
        setResult(Activity.RESULT_OK, new Intent().putExtra(SearchManager.QUERY, query));
        finish();
    }
}
