// Copyright 2020 Courville Software
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.archos.mediacenter.video.utils;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;

import com.archos.mediacenter.video.R;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class OpenSubtitlesCredentialsDialog extends DialogFragment {

    final public static String OPENSUBTITLES_USERNAME = OpenSubtitlesApiHelper.OPENSUBTITLES_USERNAME;
    final public static String OPENSUBTITLES_PASSWORD = OpenSubtitlesApiHelper.OPENSUBTITLES_PASSWORD;

    final private static String USERNAME = "username";
    final private static String PASSWORD = "password";

    private SharedPreferences mPreferences;
    private String mUsername = "";
    private String mPassword = "";

    public OpenSubtitlesCredentialsDialog() {
    }

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        Bundle args = getArguments();
        if (args != null) {
            mUsername = args.getString(USERNAME, "");
            mPassword = args.getString(PASSWORD, "");
        }

        mPreferences = getContext().getApplicationContext().getSharedPreferences(OpenSubtitlesApiHelper.OS_PREFS_NAME, Context.MODE_PRIVATE);

        if(mUsername.isEmpty()) // get previous username if it exists
            mUsername = mPreferences.getString(OPENSUBTITLES_USERNAME, "");

        final View v = getActivity().getLayoutInflater().inflate(R.layout.credential_layout, null);
        final EditText usernameEt = v.findViewById(R.id.username);
        final EditText passwordEt = v.findViewById(R.id.password);
        final CheckBox showPassword = v.findViewById(R.id.show_password_checkbox);
        showPassword.setOnCheckedChangeListener((compoundButton, b) -> {
            if (!b)
                passwordEt.setTransformationMethod(PasswordTransformationMethod.getInstance());
            else
                passwordEt.setTransformationMethod(HideReturnsTransformationMethod.getInstance());
        });
        usernameEt.setText(mUsername);
        passwordEt.setText(mPassword);

        AlertDialog dialog = new AlertDialog.Builder(requireActivity())
                .setTitle(R.string.dialog_subloader_credentials)
                .setView(v)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null)
                .create();
        dialog.setOnShowListener(ignored -> {
            View ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            ok.setOnClickListener(button -> {
                String username = usernameEt.getText().toString().trim();
                String password = passwordEt.getText().toString();
                if (username.isEmpty() || password.trim().isEmpty()) {
                    Toast.makeText(requireContext(), R.string.dialog_subloader_credentials_empty, Toast.LENGTH_SHORT).show();
                    return;
                }
                ok.setEnabled(false);
                usernameEt.setEnabled(false);
                passwordEt.setEnabled(false);
                verify(dialog, usernameEt, passwordEt, username, password);
            });
        });
        return dialog;
    }

    private void verify(AlertDialog dialog, EditText usernameEt, EditText passwordEt, String username, String password) {
        String key = getString(R.string.opensubtitles_api_key);
        Handler handler = new Handler(Looper.getMainLooper());
        ExecutorService executor = Executors.newSingleThreadExecutor();
        executor.execute(() -> {
            try {
                OpenSubtitlesApiHelper.VerifiedLogin result = OpenSubtitlesApiHelper.verifyLogin(key, username, password);
                handler.post(() -> {
                    if (getDialog() != dialog || !dialog.isShowing()) return;
                    if (result == null) {
                        showError(dialog, usernameEt, passwordEt, R.string.toast_subloader_login_failed);
                        return;
                    }
                    result.activate();
                    OpenSubtitlesApiHelper.saveVerifiedAccount(mPreferences, username, password);
                    dismissAllowingStateLoss();
                });
            } catch (IOException e) {
                handler.post(() -> showError(dialog, usernameEt, passwordEt, R.string.opensubtitles_summary_service_unavailable));
            }
        });
        executor.shutdown();
    }

    private void showError(AlertDialog dialog, EditText usernameEt, EditText passwordEt, int message) {
        if (getDialog() != dialog || !dialog.isShowing()) return;
        usernameEt.setEnabled(true);
        passwordEt.setEnabled(true);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
        Toast.makeText(dialog.getContext(), message, Toast.LENGTH_SHORT).show();
    }
}
