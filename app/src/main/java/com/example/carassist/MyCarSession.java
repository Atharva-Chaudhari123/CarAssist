package com.example.carassist;
// MyCarSession.java
import android.content.Intent;
import androidx.annotation.NonNull;
import androidx.car.app.Screen;
import androidx.car.app.Session;

public class MyCarSession extends Session {

    public MyCarSession() {
        super();
    }

    @NonNull
    @Override
    public Screen onCreateScreen(@NonNull Intent intent) {
        // This is where you return your first screen.
        // Let's assume you have a screen named "MainScreen".
        return new MainScreen(getCarContext());
    }
}
