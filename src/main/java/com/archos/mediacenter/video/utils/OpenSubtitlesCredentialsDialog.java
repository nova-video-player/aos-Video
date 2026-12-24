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
import android.view.View.OnClickListener;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;

import com.archos.mediacenter.video.CustomApplication;
import com.archos.mediacenter.video.R;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class OpenSubtitlesCredentialsDialog extends DialogFragment {

    private static final Logger log = LoggerFactory.getLogger(OpenSubtitlesCredentialsDialog.class);

    final public static String OPENSUBTITLES_USERNAME = OpenSubtitlesApiHelper.OPENSUBTITLES_USERNAME;
    final public static String OPENSUBTITLES_PASSWORD = OpenSubtitlesApiHelper.OPENSUBTITLES_PASSWORD;

    final private static String USERNAME = "username";
    final private static String PASSWORD = "password";

    private AlertDialog mDialog;
    private SharedPreferences mPreferences;
    private String mUsername = "";
    private String mPassword = "";
    private OnClickListener mOnCancelClickListener;

    public OpenSubtitlesCredentialsDialog() {
    }

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        Bundle args = getArguments();
        if (args != null) {
            mUsername = args.getString(USERNAME, "");
            mPassword = args.getString(PASSWORD, "");
        }

        mPreferences = getContext().getApplicationContext().getSharedPreferences("opensubtitles_credentials", Context.MODE_PRIVATE);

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

        AlertDialog.Builder builder = new AlertDialog.Builder(getActivity())
                .setTitle(R.string.dialog_subloader_credentials)
                .setView(v)
                .setNegativeButton(android.R.string.cancel, (dialogInterface, i) -> {
                    if (mOnCancelClickListener != null)
                        mOnCancelClickListener.onClick(null);
                })
                .setPositiveButton(android.R.string.ok, (dialog, id) -> {
                    if (!usernameEt.getText().toString().isEmpty()) {
                        final String username = usernameEt.getText().toString();
                        final String password = passwordEt.getText().toString();
                        new ValidateCredentialsTask(getActivity().getString(R.string.opensubtitles_api_key), username, password).execute();
                    }
                    if (usernameEt.getText().toString().isEmpty() || passwordEt.getText().toString().isEmpty())
                        Toast.makeText(getActivity(), getString(R.string.dialog_subloader_credentials_empty), Toast.LENGTH_SHORT).show();
                });
        mDialog = builder.create();
        return mDialog;
    }

    private void storeCredentials(String username, String password) {
        mPreferences.edit().putString(OPENSUBTITLES_USERNAME, username).apply();
        mPreferences.edit().putString(OPENSUBTITLES_PASSWORD, password).apply();
    }

    private class ValidateCredentialsTask {
        private final String apiKey;
        private final String username;
        private final String password;
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private final Handler handler = new Handler(Looper.getMainLooper());

        ValidateCredentialsTask(String apiKey, String username, String password) {
            this.apiKey = apiKey;
            this.username = username;
            this.password = password;
        }

        void execute() {
            executor.execute(() -> {
                boolean credentialsValid;
                try {
                    credentialsValid = OpenSubtitlesApiHelper.login(apiKey, username, password);
                } catch (IOException e) {
                    log.error("ValidateCredentialsTask: caught IOException");
                    credentialsValid = false;
                }
                final boolean valid = credentialsValid;
                handler.post(() -> {
                    if (valid) {
                        storeCredentials(username, password);
                        OpenSubtitlesApiHelper.persistStatus(CustomApplication.getAppContext(),
                                OpenSubtitlesApiHelper.OS_STATUS_OK, -1, -1, "");
                    } else {
                        storeCredentials("", "");
                        OpenSubtitlesApiHelper.persistStatus(CustomApplication.getAppContext(),
                                OpenSubtitlesApiHelper.OS_STATUS_BAD_CREDENTIALS, -1, -1, "");
                        Toast.makeText(CustomApplication.getAppContext(), R.string.toast_subloader_login_failed, Toast.LENGTH_SHORT).show();
                    }
                });
                executor.shutdown();
            });
        }
    }

}
