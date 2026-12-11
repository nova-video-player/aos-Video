// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.leanback.channels;

import android.content.BroadcastReceiver;
import android.content.ContentProviderOperation;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.OperationApplicationException;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.net.Uri;
import android.os.Build;
import android.os.RemoteException;
import android.util.Log;

import androidx.tvprovider.media.tv.TvContractCompat;

import com.archos.environment.ArchosFeatures;

import java.util.ArrayList;
import java.util.List;

/** Repairs artwork links already saved on the TV home screen when NOVA is updated. */
public class TvArtworkUpgradeReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())
                || Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !ArchosFeatures.isAndroidTV(context)) {
            return;
        }
        PendingResult result = goAsync();
        new Thread(() -> {
            try {
                migrate(context, TvContractCompat.PreviewPrograms.CONTENT_URI);
                migrate(context, TvContractCompat.WatchNextPrograms.CONTENT_URI);
            } finally {
                result.finish();
            }
        }, "TV artwork upgrade").start();
    }

    static void migrate(Context context, Uri programs) {
        String posterColumn = TvContract.Programs.COLUMN_POSTER_ART_URI;
        String[] columns = { "_id", TvContractCompat.PreviewPrograms.COLUMN_PACKAGE_NAME, posterColumn };
        ContentResolver resolver = context.getContentResolver();
        try (Cursor cursor = resolver.query(programs, columns, null, null, null)) {
            if (cursor == null) return;
            while (cursor.moveToNext()) {
                if (!context.getPackageName().equals(cursor.getString(1)) || cursor.isNull(2)) continue;
                Uri replacement = replaceLegacyUri(context, Uri.parse(cursor.getString(2)));
                if (replacement != null) {
                    Uri row = ContentUris.withAppendedId(programs, cursor.getLong(0));
                    ArrayList<ContentProviderOperation> operations = new ArrayList<>(2);
                    // A normal refresh may already have published newer artwork for this row.
                    operations.add(ContentProviderOperation.newAssertQuery(row).withExpectedCount(1)
                            .withValue(posterColumn, cursor.getString(2)).build());
                    operations.add(ContentProviderOperation.newUpdate(row)
                            .withValue(posterColumn, replacement.toString()).build());
                    try {
                        resolver.applyBatch(programs.getAuthority(), operations);
                    } catch (OperationApplicationException changed) {
                        Log.d("TvArtworkUpgrade", "Skipped changed program " + row);
                    }
                }
            }
        } catch (RemoteException | RuntimeException e) {
            // Some TVs do not implement both program tables. Regular refresh also repairs existing rows.
            Log.w("TvArtworkUpgrade", "Could not migrate artwork in " + programs, e);
        }
    }

    private static Uri replaceLegacyUri(Context context, Uri uri) {
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme()) || uri.getQuery() != null
                || uri.getFragment() != null) return null;
        List<String> parts = uri.getPathSegments();
        for (TvArtworkProvider.Source source : TvArtworkProvider.Source.values()) {
            List<String> base = source.base.getPathSegments();
            if (!source.base.getAuthority().equals(uri.getAuthority()) || parts.size() <= base.size()
                    || !base.equals(parts.subList(0, base.size()))) continue;
            try {
                // Older channel and Watch Next poster URIs also include the online movie/show ID.
                if (parts.size() == base.size() + 2 && (source == TvArtworkProvider.Source.MOVIE_POSTER
                        || source == TvArtworkProvider.Source.SHOW_POSTER)) {
                    Long.parseLong(parts.get(base.size()));
                } else if (parts.size() != base.size() + 1) {
                    return null;
                }
                long id = ContentUris.parseId(uri);
                if (source == TvArtworkProvider.Source.THUMBNAIL && id == 0) {
                    return TvArtworkProvider.posterUri(context, false, 0);
                }
                return id > 0 ? source.uri(context, id) : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
