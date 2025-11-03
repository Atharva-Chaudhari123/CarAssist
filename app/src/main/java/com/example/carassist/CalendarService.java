package com.example.carassist;

import android.content.Context;
import android.util.Log;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class CalendarService {
    private static final String TAG = "CalendarService";
    private static final String CALENDAR_API_URL = "https://www.googleapis.com/calendar/v3/calendars/primary/events";
    private static final String CALENDAR_READONLY_SCOPE = "https://www.googleapis.com/auth/calendar.readonly";

    private final Context context;

    public CalendarService(Context context) {
        this.context = context;
    }

    /**
     * Get ALL events for a specific date
     * @param date Date in YYYY-MM-DD format, or null/empty for today
     * @return List of calendar events for the specified date
     */
    public List<CalendarEvent> getEventsForDate(String date) {
        List<CalendarEvent> events = new ArrayList<>();

        try {
            GoogleSignInAccount account = getAuthenticatedAccount();
            if (account == null) {
                return events;
            }
            // DEBUG: Check what tokens we have
            debugAuthTokens(account);
            String accessToken = getValidAccessToken(account);
            if (accessToken == null) {
                Log.e(TAG, "No valid access token available");
                return events;
            }


            // Use today if no date specified
            String targetDate = (date == null || date.isEmpty()) ? getTodayDate() : date;

            String apiUrl = buildCalendarApiUrl(targetDate);
            Log.d(TAG, "Fetching calendar events for date: " + targetDate);

            String response = makeHttpRequest(apiUrl, accessToken);
            if (response != null) {
                events = parseCalendarResponse(response);
                Log.d(TAG, "Successfully retrieved " + events.size() + " events");
            }

        } catch (Exception e) {
            Log.e(TAG, "Error fetching calendar events", e);
        }

        return events;
    }

    /**
     * Get authenticated Google account
     */
    private GoogleSignInAccount getAuthenticatedAccount() {
        GoogleSignInAccount account = GoogleSignIn.getLastSignedInAccount(context);
        if (account == null) {
            Log.e(TAG, "No Google account signed in");
            return null;
        }
        return account;
    }

    /**
     * Get valid access token for API calls
     */
    /**
     * Get proper OAuth 2.0 access token using GoogleAuthUtil
     */
    private String getValidAccessToken(GoogleSignInAccount account) {
        try {
            String scope = "oauth2:https://www.googleapis.com/auth/calendar.readonly";

            // Use GoogleAuthUtil to get a fresh access token
            String accessToken = com.google.android.gms.auth.GoogleAuthUtil.getToken(
                    context,
                    account.getEmail(),
                    scope
            );

            Log.d(TAG, "Successfully obtained OAuth 2.0 access token");
            return accessToken;

        } catch (Exception e) {
            Log.e(TAG, "Failed to get access token via GoogleAuthUtil: " + e.getMessage());

            // Fallback: Try to force token refresh
            return attemptTokenRefresh(account);
        }
    }

    /**
     * Attempt to force token refresh by signing in again silently
     */
    private String attemptTokenRefresh(GoogleSignInAccount account) {
        try {
            Log.d(TAG, "Attempting token refresh...");

            // This might trigger a token refresh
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

    /**
     * Build Calendar API URL for a specific date
     */
    private String buildCalendarApiUrl(String date) throws Exception {
        return CALENDAR_API_URL +
                "?timeMin=" + java.net.URLEncoder.encode(date + "T00:00:00Z", "UTF-8") +
                "&timeMax=" + java.net.URLEncoder.encode(date + "T23:59:59Z", "UTF-8") +
                "&singleEvents=true" +
                "&orderBy=startTime" +
                "&maxResults=50";
    }

    /**
     * Get today's date in YYYY-MM-DD format
     */
    private String getTodayDate() {
        SimpleDateFormat isoFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        return isoFormat.format(new Date());
    }

    /**
     * Make HTTP request to Calendar API
     */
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
                handleHttpError(connection, responseCode);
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

    /**
     * Read successful response stream
     */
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

    /**
     * Handle HTTP error responses
     */
    private void handleHttpError(HttpURLConnection connection, int responseCode) throws Exception {
        Log.e(TAG, "HTTP error response: " + responseCode);

        if (connection.getErrorStream() != null) {
            BufferedReader errorReader = new BufferedReader(new InputStreamReader(connection.getErrorStream()));
            StringBuilder errorResponse = new StringBuilder();
            String line;
            while ((line = errorReader.readLine()) != null) {
                errorResponse.append(line);
            }
            errorReader.close();
            Log.e(TAG, "Error response: " + errorResponse.toString());
        }
    }

    /**
     * Parse calendar API response
     */
    private List<CalendarEvent> parseCalendarResponse(String jsonResponse) {
        List<CalendarEvent> events = new ArrayList<>();

        try {
            JSONObject responseObj = new JSONObject(jsonResponse);
            JSONArray items = responseObj.optJSONArray("items");

            if (items == null) {
                Log.d(TAG, "No events found in response");
                return events;
            }

            Log.d(TAG, "Found " + items.length() + " events in response");

            for (int i = 0; i < items.length(); i++) {
                JSONObject eventObj = items.getJSONObject(i);
                CalendarEvent event = parseCalendarEvent(eventObj);
                if (event != null) {
                    events.add(event);
                }
            }

        } catch (Exception e) {
            Log.e(TAG, "Error parsing calendar response", e);
        }

        return events;
    }

    /**
     * Parse individual calendar event
     */
    private CalendarEvent parseCalendarEvent(JSONObject eventObj) {
        try {
            String summary = eventObj.optString("summary", "Untitled Event");
            String location = eventObj.optString("location", "");
            String description = eventObj.optString("description", "");

            Date startTime = parseEventTime(eventObj, "start");
            Date endTime = parseEventTime(eventObj, "end");

            if (startTime != null) {
                return new CalendarEvent(summary, startTime, endTime, location, description);
            }

        } catch (Exception e) {
            Log.e(TAG, "Error parsing calendar event", e);
        }

        return null;
    }

    /**
     * Parse event start or end time
     */
    private Date parseEventTime(JSONObject eventObj, String timeType) {
        try {
            if (eventObj.has(timeType)) {
                JSONObject timeObj = eventObj.getJSONObject(timeType);

                // Prefer dateTime for specific times, fall back to date for all-day events
                if (timeObj.has("dateTime")) {
                    String dateTimeStr = timeObj.getString("dateTime");
                    SimpleDateFormat isoFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US);
                    return isoFormat.parse(dateTimeStr);
                } else if (timeObj.has("date")) {
                    String dateStr = timeObj.getString("date");
                    SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                    return dateFormat.parse(dateStr);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error parsing " + timeType + " time", e);
        }
        return null;
    }

    /**
     * Check if calendar access is available
     */
    public boolean isCalendarAccessAvailable() {
        GoogleSignInAccount account = getAuthenticatedAccount();
        if (account == null) return false;

        // Check if calendar scope is granted
        for (com.google.android.gms.common.api.Scope scope : account.getGrantedScopes()) {
            if (scope.getScopeUri().equals(CALENDAR_READONLY_SCOPE)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Get detailed access information for debugging
     */
    public String getAccessInfo() {
        GoogleSignInAccount account = getAuthenticatedAccount();
        if (account == null) return "No account signed in";

        StringBuilder info = new StringBuilder();
        info.append("Account: ").append(account.getEmail()).append("\n");
        info.append("Scopes granted: ").append(account.getGrantedScopes().size()).append("\n");

        for (com.google.android.gms.common.api.Scope scope : account.getGrantedScopes()) {
            info.append(" - ").append(scope.getScopeUri()).append("\n");
        }

        info.append("Has server auth code: ").append(account.getServerAuthCode() != null).append("\n");
        info.append("Has ID token: ").append(account.getIdToken() != null);

        return info.toString();
    }
    /**
     * Debug method to check available authentication tokens
     */
    private void debugAuthTokens(GoogleSignInAccount account) {
        try {
            Log.d(TAG, "=== AUTH TOKEN DEBUG INFO ===");
            Log.d(TAG, "Account Email: " + account.getEmail());
            Log.d(TAG, "Display Name: " + account.getDisplayName());

            // Check ID Token
            String idToken = account.getIdToken();
            Log.d(TAG, "ID Token available: " + (idToken != null));
            if (idToken != null) {
                Log.d(TAG, "ID Token length: " + idToken.length());
                Log.d(TAG, "ID Token prefix: " + idToken.substring(0, Math.min(20, idToken.length())));
            }

            // Check Server Auth Code
            String serverAuthCode = account.getServerAuthCode();
            Log.d(TAG, "Server Auth Code available: " + (serverAuthCode != null));
            if (serverAuthCode != null) {
                Log.d(TAG, "Server Auth Code length: " + serverAuthCode.length());
            }

            // Check granted scopes
            Log.d(TAG, "Granted scopes count: " + account.getGrantedScopes().size());
            for (com.google.android.gms.common.api.Scope scope : account.getGrantedScopes()) {
                Log.d(TAG, "Scope: " + scope.getScopeUri());
            }

            Log.d(TAG, "=== END DEBUG INFO ===");

        } catch (Exception e) {
            Log.e(TAG, "Error in debugAuthTokens", e);
        }
    }
}