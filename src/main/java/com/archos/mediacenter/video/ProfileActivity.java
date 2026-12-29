package com.archos.mediacenter.video;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Build;
import android.content.pm.ShortcutManager;
import android.content.pm.ShortcutInfo;
import android.graphics.drawable.Icon;
import android.widget.ScrollView;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.archos.filecorelibrary.ProfileStorage;
import com.archos.mediacenter.video.utils.MediaLibraryBackupService;

import static com.archos.mediacenter.video.ProfileViews.dp;

public class ProfileActivity extends Activity {
    private static final int TILE_WIDTH_DP = 144;

    private boolean launching;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        launching = getIntent().getBooleanExtra(Profiles.LAUNCH, false);
        prefs = Profiles.registry(this);
        int target = getIntent().getIntExtra(Profiles.TARGET, -1);
        if (state == null && launching && target >= 0 && target < prefs.getInt(Profiles.COUNT, 1)) {
            select(target);
            return;
        }
        showProfiles();
    }

    private void showProfiles() {
        int count = prefs.getInt(Profiles.COUNT, 1);
        int pad = dp(this, 24);
        int desiredWidth = dp(this, Math.max(500, Math.min(count + 1, 7) * TILE_WIDTH_DP + 48));
        int availableWidth = getResources().getDisplayMetrics().widthPixels - 2 * pad;
        int width = Math.min(desiredWidth, availableWidth);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(pad, pad, pad, pad);

        TextView heading = ProfileViews.label(this, getString(R.string.profile_title), 23);
        heading.setPadding(0, 0, 0, dp(this, 16));
        panel.addView(heading);

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setFocusable(false);
        scroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        scroll.setFillViewport(true);
        LinearLayout tiles = new LinearLayout(this);
        tiles.setGravity(Gravity.CENTER_HORIZONTAL);
        tiles.setPadding(0, 0, 0, dp(this, 12));
        scroll.addView(tiles, new ViewGroup.LayoutParams(-2, -2));
        panel.addView(scroll, -1, -2);

        View selected = null;
        for (int id = 0; id < count; id++) {
            final int target = id;
            View tile = ProfileViews.tile(this, id);
            tile.setOnClickListener(v -> select(target));
            addTile(tiles, tile);
            if (id == ProfileStorage.current()) selected = tile;
        }
        View add = ProfileViews.tile(this, -1);
        add.setOnClickListener(v -> editName(count, true));
        addTile(tiles, add);

        View divider = new View(this);
        divider.setBackgroundColor(0xff394861);
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, dp(this, 1));
        dividerParams.bottomMargin = dp(this, 12);
        panel.addView(divider, dividerParams);

        Switch ask = new Switch(this);
        ask.setText(R.string.profile_ask);
        ask.setTextColor(0xfff1f4ff);
        ask.setTextSize(16);
        ask.setSwitchPadding(dp(this, 12));
        ask.setPaddingRelative(dp(this, 12), 0, dp(this, 12), 0);
        ProfileViews.styleAction(ask, false, 12);
        ask.setChecked(Profiles.ask(this));
        ask.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean(Profiles.ASK, checked).apply());

        TextView rename = ProfileViews.label(this, getString(R.string.profile_rename_action), 16);
        rename.setGravity(Gravity.CENTER);
        rename.setPaddingRelative(dp(this, 16), 0, dp(this, 16), 0);
        ProfileViews.styleAction(rename, false, 12);
        rename.setOnClickListener(v -> editName(ProfileStorage.current(), false));
        int gap = dp(this, 16);
        int height = dp(this, 48);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY);
        ask.measure(View.MeasureSpec.UNSPECIFIED, heightSpec);
        rename.measure(View.MeasureSpec.UNSPECIFIED, heightSpec);
        boolean fitsInRow = ask.getMeasuredWidth() + gap + rename.getMeasuredWidth() <= width - 2 * pad;

        LinearLayout settings = new LinearLayout(this);
        settings.setGravity(Gravity.CENTER);
        settings.setOrientation(fitsInRow ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        settings.addView(ask, -2, height);
        LinearLayout.LayoutParams renameParams = new LinearLayout.LayoutParams(-2, height);
        if (fitsInRow) renameParams.setMarginStart(gap);
        else renameParams.topMargin = dp(this, 8);
        settings.addView(rename, renameParams);
        panel.addView(settings, -1, -2);

        if (Build.VERSION.SDK_INT >= 26) {
            ShortcutManager manager = getSystemService(ShortcutManager.class);
            if (manager != null && manager.isRequestPinShortcutSupported()) {
                TextView pin = ProfileViews.label(this, getString(R.string.profile_pin), 16);
                pin.setGravity(Gravity.CENTER);
                ProfileViews.styleAction(pin, false, 12);
                pin.setOnClickListener(v -> {
                    String[] names = new String[count];
                    for (int i = 0; i < count; i++) names[i] = Profiles.name(this, i);
                    new AlertDialog.Builder(this).setTitle(R.string.profile_pin)
                            .setItems(names, (dialog, id) -> {
                                if (!manager.requestPinShortcut(shortcut(id), null)) {
                                    Toast.makeText(this, R.string.profile_pin_error, Toast.LENGTH_LONG).show();
                                }
                            }).show();
                });
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, height);
                params.topMargin = dp(this, 8);
                panel.addView(pin, params);
            }
        }
        ScrollView content = new ScrollView(this);
        content.addView(panel);
        setContentView(content);
        getWindow().setBackgroundDrawable(ProfileViews.shape(this, 0xff151e30, 24));
        getWindow().setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (selected != null) selected.requestFocus();
    }

    @android.annotation.TargetApi(26)
    private ShortcutInfo shortcut(int id) {
        return new ShortcutInfo.Builder(this, "profile_" + id)
                .setShortLabel(Profiles.name(this, id))
                .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
                .setIntent(new Intent(this, EntryActivity.class)
                        .setAction(Profiles.OPEN).putExtra(Profiles.TARGET, id))
                .build();
    }

    private void addTile(LinearLayout tiles, View tile) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(this, TILE_WIDTH_DP - 8), -2);
        params.setMarginStart(dp(this, 4));
        params.setMarginEnd(dp(this, 4));
        tiles.addView(tile, params);
    }

    private void editName(int id, boolean create) {
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setHint(R.string.profile_name);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        if (!create) input.setText(Profiles.name(this, id));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(create ? R.string.profile_add : R.string.profile_rename)
                .setMessage(R.string.profile_info)
                .setView(input)
                .setNegativeButton(android.R.string.cancel, (d, which) -> showProfiles())
                .setOnCancelListener(d -> showProfiles())
                .setPositiveButton(android.R.string.ok, null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String value = input.getText().toString().trim();
            boolean valid = !value.isEmpty();
            for (int i = 0; i < prefs.getInt(Profiles.COUNT, 1); i++) {
                if (i != id && value.equalsIgnoreCase(Profiles.name(this, i))) valid = false;
            }
            if (!valid) {
                input.setError(getString(R.string.profile_invalid));
                return;
            }
            SharedPreferences.Editor editor = prefs.edit().putString("name_" + id, value);
            if (create) {
                editor.putInt(Profiles.COUNT, id + 1);
                editor.putString("remote_" + id, java.util.UUID.randomUUID().toString());
            }
            if (!editor.commit()) {
                input.setError(getString(R.string.profile_error));
                return;
            }
            dialog.dismiss();
            if (create) select(id);
            else {
                if (Build.VERSION.SDK_INT >= 26) {
                    ShortcutManager manager = getSystemService(ShortcutManager.class);
                    if (manager != null && manager.isRequestPinShortcutSupported()) {
                        manager.updateShortcuts(java.util.Collections.singletonList(shortcut(id)));
                    }
                }
                showProfiles();
            }
        });
    }

    private void select(int id) {
        if (id != ProfileStorage.current()) {
            if (MediaLibraryBackupService.isBusy()) {
                Toast.makeText(this, R.string.profile_backup_busy, Toast.LENGTH_LONG).show();
                showProfiles();
                return;
            }
            if (!prefs.edit().putInt(ProfileStorage.ACTIVE, id).commit()) {
                Toast.makeText(this, R.string.profile_error, Toast.LENGTH_LONG).show();
                showProfiles();
                return;
            }
            startActivity(new Intent(this, ProfileRestartActivity.class)
                    .putExtra("pid", android.os.Process.myPid())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        } else if (launching) {
            startActivity(new Intent(this, EntryActivity.class));
        }
        finish();
    }
}
