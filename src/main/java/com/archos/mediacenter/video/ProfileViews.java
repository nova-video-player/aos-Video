package com.archos.mediacenter.video;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.archos.filecorelibrary.ProfileStorage;

public final class ProfileViews {
    private static final int[] COLORS = {0xff3664cc, 0xffa14786, 0xff087c70, 0xff99532e};

    private ProfileViews() {}

    public static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable shape(Context context, int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(context, radius));
        return background;
    }

    static TextView label(Context context, String text, int size) {
        TextView label = new TextView(context);
        label.setText(text);
        label.setTextSize(size);
        label.setSingleLine();
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setTextColor(0xfff1f4ff);
        label.setGravity(Gravity.CENTER_VERTICAL);
        return label;
    }

    private static TextView avatar(Context context, int id, String name, int textSize) {
        boolean add = id < 0;
        String initial = add ? "+" : name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(java.util.Locale.getDefault());
        TextView avatar = label(context, initial, textSize);
        avatar.setTypeface(Typeface.DEFAULT_BOLD);
        avatar.setGravity(Gravity.CENTER);
        avatar.setIncludeFontPadding(false);
        avatar.setBackground(shape(context, add ? 0xff2c3b55 : COLORS[id % COLORS.length], 40));
        return avatar;
    }

    static void styleAction(View view, boolean selected, int radius) {
        styleAction(view, selected, radius, selected ? 0xff263853 : 0);
    }

    private static void styleAction(View view, boolean selected, int radius, int color) {
        Context context = view.getContext();
        GradientDrawable normal = shape(context, color, radius);
        if (selected) normal.setStroke(dp(context, 2), 0xff91b5ff);
        GradientDrawable focused = shape(context, 0xff4266ae, radius);
        focused.setStroke(dp(context, 2), 0xffdce8ff);

        StateListDrawable background = new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_pressed}, focused);
        background.addState(new int[]{android.R.attr.state_focused}, focused);
        background.addState(new int[0], normal);
        view.setBackground(background);
        view.setFocusable(true);
        view.setClickable(true);
    }

    public static LinearLayout switcher(Context context, int id) {
        String name = Profiles.name(context, id);
        LinearLayout button = new LinearLayout(context);
        button.setGravity(Gravity.CENTER_VERTICAL);
        styleAction(button, false, 24, 0xff263853);
        button.setPaddingRelative(dp(context, 6), 0, dp(context, 8), 0);

        int size = dp(context, 30);
        button.addView(avatar(context, id, name, 15), size, size);
        TextView title = label(context, name, 15);
        title.setPaddingRelative(dp(context, 8), 0, dp(context, 4), 0);
        button.addView(title, new LinearLayout.LayoutParams(-2, -1, 1));

        ImageView arrow = new ImageView(context);
        arrow.setImageResource(R.drawable.profile_dropdown);
        button.addView(arrow, dp(context, 20), dp(context, 20));
        return button;
    }

    static LinearLayout tile(Context context, int id) {
        boolean active = id == ProfileStorage.current();
        String name = id < 0 ? context.getString(R.string.profile_add) : Profiles.name(context, id);
        LinearLayout tile = new LinearLayout(context);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        styleAction(tile, active, 16);
        tile.setSelected(active);
        tile.setPadding(dp(context, 8), dp(context, 10), dp(context, 8), dp(context, 10));

        int size = dp(context, 56);
        tile.addView(avatar(context, id, name, id < 0 ? 30 : 24), size, size);

        TextView title = label(context, name, 14);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.topMargin = dp(context, 8);
        tile.addView(title, titleParams);

        TextView status = label(context, context.getString(R.string.profile_active), 12);
        status.setGravity(Gravity.CENTER);
        status.setTextColor(0xffd2e1ff);
        status.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
        tile.addView(status, -1, -2);
        return tile;
    }
}
