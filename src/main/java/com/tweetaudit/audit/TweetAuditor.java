package com.tweetaudit.audit;

import com.tweetaudit.ai.GeminiAuditService;
import com.tweetaudit.model.AuditResult;
import com.tweetaudit.model.Tweet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * TweetAuditor coordinates the entire audit process.
 *
 * It is the bridge between the parsed tweets and the Gemini audit service.
 * Its responsibilities:
 *   1. Split the full list of tweets into smaller batches.
 *   2. Send each batch to GeminiAuditService.
 *   3. Collect and return all results.
 *   4. Log progress so the user knows the app is working.
 *
 * ── Why a separate orchestrator class? ────────────────────────────────────
 * GeminiAuditService knows how to talk to Gemini.
 * TweetAuditor knows how to iterate through all tweets.
 * Keeping these separate makes both classes simpler and easier to test.
 * This follows the Single Responsibility Principle (SRP).
 *
 * ── Concurrency strategy ──────────────────────────────────────────────────
 * This implementation is SEQUENTIAL — we process one batch at a time.
 * This is the simplest approach and avoids rate-limit errors from Gemini.
 * For large archives (10,000+ tweets), a thread pool could speed this up,
 * but introduces complexity (thread safety, rate limiting, error recovery).
 * Sequential first, optimise later.
 */
public class TweetAuditor {

    private static final Logger log = LoggerFactory.getLogger(TweetAuditor.class);

    private final GeminiAuditService auditService;
    private final int batchSize;

    // ── Constructor ───────────────────────────────────────────────────────

    /**
     * @param auditService the service that communicates with Gemini
     * @param batchSize    how many tweets to send per Gemini API call
     */
    public TweetAuditor(GeminiAuditService auditService, int batchSize) {
        this.auditService = auditService;
        this.batchSize    = batchSize;
    }

    // ── Public API ────────────────────────────────────────────────────────

    /**
     * Audits all tweets and returns the complete list of results.
     *
     * Batching example with batchSize=10 and 25 tweets:
     *   Batch 1: tweets  0–9   (10 tweets)
     *   Batch 2: tweets 10–19  (10 tweets)
     *   Batch 3: tweets 20–24  ( 5 tweets) ← last batch may be smaller
     *
     * @param tweets all tweets from the archive
     * @return one AuditResult per tweet
     */
    public List<AuditResult> auditAll(List<Tweet> tweets) {
        log.info("Starting audit of {} tweets in batches of {}.", tweets.size(), batchSize);

        List<AuditResult> allResults = new ArrayList<>();
        List<List<Tweet>> batches    = splitIntoBatches(tweets);

        for (int i = 0; i < batches.size(); i++) {
            List<Tweet> batch = batches.get(i);
            log.info("Processing batch {}/{} ({} tweets)...", i + 1, batches.size(), batch.size());

            try {
                List<AuditResult> batchResults = auditService.auditBatch(batch);
                allResults.addAll(batchResults);

                logBatchSummary(batchResults, i + 1);

                // Brief pause between batches to avoid hitting Gemini rate limits.
                // 1 second is conservative; the free tier allows ~60 req/min.
                if (i < batches.size() - 1) {
                    Thread.sleep(1000);
                }

            } catch (IOException e) {
                log.error("Batch {} failed with an IO error: {}", i + 1, e.getMessage());
                log.error("Skipping this batch and continuing...");
                // Add error results for the skipped tweets so the CSV is complete
                for (Tweet tweet : batch) {
                    allResults.add(AuditResult.clean(tweet, "SKIPPED — batch error: " + e.getMessage()));
                }

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt(); // restore interrupt flag
                log.error("Audit interrupted. Stopping early.");
                break;
            }
        }

        logFinalSummary(allResults);
        return allResults;
    }

    // ── Private helpers ───────────────────────────────────────────────────

    /**
     * Splits the flat list of tweets into a list of smaller sub-lists (batches).
     *
     * Uses List.subList() which creates a "view" of the original list
     * (no copying), so this is memory-efficient.
     *
     * Example: 25 tweets with batchSize=10 → [[0..9], [10..19], [20..24]]
     */
    private List<List<Tweet>> splitIntoBatches(List<Tweet> tweets) {
        List<List<Tweet>> batches = new ArrayList<>();
        int total = tweets.size();

        for (int start = 0; start < total; start += batchSize) {
            int end = Math.min(start + batchSize, total); // don't go past the end
            batches.add(tweets.subList(start, end));
        }

        return batches;
    }

    /** Logs how many tweets in a batch were flagged vs. clean. */
    private void logBatchSummary(List<AuditResult> results, int batchNumber) {
        long flaggedCount = results.stream().filter(AuditResult::isFlagged).count();
        log.info("Batch {} complete: {}/{} tweets flagged.",
            batchNumber, flaggedCount, results.size());
    }

    /** Logs the overall totals at the end of the audit. */
    private void logFinalSummary(List<AuditResult> allResults) {
        long totalFlagged = allResults.stream().filter(AuditResult::isFlagged).count();
        log.info("═══════════════════════════════════════");
        log.info("Audit complete.");
        log.info("Total tweets reviewed : {}", allResults.size());
        log.info("Total tweets flagged  : {}", totalFlagged);
        log.info("Total tweets clean    : {}", allResults.size() - totalFlagged);
        log.info("═══════════════════════════════════════");
    }
}
