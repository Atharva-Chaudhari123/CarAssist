package com.example.carassist;

import android.content.Context;
import android.util.Base64;
import android.util.Log;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

public class EmailService {
    private static final String TAG = "EmailService";
    private static final String GMAIL_API_URL = "https://gmail.googleapis.com/gmail/v1/users/me/messages";
    private static final String GMAIL_SEND_SCOPE = "https://www.googleapis.com/auth/gmail.send";
    private static final String GMAIL_READONLY_SCOPE = "https://www.googleapis.com/auth/gmail.readonly";
    private static final String GEMINI_API_KEY = "AIzaSyCgNySsDT_XldhL-B4HUsp06U4WYR3AiOs";
    private static final String GEMINI_API_URL = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=" + GEMINI_API_KEY;

    private final Context context;
    private final LocalContactsService contactsService;

    public EmailService(Context context) {
        this.context = context;
        this.contactsService = new LocalContactsService(context);
    }

    /**
     * Send email using Gmail API with intelligent composition
     */
    public String sendEmail(String to, String subject, String body) {
        try {
            GoogleSignInAccount account = getAuthenticatedAccount();
            if (account == null) {
                return "Not signed in to Google. Please sign in again.";
            }

            String accessToken = getValidAccessToken(account);
            if (accessToken == null) {
                return "Cannot access Gmail. Please check permissions.";
            }

            // Resolve contact name to email if needed
            String recipientEmail = resolveRecipientEmail(to);
            if (recipientEmail == null) {
                return "Could not find email address for: " + to;
            }

            // Use intelligent email composition
            String composedBody = composeEmailBody(body, recipientEmail);
            Log.d(TAG, "Original body: " + body);
            Log.d(TAG, "Composed body: " + composedBody);

            // Send email using Gmail API
            return sendEmailViaGmailApi(accessToken, recipientEmail, subject, composedBody);

        } catch (Exception e) {
            Log.e(TAG, "Error sending email", e);
            return "Error sending email: " + e.getMessage();
        }
    }

    /**
     * Get recent emails (last 10)
     */
    public List<EmailSummary> getRecentEmails(int maxResults) {
        List<EmailSummary> emails = new ArrayList<>();

        try {
            GoogleSignInAccount account = getAuthenticatedAccount();
            if (account == null) {
                return emails;
            }

            String accessToken = getValidAccessToken(account);
            if (accessToken == null) {
                return emails;
            }

            // Get recent messages list
            String messagesUrl = GMAIL_API_URL + "?maxResults=" + maxResults + "&labelIds=INBOX";
            String messagesResponse = makeHttpRequest(messagesUrl, accessToken);

            if (messagesResponse != null) {
                emails = parseMessagesList(messagesResponse, accessToken);

                // Summarize ALL emails in ONE Gemini API call
                if (!emails.isEmpty()) {
                    summarizeAllEmailsInOneCall(emails, accessToken);
                }
            }

        } catch (Exception e) {
            Log.e(TAG, "Error getting recent emails", e);
        }

        return emails;
    }

    /**
     * Summarize all emails in a single Gemini API call
     */
    private void summarizeAllEmailsInOneCall(List<EmailSummary> emails, String accessToken) {
        try {
            StringBuilder allEmailsContent = new StringBuilder();
            allEmailsContent.append("Please summarize these recent emails for voice output in a car. For each email, provide:\n");
            allEmailsContent.append("1. A very brief summary (1 sentence max)\n");
            allEmailsContent.append("2. Key action if any\n");
            allEmailsContent.append("3. Ignore technical details, numbers, project IDs, URLs\n");
            allEmailsContent.append("4. Keep it natural and conversational\n\n");
            allEmailsContent.append("EMAILS TO SUMMARIZE:\n\n");

            // Build content for all emails
            for (int i = 0; i < emails.size(); i++) {
                EmailSummary email = emails.get(i);
                allEmailsContent.append("Email ").append(i + 1).append(":\n");
                allEmailsContent.append("From: ").append(email.from).append("\n");
                allEmailsContent.append("Subject: ").append(email.subject).append("\n");

                // Get email content for better summarization
                String emailContent = getEmailContentForSummary(email.id, accessToken);
                allEmailsContent.append("Content: ").append(emailContent).append("\n\n");
            }

            allEmailsContent.append("Please provide the summaries in this exact format for each email:\n");
            allEmailsContent.append("Email [number]: [natural one-sentence summary]. [Action if needed]\n\n");
            allEmailsContent.append("SUMMARIES:");

            String summaries = callGeminiAPI(allEmailsContent.toString(), "batch_email_summary");
            if (summaries != null) {
                applySummariesToEmails(emails, summaries);
            }

        } catch (Exception e) {
            Log.e(TAG, "Error in batch email summarization", e);
            // Fallback to basic snippets
            for (EmailSummary email : emails) {
                email.summary = generateBasicSummary(email.snippet);
            }
        }
    }

    /**
     * Get email content specifically for summarization (optimized)
     */
    private String getEmailContentForSummary(String messageId, String accessToken) {
        try {
            // Use minimal format to get just the content we need
            String messageUrl = GMAIL_API_URL + "/" + messageId + "?format=full";
            String messageJson = makeHttpRequest(messageUrl, accessToken);

            if (messageJson != null) {
                JSONObject messageObj = new JSONObject(messageJson);
                String snippet = messageObj.optString("snippet", "");

                // For summarization, snippet is often enough
                // Only extract full body if snippet is too short
                if (snippet.length() > 50) {
                    return snippet;
                }

                // Fallback to full body extraction
                JSONObject payload = messageObj.getJSONObject("payload");
                String body = extractBodyFromPayload(payload);
                return !body.isEmpty() ? body : snippet;
            }

        } catch (Exception e) {
            Log.e(TAG, "Error getting email content for summary", e);
        }
        return "";
    }

    /**
     * Parse Gemini's response and apply summaries to emails
     */
    private void applySummariesToEmails(List<EmailSummary> emails, String summaries) {
        try {
            String[] lines = summaries.split("\n");

            for (int i = 0; i < emails.size(); i++) {
                EmailSummary email = emails.get(i);
                String expectedPrefix = "Email " + (i + 1) + ":";

                // Find the line that starts with the expected prefix
                for (String line : lines) {
                    if (line.trim().startsWith(expectedPrefix)) {
                        String summary = line.substring(expectedPrefix.length()).trim();
                        // Clean up the summary
                        summary = cleanSummary(summary);
                        email.summary = summary;
                        break;
                    }
                }

                // If no specific summary found, use basic fallback
                if (email.summary == null) {
                    email.summary = generateBasicSummary(email.snippet);
                }
            }

        } catch (Exception e) {
            Log.e(TAG, "Error applying summaries to emails", e);
            // Fallback for all emails
            for (EmailSummary email : emails) {
                email.summary = generateBasicSummary(email.snippet);
            }
        }
    }

    /**
     * Clean and format individual summary
     */
    private String cleanSummary(String summary) {
        if (summary == null) return null;

        summary = summary.trim();

        // Remove any numbering or bullet points
        if (summary.startsWith("-") || summary.startsWith("•")) {
            summary = summary.substring(1).trim();
        }

        // Ensure proper punctuation
        if (!summary.endsWith(".") && !summary.endsWith("!") && !summary.endsWith("?")) {
            summary += ".";
        }

        return summary;
    }

    /**
     * Compose intelligent email body using Gemini
     */
    public String composeEmailBody(String userIntent, String recipient) {
        try {
            String compositionPrompt = "The user wants to send an email to " + recipient + ". " +
                    "Their basic intent is: \"" + userIntent + "\"\n\n" +
                    "Please compose a natural, friendly email body that expands on this intent appropriately. " +
                    "Add proper punctuation, context, and human touch. " +
                    "Make it sound like a real person wrote it - warm, conversational, and polite. " +
                    "Keep it concise but complete (2-4 sentences). " +
                    "Do not add subject line or email formatting - just the body content.\n\n" +
                    "Composed email body:";

            String composedBody = callGeminiAPI(compositionPrompt, "email_composition");
            return composedBody != null ? composedBody : userIntent;

        } catch (Exception e) {
            Log.e(TAG, "Error composing email body", e);
            return userIntent;
        }
    }

    /**
     * Optimized Gemini API call with better instructions
     */
    private String callGeminiAPI(String prompt, String purpose) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(GEMINI_API_URL);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setConnectTimeout(20000); // Slightly longer timeout for batch processing
            connection.setReadTimeout(20000);
            connection.setDoOutput(true);

            JSONObject payload = new JSONObject();
            JSONArray contents = new JSONArray();

            JSONObject content = new JSONObject();
            JSONArray parts = new JSONArray();
            parts.put(new JSONObject().put("text", prompt));
            content.put("parts", parts);
            contents.put(content);
            payload.put("contents", contents);

            // Optimized system instructions
            String systemPrompt = "";
            if ("batch_email_summary".equals(purpose)) {
                systemPrompt = "You are summarizing multiple emails for voice output in a car. " +
                        "For each email, provide exactly one natural sentence summary. " +
                        "Focus on the main purpose and any required action. " +
                        "Remove all technical details, numbers, project IDs, and URLs. " +
                        "Be conversational and concise. Follow the exact output format requested.";
            } else if ("email_composition".equals(purpose)) {
                systemPrompt = "You are composing friendly, natural emails. " +
                        "Use proper punctuation and warm, conversational tone. " +
                        "Expand on the user's intent to create a complete, polite email body.";
            }

            JSONObject systemInstruction = new JSONObject();
            systemInstruction.put("parts", new JSONArray().put(new JSONObject().put("text", systemPrompt)));
            payload.put("systemInstruction", systemInstruction);

            // Generation config for faster responses
            JSONObject generationConfig = new JSONObject();
            generationConfig.put("maxOutputTokens", 1024);
            generationConfig.put("temperature", 0.2); // More deterministic
            payload.put("generationConfig", generationConfig);

            String jsonInput = payload.toString();
            Log.d(TAG, "Gemini API request for " + purpose);

            try (OutputStream os = connection.getOutputStream()) {
                byte[] input = jsonInput.getBytes("utf-8");
                os.write(input, 0, input.length);
            }

            int responseCode = connection.getResponseCode();
            if (responseCode == HttpURLConnection.HTTP_OK) {
                BufferedReader br = new BufferedReader(new InputStreamReader(connection.getInputStream(), "utf-8"));
                StringBuilder response = new StringBuilder();
                String responseLine;
                while ((responseLine = br.readLine()) != null) {
                    response.append(responseLine);
                }
                br.close();

                JSONObject jsonResponse = new JSONObject(response.toString());
                return jsonResponse.getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                        .getString("text")
                        .trim();

            } else {
                Log.e(TAG, "Gemini API error: " + responseCode);
                return null;
            }

        } catch (Exception e) {
            Log.e(TAG, "Error calling Gemini API", e);
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /**
     * Basic fallback summary
     */
    private String generateBasicSummary(String content) {
        if (content == null || content.length() <= 100) {
            return content;
        }
        return content.substring(0, 100) + "...";
    }

    /**
     * Send email via Gmail API using HTTP calls
     */
    private String sendEmailViaGmailApi(String accessToken, String to, String subject, String body) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(GMAIL_API_URL + "/send");
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Authorization", "Bearer " + accessToken);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setDoOutput(true);

            // Create raw email message
            String rawEmail = createRawEmail(to, subject, body);

            String requestBody = "{\"raw\":\"" + rawEmail + "\"}";

            // Send request
            try (OutputStream os = connection.getOutputStream()) {
                byte[] input = requestBody.getBytes("utf-8");
                os.write(input, 0, input.length);
            }

            int responseCode = connection.getResponseCode();
            if (responseCode == HttpURLConnection.HTTP_OK) {
                String response = readResponseStream(connection);
                Log.d(TAG, "Email sent successfully: " + response);
                return "Email sent successfully to " + to;
            } else {
                Log.e(TAG, "Gmail API error: " + responseCode);
                return "Failed to send email. Error code: " + responseCode;
            }

        } catch (Exception e) {
            Log.e(TAG, "Gmail API call failed", e);
            return "Failed to send email: " + e.getMessage();
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /**
     * Create raw email content (base64 encoded)
     */
    private String createRawEmail(String to, String subject, String body) {
        try {
            String email = "To: " + to + "\r\n" +
                    "Subject: " + subject + "\r\n" +
                    "Content-Type: text/plain; charset=\"UTF-8\"\r\n" +
                    "\r\n" + body;

            // Use Android's Base64
            byte[] bytes = email.getBytes("UTF-8");
            return Base64.encodeToString(bytes, Base64.URL_SAFE | Base64.NO_WRAP);

        } catch (Exception e) {
            Log.e(TAG, "Error creating raw email", e);
            return null;
        }
    }

    /**
     * Parse messages list and get details for each
     */
    private List<EmailSummary> parseMessagesList(String messagesJson, String accessToken) {
        List<EmailSummary> emails = new ArrayList<>();

        try {
            JSONObject responseObj = new JSONObject(messagesJson);
            JSONArray messages = responseObj.optJSONArray("messages");

            if (messages != null) {
                for (int i = 0; i < messages.length(); i++) {
                    String messageId = messages.getJSONObject(i).getString("id");
                    EmailSummary summary = getMessageDetails(messageId, accessToken);
                    if (summary != null) {
                        emails.add(summary);
                    }
                }
            }

        } catch (Exception e) {
            Log.e(TAG, "Error parsing messages list", e);
        }

        return emails;
    }

    /**
     * Get details for a specific message
     */
    private EmailSummary getMessageDetails(String messageId, String accessToken) {
        try {
            String messageUrl = GMAIL_API_URL + "/" + messageId + "?format=metadata&metadataHeaders=Subject&metadataHeaders=From&metadataHeaders=Date";
            String messageJson = makeHttpRequest(messageUrl, accessToken);

            if (messageJson != null) {
                return parseMessageDetails(messageId, messageJson);
            }

        } catch (Exception e) {
            Log.e(TAG, "Error getting message details", e);
        }

        return null;
    }

    /**
     * Parse message details from JSON
     */
    private EmailSummary parseMessageDetails(String messageId, String messageJson) {
        try {
            JSONObject messageObj = new JSONObject(messageJson);

            String subject = "No Subject";
            String from = "Unknown";
            String date = "Unknown Date";
            String snippet = messageObj.optString("snippet", "");

            // Parse headers
            JSONObject payload = messageObj.getJSONObject("payload");
            JSONArray headers = payload.getJSONArray("headers");

            for (int i = 0; i < headers.length(); i++) {
                JSONObject header = headers.getJSONObject(i);
                String name = header.getString("name");
                String value = header.getString("value");

                switch (name) {
                    case "Subject":
                        subject = value;
                        break;
                    case "From":
                        from = value;
                        break;
                    case "Date":
                        date = value;
                        break;
                }
            }

            return new EmailSummary(messageId, subject, from, snippet, date);

        } catch (Exception e) {
            Log.e(TAG, "Error parsing message details", e);
            return null;
        }
    }

    /**
     * Extract email content from message JSON
     */
    private String extractEmailContent(String messageJson) {
        try {
            JSONObject messageObj = new JSONObject(messageJson);
            StringBuilder content = new StringBuilder();

            // Add snippet as summary
            String snippet = messageObj.optString("snippet", "");
            if (!snippet.isEmpty()) {
                content.append("Preview: ").append(snippet).append("\n\n");
            }

            // Try to extract full body if available
            JSONObject payload = messageObj.getJSONObject("payload");
            String body = extractBodyFromPayload(payload);
            if (!body.isEmpty()) {
                content.append("Content: ").append(body);
            }

            return content.toString();

        } catch (Exception e) {
            Log.e(TAG, "Error extracting email content", e);
            return "Could not read email content";
        }
    }

    /**
     * Recursively extract body from message parts
     */
    private String extractBodyFromPayload(JSONObject payload) {
        try {
            // If this part has a body, return it
            if (payload.has("body") && payload.getJSONObject("body").has("data")) {
                String data = payload.getJSONObject("body").getString("data");
                byte[] bodyBytes = Base64.decode(data, Base64.URL_SAFE);
                return new String(bodyBytes, "UTF-8");
            }

            // Otherwise check parts
            if (payload.has("parts")) {
                JSONArray parts = payload.getJSONArray("parts");
                for (int i = 0; i < parts.length(); i++) {
                    String body = extractBodyFromPayload(parts.getJSONObject(i));
                    if (!body.isEmpty()) {
                        return body;
                    }
                }
            }

        } catch (Exception e) {
            Log.e(TAG, "Error extracting body from payload", e);
        }

        return "";
    }

    // === REUSE YOUR CALENDARSERVICE PATTERN ===

    private GoogleSignInAccount getAuthenticatedAccount() {
        GoogleSignInAccount account = GoogleSignIn.getLastSignedInAccount(context);
        if (account == null) {
            Log.e(TAG, "No Google account signed in");
            return null;
        }
        return account;
    }

    private String getValidAccessToken(GoogleSignInAccount account) {
        try {
            String scope = "oauth2:https://www.googleapis.com/auth/gmail.send https://www.googleapis.com/auth/gmail.readonly";

            String accessToken = com.google.android.gms.auth.GoogleAuthUtil.getToken(
                    context,
                    account.getEmail(),
                    scope
            );

            Log.d(TAG, "Successfully obtained OAuth 2.0 access token for Gmail");
            return accessToken;

        } catch (Exception e) {
            Log.e(TAG, "Failed to get access token via GoogleAuthUtil: " + e.getMessage());
            return attemptTokenRefresh(account);
        }
    }

    private String attemptTokenRefresh(GoogleSignInAccount account) {
        try {
            Log.d(TAG, "Attempting token refresh...");
            GoogleSignInAccount updatedAccount = GoogleSignIn.getLastSignedInAccount(context);
            if (updatedAccount != null) {
                String idToken = updatedAccount.getIdToken();
                if (idToken != null && !idToken.isEmpty()) {
                    Log.d(TAG, "Using refreshed ID token");
                    return idToken;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Token refresh failed", e);
        }
        return null;
    }

    private String makeHttpRequest(String urlString, String accessToken) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(urlString);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Authorization", "Bearer " + accessToken);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(15000);

            int responseCode = connection.getResponseCode();
            if (responseCode == HttpURLConnection.HTTP_OK) {
                return readResponseStream(connection);
            } else {
                Log.e(TAG, "HTTP error response: " + responseCode);
            }

        } catch (Exception e) {
            Log.e(TAG, "HTTP request failed", e);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
        return null;
    }

    private String readResponseStream(HttpURLConnection connection) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));
        StringBuilder response = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            response.append(line);
        }
        reader.close();
        return response.toString();
    }

    private String resolveRecipientEmail(String recipient) {
        if (recipient.contains("@")) {
            return recipient;
        }
        return contactsService.findEmailAddress(recipient);
    }

    public boolean isGmailAccessAvailable() {
        GoogleSignInAccount account = getAuthenticatedAccount();
        if (account == null) return false;

        for (com.google.android.gms.common.api.Scope scope : account.getGrantedScopes()) {
            if (scope.getScopeUri().equals(GMAIL_SEND_SCOPE) ||
                    scope.getScopeUri().equals(GMAIL_READONLY_SCOPE)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Email summary data class
     */
    public static class EmailSummary {
        public String id;
        public String subject;
        public String from;
        public String snippet;
        public String date;
        public String summary; // NEW: Intelligent summary from Gemini

        public EmailSummary(String id, String subject, String from, String snippet, String date) {
            this.id = id;
            this.subject = subject;
            this.from = from;
            this.snippet = snippet;
            this.date = date;
            this.summary = null; // Will be populated by Gemini
        }

        @Override
        public String toString() {
            return "From: " + from + " - " + subject + " - " + (summary != null ? summary : snippet);
        }
    }
}