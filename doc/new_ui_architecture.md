# Nova UI architecture

Nova uses **Jetpack Compose** for the modern launcher and details screens. TV uses Compose for TV Material 3. Phone and tablet use Compose Material 3. Both render the same library data and share the rules for choosing a file, displaying progress and saving changes.

The design follows three principles.

1. **Keep the library consistent.** The same film, episode or saga should have the same identity wherever it appears. Classic and modern screens read the same MediaLib provider. Reuse its columns, watched flags and selected artwork.
2. **Make the next action available early.** Draw the selected poster and title from the card when possible. Load enough local data to make playback safe. Let tags, artwork choices, remote resume and track information arrive independently.
3. **Share behavior through composition.** Leanback grouped common behavior in loader and presenter hierarchies. Compose distributes those responsibilities among query builders, repositories, state holders and reusable UI components. An ordinary filter tab supplies a query and a label. A new layout consumes the same state and actions.

## Screen design and interaction

**TV.** Start with the focused item. The rail selects a section, tabs select a view, and an optional row of buckets narrows the poster grid. Use a bucket only when the user has a meaningful choice to make, such as a year or genre. Choosing Sagas should immediately display the collections. Move the card highlight immediately. In library grids, let focus settle before updating the hero and backdrop together. Moving focus may preview content. Only an explicit action should start playback, navigate to details or change the library.

**Phone and tablet.** Offer touch targets, scrolling and visible Back navigation in the mobile layout. Keep item identity, ordering, resume rules, source selection and actions consistent with TV. The mobile collection grid and details routes are implemented in Compose. Several other mobile library destinations still open existing activities through `ModernMainActivity.handleNavigation`. Check that mapping before adding a route.

**Details.** Put playback, progress and the identity of the selected title first. Keep longer descriptions, cast, technical information and secondary actions reachable below the hero. Use optional sections only when the data or action exists. A slow share, unavailable metadata or missing image should leave the rest of the screen usable.

| Destination | What varies by content |
| --- | --- |
| Video | A playable file can have alternate versions. Preserve source order while switching versions. Keep local and remote resume, video and audio tracks, and embedded and external subtitles distinct. Unscraped files still have a usable file-based view. |
| TV show | A show owns seasons and episodes. Preserve the selected season, show episode progress and open the chosen file in video details. |
| Saga | A collection owns an ordered list of films. Aggregate cast from the member films, count each actor once per film, and rank recurring actors first. Open a movie in video details. The saga has its own artwork selection. |

**Visual consistency.** Use `NovaTvTheme` or `NovaMobileTheme` and read semantic colors from `NovaTheme.colors`. TV and mobile default to Black. A saved modern palette takes precedence, including the option to follow the app theme. Use the focus border, surface, scrim, secondary text and badge colors from the palette. Keep labels in Android string resources. Check long translated titles, missing posters, bright backdrops and the contrast of focused and unfocused controls.

- Use `TvNovaHeader` wherever the TV wordmark appears. It owns the 208 × 46 dp logo and the 18 dp start and 12 dp top insets. Use `TvBrowserLayout` for a title or path alongside the logo, with room for the status overlay and separate content margins.
- Use `PosterArtwork` for the shared poster treatment, fallback, badges and progress. Keep the focus outline visible as the card scales.
- Use `TvDetailsPlotAndCast` for the show and saga hero. It gives the cast up to four lines beneath the plot. Keep the full cast available farther down the screen.
- Reuse the TV artwork rows and the mobile cast and artwork components. Keep platform-specific focus and touch behavior in their respective packages. Put shared text styling in `common/`.
- Give only the active poster the shared transition. Use a content-specific key and allow a normal render when transition scopes or preview images are absent. TV backdrop requests currently target 960 × 540 and allow RGB_565 to limit memory use.

## Data flow and lifetime

```text
User action → screen callback → route or controller
                                       ↓
                            ViewModel or controller
                                       ↓
Query builder ←────────────────── repository ───────→ MediaLib provider ⇄ SQLite
                                       ↑                      ↓
                                       └──── cursor mapper ───┘

Repository result → ViewModel or controller → StateFlow → TV or mobile screen
```

The repository executes the query and returns the mapped result. Each cursor must close within the data layer, including on an early return. It also owns file and network work. Keep SQL, cursors, Android loaders and filesystem checks out of composables. A ViewModel decides which result is current and which actions are available. A screen renders state and reports user intent through callbacks.

| Lifetime | Keep here | Example |
| --- | --- | --- |
| Activity | Android launchers, permissions, external intents and mode changes | Launch a subtitle picker and deliver its result to the active route. |
| Home ViewModel | Home rows and independent library controllers | Remember the selected year and focused movie while video details are open. |
| Navigation entry | Details state, jobs and the current playable file | Switching sources updates the open video session. Popping its route releases the ViewModel. |
| Composition | Focus requesters, scroll position and visual effects | Attach a requester to the restored poster once its grid item exists. |
| Persistent storage | Library changes and user preferences | Store the selected poster by persistent artwork ID. Read the updated selection on the next visit. |

A ViewModel can survive configuration changes. Process recreation requires saved arguments and a fresh load. Treat card previews, image models and in-memory caches as disposable. Use the route ID to recover authoritative content. `VideoDetailsViewModel` also uses saved state to distinguish the initial route from the current file after a source or episode change.

## Walkthrough — opening a saga from Animations

1. `TvHomeScreen` displays the Animations controller in `TvLibraryPane`. `AnimeViewTab.COLLECTIONS` selects a direct grid. The movie repository supplies the animation predicate to the collection repository.
2. The collection query tests whether a saga has a matching film. It aggregates all visible member films for the count, years and watched state. A saga with one animated film and two other visible films appears once with three films.
3. Clicking the card sets the active poster key and supplies a `CollectionPreviewSeed`. `NovaNavHost` navigates to `collection/{collectionId}`. A matching seed lets the route show the hero while the collection ViewModel loads the movie list.
4. The repository uses `VideoVersionResolver` to group copies and choose the playable file. It derives credits and progress and orders films by release. The ViewModel loads artwork choices separately. Selecting a poster updates the collection through the repository. The route reports the outcome and requests a library refresh on success.
5. Opening a movie uses `details/{videoId}`. Back returns to the saga and then to the original library selection. Restore by stable item ID first. If a rescan removed that item, use the saved index clamped to the remaining range.

The other Compose destinations are `home`, `tvshow/{showId}` and `collections/{anime}`. The plural collections route is the mobile grid. The singular collection route is the selected saga on either platform.

## Where a change belongs

All source paths below start in [the UI package](../src/main/java/com/archos/mediacenter/video/ui).

| Responsibility | Owner |
| --- | --- |
| Permissions, Android activity results, playback intents, external screens, UI mode and theme | `ModernMainActivity` |
| Destination arguments, shared transitions, preview seeds and route callbacks | `navigation/NovaNavHost`, `NovaNavigation` and the destination files in `navigation/` |
| Home rows, library lifetimes and focus bookmarks | `viewmodel/HomeViewModel`, `LibraryPaneController` and the feature bindings in `LibraryPanes` |
| Individual details sessions | The video, TV show and collection ViewModels scoped to their navigation entries |
| Tab definitions and immutable state | `model/MoviesModels`, `LibraryPaneModels` and the details models |
| Provider requests, dispatcher selection, fallback and persistence | Feature repositories in `data/` and the resolver extensions in `data/LibraryQueries` |
| SQL, provider projections, predicates, bound parameters and limits | `data/query/`, including `VideoQuerySpec` |
| Cursor binding, artwork fallback, technical labels and resume presentation | `data/mapper/` and `data/VideoBadgeFormatter` |
| File grouping, aggregate watched state, automatic playback and source order | `data/VideoVersionResolver` |
| Playback choices, management ordering and labels | `model/VideoActions` and `common/VideoActionLabels` |
| Home focus, rail, hero and rows | `tv/TvHomeScreen` owns focus and scrolling. `TvNavigationRail`, `TvHomeHero` and `TvHomeRows` render its sections. `TvLibraryPane` owns the library grid. |
| TV network browser | `navigation/TvNetworkRootRoute` opens Explorer for servers and folders and reuses the connection and rescan dialogs. `tv/TvNetworkRootScreen` shares the Home card and tracks focus by entry key. |
| TV poster loading | `tv/TvPosterPreload` shares the cache budget and Coil workers between Home rows and library grids. |
| Shared TV details components | `tv/TvDetailsSharedComponents`, `TvDetailsCards` and `TvArtworkChooser` |
| Touch layouts and shared mobile cast and artwork | `mobile/` and `MobileDetailsSharedComponents` |
| Cross-platform artwork, cast text and transitions | `common/` |

## Settings across interfaces

[SettingsSections.kt](../src/main/java/com/archos/mediacenter/video/ui/model/SettingsSections.kt) defines the section order, row identities, visibility rules and destinations. Use the existing XML keys, translations and dependency rules through `SettingsDefinitions` and `SettingsRepository`. A row can open an editor, picker or confirmation. Keep its presentation in the interface layer. TV replaces the right pane. A compact phone layout can push a page for the same row. The current phone and Classic entry points still use their preference hosts. TV settings stay in Compose through the end of About. The separate Tools → Classic UI tile switches interfaces.

- [TvSettingsScreen](../src/main/java/com/archos/mediacenter/video/ui/tv/TvSettingsScreen.kt) restores the calling row by key and remembers each section's scroll position. Give nested editors first use of cursor keys. Mirror pane navigation in RTL. On Back, discard drafts and return one level. Ordinary confirmations focus the selected action, such as Retry on a failed page load. Dialogs and inline panes share `TvConfirmationButtons`. Pass `focusCancel = true` for bulk operations, removal, restore and sensitive data transfers. Invalidate pending Trakt confirmations when the linked account changes.
- Keep workflow data outside the main settings ViewModel. [CredentialsViewModel](../src/main/java/com/archos/mediacenter/video/ui/viewmodel/CredentialsViewModel.kt) and [CredentialsRepository](../src/main/java/com/archos/mediacenter/video/ui/data/CredentialsRepository.kt) use the same FileCore store as Classic. Show persistent entries only. Never put passwords in a navigation argument, saved state or a list label. Edit a draft, check that the original login is still current, then save a replacement. Ask before deleting.
- [TraktDeviceSignIn](../src/main/java/com/archos/mediacenter/video/ui/data/TraktDeviceSignIn.kt) owns one polling job in the settings ViewModel. Start it only on Sign in or Retry. [TvTraktSignInPane](../src/main/java/com/archos/mediacenter/video/ui/tv/TvTraktSignInPane.kt) renders the public verification URL as a local QR code and shows the user code separately. The device secret and tokens stay out of navigation, saved state and QR data. Use the server interval, a monotonic deadline and a final account check before calling `Trakt.completeSignIn`. Cancel pending work on exit. The TV interface uses this pane on tablets too. Classic and mobile retain `TraktDeviceAuthActivity` and its browser redirect handler.
- OpenSubtitles and network credentials share [TV login fields](../src/main/java/com/archos/mediacenter/video/ui/tv/TvCredentialsPane.kt). The OpenSubtitles editor preloads only the username. Verify a replacement on the I/O dispatcher with [OpenSubtitlesApiHelper.verifyLogin](../src/main/java/com/archos/mediacenter/video/utils/OpenSubtitlesApiHelper.java). Only activate the result after returning to the live editor. Persist credentials and status in one preference edit. A rejected or cancelled login must leave both the old session and the stored account intact.
- Appearance shares the `ui_lang` key, System option and native language labels with Classic. Keep this list separate from playback, subtitle and scraper languages. Apply a confirmed language change through Nova’s locale helper and recreate the host to refresh translations and layout direction. Browsing choices and reselecting the current language leave the activity intact.
- The torrent blocklist editor owns its cancellable download. It uses the shared staged installer on the I/O dispatcher. Keep the previous file and URL on failure, and report errors in the editor. The custom font folder still uses Android’s document-tree picker when available.
- [SettingsFiles](../src/main/java/com/archos/mediacenter/video/ui/data/SettingsFiles.kt) handles storage work off the UI thread for the [inline file workflows](../src/main/java/com/archos/mediacenter/video/ui/tv/TvSettingsFiles.kt). Torrent downloads require a filesystem path. Recheck the mounted volume and write access when selecting a folder. Use the same preference as Classic. Browsing and Back leave the path alone.
- Library restore starts with backup details. Focus Cancel again for the replacement warning. Recheck the archive path, size and modification time before handing it to `MediaLibraryBackupService`. The service owns version validation, import and restart. Never save a pending destructive confirmation.
- Keep diagnostic sharing separate from both library backup and advanced local export. Six taps on automatic NFO export open consent. Compress only `media.db` in the private cache and wait for an explicit Share action. Grant read access to that attachment through FileProvider. Cancel work when the pane closes and discard unshared files. A shared archive remains available to the recipient. The next export removes archives older than a day.
- [TvWebViewer](../src/main/java/com/archos/mediacenter/video/ui/tv/TvWebViewer.kt) hosts public HTTPS links. Settings saves its section, scroll position and license bookmark behind the viewer. Keep file access, content access and JavaScript disabled. Use Back for web history before closing. Playback and authentication use their own flows.

## TV library search

- The TV rail and the Search key enter the Compose `search` route. A second Search key or the microphone button launches Android speech recognition. Keyboard input uses the device IME. Classic and mobile keep their existing search screens. Android TV search suggestions still use the existing provider. In modern TV mode, a selected suggestion forwards its validated file ID to Compose Details.
- `LibrarySearchViewModel` cancels the previous search on each edit. Search from the first character after 250 ms of inactivity. Clearing the field, submitting and voice input take effect immediately. Only submissions and opening results add to the ten most recent searches. Hold OK on a history entry to remove it. Private mode suppresses history reads and writes.
- `LibrarySearchRepository` builds a search snapshot on the first query for a library revision. Normalize case, accents and separators in searchable strings. Include movies, series, sagas, episodes and unidentified files, with year and SxxEyy support. Match remote files by their decoded final path segment. Keep user text out of raw SQL. Load cards for matching file IDs through the Home projection and version resolver.
- Keep keyboard focus while results arrive. Floating TV keyboards can cover the bottom half of the screen even with a zero IME inset. Show the top four matches above the keyboard and restore the full grid when it closes. Use the existing hero in full-screen mode, with a delayed backdrop during rapid navigation.
- The native grid gives files, series and collections separate stable ID ranges. Navigation and shared transitions still use the original database IDs and poster keys. Down from the filters enters the first poster. Return from Details restores the query, filter and focused result.

## TV network discovery

Home → Network opens the Compose `network` route on TV. Phone and Classic keep their existing entry points. [NetworkRootViewModel](../src/main/java/com/archos/mediacenter/video/ui/viewmodel/NetworkRootViewModel.kt) keeps the last snapshot for the lifetime of the navigation entry. [NetworkRootRepository](../src/main/java/com/archos/mediacenter/video/ui/data/NetworkRootRepository.kt) reads indexed folders and saved network shortcuts from separate databases on the I/O dispatcher. Refresh both on resume because browsing or editing a shortcut can change either list.

Keep configured destinations above discovery results. **My folders** combines indexed folders and saved shortcuts. Preserve their distinct keys and shortcut types even if both databases contain the same URI or numeric ID. **Available servers** combines SMB and UPnP with protocol badges. Opening a folder shows its contents. Folder options provides access to shortcut management.

**Rescan & settings** opens the existing rescan menu without starting a scan. Show how many indexed folders are selected for automatic rescans using the existing cursor's `KEY_RESCAN` flag. Refresh that count, the schedule and the startup setting on resume. **Rescan now** on Home remains a direct action and points users to Network for configuration. Both TV icons follow the network scanner service while visible. Server discovery and metadata scraping leave them still.

Run discovery while the route is started. Abort its SMB pass and detach both listeners on stop. Other screens share the UPnP service. Keep SMB cards keyed by address when a friendly name arrives, and wait for a full pass before removing missing servers. Keep manual connection available even when both databases are empty and discovery returns no devices.

## TV file browser

On modern TV, Home → Internal storage and the Network dashboard open the same `files` destination. [TvFileBrowserRoute](../src/main/java/com/archos/mediacenter/video/ui/navigation/TvFileBrowserRoute.kt) owns navigation, credential prompts, copy service binding and deletion callbacks. Classic, phone and specialized pickers retain their own entry points.

- [FileBrowserRepository](../src/main/java/com/archos/mediacenter/video/ui/data/FileBrowserRepository.kt) adapts FileCore directory snapshots into a cancellable flow. Display filenames immediately. Enrich them with exact MediaLib paths in batches of 400 bound values to stay within older SQLite limits. Keep distinct files for different versions of the same movie.
- [FileBrowserViewModel](../src/main/java/com/archos/mediacenter/video/ui/viewmodel/FileBrowserViewModel.kt) tracks folder history, focus and selection by URI. Keep up to three parent listings of at most 3,000 entries each in memory. Persist only navigation bookmarks. Reconcile selected keys when files disappear. [FileBrowserActions](../src/main/java/com/archos/mediacenter/video/ui/data/FileBrowserActions.kt) determines eligibility across the entire selection.
- [TvFileBrowserScreen](../src/main/java/com/archos/mediacenter/video/ui/tv/TvFileBrowserScreen.kt) renders a list with a preview or a grid. Wait 180 ms when the artwork changes. Key the delay and Coil request by artwork so moving through episodes that share a backdrop keeps it visible. Show the poster only when the backdrop is absent or fails to load. Keep names and available file attributes useful without artwork. During selection, show batch actions in place of the preview.
- Use the shared [TV toolbar menu](../src/main/java/com/archos/mediacenter/video/ui/tv/TvToolbarMenu.kt) in the same `Box(Modifier.toolbarMenuAnchor())` as its trigger. Put the icon after the label. The menu handles placement, scrolling, D-pad boundaries and dismissal. It opens above the trigger when there is too little space below.
- Use `TvToolbarChoiceMenu` for sorting and episode grouping. Focus the current choice on entry and keep its checkmark independent of focus. Only a changed sort updates the saved preference and refreshes the directory. Restore focus by URI once the reordered listing arrives.
- Use `TvToolbarActionMenu` for folder, file and batch commands. Focus the first action when available. Group storage destinations under a heading that the D-pad skips. The screen supplies eligible actions and keeps separate confirmation dialogs for deletion and indexing changes.
- On an indexed network root, Up from the first row reaches **Re-scan content** before Sort. This scans only the current share, even when excluded from scheduled scans. Refresh in Folder options only reloads the listing. Read indexed roots on resume and after indexing a folder, then match the full URI while browsing.
- Both browsers use `BrowserToolbar` to leave space for the scaled focus outline and `BrowserCell` to keep playback progress inside it. In list mode, Left jumps to the first row and Up from there reaches the toolbar. Right moves to the preview. From the preview, Left returns to the current row and a fresh press jumps to the first row. Mirror Left and Right for RTL layouts. Grids retain horizontal navigation.
- FileCore owns the list order. Use scraped titles as display labels only. Movies show year and available technical badges. Episodes use the shared show title and episode code. Keep the actual filename in the preview and use it in the list for files without scraper data. Use the same row height before and after the batch lookup.
- For visible rows, load a 16:9 thumbnail at 160 × 90 pixels with Coil network access disabled. Try the episode still, then the movie or show backdrop, then a fitted poster or thumbnail. Keep a file-type icon when these are absent or fail. The browser projection includes MediaLib’s `bd_file` so older libraries can use original backdrops. Never query per row or probe the video for artwork.
- OK on a video, the Video details button and the Play key all open the existing Details destination. Only Details starts playback. Use the normal library ID and preview seed when present. Keep the source URI and stream URI separate on the destination entry because UPnP can use different addresses for each.
- If OK precedes enrichment, Details checks the source path again using the same library visibility rule. A file without a match uses a `NonIndexedVideo`. A negative ID alone cannot enable playback. Require a ready source with a real file path. Opening Details never indexes a file.

## TV videos without descriptions

- On modern TV, Network & files opens `TvNonScrapedRoute`. Classic and mobile retain their existing entry points. The default split view and optional grid reuse Explorer's cells, buttons and menus. OK opens Video Details and a held OK opens the contextual menu. Retry identification is the first toolbar action.
- `NonScrapedRepository` reads one row per indexed file. The list and the Home count share the same visibility predicate in `VideoQuerySpec`. Use the existing scraper index when available, retry without the index hint, then fall back to the provider. Only stored local thumbnails are eligible. Scrolling must never open the video or contact a file server.
- `NonScrapedViewModel` follows the Home library revision. Search, grouping and sorting operate on the loaded snapshot off the main thread. Keep focus by file ID, falling back to the nearest position after identification or removal. Grouping by folder or source uses paths without credentials. Bulk actions apply to selected files and removing files from the library requires confirmation.
- Retry identification has library-wide scope, even under a filter. Explain this before invoking the existing service. A scraper ID of -2 means no match and -1 can mean a removed description or a miss from an older library.
- Both the preview and Video Details navigate to `identify/{videoId}`. `VideoIdentificationRepository` uses the existing search preprocessor, scraper and optional NFO reader. Selecting a match applies it immediately. Fetch full details only for the selected online result, including the requested season and episode. Keep the chosen card focused while saving so the user can retry on failure. Recheck the file ID, path and unmatched state before saving, then refresh Home. Return to Video Details or replace the picker with Video Details when launched directly from the unidentified list.

## TV duplicates

- The Files row subscribes to `HomeViewModel.duplicateCount` while composed. `DuplicateQueries` counts groups with at least two distinct active files. A movie needs a positive online movie ID. Episodes need a positive online show ID plus matching season and episode numbers. Include watched files and exclude hidden files, inactive shares and unidentified videos.
- The badge counts titles or episodes. The comparison screen also counts extra copies within the current filter. Three files for one episode add one to the badge and two to the extra file count.
- `DuplicatesRepository` loads indexed metadata only for matching file IDs, in batches of 400. Reuse the version order from Video Details. Counting and loading the title list never opens a video.
- OK or Right on a title enters its copies. OK on a copy toggles its selection for deletion. Hold OK for Video Details with that file ID. Left or Back from a copy returns to the title. Mirror horizontal navigation in RTL. Follow the Home library revision to remove resolved groups and restore focus by group and file ID.

### Per-title cleanup

- Populate the comparison pane immediately from indexed files. After 400 ms on a title with the screen resumed, `DuplicatesViewModel` probes that title through `DuplicateAnalysisRepository`. Leaving the title cancels the loop. Allow 12 seconds per copy, limit outstanding probes to two and ignore late results. Keep the known file size, badges and measured tracks visible when a later step fails.
- Publish each completed copy in place. Wait for every copy to finish or time out before enabling checkboxes or preselecting any removals. Show the selected bytes or review status beside the title. Keep the actions below the file list and reserve the deletion dialog for final confirmation.
- `CleanupSession` caches measurements and manual selections for up to 64 titles in this browser session. Resume incomplete groups when revisited. A retry clears the current title. A library refresh invalidates cached reviews. A policy change recomputes suggestions from the existing measurements and resets selections.
- `DuplicateCleanupAdvisor` distinguishes **Keep**, **Suggested removal**, **Review** and **Undecided**. Unknown size, duration, resolution, codecs, channels, track languages or an incomplete probe make a copy undecided. It cannot be selected or count as the surviving file. Other fully measured files can still be compared. A custom policy with no verified match leaves the whole group undecided.
- Balanced keeps one UHD and the best available lower tier, normally FHD. Other policies prefer the highest tier, FHD HEVC for space savings, one per tier or custom tiers. Persist the policy and recompute suggestions from the current measurements when it changes. Within a tier, favor audio languages and track count, playback's audio quality ranking, HDR and video codec before using size as a tiebreaker.
- Matching scraper IDs can group different editions. Check for edition markers, running time, progress, audio, subtitles, HDR, 3D and resolution trade-offs before preselecting a removal. Review indicates a known difference or restriction. Show the reason, filenames, folders and selected bytes. A viewer can override recommendations for writable, fully analyzed files.
- Confirmation applies only to the reviewed title and starts on Cancel. Before removing each file, recheck library identity, URI, size, modification time and a separate readable survivor. Stop on failure. Use the individual FileCore editor and Android's consent result where required, leave sidecars in place and refresh the library after cleanup. Never use cleanup suggestions as the playback order.

## TV poster caching

Home uses Compose `LazyRow` and the library uses `RecyclerView` for poster grids. Both clip the card and request the same 240 × 360 image through `posterRequest`. This lets Coil reuse a decoded poster when the same artwork appears in both places.

After 180 ms of idle time, preload off-screen posters in the direction of travel first, then in reverse. Use at most two workers, disable network access for these requests and cancel the batch when scrolling resumes. Only the selected Home row preloads. Its entire row can be warmed if the estimated size fits in half of Coil’s current memory cache limit. Otherwise split that budget between the two sides of the viewport. Library grids use the same budget with a limit of two to six rows per side, reduced further on small caches.

## Loading a library

1. Home owns one controller each for Movies, TV Shows and Animations. They share the activity lifetime. Each keeps its own selected tab, selected bucket, caches, request job and focus bookmark. Animations reuses the movie and show repositories with an animation predicate.
2. The visible pane calls `ensureLoaded()` and deactivates on disposal. D-pad movement highlights the new selection immediately and delays its library load by 160 ms. A click can bypass that wait. Keep focus requesters in Compose. Store the focused item ID and fallback index in the controller. A new selection clears incompatible cards and focus keys. Restore the selected tab into view when returning to the grid. Up from the top row returns to that tab unless a bucket row or retry control intervenes.

   Poster navigation uses a separate delay from tab selection. Save the focused card and its index immediately. Use that card for clicks and Back restoration, even if the hero still shows the previous movie. After 180 ms on the same poster and once grid scrolling stops, update the title, badges and backdrop from the same ID. Cancel the wait on another focus change. The library bypasses the extra 150 ms backdrop delay used on Home. Composite the static grid backdrop and gradients together inside the cropped image bounds. Keep the hero text outside this layer. Grid posters use card clipping, so they skip Coil’s bitmap rounding transformation.
3. `LibraryPanes.kt` maps each tab to its content type and decides whether to load a direct grid or a list of buckets. Sagas are direct grids in both Movies and Animations. The dedicated mobile collection route uses the same controllers.
4. A new request cancels the last one. A blocking provider call can still return. Check coroutine activity before publishing a preview, filling a cache, setting an error or replacing state. Propagate cancellation. The main thread owns controller state and repository callbacks return to it.
5. The movie grid reads the complete indexed result and resolves versions before publishing a confirmed count. Keep the plot and backdrop out of that scan. Load them only for the settled hero. The series preview uses an indexed `EXISTS` check with provisional counts. The full query supplies totals and watched progress. Date-added ordering requires aggregation and skips the preview. Where the repository provides a fallback, use the provider spec when the raw query fails. Keep an existing grid mounted while refreshing so a focused card past the first page remains available. Pass a null preview callback during that refresh to skip the provisional SQL read.
6. A valid cursor with zero rows means the library is empty. A missing cursor or exception after the last available query is a failure. `LibraryPaneController` keeps the current selection’s usable rows and bookmark on a failed refresh. Clear them when changing the tab or bucket. Show Refresh in `TvLibraryPane` and `MobileCollectionsScreen`. `retry()` invalidates the pane caches and requests the selection again. A cancelled request must never show an error.

### TV library sorting and episode grouping

Movies, TV Shows and Animations share a choice menu. Episodes by date offers grouping. The other tabs offer sorting. The icon shares the selected tab’s focus target and stays hidden while the sidebar has focus. OK opens the menu on the current choice. In both the library and file browser, Back, Escape, Left, Right or a fresh Up on the first choice returns to the trigger without applying a change. Left and Right dismiss on release so a held direction cannot move to another tab. Held vertical directions stop at the ends of the list.

Focused controls and popup windows handle Escape first. When a plain Escape reaches `ModernMainActivity`, it dispatches Back once on release through the same callbacks as the system Back button.

[LibrarySortPreferences](../src/main/java/com/archos/mediacenter/video/ui/data/LibrarySortPreferences.kt) saves one choice per TV tab. Classic and mobile keep their existing order. On grouped tabs the choice applies to posters within each group. Preserve the selected bucket and the sequence of years, initials, ratings or genres.

| Grid | Default | Other choices |
| --- | --- | --- |
| Movies | Localized title A–Z | Z–A, recently added, release date in either direction, highest rating, shortest duration |
| Shows | Localized title A–Z | Z–A, most recently added episode, premiere in either direction, highest rating, most episodes |
| Episodes by date | Week or the saved Classic period | Group by week, month or year. Episodes stay newest first. |
| Sagas | Localized title A–Z | Z–A, newest or oldest movie, most movies |

`LibraryContent.choicesFor(tab)` supplies the menu and validates both saved and newly selected orders. Year tabs omit release dates, rating tabs omit rating and alphabetical tabs replace title with **Default order** to restore localized A–Z within a letter. Ignore unavailable saved choices and use the first option. Genre and direct grids keep the full set of choices for their content.

Episodes by date uses the Classic list icon and translated Week, Month and Year labels. Read the Classic `EpisodesByDateFragment` view preference until a period is saved in the modern UI. Changing the period cancels the previous request, discards only the episode groups and their poster cache, and selects the newest group. Include the period in the grid and focus keys because groups in different periods can have the same latest broadcast ID. Re-selecting the active period does no work.

[LibraryGridOrder](../src/main/java/com/archos/mediacenter/video/ui/viewmodel/LibraryGridOrder.kt) sorts references off the main thread. Keep the localized, version-resolved source for filtering and ties. Cache one derived list per direct grid and reuse the active group’s source even if the full library was never opened. A choice made during a request applies to that result. Skip provisional title pages for non-default show orders.

Use the selected file’s duration and date added. Keep exact movie release dates out of the default covering index scan. The first release sort in a pane reads movie IDs and ISO dates. Reuse those dates until invalidation and fall back to the year when needed. Missing release years, premieres and durations sort last. Use the existing show and collection aggregates for counts and year ranges.

Key the native grid by tab, bucket and applied order. A whole-grid reorder submits the new list once and restores focus by stable ID. Ordinary library updates retain the same key and still use incremental updates.

### IDs, copies and visibility

| Value | Meaning |
| --- | --- |
| `HomeVideoItem.id` | File ID for playback, show ID for show details, or collection ID for saga details. Use `posterKey` for transitions across these namespaces. |
| `LibraryBucket.idsCsv` | Local movie, show or episode row IDs, determined by the tab. Sanitize before building an SQL list. |
| `HomeVideoItem.scraperId` | Local movie or show ID used to filter a complete cached grid. Query directly if the filtered count disagrees with the bucket. Episodes by date have a separate cache. |
| Logical movie | Positive online movie ID, otherwise local movie ID. Count a film once and retain all its matching local IDs. Equal titles alone cannot identify a film. |
| Logical episode | Season and episode number within one show, including season zero. Count each pair once in both the total and watched counts. |

`VideoVersionResolver` groups the files returned by each query in first-seen order. A visible copy with an end bookmark or Trakt watched flag completes the group. For an unfinished group, prefer the most recently played copy with a positive bookmark. Otherwise choose the best quality. Keep the chosen file ID, badges and progress together. A completed group shows no partial progress. The Hide Watched preference filters individual library rows before aggregation. Details retain all visible members. A limited preview can lack copies that appear in the full result.

In the movie and animation grids, compute full quality profiles for the first 48 cards and all groups with multiple versions. For later single files, keep resolution and progress on the card. The TV hero resolves codec badges off the main thread when focus settles. Match the result to the current badge input before displaying it or passing it to details. Badge completion must leave the grid and focus unchanged.

For example, suppose a film has an untouched UHD file and a partially played HD file. The grid and saga open the HD copy. Completing that copy marks the film watched and restores the UHD file as the quality choice. If the user picks a source in video details, its own resume and watched state apply. `orderSiblingVersions` keeps the source buttons in place during the switch.

Keep the active-file predicate in `VideoQuerySpec` consistent with the provider. Raw queries rely on the `f` alias for files. Preserve the indexed join order for show episodes and collection members. Grid artwork accepts nonblank paths without a filesystem check per poster. Video details can verify the path on the I/O dispatcher before using a fallback.

### Query execution and performance

Use `queryRaw` or `querySpec` in the repository’s I/O context. Both use `cancellableCursor` to connect request cancellation to the provider’s Android `CancellationSignal`. Close every returned cursor with `use`. Check coroutine activity while binding large results. Reserve `queryOrNull` for optional reads where the caller has a recovery path. Cancellation must propagate through both paths.

- Movie, show and animation buckets use base tables. For a show bucket, one eligible episode proves membership. For a grid with counts, restrict the episode aggregate to matching show IDs before counting. Preserve each bucket’s ID type and count semantics.
- Episode buckets use local Monday–Sunday weeks, calendar months or calendar years. Format each month in the app locale. Apply animation separation to the eligible show IDs before grouping. The selected IDs use the narrow episode projection in descending air date order. Test week, month and year boundaries in local time.
- Last Added selects up to 50 IDs before fetching wide card rows through `video`. Smart mode groups eligible unplayed rows by IMDb key first. Reapply the date, release and group ordering after the ID lookup. Keep Last Played on its provider spec. A forced cross join against the full view can materialize it on Android.
- Episode versions resolve every matching local show ID before looking up season and episode. Reuse a completed next-episode lookup, including an empty result, during scraper enrichment. Retry a failed lookup or a changed show ID.

## Refresh and playback

`NovaNavHost` collects Home state while the host is active. The shared Home stream subscribes to `LibraryChangeObserver`, which registers one video observer and one preferences listener. It merges explicit refreshes, emits the initial load immediately and debounces subsequent bursts by 250 ms. The Home state uses `SharingStarted.WhileSubscribed(5_000L)`. After the last subscriber has been absent for five seconds the flow stops and unregisters its listeners. Resubscribing then invalidates cached panes. A visible pane reloads its selection. Hidden panes reload on their next activation. A long continuous scan can postpone refresh until notifications settle.

### Video details and playback

The first state can come from the selected card. `loadBaseDetails` then resolves the current file, versions and cached metadata. After the base load, local scraper enrichment and the metadata probe can run concurrently. Merge each result into the current state so one cannot overwrite the other. Compare the request generation before publishing. A late subtitle result for file A must never populate the screen for file B.

A preview can display the hero before the base file exists. Only the base result sets `isSourceReady`. A version switch clears the action target immediately while keeping the source row mounted. Check the generation after writes and asynchronous playback lookup. A completed write can still invalidate Home. Only the current selection may trigger a reload or exit. A removal callback must still own the top navigation entry.

`VideoActions` supplies ordered modes to both layouts. The TV media key uses the first mode. Keep deletion confirmation and focus handling on the platform. Dispatch the confirmed action in `VideoDetailsRoute`.

| Valid positions | Buttons in order |
| --- | --- |
| None | Play from start |
| Local only or equivalent positions | Default resume, start over |
| Remote only | Remote resume, start over |
| Distinct local and remote | Local resume, remote resume, start over |

Handle an unreachable source as a recoverable state. Keep available local metadata visible and let the user retry the probe. For playback, send the chosen file and `PlaybackMode` through the activity's existing player integration. Preserve version order across refreshes so a newly measured codec cannot move a source under the cursor.

The activity forwards external player results to the player integration. Resume reconciles the active details session and requests a library refresh. Subtitle results have a dedicated callback. Each route owns the callback binding for its ViewModel. During a transition, disposing the outgoing route must leave the incoming route's binding intact.

Video and show mutations use their data revisions. Collection actions request a refresh on completion. Operations that immediately pop a route, such as deletion, explicitly invalidate Home. Do not refresh all panes from a disposal callback. Keep the initial preview seed, local details, tag enrichment and asynchronous probing separate so that navigation can draw before metadata is ready.

### Artwork

`ArtworkRepository` requires positive image and owner IDs. Collection images must match the requested collection. Generate missing paths, download, verify the local file and check cancellation before calling `setAsDefault`. A movie poster uses the online movie ID across versions. Episode posters use the selected season. Only publish a new image after a successful provider update. A failed operation restores the original preview paths. Each screen allows one save at a time.

Use `groupArtwork` for TV and `MobileDetailsArtworkRow` for touch layouts. Episode screens provide season-specific poster titles. The TV dialog owns focus while browsing a long-press preview. Keep the underlying row mounted so Back can return to the same card.

## Example change — add a Movies by decade tab

1. Add `BY_DECADE` to `MovieViewTab`, provide a localized label and add the tab to the Movies list in `TvHomeScreen`.
2. Extend `BucketQueries.buildBucketsRawSql`. Exclude unknown years, group by decade and return the existing projection of `_id`, `name`, `list` and `number`. Use a stable numeric decade key. Retain all matching local movie IDs in the list and count distinct logical movies. Reuse the current visibility filters.
3. The Movies binding already treats filtered tabs as movie buckets. Reuse `loadBuckets` and `loadMoviesForBucket`. A new content type would also need an explicit identity and cache policy in `LibraryPanes`.
4. Add provider cases for a decade boundary, two versions, remakes and missing years. Check direct and cached results and the selection after invalidation. On TV, move rapidly between tabs, click during the delay, open a card and press Back.

## Review checklist

- **One owner per rule.** If the change alters which files appear, put the rule in the query layer. If it changes how one logical item is derived from several files, change the mapper or repository and test it with copies. If it changes only presentation, keep it in the platform UI.
- **No work per recomposition.** Start loads from a keyed effect or a user action. Keep disk, network, cursor iteration and metadata probing off the main thread. Cancel obsolete jobs and check their ownership before writing results.
- **Actionable state.** Distinguish an empty result from a pending or failed load. Keep working actions reachable when an optional section is missing. Require explicit confirmation for deletion and target the selected file.
- **Stable navigation.** Check rapid focus movement, a click during the delay, a missing preview seed, Back after artwork changes and a rescan that removes the focused item.
- **Compatible persistence.** Reuse the provider and scraper APIs. If persistent data really must change, follow MediaLib's scraper guide in `MediaLib/doc/SCRAPE.md` and database update procedure in `MediaLib/doc/DATABASE_UPDATE.md`. Check the same library in Classic.

## Verification

Run the following from the Video repository.

```bash
./gradlew --offline testNoamazonDebugUnitTest --tests 'com.archos.mediacenter.video.ui.*'
./gradlew --offline lintNoamazonDebug assembleNoamazonDebug
```

- [Provider integration tests](../src/test/java/com/archos/mediacenter/video/ui/data/LibraryRepositoryIntegrationTest.kt) cover SQL execution, fallback aggregates, copies, visibility, animation filters, progressive loading and provider notifications.
- [Controller tests](../src/test/java/com/archos/mediacenter/video/ui/viewmodel/LibraryPaneControllerTest.kt) exercise delayed and cancelled requests, immediate clicks, hidden panes, focus and episode ID isolation.
- [Artwork path tests](../src/test/java/com/archos/mediacenter/video/ui/data/ArtworkModelResolverTest.kt), [save failures](../src/test/java/com/archos/mediacenter/video/ui/data/ArtworkRepositoryTest.kt) and [collection persistence](../src/test/java/com/archos/mediacenter/video/ui/data/CollectionArtworkTest.kt) cover file fallback, cancellation and ownership.
- [Version selection](../src/test/java/com/archos/mediacenter/video/ui/data/VideoVersionResolverTest.kt), [video details](../src/test/java/com/archos/mediacenter/video/ui/data/VideoDetailsRepositoryTest.kt), [action ordering](../src/test/java/com/archos/mediacenter/video/ui/model/VideoActionsTest.kt) and [late completions](../src/test/java/com/archos/mediacenter/video/ui/viewmodel/VideoSelectionTest.kt) cover the path from a logical item to the selected file.

For query changes compare actual IDs, counts, ordering and `EXPLAIN QUERY PLAN` on the same dataset. Use `LauncherPerfTracer` and the `NovaPerf` log tag for first Home content. In a debug build, inspect `Nova.query.raw` and `Nova.query.view` in Perfetto alongside `Nova.bind.*` and `Nova.select.versions`. A view read can be a primary query or a fallback. The TV `firstPosterFocus` log measures from composing a selection until focus reaches a card, including time spent waiting for input. Measure full-grid rendering and D-pad responsiveness separately. Repeat with a scan in progress. For route changes check playback return, manual scraping, artwork, permissions, deletion, recreation and Back on a disposable library. Verify TV and mobile independently.
