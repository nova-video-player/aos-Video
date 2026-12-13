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

Media3's text and image track types are disabled in the track selector and the metadata always
reports `NB_SUBTITLE_TRACK = 0`, so in this first step **no subtitle is shown while ExoPlayer plays**.

Keeping avos as the only subtitle engine while ExoPlayer plays A/V is feasible, but it needs native
work in `aos-avos` (and a small MediaLib API), because of how the engine is wired today:

* The renderer, `SUB_ENGINE` (`Include/sub_engine.h`), is already decoupled and process-global:
  `open_track`, `feed(pts_ms)`, plus a clock callback. `SubtitleEngine.java` owns it.
* Its only producers are avos `STREAM`s: the stream demuxer feeds embedded cues, `stream_sub_ext`
  parses external files, and the clock callback (`engine_clock_cb` in `Source/avos_mp_video.c`)
  reads the stream's video/audio time.
* There is no subtitle-only open mode (no flag to disable video/audio decoding for a `STREAM`).

### Option A: subtitle sidecar (matches "avos only")

Open the same source in a second avos `STREAM` with A/V decoding off, keep only subtitle streams,
and slave the engine clock to ExoPlayer's position.

* Native: a "subtitles only" open flag; a clock source that reads an atomic position written from
  Java instead of the stream's own time; a pause/seek/rate hint.
* MediaLib: `IMediaPlayer`-level or `LibAvos` entry points to start/stop the sidecar and push the
  ExoPlayer position (e.g. every ~100 ms and on seek/pause).
* Video: `ExoMediaPlayer` starts the sidecar after prepare, pushes position, tears it down on
  release, and reports the sidecar's subtitle tracks in `ExoMetadata` so the existing subtitle UI
  works.
* Costs: the file is opened twice (matters on SMB/SFTP: two readers), A/V and subtitle clocks can
  drift on seek/rebuffer, extra memory/CPU for the idle demuxer.

### Option B: Exo demuxes, avos renders

Let Media3 extract subtitle samples and hand them to `SUB_ENGINE` through new JNI calls
(`open_track(codec_private)`, `feed(pts)`, `flush`, `setClock`). Single file open, but embedded
ASS styling, fonts, PGS and VobSub need care, and external subtitle files would need a parser
path that does not depend on a `STREAM`.

Neither option can be built or tested without the NDK and the avos/ffmpeg toolchain.

## Verification status

* Pure logic (`PlayerBackend`, `ExoMediaInfo`) is unit tested: `src/test/.../exo/`.
* `ExoMediaPlayer`, `ExoMetadata`, `PlayerBackendFactory` and the `Player` change were written
  against the Media3 1.8 API but **have not been compiled or run**; the authoring environment could
  not reach Maven. The pieces most worth checking first: the `@OptIn(UnstableApi)` lint
  requirements, `Tracks.Group.isTrackSupported(int, boolean)`, and playback of an MKV and an SMB
  source end to end (seek, audio track switch, resume, rotate/suspend).
* Media3 `1.8.0` is the version known to the author; bump freely.
