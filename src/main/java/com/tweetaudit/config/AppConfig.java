package com.tweetaudit.config;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * AppConfig holds every setting the application needs to run.
 *
 * It is loaded once at startup from a JSON file (e.g. config.json) and
 * then passed around to the components that need it.
 *
 * Why a plain config file instead of environment variables?
 * → Easier for learners to understand and modify; no shell knowledge required.
 *   In production you would move sensitive fields (API keys) to env vars.
 *
 * The @JsonIgnoreProperties(ignoreUnknown = true) annotation tells Jackson to
 * silently skip any JSON fields it doesn't recognise, so future config
 * additions won't break older code.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppConfig {

    // ── Fields ────────────────────────────────────────────────────────────

    /**
     * Path to the tweet.js file inside the extracted X archive.
     * Example: "/home/you/twitter-archive/data/tweet.js"
     */
    @JsonProperty("archivePath")
    private String archivePath;

    /**
     * Your Gemini API key from https://aistudio.google.com/app/apikey
     */
    @JsonProperty("geminiApiKey")
    private String geminiApiKey;

    /**
     * Your X username (without the @), used to build tweet URLs.
     * Example: "johndoe"
     */
    @JsonProperty("twitterUsername")
    private String twitterUsername;

    /**
     * Where the output CSV file will be written.
     * Example: "flagged_tweets.csv"
     */
    @JsonProperty("outputCsvPath")
    private String outputCsvPath;

    /**
     * The criteria object that describes what makes a tweet "unaligned".
     * This is passed verbatim to Gemini as part of the audit prompt.
     */
    @JsonProperty("criteria")
    private Criteria criteria;

    /**
     * How many tweets to send to Gemini in a single API call (batch size).
     * Larger batches = fewer API calls but longer prompts.
     * Recommended: 10–20 for a good balance of speed and cost.
     */
    @JsonProperty("batchSize")
    private int batchSize = 10;

    // ── Nested class: Criteria ─────────────────────────────────────────────

    /**
     * Criteria describes exactly what kinds of tweets should be flagged.
     * These values are serialised back to JSON and included in the Gemini
     * prompt so that the model understands your personal alignment rules.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Criteria {

        /** Words or phrases that should trigger a flag if they appear in a tweet. */
        @JsonProperty("forbiddenWords")
        private List<String> forbiddenWords;

        /** When true, ask Gemini to flag tweets that sound unprofessional. */
        @JsonProperty("professionalCheck")
        private boolean professionalCheck;

        /** Describe the desired tone: e.g. "respectful and thoughtful". */
        @JsonProperty("tone")
        private String tone;

        /** When true, flag tweets that discuss political topics. */
        @JsonProperty("excludePolitics")
        private boolean excludePolitics;

        /** Free-form extra instructions passed directly to the Gemini prompt. */
        @JsonProperty("additionalInstructions")
        private String additionalInstructions;

        // Getters
        public List<String> getForbiddenWords()    { return forbiddenWords; }
        public boolean isProfessionalCheck()        { return professionalCheck; }
        public String getTone()                     { return tone; }
        public boolean isExcludePolitics()          { return excludePolitics; }
        public String getAdditionalInstructions()   { return additionalInstructions; }
    }

    // ── Static factory method ─────────────────────────────────────────────

    /**
     * Loads and returns an AppConfig by reading a JSON file from disk.
     *
     * Usage:
     *   AppConfig config = AppConfig.loadFrom("config.json");
     *
     * @param configFilePath path to the JSON config file
     * @return a fully populated AppConfig object
     * @throws IOException if the file cannot be read or is malformed JSON
     */
    public static AppConfig loadFrom(String configFilePath) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        AppConfig config = mapper.readValue(new File(configFilePath), AppConfig.class);
        config.validate();
        return config;
    }

    // ── Validation ────────────────────────────────────────────────────────

    /**
     * Checks that all required fields are present.
     * Throws a descriptive exception so the user knows exactly what is missing.
     */
    private void validate() {
        if (archivePath == null || archivePath.isBlank()) {
            throw new IllegalArgumentException("Config error: 'archivePath' is required.");
        }
        if (geminiApiKey == null || geminiApiKey.isBlank()) {
            throw new IllegalArgumentException("Config error: 'geminiApiKey' is required.");
        }
        if (twitterUsername == null || twitterUsername.isBlank()) {
            throw new IllegalArgumentException("Config error: 'twitterUsername' is required.");
        }
        if (outputCsvPath == null || outputCsvPath.isBlank()) {
            throw new IllegalArgumentException("Config error: 'outputCsvPath' is required.");
        }
        if (criteria == null) {
            throw new IllegalArgumentException("Config error: 'criteria' block is required.");
        }
    }

    // ── Getters ───────────────────────────────────────────────────────────

    public String getArchivePath()      { return archivePath; }
    public String getGeminiApiKey()     { return geminiApiKey; }
    public String getTwitterUsername()  { return twitterUsername; }
    public String getOutputCsvPath()    { return outputCsvPath; }
    public Criteria getCriteria()       { return criteria; }
    public int getBatchSize()           { return batchSize; }
}
