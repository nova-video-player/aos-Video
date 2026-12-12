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

MPEG-DASH (`.mpd`) is not supported yet: the bundled FFmpeg is built without its DASH demuxer.
