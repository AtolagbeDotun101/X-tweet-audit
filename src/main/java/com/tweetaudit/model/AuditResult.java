package com.tweetaudit.model;

/**
 * AuditResult represents the outcome of running one tweet through Gemini.
 *
 * It pairs a Tweet with:
 *   - whether Gemini flagged it for deletion  (flagged)
 *   - the reason Gemini gave for its decision (reason)
 *
 * This class is also a value object — immutable once created.
 */
public class AuditResult {

    private final Tweet tweet;
    private final boolean flagged;
    private final String reason;

    // ── Constructor ───────────────────────────────────────────────────────

    public AuditResult(Tweet tweet, boolean flagged, String reason) {
        this.tweet   = tweet;
        this.flagged = flagged;
        this.reason  = reason;
    }

    // ── Static factory helpers ─────────────────────────────────────────────

    /**
     * Convenience method: create a result where the tweet IS flagged.
     *
     * Example:
     *   AuditResult.flagged(tweet, "Contains forbidden word: crypto")
     */
    public static AuditResult flagged(Tweet tweet, String reason) {
        return new AuditResult(tweet, true, reason);
    }

    /**
     * Convenience method: create a result where the tweet is NOT flagged.
     *
     * Example:
     *   AuditResult.clean(tweet, "No issues found")
     */
    public static AuditResult clean(Tweet tweet, String reason) {
        return new AuditResult(tweet, false, reason);
    }

    // ── Getters ───────────────────────────────────────────────────────────

    /** The tweet that was evaluated. */
    public Tweet getTweet()    { return tweet; }

    /** True if Gemini decided this tweet should be deleted. */
    public boolean isFlagged() { return flagged; }

    /** The explanation Gemini gave for its decision. */
    public String getReason()  { return reason; }

    @Override
    public String toString() {
        return "AuditResult{tweetId='" + tweet.getId() + "'" +
               ", flagged=" + flagged +
               ", reason='" + reason + "'}";
    }
}
