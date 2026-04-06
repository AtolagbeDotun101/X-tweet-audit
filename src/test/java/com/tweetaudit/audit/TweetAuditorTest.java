package com.tweetaudit.audit;

import com.tweetaudit.ai.GeminiAuditService;
import com.tweetaudit.model.AuditResult;
import com.tweetaudit.model.Tweet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

/**
 * Tests for TweetAuditor — specifically the batching logic.
 *
 * We mock GeminiAuditService so we can count how many times it's called
 * and control what it returns, without any real AI interaction.
 */
@ExtendWith(MockitoExtension.class)
class TweetAuditorTest {

    @Mock
    private GeminiAuditService mockAuditService;

    // ── Batching logic tests ──────────────────────────────────────────────

    @Test
    void auditAll_with10TweetsAndBatchSize5_callsServiceTwice() throws IOException {
        // With 10 tweets and batchSize=5, we expect exactly 2 batches → 2 service calls
        int batchSize  = 5;
        int tweetCount = 10;

        List<Tweet> tweets = buildTweets(tweetCount);
        setupMockToReturnCleanResults();

        TweetAuditor auditor = new TweetAuditor(mockAuditService, batchSize);
        auditor.auditAll(tweets);

        // Verify the service was called exactly twice
        verify(mockAuditService, times(2)).auditBatch(anyList());
    }

    @Test
    void auditAll_with11TweetsAndBatchSize5_callsServiceThreeTimes() throws IOException {
        // 11 tweets with batchSize=5 → [5, 5, 1] = 3 batches
        int batchSize  = 5;
        int tweetCount = 11;

        List<Tweet> tweets = buildTweets(tweetCount);
        setupMockToReturnCleanResults();

        TweetAuditor auditor = new TweetAuditor(mockAuditService, batchSize);
        auditor.auditAll(tweets);

        verify(mockAuditService, times(3)).auditBatch(anyList());
    }

    @Test
    void auditAll_withExactBatchSizeMatch_callsServiceOnce() throws IOException {
        // 5 tweets with batchSize=5 → exactly 1 batch
        int batchSize  = 5;
        int tweetCount = 5;

        List<Tweet> tweets = buildTweets(tweetCount);
        setupMockToReturnCleanResults();

        TweetAuditor auditor = new TweetAuditor(mockAuditService, batchSize);
        auditor.auditAll(tweets);

        verify(mockAuditService, times(1)).auditBatch(anyList());
    }

    @Test
    void auditAll_returnsAllResultsCombined() throws IOException {
        int batchSize  = 2;
        int tweetCount = 4; // 2 batches of 2

        List<Tweet> tweets = buildTweets(tweetCount);
        setupMockToReturnCleanResults();

        TweetAuditor auditor = new TweetAuditor(mockAuditService, batchSize);
        List<AuditResult> allResults = auditor.auditAll(tweets);

        // Should have a result for every tweet
        assertEquals(tweetCount, allResults.size());
    }

    @Test
    void auditAll_whenBatchFails_continuesWithRemainingBatches() throws IOException {
        // Set up: first call throws, second call succeeds
        // The auditor should log the error and carry on
        List<Tweet> tweets = buildTweets(4);

        when(mockAuditService.auditBatch(anyList()))
            .thenThrow(new IOException("API Error"))   // first batch fails
            .thenReturn(List.of(                       // second batch succeeds
                AuditResult.clean(tweets.get(2), "OK"),
                AuditResult.clean(tweets.get(3), "OK")
            ));

        TweetAuditor auditor = new TweetAuditor(mockAuditService, 2);
        List<AuditResult> results = auditor.auditAll(tweets);

        // Should still have results for all 4 tweets (2 error fallbacks + 2 real results)
        assertEquals(4, results.size());

        // Both batches should have been attempted
        verify(mockAuditService, times(2)).auditBatch(anyList());
    }

    @Test
    void auditAll_withEmptyList_returnsEmptyResults() throws IOException {
        TweetAuditor auditor = new TweetAuditor(mockAuditService, 10);
        List<AuditResult> results = auditor.auditAll(List.of());

        assertTrue(results.isEmpty());
        verify(mockAuditService, never()).auditBatch(anyList());
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    /** Builds a list of simple test tweets. */
    private List<Tweet> buildTweets(int count) {
        List<Tweet> tweets = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            tweets.add(new Tweet.Builder()
                .id(String.valueOf(i))
                .fullText("Tweet number " + i)
                .createdAt("Mon Jan 01 12:00:00 +0000 2024")
                .build());
        }
        return tweets;
    }

    /**
     * Configures the mock so that any call to auditBatch() returns a list of
     * clean results matching whatever list was passed in.
     *
     * We use Answer to dynamically match the input list size.
     */
    private void setupMockToReturnCleanResults() throws IOException {
        when(mockAuditService.auditBatch(anyList())).thenAnswer(invocation -> {
            List<Tweet> batch = invocation.getArgument(0);
            List<AuditResult> results = new ArrayList<>();
            for (Tweet t : batch) {
                results.add(AuditResult.clean(t, "No issues"));
            }
            return results;
        });
    }
}
