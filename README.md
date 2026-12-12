### Video

This git repo is part of NOVA opeN sOurce Video plAyer, a video player software for Android.
Please see the entry point repo: https://github.com/nova-video-player/aos-AVP

This repo contains the player front-end and the main UI.

NOVA is a fork of the open source project Archos Video Player Community Edition available here https://github.com/archos-sa/aos-AVP

### Network streams

Open a stream URL (MP4 and other files, HLS `.m3u8`, RTSP, RTMP, UDP/RTP...) in any of these ways:

- "Open Network Stream" in the phone menu or in the TV "Network & Files" row. The last 20 URLs are kept (long press to edit or remove one). Nothing is saved in private mode, and URLs holding a password are never saved.
- "Share" a link from another app to Nova.
- Open a link ending in `.m3u8`, or any link an app sends with a video mimeType.

MPEG-DASH (`.mpd`) is not supported yet: the bundled FFmpeg is built without its DASH demuxer.
