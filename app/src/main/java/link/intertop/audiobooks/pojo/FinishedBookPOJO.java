package link.intertop.audiobooks.pojo;

/** A book listened to its end in a backup (model.ListenStore). */
public class FinishedBookPOJO {
    private String urlBook;
    private long finishedAt;
    private String name;
    private String author;
    private String artist;
    private String series;
    private String time;

    public FinishedBookPOJO() {
    }

    public FinishedBookPOJO(String urlBook, long finishedAt) {
        this.urlBook = urlBook;
        this.finishedAt = finishedAt;
    }

    public FinishedBookPOJO(String urlBook, long finishedAt, String name, String author, String artist,
            String series, String time) {
        this.urlBook = urlBook;
        this.finishedAt = finishedAt;
        this.name = name;
        this.author = author;
        this.artist = artist;
        this.series = series;
        this.time = time;
    }

    public String getUrlBook() {
        return urlBook;
    }

    public long getFinishedAt() {
        return finishedAt;
    }

    public String getName() {
        return name;
    }

    public String getAuthor() {
        return author;
    }

    public String getArtist() {
        return artist;
    }

    public String getSeries() {
        return series;
    }

    public String getTime() {
        return time;
    }
}
