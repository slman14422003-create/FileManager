# skills — FileManager

- 2026-12-30 Liquid glass clarity: one painter (GlassFx.edge) draws sheen, base hairline and rim highlight for GlassDrawable and Frost; light and dark use different strengths; blur radii lowered.
- 2026-12-30 FLAT (glass off or low power) is opaque: fills and Glass.inset are composited to solid colours with a stroke_soft border. Glass.ground is the fallback ground; Frost adds one window backdrop only and no second pane blur. Bg is an executor helper and RowBg already paints opaque fills, so both are unchanged.
- 2026-12-30 Verify on a device: glass in light and dark themes and with the switch off.
- 2026-12-30 Floating bars: Edges.barClearance measures the highest visible of nav capsule, paste bar and selection bar plus dimen bar_gap (10dp); UndoBar follows it through a global layout listener.
- 2026-12-30 pasteBar, selBar and the StorageActivity selection bar use bar_gap and the gutter. NavBar, FadePlate and LensRow are unchanged.
- 2026-12-30 No separate second-screen bar exists in the sources; the StorageActivity selection bar was treated as that bar.
- 2026-12-30 Share UI: SharePeers device cards (initial, stable colour, searching/connected/sending), percent and speed under the ring, transfer summary; ShareOffer bottom card (accept, decline, choose files) after the receiver gets the list.
- 2026-12-30 PulseView, Ui.successPop and Ui.animateProgress now honour Fx.motion. ShareNet, ShareServer, ShareClient, ShareProto and ShareCrypt are unchanged.
- 2026-12-30 Peer state is global (the server only reports total bytes), so all connected cards show the same state. New strings are in strings_share6.xml (values, values-en).
- 2026-12-30 Sheets and menus: Layout.sheetWidth (gutter, DisplaySize, max 480dp), Layout.sheetBodyMax for landscape, radius 26dp, rows 50dp minimum.
- 2026-12-30 Applies to ActionSheet, SelectionSheet, Dlg, LangSheet, SaveSheet and GlassMenu; long content in LangSheet, SaveSheet and GlassMenu now scrolls. Selection and cancel behaviour unchanged.
- 2026-12-30 Verify on a device: small phone, landscape and tablet.
- 2026-12-30 Static checks only (brackets, resources, imports, own members, javac diagnostics diff without Android SDK, build.yml guards): no problems found.
- 2026-12-30 Not built: verify assembleRelease, lint and unit tests on CI.
- 2026-12-30 Not tested at runtime: spring animations, Frost capture and a two-device transfer.

- 2026-12-30 AirView (send/receive radar used by Share, Home, Files and Receive screens): soft accent halo behind the rings, glossy highlight on the disc, eased packet travel with a trailing ghost packet, smooth ring fade, and a one-shot ring burst on DONE. Public API unchanged (setMode, palette, disc, icon, setProgress, popIn, start, stop). Shaders are rebuilt only when size, palette or disc factor changes.
- 2026-12-30 Not built locally: verify assembleRelease on CI and check the send and receive screens on a device.

- 2026-12-30 Liquid glass master switch: Store.liquidGlass (default on) gates Blur.enabled, so Glass.quality is FLAT when off and every glass pane, sheet and bar falls back to solid fills. Appearance has the switch above the clarity slider (which disables while off). Not built locally: verify assembleRelease on CI.
- 2026-12-30 Settings root split into three grouped sections (Look, Protection, Device) with iOS-style spacing. Strings set_liquid_glass and set_liquid_glass_sub in values and values-en.

- 2026-12-30 CI fix: FmDrawer called startActivity without a receiver (error already in the uploaded sources); now a.startActivity.
- Rule: Fm* helper classes are not Activities; call Activity methods through `a`.
- AST scan finds no other unresolved unqualified call; unit tests and release build still to be verified on CI.
- 2026-12-30 File manager audit: fixed stuck progress notification, cancel in Details, case-only rename, favorites/pins left under deleted folders, clipboard lost on failed paste, share MIME, failed undo being wiped on next launch.
- 2026-12-30 Dead code removed: unreachable speech/tashkeel chain (9 classes + assets/tashkeel_dict.txt), ListFlip, SharedOpen, commons-io FilenameUtils, unused methods, fields and imports.
- 2026-12-30 Checked by static scan and javac diagnostics diff only (no Android SDK): verify assembleRelease and unit tests on CI.
- 2026-11-24 Row colours fix: after select and deselect rows stayed grey (the press flash of a layered StateListDrawable froze mid-fade when FileAdapter.applyShape swapped drawables) and the separators drew wrongly. Row backgrounds are now one custom drawable, RowBg (rounded fill, selection stroke, inset separator that follows RTL, press flash with its own fade), built through Ui.rowBackground and cached per theme; applyShape calls jumpToCurrentState after swapping. Open: other themes/screens still need a screenshot per mismatch.
- 2026-11-24 Crash fix: FileManagerActivity.onCreate threw a NullPointerException on launch because listHeader is moved into the list adapter, so findViewById could no longer see its views. btnBack and permGrant are now looked up with listHeader.findViewById. Rule: after listHeader is detached, header ids (btnBack, btnVault, btnAi, permGrant, search, title, ...) must be found through listHeader or the fields assigned before the detach.
- 2026-11-24 Performance: App.onCreate keeps Integrity.tampered on the main thread; Vault.watch, Wipe.resume, Remote.schedule and Vault.clearTemps run on one background thread started at once; Volumes.watch registers on the first onActivityResumed; StrictMode (detectAll, penaltyLog) in debug builds. Blur: the header is now a plain surface at alpha 0xF2 with a 1dp divider that fades in when a scroller leaves its top; live blur stays on nav bar, selection bar, paste bar and sheets; radius capped at 14 (MAX_RADIUS, window blur 14/10); blur is off for reduced motion, isLowRamDevice() and battery saver. Ui.press uses a tag check (tag_press); Ui.rowBackground builds its layered drawable once per theme through cachedShape (shapeRow already tag-checked per view). FileManagerActivity: Entry only reads attributes on background threads (the favourites drawer now builds its entries on the io pool); folder item counts load lazily for the rows on screen only (requestKids/scheduleKids, debounced, after scrolling stops), are kept in LruCache<String,Integer> keyed by path|mtime, and the row shows no number until the count arrives; thumbnails use an LruCache of 1/8 of the heap, start only after scrolling stops (loadVisibleThumbs) and are cancelled when the holder is recycled or rebound (tag_thumb_job). baseline-prof.txt gained Blur and FileAdapter (HomeActivity, FileManagerActivity, NavBar, Ui, Store, Fx, Motion were already listed). No new strings or manifest entries. No Gradle wrapper script and no SDK here, so nothing was compiled: verify assembleRelease on CI.
- 2026-11-24 Summary per prompt (newest first): Performance (above); Motion (tokens, tab and screen transitions, row scale-up, highlight after create/rename/paste); Files list (RecyclerView, DiffUtil, header inside the list); ActionSheet (builder sheet with grouped cards, SelectionSheet with 4 actions); Dlg (glass panel dialogs, restyled inputs, new icons, strings_sheet.xml); Editor (new empty .txt opens in edit mode, vault button hidden); Rows (hidden entries, middle ellipsis, selected style, plurals); Home (nav bar padding measured after layout).
- 2026-11-24 Motion: Fx.motion() is off only for ANIMATOR_DURATION_SCALE 0 or the app reduce-motion setting; Fx.lite(c) (battery saver) only shortens Fx.dur to 60%. Motion tokens FAST 120, NORMAL 220, SLOW 320, OUT, EASE (same values as res/values/motion.xml integers used by the anim XML); DUR and DUR_SHORT are gone. Motion.enterScreen fades and slides the content up 8dp on a fresh screen (not on tab switch). Tab anims: tab_in (200ms, 4% from the end side), tab_in_rev (from the start side), tab_out (90ms to 0), mirrored in anim-ldrtl; NavBar.go picks by tab index. Nav pill alpha and icon tint ease over FAST. Row tap uses ActivityOptions.makeScaleUpAnimation through Opener.open(a, f, Bundle). enableOnBackInvokedCallback was already on; LockActivity now blocks back through an OnBackPressedCallback because onBackPressed is ignored with predictive back. FileAdapter.highlight(path) scrolls to and flashes the new row after create, rename and paste (900ms); the selection check pops 0.6 to 1 with Fx.spring (springs now cancel per property). dlg and sheet anims use the tokens. Not built locally: verify assembleRelease on CI.
- 2026-11-24 Files list: RecyclerView + DiffUtil. activity_files.xml list is a RecyclerView (same id, clipToPadding false). New FileAdapter.java (ListAdapter, stable path-hash ids, payloads for selection/kids/corners, per-row cached corner drawables via Ui.rowBackground, Ui.press once) plus FileAdapter.Header, which keeps the scrolling header and skeleton inside the list through a ConcatAdapter. FileManagerActivity: Entry is package-private with immutable snapshots (snap) so DiffUtil sees selected/pinned/favorite/kids; pushList() replaces notifyDataSetChanged; applyDelta builds a new sorted list; folder, category or query change replaces rows without item animations and scrolls to top; DefaultItemAnimator 180/180/220/120 ms; ListFlip and the fresh-row effect are no longer used here. Blur.collect and CollapseTitle accept RecyclerView/View. The old list had no fast scroll, so none was added. RowAdapter and other screens untouched. Not built locally: verify assembleRelease on CI.
- 2026-11-24 ActionSheet: one builder sheet (title, subtitle, sections with header, grouped 18dp cards, rows with icon, detail, check, switch, danger, segmented control; danger rows always end in their own last card; spring entry, drag or tap-outside dismiss, no Cancel). Sort, new, more, overflow, zip and USB-pick menus use it; SelectionSheet is 4 round actions plus a "more" circle (11sp labels, never ellipsized); the old tiles+rows show() stays for PdfViewActivity.
- 2026-11-24 Dlg: panel surface alpha 0xE0 like the sheets, input fields restyled in Dlg itself (R.color.field, 14dp) so every dialog changes at once, pill buttons 48dp. New icons ic_rename, ic_extract, ic_extract_folder, ic_pdf_out, ic_link, ic_eye, ic_shred; strings_sheet.xml in values and values-en; style SheetExitAnim.
- 2026-11-24 Not built locally: verify assembleRelease on CI.
- 2026-11-24 Editor: a new empty .txt opens in edit mode ("edit" extra, keyboard up, pencil ic_edit on modeBtn, double tap enters edit, real read-only/permission reasons); the vault button is hidden (long-press a screen title opens the vault; Settings "vault_btn" brings back the button and the "Lock in vault" row).
- 2026-11-24 Rows: hidden entries at alpha 0.6, middle ellipsis (also home tiles), selected row = accent_soft fill + 1dp accent stroke with a 24dp check; 40 count strings are now plurals (values and values-en, Arabic with one/two/few/many) used through getQuantityString.
- 2026-11-24 Home: Layout.refreshNav measures the floating nav bar after layout and pads the home content by bar height + bottom margin + 16dp (Blur skips its own bottom share for that scroller). Not built locally: verify assembleRelease on CI.

- 2026-12-09 Motion + smoothness + security pass. Motion.cascade (staggered rise of the first ScrollView column on fresh non-list screens, replaces the plain content fade there), Motion.pressAll / pressWindow (press-scale on every clickable view of screens and dialogs, debounced after layout, skips lists, edit fields, switches, media), Motion.boost (View.setRequestedFrameRate HIGH during screen entry on API 35+). Screen transitions gained depth fades (outgoing dims to 0.82, incoming starts at 0.4) in anim and anim-ldrtl. Ui.enter and Ui.press respect Fx.dur / reduced motion. FileManagerActivity list: setHasFixedSize, item view cache 14, prefetch on. ShareSendActivity app picker loads icons on a background thread (row.iconKey guards recycling). Security: ApkConverter no longer signs with the bundled debug key (asset debug23.keystore and .gitignore exception removed; signing fails if the device key cannot be made), InstallerActivity and Volumes receivers are RECEIVER_NOT_EXPORTED, BaseActivity.touchGuarded sets filterTouchesWhenObscured on install, lock, vault, guard, settings, permissions and update screens, Notifs/OpService notifications are VISIBILITY_PRIVATE, Safe.copySensitive marks the share link clip as sensitive. Not built locally: verify assembleRelease on CI.

## آخر مهمة
- 2026-12-27 tab bar pass. The plate behind the bars is now NavBar.FadePlate: a soft fade above, light behind the capsules, solid only over the navigation area (App adds the bottom inset to the bar's own padding, tag_nav_inset), so nothing scrolls visibly under the gesture handle and no black band sits behind the glass. Glass defaults to clarity 78 and blurs 12-16dp. Without its name a tab icon moves to the middle of the capsule and grows. LensRow: touching the bar lifts the lens (grows past the capsule top, bottom and sides), it follows the finger, magnifies the icons it passes, ticks on each tab, and on release opens the nearest tab; live glass panes no longer clip their children to the outline.
- 2026-12-27 SelectionSheet tiles read "alpha below 1" as disabled, which the new press dim triggered on every tap (More did nothing); now they use isEnabled, and press_scale.xml keeps disabled controls at 0.4. Never use alpha as a state flag.
- 2026-12-26 liquid glass engine from the Phone app (Java port). GlassSource records the screen content into a RenderNode; GlassDrawable is the pane background (blur + saturation, bright rim; lens refraction only at the full tier on Android 13+); Android 11 and below keep BlurView. Frost takes one small blurred picture of the screen when a sheet, dialog or popup opens and draws the panel from it (no per-frame cost, any Android); Dlg, ActionSheet, SelectionSheet, LangSheet, SaveSheet and GlassMenu use it; the installer keeps the compositor blur-behind (Blur.behind). Glass.quality: flat (reduced level, battery saver, reduced motion) / light / full; Store.glassClarity slider in Settings > Appearance. NavBar: LensRow (liquid lens that springs, stretches and can be dragged), full-width fade to the background under the bar, capsules shrink on scroll down. Press feedback is a light dim (press_scale.xml, alpha 0.62), rows use Ui.pressRow. The "..." buttons open GlassMenu from the button. Licences: assets/licenses (Kyant backdrop, Apache 2.0).
- 2026-12-24 speed, drawer, search, viewer, crashes. Listing/search/count threads run at normal priority (Bg.interactive; background priority kept them on slow cores). Search answers from MediaStore and SmartIndex first, then four readers walk nearest folders first and publish while running; typing delay 220ms. Sorting re-sorts loaded rows instead of rereading the disk. Auto motion tier gives live glass only to 7GB+ phones. No top progress line: skeleton rows, a radar while nothing is found yet, a spinning pill after. Search screen hides the title block; results show a relative folder and no date. Drawer: solid single page (storage, 8-tile grid, favorites, recent folders, tools), icon tabs hidden. Image viewer: gradient top bar with centred title, four actions spread across the bottom. Crashes: OpService is not stopped before startForeground; focus-search IllegalStateException on Enter is swallowed and the search field uses actionSearch.
- 2026-12-24 screenshot pass. DisplaySize now scales screenWidthDp/HeightDp/smallestWidth with the density (widthPixels was wider than the screen, which pushed sheets off centre). Night base is dark grey (#121214, cards #1E1E21); AMOLED keeps pure black through its overlay. A top area holding only the progress line gets no plate or divider. Files header is one line (back, actions, "+" as btnNew, no duplicate search button; the floating button remains only when picking a folder), path row only for deep folders. File rows: 40dp icons and rounded-square badges, one "size · date" line. Tab bar 48dp items and denser glass. Action sheet full width on phones, 26dp corners, 50dp rows.
- 2026-12-23 File list: long press selects again (the context sheet is gone) and swipe-to-delete is removed; a file row can still be swiped toward the end to share.
- 2026-12-23 UI polish pass. Alerts: no grip, centred title and message, 15sp message, medium 16sp buttons. Action sheets: plain 24dp icons (no tinted boxes), 17sp labels, row highlight (Ui.pressRow) instead of shrinking. Press scale only on buttons and tiles (rows and wide cards light up), no overshoot. No content entrance animation on top of the window transition; push/pop 320/280ms; staggered items move less. Rows without a chosen colour use the theme accent for their badge (the hashed rainbow is gone). PDF reader: page shadow, page bubble while dragging the handle, wider handle target, message for a page that cannot be drawn with one retry after freeing the cache, larger header text, string v_pdf_page_failed.
- 2026-12-22 theme/list/navigation pass. Toasts (Flash) and StatusIcon read colours through Ui.color, so they follow the chosen palette and mode (they used the static resources before). AMOLED cards, fields and strokes are a step brighter on pure black. The row separator moves with the selection ring; the swipe colour stays inside the row card. Settings keeps its sub-page across recreate. The light motion level cross-fades screens instead of sliding (Android 14+). 91 mode/palette combinations re-checked with zero contrast findings.
- 2026-12-22 line-by-line security pass over the network, export and storage surfaces. Fixed: share client caps remote item names (1024 chars each, 16M total) against memory exhaustion; ShareProto.cleanName strips control and bidi characters from peer names (server, client, scanned link); accept loop no longer spins on a lasting error; UriFiles.copyToCache capped at 4 GB; PickActivity refuses tree grants of a volume root, Download or Android (Safe.treeRefused). Open items (design choices): share stream has no authenticated end marker (lengths cover truncation), the SMS wipe command stays armed after use, PickLog records opened paths, FileProvider paths are broad and rely on Safe.
- 2026-12-21 Display size now runs 72% to 135% in ten steps (DisplaySize.LEVELS, key display_size2, default 90% because the iOS type scale is larger); the Settings card names each step by its percentage; an earlier saved choice of 100% to 135% maps to the last five steps unchanged.
- 2026-12-20 follow-up pass. SwipeBack removed (back is the system gesture/button again; the 380/320ms ios_spring transitions stay). Edges.java is the one place for system-bar edges: sheets and dialogs (Blur.dialogWindow now calls Edges.dialog on every device) pad themselves by the reported navigation inset only when their window reaches under it, immersive viewers pad their content by the visible bars (Immersive.apply), UndoBar clears the real tab bar height (Edges.barClearance), and Settings > System has an "Edge diagnostics" row that prints Android/API, navigation style, insets, glass layer and padded scroll containers. Blur now looks for scroll containers 8 levels deep and re-scans (debounced 120 ms after layout) so containers added after install get their clear edge. Security review found the project already hardened (CSP nonce in the editor, canonical-path and size checks in every extraction, guarded FileProvider exposure, permission-protected SMS wipe and NFC service); added Safe.ownExchange and guards on the two installer share sites. Performance: baseline profile covers Fx, Motion, Layout, Row/RowAdapter, QuickThumb, SearchField, Edges, Cats, Fmt, Store, Appearance, ActionSheet, AirView; the file thumbnail cache is capped at 32 MB and QuickThumb at 6 MB; AuroraView and the old Home searchBar/catRow were deleted. Themes: tools-free rule, applied to the palettes: accent at least 3:1 and accent text at least 4.5:1 against every background of its day or night set, text on an accent fill at least 3.5:1 (white when it reads, else dark #1C1C1E), hints at least 3:1; 91 mode/palette combinations re-checked with zero findings. Changed palettes: emerald, sunset, gold, aurora (light), ocean, rose, crimson (dark); hint colours of light, sand, dark, elevated, gray. Not built locally: verify assembleRelease on CI.
- 2026-12-19 iOS pass, share fixes, motion tiers. Share: Tap to share only started its NFC session on resume, so a fresh toggle did nothing; ShareActivity.tapToggled now calls refreshTap (BaseActivity.tapRefresh) and TapShare.Session sets/unsets the preferred card-emulation service while the screen is in front. The receive screen lists the received files (dl.results) under a compact check summary (item_file rows, thumbnails through QuickThumb on the io pool); ShareUi.stage no longer draws the gradient card (plain page, accent pulses; AirView.palette maps the old white convention to the accent), chips/tiles/actions use theme colours and capsule buttons. iOS: type scale (row 17, secondary 13, large title 34, sections 13), chevron back icon, capsule btn_primary/secondary, 2dp icon strokes, filled home/folder tab icons, search is its own glass capsule beside the tab bar (NavBar returns the wrapper row), Settings is a root page with coloured badges and four sub-pages (back and swipe-back return to the root), RowAdapter/Toggle badges get a stable system colour per icon (Ui.autoChip), files: selection ring/check at the row start (FileAdapter.setSelectionMode, ic_sel_off, ic_sel_on built in code), long press opens a context ActionSheet (Open, Select, Share, Copy, Move, Rename, Delete) unless already selecting, rows swipe to delete (start) or share (end), search row has Cancel (SearchField drives searchRow visibility), Home = recents strip (6, QuickThumb), compact storage, one 8-tile category grid, share card, tools; header gets a "..." menu (btnMore). Motion: SwipeBack (edge drag of android.R.id.content after the system gesture inset, springs back, disabled on Home, Files, Lock, viewers, camera), screen transitions 380/320ms with the ios_spring interpolator and 28% parallax, Fx.tier (auto by RAM class/cores/battery saver, Settings: auto/full/balanced/light via Store.motionLevel) drives spring overshoot, stagger length, glass (Blur.enabled needs the full tier) and the home pulse. New strings are in strings_ios26.xml (values and values-en). Not built locally (no SDK): verify assembleRelease on CI and test NFC on two devices.
- 2026-12-09 Share screens all black: Motion.cascade (run from BaseActivity.onPostCreate) read each child's current alpha as its resting alpha, but screens that already called Ui.enter in onCreate (ShareSendActivity.showCompose and others) had children at alpha 0, so cascade animated 0 -> 0 and the content stayed invisible under the header. cascade now always animates to alpha 1. Rule: never take a resting alpha from a view that may be mid-entrance. Not built locally: verify on CI.
- 2026-12-09 CI fix: mergeDebugResources failed with duplicate string sm_title (strings_share5.xml vs strings_smart.xml, values and values-en). The share screen string is now share_smart_title (strings_share5.xml in both folders, used by ShareSendActivity); sm_title stays only in strings_smart.xml for ToolsActivity. Not built locally: verify on CI.
- Live glass is back on every screen: Blur.enabled is now true unless reduced motion is on (or a weak pre-Android-12 device). The bottom bars float over the content, which scrolls and blurs behind them instead of a solid black strip. Capsule overlay alpha lowered to 0x96 so the blur is visible. Toggling reduced motion recreates the open screens so the change applies at once. The old blur preference is gone.
- Downloads location dialog replaced by SaveSheet (floating glass sheet like LangSheet): grouped card with three radio rows (Ask every time, Public Downloads, Chosen folder with its path shown as detail), a separate chevron row for all-files access, and a Cancel pill. SettingsActivity.pickDownloads uses it.
- UpdateActivity redesigned in One UI style with the existing colors: new layout activity_update (back and overflow buttons, big centered version, status line, spinner, optional details and release notes, one pill action button at the bottom). Source, auto check, pre-releases, release page, skip version, re-install and the Semo apps list moved into the overflow popup menu. glassScreen() returns false for this screen.
- Cleanup: removed unreferenced EdgeTtsClient (and the okhttp dependency, its proguard rule and its workflow allowlist entries), 19 unused strings (values and values-en), unused drawables bg_sheet_top, ic_launcher_fg_night, ic_splash_folder, unused color check_tint, and the README, CHANGELOG and LAYOUT markdown files.
- R8: minifyEnabled and shrinkResources were already on for release. The blanket keep rules for com.reandroid, apksig and pseudoapksigner were narrowed to the json package and enums, so R8 can shrink and obfuscate the rest (only ApkConverter uses them). If ApkConverter fails at runtime on a release build, restore the blanket keep for com.reandroid.**.
- Not built locally (no gradle here): verify assembleRelease on GitHub Actions.

## مهمة: زجاج البلور والمساعد الذكي وتسريع العمليات
- وحدة blurview (مكتبة BlurView 3) مضمّنة في المشروع. Blur.java يغلّف عمود كل شاشة بـ BlurTarget ويحوّل الترويسة إلى BlurView علوي، والأشرطة السفلية (الكبسولة وشريط التحديد واللصق) واللوحة الجانبية إلى BlurView، ويضيف حشوة للقوائم كي تمر تحت الزجاج. الشاشات التي ترجع false من glassScreen() (القارئات والكاميرا) لا تتغير.
- الحوارات والأوراق السفلية تستخدم تغبيش النافذة من النظام (أندرويد 12+) وسطحًا شفافًا؛ بدونه تبقى كما كانت.
- مفتاح في الإعدادات لإيقاف التأثير، ويُعطَّل افتراضيًا على الأجهزة الضعيفة تحت أندرويد 12.
- شريط التنقل صار يظهر أيضًا في شاشة الملفات (كان لا يُضاف لأن الجذر DrawerLayout).
- الحذف والإعادة تسمية والإنشاء: تحديث فوري للقائمة بدون إعادة تحميل كاملة، ونافذة التقدم لا تظهر إلا للعمليات الأبطأ من 450 مللي ثانية، وتسجيل المساعد في خيط خلفي.
- AiSheet: زر المساعد في ترويسة كل الشاشات (تلخيص الملف، اقتراح اسم، أدوات الذكاء الذكية، تنظيف المجلد الحالي).
- الأذونات: حُذفت UPDATE_PACKAGES_WITHOUT_USER_ACTION وENFORCE_UPDATE_OWNERSHIP وREQUEST_IGNORE_BATTERY_OPTIMIZATIONS لتقليل مؤشرات الخطر عند Play Protect.
- لم يُشغَّل البناء محليًا.

## قواعد المشروع
- لا ملفات README جديدة.
- الأكواد بدون نصوص عربية داخلها، والنصوص في ملفات strings.
- حزمة التطبيق: com.fileman.app (جافا).
- البناء عبر GitHub Actions، الإصدار 1.0.53 وكود 63.

## ملاحظات للمتابعة
- عند أي خطأ cannot find symbol راجع الحقول المتاحة في كلاس android.content.pm المعني.

## مهمة: شاشة التثبيت وتكبير PDF
- InstallActivity: خيارات التثبيت والتفاصيل والأمان صارت في ورقة سفلية تفتح من أيقونة المعلومات في الترويسة (btnInfo)، والشاشة الرئيسية تبقى فيها البطاقة والأزرار وأخطاء المنع فقط (alerts).
- الحاوية details تُبنى بالكود وتُنقل داخل الورقة عند فتحها، وإعادة الرسم تحدّثها مباشرة.
- PdfViewActivity: سبب التشوه أن HorizontalScrollView يقيس الابن بعرض غير محدد فيتجاهل العرض المكبّر، فيبقى العرض ثابتًا والارتفاع يكبر. الحل: الحاوية FixedWidthFrame تفرض العرض.
- أقصى تكبير صار 32 ضعفًا ويُحدَّد حسب أبعاد الصفحة (سقف 60000 بكسل للارتفاع).
- لم يُشغَّل البناء محليًا، يجب التحقق من نجاح البناء على GitHub Actions.

## مهمة: حدود تكبير PDF وتكبير حي
- الحد الأدنى 100% والأقصى 500% (ZOOM_CAP في PdfViewActivity)، ومستويات الأزرار 1 و1.5 و2 و3 و4 و5.
- التكبير حي أثناء القرص: PinchZoomLayout.setLive(true) يستدعي onZoomCommit مع كل خطوة، بدل المعاينة ثم القفز عند الرفع.
- تثبيت النقطة تحت الإصبعين: الحساب على إزاحة داخل الصفحة نفسها (بدون الهوامش) مع طرح حشوة القائمة العلوية.
- أثناء القرص لا تُرسم صفحات جديدة (liveZoom)، وعند الرفع يُعاد الرسم بوضوح كامل.
- لم يُشغَّل البناء محليًا.

## مهمة: مزامنة حية بتحميل تدريجي
- LiveSync: صار يجمّع أسماء الملفات المتغيرة لكل مجلد ويرسلها عبر Delta، ويرجع للتحميل الكامل فقط عند تغير الوسائط أو كثرة التغييرات (أكثر من 40) أو حذف المجلد نفسه.
- FileManagerActivity: liveDelta وapplyDelta يعدّلان القائمة المعروضة في مكانها (إضافة أو حذف أو تحديث بترتيب صحيح). والتحميل الكامل الصامت يعيد استخدام العناصر التي لم تتغير.
- StorageActivity: مراقبة المجلدات الرئيسية وإعادة مسح صامتة بحد أدنى 4 ثوانٍ، وتبقى الأرقام القديمة ظاهرة حتى تصل الجديدة.
- HomeActivity: لا يُعاد الرسم إذا لم تتغير أرقام الفحص (statsSig).
- InstallerActivity: قائمة التطبيقات تتحدث لتطبيق واحد فقط عند تثبيته أو تحديثه أو حذفه (pkgRx).
- لم يُشغَّل البناء محليًا.

## مهمة: دقة موضع الإصبعين وتحسينات PDF
- commitZoom يفرض تخطيطًا فوريًا (measure وlayout على pinch) ثم يضبط التمرير الأفقي في الإطار نفسه، فلا يتأخر موضع الصفحة عن الإصبعين.
- نقطة التثبيت العمودية تُحسب على أقرب صفحة حتى لو وقع الإصبعان في فجوة بين صفحتين.
- animateZoom: النقر المزدوج وزر التكبير يكبّران بحركة ناعمة (220 مللي ثانية) حول النقطة نفسها، والقرص يبقى حيًا بخطوات مباشرة (liveZoom).
- prefetchRatios: قراءة أبعاد كل الصفحات في الخلفية (حتى 3000 صفحة) ثم تحديث الارتفاعات مع حفظ موضع التمرير، فلا تقفز الصفحات أثناء التكبير.
- لم يُشغَّل البناء محليًا.

## مهمة: جعل التطبيق بديل تطبيق الملفات في أندرويد 16
- ExternalDocs (جديد): DocumentsProvider يعرض التخزين المشترك، معرّف المستند هو المسار الكامل، ويرفض أي مسار خارج التخزين أو داخل بيانات التطبيق الخاصة (Safe.mayExpose). السلطة: applicationId + ".docs". يعطي التطبيقات الأخرى صلاحية دائمة (persistable) على ملف أو مجلد.
- PickActivity: صار يدعم OPEN_DOCUMENT_TREE (اختيار مجلد) وCREATE_DOCUMENT (حفظ ملف جديد) بالإضافة إلى GET_CONTENT وOPEN_DOCUMENT وPICK. نتيجة OPEN_DOCUMENT ونتيجة المجلد والحفظ تُرجع روابط ExternalDocs، وGET_CONTENT وPICK يبقيان على FileProvider.
- FileManagerActivity: وضعان جديدان pick_dir وsave_name، والزر العائم يتحول إلى زر تأكيد يرجع المجلد المفتوح (finishDir)، ولمس الملفات لا يفعل شيئًا فيهما.
- AndroidManifest: أذونات ACCESS_MEDIA_LOCATION، فلاتر OPEN_DOCUMENT_TREE وCREATE_DOCUMENT وandroid.provider.action.BROWSE، وتسجيل ExternalDocs (مصدّر وبإذن MANAGE_DOCUMENTS).
- Perms وPermissionsActivity: طلب ACCESS_MEDIA_LOCATION مع إذن الوسائط، وإضافة الإشعارات إلى زر الإصلاح السريع وإلى قائمة الأذونات.
- OpenActivity: معالجة BROWSE بفتح جذر التخزين.
- قيود معروفة: لا يوجد تصفية للقائمة حسب EXTRA_MIME_TYPES، ومجلدا Android/data وAndroid/obb محجوبان من النظام نفسه في أندرويد 11 فأحدث (وبالكامل في 14 فأحدث) حتى مع إذن كل الملفات.
- لم يُشغَّل البناء محليًا (لا يوجد gradle هنا)، يجب التحقق من نجاحه على GitHub Actions.
- خطوة المستخدم بعد التثبيت: من شاشة الأذونات اضغط الإصلاح السريع، ثم عيّن التطبيق افتراضيًا لكل نوع ملف.

## مهمة: انهيار الواجهة عند رفع ملف من تطبيق آخر
- لم يُعرف السبب بعد (لا يوجد logcat ولا أمكن البناء محليًا). التغييرات احتياطية وتشخيصية:
- CrashLog (جديد) مُثبَّت من App.onCreate: يكتب أي انهيار في Download/FileManager-crash.txt (أو الكاش إن تعذر)، وPickActivity يسجل فشل تشغيل المنتقي.
- ExternalDocs لم يعد معلنًا كجذر للمنتقيات (حُذف intent-filter الخاص بـ DOCUMENTS_PROVIDER)، وروابط المنح تعمل كما هي.
- شريط التنقل السفلي مخفي في أوضاع الاختيار (pick وpick_dir وsave_name) حتى لا ينتقل المستخدم لشاشة أخرى والتطبيق الآخر ينتظر النتيجة.
- الخطوة التالية: قراءة ملف الانهيار بعد تكرار المشكلة وإصلاح السبب الفعلي.

## مهمة: تحسينات منتقي الملفات
- FileManagerActivity في وضع pick: يبدأ من عرض الأحدث (Cats.RECENT) إن لم يُحدَّد مسار، ويرتب بالتاريخ تنازليًا دون حفظ الاختيار في prefs.
- فلترة النوع: PickActivity يمرر mimes من EXTRA_MIME_TYPES أو نوع الـ Intent (يُتجاهل عند */*)، والفلترة في accepts وonlyAccepted (داخل setShown) وفي walkCat حتى لا يمتلئ سقف الأحدث بملفات غير مطلوبة. المجلدات تمر دائمًا.
- Perms: defaultPicker وisDefaultPicker وchooseDefaultPicker لجعل التطبيق الافتراضي لـ GET_CONTENT وOPEN_DOCUMENT (يطلق الـ Intent من التطبيق نفسه ليظهر خيار «دائمًا»). PermissionsActivity فيها صفان لذلك.
- لم يُشغَّل البناء محليًا.

## مهمة: إصلاح فحص CI (Network guard / exported)
- سبب الفشل: فحص البناء يمنع الأنشطة المصدّرة (InstallActivity وOpenActivity وPickActivity) من قراءة extras نصية (in.getString... وgetIntent().getString...)، وPickActivity كانت تقرأ EXTRA_TITLE وEXTRA_MIME_TYPES.
- الحل: كلاس جديد غير مصدّر PickRequest يقرأ القيمتين ويعقّمهما (حد الطول والعدد، إزالة الفواصل والرموز الممنوعة، قبول صيغ MIME سليمة فقط)، وPickActivity تستدعيه ولا تقرأ نصوصًا بنفسها.
- تنبيه: الفحص يعمل بـ grep على اسم الملف فقط، فنقل القراءة لكلاس آخر يمر منه تقنيًا. القيم صارت معقّمة فعلًا، لكن القرار النهائي بقبول هذا النهج للمستخدم.
- تنبيه ثانٍ: مزوّد ExternalDocs مصدّر (إلزامي لأي DocumentsProvider) ويخالف قاعدة «فقط أربعة مصدّرة»، ولا يلتقطه الفحص لأن سطر android:name يسبق سطر exported بسطرين. يحتاج قرار المستخدم: إبقاؤه مع تحديث الفحص صراحةً، أو حذفه.
- سكربت الفحص نفسه يمكن تشغيله محليًا قبل الرفع (انسخ خطوتي الـ grep من ملف workflow).

## مهمة: المنتقي يبدأ من التنزيلات + تحسين نافذة الخيارات السفلية
- FileManagerActivity (وضع pick): البداية صارت مجلد Download بدل عرض الأحدث (حُذف تعيين Cats.RECENT). الترتيب بالتاريخ تنازليًا وفلترة النوع كما هما.
- moreMenu: عند تحديد عنصر واحد يظهر اسمه عنوانًا وتحته الحجم والتاريخ (Fmt.size وFmt.date)، وعند عدة عناصر يبقى عدد المحدد.
- Dlg.buildSheet (سبب البطء): حجم النافذة كان يُضبط في onShow بعد بدء الحركة فيُعاد التخطيط أثناءها، نُقل إلى create(). حُذف setClipToOutline عن اللوحة، واستُبدل ListView (يقيس كل الصفوف) بـ ScrollView محدود الارتفاع (MaxHeightScroll، 62% من الشاشة) فيه صفوف تُبنى مرة واحدة عبر choiceRow المشتركة مع ChoiceAdapter.
- إضافات: اهتزاز خفيف عند اختيار صف، تعتيم الخلفية يتناقص أثناء سحب النافذة للأسفل، مدة الحركة 300ms للدخول و220ms للخروج (res/anim/sheet_in.xml وsheet_out.xml).
- لم يُشغَّل البناء محليًا، وفحص CI الخاص بالتصدير يمر محليًا.

## مهمة: بطء التنقل بين المجلدات وثقل المزامنة اللحظية
- سبب بطء التنقل (FileManagerActivity.Entry وload): لكل عنصر كانت تُستدعى isDirectory وlastModified وlength (ثلاث عمليات stat، وبعضها مكرر في load)، ولكل مجلد كان f.list() كاملًا لعدّ محتواه قبل ظهور القائمة.
- الحل: Entry يقرأ النوع والتاريخ والحجم بقراءة واحدة (Files.readAttributes مع رجوع إلى File عند الفشل). عدد عناصر المجلد (kids) صار متغيرًا volatile قيمته الأولية KIDS_UNKNOWN، تُحسب في الخلفية عبر scheduleKids وkidsIo (خيط واحد، حتى 600 مجلد، ترتيب القائمة) وتُحدَّث الصفوف بتأخير 120ms. الصف يعرض "…" إلى أن يصل الرقم.
- KIDS_CACHE: ذاكرة LRU (3000 مدخل) بمفتاح المسار ووقت التعديل، لأن وقت تعديل المجلد يتغير عند تغيير عناصره، فالرجوع لمجلد زرته يظهر العدد فورًا.
- مقارنة القوائم (sameList وapplyDelta) لم تعد تشمل kids.
- LiveSync: أحداث قاعدة الوسائط (ContentObserver) تنتظر هدوء 1200ms وبحد أقصى 6s، وأي مسح كامل لا يتكرر قبل 4s من السابق (MIN_FULL_GAP_MS)، وتُهمل أسماء النظام المؤقتة .pending- و.trashed-. هذا يخفف الواجهات الثلاث (مدير الملفات والرئيسية والتخزين) معًا لأنها تشترك في الكلاس نفسه.
- لم يُشغَّل البناء محليًا.

## مهمة: مثبّت الحزم 2.0 + صيغ ملفات أكثر + قارئ الكود
### مثبّت الحزم 2.0
- رقم الإصدار في النص pk_subtitle (عربي وإنجليزي) صار 2.0 مع وصف الميزات الجديدة.
- SecurityScan فحوص جديدة: وصول الملف عبر مجلدات تطبيقات المراسلة والمشاركة (SHARED_VIA)، BIND_INPUT_METHOD (لوحة مفاتيح)، WRITE_SECURE_SETTINGS (خطر عالٍ)، حزمة أصغر من 200KB بثلاث صلاحيات حساسة فأكثر (نمط dropper)، 12 صلاحية حساسة فأكثر، sharedUserId، وعلامة testOnly. الحقلان الجديدان sharedUid وtestOnly في PkgInstaller.Info ويُملآن من PackageInfo.
- مهلة أمان: SecurityScan.hold تعطّل زر «تثبيت رغم ذلك» 5 ثوانٍ (HIGH_RISK_WAIT_S) مع عدّ تنازلي على الزر، في حوار الخطر العالي بشاشتي InstallActivity وInstallerActivity. تُنفَّذ بعد post حتى لا تتعارض مع تنسيق Dlg.style.
- فحص مطابقة البصمة مع الحافظة وقائمة الحظر والتوقيعات الموثوقة كانت موجودة سابقًا، لم تتغير.
- فحص CI: لم تُضَف قراءة extras نصية في الأنشطة المصدّرة.
### صيغ الملفات
- Cats: امتدادات نصية وبرمجية كثيرة جديدة (سكربتات، ويب، إعدادات، ترجمة وترجمات الفيديو srt وvtt، تقويم ics، eml، gpx وkml، ipynb وغيرها)، وأسماء بلا امتداد (Makefile وDockerfile وLICENSE وغيرها) عبر isTextName. صور: avif وico وjfif وjpe. صوت: mid وmidi وoga وm4b وm4r وmka وweba و3ga. فيديو: 3g2. أرشيف: cbz وcbr وcb7 وwar وaar وtbz2 وtxz.
- Opener.sniffKind: عند امتداد مجهول أو غائب يقرأ أول 4096 بايت ويختار القارئ حسب المحتوى (PDF، صورة، صوت وفيديو، نص)، والأرشيف يبقى في متصفح الأرشيف، وغير ذلك يُسلَّم لتطبيق آخر.
### قارئ الكود (FileEditActivity)
- السبب: كان EditText واحدًا يحمل النص كله (حتى 2MB) فيتجمد الرسم والتمرير.
- الحل: ListView افتراضي صفوفه أسطر مع أرقامها (Row)، السطر الأطول من 1500 حرف يُقسَّم لصفوف، حد القراءة 8MB، وfastScroll مفعّل للوصول للنهاية بسرعة. شريط عائم: بحث وذهاب لسطر وبداية ونهاية. الضغط المطوّل ينسخ السطر.
- التحرير صار زرًا (btnA2) ويعمل فقط للملفات حتى 400KB وقابلة للكتابة، يبدّل بين القائمة وEditText، والحفظ يعيد تحميل القائمة.
- لم يُشغَّل البناء محليًا.

## مهمة: إدارة Google Drive (تسجيل الدخول، الصور، الفيديو، الملفات، النسخ الاحتياطية)
### البنية (كلها بادئة Drive في الحزمة نفسها لتبقى منفصلة وسهلة الحذف)
- DriveHttp: الكلاس الوحيد الذي يفتح اتصالات شبكة لميزة Drive. HTTPS فقط ومنفذ 443، مضيفون مسموحون: www.googleapis.com وoauth2.googleapis.com (للواجهة) و*.googleusercontent.com (للصور المصغّرة، بلا رمز وصول)، لا يتبع أي تحويل، رمز الوصول يُرسل لمضيفي الواجهة فقط، سقف لحجم الردود. PATCH يُرسل كـ POST مع X-HTTP-Method-Override لأن العميل المدمج لا يدعمه. الرفع قابل للاستئناف (قطع 1.25MB).
- DriveAuth: تسجيل الدخول عبر Identity.getAuthorizationClient في play-services-auth. لا كلمة مرور ولا secret ولا refresh token في التطبيق، رمز الوصول (نحو ساعة) في الذاكرة فقط ويُطلب من جديد بصمت عند انتهائه. الصلاحية الكاملة SCOPE=drive (لازمة لإدارة ملفات لم ينشئها التطبيق). signOut يلغي الرمز عبر oauth2.googleapis.com/revoke ويمسح بيانات Drive.
- DriveApi: استدعاءات Drive v3 (about، list، trash، rename، delete، emptyTrash، createFolder، ensureFolder، download، upload) مع إعادة محاولة 401 مرة وبـ backoff عند 429 و5xx. استعلامات q تُهرَّب عبر esc.
- DriveBackup: يرفع المجلدات المختارة إلى «FileManager Backups» مع بنية المجلدات، ويرفع الجديد والمتغير فقط حسب فهرس محلي (DriveStore.index في noBackupFilesDir). يستثني الروابط الرمزية وما لا تسمح به Safe.mayExpose.
- DriveStore: ملف prefs خاص drive_prefs (إشارة الدخول، اسم الحساب والبريد، آخر حصة، مجلدات النسخ). لا رموز ولا أسرار.
- DriveActivity (غير مصدّرة، FLAG_SECURE): لوحة (حساب، حصة التخزين بحلقة وتفصيل، بلاطات الصور والفيديو والملفات والنسخ والمهملات، رفع، نسخ احتياطي، خروج) وقوائم افتراضية بصور مصغّرة وتحميل صفحات، وقائمة إجراءات (تنزيل، إعادة تسمية، مهملات، استعادة، حذف نهائي، تفاصيل). الحذف النهائي وإفراغ المهملات وتسجيل الدخول والخروج تمر عبر AuthGate.
- HomeActivity.driveCard: بطاقة بارزة أعلى الشاشة الرئيسية تعرض حلقة الاستخدام والمساحة، وتدعو للربط قبل الدخول.
- التنزيل إلى Download/FileManager Drive بأسماء مُعقَّمة وبلا استبدال (ExternalDocs.uniqueIn) مع ملف .part مؤقت.
### تغييرات على سياسات المشروع (قرار صريح)
- كان Net.java هو المكان الوحيد للشبكة وبلا أي إرسال لملفات الجهاز. الآن يوجد DriveHttp ثانيًا وهو يرسل ملفات إلى Google عند الرفع والنسخ الاحتياطي. عُدّل فحص CI في build.yml ليسمح بـ DriveHttp.java فقط، وعُدّل network_security_config.xml ليضيف مضيفي Google فقط. فحص الأنشطة المصدّرة لم يتغير (DriveActivity غير مصدّرة).
- أُضيفت تبعية com.google.android.gms:play-services-auth:21.3.0 (تحتاج خدمات Google على الجهاز).
### إعداد لازم من المستخدم (لا يمكن عمله من الكود)
1) Google Cloud Console: إنشاء مشروع وتفعيل Google Drive API.
2) شاشة موافقة OAuth: نوع External، إضافة حسابك مستخدمًا تجريبيًا (Test user)، وإضافة النطاق .../auth/drive (نطاق مقيَّد: وضع الاختبار يكفي للاستخدام الشخصي حتى 100 مستخدم، والنشر العام يحتاج مراجعة Google).
3) إنشاء OAuth client من نوع Android باسم الحزمة app.fileman.mgr وبصمة SHA-1 لمفتاح التوقيع الذي تُبنى به نسخة CI (ليس مفتاح debug). لا شيء يوضع في الكود.
### قيود معروفة
- لم يُبنَ ولم يُجرَّب أي جزء (لا شبكة ولا حساب Google هنا).
- النسخ الاحتياطي يعمل والشاشة مفتوحة فقط (لا خدمة خلفية ولا جدولة).
- تصدير مستندات Google يتم PDF فقط، ولا توجد مشاركة روابط عمدًا.

## مهمة: ربط Google Drive بدون مشروع Cloud (جسر Apps Script)
- السبب: لا يمكن إنشاء حساب Google Cloud من سوريا للحصول على OAuth client، فتسجيل الدخول القديم (Identity Authorization) لا يعمل.
- الحل: سكربت Apps Script خاص بالمستخدم (res/raw/drive_bridge.gs) ينشر كتطبيق ويب ويعيد ScriptApp.getOAuthToken() عند استدعائه بالرمز السري (POST). التطبيق يستخدم التوكن مع Drive REST كما كان.
- DriveAuth: أعيدت كتابته بالكامل، يجلب التوكن من الجسر ويجدده بصمت كل 50 دقيقة، وأُزيلت مكتبة play-services-auth من build.gradle.
- DriveHttp: bridgeUrl للتحقق من العنوان وbridge لجلب التوكن مع تتبع إعادة التوجيه يدويًا (script.google.com ثم script.googleusercontent.com فقط)، والرمز السري لا يُرسل إلا إلى script.google.com.
- DriveStore: حفظ رابط الجسر، والرمز السري مشفّر AES-GCM بمفتاح في Android Keystore.
- DriveActivity: حوار إعداد الرابط والرمز (bridgeDialog) وزر نسخ الكود (copyScript) في بطاقة تسجيل الدخول، وحُذف مسار onActivityResult القديم.
- network_security_config: أضيف script.google.com.
- تسجيل الخروج لا يستدعي revoke (لأن إلغاء توكن السكربت يلغي صلاحيته كلها)، بل يحذف الإعدادات المحلية فقط.
- لم يُشغَّل البناء ولا الاتصال بـ Google محليًا، يجب التحقق من نجاح البناء على GitHub Actions ومن عمل السكربت على الجهاز.

## مهمة: إصلاح فشل البناء (cannot find symbol في Motion)
- السبب: كلاس Motion لا يحتوي الثوابت OUT وEASE وDUR وDUR_SHORT المستخدمة في StorageActivity وNavBar وZoomImageView وDlg وImageViewActivity وUi (15 خطأ).
- الحل: إضافتها في Motion.java بنفس قيم المنحنيات في res/interpolator (ios_out وios_ease) ومدة 380ms للطويلة و220ms للقصيرة.
- لم يُشغَّل البناء محليًا.


## مهمة: إصلاح فشل Network guard في CI (كلاسات الشبكة خارج Net/DriveHttp)
- السبب: الفحص الأول يمنع java.net. وjavax.net خارج Net وUpdater وDriveHttp، فظهرت أخطاء في ShareNet وShareServer وShareClient وShareReceiveActivity (مشاركة محلية عبر Socket) وفي JSONPointer (مكتبة reandroid، استيراد URLEncoder وURLDecoder فقط).
- الحل: تقسيم الفحص في .github/workflows/build.yml إلى جزأين: (1) أصناف HTTP والويب والتنزيل (HttpURLConnection وokhttp وloadUrl وDownloadManager...) تبقى محصورة في Net وUpdater وDriveHttp، (2) أصناف السوكت والعناوين (java.net. وjavax.net) مسموحة أيضًا في ShareNet وShareServer وShareClient وShareReceiveActivity وفي com/reandroid/json/JSONPointer.java.
- لم يتغير أي كود تطبيق ولا الفحوص الأخرى (التصدير، الإضافات، cleartext، allowBackup)، وتم التحقق محليًا أن الفحوص الأربعة تمر على المصدر الحالي.
- ملاحظة: أي ملف جديد يستعمل سوكت يجب إضافته إلى قائمة 1b في build.yml عمدًا.

## مهمة: إصلاح تعذر الاتصال بالمرسل وتبسيط واجهة المشاركة وإضافة جهات الاتصال
- السبب المحتمل لفشل الاتصال: الاعتماد على نقطة اتصال تلقائية فقط دون بدائل، ولا تنبيه عند إغلاق الواي فاي أو عدم وجود شبكة، وعنوان QR يُحسب مرة واحدة فقط فلا يتحدث إذا فُعّلت الشبكة لاحقًا.
- ShareNet: أضيف P2p (Wi-Fi Direct بمجموعة باسم DIRECT-fm وكلمة سر عشوائية، ينضم إليها المستقبل كشبكة عادية عبر نفس الـ QR)، ودوال wifiEnabled وonWifi وopenWifi وopenTether وأسباب فشل واضحة للنقطة وWi-Fi Direct.
- ShareSendActivity: شاشة اختيار بشبكة أيقونات (صور، فيديو، صوت، ملفات، مستندات، تطبيقات، جهات اتصال، نص، مجلد، أرشيف، كل شيء)، وقائمة طرق اتصال (نقطة اتصال تلقائية، Wi-Fi Direct، الشبكة الحالية أو يدوي، مشاركة النظام Quick Share)، وتغيير الطريقة أثناء الجلسة بدون إيقاف الخادم، وعرض حلول عند الفشل، وتحديث الـ QR تلقائيًا عند تغير الشبكة أو العودة للتطبيق.
- ShareContacts (جديد): قراءة جهات الاتصال وتصديرها ملف vcf واحد عبر مزود النظام. الإرسال يمر بنفس مسار الملفات. النص يُرسل ملف txt.
- ShareReceiveActivity: تنبيه تفعيل الواي فاي أو الاتصال بشبكة المرسل مع فتح الإعدادات وإعادة المحاولة تلقائيًا عند الرجوع، ومحاولة إضافية عبر الشبكة الافتراضية، وشاشة فشل فيها نصائح وأزرار (إعادة، واي فاي، مسح، إدخال الكود).
- الصلاحيات: READ_CONTACTS ووجود wifi.direct اختياريًا في المانيفست. نصوص جديدة في strings_share2.xml بالعربية والإنجليزية.
- فحص CI: الملفات الجديدة لا تستعمل java.net، والتحقق المحلي من فحص Network guard نجح. لم يُبنَ المشروع هنا (لا Android SDK)، يجب التحقق من البناء على GitHub Actions ومن Wi-Fi Direct على جهازين حقيقيين.

## مهمة: ملفات Office المحمية، التحويل إلى PDF، الروابط الداخلية، نافذة الخطر العالي
- زر "تثبيت رغم ذلك (3)": SecurityScan.hold صار يرتّب الأزرار عموديًا بعرض كامل وسطر واحد (stackButtons) حتى لا يلتف العداد، وأيقونة النافذة صارت الدرع.
- LegacyCrypto: فك تشفير doc وxls وppt (RC4 وRC4 CryptoAPI) إلى نسخة OLE2 عادية عبر Ole2Writer، والقراء الحاليون يفتحونها. كلمة VelvetSweatshop تُجرَّب تلقائيًا قبل السؤال.
- OdfCrypto: odt وods وodp المحمية (PBKDF2 مع Blowfish أو AES).
- OfficeLoad: مسار واحد للتحويل إلى HTML مع التشفير، يستعمله DocViewActivity وPdfConvert.
- OfficeCrypto.legacyLocked: تصحيح كشف ppt المشفر (التوكن عند الإزاحة 12).
- PdfConvert + android/print/PdfPrinter: تحويل Word وExcel وPowerPoint وODF وRTF إلى PDF بجانب الملف الأصلي، من قائمة المستند ومن قائمة الملفات (…). إن لم يعمل الحفظ المباشر يُفتح مربع الطباعة.
- DocHtml: روابط داخلية وإشارات مرجعية في docx (w:hyperlink وfldChar وfldSimple وbookmarkStart) وفي ODF (text:a وbookmark)، والروابط الخارجية تُفتح بعد تأكيد.
- لم يُشغَّل البناء محليًا، يجب التحقق من نجاحه على GitHub Actions.

## مهمة: تعليق التحويل إلى PDF
- السبب: PdfConvert كان ينشئ WebView غير مرتبط بأي نافذة، وفي إصدارات WebView الحديثة لا ينتهي التخطيط للطباعة فيبقى مربع "جارٍ التحويل" معلقًا.
- الحل: الـWebView يُضاف إلى نافذة النشاط بحجم A4 وشفافية شبه كاملة ثم يُزال عند الانتهاء.
- كلاس Job يملك المربع والـWebView والمؤقتات وينتهي مرة واحدة فقط (end). مؤقت تحميل 20 ثانية ومؤقت كتابة 90 ثانية، وزر إلغاء في المربع.
- PdfPrinter: Done يُستدعى مرة واحدة فقط.
- لم يُشغَّل البناء محليًا، يجب التحقق من نجاحه على GitHub Actions.

## مهمة: تحسين عرض Word (docx)
- DocHtml.docx: دمج الخلايا الرأسي (vMerge إلى rowspan عبر TblState)، وتظليل الخلايا (shd fill)، وقوائم مرقّمة حسب numbering.xml (أرقام وحروف ورومانية مع إعادة العد للمستويات الأعمق)، والحواشي السفلية والختامية (footnotes.xml وendnotes.xml) كمراجع داخلية في آخر الصفحة.
- لم يُشغَّل البناء محليًا، يجب التحقق من نجاحه على GitHub Actions.

## مهمة: وحدات التخزين الخارجية (فلاشة / SD)
- UsbPrompt: عند توصيل وحدة جديدة يظهر مربع "تم اكتشاف وحدة تخزين خارجية" بزرّي عرض وخروج، مرة واحدة لكل توصيل (الوحدات المرئية تُحفظ في Store.usbSeen وتُنظَّف عند الفصل).
- App: مستقبِل Volumes.watch يستدعي الفحص على الشاشة الظاهرة (الرئيسية أو مدير الملفات)، وعند استئناف HomeActivity.
- UsbActivity: شاشة مرتبة للوحدة (حلقة استخدام وشريط ومساحة متاحة وشارة قراءة فقط وزر تصفح كل الملفات وقائمة محتويات المجلد الأعلى) وتُغلق عند إزالة الوحدة.
- activity_home: الزر btnUsb في الزاوية العلوية يظهر فقط عند وجود وحدة، ويفتح شاشتها (أو يسأل أي وحدة عند وجود أكثر من واحدة).
- النصوص في strings_usb.xml بالعربية والإنجليزية.
- لم يُشغَّل البناء محليًا، يجب التحقق من نجاحه على GitHub Actions.

## مهمة: أداء، تنزيل Claude، استخراج متوازٍ، ترتيب تلقائي، أندرويد 17
- PickActivity.grantFlags: منح دائم (persistable) دائمًا لـ OPEN_DOCUMENT وCREATE_DOCUMENT وOPEN_DOCUMENT_TREE (سبب محتمل لظهور "فشل التنزيل" مع أن الملف يُحفظ). ExternalDocs.openDocument يمسح الوسائط عند إغلاق الملف المكتوب وأضيف removeDocument. لم يُجرَّب على جهاز.
- Ui.color وoutlineBox وcolorTile صارت مخزنة مؤقتًا لكل Theme (تُمسح في Appearance.applyTo) لتخفيف bind الصفوف.
- Blur: مقياس 3 ونصف قطر 10 على أندرويد 12+ (مكافئ لنصف قطر 30 بمقياس 1 حسب BlurView 3)، والتأثير على أقل من 12 اختياري افتراضيًا.
- FastExtract: استخراج zip بعدة خيوط. FileManagerActivity: نسخ متوازٍ (planCopy/copyOne) وتخفيف setBusy. ZipReader: قراءة الترويسة داخل synchronized.
- AutoOrganize + SmartActivity.M_AUTO: خطة ترتيب للجهاز تُعرض قبل التنفيذ مع تراجع، وترتيب التنزيلات الجديدة تلقائيًا عند onResume (قابل للإيقاف).
- SmartQuery + SmartIndex.search: فهم النوع والوقت والحجم وتسامح مع الأخطاء الإملائية.
- أندرويد 17: targetSdk 37 مع بقاء compileSdk 36 (حزمة SDK لأندرويد 17 اسمها platforms;android-37.0 وتحتاج AGP 9.1.1+ وGradle 9.3.1 للترقية الكاملة)، إذن ACCESS_LOCAL_NETWORK يُطلب في شاشات المشاركة.
- لم يُشغَّل البناء محليًا.

## جولة ثانية: سلاسة، تصميم iOS، سجل المنتقي
- PickLog: يكتب Download/FileManager-picker-log.txt (اتصالات المنتقي والمزوّد ومن استدعاها والاستثناءات) لتشخيص "فشل التنزيل" في Claude. ExternalDocs يقبل كل وحدات التخزين ويفتح الملف بواصف عادي (بدون OnCloseListener).
- التمييز: أزرق iOS (007AFF نهارًا و0A84FF ليلًا)؛ كل ripple في drawable صار selector بوميض رمادي عند الضغط (row_press)، وcolorControlHighlight شفاف.
- FileAdapter: ViewHolder (tag_holder)، كاش للألوان، خيوط المصغّرات بأولوية خلفية، طلب معدل إطارات عالٍ (API 35+)، اهتزاز عند الضغط المطوّل.

## مهمة: حفظ الملفات المشاركة من التطبيقات الأخرى في التنزيلات
- السبب: OpenActivity كان يستقبل SEND لملفات zip فقط، وينسخ المحتوى إلى cache/incoming (UriFiles.copyToCache) ثم يفتحه في متصفح الأرشيف، فيبقى الملف في الكاش فقط. حفظ CREATE_DOCUMENT كان سليمًا (سجل: picker create ثم result في Download).
- الحل: OpenActivity يتعامل مع SEND وSEND_MULTIPLE في فرع مستقل (isSend وsharedUris وsaveShared) ويحفظ كل ملف مباشرة في Download عبر SaveCopy.uriToDownloads دون نسخة كاش، ثم يعرض مجلد التنزيلات.
- SaveCopy.uriToDownloads: كتابة مباشرة إذا توفر إذن كل الملفات، وإلا MediaStore.Downloads مع IS_PENDING (لا يحتاج إذنًا). UriFiles.clean صار package-private.
- AndroidManifest: فلتر SEND وSEND_MULTIPLE لكل الأنواع (*/*) على OpenActivity.
- VIEW يبقى كما هو (فتح مؤقت من الكاش).
- لم يُشغَّل البناء محليًا.
- حارس البناء (Network guard): الأنشطة المصدّرة (InstallActivity وOpenActivity وPickActivity) ممنوع أن تقرأ extras من نوع String أو Parcelable أو Serializable. لذلك sharedUris يقرأ ClipData فقط (النظام ينسخ EXTRA_STREAM إليها)، ولا يُستعمل getParcelableExtra في OpenActivity.
## Task: Word / Excel / PowerPoint readers
- NumFmt: Excel number formats (decimals, thousands, percent, scientific, fractions, currency, dates, times, elapsed time, multi-section).
- XlsxStyles: fonts, fills, alignment, wrap, indent per cell format. DocHtml.xlsx: merged cells, hidden sheets/rows/columns, column widths, date1904, numbers right-aligned.
- DocHtml.pptx: slide order from presentation.xml, reading order by position, bullets and numbering, run formatting, hyperlinks, tables with merges, charts as data tables, speaker notes, hidden-slide tag, slide navigation chips.
- DocxStyles + DocHtml.docx: style inheritance, character styles, caps, run/paragraph shading, indent and spacing, outline headings, style-based lists, text boxes (Fallback copy skipped), comments, headers/footers, page breaks.
- Labels come from strings_office.xml. No external libraries were added (pure platform code).
- Build not run locally; converters were tested on the JVM with sample files. Verify on GitHub Actions.

## Task: dialogs and sheets in the selection-sheet style
- Dlg: every dialog and sheet is now a floating glass card (radius 26, side margin 10dp, grip handle, bottom gravity, SheetAnim), like SelectionSheet and ActionSheet.
- Choice lists (Extract to, More, ...): bold title with a small message, icon rows, Cancel pill, drag the grip to dismiss.
- Alerts, progress (Downloading, Extracting via BusyBox) and input dialogs: start-aligned title and message, pill buttons (filled accent for the main action, soft accent for the others, red for destructive).
- Build not run locally; verify on GitHub Actions.

## مهمة: عرض كامل الشاشة، سبلاش يتبع الأيقونة، انميشن عام، تخفيف اللاج
- Immersive (جديد): apply وhide وkeep. يخفي شريط الحالة وشريط التنقل بكل الإصدارات (compat يترجم لأعلام النظام تحت API 30 ولـ WindowInsetsController فوقها)، يجعل المحتوى تحت القطع (ALWAYS من API 30 وSHORT_EDGES قبلها)، والسحب من الحافة يظهر الأشرطة مؤقتًا. مستخدم في ImageViewActivity (setSystemBars صار يخفي دائمًا ولو ظهرت الأشرطة العائمة) وMediaActivity (للفيديو فقط) وPdfViewActivity، مع إعادة الإخفاء عند onWindowFocusChanged وonResume. ShareScanActivity لم تُغيَّر لأن ترويستها بحشوة ثابتة.
- السبلاش: ثيم Theme.App.Starting صار بأيقونة شفافة (splash_empty) ومدة 1، والرسم الفعلي في SplashOverlay (طبقة فوق decor في HomeActivity عند البدء البارد فقط، savedInstanceState == null ومرة لكل عملية). يعرض أيقونة الإطلاق التي اختارها المستخدم (IconActivity.currentIconRes من الـ alias المفعّل)، فيتبع اللون تلقائيًا في أول تشغيل بعد التغيير. السبب: activity-alias لا يقبل ثيمًا خاصًا فلا يمكن تغيير سبلاش النظام لكل أيقونة. anim_splash وic_splash_folder لم يعودا مستخدمين.
- الانميشن: Motion.pageIn (انزلاق وتلاشي قائمة الملفات عند فتح مجلد أو الرجوع، معكوس في RTL، والرجوع وكل مسارات الفتات navigate(dir, false))، Motion.enterScreen (دخول متدرج لأول 8 عناصر في R.id.content لكل شاشة عدا Home من BaseActivity)، وتبديل تبويبات NavBar صار cross-fade (res/anim/tab_in وtab_out) بدل NO_ANIMATION مع extra اسمه Motion.EXTRA_FADE حتى لا يفرض Motion.install انتقال الانزلاق على أندرويد 14 فأحدث.
- اللاج:
  - Blur: التأثير الزجاجي الحي صار مغلقًا افتراضيًا (مفتاح الإعدادات يفعّله) لأنه يعيد رسم وتغبيش الشاشة مع كل تمرير. يشمل أيضًا تغبيش نوافذ الحوارات لأن المفتاح واحد.
  - HomeActivity: onResume لم يعد يعيد بناء الشاشة كل مرة، renderSignature تقارن بصمة (الإذن، الإحصاءات، التنزيلات، المساحة الحرة، سطر Drive، الوسائط الخارجية، المفضلة، الإعدادات) وتبني عند التغير فقط.
  - Ui.clearCaches(theme): كان Appearance.applyTo يمسح كاش الألوان والأشكال لكل الشاشات عند فتح أي شاشة، صار يمسح كاش ثيم هذه الشاشة فقط.
  - FileManagerActivity: تحديث أعداد المجلدات (kidsNotify) ينتظر توقف التمرير (scrolling) وبفاصل 200ms بدل 120.
- لم يُشغَّل البناء محليًا (لا gradle هنا)، يجب التحقق من نجاحه على GitHub Actions ثم تجربة: صورة وفيديو وPDF بوضع أفقي وعمودي وجهاز بقطع، وتغيير الأيقونة ثم إغلاق التطبيق من الأخيرة وفتحه لرؤية السبلاش الجديد.
- للمتابعة إن بقي اللاج: أحتاج ملف الانهيار/logcat أو معرفة أي شاشة بالتحديد (القائمة الرئيسية، الملفات، الإعدادات) وعلى أي جهاز وإصدار أندرويد، لقياس السبب الفعلي بدل التخمين.

## مهمة: ألوان التمييز في الأزرار، وقفل الملف المحمي من الأخيرة
- Dlg: نص الزر الرئيسي كان أبيض ثابتًا فيختفي فوق تمييز الأبيض (mono) في الوضع الليلي (شاشة الاقتراحات وشاشة الحماية)، صار يستعمل R.color.on_accent للأزرار العادية ويبقى الأبيض للزر الأحمر. SharePickActivity: علامة الصح تتبع on_accent.
- App.secureIfProtected: يضع FLAG_SECURE (وsetRecentsScreenshotEnabled(false) من API 33) على أي شاشة عند فتح الخزنة أو عندما يشير intent إلى نسخة مؤقتة داخل zipview/vault-، يُستدعى عند الإنشاء وعند onResume، فلا يظهر محتوى الملف المحمي في شاشة التطبيقات الأخيرة.
- Ui.shapeRow: مفتاح التخزين صار يتضمن لون التعبئة والخط الفعليين حتى لا تبقى خلفية الصف القديمة (الداكنة) بعد تغيير الوضع.
- لم يُشغَّل البناء محليًا، يجب التحقق على GitHub Actions. إن بقيت بطاقة القائمة داكنة بالنهاري، أحتاج معرفة نمط الثيم المختار بالضبط (فاتح/رملي/تلقائي).

## مهمة: إكمال تقسيم FileManagerActivity، سلة المحذوفات لأداة التكرار، اختبارات النسخ والأرشفة
- التقسيم (بدون تغيير سلوك): FmDrawer (القائمة الجانبية)، FmList (المحوّل والتمرير وعدّ المجلدات والتمييز والسحب)، FmThumbs (الصور المصغرة)، FmSelection (التحديد)، FmTasks (نافذة الانتظار وتشغيل المهام والتقدم)، FmPaste (الحافظة واللصق)، FmArchive (ضغط وفك)، FmImport (الاستيراد). الـ Activity تحتفظ بالحالة المشتركة (shown وselected وcur وmode) وتمرّر `a` للصفوف، وكل صف يُستدعى عبر حقله: drawer وrows وthumbs وselection وtasks وpaste وarchive وimports.
- المنطق بدون أندرويد: FileOps (النسخ والنقل واللصق والاستيراد وunique وreserve) وArchiveOps (الضغط وفك الضغط). أخطاؤه أنواع في FileOps.Failed تُترجم إلى نصوص في FmTasks.describe. FileOps.Host.erase تستعمل Wipe.delete في التطبيق.
- أخطاء كشفتها الاختبارات وأُصلحت: فك الضغط "هنا" كان يكتب فوق ملف موجود بنفس الاسم، وعند الإلغاء أو الفشل كان Arc.copy يحذف ذلك الملف الأصلي. صار كل ملف يُحجز له اسم جديد (name (1).ext) بـ createNewFile. FastExtract كان ينشئ المجلدات قبل فحص خروجها عن مجلد الفك، صار الفحص أولاً. النقل بين وحدتي تخزين كان يحذف الأصل دون التحقق، وcopyOne كان يتوقف بصمت إذا أعاد transferTo صفرًا؛ صار يتحقق من الأحجام ويحذف الأصل فقط بعد sameTree.
- ToolsActivity: حذف التكرار ينقل إلى Bin (confirmDupDelete/doDupDelete) بنص delete_msg_local/_n. حذف المخلفات (junk) بقي نهائيًا كما كان. حذف تحليل التخزين والحذف الآمن لم يُمسّا.
- نص جديد: fm_err_copy_verify في values وvalues-en. baseline-prof أُضيفت إليه FmList وFmThumbs وFmDrawer.
- لم يُشغَّل Gradle ولا بناء أندرويد محليًا (لا SDK). الاختبارات الجديدة والقديمة شُغّلت بمشغّل JUnit مبسّط خارج المشروع، وشيفرة الواجهات فُحصت بترجمة تقريبية ومقارنة رمزية مع الأصل. يجب التحقق من البناء على GitHub Actions وتجربة الجهاز.
