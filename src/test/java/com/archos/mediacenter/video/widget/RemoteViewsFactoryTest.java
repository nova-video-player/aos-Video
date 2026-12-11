// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlarmManager;
import android.app.Application;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.database.MatrixCursor;

import com.archos.mediacenter.video.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class RemoteViewsFactoryTest {
    @Test
    public void missingRowsReturnTheLoadingViewAndPositionsAreNotStableIds() {
        RemoteViewsFactoryAllVideos factory = new RemoteViewsFactoryAllVideos(
                RuntimeEnvironment.getApplication(), new Intent());
        assertFalse(factory.hasStableIds());
        assertEquals(R.layout.widget_item, factory.getViewAt(0).getLayoutId());

        try (MatrixCursor rows = new MatrixCursor(new String[]{"_id"})) {
            rows.addRow(new Object[]{1L});
            factory.mCursor = rows;
            assertEquals(R.layout.widget_item, factory.getViewAt(1).getLayoutId());
        }
        assertEquals(R.layout.widget_item, factory.getViewAt(0).getLayoutId());
    }

    @Test
    public void simultaneousLibraryChangesKeepOneReloadPerWidget() {
        Context context = RuntimeEnvironment.getApplication();
        RemoteViewsFactoryAllVideos first = new RemoteViewsFactoryAllVideos(context,
                new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 11));
        RemoteViewsFactoryAllVideos second = new RemoteViewsFactoryAllVideos(context,
                new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 22));
        first.onCreate();
        second.onCreate();
        first.onContentChanged();
        second.onContentChanged();
        first.onContentChanged();

        List<Integer> widgetIds = new ArrayList<>();
        ShadowAlarmManager alarms = shadowOf(context.getSystemService(AlarmManager.class));
        for (ShadowAlarmManager.ScheduledAlarm alarm : alarms.getScheduledAlarms()) {
            Intent intent = shadowOf(alarm.operation).getSavedIntent();
            if (WidgetProviderVideo.RELOAD_ACTION.equals(intent.getAction())) {
                widgetIds.add(intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1));
            }
        }
        Collections.sort(widgetIds);
        assertEquals(Arrays.asList(11, 22), widgetIds);
    }

    @Test
    public void eachWidgetKeepsItsOwnTapTemplate() {
        Context context = RuntimeEnvironment.getApplication();
        int[] ids = {11, 22};
        for (int id : ids) {
            WidgetProviderVideo.configure(context, id, WidgetProviderVideo.MODE_ALL_VIDEOS);
        }
        new WidgetProviderVideo().onUpdate(context, mock(AppWidgetManager.class), ids);

        Intent tap = new Intent(context, WidgetProviderVideo.class).setAction(WidgetProviderVideo.TAP_ACTION);
        int flags = PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_MUTABLE;
        PendingIntent first = PendingIntent.getBroadcast(context, ids[0], tap, flags);
        PendingIntent second = PendingIntent.getBroadcast(context, ids[1], tap, flags);
        assertNotNull(first);
        assertNotNull(second);
        assertNotEquals(first, second);
        assertEquals(ids[0], shadowOf(first).getSavedIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1));
        assertEquals(ids[1], shadowOf(second).getSavedIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1));
    }

    @Test
    public void countBeforeFirstLoadIsZeroWithDebugLogging() {
        Logger logger = (Logger) LoggerFactory.getLogger(RemoteViewsFactoryBase.class);
        Level previous = logger.getLevel();
        try {
            logger.setLevel(Level.DEBUG);
            RemoteViewsFactoryAllVideos factory = new RemoteViewsFactoryAllVideos(
                    RuntimeEnvironment.getApplication(), new Intent());
            assertEquals(0, factory.getCount());
        } finally {
            logger.setLevel(previous);
        }
    }

    @Test
    public void nullDataCursorSchedulesRetryAndNextRefreshLoadsRows() {
        ContentResolver resolver = mock(ContentResolver.class);
        Context context = new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override
            public ContentResolver getContentResolver() {
                return resolver;
            }
        };
        String[] columns = {"_id"};
        MatrixCursor rows = new MatrixCursor(columns);
        rows.addRow(new Object[]{1L});
        // Each refresh probes the provider before running the widget query.
        when(resolver.query(eq(RemoteViewsFactoryBase.MEDIA_DB_CONTENT_URI), any(String[].class),
                anyString(), isNull(), anyString())).thenReturn(
                new MatrixCursor(columns), null, new MatrixCursor(columns), rows);

        ShadowAlarmManager alarms = shadowOf(context.getSystemService(AlarmManager.class));
        RemoteViewsFactoryAllVideos factory = new RemoteViewsFactoryAllVideos(context, new Intent());
        factory.onCreate();
        try {
            factory.onDataSetChanged();
            assertEquals(0, factory.getCount());
            assertEquals(WidgetProviderVideo.RELOAD_ACTION,
                    shadowOf(alarms.getNextScheduledAlarm().operation).getSavedIntent().getAction());

            factory.onDataSetChanged();
            assertEquals(1, factory.getCount());
            assertEquals(WidgetProviderVideo.UPDATE_ACTION,
                    shadowOf(alarms.getNextScheduledAlarm().operation).getSavedIntent().getAction());
        } finally {
            factory.onDestroy();
        }
    }
}
