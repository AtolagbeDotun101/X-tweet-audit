package com.tweetaudit.parser;

import com.tweetaudit.model.Tweet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for TweetArchiveParser.
 * <p>
 * We use @TempDir to create real temporary files for integration-style tests
 * without needing a real X archive. JUnit 5 cleans up the temp directory
 * automatically after each test.
 * <p>
 * Test naming convention: methodUnderTest_scenario_expectedBehaviour
 */
class TweetArchiveParserTest {

    private TweetArchiveParser parser;

    @BeforeEach
    void setUp() {
        parser = new TweetArchiveParser();
    }

    // ── stripJavaScriptPrefix tests ───────────────────────────────────────

    @Test
    void stripJavaScriptPrefix_withValidPrefix_returnsJsonArrayOnly() {
        String input    = "window.YTD.tweets.part0 = [{\"tweet\":{\"id\":\"1\"}}]";
        String expected = "[{\"tweet\":{\"id\":\"1\"}}]";

        String result = parser.stripJavaScriptPrefix(input);

        assertEquals(expected, result);
    }

    @Test
    void stripJavaScriptPrefix_withNoBracket_throwsException() {
        String input = "this has no bracket at all";

        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> parser.stripJavaScriptPrefix(input)
        );

        assertTrue(exception.getMessage().contains("Could not find '['"));
    }

    @Test
    void stripJavaScriptPrefix_withAlreadyValidJson_returnsUnchanged() {
        // If the input is already a JSON array (no JS prefix), should still work
        String input = "[{\"tweet\":{\"id\":\"1\"}}]";

        String result = parser.stripJavaScriptPrefix(input);

        assertEquals(input, result);
    }

    // ── parse() integration tests ─────────────────────────────────────────

    @Test
    void parse_withValidArchiveFile_returnsCorrectTweets(@TempDir Path tempDir) throws IOException {
        // Build a minimal tweet.js that looks like the real X archive format
        String tweetJs = """
            window.YTD.tweets.part0 = [
              {
                "tweet": {
                  "id": "111",
                  "full_text": "Hello world!",
                  "created_at": "Mon Jan 01 12:00:00 +0000 2024"
                }
              },
              {
                "tweet": {
                  "id": "222",
                  "full_text": "Another tweet here.",
                  "created_at": "Tue Jan 02 12:00:00 +0000 2024"
                }
              }
            ]
            """;

        Path archiveFile = tempDir.resolve("tweet.js");
        Files.writeString(archiveFile, tweetJs);

        List<Tweet> tweets = parser.parse(archiveFile.toString());

        assertEquals(2, tweets.size());

        Tweet first = tweets.get(0);
        assertEquals("111",          first.getId());
        assertEquals("Hello world!", first.getFullText());
        assertEquals("Mon Jan 01 12:00:00 +0000 2024", first.getCreatedAt());

        Tweet second = tweets.get(1);
        assertEquals("222", second.getId());
        assertEquals("Another tweet here.", second.getFullText());
    }

    @Test
    void parse_withEmptyArchive_returnsEmptyList(@TempDir Path tempDir) throws IOException {
        String tweetJs = "window.YTD.tweets.part0 = []";
        Path archiveFile = tempDir.resolve("tweet.js");
        Files.writeString(archiveFile, tweetJs);

        List<Tweet> tweets = parser.parse(archiveFile.toString());

        assertTrue(tweets.isEmpty());
    }

    @Test
    void parse_withMissingTweetField_skipsMalformedEntry(@TempDir Path tempDir) throws IOException {
        // One valid tweet, one entry missing the "tweet" key
        String tweetJs = """
            window.YTD.tweets.part0 = [
              {
                "tweet": {
                  "id": "111",
                  "full_text": "Good tweet",
                  "created_at": "Mon Jan 01 12:00:00 +0000 2024"
                }
              },
              {
                "notATweet": {}
              }
            ]
            """;

        Path archiveFile = tempDir.resolve("tweet.js");
        Files.writeString(archiveFile, tweetJs);

        // Should parse successfully, skipping the malformed entry
        List<Tweet> tweets = parser.parse(archiveFile.toString());

        assertEquals(1, tweets.size());
        assertEquals("111", tweets.get(0).getId());
    }

    @Test
    void parse_withTweetContainingSpecialCharacters_preservesText(@TempDir Path tempDir)
            throws IOException {
        // Tweets often contain emojis, quotes, and URLs
        String tweetJs = """
            window.YTD.tweets.part0 = [
              {
                "tweet": {
                  "id": "999",
                  "full_text": "Check this out! https://example.com #tech 🚀",
                  "created_at": "Mon Jan 01 12:00:00 +0000 2024"
                }
              }
            ]
            """;

        Path archiveFile = tempDir.resolve("tweet.js");
        Files.writeString(archiveFile, tweetJs);

        List<Tweet> tweets = parser.parse(archiveFile.toString());

        assertEquals(1, tweets.size());
        assertEquals("Check this out! https://example.com #tech 🚀", tweets.get(0).getFullText());
    }
}
