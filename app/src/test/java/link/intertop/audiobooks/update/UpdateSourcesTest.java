package link.intertop.audiobooks.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.update.UpdateSources.Release;

import org.junit.Test;

import java.util.Arrays;

public class UpdateSourcesTest {

    @Test
    public void comparesDottedVersionsAsNumbers() {
        assertTrue(UpdateSources.compare("7.10", "7.9.1") > 0);
        assertTrue(UpdateSources.compare("7.9.1", "7.9") > 0);
        assertTrue(UpdateSources.compare("7.8", "7.9.1") < 0);
        assertEquals(0, UpdateSources.compare("7.9.0", "7.9"));
        assertEquals(0, UpdateSources.compare("7.9.1", "7.9.1"));
    }

    @Test
    public void theBetaChannelTakesTheHighestVersionOfTheFeed() {
        String feed = "<entry><link rel=\"alternate\" href=\"https://github.com/o/r/releases/tag/v8.6.0-beta1\"/></entry>"
                + "<entry><link rel=\"alternate\" href=\"https://github.com/o/r/releases/tag/v8.5.3\"/></entry>";
        assertEquals(Arrays.asList("v8.6.0-beta1", "v8.5.3"), UpdateSources.newestTags(feed));
        assertEquals("8.6.0-beta1", UpdateSources.versionOf("v8.6.0-beta1"));
        // the release of the same number wins over its beta, whatever the order of the feed
        // and each version is there once: without files of the first, the next one is offered
        assertEquals(Arrays.asList("v8.6.0", "v8.6.0-beta1", "v8.5.3"), UpdateSources.newestTags(feed + feed
                + "<link href=\"https://github.com/o/r/releases/tag/v8.6.0\"/>"
                + "<link href=\"https://github.com/o/r/releases/tag/nightly\"/>"));
        assertTrue(UpdateSources.newestTags("<feed>nothing here</feed>").isEmpty());
        assertTrue(UpdateSources.newestTags(null).isEmpty());
    }

    @Test
    public void aPreReleaseIsOlderThanItsRelease() {
        assertTrue(UpdateSources.compare("8.6.0", "8.6.0-beta1") > 0); // the beta is offered the release
        assertTrue(UpdateSources.compare("8.6.0-beta1", "8.6.0") < 0);
        assertTrue(UpdateSources.compare("8.6.0-beta2", "8.6.0-beta1") > 0);
        assertTrue(UpdateSources.compare("8.6.0-beta1", "8.5.3") > 0); // still newer than the earlier release
        assertTrue(UpdateSources.compare("8.6.1", "8.6.0-beta1") > 0);
        assertTrue(UpdateSources.compare("8.6.0-rc1", "8.6.0-beta9") > 0);
        assertEquals(0, UpdateSources.compare("8.6.0-beta1", "8.6.0-beta1"));
    }

    @Test
    public void githubReleaseComesFromTheTagAndItsChecksums() {
        String tag = UpdateSources.githubTag("https://github.com/johndoe/AudioBooks/releases/tag/v7.9.1");
        assertEquals("v7.9.1", tag);
        assertEquals("7.9.1", UpdateSources.versionOf(tag));
        assertNull(UpdateSources.versionOf("nightly"));
        assertNull(UpdateSources.githubTag("https://github.com/johndoe/AudioBooks/releases"));

        String sums = "BFA478d6d9e12d776bfe4d7e5346de708fbacce2c4aa009dc3b401bbdae596c0  ABooks++-7.9.1-release.apk\n"
                + "127ce02877793fcaaef1024c2b8607d224c75d64ba6921e7a40c1f931574fed2  ABooks++-7.9.1.aab\n";
        Release release = UpdateSources.githubRelease(tag, "7.9.1", sums);
        assertEquals("https://github.com/thejohnd0e/AudioBooks/releases/download/v7.9.1/ABooks++-7.9.1-release.apk",
                release.apkUrl);
        assertEquals("bfa478d6d9e12d776bfe4d7e5346de708fbacce2c4aa009dc3b401bbdae596c0", release.sha256);
        assertNull(UpdateSources.githubRelease(tag, "7.9.1", "127ce0  ABooks++-7.9.1.aab"));
    }
}
