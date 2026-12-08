package de.gpxride;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import de.gpxride.BikeBluetooth.DeviceKind;

import java.io.IOException;
import java.io.InputStream;
import java.text.DateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity implements BikeBluetooth.Listener {
    private static final int BACKGROUND = 0xff101719;
    private static final int SURFACE = 0xff192528;
    private static final int INSET = 0xff202f32;
    private static final int OUTLINE = 0xff314347;
    private static final int INK = 0xfff0f7f4;
    private static final int DIM = 0xffa7bbb7;
    private static final int MINT = 0xff83e6cb;
    private static final int LAVENDER = 0xffd9adf8;
    private static final int DARK_MINT = 0xff0f2924;
    private static final int AMBER = 0xfff1c888;
    private static final int PICK_GPX = 1;
    private static final int BT_PERMISSION = 2;
    private static final int ENABLE_BT = 3;
    private static final long HEART_RATE_TIMEOUT_MS = 5_000;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService fileReader = Executors.newSingleThreadExecutor();
    private final RidePhysics physics = new RidePhysics();
    private RideRecording rideRecording = new RideRecording();
    private final Map<DeviceKind, DeviceRow> settingsDevices = new EnumMap<>(DeviceKind.class);
    private BikeBluetooth bluetooth;
    private RouteLibrary library;
    private SharedPreferences prefs;
    private LinearLayout ridePage, settingsPage, libraryPage, libraryRows, visibleSubpage, body, mapColumn, dataColumn;
    private LinearLayout toolbar, heading, routeBar;
    private ScrollView landscapeData, settingsScroll, libraryScroll;
    private RouteMap map;
    private ElevationView elevation;
    private View mapControls, mapCredits, mapEmpty;
    private TextView title, summary, positionLabel, notice, profileInfo, climbInfo;
    private Button settingsButton, settingsDemo;
    private EditText massInput;
    private Button mainAction, gearDown, gearUp;
    private Button profileZoom;
    private TextView powerValue, cadenceValue, speedValue, gradeValue, remainingValue, gearValue;
    private TextView heartRateValue;
    private LinearLayout comparisonRow;
    private TextView comparisonInfo;
    private Button comparisonResult;
    private OnBackInvokedCallback subpageBack;
    private Route route;
    private String routeId;
    private boolean demoRoute, importing, running, demoRide, trainerReady, controllerReady, heartRateReady;
    private boolean demoAvailable;
    private boolean dummyMode;
    private boolean profileDetail;
    private DeviceKind pendingDevice = DeviceKind.TRAINER;
    private int loadGeneration;
    private double mass, distance, speed;
    private long elapsedMs, tickAt, startedAt, measurementAt;
    private BikeProtocol.Metrics metrics = new BikeProtocol.Metrics(0, 0);
    private int gear = RidePhysics.DEFAULT_GEAR;
    private int livePulse;
    private RideRecording.Result referenceRide, finishedRide;
    private String trainerStatus = "Nicht verbunden";
    private String controllerStatus = "Nicht verbunden";
    private String heartRateStatus = "Nicht verbunden";
    private String feedback = "";

    private record DeviceRow(String name, TextView status, Button action) {}
    private interface RouteLoader { RouteLibrary.Imported load() throws Exception; }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("ride", MODE_PRIVATE);
        mass = prefs.getFloat("mass", (float) RidePhysics.DEFAULT_MASS);
        bluetooth = new BikeBluetooth(this, this);
        library = new RouteLibrary(this);
        demoAvailable = hasDemoAsset();
        dummyMode = getPackageName().equals("de.gpxride.dummy");
        setupScreen();
        String savedId = prefs.getString("lastLibraryRoute", null);
        String legacy = prefs.getString("lastRoute", null);
        Uri incoming = routeIntent(getIntent());
        if (incoming != null && "content".equals(incoming.getScheme())) importRoute(incoming, false);
        else if (savedId != null) openStoredRoute(savedId, true);
        else if (legacy != null) importRoute(Uri.parse(legacy), true);
        else if (demoAvailable) openDemo();
    }

    private void setupScreen() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BACKGROUND);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            int bottom = Math.max(bars.bottom, insets.getInsets(WindowInsets.Type.ime()).bottom);
            view.setPadding(bars.left + dp(16), bars.top + dp(10), bars.right + dp(16), bottom + dp(10));
            return insets;
        });
        setContentView(root);
        ridePage = column();
        root.addView(ridePage, new FrameLayout.LayoutParams(-1, -1));

        toolbar = column();
        ridePage.addView(toolbar);
        heading = row();
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.addView(text("GPX Ride", 24, INK, true), weight(1));
        heading.addView(button("Touren", false, view -> showLibrary()), new LinearLayout.LayoutParams(dp(82), dp(44)));
        settingsButton = button("☰", false, view -> showSettings());
        settingsButton.setTextSize(23);
        settingsButton.setContentDescription("Einstellungen öffnen");
        heading.addView(settingsButton, start(dp(48), dp(46), 8));
        routeBar = row();
        routeBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout routeName = column();
        title = text("Strecke laden", 19, INK, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        summary = text("", 12, DIM, false);
        routeName.addView(title);
        routeName.addView(summary);
        routeBar.addView(routeName, weight(1));
        routeBar.addView(button("GPX öffnen", false, v -> chooseGpx()), new LinearLayout.LayoutParams(dp(116), dp(44)));
        body = column();
        LinearLayout.LayoutParams bodySize = new LinearLayout.LayoutParams(-1, 0, 1);
        bodySize.topMargin = dp(8);
        ridePage.addView(body, bodySize);
        mapColumn = column();
        dataColumn = column();
        landscapeData = new ScrollView(this);
        landscapeData.setVerticalScrollBarEnabled(false);
        createMap();
        createData();
        createSettings();
        root.addView(settingsPage, new FrameLayout.LayoutParams(-1, -1));
        createLibrary();
        root.addView(libraryPage, new FrameLayout.LayoutParams(-1, -1));
        sizeColumns();
        refreshControls();
        refreshData();
    }

    private void createMap() {
        FrameLayout surface = new FrameLayout(this);
        surface.setBackground(shape(SURFACE, 17, 0));
        surface.setClipToOutline(true);
        map = new RouteMap(this);
        surface.addView(map, new FrameLayout.LayoutParams(-1, -1));

        positionLabel = text("Start", 12, INK, true);
        positionLabel.setBackground(shape(0xf0212f31, 10, 0));
        positionLabel.setPadding(dp(10), dp(5), dp(10), dp(5));
        FrameLayout.LayoutParams labelSize = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        labelSize.setMargins(dp(10), dp(10), dp(10), 0);
        surface.addView(positionLabel, labelSize);

        LinearLayout mapButtons = column();
        mapControls = mapButtons;
        mapButtons.addView(mapButton("+", "Karte vergrößern", v -> map.zoomBy(1)), top(dp(44), dp(44), 0));
        mapButtons.addView(mapButton("−", "Karte verkleinern", v -> map.zoomBy(-1)), top(dp(44), dp(44), 4));
        mapButtons.addView(mapButton("⊙", "Position oder gesamte Strecke anzeigen", v -> {
            if (running || distance > 0) map.follow();
            else map.fit();
        }), top(dp(44), dp(44), 4));
        FrameLayout.LayoutParams mapButtonsSize = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.TOP);
        mapButtonsSize.setMargins(0, dp(10), dp(10), 0);
        surface.addView(mapControls, mapButtonsSize);

        TextView credits = text("© OpenStreetMap-Mitwirkende", 10, 0xff122725, false);
        mapCredits = credits;
        credits.setBackground(shape(0xeef7fbf9, 4, 0));
        credits.setPadding(dp(5), dp(3), dp(5), dp(3));
        credits.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/copyright")));
            } catch (android.content.ActivityNotFoundException ignored) {
                toast("openstreetmap.org/copyright");
            }
        });
        FrameLayout.LayoutParams creditSize = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.BOTTOM);
        creditSize.setMargins(0, 0, dp(5), dp(5));
        surface.addView(credits, creditSize);

        TextView empty = text("Eine GPX-Strecke öffnen", 16, DIM, true);
        empty.setPadding(dp(16), dp(12), dp(16), dp(12));
        empty.setOnClickListener(v -> chooseGpx());
        mapEmpty = empty;
        surface.addView(empty, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        mapColumn.addView(surface, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private void createData() {
        LinearLayout stats = column();
        stats.setBackground(shape(SURFACE, 16, OUTLINE));
        stats.setPadding(dp(10), dp(5), dp(10), dp(5));
        LinearLayout first = row();
        powerValue = addMetric(first, "Leistung · W", MINT, 30);
        cadenceValue = addMetric(first, "Trittfrequenz · rpm", INK, 24);
        speedValue = addMetric(first, "Tempo · km/h", INK, 24);
        stats.addView(first, top(-1, dp(56), 0));
        View divider = new View(this);
        divider.setBackgroundColor(OUTLINE);
        stats.addView(divider, top(-1, dp(1), 0));
        LinearLayout second = row();
        gradeValue = addMetric(second, "Steigung", INK, 23);
        remainingValue = addMetric(second, "Rest · km", INK, 23);
        gearValue = addMetric(second, "Gang", MINT, 24);
        heartRateValue = addMetric(second, "Puls · bpm", INK, 24);
        stats.addView(second, top(-1, dp(53), 0));
        dataColumn.addView(stats);

        LinearLayout profile = column();
        profile.setBackground(shape(SURFACE, 14, OUTLINE));
        profile.setPadding(dp(10), dp(6), dp(10), dp(4));
        LinearLayout profileHeader = row();
        profileHeader.setGravity(Gravity.CENTER_VERTICAL);
        profileHeader.addView(text("Höhenprofil", 12, INK, true), weight(1));
        profileInfo = text("", 11, DIM, false);
        profileHeader.addView(profileInfo);
        profileZoom = button("1 km", false, v -> {
            profileDetail = !profileDetail;
            elevation.detail(profileDetail);
            elevation.setLayoutParams(top(-1, dp(profileDetail ? 62 : 34), 0));
            profileZoom.setText(profileDetail ? "Gesamt" : "1 km");
            profileZoom.setContentDescription(profileDetail ? "Ganzes Höhenprofil anzeigen" : "Nächsten Kilometer anzeigen");
        });
        profileZoom.setContentDescription("Nächsten Kilometer anzeigen");
        profileHeader.addView(profileZoom, start(dp(63), dp(36), 8));
        profile.addView(profileHeader);
        elevation = new ElevationView(this);
        profile.addView(elevation, top(-1, dp(34), 0));
        climbInfo = text("", 12, MINT, true);
        climbInfo.setVisibility(View.GONE);
        profile.addView(climbInfo, top(-1, -2, 3));
        dataColumn.addView(profile, top(-1, -2, 7));

        comparisonRow = row();
        comparisonRow.setGravity(Gravity.CENTER_VERTICAL);
        comparisonInfo = text("", 12, LAVENDER, true);
        comparisonRow.addView(comparisonInfo, weight(1));
        comparisonResult = button("Ergebnis", false, v -> showRideResult());
        comparisonRow.addView(comparisonResult, start(dp(86), dp(36), 8));
        comparisonRow.setVisibility(View.GONE);
        dataColumn.addView(comparisonRow, top(-1, -2, 5));

        notice = text("", 12, DIM, false);
        notice.setMinHeight(dp(24));
        notice.setGravity(Gravity.CENTER_VERTICAL);
        dataColumn.addView(notice, top(-1, -2, 4));

        LinearLayout controls = row();
        gearDown = button("−", false, v -> shift(-1));
        gearDown.setContentDescription("Leichter schalten");
        controls.addView(gearDown, start(dp(44), -1, 0));
        gearUp = button("+", false, v -> shift(1));
        gearUp.setContentDescription("Härter schalten");
        controls.addView(gearUp, start(dp(44), -1, 5));
        mainAction = button("Start", true, v -> toggleRide());
        LinearLayout.LayoutParams actionSize = new LinearLayout.LayoutParams(0, -1, 1);
        actionSize.setMarginStart(dp(8));
        controls.addView(mainAction, actionSize);
        Button reset = button("↺", false, v -> {
            resetRide();
            feedback = "";
            refreshControls();
            refreshData();
        });
        reset.setContentDescription("Fahrt zurücksetzen");
        controls.addView(reset, start(dp(44), -1, 5));
        dataColumn.addView(controls, top(-1, dp(48), 3));
    }

    private void sizeColumns() {
        var configuration = getResources().getConfiguration();
        boolean wide = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE;
        int settingsMargin = dp(Math.max(0, (configuration.screenWidthDp - 632) / 2.0));
        settingsScroll.setPadding(settingsMargin, dp(14), settingsMargin, dp(8));
        libraryScroll.setPadding(settingsMargin, dp(14), settingsMargin, dp(8));
        toolbar.removeAllViews();
        toolbar.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        body.removeAllViews();
        landscapeData.removeAllViews();
        body.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (wide) {
            toolbar.addView(heading, new LinearLayout.LayoutParams(dp(265), dp(48)));
            LinearLayout.LayoutParams routeSize = new LinearLayout.LayoutParams(0, dp(48), 1);
            routeSize.setMarginStart(dp(15));
            toolbar.addView(routeBar, routeSize);
            body.addView(mapColumn, new LinearLayout.LayoutParams(0, -1, 1));
            landscapeData.addView(dataColumn, new FrameLayout.LayoutParams(-1, -2));
            body.addView(landscapeData, start(dp(302), -1, 12));
        } else {
            toolbar.addView(heading, top(-1, dp(45), 0));
            toolbar.addView(routeBar, top(-1, dp(54), 5));
            body.addView(mapColumn, new LinearLayout.LayoutParams(-1, 0, 1));
            body.addView(dataColumn, top(-1, -2, 9));
        }
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        sizeColumns();
    }

    private void chooseGpx() {
        pauseRide();
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
            .addCategory(Intent.CATEGORY_OPENABLE), PICK_GPX);
    }

    private void importRoute(Uri uri, boolean fallback) {
        loadRoute(() -> {
            if (!"content".equals(uri.getScheme())) throw new IOException("Unsupported GPX file source.");
            try (InputStream source = getContentResolver().openInputStream(uri)) {
                if (source == null) throw new IOException("Datei nicht verfügbar.");
                return library.importGpx(source, fileName(uri));
            }
        }, fallback);
    }

    private void openStoredRoute(String id, boolean fallback) {
        loadRoute(() -> new RouteLibrary.Imported(id, library.load(id)), fallback);
    }

    private void openDemo() {
        if (!demoAvailable) return;
        loadRoute(() -> {
            try (InputStream source = getAssets().open("demo.gpx")) {
                return new RouteLibrary.Imported(null, Route.read(source, "Teststrecke"));
            }
        }, false);
    }

    private void loadRoute(RouteLoader loader, boolean fallback) {
        pauseRide();
        int generation = ++loadGeneration;
        importing = true;
        feedback = "GPX-Strecke wird geladen …";
        refreshControls();
        fileReader.execute(() -> {
            try {
                RouteLibrary.Imported found = loader.load();
                RideRecording.Result previous = loadRideReference(found.id());
                ui.post(() -> {
                    if (generation != loadGeneration) return;
                    if (found.id() != null) rememberRoute(found.id());
                    if (visibleSubpage == libraryPage) hideSubpage();
                    showRoute(found, previous);
                });
            } catch (Exception e) {
                android.util.Log.w("GPXRide", "GPX import failed", e);
                ui.post(() -> {
                    if (generation != loadGeneration) return;
                    importing = false;
                    if (fallback) {
                        prefs.edit().remove("lastRoute").remove("lastLibraryRoute").apply();
                        if (demoAvailable) openDemo();
                        else {
                            feedback = "Letzte Strecke nicht verfügbar. Bitte erneut öffnen.";
                            refreshControls();
                        }
                    } else {
                        feedback = e instanceof org.xml.sax.SAXException ? "Ungültige oder leere GPX-Strecke."
                            : "GPX-Datei konnte nicht geöffnet werden.";
                        refreshControls();
                        if (visibleSubpage == libraryPage) toast(feedback);
                    }
                });
            }
        });
    }

    private RideRecording.Result loadRideReference(String id) {
        if (id == null) return null;
        try {
            return library.lastRide(id);
        } catch (RuntimeException e) {
            android.util.Log.w("GPXRide", "Could not read ride comparison", e);
            return null;
        }
    }

    private boolean hasDemoAsset() {
        try {
            String[] assets = getAssets().list("");
            return assets != null && Arrays.asList(assets).contains("demo.gpx");
        } catch (IOException e) {
            return false;
        }
    }

    private void rememberRoute(String id) {
        String previous = prefs.getString("lastRoute", null);
        prefs.edit().putString("lastLibraryRoute", id).remove("lastRoute").apply();
        if (previous != null) {
            try {
                getContentResolver().releasePersistableUriPermission(Uri.parse(previous), Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
                // Provider already revoked the grant.
            }
        }
    }

    private String fileName(Uri uri) {
        try (var cursor = getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) {
                return cursor.getString(0).replaceFirst("(?i)[.]gpx$", "");
            }
        } catch (RuntimeException ignored) {
            // Some document providers only offer access to the stream.
        }
        return "Importierte Strecke";
    }

    private void showRoute(RouteLibrary.Imported selected, RideRecording.Result previous) {
        importing = false;
        Route value = selected.route();
        route = value;
        routeId = selected.id();
        demoRoute = routeId == null;
        resetRide();
        referenceRide = previous;
        title.setText(value.name);
        String heights = value.hasElevation ? format(" · %.0f hm", value.climb) : " · ohne Höhenwerte";
        summary.setText(format("%.1f km", value.length / 1000) + heights);
        feedback = value.hasElevation ? "" : "Keine Höhenwerte · Fahrt mit flachem Profil";
        map.route(value);
        elevation.route(value);
        refreshControls();
        refreshData();
    }

    @SuppressWarnings("deprecation")
    private static Uri routeIntent(Intent intent) {
        if (Intent.ACTION_VIEW.equals(intent.getAction())) return intent.getData();
        if (Intent.ACTION_SEND.equals(intent.getAction())) return intent.getParcelableExtra(Intent.EXTRA_STREAM);
        return null;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        Uri source = routeIntent(intent);
        if (source != null && "content".equals(source.getScheme())) importRoute(source, false);
    }
    private LinearLayout createSubpage(String name) {
        LinearLayout page = column();
        page.setVisibility(View.GONE);
        page.setFocusableInTouchMode(true);

        LinearLayout heading = row();
        heading.setGravity(Gravity.CENTER_VERTICAL);
        Button back = button("←", false, v -> hideSubpage());
        back.setTextSize(23);
        back.setContentDescription("Zurück zur Fahrt");
        heading.addView(back, new LinearLayout.LayoutParams(dp(48), dp(46)));
        TextView headingText = text(name, 24, INK, true);
        headingText.setAccessibilityHeading(true);
        heading.addView(headingText, start(-2, -2, 14));
        page.addView(heading, top(-1, dp(49), 0));
        return page;
    }

    private void createLibrary() {
        libraryPage = createSubpage("Tourenbibliothek");
        libraryScroll = new ScrollView(this);
        libraryScroll.setClipToPadding(false);
        libraryPage.addView(libraryScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout content = column();
        libraryScroll.addView(content);
        content.addView(button("GPX importieren", true, v -> chooseGpx()), top(-1, dp(46), 0));
        libraryRows = column();
        content.addView(libraryRows, top(-1, -2, 12));
    }

    private void showLibrary() {
        showSubpage(libraryPage);
        libraryScroll.scrollTo(0, 0);
        refreshLibrary();
    }

    private void refreshLibrary() {
        fileReader.execute(() -> {
            try {
                List<RouteLibrary.Entry> entries = library.entries();
                ui.post(() -> {
                    if (visibleSubpage == libraryPage && !isDestroyed()) showLibraryEntries(entries);
                });
            } catch (RuntimeException e) {
                ui.post(() -> {
                    if (visibleSubpage == libraryPage && !isDestroyed()) toast("Tourenbibliothek konnte nicht geladen werden.");
                });
            }
        });
    }

    private void showLibraryEntries(List<RouteLibrary.Entry> entries) {
        libraryRows.removeAllViews();
        if (entries.isEmpty()) {
            libraryRows.addView(text("Importiere eine GPX-Datei, um sie hier wiederzufinden.", 15, DIM, false));
            return;
        }
        DateFormat rideDate = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.GERMANY);
        for (RouteLibrary.Entry entry : entries) {
            LinearLayout card = row();
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(13), dp(10), dp(10), dp(10));
            card.setBackground(shape(SURFACE, 14, OUTLINE));
            card.setOnClickListener(v -> openStoredRoute(entry.id(), false));

            LinearLayout details = column();
            details.addView(text(entry.name(), 16, INK, true));
            String length = format("%.2f km", entry.meters() / 1_000);
            String line = entry.elevation() ? length + format(" · %.0f hm", entry.climb()) : length;
            if (entry.lastRidden() > 0) line += " · Zuletzt gefahren " + rideDate.format(new Date(entry.lastRidden()));
            details.addView(text(line, 12, DIM, false));
            card.addView(details, weight(1));

            Button favorite = button(entry.favorite() ? "★" : "☆", false, null);
            favorite.setTextColor(entry.favorite() ? MINT : INK);
            favorite.setTextSize(20);
            favorite.setContentDescription(entry.favorite() ? "Aus Favoriten entfernen: " + entry.name()
                : "Zu Favoriten hinzufügen: " + entry.name());
            favorite.setOnClickListener(v -> {
                v.setEnabled(false);
                fileReader.execute(() -> {
                    try {
                        library.setFavorite(entry.id(), !entry.favorite());
                        ui.post(() -> { if (!isDestroyed()) refreshLibrary(); });
                    } catch (RuntimeException e) {
                        ui.post(() -> {
                            if (isDestroyed()) return;
                            v.setEnabled(true);
                            toast("Favorit konnte nicht gespeichert werden.");
                        });
                    }
                });
            });
            card.addView(favorite, start(dp(44), dp(44), 8));
            libraryRows.addView(card, top(-1, -2, 7));
        }
    }

    private void createSettings() {
        settingsPage = createSubpage("Einstellungen");
        settingsScroll = new ScrollView(this);
        settingsScroll.setClipToPadding(false);
        settingsPage.addView(settingsScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout content = column();
        settingsScroll.addView(content);

        LinearLayout profile = settingsCard(content, "Fahrprofil", 0);
        TextView massTitle = text("Gesamtgewicht", 15, INK, true);
        profile.addView(massTitle, top(-1, -2, 9));
        profile.addView(text("Fahrer und virtuelles Fahrrad zusammen", 13, DIM, false));

        LinearLayout massControls = row();
        massControls.setGravity(Gravity.CENTER_VERTICAL);
        massInput = new EditText(this);
        massInput.setId(View.generateViewId());
        massTitle.setLabelFor(massInput.getId());
        massInput.setSingleLine(true);
        massInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        massInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        massInput.setSelectAllOnFocus(true);
        massInput.setTextColor(INK);
        massInput.setTextSize(19);
        massInput.setPadding(dp(12), 0, dp(10), 0);
        massInput.setBackground(shape(INSET, 11, OUTLINE));
        massInput.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            saveMass();
            return true;
        });
        massControls.addView(massInput, new LinearLayout.LayoutParams(dp(100), dp(46)));
        massControls.addView(text("kg", 14, DIM, true), start(-2, -2, 8));
        massControls.addView(new View(this), weight(1));
        massControls.addView(button("Speichern", true, v -> saveMass()), start(dp(110), dp(46), 8));
        profile.addView(massControls, top(-1, -2, 10));

        LinearLayout devices = settingsCard(content, "Bluetooth", 12);
        if (dummyMode) {
            devices.addView(text("Trainer, Schaltung und Pulsmesser werden simuliert.", 14, DIM, false),
                top(-1, -2, 9));
        } else {
            addSettingsDevice(devices, "KICKR CORE 2", DeviceKind.TRAINER);
            addSettingsDevice(devices, "Zwift Ride", DeviceKind.CONTROLLER);
            addSettingsDevice(devices, "Pulsmesser", DeviceKind.HEART_RATE);
        }

        if (demoAvailable) {
            settingsDemo = button("Demo-Strecke laden", false, v -> {
                hideSubpage();
                openDemo();
            });
            content.addView(settingsDemo, top(-1, dp(46), 12));
        }
    }

    private LinearLayout settingsCard(LinearLayout parent, String title, int margin) {
        LinearLayout card = column();
        card.setBackground(shape(SURFACE, 16, OUTLINE));
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        TextView heading = text(title, 18, INK, true);
        heading.setAccessibilityHeading(true);
        card.addView(heading);
        parent.addView(card, top(-1, -2, margin));
        return card;
    }

    private void addSettingsDevice(LinearLayout devices, String name, DeviceKind kind) {
        LinearLayout device = row();
        device.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout details = column();
        details.addView(text(name, 15, INK, true));
        TextView status = text("", 12, DIM, false);
        details.addView(status);
        device.addView(details, weight(1));
        Button action = button("Suchen", false, v -> connectOrDisconnect(kind));
        device.addView(action, start(dp(86), dp(44), 9));
        devices.addView(device, top(-1, -2, 9));
        settingsDevices.put(kind, new DeviceRow(name, status, action));
    }

    private void showSettings() {
        if (visibleSubpage == settingsPage) return;
        showSavedMass();
        showSubpage(settingsPage);
        settingsScroll.scrollTo(0, 0);
        refreshSettingsDevices();
    }

    private void showSubpage(LinearLayout page) {
        if (visibleSubpage == page) return;
        if (visibleSubpage != null) hideSubpage();
        visibleSubpage = page;
        ridePage.setVisibility(View.GONE);
        page.setVisibility(View.VISIBLE);
        page.requestFocus();
        if (Build.VERSION.SDK_INT >= 33) {
            subpageBack = this::hideSubpage;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, subpageBack);
        }
    }

    private void hideSubpage() {
        if (visibleSubpage == null) return;
        if (Build.VERSION.SDK_INT >= 33 && subpageBack != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(subpageBack);
            subpageBack = null;
        }
        if (visibleSubpage == settingsPage) hideSettingsKeyboard();
        visibleSubpage.setVisibility(View.GONE);
        visibleSubpage = null;
        ridePage.setVisibility(View.VISIBLE);
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (visibleSubpage != null) hideSubpage();
        else super.onBackPressed();
    }

    private boolean deviceReady(DeviceKind kind) {
        return switch (kind) {
            case TRAINER -> trainerReady;
            case CONTROLLER -> controllerReady;
            case HEART_RATE -> heartRateReady;
        };
    }

    private void refreshSettingsDevices() {
        if (settingsPage.getVisibility() != View.VISIBLE) return;
        settingsDevices.forEach((kind, row) -> {
            String status = switch (kind) {
                case TRAINER -> trainerStatus;
                case CONTROLLER -> controllerStatus;
                case HEART_RATE -> heartRateStatus;
            };
            boolean ready = deviceReady(kind);
            String action = ready ? "Trennen" : "Suchen";
            row.status().setText(status);
            row.status().setTextColor(ready ? MINT : DIM);
            row.action().setText(action);
            row.action().setContentDescription(row.name() + " " + action.toLowerCase(Locale.GERMAN));
        });
        if (settingsDemo != null) settingsDemo.setVisibility(!demoRoute && !running ? View.VISIBLE : View.GONE);
    }

    private void connectOrDisconnect(DeviceKind kind) {
        if (deviceReady(kind)) {
            if (kind == DeviceKind.TRAINER) pauseRide();
            bluetooth.disconnect(kind);
            return;
        }
        pendingDevice = kind;
        if (!bluetooth.available()) {
            toast("Dieses Gerät hat keinen Bluetooth-Adapter.");
        } else if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED ||
                   checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT}, BT_PERMISSION);
        } else {
            checkBluetooth();
        }
    }

    private void checkBluetooth() {
        if (bluetooth.enabled()) showScan(pendingDevice);
        else startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), ENABLE_BT);
    }

    private void showScan(DeviceKind kind) {
        LinearLayout content = column();
        content.setPadding(dp(20), dp(4), dp(20), dp(12));
        String instructions = switch (kind) {
            case TRAINER -> "Trainer aufwecken und andere Trainings-Apps schließen.";
            case CONTROLLER -> "Beide Lenkerseiten per Tastendruck aufwecken.";
            case HEART_RATE -> "Pulsmesser anlegen oder die Bluetooth-Pulsübertragung deiner Uhr starten.";
        };
        content.addView(text(instructions, 14, DIM, false));
        TextView status = text("Suche läuft …", 13, MINT, true);
        content.addView(status, top(-1, -2, 12));
        LinearLayout list = column();
        content.addView(list, top(-1, -2, 4));
        String title = switch (kind) {
            case TRAINER -> "Trainer suchen";
            case CONTROLLER -> "Lenker suchen";
            case HEART_RATE -> "Pulsmesser suchen";
        };
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        AlertDialog scanDialog = new AlertDialog.Builder(this).setTitle(title)
            .setView(scroll).setNegativeButton("Schließen", null).create();

        Runnable timeout = () -> {
            bluetooth.stopScan();
            if (list.getChildCount() == 0) status.setText("Kein Gerät gefunden. Bitte erneut versuchen.");
            else status.setText("Gerät auswählen");
        };
        scanDialog.setOnDismissListener(dialog -> {
            bluetooth.stopScan();
            ui.removeCallbacks(timeout);
        });
        scanDialog.show();
        ui.postDelayed(timeout, 12_000);
        bluetooth.scan(kind, found -> {
            status.setText("Gerät auswählen");
            list.removeAllViews();
            for (var item : found.subList(0, Math.min(5, found.size()))) {
                list.addView(button(item.name(), false, v -> {
                    scanDialog.dismiss();
                    if (kind == DeviceKind.TRAINER) pauseRide();
                    bluetooth.connect(item, kind);
                }), top(-1, dp(44), 4));
            }
        }, message -> {
            ui.removeCallbacks(timeout);
            status.setText(message);
        });
    }

    private void saveMass() {
        try {
            float candidate = Float.parseFloat(massInput.getText().toString().replace(',', '.'));
            if (!Float.isFinite(candidate) || candidate < 30 || candidate > 200) throw new NumberFormatException();
            if (candidate != (float) mass) {
                pauseRide();
                mass = candidate;
                prefs.edit().putFloat("mass", candidate).apply();
            }
            showSavedMass();
            hideSettingsKeyboard();
            toast("Gesamtgewicht gespeichert.");
        } catch (NumberFormatException e) {
            massInput.setError("30 bis 200 kg eingeben");
        }
    }

    private void showSavedMass() {
        String saved = Float.toString((float) mass).replaceFirst("\\.0$", "").replace('.', ',');
        massInput.setText(saved);
        massInput.setError(null);
    }

    private void hideSettingsKeyboard() {
        var controller = getWindow().getInsetsController();
        if (controller != null) controller.hide(WindowInsets.Type.ime());
        massInput.clearFocus();
        settingsPage.requestFocus();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_GPX && resultCode == RESULT_OK && data != null && data.getData() != null) {
            importRoute(data.getData(), false);
        } else if (requestCode == ENABLE_BT && resultCode == RESULT_OK) {
            showScan(pendingDevice);
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != BT_PERMISSION) return;
        if (results.length == 2 && results[0] == PackageManager.PERMISSION_GRANTED &&
                results[1] == PackageManager.PERMISSION_GRANTED) checkBluetooth();
        else toast("Für Bluetooth-Verbindungen wird „Geräte in der Nähe“ benötigt.");
    }

    private void toggleRide() {
        if (running) {
            pauseRide();
            return;
        }
        if (route == null || importing) return;
        if (needsTrainer()) {
            connectOrDisconnect(DeviceKind.TRAINER);
            return;
        }
        if (distance >= route.length) resetRide();
        boolean switchFromDemo = distance > 0 && demoRide && trainerReady;
        if (switchFromDemo) resetRide();
        demoRide = dummyMode || !trainerReady;
        if (!demoRide && !bluetooth.start(route.grade(distance), gear, mass)) {
            feedback = "Trainer noch beschäftigt. Bitte kurz warten.";
            refreshControls();
            return;
        }
        feedback = "";
        if (routeId != null && elapsedMs == 0) {
            String ridden = routeId;
            long now = System.currentTimeMillis();
            fileReader.execute(() -> {
                try { library.markRidden(ridden, now); }
                catch (RuntimeException e) { android.util.Log.w("GPXRide", "Could not update last ridden route", e); }
            });
        }
        running = true;
        startedAt = SystemClock.elapsedRealtime();
        tickAt = startedAt;
        map.follow();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        refreshControls();
        ui.post(tick);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running || route == null) return;
            long now = SystemClock.elapsedRealtime();
            long interval = Math.max(0, now - tickAt);
            double dt = Math.min(0.5, interval / 1000.0);
            elapsedMs += interval;
            tickAt = now;
            if (demoRide) {
                double cadence = 88 - (gear - RidePhysics.DEFAULT_GEAR) * 2.0;
                int watts = (int) Math.round(170 + Math.max(0, route.grade(distance)) * 6 + 13 * Math.sin(elapsedMs / 6_000.0));
                metrics = new BikeProtocol.Metrics(watts, cadence);
            } else if (now - Math.max(startedAt, measurementAt) > 5_000) {
                pauseRide();
                feedback = "Keine aktuellen Trainerdaten · Fahrt pausiert";
                refreshControls();
                return;
            }
            Integer watts = demoRide || now - measurementAt < 2_500 ? metrics.watts() : null;
            speed = physics.advance(dt, watts == null ? 0 : watts, route.grade(distance), mass);
            distance = Math.min(route.length, distance + speed * dt);
            rideRecording.update(elapsedMs, Math.min(interval, 500), distance, watts, dummyMode ? dummyPulse() : livePulse);
            if (!demoRide) bluetooth.update(route.grade(distance), gear);
            if (distance >= route.length) {
                finishRide();
                return;
            }
            refreshData();
            ui.postDelayed(this, 200);
        }
    };

    private void pauseRide() {
        if (!running) return;
        running = false;
        ui.removeCallbacks(tick);
        if (!demoRide) bluetooth.pause();
        physics.reset();
        speed = 0;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        refreshControls();
        refreshData();
    }

    private void resetRide() {
        pauseRide();
        if (finishedRide != null) referenceRide = finishedRide;
        finishedRide = null;
        rideRecording = new RideRecording();
        distance = 0;
        speed = 0;
        elapsedMs = 0;
        gear = RidePhysics.DEFAULT_GEAR;
        physics.reset();
        if (map != null) map.fit();
    }

    private void finishRide() {
        finishedRide = rideRecording.finish(elapsedMs, route.length);
        if (routeId != null) {
            String completedRoute = routeId;
            RideRecording.Result result = finishedRide;
            fileReader.execute(() -> {
                try {
                    library.saveRide(completedRoute, result);
                } catch (RuntimeException e) {
                    android.util.Log.w("GPXRide", "Could not save ride comparison", e);
                    ui.post(() -> {
                        if (!isDestroyed() && finishedRide == result) toast("Fahrt konnte nicht gespeichert werden.");
                    });
                }
            });
        }
        pauseRide();
        feedback = "Ziel erreicht";
        refreshControls();
        if (visibleSubpage == null) showRideResult();
    }

    @Override public void shift(int direction) {
        int next = Math.max(RidePhysics.LOW_GEAR, Math.min(RidePhysics.HIGH_GEAR, gear + direction));
        if (next == gear) return;
        gear = next;
        if (running && !demoRide) bluetooth.update(route.grade(distance), gear);
        refreshControls();
        refreshData();
    }

    @Override public void metrics(BikeProtocol.Metrics value) {
        metrics = value;
        measurementAt = SystemClock.elapsedRealtime();
        if (!running) refreshData();
    }

    @Override public void trainer(String status, boolean ready) {
        trainerStatus = status;
        trainerReady = ready;
        if (!ready) {
            measurementAt = 0;
            if (running && !demoRide) pauseRide();
        }
        refreshControls();
        refreshData();
    }

    @Override public void controller(String status, boolean ready) {
        controllerStatus = status;
        controllerReady = ready;
        refreshControls();
    }

    @Override public void heartRateSensor(String status, boolean ready) {
        heartRateStatus = status;
        heartRateReady = ready;
        if (!ready) heartRate(0);
        refreshControls();
    }

    @Override public void heartRate(int bpm) {
        ui.removeCallbacks(clearHeartRate);
        if (!heartRateReady || bpm == 0) {
            clearHeartRate.run();
            return;
        }
        livePulse = bpm;
        heartRateValue.setText(format("%d", bpm));
        ui.postDelayed(clearHeartRate, HEART_RATE_TIMEOUT_MS);
    }

    private final Runnable clearHeartRate = () -> {
        livePulse = 0;
        heartRateValue.setText("—");
    };

    private int dummyPulse() {
        double bpm = 91 + metrics.watts() * 0.22 + 5 * Math.sin(elapsedMs / 25_000.0);
        return (int) Math.round(Math.min(185, bpm));
    }

    @Override public void controlLost(String message) {
        pauseRide();
        feedback = message + " Fahrt pausiert.";
        refreshControls();
    }

    private void refreshControls() {
        if (mainAction == null) return;
        int mapVisibility = route == null ? View.GONE : View.VISIBLE;
        positionLabel.setVisibility(mapVisibility);
        mapControls.setVisibility(mapVisibility);
        mapCredits.setVisibility(mapVisibility);
        profileZoom.setVisibility(route != null && route.hasElevation ? View.VISIBLE : View.GONE);
        elevation.setVisibility(route != null && route.hasElevation ? View.VISIBLE : View.GONE);
        mapEmpty.setVisibility(route == null ? View.VISIBLE : View.GONE);
        if (running) mainAction.setText("Pause");
        else if (importing) mainAction.setText("Lädt …");
        else if (route == null) mainAction.setText("Fahrt starten");
        else if (route != null && needsTrainer()) mainAction.setText("Trainer verbinden");
        else if (route != null && distance >= route.length) mainAction.setText("Neu starten");
        else if (distance > 0 && (!demoRide || !trainerReady)) mainAction.setText("Weiterfahren");
        else if (dummyMode) mainAction.setText("Testfahrt starten");
        else mainAction.setText(demoRoute && !trainerReady ? "Demo starten" : "Fahrt starten");
        mainAction.setEnabled(!importing && route != null);
        mainAction.setAlpha(mainAction.isEnabled() ? 1f : .45f);
        gearDown.setEnabled(gear > RidePhysics.LOW_GEAR);
        gearUp.setEnabled(gear < RidePhysics.HIGH_GEAR);
        gearDown.setAlpha(gearDown.isEnabled() ? 1f : .45f);
        gearUp.setAlpha(gearUp.isEnabled() ? 1f : .45f);
        boolean deviceConnected = trainerReady || controllerReady || heartRateReady;
        settingsButton.setTextColor(deviceConnected ? MINT : INK);
        refreshSettingsDevices();
        if (!feedback.isEmpty()) {
            notice.setText(feedback);
            notice.setTextColor(AMBER);
        } else if (dummyMode) {
            notice.setText(running ? "Dummy-Modus · simulierte Fahrdaten"
                : distance > 0 && distance < route.length ? "Dummy-Modus · pausiert" : "Dummy-Modus");
            notice.setTextColor(MINT);
        } else {
            String state = running
                ? (demoRide ? "Demo · simulierte Fahrdaten" : "Fahrt läuft")
                : (distance > 0 && route != null && distance < route.length ? "Pausiert"
                    : (trainerReady ? "Trainer bereit" : (demoRoute ? "Demo-Strecke · ohne Trainer fahrbar" : "Trainer nicht verbunden")));
            if (route == null && trainerStatus.equals("Nicht verbunden")) state = "GPX-Strecke und Trainer auswählen";
            else if (!running && !trainerReady && (!demoRoute || !trainerStatus.equals("Nicht verbunden"))) state = trainerStatus;
            notice.setText(state);
            notice.setTextColor(DIM);
        }
    }

    private boolean needsTrainer() {
        return !dummyMode && !trainerReady && (!demoRoute || elapsedMs > 0 && !demoRide);
    }

    private void refreshData() {
        if (powerValue == null) return;
        boolean measurement = running && demoRide ||
            trainerReady && measurementAt != 0 && SystemClock.elapsedRealtime() - measurementAt < 2_500;
        powerValue.setText(measurement ? format("%d", metrics.watts()) : "—");
        cadenceValue.setText(measurement ? format("%.0f", metrics.cadence()) : "—");
        if (dummyMode) {
            heartRateValue.setText(running ? format("%d", dummyPulse()) : "—");
        }
        speedValue.setText(format("%.1f", 3.6 * speed));
        gearValue.setText(format("%02d", gear));
        if (route == null) return;
        double grade = route.grade(distance);
        gradeValue.setText(format("%+.1f %%", Math.abs(grade) < 0.05 ? 0 : grade));
        remainingValue.setText(format("%.1f", Math.max(0, route.length - distance) / 1000));
        profileInfo.setText(route.hasElevation ? format("%.0f m", route.at(distance).elevation()) : "Keine Höhendaten");
        refreshClimb();
        long seconds = elapsedMs / 1000;
        positionLabel.setText(distance > 0 ? format("%.2f km  ·  %02d:%02d", distance / 1000, seconds / 60, seconds % 60) : "Start");
        map.progress(distance);
        elevation.progress(distance);
        refreshComparison();
    }

    private void refreshComparison() {
        if (referenceRide == null && finishedRide == null) {
            comparisonRow.setVisibility(View.GONE);
            map.comparison(Double.NaN);
            return;
        }
        comparisonRow.setVisibility(View.VISIBLE);
        comparisonResult.setVisibility(finishedRide == null ? View.GONE : View.VISIBLE);
        if (finishedRide != null) {
            comparisonInfo.setText(referenceRide == null ? "Fahrt abgeschlossen" : timeDifference());
            map.comparison(Double.NaN);
        } else if (elapsedMs == 0) {
            comparisonInfo.setText("Letzte Fahrt · " + duration(referenceRide.duration()));
            map.comparison(Double.NaN);
        } else {
            double ghost = referenceRide.distanceAt(elapsedMs);
            map.comparison(ghost);
            double gap = ghost - distance;
            comparisonInfo.setText(Math.abs(gap) < 3 ? "Letzte Fahrt · gleichauf"
                : format("Letzte Fahrt · %s %s", shortDistance(Math.abs(gap)), gap > 0 ? "voraus" : "zurück"));
        }
    }

    private String timeDifference() {
        long gap = finishedRide.duration() - referenceRide.duration();
        long seconds = Math.round(Math.abs(gap) / 1_000.0);
        if (seconds == 0) return "Gleiche Zeit wie zuletzt";
        String difference = seconds < 60 ? format("%d s", seconds) : duration(seconds * 1_000);
        return difference + (gap < 0 ? " schneller als zuletzt" : " langsamer als zuletzt");
    }

    private void showRideResult() {
        if (finishedRide == null) return;
        LinearLayout result = column();
        result.setPadding(dp(18), dp(8), dp(18), dp(14));
        boolean compare = referenceRide != null;
        addResultRow(result, "", "Diese Fahrt", compare ? "Letzte Fahrt" : null);
        addResultRow(result, "Fahrzeit", duration(finishedRide.duration()), compare ? duration(referenceRide.duration()) : null);
        addResultRow(result, "Ø Watt", displayMetric(finishedRide.watts()), compare ? displayMetric(referenceRide.watts()) : null);
        addResultRow(result, "Ø Puls", displayMetric(finishedRide.pulse()), compare ? displayMetric(referenceRide.pulse()) : null);
        new AlertDialog.Builder(this).setTitle(compare ? "Fahrtvergleich" : "Fahrt beendet")
            .setView(result).setPositiveButton("Schließen", null).show();
    }

    private void addResultRow(LinearLayout result, String metric, String current, String historic) {
        LinearLayout values = row();
        values.addView(text(metric, 13, DIM, false), weight(1));
        values.addView(text(current, 13, INK, true), weight(1));
        if (historic != null) values.addView(text(historic, 13, LAVENDER, true), weight(1));
        result.addView(values, top(-1, -2, 9));
    }

    private static String displayMetric(Integer value) {
        return value == null ? "—" : format("%d", value);
    }

    private static String duration(long millis) {
        long seconds = Math.round(millis / 1_000.0);
        return seconds >= 3_600 ? format("%d:%02d:%02d", seconds / 3_600, seconds / 60 % 60, seconds % 60)
            : format("%02d:%02d", seconds / 60, seconds % 60);
    }

    private void refreshClimb() {
        climbInfo.setVisibility(route.hasElevation ? View.VISIBLE : View.GONE);
        if (!route.hasElevation) return;
        Route.Climb next = route.nextClimb(distance);
        if (next == null) {
            climbInfo.setText("Kein weiterer Anstieg");
        } else if (distance < next.start()) {
            climbInfo.setText(format("Anstieg in %s · %s · Ø %.1f %%", shortDistance(next.start() - distance),
                shortDistance(next.end() - next.start()), next.averageGrade()));
        } else {
            climbInfo.setText(format("Anstieg · noch %s · Ø %.1f %%", shortDistance(next.end() - distance), next.averageGrade()));
        }
    }

    private static String shortDistance(double meters) {
        return meters >= 1_000 ? format("%.1f km", meters / 1_000) : format("%d m", Math.max(1, Math.round(meters)));
    }

    @Override protected void onStop() {
        pauseRide();
        super.onStop();
    }

    @Override protected void onDestroy() {
        ++loadGeneration;
        ui.removeCallbacksAndMessages(null);
        fileReader.execute(library::close);
        fileReader.shutdown();
        bluetooth.close();
        map.close();
        super.onDestroy();
    }

    private TextView addMetric(LinearLayout row, String label, int color, int size) {
        LinearLayout group = column();
        group.setGravity(Gravity.CENTER_VERTICAL);
        group.setPadding(dp(4), 0, 0, 0);
        TextView value = text("—", size, color, true);
        value.setSingleLine();
        value.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        value.setIncludeFontPadding(false);
        TextView caption = text(label, 10, DIM, false);
        caption.setSingleLine(true);
        group.addView(value);
        group.addView(caption);
        row.addView(group, weight(1));
        return value;
    }

    private Button button(String label, boolean primary, View.OnClickListener action) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextSize(13);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextColor(primary ? DARK_MINT : INK);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setPadding(dp(4), 0, dp(4), 0);
        button.setStateListAnimator(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
            shape(primary ? MINT : INSET, 11, primary ? 0 : OUTLINE), null));
        button.setOnClickListener(action);
        return button;
    }

    private Button mapButton(String label, String accessible, View.OnClickListener action) {
        Button result = button(label, false, action);
        result.setTextSize(19);
        result.setContentDescription(accessible);
        return result;
    }

    private TextView text(String value, int size, int shade, boolean strong) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(shade);
        view.setTypeface(Typeface.create(strong ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        return view;
    }

    private GradientDrawable shape(int color, int radius, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        if (stroke != 0) shape.setStroke(dp(1), stroke);
        return shape;
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private LinearLayout row() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.HORIZONTAL);
        return view;
    }

    private LinearLayout.LayoutParams weight(float weight) {
        return new LinearLayout.LayoutParams(0, -2, weight);
    }

    private LinearLayout.LayoutParams top(int width, int height, int margin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width, height);
        p.topMargin = dp(margin);
        return p;
    }

    private LinearLayout.LayoutParams start(int width, int height, int margin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width, height);
        p.setMarginStart(dp(margin));
        return p;
    }

    private int dp(double value) { return (int) Math.round(value * getResources().getDisplayMetrics().density); }
    private static String format(String pattern, Object... args) { return String.format(Locale.GERMANY, pattern, args); }
    private void toast(String text) { android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show(); }

}

