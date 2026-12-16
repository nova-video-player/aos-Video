### Video

This git repo is part of NOVA opeN sOurce Video plAyer, a video player software for Android.
Please see the entry point repo: https://github.com/nova-video-player/aos-AVP

This repo contains the player front-end and the main UI.

NOVA is a fork of the open source project Archos Video Player Community Edition available here https://github.com/archos-sa/aos-AVP

### Network streams

Open a stream URL (MP4 and other files, HLS `.m3u8`, RTSP, RTMP, UDP/RTP...) in any of these ways:

- "Open Network Stream" in the phone menu or in the TV "Network & Files" row.
- "Share" a link from another app to Nova.
- Open a link ending in `.m3u8`, or any link an app sends with a video mimeType.

The dialog keeps the last 20 streams and resumes where they were left. Long press one to edit (and name) it, copy its URL or remove it. Nothing is saved in private mode, and URLs of the form `user:password@host` are never saved (a password passed as a query parameter is saved with the URL).

A User-Agent and a Referer can be set under "More options", or appended to the URL as `url|User-Agent=...&Referer=...`. Apps starting the player may pass a `headers` extra, as a Bundle or as in the MX Player API.

`.m3u` IPTV playlists (and URLs with `type=m3u`) show a searchable channel list.

Subtitles listed inside an HLS playlist (WebVTT) appear in the subtitle menu. A separate subtitle file (SRT, VTT, ASS/SSA, SAMI...) can be given by its URL under "More options". Apps starting the player may pass `subs`, `subs.name` and `subs.enable` as in the MX Player API, or `subtitles_location` as in the VLC one. These are shown for web and streaming videos, not for local files or network shares.

When an HLS stream offers several qualities, one is played: by default the best up to 1080p (change it under "Preferred streaming quality" in the settings). "Quality" in the player menu picks another one and reopens the stream at the same position. The menu entry is offered for addresses containing `.m3u` or given with an HLS mimeType. In "Auto" the quality follows the connection, for on-demand and live streams: it drops when playback would run out and rises again when the connection allows, without reopening the stream (hardware decoding only, and only between qualities the decoder can play as opened; playlists with encryption or separate audio or subtitle playlists keep their opening quality). Choosing a quality fixes it. This needs the matching change in the native engine (aos-avos).

MPEG-DASH (`.mpd`) is not supported yet: the bundled FFmpeg is built without its DASH demuxer.
