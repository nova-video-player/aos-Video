// Copyright 2017 Archos SA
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

package com.archos.mediacenter.video.leanback.presenter;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;

import androidx.core.content.ContextCompat;
import androidx.leanback.widget.BaseCardView;
import androidx.leanback.widget.Presenter;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.leanback.adapter.object.Icon;

/**
 * Created by vapillon on 10/04/15.
 */
public class IconItemPresenter extends Presenter {

    public interface SettingsTouchListener {
        boolean onSettingsTouch(View view, MotionEvent event);
    }

    ColorFilter mDimColorFilter = new PorterDuffColorFilter(0x90000000, PorterDuff.Mode.SRC_ATOP);
    private final SettingsTouchListener mSettingsTouchListener;

    public IconItemPresenter() {
        this(null);
    }

    public IconItemPresenter(SettingsTouchListener settingsTouchListener) {
        mSettingsTouchListener = settingsTouchListener;
    }


    public class ViewHolder extends Presenter.ViewHolder {

        final public BaseCardView mBaseCard;
        final public ImageView mImageView;
        final public View mSelectionView;
        final public TextView mTitleView;
        final int mTextColorRegular;
        final int mTextColorDimmed;
        boolean mIsFocused = false;

        public ViewHolder(ViewGroup parent) {
            super(new BaseCardView(parent.getContext()));
            final Context c = parent.getContext();

            mTextColorRegular = ContextCompat.getColor(c, R.color.lb_basic_card_title_text_color);
            mTextColorDimmed = 0xFF707070; // MAGICAL

            mBaseCard = (BaseCardView)view;
            mBaseCard.setFocusable(true);
            mBaseCard.setFocusableInTouchMode(true);
            mBaseCard.setBackgroundColor(Color.TRANSPARENT);

            LayoutInflater.from(c).inflate(R.layout.leanback_icon_item, mBaseCard);

            View shell = mBaseCard.findViewById(R.id.icon_item_shell);
            mImageView = (ImageView)shell.findViewById(R.id.image);
            mSelectionView = shell.findViewById(R.id.selection);
            mTitleView = (TextView)shell.findViewById(R.id.title);

            // HACK: Allow us to get this ViewHolder while in IconItemRowPresenter, in order to apply dim effect with setDimmed
            shell.setTag(ViewHolder.this);

            // hide selection circle
            mSelectionView.setVisibility(View.GONE);
            // track focus state and update styling accordingly
            view.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View view, boolean focus) {
                    mIsFocused = focus;
                    // Update both image and text based on focus
                    if (focus) {
                        mImageView.clearColorFilter();
                        mTitleView.setTextColor(mTextColorRegular);
                    } else {
                        mImageView.setColorFilter(mDimColorFilter);
                        mTitleView.setTextColor(mTextColorDimmed);
                    }
                }
            });

            // init in dimmed state
            setDimmed(true);
        }

        /**
         * HACK: Did not manage to handle dimming with regular use of the ListRowPresenter, hence an ugly hack
         * to get this ViewHolder in the presenter to call this method
         * @param dimmed
         */
        public void setDimmed(boolean dimmed) {
            // Keep selection view hidden
            mSelectionView.setVisibility(View.GONE);

            if (dimmed) {
                mImageView.setColorFilter(mDimColorFilter);
                mTitleView.setTextColor(mTextColorDimmed);
            } else {
                // Row is focused, but keep dimming except for focused item
                if (mIsFocused) {
                    mImageView.clearColorFilter();
                    mTitleView.setTextColor(mTextColorRegular);
                } else {
                    mImageView.setColorFilter(mDimColorFilter);
                    mTitleView.setTextColor(mTextColorDimmed);
                }
            }
        }
    }

    @Override
    public Presenter.ViewHolder onCreateViewHolder(ViewGroup parent) {
        return new ViewHolder(parent);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public void onBindViewHolder(Presenter.ViewHolder viewHolder, Object item) {
        ViewHolder vh = (ViewHolder)viewHolder;
        Icon icon = (Icon)item;
        vh.mImageView.setImageResource(icon.getIconResId());
        vh.mTitleView.setText(icon.getName());
        if (mSettingsTouchListener != null && icon.getId() == Icon.ID.PREFERENCES) {
            vh.mBaseCard.setOnTouchListener((v, event) -> mSettingsTouchListener.onSettingsTouch(v, event));
        } else {
            vh.mBaseCard.setOnTouchListener(null);
        }
    }

    @Override
    public void onUnbindViewHolder(Presenter.ViewHolder viewHolder) {
        ViewHolder vh = (ViewHolder)viewHolder;
        vh.mBaseCard.setOnTouchListener(null);
    }
}
