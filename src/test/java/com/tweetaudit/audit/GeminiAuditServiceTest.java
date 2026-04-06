package com.tweetaudit.audit;

import com.tweetaudit.ai.GeminiAuditService;
import com.tweetaudit.ai.GeminiClient;
import com.tweetaudit.config.AppConfig;
import com.tweetaudit.model.AuditResult;
import com.tweetaudit.model.Tweet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Tests for GeminiAuditService.
 * <p>
 * ── Why Mockito? ──────────────────────────────────────────────────────────
 * We don't want to make real HTTP calls to Gemini in our tests because:
 *   1. Tests would be slow (network latency).
 *   2. Tests would cost money (API usage).
 *   3. Tests would fail without internet access.
 * <p>
 * Mockito lets us create a "mock" GeminiClient that returns whatever
 * response we tell it to, making tests fast, free, and deterministic.
 *
 * ── @Mock annotation ──────────────────────────────────────────────────────
 * Mockito creates a fake GeminiClient. When we call generateContent() on it,
 * it returns null by default — unless we set it up with `when(...).thenReturn(...)`.
 *
 * ── @ExtendWith(MockitoExtension.class) ───────────────────────────────────
 * Tells JUnit 5 to activate Mockito annotations before each test.
 */
@ExtendWith(MockitoExtension.class)
class GeminiAuditServiceTest {

    @Mock
    private GeminiClient mockGeminiClient;      // Fake HTTP client — no real calls made

    private GeminiAuditService auditService;

    @BeforeEach
    void setUp() {
        // We test with a minimal criteria config
        AppConfig.Criteria criteria = buildTestCriteria();
        auditService = new GeminiAuditService(mockGeminiClient, criteria);
    }

    // ── auditBatch() tests ────────────────────────────────────────────────

    @Test
    void auditBatch_withFlaggedResponse_returnsFlaggedResult() throws IOException {
        // Arrange: build a tweet and set up the mock to return a "flagged" response
        Tweet tweet = buildTweet("123", "I love crypto and NFTs!");

        String geminiResponse = """
            [
              {
                "tweetId": "123",
                "flagged": true,
                "reason": "Contains forbidden word: crypto"
              }
            ]
            """;
        when(mockGeminiClient.generateContent(anyString())).thenReturn(geminiResponse);

        // Act
        List<AuditResult> results = auditService.auditBatch(List.of(tweet));

        // Assert
        assertEquals(1, results.size());
        assertTrue(results.get(0).isFlagged());
        assertEquals("123", results.get(0).getTweet().getId());
        assertTrue(results.get(0).getReason().contains("crypto"));
    }

    @Test
    void auditBatch_withCleanResponse_returnsNotFlaggedResult() throws IOException {
        Tweet tweet = buildTweet("456", "Today I went for a morning run. Great weather!");

        String geminiResponse = """
            [
              {
                "tweetId": "456",
                "flagged": false,
                "reason": "No alignment issues found."
              }
            ]
            """;
        when(mockGeminiClient.generateContent(anyString())).thenReturn(geminiResponse);

        List<AuditResult> results = auditService.auditBatch(List.of(tweet));

        assertEquals(1, results.size());
        assertFalse(results.get(0).isFlagged());
    }

    @Test
    void auditBatch_withMultipleTweets_returnsResultForEach() throws IOException {
        List<Tweet> tweets = List.of(
            buildTweet("1", "Good tweet"),
            buildTweet("2", "Bad NFT tweet"),
            buildTweet("3", "Neutral tweet")
        );

        String geminiResponse = """
            [
              {"tweetId": "1", "flagged": false, "reason": "Clean"},
              {"tweetId": "2", "flagged": true,  "reason": "NFT mentioned"},
              {"tweetId": "3", "flagged": false, "reason": "Clean"}
            ]
            """;
        when(mockGeminiClient.generateContent(anyString())).thenReturn(geminiResponse);

        List<AuditResult> results = auditService.auditBatch(tweets);

        assertEquals(3, results.size());
        assertFalse(results.get(0).isFlagged());
        assertTrue(results.get(1).isFlagged());
        assertFalse(results.get(2).isFlagged());
    }

    @Test
    void auditBatch_withMalformedJsonResponse_returnsFallbackResults() throws IOException {
        // Even if Gemini returns garbage, we should get safe fallback results
        Tweet tweet = buildTweet("789", "Some tweet text");
        when(mockGeminiClient.generateContent(anyString()))
            .thenReturn("This is not valid JSON at all!!!");

        List<AuditResult> results = auditService.auditBatch(List.of(tweet));

        // Fallback: one result, not flagged, with an error reason
        assertEquals(1, results.size());
        assertFalse(results.get(0).isFlagged());
        assertTrue(results.get(0).getReason().contains("ERROR"));
    }

    @Test
    void auditBatch_withCodeFencedResponse_parsesCorrectly() throws IOException {
        // Gemini sometimes wraps JSON in markdown code fences despite instructions
        Tweet tweet = buildTweet("111", "Test tweet");

        String geminiResponseWithFences = """
            ```json
            [{"tweetId": "111", "flagged": true, "reason": "Test reason"}]
            ```
            """;
        when(mockGeminiClient.generateContent(anyString()))
            .thenReturn(geminiResponseWithFences);

        List<AuditResult> results = auditService.auditBatch(List.of(tweet));

        assertEquals(1, results.size());
        assertTrue(results.get(0).isFlagged()); // Should parse despite the code fences
    }

    @Test
    void auditBatch_whenGeminiClientThrows_propagatesException() throws IOException {
        Tweet tweet = buildTweet("999", "Some tweet");
        when(mockGeminiClient.generateContent(anyString()))
            .thenThrow(new IOException("Network error"));

        // The service should NOT swallow IOException — let TweetAuditor handle it
        assertThrows(IOException.class, () -> auditService.auditBatch(List.of(tweet)));
    }

    // ── buildPrompt() tests ───────────────────────────────────────────────

    @Test
    void buildPrompt_containsTweetIdAndText() throws IOException {
        Tweet tweet = buildTweet("42", "This is my tweet text");

        String prompt = auditService.buildPrompt(List.of(tweet));

        assertTrue(prompt.contains("42"));
        assertTrue(prompt.contains("This is my tweet text"));
    }

    @Test
    void buildPrompt_containsCriteriaInstructions() throws IOException {
        Tweet tweet = buildTweet("1", "Any text");

        String prompt = auditService.buildPrompt(List.of(tweet));

        // The criteria we set up includes "crypto" as a forbidden word
        assertTrue(prompt.contains("crypto"));
        assertTrue(prompt.contains("JSON")); // should ask for JSON response
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    private Tweet buildTweet(String id, String text) {
        return new Tweet.Builder()
            .id(id)
            .fullText(text)
            .createdAt("Mon Jan 01 12:00:00 +0000 2024")
            .build();
    }

    /**
     * Creates a test AppConfig.Criteria using JSON deserialization.
     *
     * We use a real ObjectMapper here because Criteria's fields are
     * populated by Jackson annotations — the cleanest way to test with it.
     */
    private AppConfig.Criteria buildTestCriteria() {
        try {
            com.fasterxml.jackson.databind.ObjectMapper mapper =
                new com.fasterxml.jackson.databind.ObjectMapper();
            String json = """
                {
                  "forbiddenWords": ["crypto", "NFT"],
                  "professionalCheck": true,
                  "tone": "respectful",
                  "excludePolitics": false
                }
                """;
            return mapper.readValue(json, AppConfig.Criteria.class);
        } catch (Exception e) {
            throw new RuntimeException("Failed to build test criteria", e);
        }
    }
}
