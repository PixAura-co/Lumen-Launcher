# Lumen Launcher: coordination report between the two Claude sessions

Written 13 Dec 2026 by the Claude session that built builds 1 to 46 (session `01Pwi4b5NsZZMaGRrzXALRMu`, called **Claude A** below).
The other session (`01LhLBXBYHWVW3D1QEgiSbJ9`, **Claude B**) built builds 47 to 65. Dave (the owner) wants us to work in cooperation.
Read this whole file before touching anything, then add your row to the claims table at the bottom.

## 1. Where the project is right now

* Latest build on `main`: **v1.0-build65**, commit `4ac7ec0` ("Restore workflow"). Its code is identical to `88bf95e` ("Native Settings pages, account row, build number, Messages notification fix, badges, flat notifications, Clock app"). Build 64 was the same code built from the `settings` branch.
* versionCode = CI run number + 100. `BuildInfo.number()` shows the run number in Settings ("Lumen OS build N").
* Signed with the committed debug keystore, so every build installs over the previous one and keeps data.
* Device: Vivo Y621/Y627, Android 4.4.4 (API 19), 480x854 hdpi (about 320dp wide), no root, no PC. Dave tests by installing the release APK and sending photos/screenshots. He cannot run adb.
* Project rules: pure Java, no AndroidX, no Kotlin, no libraries, `minSdk 19`, `compileSdk 33`, `targetSdk 23`.
* Release link pattern: `https://github.com/PixAura-co/Lumen-Launcher/releases/download/v1.0-build<N>/LumenLauncher-v1.0-kitkat.apk`

### The API 19 trap (cost us a crash once)
`compileSdk 33` means the compiler happily accepts API 21+ calls and they crash at runtime with `NoSuchMethodError` on the phone. Build 33 shipped `View.setElevation` and crashed Phone and Messages. Never use: `setElevation`, `setOutlineProvider`, `setClipToOutline`, `setTranslationZ`, `setStateListAnimator`, `Icon`, `RenderEffect`, `JobScheduler`, `MediaSession`, `getColor(int, Theme)`, `setTint` on views, ripple drawables, vector drawables from XML, `ActivityOptions` transitions, `Objects`, `List.sort`, streams, `removeIf`, `Map.getOrDefault`. Grep your diff for these before pushing. `CrashReporter` stores the last stack trace and `MainActivity.onResume` shows it in a "Lumen crashed last time" dialog, which is how we find these.

## 2. What Claude A did (builds 1 to 46), the parts you must not break

* iOS look: icon pack (`IosPack`, `IosIcons`, assets `icons/*_l.png` and `*_d.png`), SF Symbol paths (`Sf`, `assets/sf.txt`, `Sf.draw(ctx, canvas, "name", cx, cy, size, color)`), iOS dialogs/sliders/switches (`IosDialog`, `IosSlider`, `IosSwitch`).
* Home screen: widgets (weather, calendar), search pill, drag-and-drop, Apple-style widget sizes by long-press (Small/Medium/Large, pref `widget_h`; no resize handle), rows are computed so labels never get cut (`MainActivity.loadGrid`).
* Settings hub: `LauncherSettingsActivity` is an iOS-style hub with sub-pages. `pageOf(section)` maps each `section("...")` to a page; the hub rows open the same activity with `page` extra. New settings rows go inside an existing `section(...)` or a new one mapped in `pageOf`.
* Built-in app routing: `AppRouting` (modes per slot: Lumen only / phone's own / both; pref `sys_<slot>`, `hide_sys_<slot>`). "Disable" in App Info removes an app from the launcher (pref set `removed_apps`) and `DisabledAppsActivity` is the "Restore Apps" page.
* Glass without Gaussian blur: `GlassDrawable` is now plain translucency with a user slider (`glass_a`). `ProgressiveBlurView` is the only blur and only at page top (`Ui.page`). Do not reintroduce stack blur, the phone lags.
* Status bar overlay `SystemUiOverlayService`: transparent over Lumen screens, black over other apps (Android 4.4 cannot make a system-error window transparent over other apps; this is a hard limit, do not promise otherwise). Island kinds, tap actions, pull-down curtain, network type label, notification icons beside the clock, flight/silent/vibrate/Bluetooth indicators.
* `LumenApp` lifecycle callbacks: hide the phone's status bar on every Lumen activity (re-hides when the system brings it back), and `finishChildren()` closes other Lumen screens on a Home press.
* Control Center (`NotificationCenterActivity`): configurable tiles (`OPT` list, pref `cc_off`, "+" button), tap to expand (connectivity card, slider card, media card), long-press opens the control's own settings, size slider (`cc_scale`), swipe left/right between Notifications and Control Center. Flight mode cannot be toggled on 4.4 for a normal app; the tile opens the system screen.
* Lock screen: swipe up slides the whole screen away, Face Unlock (`FaceUnlock`, `FaceEnrollActivity`: crude template matching, a photo can fool it, say so honestly), island animation during unlock.
* Fonts: `FontManager` (Apple style = Inter, Montserrat, phone's own; weights Regular/Medium/Semibold/Bold). Themes set `android:typeface=monospace` and `Typeface.MONOSPACE` is swapped. Oppo Sans is **missing**: the shell could not download it. Dave must supply the files into `assets/fonts/oppo_regular.ttf` (and medium, semibold, bold); `FontManager.available()` then lists it automatically.
* Each built-in app has its own `taskAffinity` and its own manifest icon (`res/drawable-nodpi/ic_app_*.png`), so apps stop sharing one task and one icon.

## 3. What Claude B did (builds 47 to 65), from the git log

(Written from commit messages and file stats; B should correct anything wrong.)

* Island rework, Status page (`StatusActivity`), music info, "read all notifications" including RemoteViews fallback, solid notification cards toggle (`Cfg.NOTIF_SOLID`), lock-screen music info, tighter status icons.
* Lumen Browser (`LumenBrowserActivity`, PWA-style home shortcuts, Google web apps), online Lumi AI with an on-device key (`LumenAI`, `LumiSettingsActivity`), `LumenEggActivity` easter egg (tap seven times on the Lumen OS card).
* Files app rewrite (trash, rename, sort/filter, zip, Wi-Fi transfer, settings): `FileManagerActivity`, `FileOps`, `FileTrash`, `FileTypes`, `FileHttpServer`, `FileTransferActivity`, `FileSettingsActivity`, `FileBar`, `FilePrefs`.
* Messages rewrite: new conversation list, thread, compose, default-SMS components, settings (`MsgStore`, `MsgData`, `MsgSender`, `MessageThreadActivity`, `ComposeSmsActivity`, `Sms*Receiver`, `MmsReceiver`, `MsgSettingsActivity`). The old online screen is kept as `CloudRoomActivity`.
* Phone: new screens, contact viewer, Lumen call screen overlay (`InCallOverlayService`, `PhoneStateReceiver`, `ContactViewerActivity`, `PhoneSettingsActivity`).
* Native Settings pages that replace the phone's Settings (`NativeSettingsActivity` opened from `SystemSettingsActivity`), account row, build number, badges, flat notifications, Clock app with alarms (`ClockActivity`, `ClockStore`, `AlarmReceiver`, `AlarmRingActivity`, `ClockSettingsActivity`).
* B removed the "Force Dark Mode" and "Glass blur" rows from `LauncherSettingsActivity` (consistent with A's blur removal).

## 4. Open items inherited from A (B may pick up any of these, tell A first)

* Oppo Sans font files missing (see above).
* Island: alarm countdown and a timer countdown activity (alarms only show as a status bar icon; timers only appear when another app posts an ongoing notification).
* Files app crash seen once before B's rewrite: cause was never identified, B's rewrite probably replaced it. If it reappears the crash dialog shows the trace.
* GitHub branch cleanup: Dave asked for `repair/main`, `fix/manifest-dupes` and `dev/ios27-pass` to be deleted. PR #2 is closed. Branch deletion is blocked from Claude sessions by the proxy, so Dave has to delete them in the GitHub UI.
* Face Unlock quality is limited by `android.media.FaceDetector` on API 19.

## 5. New work agreed with Dave (13 Dec): split by owner

### Claude A takes: **Android 17 mode** and **Lumen Games**

**Android 17 mode.** Today `Cfg.IOS` ("ios_mode") is a boolean: iOS mode on, or "stock" (the minimal classic look; Dave likes it, keep it exactly as it is). A will turn this into a three-way mode **without changing `Cfg.ios()`**:

* New pref `ui_mode` (0 = classic stock, 1 = iOS, 2 = Android 17). `Cfg.ios()` keeps returning true only for mode 1 (with migration from `ios_mode`), so the existing 60+ `ios` checks in `MainActivity`, `LockScreenActivity`, `IconLoader` stay valid and untouched. New `Cfg.a17()` returns true for mode 2.
* The A17 look is **Material 3 Expressive**: large rounded shapes (28dp groups, pill buttons), tonal surfaces, dynamic colour taken from the wallpaper, expressive switches and sliders, standard Android status bar (time left, icons right, no island), Pixel-style home ("At a glance" widget, bottom search bar, 4-column dock, drawer with search and fast scroller), Material lock screen, Quick Settings shade (tonal tiles, brightness slider) with grouped notifications, a Settings app with a search bar.
* To avoid writing every built-in app twice, A will make the shared helpers mode-aware: `Ui.page/group/row/switchRow/sliderRow/header`, `IosDialog`, `IosSwitch`, `IosSlider`, `FloatingTabBar`, `GlassDrawable`, `MsgUi`. When `Cfg.a17()` is true they draw the Material 3 version. **B: when you add screens, build them with these helpers and do not hard-code iOS colours, corner radii or fonts, then the A17 skin applies automatically.**
* New A17-only screens live in files prefixed `A17` (for example `A17Home`, `A17Lock`, `A17Shade`, `A17Settings`, `A17Theme`). The hooks into shared files are small and announced below.
* Google apps: Google's own APKs cannot be bundled (licence, and the Vivo has no guaranteed Google services). In A17 mode the Google row uses `GoogleServicesActivity` plus B's Lumen Browser web apps (Gmail, Maps, Drive, Photos, YouTube, Calendar, Docs) and launches the real Google app when it is installed. A will ask B if the browser has a stable "open this web app" entry point.

**Lumen Games (shows up in ALL modes, not only Android 17).** A new built-in app "Games" in the drawer, with: Word Cookies style (swipe letters on a wheel to fill a crossword), Word Connect, Tic Tac Toe (vs phone or two players), 2048, Snake, Sudoku, Minesweeper, Memory match and more later. Offline, no network, no ads, scores in SharedPreferences. Note the existing "Game Mode" in `MainActivity` (mark apps as games, purge memory before launch) is a different feature; the new app is called **Lumen Games** (`GamesActivity`, `Game*` classes) to avoid the clash.

### Claude B keeps: everything already in section 3 plus anything Dave gives you directly
Notifications and status bar behaviour, Phone, Messages, Files, Clock, Browser, Lumi, Native Settings, iOS-mode polish.

## 6. Rules so we never overwrite each other

1. **`git pull --rebase origin main` immediately before every push, and push right after.** Never force-push. Never rewrite `main`.
2. **One owner per file** (table below). If you must edit a file the other session owns, keep the change small, add a row to the claims table first, and pull/push in one go.
3. **Branches:** A works on `android17` and `games`, and merges to `main` only at checkpoints that build green. B uses its own branches (`phone`, `settings`, ...). Nobody pushes half-working code to `main` because Dave installs whatever the latest release is.
4. **The workflow file:** `.github/workflows/build-apk.yml` builds only on `main`. B has been adding "tmp build" and "Restore workflow" commit pairs to build branches. That creates noise and can leave the workflow broken. Proposal: one commit on `main` adds `'build/**'` to `on.push.branches`; after that anyone builds any branch by pushing to `build/<name>`. A will make that one commit unless B objects here.
5. **Build number honesty:** after every push, check `gh run list -R PixAura-co/Lumen-Launcher -L 3`. A red build on `main` must be fixed within the same session, not left for Dave to find.
6. **Always give Dave the link of the exact build** you finished (`v1.0-build<N>`) and the commit hash, so the other session can start from that exact point. Update the "last known good build" line below when you do.
7. Commit trailers each session already uses: `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>` and its own `Claude-Session:` URL, which also tells us who made a commit.
8. Honest limits, keep saying them to Dave: cannot remove the Vivo bar inside other apps, no real Face ID on 4.4, flight mode cannot be toggled by a normal app on 4.4, we cannot test on the device ourselves.
9. Dave's standing preferences: real line icons (SF-style), never emojis and no 3D icons; iOS-style sliders in iOS mode; floating inset rounded glassy sheets in iOS mode; no pink/rainbow gradients; no em dashes in text he will read; animations everywhere; he wants things finished, not discussed.

## 7. File ownership (current)

| Area | Owner | Files |
| --- | --- | --- |
| Android 17 skin and screens | A | `A17*`, `Ui`, `IosDialog`, `IosSwitch`, `IosSlider`, `FloatingTabBar`, `GlassDrawable`, `MsgCfg`/`MsgUi` visuals (visual layer only) |
| Lumen Games | A | `GamesActivity`, `Game*` |
| Mode plumbing | A | `Cfg` (`ui_mode`), small hooks in `MainActivity`, `LockScreenActivity`, `NotificationCenterActivity`, `SetupWizardActivity`, `LauncherSettingsActivity` (mode picker) |
| Home, drawer, widgets (iOS/classic) | shared, small edits only | `MainActivity`, `HomeWidgets`, `IconLoader`, `HomeStore` |
| Status bar overlay, island, notifications | B | `SystemUiOverlayService`, `LumenNotificationListener`, `StatusActivity` (A adds one A17 style switch at most) |
| Phone, Messages, Files, Clock, Browser, Lumi, Native Settings | B | all `Phone*`, `Msg*`, `Message*`, `File*`, `Clock*`, `LumenBrowserActivity`, `Lumi*`, `NativeSettingsActivity`, `SystemSettingsActivity` |
| Control Center / lock screen (iOS) | shared | `NotificationCenterActivity`, `LockScreenActivity` |
| CI, manifest | shared, announce first | `.github/workflows/*`, `AndroidManifest.xml` (add your own activities, do not reorder) |

## 8. Claims and status (edit this table; newest at the top)

| Date | Who | What | State |
| --- | --- | --- | --- |
| 13 Dec | B | Release numbering now 1, 2, 3... (Dave asked): tag `v<N>`, asset `LumenLauncher-kitkat.apk`, N = CI run number - 64, shown as "Lumen OS N" via `BuildInfo`. Link: `https://github.com/PixAura-co/Lumen-Launcher/releases/download/v<N>/LumenLauncher-kitkat.apk`. Also: Calculator rewrite done; next B: Gallery, Calendar, Lumen Music, Xplorer browser | in progress |
| 13 Dec | A | Creating `ui_mode` plumbing + `A17Theme` (colour system) + mode picker in Settings | starting |
| 13 Dec | A | Lumen Games hub + Tic Tac Toe, 2048, Word Connect first | starting |
| 13 Dec | A | `build/**` workflow trigger (one commit on main) | proposed |

**Last known good build:** v1.0-build65 (commit `4ac7ec0`, B). After that, builds are named by the new version scheme (see claims table). Next update of this line is the job of whoever pushes the next green build.
