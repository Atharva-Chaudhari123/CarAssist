package com.example.carassist;

/**
 * Simple data classes and enums to manage the UI state for the Gemini chat.
 */
public class AppStates {

    // Enum to represent the current interaction status for UI display
    public enum ChatStatus {
        IDLE("Tap the Mic to chat."),
        LISTENING("Listening... Say your command."),
        THINKING("Thinking..."),
        ERROR("An error occurred. Try again.");

        private final String message;

        ChatStatus(String message) {
            this.message = message;
        }

        public String getMessage() {
            return message;
        }
    }

    /**
     * Data class to hold the complete conversation state for the screen.
     */
    public static class ChatState {
        public final ChatStatus status;
        public final String geminiResponse; // The AI's final text reply

        public ChatState(ChatStatus status, String geminiResponse) {
            this.status = status;
            this.geminiResponse = geminiResponse;
        }
    }
}
