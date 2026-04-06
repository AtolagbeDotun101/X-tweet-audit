package com.tweetaudit.output;

import com.tweetaudit.model.AuditResult;
import com.tweetaudit.model.Tweet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for CsvReportWriter.
 *
 * We use @TempDir so JUnit 5 gives us a fresh temporary directory for each
 * test. The CSV files we write there are deleted automatically afterward.
 */
class CsvReportWriterTest {

    private static final String USERNAME = "testuser";

    // ── write() tests ─────────────────────────────────────────────────────

    @Test
    void write_withNoResults_createsFileWithHeaderOnly(@TempDir Path tempDir) throws IOException {
        Path outputFile = tempDir.resolve("output.csv");
        CsvReportWriter writer = new CsvReportWriter(outputFile.toString(), USERNAME);

        writer.write(List.of()); // empty results

        List<String> lines = Files.readAllLines(outputFile);
        assertEquals(1, lines.size()); // only the header line
        assertEquals("tweet_url,deleted,reason", lines.get(0));
    }

    @Test
    void write_withOnlyCleanTweets_createsFileWithHeaderOnly(@TempDir Path tempDir)
            throws IOException {
        Path outputFile = tempDir.resolve("output.csv");
        CsvReportWriter writer = new CsvReportWriter(outputFile.toString(), USERNAME);

        List<AuditResult> results = List.of(
            AuditResult.clean(buildTweet("111", "Clean tweet"), "No issues")
        );

        writer.write(results);

        List<String> lines = Files.readAllLines(outputFile);
        assertEquals(1, lines.size()); // only header, no data rows
    }

    @Test
    void write_withFlaggedTweet_writesCorrectCsvRow(@TempDir Path tempDir) throws IOException {
        Path outputFile = tempDir.resolve("output.csv");
        CsvReportWriter writer = new CsvReportWriter(outputFile.toString(), USERNAME);

        List<AuditResult> results = List.of(
            AuditResult.flagged(buildTweet("123", "Bad tweet"), "Contains forbidden word")
        );

        writer.write(results);

        List<String> lines = Files.readAllLines(outputFile);
        assertEquals(2, lines.size()); // header + 1 data row

        String dataRow = lines.get(1);
        assertTrue(dataRow.contains("https://x.com/testuser/status/123"));
        assertTrue(dataRow.contains("false")); // not yet deleted
        assertTrue(dataRow.contains("Contains forbidden word"));
    }

    @Test
    void write_withMixedResults_onlyWritesFlaggedTweets(@TempDir Path tempDir) throws IOException {
        Path outputFile = tempDir.resolve("output.csv");
        CsvReportWriter writer = new CsvReportWriter(outputFile.toString(), USERNAME);

        List<AuditResult> results = List.of(
            AuditResult.clean(buildTweet("1", "Good tweet"), "No issues"),
            AuditResult.flagged(buildTweet("2", "Bad tweet"), "Unprofessional"),
            AuditResult.clean(buildTweet("3", "Another good one"), "No issues"),
            AuditResult.flagged(buildTweet("4", "Another bad one"), "Forbidden word")
        );

        writer.write(results);

        List<String> lines = Files.readAllLines(outputFile);
        // 1 header + 2 flagged rows = 3 lines total
        assertEquals(3, lines.size());

        // The flagged tweet IDs should be present
        String allContent = String.join("\n", lines);
        assertTrue(allContent.contains("status/2"));
        assertTrue(allContent.contains("status/4"));

        // The clean tweet IDs should NOT be present
        assertFalse(allContent.contains("status/1"));
        assertFalse(allContent.contains("status/3"));
    }

    @Test
    void write_reasonContainingCommas_isProperlyQuoted(@TempDir Path tempDir) throws IOException {
        // If the reason contains commas, it must be wrapped in quotes to be valid CSV
        Path outputFile = tempDir.resolve("output.csv");
        CsvReportWriter writer = new CsvReportWriter(outputFile.toString(), USERNAME);

        List<AuditResult> results = List.of(
            AuditResult.flagged(
                buildTweet("999", "Tweet"),
                "Reason one, reason two, reason three" // commas in reason!
            )
        );

        writer.write(results);

        List<String> lines = Files.readAllLines(outputFile);
        String dataRow = lines.get(1);

        // The reason should be quoted so CSV parsers don't split on the commas
        assertTrue(dataRow.contains("\"Reason one, reason two, reason three\""));
    }

    @Test
    void write_tweetUrlUsesCorrectUsername(@TempDir Path tempDir) throws IOException {
        Path outputFile = tempDir.resolve("output.csv");
        CsvReportWriter writer = new CsvReportWriter(outputFile.toString(), "myhandle");

        List<AuditResult> results = List.of(
            AuditResult.flagged(buildTweet("555", "Tweet"), "Some reason")
        );

        writer.write(results);

        List<String> lines = Files.readAllLines(outputFile);
        assertTrue(lines.get(1).contains("https://x.com/myhandle/status/555"));
    }

    // ── Helper ────────────────────────────────────────────────────────────

    private Tweet buildTweet(String id, String text) {
        return new Tweet.Builder()
            .id(id)
            .fullText(text)
            .createdAt("Mon Jan 01 12:00:00 +0000 2024")
            .build();
    }
}
