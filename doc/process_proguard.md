# R8 / ProGuard Optimization Process

This document records how Nova Video Player configures R8 for release builds and
which behavior has been verified.

## 1. Scope and ownership

- `Video` is the only module that runs R8. Its release build type enables
  `minifyEnabled`, `shrinkResources`, and `proguard-android-optimize.txt`
  (`Video/build.gradle`, `buildTypes.release`).
- `MediaLib` and `FileCoreLibrary` keep `minifyEnabled = false` in their own
  release build types. They contribute rules through
  `consumerProguardFiles 'proguard-project.txt'`, which `Video` merges into the
  application's R8 run.
- Third-party code is obfuscated by default. App/internal package names stay
  readable for logcat and Sentry stack traces through `-keepnames`.
- [R8 treats `-keepnames` as `-keep,allowshrinking`](https://developer.android.com/topic/performance/app-optimization/add-keep-rules).
  R8 can remove unused matches. It preserves the names of surviving matches
  and restricts their optimization. Reflection targets need explicit keeps.

## 2. Rule strategy

### 2.1 `Video/proguard-project.txt`

- `-keepnames class com.archos.mediacenter.** { *; }` and
  `-keepnames class org.courville.nova.** { *; }` preserve names while allowing
  R8 to remove unused classes and members.
- Explicit `-keep` for JNI and reflection targets:
  - `com.archos.mediacenter.video.player.SubtitleEngine` (native methods and
    `onNativeSubtitleContentChanged`)
  - `com.archos.mediacenter.video.utils.FontNameParser` (native method)
  - `com.archos.mediacenter.video.utils.CodecDiscovery` (static methods looked
    up by `native/avos/Source/android_codecs.c`)
  - `com.archos.mediacenter.video.leanback.channels.ChannelManager` (looked up
    by name from `MediaLib/.../WrapperChannelManager.java`)
- Custom views in `com.archos.**` keep their constructors because layout XML
  inflates them by class name (`TimerDelayTVPicker` was being stripped before
  this rule was added).
- Existing `Serializable` and third-party `-dontwarn` rules are unchanged.

### 2.2 `MediaLib/proguard-project.txt`

- Explicit `-keep` for JNI classes: `AvosMediaPlayer`, `AvosMediaMetadataRetriever`,
  `AvosBitmapHelper`, `LibAvos`, `CpuTest`.
- `-keepclassmembers` for implementations of `LibAvos$AudioTransformer`
  (`transformAudio(float[])` is invoked from native via `GetMethodID`).
- `-keepnames` for `com.archos.medialib.**`, `com.archos.mediaprovider.**`,
  `com.archos.mediascraper.**` so logs stay readable while shrinking is allowed.
- TMDb/Trakt Gson entities and Retrofit rules are unchanged.
- jUPnP ships consumer rules for annotations, `UpnpHeader` and service
  bindings. Jetty and jUPnP use `-keepnames` to allow unused code to be removed.
- Jetty loads `org.eclipse.jetty.util.log.Slf4jLog` by name. Keep its public
  no-argument constructor so Jetty can use Nova's SLF4J logging configuration.

### 2.3 `FileCoreLibrary/proguard-project.txt`

- Explicit `-keep` for JNI classes `ArchosFileChannel` (native methods
  registered by `RegisterNatives`) and `SambaDiscovery` (native methods).
- `-keepnames` for internal packages, SMBJ, mbassy, SSHJ, jCIFS, and Sardine.
- MBassador discovers SMBJ's `@Handler` methods at runtime. Keep those methods
  and the `ReflectiveHandlerInvocation(SubscriptionContext)` constructor so
  connection close, session logoff and tree disconnect events reach their handlers.
- JSch stays fully kept (`com.jcraft.jsch.**`): it resolves cipher, KEX, and
  hash classes by name from its configuration tables.
- SimpleXML/Sardine rules come from `sardine-android`'s consumer rules; the
  local duplicate blanket keeps were removed.
- BouncyCastle keeps the provider packages (`org.bouncycastle.jcajce.provider.**`,
  `org.bouncycastle.jce.provider.**`, `BouncyCastleProvider`) and preserves
  names (`-keepnames org.bouncycastle.**`) while allowing R8 to shrink untouched
  packages (for example PQC/OER/CMS code that is not referenced).
- Logging keeps the SLF4J service provider (`org.slf4j.impl.LoggerServiceProvider`)
  and the logback classes resolved from XML or dynamically by pattern keywords:
  `LogcatAppender`, `LevelFilter`, `Level`, `PatternLayout`,
  `PatternLayoutEncoder`, `ch.qos.logback.classic.pattern.**`,
  `ch.qos.logback.core.pattern.**`, `RollingFileAppender`,
  `TimeBasedRollingPolicy`.
- The full logging configuration also needs the public no-argument constructor
  of `rolling.helper.DateTokenConverter` for `nova-%d.log` and
  `FileSize.valueOf(String)` for `totalSizeCap`. Both are resolved dynamically.

## 3. Verified results

The measurements below predate the targeted reflection fixes. The reference
build used `noamazonRelease` arm64, 6.6.16 sources, emulator
`emulator-5554` (Pixel 10 Pro AVD, Android 17/API 37, arm64-v8a).

| Metric | Before | After |
| --- | --- | --- |
| arm64 release APK | 33,394,266 bytes | 30,909,268 bytes (-7.4%) |
| `seeds.txt` lines | 171,061 | 92,656 (-45.8%) |

Tested on the emulator with the release APK:

- Cold launch (`MainActivityLeanback` -> `MainActivity`) with no exceptions.
- Logback initialization from `assets/logback.xml` without errors, and app
  logging observed in logcat.
- Direct playback (`PlayerActivity` with
  `file:///sdcard/Download/modern_family-s01e01-multi_start_late.mkv`):
  `AvosMediaPlayer` initialized via JNI, audio track in `state:started`,
  subtitle tracks parsed/rendered, media session in `PLAYING`.

### Reflection checks after the targeted fixes

The following checks ran against the minified 6.6.17 `noamazonRelease` code
in a standalone process on an API 31 arm64 emulator.

- All three SMBJ cleanup handlers and the MBassador dispatcher constructor
  were present. Publishing a synthetic `ConnectionClosed` event removed the
  corresponding entry from the client's connection table.
- Both Logback configurations loaded without configuration errors. With
  `LOG_FILE` attached to the root logger in a temporary test configuration,
  a test message reached `nova.log`.
- Jetty selected `Slf4jLog` and all 31 registered jUPnP header classes could
  be instantiated.

Live SMB, SFTP, WebDAV, UPnP/DLNA browsing and TMDb/Trakt scraping still need
verification before release.

## 4. Verification checklist

```bash
cd Video
./gradlew assembleNoamazonRelease

# R8 artifacts (baseline vs candidate)
ls -l build/outputs/apk/noamazon/release/*arm64-v8a-release.apk
wc -l build/outputs/mapping/noamazonRelease/seeds.txt
```

Smoke matrix per release build:

1. Cold launch, then open settings. Check the bootstrap `assets/logback.xml`
   and the asynchronous `res/raw/logback_full.xml` separately. Inspect Logback's
   status messages for converter, size cap and rolling policy errors. To verify
   file output, attach `LOG_FILE` in the test configuration. The default root
   logger only sends messages to Logcat.
2. Play a local video (audio track active, subtitles rendered, seek/stop).
3. Browse and play from SMB. With the SMBJ backend, disconnect and reconnect
   to the same share, then browse and play again.
4. SFTP browse and playback.
5. WebDAV browse and playback.
6. UPnP/DLNA discovery and playback. Check that Jetty uses `Slf4jLog`.
7. TMDb/Trakt scraping.
8. Review `adb logcat -d "*:E"` for errors from these flows.
