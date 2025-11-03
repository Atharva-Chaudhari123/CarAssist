package com.example.carassist;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages two tiers of memory:
 * 1. Session Memory (List<ChatMessage>): Cleared when the car session ends.
 * 2. User Memory (SharedPreferences): Persistent facts about the user/car.
 */
public class MemoryManager {
    private static final String PREFS_NAME = "CarAssistantPrefs";
    private final SharedPreferences sharedPreferences;

    // Session Memory (In-memory, cleared on disconnection)
    private final List<ChatMessage> sessionHistory = Collections.synchronizedList(new ArrayList<>());

    // User Memory (Cached copy of SharedPreferences for quick access)
    private final Map<String, String> userMemoryCache = new ConcurrentHashMap<>();

    public MemoryManager(Context context) {
        // Use application context to avoid memory leaks
        this.sharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        // CRITICAL: Load persistent facts immediately upon initialization.
        loadUserMemory();
    }

    // --- Session Memory Operations (Short-Term) ---

    public void addToSessionHistory(String role, String text) {
        // Only store if the message is meaningful
        if (text != null && !text.trim().isEmpty()) {
            sessionHistory.add(new ChatMessage(role, text));
        }
        // Keep history manageable, e.g., only last 10 turns
        while (sessionHistory.size() > 10) {
            sessionHistory.remove(0);
        }
    }

    public List<ChatMessage> getSessionHistory() {
        return Collections.unmodifiableList(sessionHistory);
    }

    /**
     * Called when the car session ends to clear the short-term context.
     * This should NOT clear persistent user facts!
     */
    public void clearSessionMemory() {
        sessionHistory.clear();
        Log.i("MemoryManager", "Session Memory cleared successfully. User facts preserved: " + userMemoryCache.size());
    }

    /**
     * NEW METHOD: Completely resets both session AND user memory
     * Use this only when user wants to completely start fresh
     */
    public void clearAllMemory() {
        // Clear session memory
        sessionHistory.clear();

        // Clear persistent user memory
        sharedPreferences.edit().clear().apply();
        userMemoryCache.clear();

        Log.i("MemoryManager", "All memory (session + user facts) cleared successfully.");
    }

    // --- User Memory Operations (Long-Term/Persistent) ---

    /**
     * Loads all persistent user facts from SharedPreferences into the cache.
     */
    private void loadUserMemory() {
        // SharedPreferences.getAll() returns a map of all key/value pairs (Map<String, ?>)
        Map<String, ?> allEntries = sharedPreferences.getAll();
        userMemoryCache.clear();
        for (Map.Entry<String, ?> entry : allEntries.entrySet()) {
            // Safety check: ensure the value is a String, as that's what we store
            if (entry.getValue() instanceof String) {
                userMemoryCache.put(entry.getKey(), (String) entry.getValue());
            }
        }
        Log.i("MemoryManager", "User Memory loaded: " + userMemoryCache.size() + " facts.");
    }

    /**
     * Saves a fact to persistent user memory via SharedPreferences.
     * @param key The fact identifier (e.g., "driverName", "carModel").
     * @param value The fact value (e.g., "John", "Honda Civic").
     */
    public void saveUserFact(String key, String value) {
        if (key == null || value == null || key.trim().isEmpty() || value.trim().isEmpty()) {
            Log.e("MemoryManager", "Attempted to save invalid user fact.");
            return;
        }

        // 1. Update persistent storage (CRITICAL STEP for persistence across sessions)
        sharedPreferences.edit().putString(key, value).apply();

        // 2. Update in-memory cache for immediate retrieval
        userMemoryCache.put(key, value);

        Log.i("MemoryManager", "User Memory saved: " + key + " = " + value);
    }

    /**
     * Returns the current persistent user memory facts.
     */
    public List<UserFact> getUserMemoryFacts() {
        List<UserFact> facts = new ArrayList<>();
        // Iterate over the cached Map and convert to the UserFact list required by GeminiClient
        for (Map.Entry<String, String> entry : userMemoryCache.entrySet()) {
            facts.add(new UserFact(entry.getKey(), entry.getValue()));
        }

        // DEBUG: Log how many facts are being sent to Gemini
        Log.d("MemoryManager", "Sending " + facts.size() + " user facts to Gemini");
        for (UserFact fact : facts) {
            Log.d("MemoryManager", "Fact: " + fact.getKey() + " = " + fact.getValue());
        }

        return facts;
    }

    /**
     * NEW METHOD: Check if we have any stored user facts
     */
    public boolean hasUserFacts() {
        return !userMemoryCache.isEmpty();
    }

    /**
     * NEW METHOD: Get a specific user fact by key
     */
    public String getUserFact(String key) {
        return userMemoryCache.get(key);
    }

    public List<UserFact> getUserFactsForDisplay() {
        List<UserFact> facts = new ArrayList<>();
        for (Map.Entry<String, String> entry : userMemoryCache.entrySet()) {
            facts.add(new UserFact(entry.getKey(), entry.getValue()));
        }
        return facts;
    }


    // API key changes
    // --- API Key Storage ---
    private static final String GEMINI_API_KEY = "gemini_api_key";

    /**
     * Save Gemini API Key securely
     */
    public void saveGeminiApiKey(String apiKey) {
        if (apiKey != null && !apiKey.trim().isEmpty()) {
            sharedPreferences.edit().putString(GEMINI_API_KEY, apiKey).apply();
            Log.i("MemoryManager", "Gemini API Key saved");
        }
    }

    /**
     * Get stored Gemini API Key
     */
    public String getGeminiApiKey() {
        return sharedPreferences.getString(GEMINI_API_KEY, "");
    }

    /**
     * Check if API Key is stored
     */
    public boolean hasGeminiApiKey() {
        return sharedPreferences.contains(GEMINI_API_KEY);
    }

    /**
     * Get masked API Key for display
     */
    public String getMaskedApiKey() {
        String apiKey = getGeminiApiKey();
        if (apiKey.isEmpty() || apiKey.length() < 12) {
            return "";
        }
        return apiKey.substring(0, 8) + "..." + apiKey.substring(apiKey.length() - 4);
    }

}