package com.archos.mediacenter.video.leanback;

import android.graphics.Rect;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

import androidx.leanback.widget.BaseCardView;
import androidx.leanback.widget.FocusHighlight;
import androidx.leanback.widget.FocusHighlightHelper;
import androidx.leanback.widget.HeaderItem;
import androidx.leanback.widget.HorizontalGridView;
import androidx.leanback.widget.ItemBridgeAdapter;
import androidx.leanback.widget.ListRow;
import androidx.leanback.widget.ListRowPresenter;
import androidx.leanback.widget.ObjectAdapter;
import androidx.leanback.widget.RowPresenter;
import androidx.leanback.widget.VerticalGridView;
import androidx.recyclerview.widget.RecyclerView;

import com.archos.mediacenter.video.R;

final class PosterListRow extends ListRow {
    final int count;

    PosterListRow(int id, HeaderItem header, ObjectAdapter adapter, String mode) {
        super(id, header, adapter);
        int requested;
        try {
            requested = Integer.parseInt(mode);
        } catch (NumberFormatException ignored) {
            requested = 1;
        }
        count = Math.max(1, Math.min(5, requested));
    }
}

final class PosterRowsPresenter extends ListRowPresenter {
    @Override
    protected void onBindRowViewHolder(RowPresenter.ViewHolder holder, Object item) {
        HorizontalGridView grid = ((ListRowPresenter.ViewHolder) holder).getGridView();
        int count = ((PosterListRow) item).count;
        grid.setNumRows(count);
        grid.setOnKeyInterceptListener(event -> {
            int key = event.getKeyCode();
            if (event.getAction() != KeyEvent.ACTION_DOWN ||
                    (key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT)) return false;
            View focused = grid.getFocusedChild();
            if (focused == null) return false;
            int position = grid.getChildAdapterPosition(focused);
            if (position == RecyclerView.NO_POSITION) return true;
            boolean forward = (key == KeyEvent.KEYCODE_DPAD_RIGHT)
                    != (grid.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL);
            int next = position + (forward ? count : -count);
            if (next < 0) return false; // Allow navigation to the headers.
            if (next >= grid.getAdapter().getItemCount()) return true;
            RecyclerView.ViewHolder target = grid.findViewHolderForAdapterPosition(next);
            if (target == null || !target.itemView.requestFocus()) grid.setSelectedPositionSmooth(next);
            return true;
        });
        super.onBindRowViewHolder(holder, item);
    }

    @Override
    protected void initializeRowViewHolder(RowPresenter.ViewHolder holder) {
        super.initializeRowViewHolder(holder);
        HorizontalGridView grid = ((ListRowPresenter.ViewHolder) holder).getGridView();
        grid.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            final Rect bounds = new Rect();
            VerticalGridView rows;
            int lastLaneTop = Integer.MIN_VALUE;
            int lastScreenTop;
            final ViewTreeObserver.OnPreDrawListener reveal = () -> {
                View child = grid.getFocusedChild();
                if (child == null || rows == null) {
                    lastLaneTop = Integer.MIN_VALUE;
                    return true;
                }
                // Leanback aligns the whole ListRow at its header during layout. Correct
                // the viewport before drawing, using the actual focused view each time.
                bounds.set(0, 0, child.getWidth(), child.getHeight());
                rows.offsetDescendantRectToMyCoords(child, bounds);
                int margin = Math.round(48 * grid.getResources().getDisplayMetrics().density);
                // A horizontal move changes the column, but keeps the child top
                // within the grid. Preserve its screen position through relayouts.
                int desired = child.getTop() == lastLaneTop ? lastScreenTop : bounds.top;
                int bottomLimit = rows.getHeight() - margin - bounds.height();
                lastLaneTop = child.getTop();
                lastScreenTop = Math.max(margin, Math.min(desired, bottomLimit));
                int delta = bounds.top - lastScreenTop;
                if (delta != 0) {
                    rows.stopScroll();
                    rows.scrollBy(0, delta);
                }
                return true;
            };

            @Override public void onViewAttachedToWindow(View view) {
                ViewParent parent = grid.getParent();
                while (parent != null && !(parent instanceof VerticalGridView)) parent = parent.getParent();
                rows = (VerticalGridView) parent;
                grid.getViewTreeObserver().addOnPreDrawListener(reveal);
            }

            @Override public void onViewDetachedFromWindow(View view) {
                grid.getViewTreeObserver().removeOnPreDrawListener(reveal);
                lastLaneTop = Integer.MIN_VALUE;
                rows = null;
            }
        });
    }
}

final class AllPostersRow extends ListRow {
    AllPostersRow(int id, HeaderItem header, ObjectAdapter adapter) {
        super(id, header, adapter);
    }
}

/** A bounded viewport keeps even a large library recyclable in both directions. */
final class AllPostersPresenter extends RowPresenter {
    @Override
    protected ViewHolder createRowViewHolder(ViewGroup parent) {
        float density = parent.getResources().getDisplayMetrics().density;
        VerticalGridView grid = (VerticalGridView) LayoutInflater.from(parent.getContext())
                .inflate(R.layout.home_all_posters, parent, false);
        ViewHolder holder = new ViewHolder(grid);
        ItemBridgeAdapter bridge = new ItemBridgeAdapter() {
            @Override protected void onCreate(ItemBridgeAdapter.ViewHolder card) {
                ((BaseCardView) card.itemView).setInfoVisibility(BaseCardView.CARD_REGION_VISIBLE_ALWAYS);
                // Keep column baselines aligned even for titles with missing artwork.
                card.itemView.setLayoutParams(new RecyclerView.LayoutParams(
                        grid.getResources().getDimensionPixelSize(R.dimen.poster_width), Math.round(248 * density)));
                card.itemView.setOnClickListener(v -> {
                    if (holder.getOnItemViewClickedListener() != null)
                        holder.getOnItemViewClickedListener().onItemClicked(card.getViewHolder(),
                                card.getItem(), holder, holder.getRow());
                });
            }
        };
        FocusHighlightHelper.setupBrowseItemFocusHighlight(bridge, FocusHighlight.ZOOM_FACTOR_MEDIUM, true);
        grid.setAdapter(bridge);
        return holder;
    }

    @Override protected void onBindRowViewHolder(ViewHolder holder, Object item) {
        super.onBindRowViewHolder(holder, item);
        VerticalGridView grid = (VerticalGridView) holder.view;
        ((ItemBridgeAdapter) grid.getAdapter()).setAdapter(((ListRow) item).getAdapter());
    }

    @Override protected void onUnbindRowViewHolder(ViewHolder holder) {
        VerticalGridView grid = (VerticalGridView) holder.view;
        ((ItemBridgeAdapter) grid.getAdapter()).setAdapter(null);
        super.onUnbindRowViewHolder(holder);
    }
}
