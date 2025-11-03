package com.example.carassist;

import android.util.Log;

import com.example.carassist.ChatMessage;
import com.example.carassist.UserFact;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Handles communication with the Gemini API, including chat history and Function Calling setup.
 */
public class GeminiClient {

    private static final String API_KEY = "AIzaSyCgNySsDT_XldhL-B4HUsp06U4WYR3AiOs";
    private static final String API_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-preview-09-2025:generateContent?key=" + API_KEY;

    /**
     * Sends the complete context (query, history, facts) to Gemini.
     */
    public static String getGeminiResponse(
            String query,
            List<ChatMessage> sessionHistory,
            List<UserFact> userMemoryFacts) throws Exception {

        URL url = new URL(API_URL);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setDoOutput(true);

        String jsonInputString = buildJsonPayload(query, sessionHistory, userMemoryFacts);
        Log.d("GeminiClient", "Sending payload: " + jsonInputString);

        // 1. Send Request
        try (OutputStream os = conn.getOutputStream()) {
            byte[] input = jsonInputString.getBytes("utf-8");
            os.write(input, 0, input.length);
        }

        // 2. Read Response
        int responseCode = conn.getResponseCode();
        if (responseCode != HttpURLConnection.HTTP_OK) {
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(conn.getErrorStream(), "utf-8"))) {
                StringBuilder errorResponse = new StringBuilder();
                String responseLine;
                while ((responseLine = br.readLine()) != null) {
                    errorResponse.append(responseLine.trim());
                }
                throw new Exception("API call failed with response code: " + responseCode + " - " + errorResponse.toString());
            }
        }

        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(conn.getInputStream(), "utf-8"))) {
            StringBuilder response = new StringBuilder();
            String responseLine;
            while ((responseLine = br.readLine()) != null) {
                response.append(responseLine.trim());
            }
            Log.d("GeminiClient", "Received response: " + response.toString());
            return parseResponse(response.toString());
        }
    }

    /**
     * Builds the complete JSON payload including history, user memory injection, and function tools.
     */
    private static String buildJsonPayload(
            String query,
            List<ChatMessage> sessionHistory,
            List<UserFact> userMemoryFacts) throws Exception {

        // --- 1. Construct Full Contents Array (Memory + History + User Query) ---
        JSONArray contentsArray = new JSONArray();

        // 1.1 Inject User Memory Facts as the FIRST user message (not system role)
        if (!userMemoryFacts.isEmpty()) {
            StringBuilder factText = new StringBuilder("CONTEXT: Remember these facts about the user: ");
            for (UserFact fact : userMemoryFacts) {
                factText.append(fact.getKey()).append(" is ").append(fact.getValue()).append(". ");
            }
            factText.append("\n\nNow, respond to the user's query below.");

            JSONObject factContent = new JSONObject()
                    .put("role", "user") // Use "user" role instead of "system"
                    .put("parts", new JSONArray().put(new JSONObject().put("text", factText.toString())));
            contentsArray.put(factContent);
        }

        // 1.2 Inject Session History (Short-Term)
        for (ChatMessage message : sessionHistory) {
            JSONObject content = new JSONObject()
                    .put("role", message.getRole().equals("user") ? "user" : "model")
                    .put("parts", new JSONArray().put(new JSONObject().put("text", message.getText())));
            contentsArray.put(content);
        }

        // 1.3 Inject Current User Query
        JSONObject queryContent = new JSONObject()
                .put("role", "user")
                .put("parts", new JSONArray().put(new JSONObject().put("text", query)));
        contentsArray.put(queryContent);

        // --- 2. Construct Function Declaration (Tool) ---
        JSONArray toolsArray = new JSONArray().put(new JSONObject().put("functionDeclarations", new JSONArray().put(buildSaveUserFactDeclaration())));

        // --- 3. Construct Final Payload ---
        JSONObject payload = new JSONObject();
        payload.put("contents", contentsArray);
        payload.put("tools", toolsArray);

        // --- 4. Add System Instruction ---
        JSONObject systemInstruction = new JSONObject();
        systemInstruction.put("parts", new JSONArray().put(new JSONObject().put("text",
                "You are a friendly, concise, and helpful car co-pilot. Keep your responses brief. " +
                        "When the user provides personal information (name, age, location, preferences, car details, etc.), " +
                        "ALWAYS use the saveUserFact function to store it permanently. " +
                        "After saving, acknowledge what you saved and continue the conversation naturally. " +
                        "Do not show JSON or function details to the user - just have a normal conversation.")));
        payload.put("systemInstruction", systemInstruction);

        Log.d("GeminiClient", "Final payload: " + payload.toString());
        return payload.toString();
    }

    /**
     * Defines the JSON schema for the saveUserFact function tool.
     */
    private static JSONObject buildSaveUserFactDeclaration() throws Exception {
        JSONObject properties = new JSONObject();
        properties.put("key", new JSONObject()
                .put("type", "string")
                .put("description", "The persistent identifier for the fact (e.g., 'driverName', 'workAddress', 'carModel'). Must be camelCase."));
        properties.put("value", new JSONObject()
                .put("type", "string")
                .put("description", "The value of the fact (e.g., 'Alice', '123 Main St', 'Tesla Model 3')."));

        JSONObject parameters = new JSONObject();
        parameters.put("type", "object");
        parameters.put("properties", properties);
        parameters.put("required", new JSONArray().put("key").put("value"));

        return new JSONObject()
                .put("name", "saveUserFact")
                .put("description", "Saves a permanent fact about the user or their car (name, home/work address, car type, preferences) for long-term memory across sessions.")
                .put("parameters", parameters);
    }

    /**
     * Parses the response JSON to extract the generated text OR the function call.
     */
    private static String parseResponse(String jsonResponse) throws Exception {
        Log.d("GeminiClient", "Parsing response: " + jsonResponse);

        JSONObject root = new JSONObject(jsonResponse);

        if (root.has("candidates")) {
            JSONObject candidate = root.getJSONArray("candidates").getJSONObject(0);

            // 1. Check for Function Call (priority)
            if (candidate.has("content")) {
                JSONObject content = candidate.getJSONObject("content");
                if (content.has("parts")) {
                    JSONArray parts = content.getJSONArray("parts");
                    if (parts.length() > 0) {
                        JSONObject firstPart = parts.getJSONObject(0);

                        // Check for function call
                        if (firstPart.has("functionCall")) {
                            JSONObject functionCall = firstPart.getJSONObject("functionCall");
                            String functionName = functionCall.getString("name");
                            JSONObject args = functionCall.getJSONObject("args");

                            // Create a proper JSON structure for the function call
                            JSONObject functionCallResponse = new JSONObject();
                            functionCallResponse.put("functionCall", true);
                            functionCallResponse.put("name", functionName);
                            functionCallResponse.put("args", args);

                            Log.d("GeminiClient", "Function call detected: " + functionName + " with args: " + args);
                            return functionCallResponse.toString();
                        }

                        // Check for text response
                        if (firstPart.has("text")) {
                            String text = firstPart.getString("text");
                            Log.d("GeminiClient", "Text response detected: " + text);
                            return text;
                        }
                    }
                }
            }
        }

        // Fallback: try to extract text from any part of the response
        try {
            String textResponse = root.getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text");
            return textResponse;
        } catch (Exception e) {
            Log.e("GeminiClient", "Failed to parse response: " + jsonResponse, e);
            return "I apologize, but I couldn't process your request properly.";
        }
    }
}