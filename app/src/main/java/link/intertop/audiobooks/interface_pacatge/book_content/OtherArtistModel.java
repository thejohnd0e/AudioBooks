package link.intertop.audiobooks.interface_pacatge.book_content;


import androidx.annotation.NonNull;

import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.OtherArtistPOJO;

import java.util.ArrayList;

import io.reactivex.Observable;

public interface OtherArtistModel {
    Observable<ArrayList<OtherArtistPOJO>> getOtherArtist(@NonNull BookPOJO BookPOJO);
}
