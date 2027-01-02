/*
 * Copyright 2026 Courville Software
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.archos.mediacenter.video.utils;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import com.archos.mediacenter.video.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** "Open network stream" dialog, shared by the phone/tablet and TV interfaces. */
public class NetworkStreamDialog extends DialogFragment {

    private static final String TAG = "NetworkStreamDialog";
    private static final String STATE_OPTIONS = "options";

    private final List<NetworkStream> mHistory = new ArrayList<>();
    private ArrayAdapter<NetworkStream> mAdapter;
    private EditText mUrl, mName, mUserAgent, mReferer, mSubtitles;
    private View mOptions, mRecent;

    public static void show(FragmentActivity activity) {
        FragmentManager manager = activity.getSupportFragmentManager();
        if (manager.isStateSaved() || manager.findFragmentByTag(TAG) != null) return;
        new NetworkStreamDialog().show(manager, TAG);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext());
        // inflated with the dialog context so that the views follow the dialog theme
        View view = LayoutInflater.from(builder.getContext())
                .inflate(R.layout.network_stream_dialog, null);
        mUrl = view.findViewById(R.id.network_stream_url);
        mName = view.findViewById(R.id.network_stream_name);
        mUserAgent = view.findViewById(R.id.network_stream_user_agent);
        mReferer = view.findViewById(R.id.network_stream_referer);
        mSubtitles = view.findViewById(R.id.network_stream_subtitles);
        mOptions = view.findViewById(R.id.network_stream_options);
        mRecent = view.findViewById(R.id.network_stream_recent);

        View more = view.findViewById(R.id.network_stream_more);
        more.setOnClickListener(v -> showOptions(mOptions.getVisibility() != View.VISIBLE));
        showOptions(savedInstanceState != null && savedInstanceState.getBoolean(STATE_OPTIONS));

        // on rotation the dialog restores what was typed, the clipboard must not replace it
        if (savedInstanceState == null) {
            NetworkStream copied = streamFromClipboard();
            if (copied != null) {
                mUrl.setText(copied.url);
                // the headers that came after the address belong in their fields, or they are lost
                mUserAgent.setText(copied.userAgent);
                mReferer.setText(copied.referer);
                if (!copied.userAgent.isEmpty() || !copied.referer.isEmpty()) showOptions(true);
            }
            mUrl.selectAll();
        }
        mUrl.setOnEditorActionListener((v, actionId, event) -> {
            boolean enter = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN;
            if (actionId != EditorInfo.IME_ACTION_GO && !enter) return false;
            submit();
            return true;
        });

        setUpHistory(view.findViewById(R.id.network_stream_history));

        return builder
                .setTitle(R.string.open_network_stream_title)
                .setView(view)
                .setPositiveButton(R.string.open_network_stream_play, null)
                .setNegativeButton(R.string.open_network_stream_cancel, null)
                .setNeutralButton(R.string.open_network_stream_clear, null)
                .create();
    }

    @Override
    public void onStart() {
        super.onStart();
        AlertDialog dialog = (AlertDialog) requireDialog();
        // set once shown so that the buttons do not close the dialog by themselves
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> submit());
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> confirmClear());
        refreshHistory();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (mOptions != null) {
            outState.putBoolean(STATE_OPTIONS, mOptions.getVisibility() == View.VISIBLE);
        }
    }

    private void showOptions(boolean show) {
        mOptions.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void submit() {
        String subtitles = mSubtitles.getText().toString().trim();
        if (!subtitles.isEmpty()) {
            subtitles = SubtitleLink.normalize(subtitles);
            if (subtitles == null) {
                showOptions(true);
                mSubtitles.setError(getString(R.string.open_network_stream_invalid_url));
                mSubtitles.requestFocus();
                return;
            }
        }
        NetworkStream stream = NetworkStream.parse(mUrl.getText().toString(),
                mName.getText().toString(), mUserAgent.getText().toString(),
                mReferer.getText().toString(), subtitles);
        if (stream == null) {
            mUrl.setError(getString(R.string.open_network_stream_invalid_url));
            mUrl.requestFocus();
            return;
        }
        // a known URL typed or pasted again keeps its name and options, unless they were shown
        boolean untouched = mOptions.getVisibility() != View.VISIBLE && stream.name.isEmpty()
                && stream.userAgent.isEmpty() && stream.referer.isEmpty()
                && stream.subtitles.isEmpty();
        NetworkStream known = untouched
                ? NetworkStreamHistory.find(requireContext(), stream.url) : null;
        open(known != null ? known : stream);
    }

    private void open(NetworkStream stream) {
        FragmentActivity activity = requireActivity();
        dismiss();
        NetworkStreams.open(activity, stream);
    }

    /** Recent streams: click to play, long click for the other actions. */
    private void setUpHistory(ListView list) {
        mAdapter = new ArrayAdapter<NetworkStream>(list.getContext(),
                android.R.layout.simple_list_item_2, android.R.id.text1, mHistory) {
            @NonNull
            @Override
            public View getView(int position, View convertView, @NonNull ViewGroup parent) {
                View row = super.getView(position, convertView, parent);
                NetworkStream stream = mHistory.get(position);
                TextView title = row.findViewById(android.R.id.text1);
                title.setSingleLine(true);
                title.setText(stream.name.isEmpty() ? stream.url : stream.name);
                TextView detail = row.findViewById(android.R.id.text2);
                detail.setSingleLine(true);
                detail.setText(detail(stream));
                detail.setVisibility(detail.length() == 0 ? View.GONE : View.VISIBLE);
                return row;
            }
        };
        list.setAdapter(mAdapter);
        list.setOnItemClickListener((parent, view, position, id) -> open(mHistory.get(position)));
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            showActions(mHistory.get(position));
            return true;
        });
    }

    private String detail(NetworkStream stream) {
        String url = stream.name.isEmpty() ? "" : stream.url;
        if (stream.position == 0) return url;
        int seconds = stream.position / 1000;
        String time = seconds >= 3600
                ? String.format(Locale.ROOT, "%d:%02d:%02d",
                        seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
        String resume = getString(R.string.open_network_stream_resume, time);
        return url.isEmpty() ? resume : resume + " · " + url;
    }

    private void showActions(NetworkStream stream) {
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add(getString(R.string.open_network_stream_edit));
        actions.add(() -> edit(stream));
        labels.add(getString(R.string.open_network_stream_copy));
        actions.add(() -> copy(stream.url));
        if (stream.position > 0) {
            labels.add(getString(R.string.open_network_stream_from_start));
            actions.add(() -> {
                NetworkStreamHistory.resetPosition(requireContext(), stream.url);
                open(stream.withPosition(0));
            });
        }
        labels.add(getString(R.string.open_network_stream_remove));
        actions.add(() -> {
            NetworkStreamHistory.remove(requireContext(), stream.url);
            refreshHistory();
        });
        new AlertDialog.Builder(requireDialog().getContext())
                .setItems(labels.toArray(new CharSequence[0]),
                        (dialog, which) -> actions.get(which).run())
                .show();
    }

    private void edit(NetworkStream stream) {
        mUrl.setText(stream.url);
        mName.setText(stream.name);
        mUserAgent.setText(stream.userAgent);
        mReferer.setText(stream.referer);
        mSubtitles.setText(stream.subtitles);
        showOptions(true);
        mUrl.setSelection(mUrl.length());
        mUrl.requestFocus();
    }

    private void copy(String url) {
        ClipboardManager clipboard =
                (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("URL", url));
    }

    private void confirmClear() {
        new AlertDialog.Builder(requireDialog().getContext())
                .setMessage(R.string.open_network_stream_clear_confirm)
                .setPositiveButton(R.string.open_network_stream_clear, (dialog, which) -> {
                    NetworkStreamHistory.clear(requireContext());
                    refreshHistory();
                    mUrl.requestFocus();
                })
                .setNegativeButton(R.string.open_network_stream_cancel, null)
                .show();
    }

    private void refreshHistory() {
        mHistory.clear();
        mHistory.addAll(NetworkStreamHistory.get(requireContext()));
        mAdapter.notifyDataSetChanged();
        int visibility = mHistory.isEmpty() ? View.GONE : View.VISIBLE;
        mRecent.setVisibility(visibility);
        ((AlertDialog) requireDialog()).getButton(AlertDialog.BUTTON_NEUTRAL)
                .setVisibility(visibility);
    }

    /** @return the stream in the clipboard, read like a shared text (with its headers), or null */
    private NetworkStream streamFromClipboard() {
        ClipboardManager clipboard =
                (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null || !clipboard.hasPrimaryClip()) return null;
        ClipData clip = clipboard.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return null;
        return NetworkStream.fromSharedText(clip.getItemAt(0).getText());
    }
}
