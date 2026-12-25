package link.intertop.audiobooks.pojo;

import androidx.annotation.NonNull;
import link.intertop.audiobooks.Consts;

public class TimeStartPOJO extends AudioPOJO {

    @Override
    public void setUrl(@NonNull String url) {
        if (!Consts.REGEXP_URL.matcher(url).matches()) {
            throw new IllegalArgumentException(
                    "Value must be url");
        }
        this.url = url;
    }
}
