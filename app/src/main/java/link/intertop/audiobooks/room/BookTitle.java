package link.intertop.audiobooks.room;

import androidx.room.ColumnInfo;

/** What tells one book from another across sites: its address, title and authors. */
public class BookTitle {
    @ColumnInfo(name = "url_book")
    public String urlBook;

    @ColumnInfo(name = "name")
    public String name;

    @ColumnInfo(name = "author")
    public String author;
}
