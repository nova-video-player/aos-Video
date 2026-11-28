// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.player;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.DialogInterface;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.archos.mediacenter.video.R;

/**
 * Manual proportional zoom, in 1% steps, on top of the selected video format (see
 * SurfaceController.setZoomPercent()). Used by both the phone/tablet overflow menu and the TV
 * Format menu; on TV the seekbar steps by 1% with the D-pad (key repeat when held).
 * The dialog is not dimmed and sits at the top so the picture stays visible while adjusting.
 */
public class ZoomDialog extends AlertDialog {

    private final SurfaceController mSurfaceController;
    private final Runnable mOnZoomChanged; // shows the format/zoom OSD on each change
    private SeekBar mSeekBar;
    private TextView mValue;
    private boolean mUpdating = false;

    public ZoomDialog(Context context, SurfaceController surfaceController, Runnable onZoomChanged) {
        super(context);
        mSurfaceController = surfaceController;
        mOnZoomChanged = onZoomChanged;
        init(context);
    }

    @SuppressLint("InflateParams") // Custom content view for AlertDialog.setView() has no parent container at inflation
    private void init(Context context) {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        getWindow().getAttributes().gravity = Gravity.TOP;

        setTitle(R.string.zoom);
        View view = LayoutInflater.from(context).inflate(R.layout.zoom_dialog, null);
        setView(view);

        mSeekBar = view.findViewById(R.id.zoom_seekbar);
        mValue = view.findViewById(R.id.zoom_value);
        mSeekBar.setMax(SurfaceController.ZOOM_MAX_PERCENT - SurfaceController.ZOOM_MIN_PERCENT);
        mSeekBar.setKeyProgressIncrement(1);
        mSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!mUpdating) apply(progress + SurfaceController.ZOOM_MIN_PERCENT);
            }
            @Override
            public void onStartTrackingTouch(SeekBar bar) {}
            @Override
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        view.findViewById(R.id.zoom_minus).setOnClickListener(v -> apply(mSurfaceController.getZoomPercent() - 1));
        view.findViewById(R.id.zoom_plus).setOnClickListener(v -> apply(mSurfaceController.getZoomPercent() + 1));

        setButton(DialogInterface.BUTTON_POSITIVE, context.getString(android.R.string.ok), (DialogInterface.OnClickListener) null);
        // Listener set in onStart() so Reset does not dismiss the dialog.
        setButton(DialogInterface.BUTTON_NEUTRAL, context.getString(R.string.zoom_reset), (DialogInterface.OnClickListener) null);
        setCancelable(true);
        setCanceledOnTouchOutside(true);
    }

    @Override
    protected void onStart() {
        super.onStart();
        getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener(v -> {
            mSurfaceController.resetZoom();
            refresh();
            if (mOnZoomChanged != null) mOnZoomChanged.run();
        });
        refresh();
    }

    private void apply(int zoom) {
        mSurfaceController.setZoomPercent(zoom);
        refresh();
        if (mOnZoomChanged != null) mOnZoomChanged.run();
    }

    private void refresh() {
        int zoom = mSurfaceController.getZoomPercent();
        mUpdating = true;
        mSeekBar.setProgress(zoom - SurfaceController.ZOOM_MIN_PERCENT);
        mUpdating = false;
        mValue.setText(getContext().getString(R.string.zoom_percent, zoom));
    }
}
