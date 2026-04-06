package com.tweetaudit.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tweetaudit.config.AppConfig;
import com.tweetaudit.model.AuditResult;
import com.tweetaudit.model.Tweet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * GeminiAuditService is responsible for:
 *   1. Building a structured prompt that tells Gemini exactly what to look for.
 *   2. Sending a batch of tweets to Gemini in one API call.
 *   3. Parsing Gemini's JSON response back into AuditResult objects.
 *
 * ── Why batch tweets instead of one at a time? ────────────────────────────
 * Each API call has a round-trip cost in both time and money.
 * By sending 10–20 tweets per call, we reduce calls dramatically.
 * Example: 1,000 tweets → 100 calls (batch=10) instead of 1,000 calls.
 *
 * ── How we tell Gemini what to return ─────────────────────────────────────
 * We instruct Gemini to respond ONLY with a valid JSON array, making it easy
 * to parse programmatically. Each element must be:
 * {
 *   "tweetId": "...",
 *   "flagged": true | false,
 *   "reason": "explanation here"
 * }
 *
 * ── Prompt Engineering ────────────────────────────────────────────────────
 * A good AI prompt has three parts:
 *   ROLE      → "You are an expert content moderator..."
 *   TASK      → "Analyze each tweet and decide if it should be deleted..."
 *   FORMAT    → "Respond ONLY with a valid JSON array, no other text."
 * This pattern produces consistent, parseable responses.
 */
public class GeminiAuditService {

    private static final Logger log = LoggerFactory.getLogger(GeminiAuditService.class);

    private final GeminiClient geminiClient;
    private final AppConfig.Criteria criteria;
    private final ObjectMapper objectMapper;

    // ── Constructor ───────────────────────────────────────────────────────

    public GeminiAuditService(GeminiClient geminiClient, AppConfig.Criteria criteria) {
        this.geminiClient = geminiClient;
        this.criteria     = criteria;
        this.objectMapper = new ObjectMapper();
    }

    // ── Public API ────────────────────────────────────────────────────────

    /**
     * Audits a batch of tweets and returns one AuditResult per tweet.
     *
     * This is the main method of this class. It orchestrates:
     *   buildPrompt → geminiClient.generateContent → parseResponse
     *
     * @param tweets a batch of tweets to evaluate (recommended: 10–20)
     * @return list of AuditResult, one per input tweet
     */
    public List<AuditResult> auditBatch(List<Tweet> tweets) throws IOException {
        log.info("Auditing batch of {} tweets...", tweets.size());

        String prompt   = buildPrompt(tweets);
        String response = geminiClient.generateContent(prompt);

        log.debug("Raw Gemini response: {}", response);
        return parseResponse(response, tweets);
    }

    // ── Prompt Building ───────────────────────────────────────────────────

    /**
     * Builds the complete prompt to send to Gemini.
     *
     * The prompt has three sections:
     *   1. ROLE & CRITERIA  — who Gemini is and what to look for
     *   2. TWEETS           — the numbered list of tweets to evaluate
     *   3. FORMAT           — strict instructions on the output format
     *
     * We use a StringBuilder for efficient string concatenation.
     */
    public String buildPrompt(List<Tweet> tweets) throws IOException {
        StringBuilder prompt = new StringBuilder();

        // ── Section 1: Role and criteria ──────────────────────────────────
        prompt.append("You are an expert social media content moderator. ");
        prompt.append("Your job is to review tweets and decide if each one should be deleted ");
        prompt.append("based on the following alignment criteria:\n\n");

        appendCriteria(prompt);

        // ── Section 2: The tweets to evaluate ─────────────────────────────
        prompt.append("\nHere are the tweets to evaluate:\n\n");

        for (int i = 0; i < tweets.size(); i++) {
            Tweet tweet = tweets.get(i);
            // Number each tweet so Gemini can easily reference them
            prompt.append(i + 1)
                  .append(". [ID: ").append(tweet.getId()).append("]\n")
                  .append("   Posted: ").append(tweet.getCreatedAt()).append("\n")
                  .append("   Text: ").append(tweet.getFullText()).append("\n\n");
        }

        // ── Section 3: Strict output format ───────────────────────────────
        prompt.append("IMPORTANT: Respond ONLY with a valid JSON array. ");
        prompt.append("Do NOT include any explanation, markdown, or code fences. ");
        prompt.append("Each element in the array must have exactly these fields:\n");
        prompt.append("[\n");
        prompt.append("  {\n");
        prompt.append("    \"tweetId\": \"the tweet ID\",\n");
        prompt.append("    \"flagged\": true or false,\n");
        prompt.append("    \"reason\": \"brief explanation of your decision\"\n");
        prompt.append("  }\n");
        prompt.append("]\n");
        prompt.append("Include one entry for EVERY tweet provided, in the same order.");

        return prompt.toString();
    }

    /**
     * Converts the AppConfig.Criteria object into human-readable text
     * that Gemini can understand as clear instructions.
     *
     * This is appended inline into the prompt.
     */
    private void appendCriteria(StringBuilder prompt) {
        prompt.append("ALIGNMENT CRITERIA:\n");

        if (criteria.getForbiddenWords() != null && !criteria.getForbiddenWords().isEmpty()) {
            prompt.append("- Flag any tweet containing these forbidden words or phrases: ");
            prompt.append(String.join(", ", criteria.getForbiddenWords())).append("\n");
        }

        if (criteria.isProfessionalCheck()) {
            prompt.append("- Flag tweets that are unprofessional, rude, or inappropriate.\n");
        }

        if (criteria.getTone() != null && !criteria.getTone().isBlank()) {
            prompt.append("- The desired tone is: ").append(criteria.getTone()).append("\n");
            prompt.append("  Flag tweets that significantly deviate from this tone.\n");
        }

        if (criteria.isExcludePolitics()) {
            prompt.append("- Flag tweets that discuss political topics or express political opinions.\n");
        }

        if (criteria.getAdditionalInstructions() != null
                && !criteria.getAdditionalInstructions().isBlank()) {
            prompt.append("- Additional instructions: ")
                  .append(criteria.getAdditionalInstructions()).append("\n");
        }
    }

    // ── Response Parsing ──────────────────────────────────────────────────

    /**
     * Parses Gemini's JSON response and maps each entry back to an AuditResult.
     *
     * We use the originalTweets list as a fallback: if Gemini returns a result
     * for a tweetId we don't recognise, we can still match by position.
     *
     * If Gemini returns malformed JSON, we mark ALL tweets in this batch as
     * "clean" (not flagged) with an error note — better to under-flag than
     * to crash the entire run.
     */
    List<AuditResult> parseResponse(String responseJson, List<Tweet> originalTweets) {
        try {
            // Strip any accidental markdown code fences Gemini might add
            String cleanJson = stripCodeFences(responseJson);

            JsonNode responseArray = objectMapper.readTree(cleanJson);

            if (!responseArray.isArray()) {
                log.error("Gemini response was not a JSON array: {}", cleanJson);
                return fallbackResults(originalTweets, "Response was not a JSON array");
            }

            return mapResponseToResults(responseArray, originalTweets);

        } catch (Exception e) {
            log.error("Failed to parse Gemini response: {}", e.getMessage());
            return fallbackResults(originalTweets, "Parse error: " + e.getMessage());
        }
    }

    /**
     * Maps each entry in the JSON array to a Tweet/AuditResult pair.
     *
     * We first try to match by tweetId (reliable).
     * If the tweetId isn't found in our map, we fall back to positional matching.
     */
    private List<AuditResult> mapResponseToResults(
            JsonNode responseArray, List<Tweet> originalTweets) {

        // Build a quick lookup map: tweetId → Tweet
        var tweetById = new java.util.HashMap<String, Tweet>();
        for (Tweet t : originalTweets) {
            tweetById.put(t.getId(), t);
        }

        List<AuditResult> results = new ArrayList<>();

        for (int i = 0; i < responseArray.size(); i++) {
            JsonNode entry = responseArray.get(i);

            String tweetId = entry.path("tweetId").asText("");
            boolean flagged = entry.path("flagged").asBoolean(false);
            String reason   = entry.path("reason").asText("No reason provided");

            // Find the corresponding Tweet object
            Tweet tweet = tweetById.get(tweetId);
            if (tweet == null && i < originalTweets.size()) {
                // Fallback: use position if ID lookup failed
                tweet = originalTweets.get(i);
                log.warn("Could not find tweet by ID '{}', using positional fallback.", tweetId);
            }

            if (tweet == null) {
                log.warn("Skipping result at index {} — no matching tweet found.", i);
                continue;
            }

            results.add(new AuditResult(tweet, flagged, reason));
        }

        return results;
    }

    /**
     * Removes markdown code fences that Gemini sometimes adds despite instructions.
     *
     * Input:  "```json\n[...]\n```"
     * Output: "[...]"
     */
    private String stripCodeFences(String text) {
        return text
            .replaceAll("(?s)```json\\s*", "")
            .replaceAll("(?s)```\\s*", "")
            .trim();
    }

    /**
     * Creates a safe fallback: mark all tweets as NOT flagged with an error reason.
     * This ensures the application continues even if one batch fails.
     */
    private List<AuditResult> fallbackResults(List<Tweet> tweets, String errorReason) {
        log.warn("Using fallback results for {} tweets. Reason: {}", tweets.size(), errorReason);
        List<AuditResult> results = new ArrayList<>();
        for (Tweet tweet : tweets) {
            results.add(AuditResult.clean(tweet, "ERROR — could not evaluate: " + errorReason));
        }
        return results;
    }
}
