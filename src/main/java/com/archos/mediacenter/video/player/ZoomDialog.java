// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.player;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.DialogInterface;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.archos.mediacenter.video.R;

/**
 * Picture size on top of the selected video format, in 1% steps: proportional zoom (never
 * distorts), then width and height stretch (change the picture shape on purpose), see
 * SurfaceController.setZoomPercent() and setStretchPercent(). Used by the phone/tablet overflow
 * menu, the format button long press and the TV Format menu. The dialog is not dimmed and sits at
 * the top so the picture stays visible while adjusting.
 *
 * Fully operable without touch (TV remote, or keyboard/D-pad on the phone/tablet UI): only the
 * seekbars take the focus, left/right change the focused value by 1% (key repeat when held),
 * up/down move between rows and to Reset/OK, the focus starts on Zoom. While the dialog has the
 * focus the player shortcuts do not reach the player, so the same keys work here on the focused
 * row: -/+ (also W/E, keypad) step it, Backspace resets it.
 */
public class ZoomDialog extends AlertDialog {

    private static final int ROW_ZOOM = 0;
    private static final int ROW_WIDTH = 1;
    private static final int ROW_HEIGHT = 2;

    private final SurfaceController mSurfaceController;
    private final Runnable mOnZoomChanged; // shows the format/zoom OSD on each change
    private final SeekBar[] mSeekBars = new SeekBar[3];
    private final TextView[] mValues = new TextView[3];
    private boolean mUpdating = false;

    public ZoomDialog(Context context, SurfaceController surfaceController, Runnable onZoomChanged) {
        super(context);
        mSurfaceController = surfaceController;
        mOnZoomChanged = onZoomChanged;
        init(context);
    }

    /**
     * "Zoom 134% · Height 115%": the adjustments that differ from 100%, or null when there is
     * none. Shared by the format OSD and the TV Format menu item.
     */
    public static String pictureSizeText(Context context, SurfaceController surfaceController) {
        String text = null;
        text = append(context, text, surfaceController.getZoomPercent(), R.string.zoom_osd);
        text = append(context, text, surfaceController.getStretchWidthPercent(), R.string.stretch_width_osd);
        text = append(context, text, surfaceController.getStretchHeightPercent(), R.string.stretch_height_osd);
        return text;
    }

    private static String append(Context context, String text, int percent, int resId) {
        if (percent == SurfaceController.ZOOM_DEFAULT_PERCENT) return text;
        String part = context.getString(resId, percent);
        return text == null ? part : context.getString(R.string.format_zoom_osd, text, part);
    }

    @SuppressLint("InflateParams") // Custom content view for AlertDialog.setView() has no parent container at inflation
    private void init(Context context) {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        getWindow().getAttributes().gravity = Gravity.TOP;

        setTitle(R.string.zoom);
        View view = LayoutInflater.from(context).inflate(R.layout.zoom_dialog, null);
        setView(view);

        initRow(view.findViewById(R.id.zoom_row_zoom), ROW_ZOOM, R.string.zoom);
        initRow(view.findViewById(R.id.zoom_row_width), ROW_WIDTH, R.string.zoom_width);
        initRow(view.findViewById(R.id.zoom_row_height), ROW_HEIGHT, R.string.zoom_height);

        setButton(DialogInterface.BUTTON_POSITIVE, context.getString(android.R.string.ok), (DialogInterface.OnClickListener) null);
        // Listener set in onStart() so Reset does not dismiss the dialog.
        setButton(DialogInterface.BUTTON_NEUTRAL, context.getString(R.string.zoom_reset), (DialogInterface.OnClickListener) null);
        setCancelable(true);
        setCanceledOnTouchOutside(true);
    }

    private void initRow(View row, int index, int labelResId) {
        ((TextView) row.findViewById(R.id.zoom_label)).setText(labelResId);
        SeekBar seekBar = row.findViewById(R.id.zoom_seekbar);
        seekBar.setMax(SurfaceController.ZOOM_MAX_PERCENT - SurfaceController.ZOOM_MIN_PERCENT);
        seekBar.setKeyProgressIncrement(1);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!mUpdating) apply(index, progress + SurfaceController.ZOOM_MIN_PERCENT);
            }
            @Override
            public void onStartTrackingTouch(SeekBar bar) {}
            @Override
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        row.findViewById(R.id.zoom_minus).setOnClickListener(v -> apply(index, value(index) - 1));
        row.findViewById(R.id.zoom_plus).setOnClickListener(v -> apply(index, value(index) + 1));
        mSeekBars[index] = seekBar;
        mValues[index] = row.findViewById(R.id.zoom_value);
    }

    @Override
    protected void onStart() {
        super.onStart();
        getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener(v -> {
            mSurfaceController.resetPictureSize();
            refresh();
            if (mOnZoomChanged != null) mOnZoomChanged.run();
        });
        refresh();
        mSeekBars[ROW_ZOOM].requestFocus();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        int row = focusedRow();
        if (row >= 0) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_MINUS:
                case KeyEvent.KEYCODE_NUMPAD_SUBTRACT:
                case KeyEvent.KEYCODE_W:
                case KeyEvent.KEYCODE_ZOOM_OUT:
                    apply(row, value(row) - 1);
                    return true;
                case KeyEvent.KEYCODE_PLUS:
                case KeyEvent.KEYCODE_EQUALS:
                case KeyEvent.KEYCODE_NUMPAD_ADD:
                case KeyEvent.KEYCODE_E:
                case KeyEvent.KEYCODE_ZOOM_IN:
                    apply(row, value(row) + 1);
                    return true;
                case KeyEvent.KEYCODE_DEL:
                    if (event.getRepeatCount() == 0) apply(row, SurfaceController.ZOOM_DEFAULT_PERCENT);
                    return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    private int focusedRow() {
        View focus = getCurrentFocus();
        for (int i = 0; i < mSeekBars.length; i++) if (mSeekBars[i] == focus) return i;
        return -1;
    }

    private int value(int row) {
        switch (row) {
            case ROW_WIDTH: return mSurfaceController.getStretchWidthPercent();
            case ROW_HEIGHT: return mSurfaceController.getStretchHeightPercent();
            default: return mSurfaceController.getZoomPercent();
        }
    }

    private void apply(int row, int percent) {
        switch (row) {
            case ROW_WIDTH:
                mSurfaceController.setStretchPercent(percent, mSurfaceController.getStretchHeightPercent());
                break;
            case ROW_HEIGHT:
                mSurfaceController.setStretchPercent(mSurfaceController.getStretchWidthPercent(), percent);
                break;
            default:
                mSurfaceController.setZoomPercent(percent);
                break;
        }
        refresh();
        if (mOnZoomChanged != null) mOnZoomChanged.run();
    }

    private void refresh() {
        mUpdating = true;
        for (int i = 0; i < mSeekBars.length; i++) {
            int percent = value(i);
            mSeekBars[i].setProgress(percent - SurfaceController.ZOOM_MIN_PERCENT);
            mValues[i].setText(getContext().getString(R.string.zoom_percent, percent));
        }
        mUpdating = false;
    }
}
