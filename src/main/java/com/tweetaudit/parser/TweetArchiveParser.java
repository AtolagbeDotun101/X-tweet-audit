package com.tweetaudit.parser;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tweetaudit.model.Tweet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * TweetArchiveParser reads the tweet.js file from an X (Twitter) data archive
 * and returns a list of Tweet objects.
 *
 * ── About the tweet.js format ─────────────────────────────────────────────
 * X exports your tweets as a JavaScript file, not pure JSON.
 * The file starts with an assignment statement like:
 *
 *   window.YTD.tweets.part0 = [ { "tweet": { ... } }, ... ]
 *
 * We can't parse this directly as JSON. The trick is to strip everything
 * before the first '[' character, giving us a valid JSON array.
 *
 * ── What this class does ───────────────────────────────────────────────────
 * Step 1: Read the entire file as a String.
 * Step 2: Find the first '[' and discard everything before it.
 * Step 3: Parse the remaining text as a JSON array with Jackson.
 * Step 4: Walk each element and extract the fields we need.
 * Step 5: Return the list of Tweet objects.
 */
public class TweetArchiveParser {

    private static final Logger log = LoggerFactory.getLogger(TweetArchiveParser.class);

    // Jackson's main entry point for JSON operations.
    // ObjectMapper is thread-safe and expensive to create, so we keep one instance.
    private final ObjectMapper objectMapper;

    public TweetArchiveParser() {
        this.objectMapper = new ObjectMapper();
    }

    // ── Public API ────────────────────────────────────────────────────────

    /**
     * Parses the tweet.js file at the given path and returns all tweets found.
     *
     * @param archiveFilePath path to the tweet.js file
     * @return list of Tweet objects (may be empty but never null)
     * @throws IOException if the file cannot be read or parsed
     */
    public List<Tweet> parse(String archiveFilePath) throws IOException {
        log.info("Reading archive file: {}", archiveFilePath);

        String rawContent = readFile(archiveFilePath);
        String jsonContent = stripJavaScriptPrefix(rawContent);
        JsonNode jsonArray = parseJson(jsonContent);

        List<Tweet> tweets = extractTweets(jsonArray);
        log.info("Parsed {} tweets from archive.", tweets.size());
        return tweets;
    }

    // ── Private helpers ───────────────────────────────────────────────────

    /**
     * Step 1: Read the file into a single String.
     *
     * Files.readString is clean and handles character encoding properly.
     * It reads the whole file into memory — fine for a typical archive
     * (tens of thousands of tweets, a few MB of text).
     */
    private String readFile(String filePath) throws IOException {
        return Files.readString(Path.of(filePath));
    }

    /**
     * Step 2: Strip the "window.YTD.tweets.part0 = " JavaScript prefix.
     *
     * We find the index of the first '[' and return everything from there.
     * This turns the .js file into valid JSON.
     *
     * Example input:  "window.YTD.tweets.part0 = [{...}]"
     * Example output: "[{...}]"
     */
    String stripJavaScriptPrefix(String rawContent) {
        int startIndex = rawContent.indexOf('[');
        if (startIndex == -1) {
            throw new IllegalArgumentException(
                "Could not find '[' in the archive file. " +
                "Is this really a tweet.js file from your X archive?"
            );
        }
        return rawContent.substring(startIndex);
    }

    /**
     * Step 3: Parse the JSON string into a Jackson JsonNode tree.
     *
     * We use a "tree model" (readTree) rather than mapping to a specific class
     * because the archive JSON is complex and we only need a few fields.
     * Tree traversal is more flexible and easier to understand for learners.
     */
    private JsonNode parseJson(String jsonContent) throws IOException {
        JsonNode root = objectMapper.readTree(jsonContent);
        if (!root.isArray()) {
            throw new IllegalArgumentException(
                "Expected a JSON array in tweet.js but found: " + root.getNodeType()
            );
        }
        return root;
    }

    /**
     * Step 4 & 5: Walk each element of the JSON array, extract the fields we
     * care about, and build Tweet objects.
     *
     * Each element looks like:
     * {
     *   "tweet": {
     *     "id": "123456",
     *     "full_text": "Hello world!",
     *     "created_at": "Fri Jan 01 00:00:00 +0000 2021"
     *   }
     * }
     *
     * We use .path() instead of .get() because .path() returns a
     * MissingNode (safe) rather than null (potential NullPointerException)
     * when a field doesn't exist.
     */
    private List<Tweet> extractTweets(JsonNode jsonArray) {
        List<Tweet> tweets = new ArrayList<>();

        for (JsonNode element : jsonArray) {
            // Each element has a nested "tweet" object
            JsonNode tweetNode = element.path("tweet");

            if (tweetNode.isMissingNode()) {
                log.warn("Skipping element with no 'tweet' field: {}", element);
                continue;
            }

            try {
                Tweet tweet = buildTweet(tweetNode);
                tweets.add(tweet);
            } catch (Exception e) {
                // Don't crash the whole run for one bad record; log and continue
                log.warn("Skipping malformed tweet entry: {}", e.getMessage());
            }
        }

        return tweets;
    }

    /**
     * Builds a Tweet from a single "tweet" JSON node.
     *
     * We use .asText("") as a safe fallback — it returns an empty string
     * instead of "null" if the field is absent.
     */
    private Tweet buildTweet(JsonNode tweetNode) {
        String id        = tweetNode.path("id").asText("");
        String fullText  = tweetNode.path("full_text").asText("");
        String createdAt = tweetNode.path("created_at").asText("");

        return new Tweet.Builder()
            .id(id)
            .fullText(fullText)
            .createdAt(createdAt)
            .build();
    }
}
