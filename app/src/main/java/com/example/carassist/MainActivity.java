package com.example.carassist;


import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import android.content.Intent;


import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;


import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private EditText apiKeyEditText;
    private TextView userEmailText;
    private RecyclerView factsRecyclerView;
    private Button saveApiKeyButton, logoutButton;
    private FactsAdapter factsAdapter;
    private MemoryManager memoryManager;
    private List<UserFact> userFacts = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // CORRECT ORDER: Initialize MemoryManager FIRST
        initializeFirebase();
        initializeMemoryManager();
        initializeViews();
        loadUserData();
        loadStoredFacts(); // Now memoryManager is ready
    }

    private void initializeMemoryManager() {
        memoryManager = new MemoryManager(this);
    }

    private void initializeFirebase() {
        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
    }

    private void initializeViews() {
        userEmailText = findViewById(R.id.userEmailText);
        apiKeyEditText = findViewById(R.id.apiKeyEditText);
        saveApiKeyButton = findViewById(R.id.saveApiKeyButton);
        logoutButton = findViewById(R.id.logoutButton);
        factsRecyclerView = findViewById(R.id.factsRecyclerView);

        // Setup RecyclerView
        factsAdapter = new FactsAdapter(userFacts);
        factsRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        factsRecyclerView.setAdapter(factsAdapter);

        setupClickListeners();
    }

    private void setupClickListeners() {
        saveApiKeyButton.setOnClickListener(v -> saveApiKey());
        logoutButton.setOnClickListener(v -> logoutUser());
    }

    private void loadUserData() {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser != null) {
            userEmailText.setText("Logged in as: " + currentUser.getEmail());
            loadStoredApiKey();
        } else {
            // User not logged in, go back to login
            startActivity(new Intent(this, LoginActivity.class));
            finish();
        }
    }

    private void loadStoredApiKey() {
        if (memoryManager.hasGeminiApiKey()) {
            String maskedKey = memoryManager.getMaskedApiKey();
            apiKeyEditText.setText(maskedKey);
            apiKeyEditText.setHint("API Key is saved (click to change)");
        }
    }

    private void saveApiKey() {
        String apiKey = apiKeyEditText.getText().toString().trim();

        if (apiKey.isEmpty()) {
            Toast.makeText(this, "Please enter your Gemini API Key", Toast.LENGTH_SHORT).show();
            return;
        }

        if (!apiKey.startsWith("AIza")) {
            Toast.makeText(this, "Please enter a valid Gemini API Key", Toast.LENGTH_SHORT).show();
            return;
        }

        memoryManager.saveGeminiApiKey(apiKey);
        Toast.makeText(this, "API Key saved successfully!", Toast.LENGTH_SHORT).show();

        String maskedKey = memoryManager.getMaskedApiKey();
        apiKeyEditText.setText(maskedKey);
    }

    private void loadStoredFacts() {
        Log.d(TAG, "Loading facts from local storage");

        List<UserFact> facts = memoryManager.getUserFactsForDisplay();

        if (memoryManager.hasUserFacts()) {
            userFacts.clear();
            userFacts.addAll(facts);
            factsAdapter.notifyDataSetChanged();
            Log.d(TAG, "Loaded " + userFacts.size() + " facts from local storage");
        } else {
            showNoFactsMessage();
            Log.d(TAG, "No facts found in local storage");
        }
    }

    private void showNoFactsMessage() {
        userFacts.clear();
        userFacts.add(new UserFact("info", "No facts stored yet. Start chatting in your car!"));
        factsAdapter.notifyDataSetChanged();
    }

    private void logoutUser() {
        mAuth.signOut();
        GoogleSignIn.getClient(this, new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).build())
                .signOut()
                .addOnCompleteListener(this, task -> {
                    Toast.makeText(this, "Logged out successfully", Toast.LENGTH_SHORT).show();
                    Intent intent = new Intent(MainActivity.this, LoginActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                });
    }

    @Override
    protected void onStart() {
        super.onStart();
        Log.d(TAG, "MainActivity started");
    }

    @Override
    protected void onStop() {
        super.onStop();
        Log.d(TAG, "MainActivity stopped");
    }
}