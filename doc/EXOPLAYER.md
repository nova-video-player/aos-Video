# ExoPlayer (Media3) audio/video backend

An experimental alternative to avos for decoding and rendering **audio and video**. It is off by
default; enable it in Settings > Video > *Playback engine*. Subtitles are **not** handled by this
backend (see below).

This replaces the abandoned `v7_exoplayer` branch (ExoPlayer 2, last touched 2021), which had
drifted too far from master to rebase. It is a fresh implementation on the current `IMediaPlayer`
seam.

## Design

```
Player.openVideo()
  -> PlayerBackendFactory.createPlayer()        player/exo/PlayerBackendFactory.java
       pref "player_backend" == "exoplayer" ?   (default "avos")
         yes -> ExoMediaPlayer                  player/exo/ExoMediaPlayer.java
         no  -> MediaFactory.createPlayer()     unchanged: avos, or Android MediaPlayer via dec_choice
```

* `ExoMediaPlayer implements IMediaPlayer` (from MediaLib), so `Player` needs no per-backend logic.
  MediaLib is untouched.
* Same precedent as `AndroidMediaPlayer`: an A/V-only backend that advertises 0 subtitle tracks and
  reuses `SmbProxy` (loopback HTTP) for smb/ftp/sftp/webdav/content sources.
* `ExoMetadata` presents the Media3 tracks with the avos metadata keys, so `VideoMetadata`, the
  audio track menu and the info screen work unchanged.
* Failures are mapped onto the avos `MEDIA_ERROR_VE_*` codes so the existing error dialogs apply.
* If the ExoPlayer backend cannot be constructed, the factory logs and falls back to avos.

### Things that differ from avos

* **Threading.** ExoPlayer is single-thread. `Player` calls `setDataSource` from a worker; the
  backend only records state there and marshals every ExoPlayer call to the main thread. Getters
  read ExoPlayer directly on the main thread and a cache elsewhere.
* **Surface ownership.** avos and `android.media.MediaPlayer` take the native window inside
  `setSurface()`, so `Player` releases its `Surface` right after. ExoPlayer configures MediaCodec
  later, so `ExoMediaPlayer` owns the surface and `Player` skips its `release()`
  (`PlayerBackendFactory.ownsSurface`).
* **Start position** (`setStartTime`) becomes the initial position of the media source, so resume
  needs no seek after prepare.
* **`getType()`** returns `TYPE_AVOS`: `IMediaPlayer` only knows avos and android, and
  `TYPE_ANDROID` makes the UI restart playback to change audio track and hides the stream info.
  A `TYPE_EXO` in MediaLib would be cleaner.
* **Frame rate switching** is disabled in Media3 (`VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF`); Nova's
  own refresh-rate matching stays in charge.

### Not supported (no-ops, logged where useful)

A/V delay, audio filters / night mode, gapless next-track, relative-position updates, file
descriptor sources, and any codec the device's MediaCodec lacks (no bundled FFmpeg/libdav1d
extension; `EXTENSION_RENDERER_MODE_OFF`). Audio passthrough settings of avos do not apply.

## Subtitles: one route, avos

Subtitles are rendered by the avos engine (`SUB_ENGINE`: libass for ASS/SSA, the GFX path for
PGS/VobSub/DVB, custom fonts, style overrides, 3D duplication) and nowhere else. Media3's own
subtitle stack cannot replace it: its ASS support is a limited parser rather than libass, there is
no sign of per-style or embedded font support, and VobSub is not among its parsers. In this first
step Media3's text and image tracks are disabled and the metadata reports `NB_SUBTITLE_TRACK = 0`,
so **no subtitle is shown while ExoPlayer plays**. The sections below are the plan to fix that
without a second subtitle implementation.

### How the engine is wired today (aos-avos, read from source)

* `SUB_ENGINE` (`Include/sub_engine.h`) is decoupled and process-global: `open_track`, `feed(pts_ms,
  duration_ms)`, `feed_bitmap`, `flush`, generation-token variants (`feed_gen`/`flush_gen`) and a
  clock callback registered with `sub_engine_start()`. `SubtitleEngine.java` owns it.
* The engine clock is `engine_clock_cb` (`Source/avos_mp_video.c`): it reads `s->video_time` or
  `s->audio_time` of the avos `STREAM`, minus the subtitle offset.
* `_get_next_int_sub()` (`Source/stream_subtitle.c`) turns demuxed packets into engine input in
  three cases that do not need the demuxer:
  1. raw text (ASS/SSA/SRT...): packet straight into `sub_engine_feed`, codec private data given
     once to `sub_engine_open_track`;
  2. ffmpeg-decoded text (mov_text, WebVTT): `codec_ffsub` decode, then text to the engine;
  3. bitmap (PGS, VobSub, DVB): `codec_ffsub` decode to BGRA, then `feed_bitmap`.
* `codec_ffsub.c` touches the `STREAM` in only a few places (video size, VobSub aspect).
* There is no subtitle-only `STREAM` mode. The parser does have a precedent for restricted modes:
  the thumbnail path sets `AVDISCARD_ALL` on streams it does not want.
* External subtitle discovery and loading (`stream_sub_ext.c`) is owned by the `STREAM`; the text
  parsers themselves (`sub_format_srt.c`, `sub_format_ssa.c`) are not.

### Three levels at which ExoPlayer could hand subtitles to avos

| Level | avos receives | Verdict |
|---|---|---|
| Whole file (sidecar `STREAM`) | the container | works, but a second demux and a second read of the source |
| **Demuxed packets (recommended)** | raw cue bytes, timestamps, codec-private header | same code path as today, nothing is re-parsed |
| Media3-decoded `Cue` objects | Media3's parsed cues | lossy: ASS is flattened before libass sees it, VobSub is not parsed, and PGS would bypass avos's own GFX layout and recovery logic |

### Recommended: packet pass-through (ExoPlayer demuxes and keeps the clock, avos decodes and renders)

aos-avos:
* Extract the three cases of `_get_next_int_sub()` into a `STREAM`-free feeder that takes (format,
  codec private data, packet, pts, duration, video size/aspect). `STREAM` calls the same feeder, so
  avos playback is unchanged; the host tests in `test/integration/subtitles` should guard this.
* External clock: a lock-free anchor (position, monotonic time, speed, playing) written by the
  ExoPlayer playback thread and extrapolated by the engine render thread, replacing the
  `engine_clock_cb` read of `STREAM` fields when the feeder is used.
* JNI in `jni_sub_engine.c`: feeder open/close, feed, flush, set clock. The existing generation
  tokens drop stale cues across seeks.

aos-MediaLib: a real `TYPE_EXO`, LibAvos bindings for the new calls.

aos-Video: a custom Media3 text `Renderer` (via `DefaultRenderersFactory.buildTextRenderers`) that
forwards raw samples and `Format.initializationData` to the feeder and reports its playback
position as the clock; `ExoMetadata` exposes Exo's text track groups under the existing subtitle
keys so the current track menu and auto-selection keep working.

Efficiency: direct `ByteBuffer`s from Media3 (`DecoderInputBuffer` direct replacement mode) go to
JNI by address with no `byte[]` copy; text cues can be fed ahead of time because the engine owns the
timeline, bitmaps at presentation time; no second file open, no extra demux/decode threads, no
clock drift between two pipelines.

Known limits and open questions (none of this is verified against Media3 here):
* Media3 parses subtitles during extraction by default since 1.4, so raw sample emission has to be
  switched on. An extractor flag for it exists as far as the author recalls (`FLAG_EMIT_RAW_...`);
  confirm the name. Also confirm that Matroska ASS samples then arrive in the block form libass
  expects; if Media3 still rewrites them to `Dialogue:` lines, convert on the Java side.
* After a seek Exo's text track restarts at the new position, so a PGS display set or a long ASS
  line that began earlier stays hidden until the next cue. avos covers this today with its subtitle
  packet cache; a short history ring in the renderer would be the mitigation.
* Embedded fonts: Media3 ignores Matroska attachments, so fonts need a short avos header probe.
* External subtitles: discovery and loading must be lifted out of `STREAM` (or done on the Java
  side and bulk-fed with `sub_engine_feed_text`).
* One text track is active at a time (as with avos).

### Alternatives and workarounds

* **Per-file engine choice, no native work:** use ExoPlayer only when no subtitle will be shown
  (no external file, nothing picked by auto-selection); switch to avos at the same position when
  the user turns subtitles on. `Player`'s resume context makes the restart cheap.
* **Sidecar `STREAM`:** open the same source in a second avos stream with audio/video discarded and
  slave its clock to ExoPlayer. Reuses all existing selection, discovery and font logic, but needs a
  sink-less stream mode, reads the source twice (for SMB a shared window cache in the loopback proxy
  would be needed) and can drift on seek/rebuffer.
* **Peerless `ass-media` Media3 extension:** libass in Media3, but no graphic subtitles, so it does
  not replace the avos engine.

### The 3D bridge

`nativeFillBitmap` lets Java pull a CPU-blended bitmap once per video frame in 3D mode, with a
content-changed push when paused. It is an output-side mechanism only: it needs neither a native GL
surface nor avos video frames, so 3D subtitle compositing should keep working with ExoPlayer, since
ExoPlayer feeds the same `VideoEffectRenderer`. It still needs a track and a clock, so it does not
replace any of the options above.

## Verification status

* Pure logic (`PlayerBackend`, `ExoMediaInfo`) is unit tested: `src/test/.../exo/`.
* The native analysis above comes from reading aos-avos and aos-MediaLib sources; nothing native
  was built or run. Media3 behaviour is partly from memory and a secondary article (see Sources).
* `ExoMediaPlayer`, `ExoMetadata`, `PlayerBackendFactory` and the `Player` change were written
  against the Media3 1.8 API but **have not been compiled or run**; the authoring environment could
  not reach Maven. The pieces most worth checking first: the `@OptIn(UnstableApi)` lint
  requirements, `Tracks.Group.isTrackSupported(int, boolean)`, and playback of an MKV and an SMB
  source end to end (seek, audio track switch, resume, rotate/suspend).
* Media3 `1.8.0` is the version known to the author; bump freely.

## Sources

* [How AndroidX Media3 Renders Subtitles: A Deep Dive into the Pipeline](https://onseok.github.io/posts/media3-subtitle-deep-dive)
  (parse-during-extraction since 1.4, PGS/ASS parsers, no VobSub parser).
