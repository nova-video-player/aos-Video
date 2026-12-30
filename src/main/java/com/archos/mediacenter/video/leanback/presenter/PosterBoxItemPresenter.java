package com.archos.mediacenter.video.leanback.presenter;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.core.content.ContextCompat;
import androidx.leanback.widget.Presenter;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.leanback.adapter.object.Box;
import com.archos.mediacenter.video.utils.ThemeManager;

/** A library shortcut styled exactly like the adjacent poster cards. */
public class PosterBoxItemPresenter extends Presenter {
    @Override
    public ViewHolder onCreateViewHolder(ViewGroup parent) {
        Context context = parent.getContext();
        CustomImageCardview card = new CustomImageCardview(context);
        card.setMainImageDimensions(
                context.getResources().getDimensionPixelSize(R.dimen.poster_width),
                context.getResources().getDimensionPixelSize(R.dimen.poster_height));
        card.getMainImageView().setBackgroundColor(ThemeManager.getInstance(context).getGridItemBackgroundColor());
        card.setInfoAreaBackgroundColor(ThemeManager.getInstance(context).getLeanbackHeaderColor());
        card.setMainImageScaleType(ImageView.ScaleType.CENTER);
        card.setMainImage(ContextCompat.getDrawable(context, R.drawable.ic_all_posters));
        card.setFocusable(true);
        card.setFocusableInTouchMode(true);
        return new ViewHolder(card);
    }

    @Override
    public void onBindViewHolder(ViewHolder holder, Object item) {
        CustomImageCardview card = (CustomImageCardview) holder.view;
        Box box = (Box) item;
        card.setTitleText(box.getName());
        card.setContentText("");
        Bitmap collage = box.getBitmap();
        if (collage != null) {
            card.setMainImageScaleType(ImageView.ScaleType.CENTER_CROP);
            card.setMainImage(new BitmapDrawable(card.getResources(), collage));
        } else {
            card.setMainImageScaleType(ImageView.ScaleType.CENTER);
            card.setMainImage(ContextCompat.getDrawable(card.getContext(), R.drawable.ic_all_posters));
        }
    }

    @Override
    public void onUnbindViewHolder(ViewHolder holder) { }
}
