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

package com.archos.mediacenter.video.utils;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.player.PlayerActivity;

import java.util.List;

/** "Open network stream" dialog, shared by the phone/tablet and TV interfaces. */
public final class NetworkStreamDialog {

    private NetworkStreamDialog() {}

    /** Plays a URL already checked by {@link NetworkStreamUrl} in the Nova player. */
    public static void play(Context context, String url) {
        NetworkStreamHistory.add(context, url);
        // explicit intent: an implicit ACTION_VIEW on a web link ends up in the browser
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        intent.setClass(context, PlayerActivity.class);
        context.startActivity(intent);
    }

    public static void show(Context activity) {
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        // views must take their style from the dialog theme, not from the activity one
        final Context context = builder.getContext();
        final int padding = (int) (20 * context.getResources().getDisplayMetrics().density);

        final EditText input = new EditText(context);
        input.setHint(R.string.open_network_stream_hint);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setText(urlFromClipboard(activity));
        input.selectAll();

        final LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(padding, padding / 2, padding, 0);
        layout.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final List<String> history = NetworkStreamHistory.get(activity);
        if (!history.isEmpty()) builder.setNeutralButton(R.string.open_network_stream_clear, null);

        final AlertDialog dialog = builder
                .setTitle(R.string.open_network_stream_title)
                .setView(layout)
                .setPositiveButton(R.string.open_network_stream_play, null)
                .setNegativeButton(R.string.open_network_stream_cancel, null)
                .create();

        final Runnable submit = () -> {
            String url = NetworkStreamUrl.normalize(input.getText().toString());
            if (url == null) {
                input.setError(activity.getString(R.string.open_network_stream_invalid_url));
                input.requestFocus();
            } else {
                dialog.dismiss();
                play(activity, url);
            }
        };
        input.setOnEditorActionListener((view, actionId, event) -> {
            boolean enter = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN;
            if (actionId != EditorInfo.IME_ACTION_GO && !enter) return false;
            submit.run();
            return true;
        });

        if (!history.isEmpty()) addHistory(activity, dialog, layout, input, history);

        dialog.show();
        // set after show() so that an invalid URL does not close the dialog
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> submit.run());
        if (!history.isEmpty()) {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                NetworkStreamHistory.clear(activity);
                history.clear();
                for (int i = layout.getChildCount() - 1; i > 0; i--) layout.removeViewAt(i);
                v.setVisibility(View.GONE);
                input.requestFocus();
            });
        }
    }

    /** Recent streams: click to play, long click to edit or remove. */
    private static void addHistory(Context activity, AlertDialog dialog, LinearLayout layout,
                                   EditText input, List<String> history) {
        final Context context = layout.getContext();

        TextView header = new TextView(context);
        header.setText(R.string.open_network_stream_recent);
        header.setPadding(0, layout.getPaddingTop(), 0, 0);
        layout.addView(header);

        final ArrayAdapter<String> adapter = new ArrayAdapter<String>(context,
                android.R.layout.simple_list_item_1, history) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView view = (TextView) super.getView(position, convertView, parent);
                view.setSingleLine(true);
                view.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                return view;
            }
        };
        ListView list = new ListView(context);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            dialog.dismiss();
            play(activity, history.get(position));
        });
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            final String url = history.get(position);
            CharSequence[] actions = {
                    context.getString(R.string.open_network_stream_edit),
                    context.getString(R.string.open_network_stream_remove)
            };
            new AlertDialog.Builder(dialog.getContext())
                    .setItems(actions, (menu, which) -> {
                        if (which == 0) {
                            input.setText(url);
                            input.setSelection(input.length());
                            input.requestFocus();
                        } else {
                            NetworkStreamHistory.remove(context, url);
                            history.remove(url);
                            adapter.notifyDataSetChanged();
                        }
                    })
                    .show();
            return true;
        });
        // the weight lets the list shrink and scroll when the screen is too small for it
        layout.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    }

    /** @return the clipboard content if it is a stream URL, or an empty string */
    private static String urlFromClipboard(Context context) {
        ClipboardManager clipboard =
                (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null || !clipboard.hasPrimaryClip()) return "";
        ClipData clip = clipboard.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return "";
        String url = NetworkStreamUrl.extractFromText(clip.getItemAt(0).getText());
        return url != null ? url : "";
    }
}
