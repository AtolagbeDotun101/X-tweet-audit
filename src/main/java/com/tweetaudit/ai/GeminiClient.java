package com.tweetaudit.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import okhttp3.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * GeminiClient is a thin HTTP wrapper around the Google Gemini REST API.
 *
 * Its only job is to send a text prompt and return the model's text response.
 * All the logic for building prompts and interpreting responses lives in
 * GeminiAuditService — this class knows nothing about tweets or audit criteria.
 *
 * ── Why separate the HTTP layer? ──────────────────────────────────────────
 * Separation of concerns: by isolating HTTP calls here, we can easily:
 *   1. Swap Gemini for another AI provider later (just change this class).
 *   2. Test GeminiAuditService with a mock GeminiClient (no real API calls).
 *   3. Add retry logic, timeouts, or rate limiting in one place.
 *
 * ── API used ─────────────────────────────────────────────────────────────
 * Endpoint: POST https://generativelanguage.googleapis.com/v1beta/models/
 *               gemini-1.5-flash:generateContent?key={API_KEY}
 *
 * Request body (JSON):
 * {
 *   "contents": [
 *     { "parts": [ { "text": "your prompt here" } ] }
 *   ]
 * }
 *
 * Response body (JSON):
 * {
 *   "candidates": [
 *     { "content": { "parts": [ { "text": "model response here" } ] } }
 *   ]
 * }
 */
public class GeminiClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiClient.class);

    // The Gemini model to use. "gemini-1.5-flash" is fast and cheap.
    private static final String MODEL = "gemini-1.5-flash";

    private static final String BASE_URL =
        "https://generativelanguage.googleapis.com/v1beta/models/"
        + MODEL + ":generateContent";

    private static final MediaType JSON_MEDIA_TYPE =
        MediaType.get("application/json; charset=utf-8");

    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String apiKey;

    // ── Constructor ───────────────────────────────────────────────────────

    /**
     * Creates a GeminiClient with sensible timeouts.
     *
     * We set a generous 60-second read timeout because Gemini can take a
     * while to process large batches of tweets.
     */
    public GeminiClient(String apiKey) {
        this.apiKey = apiKey;
        this.objectMapper = new ObjectMapper();
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build();
    }

    // ── Public API ────────────────────────────────────────────────────────

    /**
     * Sends a prompt to Gemini and returns the model's text response.
     *
     * @param prompt the full text prompt to send
     * @return the model's text response as a plain String
     * @throws IOException if the HTTP call fails or the response is malformed
     */
    public String generateContent(String prompt) throws IOException {
        String requestBody = buildRequestBody(prompt);
        String responseBody = post(requestBody);
        return extractTextFromResponse(responseBody);
    }

    // ── Private helpers ───────────────────────────────────────────────────

    /**
     * Builds the JSON request body that the Gemini API expects.
     *
     * We use Jackson's ObjectNode to build JSON programmatically
     * instead of string concatenation — safer and easier to read.
     *
     * Result:
     * {
     *   "contents": [
     *     { "parts": [ { "text": "..." } ] }
     *   ]
     * }
     */
    private String buildRequestBody(String prompt) throws IOException {
        ObjectNode root = objectMapper.createObjectNode();

        // contents is an array of "turns" in the conversation
        ArrayNode contents = root.putArray("contents");
        ObjectNode turn = contents.addObject();

        // parts is an array of content pieces (we only have one: text)
        ArrayNode parts = turn.putArray("parts");
        parts.addObject().put("text", prompt);

        return objectMapper.writeValueAsString(root);
    }

    /**
     * Sends the POST request to the Gemini API and returns the raw response body.
     *
     * The API key is passed as a query parameter (not a header), as required
     * by the Gemini REST API.
     */
    private String post(String requestBodyJson) throws IOException {
        String urlWithKey = BASE_URL + "?key=" + apiKey;

        RequestBody body = RequestBody.create(requestBodyJson, JSON_MEDIA_TYPE);

        Request request = new Request.Builder()
            .url(urlWithKey)
            .post(body)
            .build();

        log.debug("Sending request to Gemini API...");

        // try-with-resources ensures the response is closed (connection returned to pool)
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                String errorBody = response.body() != null ? response.body().string() : "(empty)";
                throw new IOException(
                    "Gemini API returned HTTP " + response.code() +
                    ". Body: " + errorBody
                );
            }

            if (response.body() == null) {
                throw new IOException("Gemini API returned a successful response with no body.");
            }

            return response.body().string();
        }
    }

    /**
     * Navigates the nested Gemini response JSON to find the generated text.
     *
     * The response structure is:
     * {
     *   "candidates": [
     *     {
     *       "content": {
     *         "parts": [
     *           { "text": "THE TEXT WE WANT" }
     *         ]
     *       }
     *     }
     *   ]
     * }
     *
     * We use .path() throughout to avoid NullPointerExceptions and throw
     * a clear error if the expected structure isn't there.
     */
    private String extractTextFromResponse(String responseBodyJson) throws IOException {
        JsonNode root = objectMapper.readTree(responseBodyJson);

        JsonNode textNode = root
            .path("candidates")
            .path(0)               // first candidate
            .path("content")
            .path("parts")
            .path(0)               // first part
            .path("text");

        if (textNode.isMissingNode() || textNode.isNull()) {
            log.error("Unexpected Gemini response structure: {}", responseBodyJson);
            throw new IOException(
                "Could not find 'text' in Gemini response. " +
                "See debug log for full response body."
            );
        }

        return textNode.asText();
    }
}
