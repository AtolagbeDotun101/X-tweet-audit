package com.tweetaudit.model;

/**
 * Tweet is a simple data container (a "value object") that holds
 * the fields we care about from the X archive for each tweet.
 *
 * The X archive contains many more fields (retweet counts, media, etc.)
 * but we only need these three for the audit:
 *   - id        → used to build the tweet URL
 *   - fullText  → the actual content that Gemini will analyse
 *   - createdAt → useful for context (old tweets might have outdated opinions)
 *
 * Why a plain class instead of a Java record?
 * → Records are great, but an explicit class with a Builder is easier to
 *   read and understand for someone learning Java.
 */
public class Tweet {

    private final String id;
    private final String fullText;
    private final String createdAt;

    // ── Constructor ───────────────────────────────────────────────────────

    /**
     * Private constructor — callers must use the Builder.
     * This prevents partially-constructed Tweet objects from existing.
     */
    private Tweet(Builder builder) {
        this.id        = builder.id;
        this.fullText  = builder.fullText;
        this.createdAt = builder.createdAt;
    }

    // ── Getters ───────────────────────────────────────────────────────────

    /** The numeric tweet ID (stored as a String to avoid Long overflow). */
    public String getId()        { return id; }

    /** The full tweet text, including hashtags, mentions, and links. */
    public String getFullText()  { return fullText; }

    /** The date/time the tweet was posted, as a String from the archive. */
    public String getCreatedAt() { return createdAt; }

    // ── Builder ───────────────────────────────────────────────────────────

    /**
     * The Builder pattern lets us create a Tweet step by step,
     * which is much more readable than a constructor with 3+ parameters.
     *
     * Usage:
     *   Tweet tweet = new Tweet.Builder()
     *       .id("123456")
     *       .fullText("Hello world!")
     *       .createdAt("Mon Jan 01 00:00:00 +0000 2020")
     *       .build();
     */
    public static class Builder {
        private String id;
        private String fullText;
        private String createdAt;

        public Builder id(String id) {
            this.id = id;
            return this;
        }

        public Builder fullText(String fullText) {
            this.fullText = fullText;
            return this;
        }

        public Builder createdAt(String createdAt) {
            this.createdAt = createdAt;
            return this;
        }

        /** Validates and constructs the immutable Tweet. */
        public Tweet build() {
            if (id == null || id.isBlank()) {
                throw new IllegalStateException("Tweet must have an id.");
            }
            if (fullText == null) {
                throw new IllegalStateException("Tweet must have fullText.");
            }
            return new Tweet(this);
        }
    }

    @Override
    public String toString() {
        // Truncate long tweets in log output for readability
        String preview = fullText.length() > 60
            ? fullText.substring(0, 60) + "..."
            : fullText;
        return "Tweet{id='" + id + "', text='" + preview + "'}";
    }
}
