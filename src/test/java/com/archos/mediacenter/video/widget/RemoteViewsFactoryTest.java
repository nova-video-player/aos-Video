// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.widget;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlarmManager;
import android.app.Application;
import android.content.ContentResolver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.database.MatrixCursor;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class RemoteViewsFactoryTest {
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
