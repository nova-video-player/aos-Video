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

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Channels of an M3U playlist. It stays open behind the player to switch channels. */
public class NetworkPlaylistDialog extends DialogFragment {

    private static final Logger log = LoggerFactory.getLogger(NetworkPlaylistDialog.class);

    private static final String TAG = "NetworkPlaylistDialog";
    private static final String ARG_URL = "url";
    private static final String ARG_NAME = "name";
    private static final String ARG_USER_AGENT = "user_agent";
    private static final String ARG_REFERER = "referer";

    private static final int TIMEOUT_MS = 15000;
    private static final int MAX_REDIRECTS = 5;
    private static final int MAX_BYTES = 16 * 1024 * 1024;

    /** Implemented by an activity which only exists to show this dialog. */
    public interface Host {
        void onPlaylistClosed();
    }

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final List<M3uPlaylist.Channel> mChannels = new ArrayList<>();
    private final List<M3uPlaylist.Channel> mShown = new ArrayList<>();
    private NetworkStream mPlaylist;
    private ArrayAdapter<M3uPlaylist.Channel> mAdapter;
    private EditText mSearch;
    private TextView mStatus;

    static void show(FragmentActivity activity, NetworkStream playlist) {
        FragmentManager manager = activity.getSupportFragmentManager();
        if (manager.isStateSaved() || manager.findFragmentByTag(TAG) != null) return;
        Bundle args = new Bundle();
        args.putString(ARG_URL, playlist.url);
        args.putString(ARG_NAME, playlist.name);
        args.putString(ARG_USER_AGENT, playlist.userAgent);
        args.putString(ARG_REFERER, playlist.referer);
        NetworkPlaylistDialog dialog = new NetworkPlaylistDialog();
        dialog.setArguments(args);
        dialog.show(manager, TAG);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        Bundle args = requireArguments();
        mPlaylist = new NetworkStream(args.getString(ARG_URL), args.getString(ARG_NAME),
                args.getString(ARG_USER_AGENT), args.getString(ARG_REFERER), 0);

        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext());
        View view = LayoutInflater.from(builder.getContext())
                .inflate(R.layout.network_playlist_dialog, null);
        mSearch = view.findViewById(R.id.network_playlist_search);
        mStatus = view.findViewById(R.id.network_playlist_status);
        setUpList(view.findViewById(R.id.network_playlist_channels));
        mSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                filter();
            }
        });

        // after a rotation the list is downloaded again
        mChannels.clear();
        load();

        return builder
                .setTitle(mPlaylist.name.isEmpty()
                        ? getString(R.string.open_network_stream_channels) : mPlaylist.name)
                .setView(view)
                .setNegativeButton(R.string.open_network_stream_cancel, null)
                .create();
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        super.onDismiss(dialog);
        Activity activity = getActivity();
        if (activity instanceof Host && !activity.isChangingConfigurations()) {
            ((Host) activity).onPlaylistClosed();
        }
    }

    private void setUpList(ListView list) {
        mAdapter = new ArrayAdapter<M3uPlaylist.Channel>(list.getContext(),
                android.R.layout.simple_list_item_2, android.R.id.text1, mShown) {
            @NonNull
            @Override
            public View getView(int position, View convertView, @NonNull ViewGroup parent) {
                View row = super.getView(position, convertView, parent);
                M3uPlaylist.Channel channel = mShown.get(position);
                TextView title = row.findViewById(android.R.id.text1);
                title.setSingleLine(true);
                title.setText(channel.stream.name.isEmpty()
                        ? channel.stream.url : channel.stream.name);
                TextView group = row.findViewById(android.R.id.text2);
                group.setSingleLine(true);
                group.setText(channel.group);
                group.setVisibility(channel.group.isEmpty() ? View.GONE : View.VISIBLE);
                return row;
            }
        };
        list.setAdapter(mAdapter);
        list.setOnItemClickListener((parent, view, position, id) ->
                NetworkStreams.play(requireContext(), withPlaylistHeaders(mShown.get(position))));
    }

    /** Headers given for the playlist apply to the channels which do not set their own. */
    private NetworkStream withPlaylistHeaders(M3uPlaylist.Channel channel) {
        NetworkStream stream = channel.stream;
        return new NetworkStream(stream.url, stream.name,
                stream.userAgent.isEmpty() ? mPlaylist.userAgent : stream.userAgent,
                stream.referer.isEmpty() ? mPlaylist.referer : stream.referer, 0);
    }

    private void filter() {
        String query = mSearch.getText().toString().trim().toLowerCase(Locale.getDefault());
        mShown.clear();
        for (M3uPlaylist.Channel channel : mChannels) {
            if (query.isEmpty()
                    || channel.stream.name.toLowerCase(Locale.getDefault()).contains(query)
                    || channel.group.toLowerCase(Locale.getDefault()).contains(query)) {
                mShown.add(channel);
            }
        }
        mAdapter.notifyDataSetChanged();
    }

    private void load() {
        mStatus.setText(R.string.open_network_stream_loading);
        mStatus.setVisibility(View.VISIBLE);
        final NetworkStream playlist = mPlaylist;
        final TextView status = mStatus;
        new Thread(() -> {
            List<M3uPlaylist.Channel> channels = null;
            boolean failed = false;
            try {
                channels = M3uPlaylist.parse(download(playlist), playlist.url);
            } catch (IOException | RuntimeException e) {
                // the URL may hold credentials: log only the kind of failure
                log.warn("could not load playlist: {}", e.getClass().getSimpleName());
                failed = true;
            }
            final List<M3uPlaylist.Channel> result = channels;
            final boolean error = failed;
            // ignore the result if the dialog was closed or recreated meanwhile
            mHandler.post(() -> {
                if (status == mStatus && getDialog() != null && isAdded()) onLoaded(result, error);
            });
        }, TAG).start();
    }

    private void onLoaded(List<M3uPlaylist.Channel> channels, boolean failed) {
        if (failed) {
            mStatus.setText(R.string.open_network_stream_load_failed);
        } else if (channels == null || channels.isEmpty()) {
            // an HLS stream, or something which is not a playlist: the player will tell
            NetworkStreams.play(requireContext(), mPlaylist);
            dismissAllowingStateLoss();
        } else {
            mStatus.setVisibility(View.GONE);
            mSearch.setVisibility(View.VISIBLE);
            mChannels.addAll(channels);
            filter();
        }
    }

    private static String download(NetworkStream playlist) throws IOException {
        URL url = new URL(playlist.url);
        for (int redirect = 0; redirect <= MAX_REDIRECTS; redirect++) {
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            try {
                connection.setConnectTimeout(TIMEOUT_MS);
                connection.setReadTimeout(TIMEOUT_MS);
                // followed by hand: HttpURLConnection stops at http to https redirections
                connection.setInstanceFollowRedirects(false);
                for (Map.Entry<String, String> header : playlist.headers().entrySet()) {
                    connection.setRequestProperty(header.getKey(), header.getValue());
                }
                if (url.getUserInfo() != null) {
                    connection.setRequestProperty("Authorization", "Basic " + Base64.encodeToString(
                            Uri.decode(url.getUserInfo()).getBytes(StandardCharsets.UTF_8),
                            Base64.NO_WRAP));
                }
                int code = connection.getResponseCode();
                String location = connection.getHeaderField("Location");
                if (code >= 300 && code < 400 && location != null) {
                    url = new URL(url, location);
                    if (!url.getProtocol().startsWith("http")) throw new IOException("redirect");
                    continue;
                }
                if (code != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + code);
                try (InputStream input = connection.getInputStream()) {
                    return read(input);
                }
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("too many redirects");
    }

    private static String read(InputStream input) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (bytes.size() + count > MAX_BYTES) throw new IOException("playlist too large");
            bytes.write(buffer, 0, count);
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }
}
