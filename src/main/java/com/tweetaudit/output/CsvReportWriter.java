package com.tweetaudit.output;

import com.tweetaudit.model.AuditResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * CsvReportWriter writes the audit results to a CSV file.
 *
 * The CSV contains only the FLAGGED tweets, not the clean ones.
 * This matches the project spec output format:
 *
 *   tweet_url,deleted
 *   https://x.com/username/status/1234567890,false
 *   https://x.com/username/status/9876543210,false
 *
 * ── Why CSV? ──────────────────────────────────────────────────────────────
 * CSV is universally readable — Excel, Google Sheets, text editors, and
 * scripts can all open it without special tools. Perfect for a manual
 * deletion workflow where you open the file, visit each URL, and delete.
 *
 * ── Why not include clean tweets? ─────────────────────────────────────────
 * The user only needs to act on flagged tweets. Including clean tweets
 * would make the file larger and harder to work through manually.
 *
 * ── CSV Escaping ──────────────────────────────────────────────────────────
 * Tweet text can contain commas and quotes. We don't include the tweet text
 * in the output CSV (just the URL), so escaping is simple — the URL and
 * "false" value will never need escaping.
 */
public class CsvReportWriter {

    private static final Logger log = LoggerFactory.getLogger(CsvReportWriter.class);

    // CSV header line — matches the spec exactly
    private static final String HEADER = "tweet_url,deleted,reason";

    private final String outputPath;
    private final String twitterUsername;

    // ── Constructor ───────────────────────────────────────────────────────

    /**
     * @param outputPath       path where the CSV file will be written
     * @param twitterUsername  your X username (without @), used to build tweet URLs
     */
    public CsvReportWriter(String outputPath, String twitterUsername) {
        this.outputPath      = outputPath;
        this.twitterUsername = twitterUsername;
    }

    // ── Public API ────────────────────────────────────────────────────────

    /**
     * Writes all flagged tweets from the results list to the CSV file.
     *
     * Only tweets where isFlagged() == true are written.
     * The file is created (or overwritten) at the configured outputPath.
     *
     * @param auditResults the complete list of audit results
     * @throws IOException if the file cannot be written
     */
    public void write(List<AuditResult> auditResults) throws IOException {
        // Filter down to only the flagged results
        List<AuditResult> flaggedResults = auditResults.stream()
            .filter(AuditResult::isFlagged)
            .toList(); // Java 16+ — creates an unmodifiable list

        log.info("Writing {} flagged tweets to: {}", flaggedResults.size(), outputPath);

        // BufferedWriter buffers output in memory and flushes in larger chunks,
        // which is much more efficient than writing one character at a time.
        // try-with-resources ensures the file is always closed, even if an error occurs.
        try (BufferedWriter writer = Files.newBufferedWriter(
                Path.of(outputPath), StandardCharsets.UTF_8)) {

            writer.write(HEADER);
            writer.newLine();

            for (AuditResult result : flaggedResults) {
                String line = buildCsvLine(result);
                writer.write(line);
                writer.newLine();
            }
        }

        log.info("CSV report written successfully.");

        if (flaggedResults.isEmpty()) {
            log.info("No tweets were flagged — your archive looks clean!");
        } else {
            log.info("Open '{}' to review the flagged tweets and delete them manually.", outputPath);
        }
    }

    // ── Private helpers ───────────────────────────────────────────────────

    /**
     * Builds one CSV line for a flagged tweet.
     *
     * Format: tweet_url,deleted,reason
     * Example: https://x.com/johndoe/status/123456,false,Contains forbidden word: crypto
     *
     * The reason may contain commas, so we wrap it in double quotes.
     * We also escape any double quotes inside the reason by doubling them (CSV standard).
     */
    private String buildCsvLine(AuditResult result) {
        String tweetUrl = buildTweetUrl(result.getTweet().getId());
        String reason   = escapeCsvField(result.getReason());

        // "false" because we haven't deleted it yet — the user does this manually
        return tweetUrl + ",false," + reason;
    }

    /**
     * Builds the full URL to a tweet.
     *
     * Format: https://x.com/{username}/status/{tweetId}
     * Example: https://x.com/johndoe/status/1234567890
     */
    private String buildTweetUrl(String tweetId) {
        return "https://x.com/" + twitterUsername + "/status/" + tweetId;
    }

    /**
     * Wraps a CSV field in double quotes and escapes internal double quotes.
     *
     * This is the standard CSV escaping rule:
     *   - Wrap the field in double quotes.
     *   - Replace each " inside the field with "" (two double quotes).
     *
     * Example: She said "hello"  →  "She said ""hello"""
     */
    private String escapeCsvField(String value) {
        if (value == null) return "\"\"";
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
