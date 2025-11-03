package com.example.carassist;

/**
 * Model for storing a single key-value fact in long-term user memory.
 */
public class UserFact {
    private final String key;
    private final String value;

    public UserFact(String key, String value) {
        this.key = key;
        this.value = value;
    }

    public String getKey() {
        return key;
    }

    public String getValue() {
        return value;
    }
}
