package com.example.carassist;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.Scope;
import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;

public class LoginActivity extends AppCompatActivity {

    private static final int RC_GOOGLE_SIGN_IN = 1001;
    private static final String TAG = "LoginActivity";

    // Calendar scope constant
    private static final String CALENDAR_READONLY_SCOPE = "https://www.googleapis.com/auth/calendar.readonly";

    private FirebaseAuth mAuth;
    private GoogleSignInClient googleSignInClient;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.login_activity);

        initializeFirebase();
        setupGoogleSignIn();
        checkExistingSignIn();
    }

    private void initializeFirebase() {
        mAuth = FirebaseAuth.getInstance();
    }

    private void setupGoogleSignIn() {
        // Define the calendar scope

        GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(getString(R.string.default_web_client_id))
                .requestEmail()
                .requestServerAuthCode(getString(R.string.default_web_client_id))
                .requestScopes(

                        new Scope(CALENDAR_READONLY_SCOPE),
                    new Scope("https://www.googleapis.com/auth/gmail.readonly"),
                    new Scope("https://www.googleapis.com/auth/gmail.send")

                )

                .build();

        googleSignInClient = GoogleSignIn.getClient(this, gso);

        findViewById(R.id.btn_google_signin).setOnClickListener(v -> signInWithGoogle());
    }

    private void checkExistingSignIn() {
        GoogleSignInAccount account = GoogleSignIn.getLastSignedInAccount(this);
        if (account != null) {
            Log.d(TAG, "User already signed in, redirecting to MainActivity");
            navigateToMainActivity();
        }
    }

    private void signInWithGoogle() {
        Log.d(TAG, "Initiating Google Sign-In");
        Intent signInIntent = googleSignInClient.getSignInIntent();
        startActivityForResult(signInIntent, RC_GOOGLE_SIGN_IN);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == RC_GOOGLE_SIGN_IN) {
            Task<GoogleSignInAccount> task = GoogleSignIn.getSignedInAccountFromIntent(data);
            handleGoogleSignInResult(task);
        }
    }

    private void handleGoogleSignInResult(Task<GoogleSignInAccount> completedTask) {
        try {
            GoogleSignInAccount account = completedTask.getResult(ApiException.class);
            Log.d(TAG, "Google Sign-In successful: " + account.getEmail());

            // Check if calendar scope was granted
            boolean hasCalendarAccess = false;
            for (Scope scope : account.getGrantedScopes()) {
                if (scope.getScopeUri().equals(CALENDAR_READONLY_SCOPE)) {
                    hasCalendarAccess = true;
                    break;
                }
            }

            Log.d(TAG, "Calendar access granted: " + hasCalendarAccess);

            firebaseAuthWithGoogle(account.getIdToken());

        } catch (ApiException e) {
            Log.e(TAG, "Google Sign-In failed with code: " + e.getStatusCode(), e);
            Toast.makeText(this, "Google sign-in failed. Please try again.", Toast.LENGTH_SHORT).show();
        }
    }

    private void firebaseAuthWithGoogle(String idToken) {
        AuthCredential credential = GoogleAuthProvider.getCredential(idToken, null);
        mAuth.signInWithCredential(credential)
                .addOnCompleteListener(this, task -> {
                    if (task.isSuccessful()) {
                        FirebaseUser user = mAuth.getCurrentUser();
                        Log.d(TAG, "Firebase authentication successful: " + user.getEmail());
                        saveUserToFirestore(user);
                        navigateToMainActivity();
                    } else {
                        Log.e(TAG, "Firebase authentication failed", task.getException());
                        Toast.makeText(LoginActivity.this,
                                "Authentication failed. Please try again.", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void saveUserToFirestore(FirebaseUser user) {
        // Initialize MemoryManager for this user
        MemoryManager memoryManager = new MemoryManager(LoginActivity.this);

        Log.d(TAG, "User signed in: " + user.getEmail() + ", Facts count: " +
                memoryManager.getUserFactsForDisplay().size());
    }

    private void navigateToMainActivity() {
        Intent intent = new Intent(LoginActivity.this, MainActivity.class);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onStart() {
        super.onStart();
        Log.d(TAG, "LoginActivity started");
    }

    @Override
    protected void onStop() {
        super.onStop();
        Log.d(TAG, "LoginActivity stopped");
    }
}