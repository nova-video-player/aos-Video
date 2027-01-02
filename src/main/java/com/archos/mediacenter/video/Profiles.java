package com.archos.mediacenter.video;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import androidx.preference.Preference;

import com.archos.filecorelibrary.ProfileStorage;

public final class Profiles {
    public static final String CHANNEL_CARD = "com.archos.mediacenter.video.CHANNEL_CARD";
    static final String OPEN = "com.archos.mediacenter.video.OPEN_PROFILE";
    static final String TARGET = "profile_id";

    static final String ASK = "ask";
    static final String LAUNCH = "launch";
    static final String COUNT = "count";

    private Profiles() {}

    static SharedPreferences registry(Context context) {
        return context.getSharedPreferences(ProfileStorage.REGISTRY, Context.MODE_PRIVATE);
    }

    static String name(Context context, int id) {
        return registry(context).getString("name_" + id, context.getString(R.string.profile_main));
    }

    static boolean ask(Context context) {
        return registry(context).getBoolean(ASK, false);
    }

    public static void bind(Context context, Preference preference) {
        preference.setSummary(name(context, ProfileStorage.current()));
        preference.setOnPreferenceClickListener(item -> {
            context.startActivity(new Intent(context, ProfileActivity.class));
            return true;
        });
    }
}
