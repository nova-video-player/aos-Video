# Opening Nova from another app

Another Android app can open a video in Nova, set the start position and read the stop position when the viewer leaves. The extras follow the [MX Player API](https://mx.j2inter.com/api); Nova implements the subset listed here.

## Example

```java
Intent intent = new Intent(Intent.ACTION_VIEW);
intent.setDataAndType(videoUri, "video/*");
intent.setClassName("org.courville.nova",
        "com.archos.mediacenter.video.player.PlayerActivity");
intent.putExtra("title", "Movie title");
intent.putExtra("position", 300000); // start at 5:00
intent.putExtra("return_result", true);
startActivityForResult(intent, REQUEST_PLAY);
```

## Launch extras

All of them are optional.

| Extra | Type | Meaning |
|---|---|---|
| `position` | int or long | Start position in milliseconds. |
| `startfrom`, `resume_position` | int or long | Other names for `position`. If you send several, Nova takes the first value above zero in this order: `startfrom`, `position`, `resume_position`. If none is above zero, the video starts from the beginning. |
| `title` | String | Title shown in the player. Without it Nova tries `Intent.EXTRA_TITLE`, then `extra_name`, then the file name. |
| `headers` | Bundle of Strings | HTTP headers for the video request, one entry per header: the key is the header name. Nova does not read a String array, which some other players accept. |
| `return_result` | boolean | Set it to `true` to get a result. |

Nova ignores the other MX Player extras, including `subs`, `subs.name`, `subs.enable`, `filename` and `secure_uri`. Subtitle files passed in `subs` are not loaded.

## Result

Nova returns `RESULT_OK` when the player closes, with the action `com.mxtech.intent.result.VIEW` and these extras:

| Extra | Type | Meaning |
|---|---|---|
| `position` | int | Stop position in milliseconds. Equals `duration` if the video played to the end. |
| `duration` | int | Video length in milliseconds, or a placeholder if Nova does not know it (see below). |
| `end_by` | String | `playback_completion` if the video played to the end, `user` if the player closed earlier. Can be missing (see below). |
| `extra_position`, `extra_duration` | long | The same two values under the names VLC uses. |

If the viewer presses Home, the player stays open. You get the result later, when it closes.

If playback fails, you also get `RESULT_OK` once the viewer closes the error message. Nothing in the result tells you about the error.

### When `end_by` is missing

The video did not play to the end, and one of these is true:

- Nova does not know the video length. `duration` is then a placeholder, `position` plus one second, so do not use `duration` to decide that the video was watched.
- The viewer has Nova 6.6.16 or older, which sends `end_by` only for a video played to the end.

`position` is sent in both cases, and you can save it as the resume point.

## Source

- Launch position: [`ExternalResumeIntent.java`](../src/main/java/com/archos/mediacenter/video/player/ExternalResumeIntent.java)
- Result: `sendExternalPlayerResult()` in [`PlayerActivity.java`](../src/main/java/com/archos/mediacenter/video/player/PlayerActivity.java)
- `end_by` values: `externalResultEndBy()` in [`PlaybackResumePolicy.java`](../src/main/java/com/archos/mediacenter/video/player/PlaybackResumePolicy.java)
