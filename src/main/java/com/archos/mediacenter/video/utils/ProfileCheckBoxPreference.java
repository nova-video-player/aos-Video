package com.archos.mediacenter.video.utils;

import android.content.Context;
import android.util.AttributeSet;

import androidx.preference.CheckBoxPreference;

import com.archos.filecorelibrary.ProfileStorage;

public final class ProfileCheckBoxPreference extends CheckBoxPreference {
    public ProfileCheckBoxPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        // Scope the key before AndroidX reads or persists the XML default.
        setKey(ProfileStorage.name(getKey()));
    }
}
