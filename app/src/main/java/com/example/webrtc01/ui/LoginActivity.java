package com.example.webrtc01.ui;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.webrtc01.databinding.ActivityLoginBinding;
import com.example.webrtc01.repository.MainRepository;
import com.permissionx.guolindev.PermissionX;

public class LoginActivity extends AppCompatActivity {

    private ActivityLoginBinding views;
    private MainRepository mainRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        views = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(views.getRoot());
        init();
    }

    private void init() {
        mainRepository = MainRepository.getInstance();
        views.enterBtn.setOnClickListener(v -> {
            PermissionX.init(this)
                    .permissions(
                            android.Manifest.permission.CAMERA,
                            android.Manifest.permission.RECORD_AUDIO
                    )
                    .request((allGranted, grantedList, deniedList) -> {
                        if (allGranted) {
                            String username = views.username.getText().toString().trim();
                            String passphrase = views.passphrase.getText().toString().trim();

                            // 🔑 Set passphrase before login
                            mainRepository.setSharedPassphrase(username, passphrase.toCharArray());

                            mainRepository.login(
                                    username,
                                    getApplicationContext(),
                                    () -> startActivity(new Intent(LoginActivity.this, CallActivity.class))
                            );
                        }else {
                            Toast.makeText(this, "Camera and audio permissions are required", Toast.LENGTH_SHORT).show();
                            views.enterBtn.setEnabled(false);}
                    });
        });
    }
}
