package com.example.carassist;

import androidx.annotation.NonNull;

/**
 * Model for storing a single message in the session history.
 */
public class ChatMessage {
    private final String role; // "user" or "model"
    private final String text;

    public ChatMessage(String role, String text) {
        this.role = role;
        this.text = text;
    }

    public String getRole() {
        return role;
    }

    public String getText() {
        return text;
    }

    @NonNull
    @Override
    public String toString() {
        return role + ": " + text;
    }
}
