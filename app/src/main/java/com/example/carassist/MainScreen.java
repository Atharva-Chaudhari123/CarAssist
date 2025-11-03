package com.example.carassist;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.car.app.CarContext;
import androidx.car.app.Screen;
import androidx.car.app.model.Action;
import androidx.car.app.model.ActionStrip;
import androidx.car.app.model.CarIcon;
import androidx.car.app.model.LongMessageTemplate;
import androidx.car.app.model.Pane;
import androidx.car.app.model.PaneTemplate;
import androidx.car.app.model.Template;
import androidx.core.graphics.drawable.IconCompat;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.content.Intent;
import android.os.Bundle;
import java.util.ArrayList;

import org.json.JSONObject;

import static com.example.carassist.AppStates.ChatStatus;
import static com.example.carassist.AppStates.ChatState;

public class MainScreen extends Screen implements DefaultLifecycleObserver {

    // --- Resources and Threading ---
    private static final int MIC_ICON = android.R.drawable.ic_btn_speak_now;
    private static final int RESET_ICON = android.R.drawable.ic_menu_delete;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private TextToSpeech textToSpeech;
    private SpeechRecognizer speechRecognizer;
    private boolean isTtsInitialized = false;

    // --- Memory and State ---
    private ChatState chatState;
    private final MemoryManager memoryManager;

    // --- Chat History Management ---
    private final ArrayList<String> chatHistory = new ArrayList<>();
    private static final int MAX_CHAT_LINES = 10;

    // --- HostException Prevention ---
    private final Handler updateHandler = new Handler(Looper.getMainLooper());
    private static final long MIN_UPDATE_INTERVAL = 300; // 300ms between updates
    private long lastUpdateTime = 0;
    private volatile boolean isScreenActive = true;
    private final Object updateLock = new Object();
    private ChatState pendingState = null;

    private final Runnable safeUpdateRunnable = new Runnable() {
        @Override
        public void run() {
            synchronized (updateLock) {
                if (pendingState != null && isScreenActive) {
                    chatState = pendingState;
                    pendingState = null;
                    performSafeInvalidate();
                }
            }
        }
    };

    public MainScreen(@NonNull CarContext carContext) {
        super(carContext);
        getLifecycle().addObserver(this);

        // 1. Initialize Memory Manager
        this.memoryManager = new MemoryManager(carContext);

        // 2. Initialize TTS
        initializeTextToSpeech();

        // 3. Initialize SpeechRecognizer
        initializeSpeechRecognizer();

        // 4. Set Initial State (loads persistent memory facts)
        String welcomeMessage = getInitialWelcomeMessage(memoryManager.getUserMemoryFacts());
        this.chatState = new ChatState(ChatStatus.IDLE, welcomeMessage);
        addToChatHistory(welcomeMessage);
    }

    // --- Lifecycle Methods ---
    @Override
    public void onStart(@NonNull LifecycleOwner owner) {
        isScreenActive = true;
        Log.d("MainScreen", "Screen started");
    }

    @Override
    public void onStop(@NonNull LifecycleOwner owner) {
        isScreenActive = false;
        // Clean up any pending updates
        updateHandler.removeCallbacks(safeUpdateRunnable);
        synchronized (updateLock) {
            pendingState = null;
        }
        Log.d("MainScreen", "Screen stopped");
    }

    @Override
    public void onDestroy(@NonNull LifecycleOwner owner) {
        isScreenActive = false;
        updateHandler.removeCallbacksAndMessages(null);

        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
        }
        if (speechRecognizer != null) {
            mainHandler.post(speechRecognizer::destroy);
        }
        executor.shutdown();
        DefaultLifecycleObserver.super.onDestroy(owner);
        Log.d("MainScreen", "Screen destroyed");
    }

    // --- Chat History Management ---
    private void addToChatHistory(String message) {
        if (message != null && !message.trim().isEmpty()) {
            // Split long messages into manageable chunks
            String[] lines = message.split("\n");
            for (String line : lines) {
                if (line.length() > 200) {
                    // Split very long lines
                    for (int i = 0; i < line.length(); i += 200) {
                        int end = Math.min(line.length(), i + 200);
                        chatHistory.add(line.substring(i, end));
                    }
                } else {
                    chatHistory.add(line);
                }
            }

            // Keep history manageable
            while (chatHistory.size() > MAX_CHAT_LINES) {
                chatHistory.remove(0);
            }
        }
    }

    private String getFormattedChatHistory() {
        if (chatHistory.isEmpty()) {
            return "No conversation yet. Tap the microphone to start speaking.";
        }

        StringBuilder history = new StringBuilder();
        for (String line : chatHistory) {
            history.append(line).append("\n");
        }
        return history.toString().trim();
    }

    // --- Speech Recognizer Setup ---
    private void initializeSpeechRecognizer() {
        mainHandler.post(() -> {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(getCarContext());
            speechRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {}
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {}

                @Override
                public void onError(int error) {
                    if (error != SpeechRecognizer.ERROR_CLIENT && error != SpeechRecognizer.ERROR_NO_MATCH) {
                        updateState(ChatStatus.ERROR, getErrorText(error));
                    } else {
                        updateState(ChatStatus.IDLE, "No voice input detected. Try again.");
                    }
                }

                @Override
                public void onResults(Bundle results) {
                    ArrayList<String> matches =
                            results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty()) {
                        onInputTextCompleted(matches.get(0));
                    } else {
                        updateState(ChatStatus.IDLE, "No voice input detected.");
                    }
                }

                @Override public void onPartialResults(Bundle partialResults) {}
                @Override public void onEvent(int eventType, Bundle params) {}
            });
        });
    }

    private String getErrorText(int errorCode) {
        switch (errorCode) {
            case SpeechRecognizer.ERROR_AUDIO: return "Audio recording error";
            case SpeechRecognizer.ERROR_CLIENT: return "Client side error";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: return "Insufficient permissions";
            case SpeechRecognizer.ERROR_NETWORK: return "Network error";
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: return "Network timeout";
            case SpeechRecognizer.ERROR_NO_MATCH: return "No match";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY: return "Recognizer busy";
            case SpeechRecognizer.ERROR_SERVER: return "Server error";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: return "No speech input";
            default: return "Didn't understand, please try again.";
        }
    }

    // --- TTS Methods ---
    private void initializeTextToSpeech() {
        mainHandler.post(() -> textToSpeech = new TextToSpeech(getCarContext(), status -> {
            if (status == TextToSpeech.SUCCESS) {
                int result = textToSpeech.setLanguage(Locale.US);
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.e("TTS", "Language not supported!");
                } else {
                    isTtsInitialized = true;
                }
            } else {
                Log.e("TTS", "TTS Initialization failed!");
            }
        }));
    }

    private void speak(String text) {
        if (isTtsInitialized && textToSpeech != null) {
            String ttsText = extractLatestResponse(text);
            textToSpeech.speak(ttsText, TextToSpeech.QUEUE_FLUSH, null, null);
        }
    }

    private String extractLatestResponse(String fullText) {
        if (fullText == null) return "";
        String[] parts = fullText.split("You:");
        if (parts.length > 1) {
            String lastPart = parts[parts.length - 1];
            return lastPart.trim();
        }
        return fullText;
    }

    // --- Session Management ---
    private String getInitialWelcomeMessage(List<UserFact> facts) {
        if (!facts.isEmpty()) {
            String name = facts.stream().filter(f -> f.getKey().equals("driverName")).findFirst()
                    .map(UserFact::getValue).orElse("driver");
            return "Welcome back, " + name + "! I remember " + facts.size() + " facts. What's on your mind?";
        }
        return "Welcome to Car Assistant. I'm ready for your command.";
    }

    private void clearSessionAndRefresh() {
        memoryManager.clearSessionMemory();
        String welcomeMessage = getInitialWelcomeMessage(memoryManager.getUserMemoryFacts());
        updateState(ChatStatus.IDLE, welcomeMessage);
    }

    private void clearAllMemoryAndRefresh() {
        memoryManager.clearAllMemory();
        String welcomeMessage = getInitialWelcomeMessage(memoryManager.getUserMemoryFacts());
        updateState(ChatStatus.IDLE, welcomeMessage);
    }

    // --- Voice Input ---
    private void startVoiceInput() {
        if (textToSpeech != null && textToSpeech.isSpeaking()) {
            textToSpeech.stop();
        }
        updateState(ChatStatus.THINKING, "");

        if (speechRecognizer != null && SpeechRecognizer.isRecognitionAvailable(getCarContext())) {
            mainHandler.post(() -> {
                Intent recognizerIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                recognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                recognizerIntent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
                speechRecognizer.startListening(recognizerIntent);
            });
        } else {
            updateState(ChatStatus.ERROR, "Speech recognition not available.");
        }
    }

    private void onInputTextCompleted(@NonNull String text) {
        if (text.trim().isEmpty()) {
            updateState(ChatStatus.IDLE, "No voice input detected. Try again.");
            return;
        }

        final String userQuery = text.trim();
        memoryManager.addToSessionHistory("user", userQuery);

        executor.execute(() -> {
            String geminiResult;
            ChatStatus finalStatus = ChatStatus.IDLE;
            String finalResponse;

            try {
                geminiResult = GeminiClient.getGeminiResponse(
                        userQuery,
                        memoryManager.getSessionHistory(),
                        memoryManager.getUserMemoryFacts()
                );

                // Check if this is a function call response
                if (geminiResult != null && geminiResult.contains("\"functionCall\":true")) {
                    JSONObject functionResponse = new JSONObject(geminiResult);
                    if (functionResponse.getBoolean("functionCall")) {
                        String functionName = functionResponse.getString("name");
                        JSONObject args = functionResponse.getJSONObject("args");

                        // Execute the function call and get the result
                        String functionResult = executeFunctionCall(functionName, args);
                        finalResponse = functionResult;

                        // Add both the function execution and result to session history
                        memoryManager.addToSessionHistory("model", "I'll save that information for you.");
                        memoryManager.addToSessionHistory("model", functionResult);
                    } else {
                        finalResponse = geminiResult;
                    }
                } else {
                    // Normal text response
                    finalResponse = geminiResult;
                    if (finalResponse != null) {
                        memoryManager.addToSessionHistory("model", finalResponse);
                    }
                }
            } catch (Exception e) {
                Log.e("Gemini", "API/Execution Error: " + e.getMessage());
                String errorDetail = e.getMessage() != null ? e.getMessage().split(":")[0] : "Unknown API issue.";
                finalResponse = "Sorry, I encountered an error: " + errorDetail;
                finalStatus = ChatStatus.ERROR;
            }

            ChatStatus finalStatus1 = finalStatus;
            String finalResponse1 = finalResponse;
            mainHandler.post(() -> {
                updateState(finalStatus1, finalResponse1);
                if (finalStatus1 == ChatStatus.IDLE && finalResponse1 != null) {
                    speak(finalResponse1);
                }
            });
        });
    }

    private String executeFunctionCall(String functionName, JSONObject args) {
        try {
            if ("saveUserFact".equals(functionName)) {
                String key = args.getString("key");
                String value = args.getString("value");
                memoryManager.saveUserFact(key, value);

                String response = "I've saved that information! I'll remember that your " + key + " is " + value + ".";
                Log.i("FunctionCall", "Saved user fact: " + key + " = " + value);
                return response;
            } else {
                Log.w("FunctionCall", "Unknown function requested: " + functionName);
                return "I'm not able to perform that action right now.";
            }
        } catch (Exception e) {
            Log.e("FunctionCall", "Error executing function " + functionName + ": " + e.getMessage());
            return "Sorry, I encountered an error while saving your information.";
        }
    }

    // --- Safe State Management (HostException Prevention) ---
    private void updateState(@NonNull ChatStatus status, @NonNull String response) {
        updateState(status, response, null);
    }

    private void updateState(@NonNull ChatStatus status, @NonNull String response,
                             @Nullable String originalQuery) {
        String displayText = response;
        if (originalQuery != null && !originalQuery.isEmpty() && status == ChatStatus.IDLE) {
            displayText = "You: " + originalQuery + "\n\n" + response;
        }

        ChatState newState = new ChatState(status, displayText);
        scheduleStateUpdate(newState);
    }

    private void scheduleStateUpdate(ChatState newState) {
        synchronized (updateLock) {
            pendingState = newState;
            long currentTime = System.currentTimeMillis();
            long timeSinceLastUpdate = currentTime - lastUpdateTime;

            if (timeSinceLastUpdate >= MIN_UPDATE_INTERVAL) {
                // Safe to update immediately
                updateHandler.removeCallbacks(safeUpdateRunnable);
                updateHandler.post(safeUpdateRunnable);
            } else {
                // Schedule update after minimum interval
                updateHandler.removeCallbacks(safeUpdateRunnable);
                updateHandler.postDelayed(safeUpdateRunnable, MIN_UPDATE_INTERVAL - timeSinceLastUpdate);
            }
        }
    }

    private void performSafeInvalidate() {
        if (!isScreenActive) {
            Log.d("MainScreen", "Screen not active, skipping invalidate");
            return;
        }

        try {
            lastUpdateTime = System.currentTimeMillis();
            invalidate();
            Log.d("MainScreen", "Screen invalidated successfully");
        } catch (Exception e) {
            Log.e("MainScreen", "HostException in performSafeInvalidate: " + e.getMessage());
            // Don't rethrow - just log and continue
        }
    }

    // --- Template Building ---
    @NonNull
    @Override
    public Template onGetTemplate() {
        try {
            if (!isScreenActive) {
                // Return a simple template if screen is not active
                return new PaneTemplate.Builder(new Pane.Builder().setLoading(true).build())
                        .setTitle("Car Assistant")
                        .build();
            }

            Action micAction = new Action.Builder()
                    .setTitle("Speak")
                    .setIcon(new CarIcon.Builder(
                            IconCompat.createWithResource(getCarContext(), MIC_ICON)).build())
                    .setOnClickListener(this::startVoiceInput)
                    .build();

            Action resetSessionAction = new Action.Builder()
                    .setIcon(new CarIcon.Builder(
                            IconCompat.createWithResource(getCarContext(), RESET_ICON)).build())
                    .setOnClickListener(this::clearSessionAndRefresh)
                    .build();

            ActionStrip actionStrip = new ActionStrip.Builder()
                    .addAction(micAction)
                    .addAction(resetSessionAction)
                    .build();

            if (chatState.status == ChatStatus.THINKING) {
                return new PaneTemplate.Builder(new Pane.Builder().setLoading(true).build())
                        .setTitle("Gemini Co-Pilot")
                        .setActionStrip(actionStrip)
                        .build();
            } else {
                String displayText = chatState.geminiResponse;
                if (displayText.length() > 1000) {
                    displayText = displayText.substring(0, 1000) + "\n\n[Message truncated for display...]";
                }

                return new LongMessageTemplate.Builder(displayText)
                        .setTitle("Gemini Co-Pilot")
                        .setActionStrip(actionStrip)
                        .build();
            }
        } catch (Exception e) {
            Log.e("MainScreen", "Error building template: " + e.getMessage());
            // Fallback template
            return new PaneTemplate.Builder(new Pane.Builder().setLoading(true).build())
                    .setTitle("Car Assistant")
                    .build();
        }
    }
}