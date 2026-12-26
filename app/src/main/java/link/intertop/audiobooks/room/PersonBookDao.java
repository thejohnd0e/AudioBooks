package link.intertop.audiobooks.room;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface PersonBookDao {

    /** A book already seen on the person's listing stays as it was. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insert(PersonBookEntity entity);

    @Query("SELECT url_book FROM person_book WHERE kind = :kind AND person_key = :key")
    List<String> getKnownUrls(int kind, String key);

    /**
     * New books found since {@code since} that are not in the history (opened, so seen), one row per book, newest
     * first.
     */
    @Query("SELECT * FROM person_book WHERE is_new = 1 AND found_at >= :since"
            + " AND url_book NOT IN (SELECT url_book FROM history) GROUP BY url_book ORDER BY found_at DESC LIMIT :limit")
    List<PersonBookEntity> getNew(long since, int limit);

    @Query("SELECT COUNT(DISTINCT url_book) FROM person_book WHERE is_new = 1 AND found_at >= :since"
            + " AND kind = :kind AND person_key = :key AND url_book NOT IN (SELECT url_book FROM history)")
    int countNew(int kind, String key, long since);

    /**
     * Every book found as new since {@code since}, opened or not, newest first; of one kind of person when
     * {@code kind} is not -1. {@code NewReleases.unopened} makes the news of them.
     */
    @Query("SELECT * FROM person_book WHERE is_new = 1 AND found_at >= :since AND (:kind = -1 OR kind = :kind)"
            + " ORDER BY found_at DESC, id DESC")
    List<PersonBookEntity> getFresh(int kind, long since);

    /**
     * Every book opened (the history), on any site: a copy of a new book opened elsewhere makes it seen
     * ({@code NewReleases.Opened}).
     */
    @Query("SELECT url_book, name, author FROM history")
    List<BookTitle> getOpened();

    /**
     * The genre of a book seen before, which rows of earlier versions lack: the parental control can block the book
     * by it.
     */
    @Query("UPDATE person_book SET genre = :genre WHERE kind = :kind AND person_key = :key AND url_book = :url"
            + " AND genre IS NULL")
    void fillGenre(int kind, String key, String url, String genre);

    /** A book found before {@code before} is no longer news; it stays known. */
    @Query("UPDATE person_book SET is_new = 0 WHERE found_at < :before")
    void expireNew(long before);

    /** The person's books under a new key; one already there stays under the old. */
    @Query("UPDATE OR IGNORE person_book SET person_key = :key WHERE kind = :kind AND person_key = :old")
    void rekey(int kind, String old, String key);

    @Query("SELECT DISTINCT person_key FROM person_book WHERE kind = :kind")
    List<String> getPersonKeys(int kind);

    @Query("DELETE FROM person_book WHERE kind = :kind AND person_key = :key")
    void deletePerson(int kind, String key);

    @Query("DELETE FROM person_book")
    void deleteAll();
}
