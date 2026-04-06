package com.tweetaudit;

import com.tweetaudit.ai.GeminiAuditService;
import com.tweetaudit.ai.GeminiClient;
import com.tweetaudit.audit.TweetAuditor;
import com.tweetaudit.config.AppConfig;
import com.tweetaudit.model.AuditResult;
import com.tweetaudit.model.Tweet;
import com.tweetaudit.output.CsvReportWriter;
import com.tweetaudit.parser.TweetArchiveParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Main is the application entry point.
 *
 * Its only responsibility is to:
 *   1. Read the config file path from command-line arguments.
 *   2. Create instances of each component (wiring/dependency injection).
 *   3. Call them in order to run the full audit pipeline.
 *   4. Exit with a clear error code if something goes wrong.
 *
 * ── Application pipeline ──────────────────────────────────────────────────
 *
 *   [config.json]
 *        │
 *        ▼
 *   AppConfig.loadFrom()          ← reads and validates config
 *        │
 *        ▼
 *   TweetArchiveParser.parse()    ← reads tweet.js, returns List<Tweet>
 *        │
 *        ▼
 *   TweetAuditor.auditAll()       ← batches tweets, calls Gemini, returns List<AuditResult>
 *        │
 *        ▼
 *   CsvReportWriter.write()       ← writes flagged tweets to CSV
 *        │
 *        ▼
 *   [flagged_tweets.csv]
 *
 * ── How to run ────────────────────────────────────────────────────────────
 *   mvn package
 *   java -jar target/tweet-audit-1.0.0.jar config.json
 */
public class Main {

    private static final Logger log = LoggerFactory.getLogger(Main.class);

    public static void main(String[] args) {

        // ── Step 0: Validate command-line arguments ────────────────────────
        if (args.length < 1) {
            System.err.println("Usage: java -jar tweet-audit.jar <path-to-config.json>");
            System.err.println("Example: java -jar tweet-audit.jar config.json");
            System.exit(1);
        }

        String configPath = args[0];
        log.info("Tweet Audit starting up...");
        log.info("Loading config from: {}", configPath);

        try {

            // ── Step 1: Load configuration ─────────────────────────────────
            AppConfig config = AppConfig.loadFrom(configPath);
            log.info("Config loaded. Archive: {}, Output: {}",
                config.getArchivePath(), config.getOutputCsvPath());

            // ── Step 2: Parse the X archive ────────────────────────────────
            TweetArchiveParser parser = new TweetArchiveParser();
            List<Tweet> tweets = parser.parse(config.getArchivePath());

            if (tweets.isEmpty()) {
                log.warn("No tweets found in the archive. Nothing to audit. Exiting.");
                return;
            }

            // ── Step 3: Set up the AI audit pipeline ───────────────────────
            // GeminiClient handles HTTP; GeminiAuditService builds prompts;
            // TweetAuditor orchestrates the batching loop.
            GeminiClient       geminiClient  = new GeminiClient(config.getGeminiApiKey());
            GeminiAuditService auditService  = new GeminiAuditService(geminiClient, config.getCriteria());
            TweetAuditor       auditor       = new TweetAuditor(auditService, config.getBatchSize());

            // ── Step 4: Run the audit ──────────────────────────────────────
            List<AuditResult> results = auditor.auditAll(tweets);

            // ── Step 5: Write the CSV report ───────────────────────────────
            CsvReportWriter csvWriter = new CsvReportWriter(
                config.getOutputCsvPath(),
                config.getTwitterUsername()
            );
            csvWriter.write(results);

            log.info("Done! Review '{}' and manually delete the flagged tweets.",
                config.getOutputCsvPath());

        } catch (IllegalArgumentException e) {
            // Configuration or validation errors — user needs to fix their config
            log.error("Configuration error: {}", e.getMessage());
            System.exit(2);

        } catch (java.io.IOException e) {
            // File I/O errors — file not found, permissions, etc.
            log.error("I/O error: {}", e.getMessage());
            log.error("Check that the archive file exists and is readable.");
            System.exit(3);

        } catch (Exception e) {
            // Unexpected errors — print full stack trace for debugging
            log.error("Unexpected error during audit: {}", e.getMessage(), e);
            System.exit(4);
        }
    }
}
