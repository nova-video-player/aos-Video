// Copyright 2026 Courville Software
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

package com.archos.mediacenter.video.leanback;

import android.content.Context;
import android.content.DialogInterface;
import android.database.Cursor;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.leanback.widget.Row;
import androidx.leanback.widget.SearchOrbView;
import androidx.loader.content.Loader;

import com.archos.environment.ArchosUtils;
import com.archos.mediacenter.utils.trakt.TraktService;
import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.browser.loader.VideoLoader;
import com.archos.mediacenter.video.browser.loader.VideosByListLoader;
import com.archos.mediacenter.video.browser.loader.VideosSelectionLoader;
import com.archos.mediaprovider.video.VideoStore;

import java.util.ArrayList;

public class VideosByListFragment extends VideosByFragment {

    private static final String SORT_PARAM_KEY = VideosByListFragment.class.getName() + "_SORT";

    @Override
    protected Loader<Cursor> getSubsetLoader(Context context) {
        return new VideosByListLoader(context);
    }

    @Override
    protected boolean canKeepRows(Cursor oldCategories, Cursor newCategories) {
        // A video removed from a list stays in the library, so its row must be reloaded
        return CategoryRowsDiff.canKeepRowsWithSameMembers(oldCategories, newCategories,
                VideosByListLoader.COLUMN_SUBSET_ID, VideosByListLoader.COLUMN_SUBSET_NAME,
                VideosByListLoader.COLUMN_LIST_OF_VIDEO_IDS);
    }

    @Override
    protected int getEmptyMessage() {
        return R.string.no_list_detected;
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        setTitle(getString(R.string.video_lists));
        SearchOrbView searchOrbView = (SearchOrbView) view.findViewById(R.id.title_orb);
        searchOrbView.setOrbIcon(ContextCompat.getDrawable(getActivity(), R.drawable.orb_minus));
        setOnSearchClickedListener(new View.OnClickListener() {
            public void onClick(View view) {
                showDeleteDialog();
            }
        });
    }

    void showDeleteDialog() {
        ArrayList<String> names = new ArrayList<String>();
        // the rows may be reloaded while the dialog is open
        ArrayList<Long> ids = new ArrayList<Long>();

        for (int i = 0; i < getRowsAdapter().size(); i++) {
            Row row = (Row)getRowsAdapter().get(i);

            names.add(row.getHeaderItem().getName());
            ids.add(row.getId());
        }
        if (names.size() > 0) {
            new AlertDialog.Builder(getActivity())
                    .setItems(names.toArray(new String[names.size()]), new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface dialog, int which) {
                            VideoStore.List.delete(getActivity().getContentResolver(), ids.get(which));
                            TraktService.sync(ArchosUtils.getGlobalContext(), TraktService.FLAG_SYNC_AUTO);
                            dialog.dismiss();
                        }
                    })
                    .create().show();
        }
    }

    @Override
    protected CharSequence[] getSortOrderEntries() {
        return null;
    }

    @Override
    protected String item2SortOrder(int item) {
        return "";
    }

    @Override
    protected int sortOrder2Item(String sortOrder) {
        return 0;
    }

    @Override
    protected String getSortOrderParamKey() {
        return SORT_PARAM_KEY;
    }

    @Override
    public Loader<Cursor> onCreateLoader(int id, Bundle args) {
        if (id == -1) {
            // List of categories
            return getSubsetLoader(getActivity());
        } else {
            // One of the row
            return new VideosSelectionLoader(getActivity(), args.getString("ids"), VideoLoader.DEFAULT_SORT);
        }
    }

}
