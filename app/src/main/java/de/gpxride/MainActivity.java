package de.gpxride;

import static de.gpxride.RideColors.ACCENT;
import static de.gpxride.RideColors.BACKGROUND;
import static de.gpxride.RideColors.DIM;
import static de.gpxride.RideColors.GHOST;
import static de.gpxride.RideColors.HINT;
import static de.gpxride.RideColors.INK;
import static de.gpxride.RideColors.INSET;
import static de.gpxride.RideColors.OUTLINE;
import static de.gpxride.RideColors.SURFACE;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Path;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.PathShape;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;

import de.gpxride.BikeBluetooth.DeviceKind;

import org.json.JSONException;

import java.io.IOException;
import java.io.InputStream;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntUnaryOperator;

public final class MainActivity extends Activity implements BikeBluetooth.Listener {
    private static final int AMBER = 0xfff1c888;
    private static final int START_GREEN = 0xff46cd76;
    private static final int SWITCH_GREEN = 0xff5fe188;
    private static final int START_EDGE = 0xff80eb9f;
    private static final int START_EDGE_HIGHLIGHT = 0xffe6ffec;
    private static final int START_ICON = 0xff102519;
    private static final long WIND_REFRESH_MS = 30 * 60_000L;
    private static final String WIND_SIMULATION_KEY = "windSimulation";
    private static final String[] WIND_DIRECTIONS = {"Norden", "Nordosten", "Osten", "Südosten",
        "Süden", "Südwesten", "Westen", "Nordwesten"};
    private static final int PICK_GPX = 1;
    private static final int PICK_WORLD = 4;
    private LinearLayout libraryActions;
    private static final int BT_PERMISSION = 2;
    private static final int ENABLE_BT = 3;
    private static final long HEART_RATE_TIMEOUT_MS = 5_000;
    private static final long POWER_TIMEOUT_MS = 2_500;
    private static final String HEART_RATE_ZONES_KEY = "heartRateZones";
    private static final String POWER_ZONES_KEY = "powerZones";
    private static final String FASTEST_GHOST_KEY = "fastestGhost";
    private static final String LAST_RIDE = "Letzte Fahrt";
    private static final String FASTEST_RIDE = "Schnellste Fahrt";
    private static final int RECORD_GREEN = 0xff79de8b;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService fileReader = Executors.newSingleThreadExecutor();
    private final ExecutorService weatherReader = Executors.newSingleThreadExecutor();
    private final RidePhysics physics = new RidePhysics();
    private final LivePowerAverage trainerPowerAverage = new LivePowerAverage();
    private final LivePowerAverage demoPowerAverage = new LivePowerAverage();
    private RideRecording rideRecording = new RideRecording();
    private final Map<DeviceKind, DeviceRow> settingsDevices = new EnumMap<>(DeviceKind.class);
    private BikeBluetooth bluetooth;
    private RouteLibrary library;
    private SharedPreferences prefs, riders, sharedSegments;
    private int riderId;
    private TextView riderLabel, riderAvatar;
    private LinearLayout ridePage, settingsPage, libraryPage, libraryRows, visibleSubpage, body, mapColumn, dataColumn;
    private LinearLayout profilePage, displayPage;
    private LinearLayout resultPage, resultActions, resultReturnPage;
    private LinearLayout statisticsPage, statisticsContent;
    private LinearLayout savedRidesPage, savedRidesList;
    private LinearLayout rideChoicePage, workoutListPage, workoutCategoryPage, workoutCategoryContent,
        workoutPreviewPage, workoutPreviewContent, workoutPreviewActions,
        workoutWorldPage, workoutWorldContent, workoutWorldActions;
    private TextView workoutCategoryHeading;
    private LinearLayout workoutPanel, workoutDashboard;
    private LinearLayout workoutIntervalCard, workoutCircuitCard, workoutFloatActions, workoutHudFocus, workoutHudBottom;
    private ScrollView workoutListScroll, workoutCategoryScroll, workoutPreviewScroll, workoutWorldScroll, workoutRideScroll;
    private TextView workoutBlock, workoutCountdown, workoutTotalRemaining, workoutNext, workoutHint, workoutStatus, workoutProgress;
    private TextView workoutTarget, workoutPower, workoutCadence, workoutHeartRate, workoutSceneLoading, workoutWorldName;
    private TextView workoutHudBlock, workoutHudClock, workoutHudTotalRemaining, workoutHudTarget, workoutHudPower, workoutHudCadence;
    private TextView workoutHudHeartRate, workoutHudNotice, workoutHudLap, workoutHudNext;
    private Button workoutAction, workoutEnd, workoutExpand;
    private Drawable workoutPlayIcon, workoutPauseIcon, workoutActionIdle, workoutActionStart;
    private FrameLayout workoutWorldView, workoutOverlay;
    private RoadView workoutRoad;
    private RoadView.Model workoutModel;
    private WorkoutWorld workoutWorld = WorkoutWorld.DEFAULT;
    private boolean workout3d;
    private double workoutPreviewMeters;
    private WorkoutProfile workoutProfile, workoutHudProfile;
    private WorkoutProfile.Circuit workoutCircuit;
    private Workout.Session workout;
    private Workout.Plan savedRidesWorkout;
    private LinearLayout savedRidesReturnPage;
    private ScrollView landscapeData, settingsScroll, libraryScroll;
    private ScrollView profileScroll, displayScroll, savedRidesScroll;
    private static final String[] RESULT_TABS = {"Übersicht", "Leistung", "Herzfrequenz"};
    private final ScrollView[] resultSlides = new ScrollView[RESULT_TABS.length];
    private final Button[] resultTabs = new Button[RESULT_TABS.length];
    private int resultSlide;
    private ScrollView statisticsScroll;
    private RouteMap map;
    private RoadView road;
    private ElevationView elevation;
    private PowerZoneBar powerZoneBar;
    private View mapReadout, mapControls, mapCredits, mapEmpty;
    private static final int HUD_BACKGROUND = 0xa01c2229;
    private Button viewMode, expand;
    private LinearLayout toolbar, hud, hudFooter;
    private FrameLayout overlays;
    private TextView hudNotice;
    private boolean fullscreen;
    private boolean fullscreenWorkout;
    private OnBackInvokedCallback fullscreenBack;
    private ElevationView hudProfile;
    private TextView hudGrade, hudPosition, hudRemaining, hudElevation;
    private final java.util.Map<TextView, TextView> hudValues = new java.util.HashMap<>();
    private Drawable mapIcon;
    private View windBadge, windArrow;
    private LinearLayout rideActions;
    private TextView windText, windCredit, osmCredit;
    private TextView title, summary, positionLabel, routeMetrics, notice, profileInfo, climbInfo;
    private TextView resultSubtitle;
    private Button settingsButton;
    private View settingsDemo, settingsHistory, historyDivider;
    private TextView profileSummary;
    private EditText massInput;
    private Button mainAction, stopAction;
    private Drawable playIcon, pauseIcon;
    private Drawable startActionBackground, idleActionBackground;
    private GradientDrawable startActionShape;
    private ValueAnimator startActionPulse;
    private boolean startAttentionVisible;
    private Button profileZoom, manageSegments;
    private TextView powerValue, cadenceValue, speedValue, speedCaption, gearValue, averagePowerValue, averagePowerCaption, energyValue;
    private TextView heartRateValue;
    private HeartRateZones heartRateZones;
    private HeartRateEditor heartRateEditor;
    private PowerZones powerZones;
    private PowerZoneEditor powerZoneEditor;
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
    private boolean averagePowerPerKg;
    private int speedInfo;
    private boolean roadMode;
    private boolean showGhost;
    private boolean fastestGhost;
    private boolean windSimulation;
    private RouteWind routeWind;
    private Future<?> windRequest;
    private int windRequestGeneration;
    private long windFetchedAt;
    private double rideHeadwind;
    private DeviceKind pendingDevice = DeviceKind.TRAINER;
    private int loadGeneration;
    private double mass, distance, speed, maxSpeed;
    private long elapsedMs, tickAt, startedAt, measurementAt, powerAt;
    private BikeProtocol.Metrics metrics = new BikeProtocol.Metrics(0, 0);
    private int gear = RidePhysics.DEFAULT_GEAR;
    private int trainerWatts, livePulse;
    private RideRecording.PreviousRides previousRides = RideRecording.PreviousRides.EMPTY;
    private RideRecording.Result finishedRide;
    private boolean rideSaved;
    private Long savedRideId;
    private RideDecision rideDecision;
    private boolean savingResult;
    private String trainerStatus = "Nicht verbunden";
    private String controllerStatus = "Nicht verbunden";
    private String heartRateStatus = "Nicht verbunden";
    private String feedback = "";

    private record DeviceRow(String name, TextView status, Button action) {}
    private record RideComparison(long duration, Integer watts, Integer pulse) {
        static RideComparison from(RideRecording.Result ride) {
            return ride == null ? null : new RideComparison(ride.duration(), ride.watts(), ride.pulse());
        }
    }

    private record RideDecision(boolean canCancel, Runnable next, RideRecording.Result result,
                                boolean completed, Double energy, Workout.Summary workoutSummary) {}
    private interface RouteLoader { RouteLibrary.Imported load() throws Exception; }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        riders = getSharedPreferences("riders", MODE_PRIVATE);
        riderId = riders.getInt("active", 1);
        prefs = getSharedPreferences("ride-" + riderId, MODE_PRIVATE);
        sharedSegments = getSharedPreferences("shared-segments", MODE_PRIVATE);
        segmentSounds = new SegmentSounds(this, prefs.getBoolean("segmentSounds", true));
        showGhost = prefs.getBoolean("showGhost", true);
        fastestGhost = prefs.getBoolean(FASTEST_GHOST_KEY, false);
        windSimulation = prefs.getBoolean(WIND_SIMULATION_KEY, false);
        heartRateZones = HeartRateZones.restore(prefs.getString(HEART_RATE_ZONES_KEY, null));
        powerZones = PowerZones.restore(prefs.getString(POWER_ZONES_KEY, null));
        mass = prefs.getFloat("mass", (float) RidePhysics.DEFAULT_MASS);
        bluetooth = new BikeBluetooth(this, this);
        library = new RouteLibrary(this, riderId);
        OfflineRoadJob.schedule(this, null);
        OfflineRoadJob.status(this).registerOnSharedPreferenceChangeListener(offlineListener);
        demoAvailable = hasDemoAsset();
        dummyMode = getPackageName().equals("de.gpxride.dummy");
        setupScreen();
        fileReader.execute(this::removeUnusedWorlds);
        String savedId = prefs.getString("lastLibraryRoute", null);
        String legacy = prefs.getString("lastRoute", null);
        Uri incoming = state == null ? routeIntent(getIntent()) : null;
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
            if (fullscreen) {
                view.setPadding(0, 0, 0, 0);
            } else {
                view.setPadding(bars.left, bars.top + dp(10), bars.right, bottom + dp(10));
            }
            if (overlays != null)
                applyHudInsets(overlays, fullscreen && !fullscreenWorkout, bars, bottom);
            if (workoutOverlay != null)
                applyHudInsets(workoutOverlay, fullscreenWorkout, bars, bottom);
            return insets;
        });
        setContentView(root);
        ridePage = column();
        root.addView(ridePage, new FrameLayout.LayoutParams(-1, -1));

        toolbar = row();
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        ridePage.addView(toolbar, top(-1, dp(48), 0));
        LinearLayout routeName = column();
        title = text("", 19, INK, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        summary = text(riderName(riderId), 12, DIM, false);
        summary.setSingleLine(true);
        summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
        routeName.addView(title);
        routeName.addView(summary);
        toolbar.addView(routeName, weight(1));
        Button rideChoice = button("Fahrt wählen", false, view -> showSubpage(rideChoicePage));
        rideChoice.setPadding(dp(10), 0, dp(10), 0);
        toolbar.addView(rideChoice, start(-2, dp(44), 8));
        settingsButton = button("", false, view -> showSettings());
        settingsButton.setForegroundGravity(Gravity.CENTER);
        settingsButton.setForeground(RideIcon.SETTINGS.draw(dp(25), INK));
        settingsButton.setContentDescription("Einstellungen öffnen");
        toolbar.addView(settingsButton, start(dp(48), dp(46), 8));
        body = column();
        LinearLayout.LayoutParams bodySize = new LinearLayout.LayoutParams(-1, 0, 1);
        bodySize.topMargin = dp(8);
        toolbar.setPadding(dp(16), 0, dp(16), 0);
        ridePage.addView(body, bodySize);
        mapColumn = column();
        dataColumn = column();
        landscapeData = new ScrollView(this);
        landscapeData.setVerticalScrollBarEnabled(false);
        createMap();
        createSegments();
        createData();
        createHud();
        createSettings();
        root.addView(settingsPage, new FrameLayout.LayoutParams(-1, -1));
        createProfileSettings();
        root.addView(profilePage, new FrameLayout.LayoutParams(-1, -1));
        createDisplaySettings();
        root.addView(displayPage, new FrameLayout.LayoutParams(-1, -1));
        heartRateEditor = new HeartRateEditor();
        root.addView(heartRateEditor.page, new FrameLayout.LayoutParams(-1, -1));
        powerZoneEditor = new PowerZoneEditor();
        root.addView(powerZoneEditor.page, new FrameLayout.LayoutParams(-1, -1));
        createLibrary();
        root.addView(libraryPage, new FrameLayout.LayoutParams(-1, -1));
        createWorkoutPages();
        root.addView(rideChoicePage, new FrameLayout.LayoutParams(-1, -1));
        root.addView(workoutListPage, new FrameLayout.LayoutParams(-1, -1));
        root.addView(workoutPreviewPage, new FrameLayout.LayoutParams(-1, -1));
        root.addView(workoutWorldPage, new FrameLayout.LayoutParams(-1, -1));
        root.addView(workoutCategoryPage, new FrameLayout.LayoutParams(-1, -1));
        createWorkoutPanel();
        createResultPage();
        root.addView(resultPage, new FrameLayout.LayoutParams(-1, -1));
        createStatisticsPage();
        root.addView(statisticsPage, new FrameLayout.LayoutParams(-1, -1));
        createSavedRidesPage();
        root.addView(savedRidesPage, new FrameLayout.LayoutParams(-1, -1));
        for (int i = 0; i < root.getChildCount(); i++) {
            View page = root.getChildAt(i);
            if (page == ridePage) continue;
            var margins = (FrameLayout.LayoutParams) page.getLayoutParams();
            margins.setMarginStart(dp(16));
            margins.setMarginEnd(dp(16));
        }
        root.addView(celebration, new FrameLayout.LayoutParams(-1, -1));
        sizeColumns();
        refreshControls();
        refreshData();
    }

    private LinearLayout segmentBar;
    private final Segments.Approach approach = new Segments.Approach();
    private TextView segmentName, segmentStatus, segmentDetail;
    private SegmentProgress segmentProgress;
    private List<Segments.Section> sections = List.of();
    private Segments.History segmentHistory = new Segments.History();
    private boolean segmentActive;
    private double segmentGhost;
    private int historyGeneration;
    private boolean historyReady;
    private SegmentSounds segmentSounds;
    private SegmentCelebration celebration;
    private Segments.Cues cues = new Segments.Cues();
    private boolean rideUiVisible;
    private final Segments.Cues.Listener segmentEvents = new Segments.Cues.Listener() {
        @Override public void beep() { if (rideUiVisible) segmentSounds.beep(); }
        @Override public void approaching() {
            celebration.dismiss();
            segmentSounds.stopReward();
        }
        @Override public void start() {
            approaching();
            if (rideUiVisible) segmentSounds.start();
        }
        @Override public void finish(Segments.Section s, Segments.Section next) {
            if (!rideUiVisible) return;
            segmentSounds.finish();
            long end = rideRecording.crossing(s.end(), elapsedMs, distance);
            long begin = rideRecording.crossing(s.start(), elapsedMs, distance);
            if (end <= begin || !historyReady || (next != null && next.start() - distance <= speed * 5)) return;
            long now = System.currentTimeMillis();
            var ranking = segmentHistory.rank(s, end - begin, now);
            celebration.show(s, end - begin, ranking, now);
            segmentSounds.reward(ranking.award());
        }
    };

    private void createSegments() {
        segmentBar = column();
        segmentBar.setVisibility(View.GONE);
        segmentBar.setBackground(shape(SURFACE, 12, 0));
        segmentBar.setPadding(dp(10), dp(6), dp(10), dp(5));
        LinearLayout content = row();
        content.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout labels = column();
        LinearLayout line = row();
        line.setGravity(Gravity.CENTER_VERTICAL);
        segmentName = text("", 14, ACCENT, true);
        segmentName.setSingleLine();
        segmentName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        segmentStatus = text("", 17, INK, true);
        line.addView(segmentName, weight(1));
        line.addView(segmentStatus, start(-2, -2, 4));
        labels.addView(line);
        segmentDetail = text("", 13, DIM, false);
        labels.addView(segmentDetail);
        content.addView(labels, weight(1));
        segmentBar.addView(content);
        segmentProgress = new SegmentProgress(this);
        segmentBar.addView(segmentProgress, top(-1, dp(10), 1));
        mapColumn.addView(segmentBar, top(-1, -2, 6));
    }

    private void showSegments() {
        if (route == null || importing) return;
        new SegmentEditor(this, route, sections, segmentHistory, rideInProgress() ? null : updated -> {
            sharedSegments.edit().putString(segmentKey(routeId), SegmentEditor.encode(updated)).apply();
            setSegments(updated);
            refreshData();
        }).show();
    }

    private static String segmentKey(String id) {
        return id == null ? "demo" : id;
    }

    private void setSegments(List<Segments.Section> value) {
        historyReady = false;
        cues = new Segments.Cues();
        celebration.dismiss();
        sections = value;
        elevation.segments(value);
        hudProfile.segments(value);
        road.segments(value);
        segmentHistory = new Segments.History();
        int request = ++historyGeneration;
        String id = routeId;
        fileReader.execute(() -> {
            try {
                var history = library.segmentHistory(id, value);
                ui.post(() -> {
                    if (isDestroyed() || request != historyGeneration) return;
                    segmentHistory = history;
                    historyReady = true;
                    refreshData();
                });
            } catch (RuntimeException e) {
                android.util.Log.w("GPXRide", "Could not load segment times", e);
                ui.post(() -> {
                    if (!isDestroyed() && request == historyGeneration) toast("Segmentzeiten nicht verfügbar.");
                });
            }
        });
    }

    private void refreshSegments() {
        segmentActive = false;
        segmentGhost = Double.NaN;
        Segments.Section s = null;
        for (var section : sections) {
            if (section.end() > distance) { s = section; break; }
        }
        map.segments(sections);
        int seconds = approach.secondsToStart(s, distance);
        boolean preview = seconds > 0;
        if (s == null || finishedRide != null || elapsedMs == 0 || (!preview && distance < s.start())) {
            segmentBar.setVisibility(View.GONE);
            return;
        }
        segmentBar.setVisibility(View.VISIBLE);
        segmentProgress.setVisibility(preview ? View.GONE : View.VISIBLE);
        segmentDetail.setVisibility(preview ? View.GONE : View.VISIBLE);
        segmentDetail.setTextColor(DIM);
        int color = s.type().color;
        segmentName.setTextColor(color);
        segmentName.setText(s.title());
        segmentStatus.setTextColor(seconds <= 10 ? color : INK);
        if (preview) {
            segmentStatus.setText(seconds < 60 ? format("Start in ca. %d s", seconds)
                : format("Start in ca. %d:%02d min", seconds / 60, seconds % 60));
            return;
        }
        var reference = (fastestGhost ? segmentHistory.best : segmentHistory.last).get(s);
        segmentActive = true;
        long time = elapsedMs - rideRecording.crossing(s.start(), elapsedMs, distance);
        segmentStatus.setText(format("Noch %,d m", (int) Math.ceil(s.end() - distance)));
        String line = Segments.clock(time) + "  ·  " + s.length() + " m";
        if (showGhost && reference != null) {
            segmentGhost = reference.ghost(time);
            long gap = reference.gap(time, distance);
            line += "  ·  " + (Math.abs(gap) < 50 ? "gleichauf"
                : format("%.1f s %s", Math.abs(gap) / 1000.0, gap < 0 ? "vorn" : "zurück"));
            segmentDetail.setTextColor(GHOST);
        }
        segmentDetail.setText(line);
        segmentProgress.update(s, distance, segmentGhost);
    }

    private void createMap() {
        FrameLayout surface = new FrameLayout(this);
        celebration = new SegmentCelebration(this, surface);
        surface.setBackgroundColor(SURFACE);
        surface.setClipToOutline(true);
        map = new RouteMap(this);
        surface.addView(map, new FrameLayout.LayoutParams(-1, -1));
        road = new RoadView(this, () -> {
            refreshRideView();
            refreshWindBadge();
        });
        surface.addView(road, new FrameLayout.LayoutParams(-1, -1));

        overlays = new FrameLayout(this);
        surface.addView(overlays, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout readout = column();
        mapReadout = readout;
        readout.setBackground(shape(0xf01b1e22, 10, 0));
        readout.setPadding(dp(10), dp(6), dp(10), dp(6));
        positionLabel = text("Start", 11, DIM, false);
        routeMetrics = text("", 13, INK, true);
        readout.addView(positionLabel);
        readout.addView(routeMetrics, top(-2, -2, 2));
        FrameLayout.LayoutParams labelSize = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        labelSize.topMargin = dp(10);
        labelSize.setMarginStart(dp(10));
        labelSize.setMarginEnd(dp(84));
        overlays.addView(readout, labelSize);

        LinearLayout viewControls = column();
        viewControls.setGravity(Gravity.END);
        viewMode = button("3D", false, v -> {
            roadMode = !roadMode;
            refreshRideView();
            refreshWindBadge();
        });
        mapIcon = foldedMapIcon();
        viewMode.setForegroundGravity(Gravity.CENTER);
        LinearLayout modes = row();
        modes.setBaselineAligned(false);
        expand = mapButton("", "Vollbild", v -> toggleFullscreen());
        expand.setForegroundGravity(Gravity.CENTER);
        var expandSize = new LinearLayout.LayoutParams(dp(44), dp(44));
        expandSize.setMarginEnd(dp(4));
        modes.addView(expand, expandSize);
        modes.addView(viewMode, new LinearLayout.LayoutParams(dp(44), dp(44)));
        viewControls.addView(modes, top(-2, -2, 0));
        LinearLayout mapButtons = column();
        mapControls = mapButtons;
        mapButtons.addView(mapButton("+", "Karte vergrößern", v -> map.zoomBy(1)), top(dp(44), dp(44), 0));
        mapButtons.addView(mapButton("−", "Karte verkleinern", v -> map.zoomBy(-1)), top(dp(44), dp(44), 4));
        mapButtons.addView(mapButton("⊙", "Position oder gesamte Strecke anzeigen", v -> {
            if (running || distance > 0) map.follow();
            else map.fit();
        }), top(dp(44), dp(44), 4));
        viewControls.addView(mapButtons, top(-2, -2, 4));
        FrameLayout.LayoutParams mapButtonsSize = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.TOP);
        mapButtonsSize.setMargins(0, dp(10), dp(10), 0);
        overlays.addView(viewControls, mapButtonsSize);

        LinearLayout credits = row();
        mapCredits = credits;
        windCredit = mapCredit("Open-Meteo", "https://open-meteo.com/en/license");
        credits.addView(windCredit);
        osmCredit = osmAttribution();
        credits.addView(osmCredit, start(-2, -2, 4));
        FrameLayout.LayoutParams creditSize = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.BOTTOM);
        creditSize.setMargins(0, 0, dp(5), dp(5));
        overlays.addView(credits, creditSize);

        LinearLayout wind = row();
        windBadge = wind;
        wind.setGravity(Gravity.CENTER_VERTICAL);
        wind.setBackground(shape(0xf01b1e22, 10, 0));
        wind.setPadding(dp(8), dp(5), dp(8), dp(5));
        wind.setFocusable(true);
        wind.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        windArrow = new View(this);
        Path arrow = new Path();
        arrow.moveTo(10, 2);
        arrow.lineTo(17, 15);
        arrow.lineTo(10, 12);
        arrow.lineTo(3, 15);
        arrow.close();
        windArrow.setBackground(centeredIcon(arrow, 20));
        wind.addView(windArrow, new LinearLayout.LayoutParams(dp(20), dp(20)));
        windText = text("", 12, INK, true);
        windText.setPadding(dp(3), 0, 0, 0);
        windText.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        wind.addView(windText);
        FrameLayout.LayoutParams windSize = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.BOTTOM);
        windSize.setMarginEnd(dp(10));
        windSize.bottomMargin = dp(28);
        overlays.addView(wind, windSize);

        mainAction = mapButton("", "Fahrt starten", v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            toggleRide();
        });
        mainAction.setElevation(dp(5));
        mainAction.setForegroundGravity(Gravity.CENTER);
        playIcon = rideActionIcon(false);
        playIcon.setTint(START_ICON);
        pauseIcon = rideActionIcon(true);
        idleActionBackground = mainAction.getBackground();
        startActionShape = shape(START_GREEN, 26, 0);
        startActionShape.setStroke(dp(2), START_EDGE);
        startActionBackground = new RippleDrawable(ColorStateList.valueOf(0x33102519), startActionShape, null);
        startActionPulse = ValueAnimator.ofArgb(START_EDGE, START_EDGE_HIGHLIGHT, START_EDGE);
        startActionPulse.setDuration(1_800);
        startActionPulse.setRepeatCount(2);
        startActionPulse.addUpdateListener(animation -> startActionShape.setStroke(dp(2), (int) animation.getAnimatedValue()));
        rideActions = row();
        rideActions.setGravity(Gravity.CENTER_VERTICAL);
        rideActions.addView(mainAction, new LinearLayout.LayoutParams(dp(50), dp(50)));
        stopAction = mapButton("", "Fahrt beenden", v -> {
            if (canEndPausedRide()) showRideDecision(true, null);
        });
        stopAction.setForegroundGravity(Gravity.CENTER);
        stopAction.setTooltipText("Fahrt beenden");
        stopAction.setForeground(stopIcon());
        rideActions.addView(stopAction, start(dp(44), dp(44), 6));
        FrameLayout.LayoutParams actionSize = new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.BOTTOM);
        actionSize.setMarginStart(dp(10));
        actionSize.bottomMargin = dp(28);
        overlays.addView(rideActions, actionSize);
        surface.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) ->
            positionRideControls(roadMode && road.ready()));

        mapEmpty = button("GPX öffnen", true, v -> chooseGpx());
        overlays.addView(mapEmpty, new FrameLayout.LayoutParams(dp(144), dp(46), Gravity.CENTER));
        mapColumn.addView(surface, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private TextView osmAttribution() {
        return mapCredit("© OpenStreetMap-Mitwirkende", "https://www.openstreetmap.org/copyright");
    }

    private TextView mapCredit(String label, String url) {
        TextView credit = text(label, 10, INK, false);
        credit.setBackground(shape(0xcd101214, 5, 0));
        credit.setPadding(dp(5), dp(3), dp(5), dp(3));
        credit.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (android.content.ActivityNotFoundException ignored) {
                toast(url);
            }
        });
        return credit;
    }

    private void createData() {
        LinearLayout stats = column();
        stats.setBackground(shape(SURFACE, 16, 0));
        stats.setPadding(dp(8), dp(8), dp(8), dp(5));
        LinearLayout live = row();
        live.setGravity(Gravity.CENTER_VERTICAL);
        live.setBaselineAligned(false);
        LinearLayout currentPower = row();
        powerValue = addMetric(currentPower, "Watt", INK, 56, RideIcon.POWER);
        live.addView(currentPower, weight(1));

        LinearLayout pulse = row();
        heartRateValue = addMetric(pulse, "Puls", INK, 42, RideIcon.HEART);
        live.addView(metricRule(), dp(1), dp(60));
        live.addView(pulse, weight(1));
        live.addView(metricRule(), dp(1), dp(60));

        LinearLayout pace = column();
        LinearLayout speedRow = row();
        LinearLayout speedGroup = addMetricGroup(speedRow, "km/h", INK, 26, null, v -> cycleSpeedInfo());
        speedValue = (TextView) speedGroup.getChildAt(0);
        speedCaption = (TextView) speedGroup.getChildAt(1);
        pace.addView(speedRow);
        LinearLayout cadenceRow = row();
        cadenceValue = addMetric(cadenceRow, "rpm", INK, 26);
        pace.addView(cadenceRow, top(-1, -2, 6));
        live.addView(pace, weight(1));
        stats.addView(live);

        FrameLayout separator = new FrameLayout(this);
        View divider = new View(this);
        divider.setBackgroundColor(OUTLINE);
        separator.addView(divider, new FrameLayout.LayoutParams(-1, dp(1)));
        powerZoneBar = new PowerZoneBar(this);
        powerZoneBar.setBackground(shape(OUTLINE, 3, 0));
        powerZoneBar.setClipToOutline(true);
        separator.addView(powerZoneBar, new FrameLayout.LayoutParams(-1, dp(6)));
        stats.addView(separator, top(-1, -2, 7));
        LinearLayout totals = row();
        LinearLayout averagePowerGroup = addMetricGroup(totals, "Ø Watt", INK, 22, null, v -> toggleAveragePowerUnit());
        averagePowerValue = (TextView) averagePowerGroup.getChildAt(0);
        averagePowerCaption = (TextView) averagePowerGroup.getChildAt(1);
        energyValue = addMetric(totals, "kJ", INK, 22);
        gearValue = addMetric(totals, "Gang", INK, 22);
        stats.addView(totals, top(-1, -2, 5));
        dataColumn.addView(stats);

        LinearLayout profile = column();
        profile.setBackground(shape(SURFACE, 14, 0));
        profile.setPadding(dp(10), dp(6), dp(10), dp(4));
        LinearLayout profileHeader = row();
        profileHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView profileLabel = text("", 12, INK, true);
        profileLabel.setCompoundDrawablesWithIntrinsicBounds(RideIcon.CLIMB.draw(dp(16), INK), null, null, null);
        profileLabel.setContentDescription("Höhenprofil");
        profileHeader.addView(profileLabel, weight(1));
        profileInfo = text("", 11, DIM, false);
        profileHeader.addView(profileInfo);
        manageSegments = button("Segmente", false, v -> showSegments());
        manageSegments.setPadding(dp(4), 0, dp(4), 0);
        manageSegments.setTextSize(12);
        profileHeader.addView(manageSegments, start(dp(76), dp(36), 8));
        profileZoom = button("1 km", false, v -> {
            profileDetail = !profileDetail;
            elevation.detail(profileDetail);
            elevation.setLayoutParams(top(-1, dp(profileDetail ? 82 : 56), 0));
            profileZoom.setText(profileDetail ? "Gesamt" : "1 km");
            profileZoom.setContentDescription(profileDetail ? "Ganzes Höhenprofil anzeigen" : "Nächsten Kilometer anzeigen");
        });
        profileZoom.setContentDescription("Nächsten Kilometer anzeigen");
        profileHeader.addView(profileZoom, start(dp(63), dp(36), 8));
        profile.addView(profileHeader);
        elevation = createRideProfile();
        profile.addView(elevation, top(-1, dp(56), 0));
        climbInfo = text("", 12, INK, true);
        climbInfo.setVisibility(View.GONE);
        profile.addView(climbInfo, top(-1, -2, 3));
        dataColumn.addView(profile, top(-1, -2, 7));

        comparisonRow = row();
        comparisonRow.setGravity(Gravity.CENTER_VERTICAL);
        comparisonInfo = text("", 12, GHOST, true);
        comparisonRow.addView(comparisonInfo, weight(1));
        comparisonResult = button("Ergebnis", false, v -> showRideResult());
        comparisonRow.addView(comparisonResult, start(dp(86), dp(36), 8));
        comparisonRow.setVisibility(View.GONE);
        dataColumn.addView(comparisonRow, top(-1, -2, 5));

        notice = text("", 12, DIM, false);
        notice.setMinHeight(dp(24));
        notice.setGravity(Gravity.CENTER_VERTICAL);
        dataColumn.addView(notice, top(-1, -2, 4));
    }

    private ElevationView createRideProfile() {
        ElevationView profile = new ElevationView(this);
        profile.startPins(section -> new SegmentEditor(this, route, List.of(section), segmentHistory, null)
            .showDetails());
        return profile;
    }

    private void createHud() {
        hud = row();
        hud.setBaselineAligned(false);
        hud.setVisibility(View.GONE);
        addHudMetric(powerValue, "Watt", 24);
        addHudMetric(heartRateValue, "Puls", 21);
        addHudMetric(cadenceValue, "rpm", 19);
        addHudMetric(speedValue, "km/h", 24);
        hudGrade = addHudMetric(null, "Steigung", 19);
        addHudMetric(gearValue, "Gang", 19);
        addHudMetric(averagePowerValue, "Ø Watt", 19);
        addHudMetric(energyValue, "kJ", 19);
        var bounds = new FrameLayout.LayoutParams(-1, dp(48), Gravity.TOP);
        bounds.setMargins(dp(6), dp(8), dp(110), 0);
        overlays.addView(hud, bounds);

        hudFooter = row();
        hudFooter.setVisibility(View.GONE);
        hudFooter.setGravity(Gravity.CENTER_VERTICAL);
        hudFooter.setBackground(shape(HUD_BACKGROUND, 12, 0));
        hudFooter.setPadding(dp(12), 0, dp(12), 0);
        hudPosition = text("", 14, INK, true);
        hudFooter.addView(hudPosition);
        hudProfile = createRideProfile();
        var graph = new LinearLayout.LayoutParams(0, -1, 1);
        graph.setMargins(dp(10), 0, dp(10), 0);
        hudFooter.addView(hudProfile, graph);
        hudElevation = text("", 13, INK, false);
        hudRemaining = text("", 14, INK, true);
        hudFooter.addView(hudElevation);
        hudFooter.addView(hudRemaining, start(-2, -2, 12));
        var footerBounds = new FrameLayout.LayoutParams(-1, dp(50), Gravity.BOTTOM);
        footerBounds.setMargins(dp(10), 0, dp(10), dp(8));
        overlays.addView(hudFooter, footerBounds);
        hudNotice = text("", 13, AMBER, true);
        hudNotice.setBackground(shape(0xdd101419, 10, 0));
        hudNotice.setPadding(dp(10), dp(6), dp(10), dp(6));
        hudNotice.setVisibility(View.GONE);
        overlays.addView(hudNotice, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        expand.setForeground(fullscreenIcon(false));
    }

    private TextView addHudMetric(TextView source, String label, int size) {
        return addHudMetric(hud, source, label, size);
    }

    private TextView addHudMetric(LinearLayout metrics, TextView source, String label, int size) {
        LinearLayout cell = column();
        cell.setGravity(Gravity.CENTER);
        cell.setBackground(shape(HUD_BACKGROUND, 10, 0));
        TextView value = text("", size, INK, true);
        value.setGravity(Gravity.CENTER);
        value.setMaxLines(1);
        value.setAutoSizeTextTypeUniformWithConfiguration(11, size, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        cell.addView(value, new LinearLayout.LayoutParams(-1, dp(29)));
        TextView caption = text(label, 11, 0xffe1e6eb, false);
        caption.setSingleLine();
        caption.setGravity(Gravity.CENTER);
        cell.addView(caption, top(-2, -2, 0));
        if (source != null) hudValues.put(source, value);
        if (source == speedValue || source == averagePowerValue) {
            addSwapHint(caption, 0xffbcc7d2);
            boolean pace = source == speedValue;
            hudValues.put(pace ? speedCaption : averagePowerCaption, caption);
            cell.setOnClickListener(v -> {
                if (pace) cycleSpeedInfo();
                else toggleAveragePowerUnit();
            });
        }
        var params = new LinearLayout.LayoutParams(0, -1, size == 24 ? 1.18f : 1);
        params.setMarginStart(dp(4));
        metrics.addView(cell, params);
        return value;
    }

    private void mirrorMetric(TextView source, TextView target) {
        if (!source.getText().equals(target.getText())) {
            if (source == gearValue && target.length() > 0) {
                target.setScaleX(1.35f);
                target.setScaleY(1.35f);
                target.animate().scaleX(1).scaleY(1).setDuration(450).start();
            }
            target.setText(source.getText());
        }
        if (source == speedCaption || source == averagePowerCaption) return;
        if (source.getCurrentTextColor() != target.getCurrentTextColor())
            target.setTextColor(source.getCurrentTextColor());
    }

    private void updateHud() {
        hudValues.forEach(this::mirrorMetric);
        double grade = route.grade(distance);
        hudGrade.setText(format("%+.1f%%", Math.abs(grade) < 0.05 ? 0 : grade));
        hudGrade.setTextColor(ElevationView.gradeColor(grade));
        hudPosition.setText(distance > 0 ? positionLabel.getText() : "");
        double km = Math.max(0, route.length - distance) / 1000;
        hudRemaining.setText(format(km < 1 ? "Rest %.2f km" : "Rest %.1f km", km));
        hudElevation.setText(route.hasElevation ? profileInfo.getText() : "");
        hudProfile.setVisibility(route.hasElevation ? View.VISIBLE : View.INVISIBLE);
        hudProfile.progress(distance);
    }

    private Drawable fullscreenIcon(boolean collapse) {
        Path path = new Path();
        for (int x : new int[]{1, -1}) for (int y : new int[]{1, -1}) {
            float left = 12 - x * (collapse ? 3 : 9);
            float top = 12 - y * (collapse ? 3 : 9);
            float dx = collapse ? -x : x, dy = collapse ? -y : y;
            path.moveTo(left, top);
            path.rLineTo(7 * dx, 0);
            path.rLineTo(0, 2 * dy);
            path.rLineTo(-5 * dx, 0);
            path.rLineTo(0, 5 * dy);
            path.rLineTo(-2 * dx, 0);
            path.close();
        }
        return centeredIcon(path, 24);
    }

    private void toggleFullscreen() {
        prefs.edit().putBoolean(workout == null ? "fullscreen3d" : "workoutFullscreen3d", !fullscreen).apply();
        refreshRideView();
    }

    private void setFullscreen(boolean enabled) {
        boolean training = enabled && workout != null;
        if (enabled == fullscreen && training == fullscreenWorkout) return;
        boolean wasFullscreen = fullscreen;
        boolean wasTraining = fullscreenWorkout;
        fullscreen = enabled;
        fullscreenWorkout = training;
        if (wasFullscreen && !wasTraining) setRouteFullscreen(false);
        if (enabled && !training) setRouteFullscreen(true);
        if (wasTraining != training) {
            workoutOverlay.setVisibility(training ? View.VISIBLE : View.GONE);
            workoutWorldName.setVisibility(training ? View.GONE : View.VISIBLE);
            workoutStatus.setVisibility(training ? View.GONE : View.VISIBLE);
            sizeWorkoutDashboard();
        }
        toolbar.setVisibility(enabled ? View.GONE : View.VISIBLE);
        var bars = getWindow().getInsetsController();
        if (enabled) {
            bars.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            bars.hide(WindowInsets.Type.systemBars());
            if (training) refreshWorkoutData(SystemClock.elapsedRealtime());
            else updateHud();
        } else {
            bars.show(WindowInsets.Type.systemBars());
            bars.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_DEFAULT);
        }
        ridePage.getRootView().requestApplyInsets();
        if (Build.VERSION.SDK_INT >= 33 && wasFullscreen != enabled) {
            if (enabled) {
                fullscreenBack = this::toggleFullscreen;
                getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, fullscreenBack);
            } else {
                getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(fullscreenBack);
                fullscreenBack = null;
            }
        }
    }

    private static void applyHudInsets(View view, boolean active, android.graphics.Insets bars, int bottom) {
        if (active) view.setPadding(bars.left, bars.top, bars.right, bottom);
        else view.setPadding(0, 0, 0, 0);
    }

    private void setRouteFullscreen(boolean enabled) {
        if (enabled) {
            mapColumn.removeView(segmentBar);
            var segmentBounds = new FrameLayout.LayoutParams(dp(284), -2, Gravity.TOP | Gravity.START);
            segmentBounds.setMargins(dp(10), dp(62), 0, 0);
            overlays.addView(segmentBar, segmentBounds);
        } else {
            overlays.removeView(segmentBar);
            mapColumn.addView(segmentBar, top(-1, -2, 6));
        }
        segmentBar.setBackground(shape(enabled ? HUD_BACKGROUND : SURFACE, 12, 0));
        refreshHudNotice();
        landscapeData.setVisibility(enabled ? View.GONE : View.VISIBLE);
        ((LinearLayout.LayoutParams) body.getLayoutParams()).topMargin = enabled ? 0 : dp(8);
        hud.setVisibility(enabled ? View.VISIBLE : View.GONE);
        hudFooter.setVisibility(enabled ? View.VISIBLE : View.GONE);
        ((FrameLayout.LayoutParams) mapCredits.getLayoutParams()).bottomMargin = dp(enabled ? 60 : 5);
        String action = enabled ? "Vollbild verlassen" : "Vollbild anzeigen";
        expand.setContentDescription(action);
        expand.setTooltipText(action);
        expand.setForeground(fullscreenIcon(enabled));
    }

    private void sizeColumns() {
        var configuration = getResources().getConfiguration();
        boolean wide = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE;
        int settingsMargin = dp(Math.max(0, (configuration.screenWidthDp - 632) / 2.0));
        settingsScroll.setPadding(settingsMargin, dp(14), settingsMargin, dp(8));
        profileScroll.setPadding(settingsMargin, dp(14), settingsMargin, dp(8));
        displayScroll.setPadding(settingsMargin, dp(14), settingsMargin, dp(8));
        libraryScroll.setPadding(settingsMargin, dp(14), settingsMargin, dp(8));
        workoutListScroll.setPadding(settingsMargin, 0, settingsMargin, dp(8));
        workoutCategoryScroll.setPadding(settingsMargin, 0, settingsMargin, dp(8));
        workoutPreviewScroll.setPadding(settingsMargin, 0, settingsMargin, dp(8));
        workoutPreviewActions.setPadding(settingsMargin, dp(6), settingsMargin, dp(4));
        workoutWorldScroll.setPadding(settingsMargin, 0, settingsMargin, dp(8));
        workoutWorldActions.setPadding(settingsMargin, dp(6), settingsMargin, dp(4));
        sizeWorkoutDashboard();
        int actionsPadding = Math.max(settingsMargin, dp(12));
        libraryActions.setPadding(actionsPadding, dp(10), actionsPadding, dp(14));
        boolean stack = configuration.screenWidthDp < 44 + 352 * configuration.fontScale;
        libraryActions.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        for (int i = 0; i < libraryActions.getChildCount(); i++) {
            var layout = stack ? top(-1, -2, i * 8) : new LinearLayout.LayoutParams(0, -2, 1);
            if (!stack && i > 0) layout.setMarginStart(dp(10));
            libraryActions.getChildAt(i).setLayoutParams(layout);
        }
        heartRateEditor.scroll.setPadding(settingsMargin, dp(14), settingsMargin, dp(8));
        powerZoneEditor.scroll.setPadding(settingsMargin, dp(14), settingsMargin, dp(8));
        resultPage.setPadding(settingsMargin, 0, settingsMargin, 0);
        statisticsScroll.setPadding(settingsMargin, dp(14), settingsMargin, dp(8));
        body.removeAllViews();
        landscapeData.removeAllViews();
        dataColumn.setPadding(wide ? 0 : dp(12), 0, dp(12), 0);
        body.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (wide) {
            body.addView(mapColumn, new LinearLayout.LayoutParams(0, -1, 1));
            landscapeData.addView(dataColumn, new FrameLayout.LayoutParams(-1, -2));
            body.addView(landscapeData, start(dp(302), -1, 12));
        } else {
            body.addView(mapColumn, new LinearLayout.LayoutParams(-1, 0, 1));
            body.addView(dataColumn, top(-1, -2, 9));
        }
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        sizeColumns();
        refreshRideView();
    }

    private void chooseGpx() {
        if (importing) return;
        pauseRide();
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
            .addCategory(Intent.CATEGORY_OPENABLE), PICK_GPX);
    }

    private void importRoute(Uri uri, boolean fallback) {
        loadRoute(() -> {
            if (!"content".equals(uri.getScheme())) throw new IOException("Unsupported GPX file source.");
            try (InputStream source = getContentResolver().openInputStream(uri)) {
                if (source == null) throw new IOException("Datei nicht verfügbar.");
                var imported = library.importGpx(source, fileName(uri));
                OfflineRoadJob.schedule(this, imported.id());
                return imported;
            }
        }, fallback);
    }

    private void openStoredRoute(String id, boolean fallback) {
        loadRoute(() -> library.open(id), fallback);
    }

    private void openDemo() {
        if (!demoAvailable) return;
        loadRoute(() -> new RouteLibrary.Imported(null, library.loadDemo()), false);
    }

    private void openPreparedPreview(RoadView.PreparedScene preview) {
        loadRoute(() -> {
            try (InputStream input = preview.openRoute(this)) {
                return new RouteLibrary.Imported(preview.rideId(), Route.read(input, preview.title), preview);
            }
        }, false);
    }

    private void loadRoute(RouteLoader loader, boolean fallback) {
        loadRoute(loader, fallback, false);
    }

    private void loadRoute(RouteLoader loader, boolean fallback, boolean worldImport) {
        if (importing) return;
        if (rideDecision != null) {
            toast("Bitte entscheide zuerst über die aktuelle Fahrt.");
            return;
        }
        pauseRide();
        int generation = ++loadGeneration;
        importing = true;
        feedback = worldImport ? "3D-Paket wird geprüft …" : "GPX-Strecke wird geladen …";
        refreshControls();
        fileReader.execute(() -> {
            try {
                RouteLibrary.Imported found = loader.load();
                var segments = SegmentEditor.load(sharedSegments, segmentKey(found.id()), found.route());
                RideRecording.PreviousRides previous = loadPreviousRides(found.id());
                ui.post(() -> {
                    if (generation != loadGeneration || isDestroyed()) return;
                    importing = false;
                    feedback = "";
                    refreshControls();
                    resolveRideBefore(() -> {
                        boolean useCurrentRide = Objects.equals(routeId, found.id()) && savedCompleteRide();
                        if (found.inLibrary()) rememberRoute(found.id());
                        while (visibleSubpage != null) hideSubpage(false);
                        showRoute(found, useCurrentRide ? previous.withCompletedRide(finishedRide) : previous, segments);
                        if (worldImport) fileReader.execute(this::removeUnusedWorlds);
                    });
                });
            } catch (Exception e) {
                android.util.Log.w("GPXRide", "Route load failed", e);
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
                        feedback = worldImport ? "3D-Paket konnte nicht geladen werden. Datei und Speicherplatz prüfen."
                            : e instanceof org.xml.sax.SAXException ? "Ungültige oder leere GPX-Strecke."
                            : "Strecke konnte nicht geöffnet werden.";
                        refreshControls();
                        if (visibleSubpage != null) toast(feedback);
                    }
                });
            }
        });
    }

    private RideRecording.PreviousRides loadPreviousRides(String id) {
        try {
            return library.previousRides(id);
        } catch (RuntimeException e) {
            android.util.Log.w("GPXRide", "Could not read ride comparison", e);
            return RideRecording.PreviousRides.EMPTY;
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

    private void showRoute(RouteLibrary.Imported selected, RideRecording.PreviousRides previous,
            List<Segments.Section> segments) {
        Route value = selected.route();
        var preparedScene = selected.scene();
        resetRide();
        if (workout != null) workoutRoad.releaseRenderer();
        workout = null;
        route = value;
        routeId = selected.id();
        demoRoute = !selected.inLibrary();
        roadMode = false;
        previousRides = previous;
        title.setText(value.name);
        updateRiderLabels();
        feedback = value.hasElevation ? "" : "Keine Höhenwerte · Fahrt mit flachem Profil";
        map.route(value);
        road.route(value, preparedScene, !demoRoute);
        elevation.route(value);
        hudProfile.route(value);
        setSegments(segments);
        importing = false;
        resetWind();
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
    private LinearLayout createSubpage(String name, String backDescription) {
        LinearLayout page = column();
        page.setVisibility(View.GONE);
        page.setFocusableInTouchMode(true);

        LinearLayout heading = row();
        heading.setGravity(Gravity.CENTER_VERTICAL);
        Button back = button("", false, v -> hideSubpage());
        back.setForegroundGravity(Gravity.CENTER);
        back.setForeground(backIcon());
        back.setContentDescription(backDescription);
        heading.addView(back, new LinearLayout.LayoutParams(dp(48), dp(46)));
        TextView headingText = text(name, 24, INK, true);
        headingText.setAccessibilityHeading(true);
        heading.addView(headingText, start(-2, -2, 14));
        page.addView(heading, top(-1, dp(49), 0));
        return page;
    }

    private Button importButton(String label, View.OnClickListener action) {
        Button add = button(label, true, action);
        add.setCompoundDrawablesWithIntrinsicBounds(RideIcon.ADD.draw(dp(20), BACKGROUND), null, null, null);
        add.setCompoundDrawablePadding(dp(5));
        add.setPadding(dp(8), 0, dp(8), 0);
        add.setMinHeight(dp(56));
        add.setElevation(dp(6));
        add.setTextSize(14);
        return add;
    }

    private void createLibrary() {
        libraryPage = createSubpage("Tourenbibliothek", "Zurück zur Fahrtauswahl");
        libraryScroll = new ScrollView(this);
        libraryScroll.setClipToPadding(false);
        FrameLayout panel = new FrameLayout(this);
        libraryPage.addView(panel, new LinearLayout.LayoutParams(-1, 0, 1));
        panel.addView(libraryScroll, new FrameLayout.LayoutParams(-1, -1));
        libraryActions = row();
        libraryActions.setBaselineAligned(false);
        libraryActions.addView(importButton("GPX importieren", v -> chooseGpx()));
        libraryActions.addView(importButton("GPX World importieren", v -> {
            if (importing) return;
            pauseRide();
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                .addCategory(Intent.CATEGORY_OPENABLE), PICK_WORLD);
        }));
        libraryPage.addView(libraryActions, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout content = column();
        libraryScroll.addView(content);
        if (dummyMode) {
            LinearLayout demos = section(content, "3D-TESTSTRECKEN");
            for (var preview : RoadView.PreparedScene.EXAMPLES) {
                if (demos.getChildCount() > 0) demos.addView(metricRule(), start(-1, 1, 54));
                option(demos, RideIcon.ROUTE, preview.title, null, v -> openPreparedPreview(preview));
            }
        }
        libraryRows = column();
        content.addView(libraryRows, top(-1, -2, 12));
    }

    private void showLibrary() {
        showSubpage(libraryPage);
        libraryScroll.scrollTo(0, 0);
        refreshLibrary();
    }

    private void createWorkoutPages() {
        rideChoicePage = createSubpage("Fahrt wählen", "Zurück zur Fahrt");
        ScrollView choices = subpageScroll(rideChoicePage);
        LinearLayout content = column();
        choices.addView(content);
        LinearLayout options = settingsSurface(content, 12);
        options.setPadding(0, 0, 0, 0);
        option(options, RideIcon.ROUTE, "GPX-Tour", text("Tourenbibliothek und GPX-Import", 13, DIM, false),
            v -> showLibrary());
        options.addView(metricRule(), start(-1, 1, 54));
        option(options, RideIcon.POWER, "Workout", text("Zeitgesteuerte Einheiten mit Wattvorgaben", 13, DIM, false),
            v -> {
                showSubpage(workoutListPage);
                workoutListScroll.scrollTo(0, 0);
            });

        workoutListPage = createSubpage("Workouts", "Zurück zur Fahrtauswahl");
        workoutListScroll = subpageScroll(workoutListPage);
        LinearLayout list = column();
        workoutListScroll.addView(list);
        LinearLayout categories = settingsSurface(list, 10);
        categories.setPadding(0, 0, 0, 0);
        categories.setClipToOutline(true);
        var shortPlans = Workout.shortPlans();
        String shortTitle = "Bis 30 Minuten";
        option(categories, RideIcon.HISTORY, shortTitle, text(format("%d kurze Workouts", shortPlans.size()), 13, DIM, false),
            v -> showWorkoutPlans(shortTitle, shortPlans, true)).setFocusable(true);
        for (Workout.Category category : Workout.Category.values()) {
            categories.addView(metricRule(), start(-1, 1, 54));
            var plans = Workout.plansIn(category);
            TextView detail = text(format("%d %s · %s", plans.size(), plans.size() == 1 ? "Workout" : "Workouts",
                category.description), 13, DIM, false);
            RideIcon symbol = switch (category) {
                case RECOVERY -> RideIcon.HEART;
                case ENDURANCE -> RideIcon.TRAINER;
                case TEMPO -> RideIcon.STATS;
                case THRESHOLD -> RideIcon.TARGET;
                case VO2_MAX -> RideIcon.LUNGS;
                case SPRINT -> RideIcon.POWER;
            };
            option(categories, symbol, category.title, detail,
                v -> showWorkoutPlans(category.title, plans, false)).setFocusable(true);
        }

        // The duration filter and the categories share the same list view.
        workoutCategoryPage = column();
        workoutCategoryPage.setVisibility(View.GONE);
        workoutCategoryPage.setFocusableInTouchMode(true);
        LinearLayout categoryHeading = row();
        categoryHeading.setGravity(Gravity.CENTER_VERTICAL);
        Button categoryBack = button("", false, v -> hideSubpage());
        categoryBack.setForegroundGravity(Gravity.CENTER);
        categoryBack.setForeground(backIcon());
        categoryBack.setContentDescription("Zurück zu den Workouts");
        categoryHeading.addView(categoryBack, new LinearLayout.LayoutParams(dp(48), dp(46)));
        workoutCategoryHeading = text("", 24, INK, true);
        workoutCategoryHeading.setAccessibilityHeading(true);
        categoryHeading.addView(workoutCategoryHeading, start(-2, -2, 14));
        workoutCategoryPage.addView(categoryHeading, top(-1, dp(49), 0));
        workoutCategoryScroll = subpageScroll(workoutCategoryPage);
        workoutCategoryContent = column();
        workoutCategoryScroll.addView(workoutCategoryContent);

        workoutPreviewPage = createSubpage("Workout", "Zurück zu den Workouts");
        workoutPreviewScroll = subpageScroll(workoutPreviewPage);
        workoutPreviewContent = column();
        workoutPreviewScroll.addView(workoutPreviewContent);
        workoutPreviewActions = row();
        workoutPreviewPage.addView(workoutPreviewActions, top(-1, -2, 0));

        workoutWorldPage = createSubpage("Strecke wählen", "Zurück zum Workout");
        workoutWorldScroll = subpageScroll(workoutWorldPage);
        workoutWorldContent = column();
        workoutWorldScroll.addView(workoutWorldContent);
        workoutWorldActions = row();
        workoutWorldPage.addView(workoutWorldActions, top(-1, -2, 0));
    }

    private void showWorkoutPlans(String title, List<Workout.Plan> plans, boolean showCategory) {
        workoutCategoryHeading.setText(title);
        workoutCategoryContent.removeAllViews();
        int ftp = powerZones == null ? PREVIEW_FTP : powerZones.ftp;
        PowerZones zones = workoutZones(ftp);
        for (Workout.Plan plan : plans) {
            LinearLayout card = settingsCard(workoutCategoryContent, workoutName(plan), 10);
            card.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
                shape(SURFACE, 14, OUTLINE), null));
            card.setFocusable(true);
            card.setOnClickListener(v -> showWorkoutPreview(plan));
            if (showCategory) card.addView(text(plan.category().title, 13, DIM, false), top(-1, -2, 3));
            WorkoutProfile profile = new WorkoutProfile(this);
            profile.show(plan, null, zones);
            card.addView(profile, top(-1, dp(44), 10));
        }
        showSubpage(workoutCategoryPage);
        workoutCategoryScroll.scrollTo(0, 0);
    }

    private void showWorkoutPreview(Workout.Plan plan) {
        workoutPreviewContent.removeAllViews();
        workoutPreviewActions.removeAllViews();
        LinearLayout card = settingsCard(workoutPreviewContent, workoutName(plan), 10);
        WorkoutProfile profile = new WorkoutProfile(this);
        profile.show(plan, null, null);
        card.addView(profile, top(-1, dp(72), 10));
        EditText ftp = numberField("Watt");
        ftp.setFilters(new android.text.InputFilter[]{ new android.text.InputFilter.LengthFilter(4) });
        if (powerZones != null) ftp.setText(Integer.toString(powerZones.ftp));
        else if (dummyMode) ftp.setText("200");
        card.addView(labeledField("FTP für dieses Workout", ftp), top(-1, -2, 12));
        LinearLayout blocks = settingsCard(workoutPreviewContent, "Ablauf", 10);
        List<TextView> targets = new ArrayList<>();
        for (Workout.Block block : plan.blocks()) {
            LinearLayout line = row();
            line.addView(text(block.name() + " · " + duration(block.millis()), 14, INK, false), weight(1));
            TextView target = text("", 14, ACCENT, true);
            targets.add(target);
            line.addView(target);
            blocks.addView(line, top(-1, -2, 9));
        }
        Runnable refreshTargets = () -> {
            int value = positiveNumber(ftp);
            profile.show(plan, null, value == 0 ? null : workoutZones(value));
            for (int i = 0; i < targets.size(); i++) {
                var block = plan.blocks().get(i);
                targets.get(i).setText(value == 0 ? format("%d %% FTP", block.percentFtp())
                    : format("%d W", block.watts(value)));
            }
        };
        ftp.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                ftp.setError(null);
                refreshTargets.run();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        refreshTargets.run();
        workoutPreviewActions.addView(button("Gespeicherte Einheiten", false, v -> showSavedRides(plan)),
            new LinearLayout.LayoutParams(0, dp(48), 1));
        Button next = button("Strecke wählen", true, v -> {
            int value = positiveNumber(ftp);
            if (value == 0) {
                ftp.setError("Gib deine FTP in Watt ein.");
                ftp.requestFocus();
            } else {
                hideKeyboard();
                showWorkoutWorlds(plan, value);
            }
        });
        var nextSize = new LinearLayout.LayoutParams(0, dp(48), 1);
        nextSize.setMarginStart(dp(8));
        workoutPreviewActions.addView(next, nextSize);
        showSubpage(workoutPreviewPage);
        workoutPreviewScroll.scrollTo(0, 0);
    }

    private void showWorkoutWorlds(Workout.Plan plan, int ftp) {
        workoutWorldContent.removeAllViews();
        workoutWorldActions.removeAllViews();
        workoutWorldContent.addView(text(workoutName(plan), 14, DIM, false), top(-1, -2, 8));
        var selected = new WorkoutWorld[] { WorkoutWorld.DEFAULT };
        List<Runnable> refresh = new ArrayList<>();
        for (WorkoutWorld world : WorkoutWorld.values()) {
            LinearLayout card = settingsSurface(workoutWorldContent, 10);
            card.setPadding(0, 0, 0, 0);
            card.setClipToOutline(true);
            try (var input = getAssets().open(world.preview())) {
                var picture = new android.widget.ImageView(this);
                picture.setImageBitmap(android.graphics.BitmapFactory.decodeStream(input));
                picture.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                card.addView(picture, top(-1, dp(150), 0));
            } catch (IOException error) {
                android.util.Log.w("GPXRide", "Could not open the workout world preview", error);
            }
            LinearLayout line = row();
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(dp(14), dp(10), dp(14), dp(12));
            LinearLayout labels = column();
            labels.addView(text(world.title, 18, INK, true));
            String detail = format("%.1f km pro Runde · flach", world.meters / 1_000.0);
            labels.addView(text(detail, 13, ACCENT, false), top(-1, -2, 2));
            labels.addView(text(world.description, 13, DIM, false), top(-1, -2, 2));
            line.addView(labels, weight(1));
            RadioButton choice = new RadioButton(this);
            choice.setClickable(false);
            choice.setFocusable(false);
            choice.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            line.addView(choice);
            card.addView(line, top(-1, -2, 0));
            card.setFocusable(true);
            card.setContentDescription(world.title + ", " + detail + ", " + world.description);
            refresh.add(() -> {
                boolean active = selected[0] == world;
                choice.setChecked(active);
                card.setSelected(active);
                card.setForeground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
                    shape(0, 16, active ? ACCENT : OUTLINE), shape(INK, 16, 0)));
            });
            card.setOnClickListener(v -> {
                selected[0] = world;
                refresh.forEach(Runnable::run);
            });
        }
        refresh.forEach(Runnable::run);
        workoutWorldActions.addView(button("Workout öffnen", true, v -> {
            if (importing) {
                toast("Die Strecke wird noch geladen.");
                return;
            }
            pauseRide();
            resolveRideBefore(() -> openWorkout(plan, ftp, selected[0]));
        }), new LinearLayout.LayoutParams(0, dp(48), 1));
        showSubpage(workoutWorldPage);
        workoutWorldScroll.scrollTo(0, 0);
    }

    private static String workoutName(Workout.Plan plan) {
        long seconds = plan.duration() / 1_000;
        String length = seconds % 60 == 0 ? format("%d min", seconds / 60)
            : format("%d min %02d s", seconds / 60, seconds % 60);
        return plan.name() + " · " + length;
    }

    private void createWorkoutPanel() {
        workoutPanel = column();
        workoutPanel.setVisibility(View.GONE);
        ridePage.addView(workoutPanel, new LinearLayout.LayoutParams(-1, 0, 1));
        workoutRideScroll = new ScrollView(this);
        workoutPanel.addView(workoutRideScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        workoutDashboard = column();
        workoutRideScroll.addView(workoutDashboard);
        workoutWorldView = new FrameLayout(this);
        workoutWorldView.setBackground(shape(SURFACE, 16, OUTLINE));
        workoutWorldView.setClipToOutline(true);
        workoutDashboard.addView(workoutWorldView);
        workoutRideScroll.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (workout3d && (fullscreenWorkout || workoutDashboard.getOrientation() == LinearLayout.HORIZONTAL)) {
                var size = workoutWorldView.getLayoutParams();
                int height = bottom - top;
                if (height > 0 && size.height != height) {
                    size.height = height;
                    workoutWorldView.setLayoutParams(size);
                }
            }
        });
        workoutRoad = new RoadView(this, this::refreshWorkoutWorld);
        workoutWorldView.addView(workoutRoad, new FrameLayout.LayoutParams(-1, -1));
        workoutWorldName = text(workoutWorld.title, 13, INK, true);
        workoutWorldName.setPadding(dp(9), dp(5), dp(9), dp(5));
        workoutWorldName.setBackground(shape(HUD_BACKGROUND, 8, 0));
        var worldLabelSize = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        worldLabelSize.setMargins(dp(10), dp(10), dp(10), 0);
        workoutWorldView.addView(workoutWorldName, worldLabelSize);
        workoutSceneLoading = text("3D lädt …", 15, DIM, false);
        workoutSceneLoading.setGravity(Gravity.CENTER);
        workoutWorldView.addView(workoutSceneLoading, new FrameLayout.LayoutParams(-1, -1));
        createWorkoutOverlay();

        LinearLayout interval = workoutIntervalCard = settingsSurface(workoutDashboard, 8);
        workoutBlock = text("", 16, INK, true);
        interval.addView(workoutBlock, top(-1, -2, 0));
        LinearLayout metrics = row();
        workoutTarget = addWorkoutMetric(metrics, "Ziel · W", ACCENT, 40);
        workoutPower = addWorkoutMetric(metrics, "Aktuell · W", INK, 40);
        workoutCountdown = addWorkoutMetric(metrics, "Intervall", INK, 40);
        interval.addView(metrics, top(-1, -2, 4));
        interval.addView(metricRule(), top(-1, dp(1), 8));
        LinearLayout secondary = row();
        workoutTotalRemaining = addWorkoutMetric(secondary, "Rest gesamt", INK, 19);
        workoutCadence = addWorkoutMetric(secondary, "U/min", INK, 19);
        workoutHeartRate = addWorkoutMetric(secondary, "Puls", INK, 19);
        interval.addView(secondary, top(-1, -2, 6));
        workoutHint = text("", 15, AMBER, true);
        workoutHint.setGravity(Gravity.CENTER);
        workoutHint.setMinHeight(dp(28));
        workoutHint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        interval.addView(workoutHint, top(-1, -2, 4));
        workoutProfile = new WorkoutProfile(this);
        interval.addView(workoutProfile, top(-1, dp(62), 4));
        workoutNext = text("", 14, DIM, false);
        interval.addView(workoutNext, top(-1, -2, 8));
        LinearLayout circuit = workoutCircuitCard = settingsCard(workoutDashboard, "Flache Runde · 0\u00a0%", 10);
        workoutCircuit = new WorkoutProfile.Circuit(this);
        circuit.addView(workoutCircuit, top(-1, dp(64), 4));
        workoutProgress = text("", 13, DIM, false);
        circuit.addView(workoutProgress, top(-1, -2, 4));

        workoutStatus = text("", 13, DIM, false);
        workoutPanel.addView(workoutStatus, top(-1, -2, 6));
        workoutFloatActions = row();
        workoutFloatActions.setGravity(Gravity.CENTER_VERTICAL);
        workoutAction = mapButton("", "Workout starten", v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            toggleRide();
        });
        workoutAction.setElevation(dp(5));
        workoutAction.setForegroundGravity(Gravity.CENTER);
        workoutPlayIcon = rideActionIcon(false);
        workoutPlayIcon.setTint(START_ICON);
        workoutPauseIcon = rideActionIcon(true);
        workoutActionIdle = workoutAction.getBackground();
        workoutActionStart = greenStartBackground();
        workoutFloatActions.addView(workoutAction, new LinearLayout.LayoutParams(dp(50), dp(50)));
        workoutEnd = mapButton("", "Workout beenden", v -> {
            if (canEndPausedRide()) showRideDecision(true, null);
        });
        workoutEnd.setForegroundGravity(Gravity.CENTER);
        workoutEnd.setTooltipText("Workout beenden");
        workoutEnd.setForeground(stopIcon());
        workoutFloatActions.addView(workoutEnd, start(dp(44), dp(44), 6));
        workoutExpand = fullscreenButton(false);
        var expandSize = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.END | Gravity.TOP);
        expandSize.setMargins(0, dp(10), dp(10), 0);
        workoutWorldView.addView(workoutExpand, expandSize);
        placeWorkoutActions();
    }

    private Button fullscreenButton(boolean collapse) {
        String label = collapse ? "Vollbild verlassen" : "Vollbild anzeigen";
        Button button = mapButton("", label, v -> toggleFullscreen());
        button.setTooltipText(label);
        button.setForegroundGravity(Gravity.CENTER);
        button.setForeground(fullscreenIcon(collapse));
        return button;
    }

    private void createWorkoutOverlay() {
        workoutOverlay = new FrameLayout(this);
        workoutOverlay.setVisibility(View.GONE);
        workoutWorldView.addView(workoutOverlay, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout header = row();
        header.setBaselineAligned(false);
        var headerBounds = new FrameLayout.LayoutParams(-1, dp(48), Gravity.TOP);
        headerBounds.setMargins(dp(10), dp(8), dp(10), 0);
        workoutOverlay.addView(header, headerBounds);
        workoutHudTotalRemaining = addHudMetric(header, null, "Rest gesamt", 19);
        workoutHudTotalRemaining.setFontFeatureSettings("tnum");
        workoutHudCadence = addHudMetric(header, null, "U/min", 19);
        workoutHudHeartRate = addHudMetric(header, null, "Puls", 19);
        header.addView(new View(this), weight(3));
        header.addView(fullscreenButton(true), start(dp(48), -1, 6));

        workoutHudFocus = column();
        workoutHudFocus.setBackground(shape(0xe01c2229, 14, OUTLINE));
        workoutHudFocus.setPadding(dp(10), dp(6), dp(10), dp(8));
        var focusBounds = new FrameLayout.LayoutParams(dp(390), -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        focusBounds.topMargin = dp(64);
        workoutOverlay.addView(workoutHudFocus, focusBounds);
        workoutHudBlock = text("", 13, INK, true);
        workoutHudBlock.setGravity(Gravity.CENTER);
        workoutHudBlock.setSingleLine(true);
        workoutHudBlock.setEllipsize(android.text.TextUtils.TruncateAt.END);
        workoutHudFocus.addView(workoutHudBlock, top(-1, -2, 0));

        LinearLayout focusMetrics = row();
        workoutHudTarget = addWorkoutMetric(focusMetrics, "Ziel · W", ACCENT, 48);
        workoutHudPower = addWorkoutMetric(focusMetrics, "Aktuell · W", INK, 48);
        workoutHudClock = addWorkoutMetric(focusMetrics, "Intervall", INK, 48);
        workoutHudFocus.addView(focusMetrics, top(-1, -2, 1));
        workoutHudNotice = text("", 14, AMBER, true);
        workoutHudNotice.setGravity(Gravity.CENTER);
        workoutHudNotice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        workoutHudFocus.addView(workoutHudNotice, top(-1, -2, 6));

        workoutHudBottom = column();
        var bottomBounds = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        bottomBounds.setMargins(dp(10), 0, dp(10), dp(8));
        workoutOverlay.addView(workoutHudBottom, bottomBounds);
        LinearLayout footer = column();
        footer.setBackground(shape(HUD_BACKGROUND, 12, 0));
        footer.setPadding(dp(10), dp(5), dp(10), dp(5));
        workoutHudBottom.addView(footer, top(-1, -2, 0));
        LinearLayout labels = row();
        labels.setGravity(Gravity.CENTER_VERTICAL);
        TextView caption = text("Wattvorgaben", 12, INK, true);
        caption.setAccessibilityHeading(true);
        labels.addView(caption);
        workoutHudNext = text("", 12, INK, false);
        workoutHudNext.setGravity(Gravity.CENTER);
        workoutHudNext.setSingleLine(true);
        workoutHudNext.setEllipsize(android.text.TextUtils.TruncateAt.END);
        labels.addView(workoutHudNext, weight(1));
        workoutHudLap = text("", 12, INK, true);
        labels.addView(workoutHudLap);
        footer.addView(labels);
        workoutHudProfile = new WorkoutProfile(this);
        footer.addView(workoutHudProfile, top(-1, dp(29), 3));
    }

    private TextView addWorkoutMetric(LinearLayout metrics, String label, int color, int size) {
        TextView value = addMetric(metrics, label, color, size);
        value.setHorizontallyScrolling(false);
        return value;
    }

    // Zone colors for workout bars: the saved power zones when their FTP
    // matches, otherwise the configured zone count scaled to this workout's FTP.
    private PowerZones workoutZones(int ftp) {
        if (powerZones != null) {
            return powerZones.ftp == ftp ? powerZones : PowerZones.automatic(ftp, powerZones.count());
        }
        return PowerZones.automatic(ftp, PowerZones.DEFAULT_COUNT);
    }

    // Preview FTP for the workout list cards when no power zones are saved;
    // the blocks then still show which zone each step sits in.
    private static final int PREVIEW_FTP = 200;

    private void openWorkout(Workout.Plan plan, int ftp, WorkoutWorld world) {
        if (workout == null) road.releaseRenderer();
        resetRide();
        workout = new Workout.Session(plan, ftp);
        workoutProfile.show(plan, null, workoutZones(ftp));
        workoutHudProfile.show(plan, null, workoutZones(ftp));
        if (workoutModel == null || workoutWorld != world) {
            workoutWorld = world;
            workoutModel = null;
            workoutRoad.circuit(null);
            try {
                workoutModel = world.load(getAssets());
            } catch (IOException error) {
                android.util.Log.w("GPXRide", "Could not open the workout world", error);
            }
            workoutCircuit.course(workoutModel);
        }
        if (workoutModel != null && !workoutRoad.available()) workoutRoad.circuit(workoutModel);
        workout3d = workoutModel != null && workoutRoad.available();
        sizeWorkoutDashboard();
        roadMode = false;
        feedback = "";
        title.setText(plan.name());
        updateRiderLabels();
        resetWind();
        while (visibleSubpage != null) hideSubpage(false);
        refreshControls();
        refreshData();
    }

    private void sizeWorkoutDashboard() {
        var configuration = getResources().getConfiguration();
        boolean wide = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE;
        placeWorkoutActions();
        workoutRideScroll.setFillViewport(fullscreenWorkout);
        workoutWorldView.setClipToOutline(!fullscreenWorkout);
        workoutIntervalCard.setVisibility(fullscreenWorkout ? View.GONE : View.VISIBLE);
        if (fullscreenWorkout) {
            workoutPanel.setPadding(0, 0, 0, 0);
            workoutDashboard.setOrientation(LinearLayout.VERTICAL);
            workoutWorldView.setVisibility(View.VISIBLE);
            workoutCircuitCard.setVisibility(View.GONE);
            workoutWorldView.setLayoutParams(top(-1, Math.max(dp(1), workoutRideScroll.getHeight()), 0));
            int focusWidth = dp(Math.min(390, configuration.screenWidthDp * .72));
            var focusBounds = (FrameLayout.LayoutParams) workoutHudFocus.getLayoutParams();
            if (focusBounds.width != focusWidth) {
                focusBounds.width = focusWidth;
                workoutHudFocus.setLayoutParams(focusBounds);
            }
            return;
        }
        int maxWidth = workout3d ? 1120 : 760;
        int margin = dp(Math.max(16, (configuration.screenWidthDp - maxWidth) / 2.0));
        workoutPanel.setPadding(margin, 0, margin, dp(4));
        boolean sideBySide = wide && configuration.screenWidthDp >= 600;
        workoutDashboard.setOrientation(sideBySide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        workoutWorldView.setVisibility(workout3d ? View.VISIBLE : View.GONE);
        workoutCircuitCard.setVisibility(workout3d ? View.GONE : View.VISIBLE);
        if (sideBySide) {
            int height = workoutRideScroll.getHeight();
            if (height == 0) height = dp(Math.max(160, configuration.screenHeightDp - 164));
            workoutWorldView.setLayoutParams(new LinearLayout.LayoutParams(0, height, 1.85f));
            var interval = new LinearLayout.LayoutParams(0, -2, workout3d ? 1f : 2f);
            if (workout3d) interval.setMarginStart(dp(10));
            workoutIntervalCard.setLayoutParams(interval);
            workoutCircuitCard.setLayoutParams(start(0, -2, 10));
            ((LinearLayout.LayoutParams) workoutCircuitCard.getLayoutParams()).weight = 1;
        } else {
            int height = dp(Math.max(164, Math.min(293, configuration.screenHeightDp * .34)));
            workoutWorldView.setLayoutParams(top(-1, height, 8));
            workoutIntervalCard.setLayoutParams(top(-1, -2, 8));
            workoutCircuitCard.setLayoutParams(top(-1, -2, 10));
        }
        workoutProfile.setLayoutParams(top(-1, dp(wide || workout3d ? 36 : 62), 4));
    }

    private void placeWorkoutActions() {
        ViewGroup parent = fullscreenWorkout ? workoutHudBottom : workout3d ? workoutWorldView : workoutPanel;
        ViewGroup previous = (ViewGroup) workoutFloatActions.getParent();
        if (previous == parent) return;
        if (previous != null) previous.removeView(workoutFloatActions);
        if (fullscreenWorkout) {
            var size = new LinearLayout.LayoutParams(-2, -2);
            size.bottomMargin = dp(6);
            workoutHudBottom.addView(workoutFloatActions, 0, size);
        } else if (workout3d) {
            var size = new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.BOTTOM);
            size.setMarginStart(dp(10));
            size.bottomMargin = dp(28);
            workoutWorldView.addView(workoutFloatActions, size);
        } else {
            workoutPanel.addView(workoutFloatActions, workoutPanel.indexOfChild(workoutStatus), top(-2, -2, 4));
        }
    }

    private void refreshWorkoutWorld() {
        boolean show = workout != null && visibleSubpage == null && workout3d;
        workoutRoad.show(show);
        if (show && !workoutRoad.available()) {
            workout3d = false;
            sizeWorkoutDashboard();
            toast("3D-Welt konnte nicht geladen werden.");
        }
        workoutSceneLoading.setVisibility(workoutRoad.ready() ? View.GONE : View.VISIBLE);
        boolean canExpand = show && workout3d && (fullscreenWorkout || workoutRoad.ready())
            && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (workout != null) setFullscreen(canExpand && prefs.getBoolean("workoutFullscreen3d", false));
        workoutExpand.setVisibility(canExpand && !fullscreenWorkout ? View.VISIBLE : View.GONE);
    }

    private void refreshLibrary() {
        fileReader.execute(this::readLibrary);
    }

    private void readLibrary() {
        try {
            List<RouteLibrary.Entry> entries = library.entries();
            ui.post(() -> {
                if (visibleSubpage != libraryPage || isDestroyed()) return;
                showLibraryEntries(entries);
            });
        } catch (RuntimeException e) {
            ui.post(() -> {
                if (visibleSubpage == libraryPage && !isDestroyed()) toast("Tourenbibliothek konnte nicht geladen werden.");
            });
        }
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener offlineListener = (preferences, id) -> {
        if (libraryRows == null || id == null) return;
        TextView label = libraryRows.findViewWithTag(id);
        if (label != null) label.setText(preferences.getString(id, ""));
    };

    private void showLibraryEntries(List<RouteLibrary.Entry> entries) {
        libraryRows.removeAllViews();
        if (entries.isEmpty()) {
            libraryRows.addView(text("Importierte Touren sind für alle Profile auf diesem Gerät verfügbar.", 15, DIM, false));
            return;
        }
        DateFormat rideDate = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.GERMANY);
        libraryRows.addView(text("GEMEINSAME TOUREN", 12, DIM, true), top(-1, -2, 8));
        for (RouteLibrary.Entry entry : entries) {
            LinearLayout card = row();
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(12), dp(12), dp(6), dp(12));
            card.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22ffffff),
                shape(SURFACE, 16, 0), null));
            card.setOnClickListener(v -> openStoredRoute(entry.id(), false));
            if (entry.preview() != null) {
                RoutePreview trace = new RoutePreview(this, entry.preview(), false);
                trace.setBackground(shape(INSET, 12, 0));
                card.addView(trace, dp(82), dp(82));
            }
            LinearLayout details = column();
            details.setPadding(dp(12), 0, 0, 0);
            TextView title = text(entry.name(), 17, INK, true);
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            details.addView(title);
            LinearLayout measures = row();
            TextView length = text(format("%.2f km", entry.meters() / 1_000), 12, DIM, true);
            labelIcon(length, RideIcon.ROUTE, DIM);
            measures.addView(length);
            if (entry.elevation()) {
                TextView climb = text(format("%.0f hm", entry.climb()), 12, DIM, true);
                labelIcon(climb, RideIcon.CLIMB, DIM);
                measures.addView(climb, start(-2, -2, 10));
            }
            details.addView(measures, top(-1, -2, 5));
            if (entry.elevation() && entry.preview() != null) {
                details.addView(new RoutePreview(this, entry.preview(), true), top(-1, dp(24), 6));
            }
            String availability = entry.worldBytes() == null
                ? OfflineRoadJob.status(this).getString(entry.id(), "3D offline · 0/" + GeneratedRoadScenes.sections(entry.meters()))
                : "GPX World · 3D offline · " + android.text.format.Formatter.formatFileSize(this, entry.worldBytes());
            TextView offline = text(availability, 12, DIM, false);
            if (entry.worldBytes() == null) offline.setTag(entry.id());
            details.addView(offline, top(-1, -2, 5));
            if (entry.lastRidden() > 0) {
                String date = rideDate.format(new Date(entry.lastRidden()));
                details.addView(text("Zuletzt am " + date, 12, DIM, false), top(-1, -2, 5));
            }
            card.addView(details, weight(1));

            Button favorite = button(entry.favorite() ? "★" : "☆", false, null);
            favorite.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22ffffff), null,
                shape(INK, 24, 0)));
            favorite.setTextColor(entry.favorite() ? 0xffffce66 : DIM);
            favorite.setTextSize(20);
            favorite.setContentDescription(entry.favorite() ? "Aus Favoriten entfernen: " + entry.name()
                : "Zu Favoriten hinzufügen: " + entry.name());
            favorite.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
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
            LinearLayout actions = column();
            actions.addView(favorite, top(dp(48), dp(48), 0));
            Button remove = button("", false, v -> confirmRouteDeletion(entry));
            remove.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22ffffff), null, shape(INK, 24, 0)));
            remove.setForegroundGravity(Gravity.CENTER);
            remove.setForeground(RideIcon.DELETE.draw(dp(20), DIM));
            remove.setContentDescription("Strecke löschen: " + entry.name());
            remove.setTooltipText("Strecke löschen");
            actions.addView(remove, top(dp(48), dp(48), 0));
            card.addView(actions, start(dp(48), -2, 2));
            libraryRows.addView(card, top(-1, -2, 7));
        }
    }

    private void confirmRouteDeletion(RouteLibrary.Entry entry) {
        if (importing || savingResult || rideDecision != null) {
            toast("Bitte warte, bis der aktuelle Vorgang abgeschlossen ist.");
            return;
        }
        if (workout == null && entry.id().equals(routeId) && (running || elapsedMs > 0 && !rideSaved)) {
            toast("Beende zuerst die Fahrt und speichere oder verwirf sie.");
            return;
        }
        String originalFile = entry.worldBytes() == null ? "die ursprüngliche GPX-Datei" : "die ursprüngliche Paketdatei";
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("„" + entry.name() + "“ löschen?")
            .setMessage("Die Strecke, ihre Segmente und Favoriten werden für alle Profile auf diesem Gerät entfernt."
                + "\n\nGespeicherte Fahrten, Statistiken und " + originalFile + " bleiben erhalten.")
            .setNegativeButton("Abbrechen", null)
            .setPositiveButton("Löschen", null).create();
        showSheet(dialog);
        Button confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        confirm.setTextColor(0xffff8585);
        confirm.setOnClickListener(v -> {
            if (importing || rideDecision != null || savingResult) {
                dialog.dismiss();
                return;
            }
            dialog.setCancelable(false);
            confirm.setEnabled(false);
            confirm.setText("Lösche …");
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
            boolean selected = entry.id().equals(routeId);
            var prepared = selected ? road.preparedScene() : null;
            if (selected) {
                roadMode = false;
                road.route(null, null, false);
            }
            fileReader.execute(() -> deleteRoute(entry, selected, prepared, dialog));
        });
    }

    private void removeUnusedWorlds() {
        try {
            library.removeUnusedWorlds();
        } catch (RuntimeException error) {
            android.util.Log.w("GPXRide", "Could not clean up Studio packages", error);
        }
    }

    private void deleteRoute(RouteLibrary.Entry entry, boolean selected, RoadView.PreparedScene prepared, AlertDialog dialog) {
        String id = entry.id();
        Route deleted = null;
        if (entry.worldBytes() == null) {
            try {
                deleted = library.open(id).route();
            } catch (Exception unreadable) {
                // A missing or damaged GPX must still be removable from the library.
                android.util.Log.w("GPXRide", "Cannot identify offline sections", unreadable);
            }
        }
        try {
            library.deleteRoute(entry);
        } catch (IOException | RuntimeException error) {
            android.util.Log.w("GPXRide", "Route deletion failed", error);
            ui.post(() -> {
                if (isDestroyed()) return;
                dialog.dismiss();
                if (selected && id.equals(routeId)) {
                    road.route(route, prepared, prepared == null);
                    road.segments(sections);
                    refreshControls();
                    refreshData();
                }
                toast("Strecke konnte nicht gelöscht werden.");
            });
            return;
        }
        sharedSegments.edit().remove(segmentKey(id)).apply();
        if (entry.worldBytes() == null) OfflineRoadJob.forget(this, id);
        else removeUnusedWorlds();
        int count = riders.getInt("count", 1);
        for (int i = 1; i <= count; i++) {
            var profile = getSharedPreferences("ride-" + i, MODE_PRIVATE);
            if (id.equals(profile.getString("lastLibraryRoute", null)))
                profile.edit().remove("lastLibraryRoute").apply();
        }
        // Refresh the list before scanning other GPX files for shared 3D sections.
        readLibrary();
        ui.post(() -> {
            if (isDestroyed()) return;
            dialog.dismiss();
            if (id.equals(routeId)) clearSelectedRoute();
            toast("Strecke gelöscht");
        });
        if (deleted != null) {
            try {
                GeneratedRoadScenes.removeUnused(this, library, deleted);
            } catch (Exception error) {
                android.util.Log.w("GPXRide", "Could not clean up offline sections", error);
            }
        }
    }

    private void clearSelectedRoute() {
        if (workout == null) resetRide();
        route = null;
        routeId = null;
        demoRoute = false;
        previousRides = RideRecording.PreviousRides.EMPTY;
        ++historyGeneration;
        sections = List.of();
        segmentActive = false;
        segmentBar.setVisibility(View.GONE);
        comparisonRow.setVisibility(View.GONE);
        climbInfo.setVisibility(View.GONE);
        profileInfo.setText("");
        if (workout == null) {
            feedback = "";
            title.setText("");
        }
        updateRiderLabels();
        map.route(null);
        elevation.route(null);
        hudProfile.route(null);
        resetWind();
        refreshControls();
        refreshData();
    }

    private String riderName(int id) {
        return riders.getString("name-" + id, "Fahrer " + id);
    }

    private void updateRiderLabels() {
        String name = riderName(riderId);
        riderLabel.setText(name);
        riderAvatar.setText(initial(name));
        String details = "";
        if (workout == null && route != null) {
            String heights = route.hasElevation ? format(" · %.0f hm", route.climb) : " · ohne Höhenwerte";
            details = format("%.1f km", route.length / 1000) + heights + " · ";
        }
        summary.setText(details + name);
    }

    private boolean canSwitchRider() {
        if (rideInProgress() || rideDecision != null || savingResult) {
            toast("Beende zuerst die aktuelle Fahrt, um das Profil zu wechseln.");
            return false;
        }
        if (importing) {
            toast("Bitte warte, bis die Strecke geladen ist.");
            return false;
        }
        return true;
    }

    private static String initial(String name) {
        return name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(Locale.getDefault());
    }

    private TextView avatar(int id, int diameter) {
        int[] colors = { 0xff8adbc1, 0xffa4befa, 0xfff5bc8d, 0xffd5aff1, 0xfff1a4b8 };
        TextView view = text(initial(riderName(id)), diameter / 2, BACKGROUND, true);
        view.setGravity(Gravity.CENTER);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        view.setBackground(shape(colors[(id - 1) % colors.length], diameter, 0));
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(diameter), dp(diameter)));
        return view;
    }

    private TextView profileName(int id, int size) {
        TextView name = text(riderName(id), size, INK, true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return name;
    }

    private LinearLayout riderCard() {
        LinearLayout card = row();
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
            shape(SURFACE, 16, OUTLINE), null));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setOnClickListener(v -> chooseRider());
        riderAvatar = avatar(riderId, 44);
        card.addView(riderAvatar);
        LinearLayout labels = column();
        labels.setPadding(dp(14), 0, dp(8), 0);
        riderLabel = profileName(riderId, 18);
        labels.addView(riderLabel);
        labels.addView(text("Aktives Profil", 13, DIM, false), top(-1, -2, 2));
        card.addView(labels, weight(1));
        card.addView(icon(RideIcon.NEXT, 24, DIM), dp(24), dp(24));
        return card;
    }

    private Drawable pencilIcon() {
        Path pen = new Path();
        pen.moveTo(4, 20);
        pen.lineTo(5, 15);
        pen.lineTo(16, 4);
        pen.lineTo(20, 8);
        pen.lineTo(9, 19);
        pen.close();
        pen.moveTo(13, 7);
        pen.lineTo(17, 11);
        return lineIcon(pen, DIM);
    }

    private void chooseRider() {
        LinearLayout panel = column();
        panel.setPadding(dp(16), dp(20), dp(16), dp(10));
        TextView heading = text("Profil wechseln", 20, INK, true);
        heading.setPadding(dp(8), 0, 0, dp(12));
        heading.setAccessibilityHeading(true);
        panel.addView(heading);
        ScrollView scroll = new ScrollView(this);
        LinearLayout profiles = column();
        scroll.addView(profiles);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1));
        AlertDialog dialog = new AlertDialog.Builder(this).setView(panel).create();
        int count = riders.getInt("count", 1);
        for (int i = 1; i <= count; i++) {
            int id = i;
            LinearLayout item = row();
            item.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout select = row();
            select.setGravity(Gravity.CENTER_VERTICAL);
            select.setPadding(dp(8), dp(10), dp(8), dp(10));
            select.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff), null,
                shape(INK, 12, 0)));
            select.addView(avatar(id, 36));
            TextView name = profileName(id, 16);
            name.setPadding(dp(12), 0, dp(6), 0);
            select.addView(name, weight(1));
            if (id == riderId) {
                Path tick = new Path();
                tick.moveTo(4, 12);
                tick.lineTo(10, 18);
                tick.lineTo(20, 6);
                View check = new View(this);
                check.setBackground(lineIcon(tick, SWITCH_GREEN));
                select.addView(check, dp(24), dp(24));
                select.setStateDescription("Aktives Profil");
            }
            select.setOnClickListener(v -> {
                if (id != riderId && !canSwitchRider()) return;
                dialog.dismiss();
                if (id != riderId) switchRider(id, riders.edit());
            });
            item.addView(select, weight(1));
            Button edit = button("", false, v -> {
                dialog.dismiss();
                editRider(id);
            });
            edit.setContentDescription(riderName(id) + " umbenennen");
            edit.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff), null,
                shape(INK, 24, 0)));
            edit.setForegroundGravity(Gravity.CENTER);
            edit.setForeground(pencilIcon());
            item.addView(edit, dp(48), dp(48));
            profiles.addView(item);
        }
        View divider = new View(this);
        divider.setBackgroundColor(OUTLINE);
        panel.addView(divider, top(-1, dp(1), 8));
        Button add = button("Neues Profil erstellen", false, v -> {
            if (!canSwitchRider()) return;
            dialog.dismiss();
            editRider(0);
        });
        add.setCompoundDrawablesWithIntrinsicBounds(RideIcon.ADD.draw(dp(20), ACCENT), null, null, null);
        add.setCompoundDrawablePadding(dp(12));
        add.setTextSize(15);
        add.setTextColor(ACCENT);
        add.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        add.setPadding(dp(12), 0, 0, 0);
        add.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff), null,
            shape(INK, 12, 0)));
        panel.addView(add, top(-1, dp(48), 4));
        showSheet(dialog);
    }

    void showSheet(AlertDialog dialog) {
        var window = dialog.getWindow();
        window.setGravity(Gravity.BOTTOM);
        window.setWindowAnimations(android.R.style.Animation_InputMethod);
        GradientDrawable surface = shape(SURFACE, 0, 0);
        float radius = dp(24);
        surface.setCornerRadii(new float[]{radius, radius, radius, radius, 0, 0, 0, 0});
        window.setBackgroundDrawable(surface);
        dialog.show();
        window.setLayout(Math.min(dp(600), getResources().getDisplayMetrics().widthPixels), -2);
    }

    private void editRider(int targetId) {
        boolean create = targetId == 0;
        EditText input = new EditText(this);
        input.setHint("Name");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setFilters(new android.text.InputFilter[] { new android.text.InputFilter.LengthFilter(32) });
        if (!create) {
            input.setText(riderName(targetId));
            input.selectAll();
        }
        LinearLayout form = column();
        form.setPadding(dp(24), dp(12), dp(24), 0);
        form.addView(input);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(create ? "Neues Profil" : "Profil umbenennen")
            .setView(form)
            .setNegativeButton("Abbrechen", null)
            .setPositiveButton(create ? "Anlegen und wechseln" : "Speichern", null)
            .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) {
                input.setError("Bitte gib einen Namen ein.");
                return;
            }
            int count = riders.getInt("count", 1);
            int id = create ? count + 1 : targetId;
            for (int i = 1; i <= count; i++) {
                if (i != id && name.equalsIgnoreCase(riderName(i))) {
                    input.setError("Dieser Name ist schon vergeben.");
                    return;
                }
            }
            dialog.dismiss();
            SharedPreferences.Editor edit = riders.edit().putString("name-" + id, name);
            if (create) {
                if (canSwitchRider()) switchRider(id, edit.putInt("count", id));
            } else {
                edit.apply();
                updateRiderLabels();
            }
        });
    }

    private void switchRider(int id, SharedPreferences.Editor edit) {
        riderLabel.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
        edit.putInt("active", id).apply();
        // Rebuild all views and background readers with the new rider's storage.
        recreate();
    }

    private View icon(RideIcon symbol, int size, int color) {
        View view = new View(this);
        view.setBackground(symbol.draw(dp(size), color));
        return view;
    }

    private LinearLayout section(LinearLayout content, String label) {
        TextView heading = text(label, 12, DIM, true);
        heading.setLetterSpacing(0.1f);
        heading.setAccessibilityHeading(true);
        heading.setPadding(dp(6), 0, 0, 0);
        content.addView(heading, top(-1, -2, 20));
        LinearLayout group = column();
        group.setBackground(shape(SURFACE, 16, 0));
        group.setClipToOutline(true);
        content.addView(group, top(-1, -2, 7));
        return group;
    }

    private View option(LinearLayout group, RideIcon symbol, String title, TextView subtitle,
                        View.OnClickListener action) {
        LinearLayout line = row();
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setMinimumHeight(dp(56));
        line.setPadding(dp(16), dp(10), dp(12), dp(10));
        line.addView(icon(symbol, 22, ACCENT), dp(22), dp(22));
        LinearLayout labels = column();
        labels.setPadding(dp(16), 0, dp(6), 0);
        labels.addView(text(title, 16, INK, true));
        if (subtitle != null) labels.addView(subtitle, top(-1, -2, 2));
        line.addView(labels, weight(1));
        line.addView(icon(RideIcon.NEXT, 20, DIM), dp(20), dp(20));
        line.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22ffffff), null, shape(INK, 0, 0)));
        line.setOnClickListener(action);
        group.addView(line);
        return line;
    }

    private void createSettings() {
        settingsPage = createSubpage("Einstellungen", "Zurück zur Fahrt");
        settingsScroll = subpageScroll(settingsPage);
        LinearLayout content = column();
        settingsScroll.addView(content);

        content.addView(riderCard(), top(-1, -2, 0));
        updateRiderLabels();

        LinearLayout training = section(content, "TRAINING");
        settingsHistory = option(training, RideIcon.HISTORY, "Aktivitäten", null, v -> showSavedRides());
        historyDivider = metricRule();
        training.addView(historyDivider, start(-1, 1, 54));
        option(training, RideIcon.STATS, "Statistiken", null, v -> showStatistics());
        profileSummary = text("", 13, DIM, false);
        training.addView(metricRule(), start(-1, 1, 54));
        option(training, RideIcon.RIDER, "Fahrprofil", profileSummary, v -> {
            showSavedMass();
            showSubpage(profilePage);
            profileScroll.scrollTo(0, 0);
        });

        LinearLayout devices = section(content, "GERÄTE");
        if (dummyMode) {
            TextView info = text("Trainer, Schaltung und Pulsmesser werden simuliert.", 14, DIM, false);
            info.setPadding(dp(16), dp(14), dp(16), dp(14));
            devices.addView(info);
        } else {
            addSettingsDevice(devices, "KICKR CORE 2", DeviceKind.TRAINER);
            addSettingsDevice(devices, "Zwift Ride", DeviceKind.CONTROLLER);
            addSettingsDevice(devices, "Pulsmesser", DeviceKind.HEART_RATE);
        }

        LinearLayout app = section(content, "APP");
        option(app, RideIcon.DISPLAY, "Anzeige und Ton", null, v -> {
            showSubpage(displayPage);
            displayScroll.scrollTo(0, 0);
        });
        if (demoAvailable) {
            settingsDemo = option(app, RideIcon.ROUTE, "Demo-Strecke laden", null, v -> openDemo());
        }
        app.addView(metricRule(), start(-1, 1, 54));
        updateSummary = text(installedVersion(), 13, DIM, false);
        option(app, RideIcon.INFO, "Über", updateSummary, v -> showAbout());
        addSource(content, osmAttribution());
        if (dummyMode) addSource(content, mapCredit("Werne · Mapzen Terrain Tiles", "https://registry.opendata.aws/terrain-tiles/"));
        addSource(content, mapCredit("3D-Gelände · Mapterhorn und Datenquellen", "https://mapterhorn.com/attribution/"));
    }

    private TextView updateSummary;
    private AlertDialog about;
    private boolean checkingUpdate;
    private String updateStatus = "Noch nicht geprüft";
    private String updateUrl;

    private String installedVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private void showAbout() {
        about = new AlertDialog.Builder(this).setTitle("Über GPX Ride")
            .setMessage(" ")
            .setNegativeButton("Schließen", null)
            .setNeutralButton("Prüfen", null)
            .setPositiveButton("Download", (dialog, which) -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(updateUrl)));
                } catch (android.content.ActivityNotFoundException e) {
                    toast("Kein Browser verfügbar");
                }
            }).create();
        about.setOnDismissListener(dialog -> { if (about == dialog) about = null; });
        showSheet(about);
        about.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> checkUpdate());
        if (!checkingUpdate && !updateCheckedToday()) checkUpdate();
        renderAbout();
    }

    private boolean updateCheckedToday() {
        long age = System.currentTimeMillis() - riders.getLong("updateChecked", 0);
        return age >= 0 && age < 86_400_000L;
    }

    private void renderAbout() {
        updateSummary.setText(updateUrl == null ? installedVersion() : "Update verfügbar");
        if (about == null) return;
        String status = checkingUpdate ? "Suche nach Updates …" : updateStatus;
        about.setMessage("Installiert: " + installedVersion() + (dummyMode ? " (Dummy)" : "")
            + "\n\n" + status + (dummyMode ? "\n\nGitHub-Releases sind nur für die Handy-App." : ""));
        about.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(!checkingUpdate);
        about.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(
            !dummyMode && !checkingUpdate && updateUrl != null ? View.VISIBLE : View.GONE);
    }

    private void checkUpdate() {
        if (checkingUpdate) return;
        checkingUpdate = true;
        renderAbout();
        String installed = installedVersion();
        new Thread(() -> {
            try {
                var connection = (java.net.HttpURLConnection) new java.net.URL(
                    "https://api.github.com/repos/zirrok80/gpx-ride/releases/latest").openConnection();
                connection.setConnectTimeout(8000);
                connection.setReadTimeout(8000);
                connection.setRequestProperty("User-Agent", "GPX-Ride/" + installed);
                org.json.JSONObject release;
                try (var input = connection.getInputStream();
                     var reader = new java.io.BufferedReader(new java.io.InputStreamReader(input, "UTF-8"))) {
                    StringBuilder json = new StringBuilder();
                    char[] buffer = new char[4096];
                    for (int n; (n = reader.read(buffer)) != -1;) {
                        if (json.length() + n > 524288) throw new java.io.IOException();
                        json.append(buffer, 0, n);
                    }
                    release = new org.json.JSONObject(json.toString());
                } finally {
                    connection.disconnect();
                }
                String tag = release.getString("tag_name");
                String url = AppRelease.DOWNLOAD + tag + "/GPX-Ride.apk";
                boolean newer = AppRelease.newer(tag, installed);
                if (newer) {
                    var assets = release.getJSONArray("assets");
                    boolean found = false;
                    for (int i = 0; i < assets.length(); i++) {
                        if (url.equals(assets.getJSONObject(i).optString("browser_download_url"))) found = true;
                    }
                    if (!found) throw new java.io.IOException();
                }
                String status = newer ? "Update verfügbar: " + tag.substring(1) + "\n\n"
                    + release.optString("body", "").trim() : "Du bist auf dem neuesten Stand.";
                runOnUiThread(() -> finishUpdateCheck(status.trim(), newer ? url : null));
            } catch (java.io.IOException | org.json.JSONException | IllegalArgumentException e) {
                runOnUiThread(() -> finishUpdateCheck(null, null));
            }
        }, "release-check").start();
    }

    private void finishUpdateCheck(String status, String url) {
        if (isDestroyed() || isFinishing()) return;
        checkingUpdate = false;
        if (status != null) {
            riders.edit().putLong("updateChecked", System.currentTimeMillis())
                .putString("updateVersion", installedVersion()).putString("updateStatus", status)
                .putString("updateUrl", url).apply();
        }
        updateStatus = status == null ? "Update-Prüfung fehlgeschlagen. Bitte erneut prüfen." : status;
        updateUrl = url;
        renderAbout();
        if (url != null && !dummyMode && about == null && rideUiVisible && hasWindowFocus()
                && visibleSubpage == null && !running && elapsedMs == 0 && !importing) showAbout();
    }

    private void addSource(LinearLayout content, TextView sources) {
        sources.setTextSize(13);
        sources.setTextColor(DIM);
        sources.setBackground(null);
        sources.setGravity(Gravity.CENTER);
        content.addView(sources, top(-1, dp(48), 8));
    }

    private ScrollView subpageScroll(LinearLayout page) {
        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        return scroll;
    }

    private void createProfileSettings() {
        profilePage = createSubpage("Fahrprofil", "Zurück zu den Einstellungen");
        profileScroll = subpageScroll(profilePage);
        LinearLayout content = column();
        profileScroll.addView(content);
        LinearLayout profile = settingsSurface(content, 0);
        TextView massTitle = text("Gesamtgewicht", 18, INK, true);
        massTitle.setAccessibilityHeading(true);
        profile.addView(massTitle);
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
            if (saveMass()) {
                hideKeyboard();
                profilePage.requestFocus();
            }
            return true;
        });
        massInput.setOnFocusChangeListener((view, focused) -> {
            if (!focused) saveMass();
        });
        massControls.addView(massInput, new LinearLayout.LayoutParams(dp(100), dp(46)));
        massControls.addView(text("kg", 14, DIM, true), start(-2, -2, 8));
        profile.addView(massControls, top(-1, -2, 10));
        LinearLayout zones = section(content, "TRAININGSBEREICHE");
        option(zones, RideIcon.POWER, "Leistungszonen", null, v -> powerZoneEditor.open());
        zones.addView(metricRule(), start(-1, 1, 54));
        option(zones, RideIcon.HEART, "Herzfrequenzbereiche", null, v -> heartRateEditor.open());

        LinearLayout weather = settingsSurface(content, 12);
        Switch wind = settingsSwitch("Windsimulation", windSimulation);
        wind.setOnCheckedChangeListener((view, enabled) -> {
            windSimulation = enabled;
            prefs.edit().putBoolean(WIND_SIMULATION_KEY, enabled).apply();
            resetWind();
        });
        weather.addView(wind, top(-1, -2, 0));
        weather.addView(text("Beeinflusst Tempo und Trainerwiderstand anhand der Winddaten von Open-Meteo.",
            13, DIM, false));
    }

    private void createDisplaySettings() {
        displayPage = createSubpage("Anzeige und Ton", "Zurück zu den Einstellungen");
        displayScroll = subpageScroll(displayPage);
        LinearLayout content = column();
        displayScroll.addView(content);
        LinearLayout display = settingsSurface(content, 0);
        Switch sound = settingsSwitch("Segment- und Intervalltöne", prefs.getBoolean("segmentSounds", true));
        sound.setOnCheckedChangeListener((view, enabled) -> {
            prefs.edit().putBoolean("segmentSounds", enabled).apply();
            segmentSounds.enabled(enabled);
        });
        display.addView(sound, top(-1, -2, 3));
        Switch ghost = settingsSwitch("Geist anzeigen", showGhost);
        display.addView(ghost, top(-1, -2, 3));

        RadioGroup ghostSource = new RadioGroup(this);
        ghostSource.setOrientation(LinearLayout.HORIZONTAL);
        RadioButton last = settingsOption(LAST_RIDE);
        RadioButton fastest = settingsOption(FASTEST_RIDE);
        ghostSource.addView(last, new RadioGroup.LayoutParams(0, -2, 1));
        ghostSource.addView(fastest, new RadioGroup.LayoutParams(0, -2, 1));
        ghostSource.check(fastestGhost ? fastest.getId() : last.getId());
        ghostSource.setVisibility(showGhost ? View.VISIBLE : View.GONE);
        ghostSource.setOnCheckedChangeListener((group, checked) -> {
            fastestGhost = checked == fastest.getId();
            prefs.edit().putBoolean(FASTEST_GHOST_KEY, fastestGhost).apply();
            refreshData();
        });
        display.addView(ghostSource, top(-1, -2, 0));
        ghost.setOnCheckedChangeListener((view, enabled) -> {
            showGhost = enabled;
            ghostSource.setVisibility(enabled ? View.VISIBLE : View.GONE);
            prefs.edit().putBoolean("showGhost", enabled).apply();
            refreshData();
        });
    }

    private Switch settingsSwitch(String label, boolean checked) {
        Switch toggle = new Switch(this);
        toggle.setText(label);
        toggle.setTextSize(15);
        toggle.setTextColor(INK);
        toggle.setMinHeight(dp(48));
        toggle.setSwitchPadding(dp(8));
        toggle.setTrackTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}},
            new int[] {SWITCH_GREEN, DIM}));
        toggle.setChecked(checked);
        return toggle;
    }

    private RadioButton settingsOption(String label) {
        RadioButton option = new RadioButton(this);
        option.setId(View.generateViewId());
        option.setText(label);
        option.setTextSize(13);
        option.setTextColor(INK);
        option.setMinHeight(dp(44));
        return option;
    }

    private LinearLayout settingsCard(LinearLayout parent, String title, int margin) {
        LinearLayout card = settingsSurface(parent, margin);
        TextView heading = text(title, 18, INK, true);
        heading.setAccessibilityHeading(true);
        card.addView(heading);
        return card;
    }

    private LinearLayout settingsSurface(LinearLayout parent, int margin) {
        LinearLayout card = column();
        card.setBackground(shape(SURFACE, 16, 0));
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        parent.addView(card, top(-1, -2, margin));
        return card;
    }

    private EditText numberField(String hint) {
        EditText field = new EditText(this);
        field.setId(View.generateViewId());
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setSelectAllOnFocus(true);
        field.setTextSize(17);
        field.setTextColor(INK);
        field.setHintTextColor(DIM);
        field.setHint(hint);
        field.setPadding(dp(10), 0, dp(8), 0);
        field.setBackground(shape(INSET, 10, OUTLINE));
        return field;
    }

    private LinearLayout labeledField(String label, View field) {
        LinearLayout view = column();
        TextView title = text(label, 14, INK, true);
        title.setLabelFor(field.getId());
        view.addView(title);
        view.addView(field, top(-1, dp(44), 4));
        return view;
    }

    private static int positiveNumber(EditText field) {
        try {
            return Math.max(0, Integer.parseInt(field.getText().toString().trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private final class ZoneLimitFields {
        private final LinearLayout rows = column();
        private final List<EditText> lowers = new ArrayList<>();
        private final List<TextView> uppers = new ArrayList<>();
        private boolean loading;
        private boolean edited;
        private final TextWatcher changes = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable value) {
                if (loading) return;
                edited = true;
                updateUpperBounds();
            }
        };

        void clear() {
            rows.removeAllViews();
            lowers.clear();
            uppers.clear();
            edited = false;
        }

        void add(String zone, int shade, String unit) {
            LinearLayout range = row();
            range.setGravity(Gravity.CENTER_VERTICAL);
            View color = new View(MainActivity.this);
            color.setBackground(shape(shade, 4, 0));
            range.addView(color, new LinearLayout.LayoutParams(dp(6), dp(26)));
            TextView name = text(zone, 14, INK, true);
            LinearLayout.LayoutParams nameSize = weight(1);
            nameSize.setMarginStart(dp(10));
            range.addView(name, nameSize);

            if (uppers.isEmpty()) {
                TextView zero = text("0", 16, DIM, false);
                zero.setGravity(Gravity.CENTER);
                range.addView(zero, new LinearLayout.LayoutParams(dp(64), -2));
            } else {
                EditText lower = numberField("—");
                lower.setContentDescription(zone + " ab " + unit);
                lower.setGravity(Gravity.CENTER);
                lower.setPadding(dp(6), 0, dp(6), 0);
                lower.addTextChangedListener(changes);
                lowers.add(lower);
                range.addView(lower, new LinearLayout.LayoutParams(dp(64), dp(42)));
            }
            TextView upper = text("", 14, DIM, false);
            uppers.add(upper);
            range.addView(upper, start(dp(62), -2, 8));
            rows.addView(range, top(-1, dp(46), 4));
        }

        void load(IntUnaryOperator lowerBound, boolean manual) {
            loading = true;
            for (int i = 0; i < lowers.size(); i++) {
                EditText field = lowers.get(i);
                field.setText(lowerBound == null ? "" : Integer.toString(lowerBound.applyAsInt(i + 1)));
                field.setError(null);
            }
            loading = false;
            edited = manual;
            updateUpperBounds();
        }

        private void updateUpperBounds() {
            int previous = 0;
            for (int i = 0; i < lowers.size(); i++) {
                int next = positiveNumber(lowers.get(i));
                uppers.get(i).setText(next > previous && (i == 0 || previous > 0) ? format("– %d", next - 1) : "–");
                previous = next;
            }
            uppers.get(lowers.size()).setText(previous > 0 ? "– ∞" : "–");
        }

        int[] read() {
            int[] result = new int[lowers.size()];
            int previous = 0;
            for (int i = 0; i < result.length; i++) {
                EditText field = lowers.get(i);
                field.setError(null);
                int value = positiveNumber(field);
                if (value <= previous) {
                    field.setError("Die Untergrenzen müssen von Bereich zu Bereich steigen.");
                    return null;
                }
                result[i] = value;
                previous = value;
            }
            return result;
        }
    }

    private final class HeartRateEditor {
        private final LinearLayout page = createSubpage("Herzfrequenzbereiche", "Zurück zum Fahrprofil");
        private final ScrollView scroll = new ScrollView(MainActivity.this);
        private final EditText maximum = numberField("bpm");
        private final EditText resting = numberField("bpm");
        private final ZoneLimitFields limits = new ZoneLimitFields();
        private final Button reset;

        HeartRateEditor() {
            scroll.setClipToPadding(false);
            page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
            LinearLayout content = column();
            scroll.addView(content);

            LinearLayout values = settingsCard(content, "Pulswerte", 0);
            LinearLayout valueRow = row();
            valueRow.addView(labeledField("Maximalpuls", maximum), weight(1));
            LinearLayout.LayoutParams restSize = weight(1);
            restSize.setMarginStart(dp(10));
            valueRow.addView(labeledField("Ruhepuls", resting), restSize);
            values.addView(valueRow, top(-1, -2, 8));
            values.addView(button("Automatisch berechnen", false, v -> calculate()), top(-1, dp(44), 10));

            LinearLayout ranges = settingsCard(content, "Bereiche · bpm", 12);
            for (var zone : HeartRateZones.ZONES) limits.add(zone.name(), zone.color(), "bpm");
            ranges.addView(limits.rows);

            reset = button("Bereiche zurücksetzen", false, v -> {
                saveHeartRateZones(null);
                loadValues();
                hideKeyboard();
                page.requestFocus();
                toast("Pulsbereiche zurückgesetzt.");
            });
            content.addView(reset, top(-1, dp(44), 8));
        }

        void open() {
            loadValues();
            showSubpage(page);
            scroll.scrollTo(0, 0);
        }

        private void loadValues() {
            var saved = heartRateZones;
            maximum.setText(saved == null ? "" : Integer.toString(saved.maximum));
            resting.setText(saved == null ? "" : Integer.toString(saved.resting));
            maximum.setError(null);
            resting.setError(null);
            limits.load(saved == null ? null : saved::lower, saved != null && !saved.matchesAutomatic());
            reset.setVisibility(saved == null ? View.GONE : View.VISIBLE);
        }

        private void calculate() {
            var zones = collectZones(false);
            if (zones == null) return;
            limits.load(zones::lower, false);
            hideKeyboard();
            page.requestFocus();
        }

        private boolean saveChanges() {
            if (heartRateZones == null && maximum.length() == 0 && resting.length() == 0 && !limits.edited) {
                return true;
            }
            var zones = collectZones(limits.edited);
            if (zones == null) return false;
            if (heartRateZones == null || !zones.serialize().equals(heartRateZones.serialize())) {
                saveHeartRateZones(zones);
            }
            return true;
        }

        private HeartRateZones collectZones(boolean manual) {
            maximum.setError(null);
            resting.setError(null);
            int max = positiveNumber(maximum);
            int rest = positiveNumber(resting);
            if (max == 0 || rest == 0) {
                if (max == 0) maximum.setError("Maximalpuls eingeben.");
                if (rest == 0) resting.setError("Ruhepuls eingeben.");
                return null;
            }
            if (max <= rest) {
                maximum.setError("Der Maximalpuls muss über dem Ruhepuls liegen.");
                return null;
            }
            if (!manual) {
                try {
                    return HeartRateZones.automatic(max, rest);
                } catch (IllegalArgumentException e) {
                    maximum.setError("Der Abstand ist zu klein für fünf Bereiche.");
                    return null;
                }
            }
            int[] boundaries = limits.read();
            return boundaries == null ? null : HeartRateZones.manual(max, rest, boundaries);
        }
    }

    private void saveHeartRateZones(HeartRateZones zones) {
        heartRateZones = zones;
        var editor = prefs.edit();
        if (zones == null) editor.remove(HEART_RATE_ZONES_KEY);
        else editor.putString(HEART_RATE_ZONES_KEY, zones.serialize());
        editor.apply();
        displayHeartRate(dummyMode ? (running ? dummyPulse() : 0) : livePulse);
    }

    private void savePowerZones(PowerZones zones) {
        powerZones = zones;
        var editor = prefs.edit();
        if (zones == null) editor.remove(POWER_ZONES_KEY);
        else editor.putString(POWER_ZONES_KEY, zones.serialize());
        editor.apply();
        refreshData();
    }

    private final class PowerZoneEditor {
        private final LinearLayout page = createSubpage("Leistungszonen", "Zurück zum Fahrprofil");
        private final ScrollView scroll = new ScrollView(MainActivity.this);
        private final EditText ftp = numberField("W");
        private final ZoneLimitFields limits = new ZoneLimitFields();
        private final Button zoneCount, reset;
        private PowerZones saved;
        private int count = PowerZones.DEFAULT_COUNT;

        PowerZoneEditor() {
            scroll.setClipToPadding(false);
            page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
            LinearLayout content = column();
            scroll.addView(content);

            LinearLayout values = settingsCard(content, "Leistungsprofil", 0);
            LinearLayout valueRow = row();
            valueRow.addView(labeledField("FTP (Watt)", ftp), weight(1));
            zoneCount = button("", false, v -> chooseCount());
            zoneCount.setId(View.generateViewId());
            LinearLayout.LayoutParams countSize = weight(1);
            countSize.setMarginStart(dp(10));
            valueRow.addView(labeledField("Zonenanzahl", zoneCount), countSize);
            values.addView(valueRow, top(-1, -2, 8));
            values.addView(button("Automatisch berechnen", false, v -> {
                var zones = automaticZones(true);
                if (zones != null) {
                    limits.load(zones::lower, false);
                    hideKeyboard();
                    page.requestFocus();
                }
            }), top(-1, dp(44), 10));

            LinearLayout ranges = settingsCard(content, "Bereiche · W", 12);
            ranges.addView(limits.rows);
            reset = button("Zonen zurücksetzen", false, v -> {
                savePowerZones(null);
                loadValues();
                hideKeyboard();
                page.requestFocus();
                toast("Leistungszonen zurückgesetzt.");
            });
            content.addView(reset, top(-1, dp(44), 8));
        }

        void open() {
            loadValues();
            showSubpage(page);
            scroll.scrollTo(0, 0);
        }

        private void loadValues() {
            saved = powerZones;
            ftp.setText(saved == null ? "" : Integer.toString(saved.ftp));
            ftp.setError(null);
            count = saved == null ? PowerZones.DEFAULT_COUNT : saved.count();
            showZones(saved);
            reset.setVisibility(saved == null ? View.GONE : View.VISIBLE);
        }

        private void chooseCount() {
            hideKeyboard();
            page.requestFocus();
            List<Integer> choices = PowerZones.COUNTS;
            String[] labels = new String[choices.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = format("%d Zonen", choices.get(i));
            showSheet(new AlertDialog.Builder(MainActivity.this).setTitle("Zonenanzahl")
                .setSingleChoiceItems(labels, choices.indexOf(count), (dialog, selected) -> {
                    dialog.dismiss();
                    int next = choices.get(selected);
                    if (next == count) return;
                    count = next;
                    int watts = positiveNumber(ftp);
                    boolean useSaved = saved != null && saved.count() == count && saved.ftp == watts;
                    showZones(useSaved ? saved : automaticZones(false));
                })
                .setNegativeButton("Abbrechen", null).create());
        }

        private void showZones(PowerZones zones) {
            zoneCount.setText(format("%d ▾", count));
            zoneCount.setContentDescription(format("Zonenanzahl wählen, aktuell %d", count));
            limits.clear();
            for (int i = 0; i < count; i++) {
                var zone = PowerZones.zone(count, i);
                limits.add(zone.name(), zone.color(), "W");
            }
            limits.load(zones == null ? null : zones::lower, zones != null && !zones.matchesAutomatic());
        }

        private PowerZones automaticZones(boolean showErrors) {
            int watts = positiveNumber(ftp);
            if (showErrors) ftp.setError(null);
            if (watts == 0) {
                if (showErrors) ftp.setError("FTP in Watt eingeben.");
                return null;
            }
            try {
                return PowerZones.automatic(watts, count);
            } catch (IllegalArgumentException | ArithmeticException e) {
                if (showErrors) ftp.setError("Für diesen FTP-Wert lassen sich keine eindeutigen Zonengrenzen berechnen.");
                return null;
            }
        }

        private boolean saveChanges() {
            if (powerZones == null && ftp.length() == 0 && count == PowerZones.DEFAULT_COUNT && !limits.edited) {
                return true;
            }
            PowerZones zones;
            if (limits.edited) {
                ftp.setError(null);
                int watts = positiveNumber(ftp);
                if (watts == 0) {
                    ftp.setError("FTP in Watt eingeben.");
                    return false;
                }
                int[] boundaries = limits.read();
                zones = boundaries == null ? null : PowerZones.manual(watts, boundaries);
            } else {
                zones = automaticZones(true);
            }
            if (zones == null) return false;
            if (powerZones == null || !zones.serialize().equals(powerZones.serialize())) savePowerZones(zones);
            return true;
        }
    }

    private void addSettingsDevice(LinearLayout devices, String name, DeviceKind kind) {
        LinearLayout device = row();
        device.setGravity(Gravity.CENTER_VERTICAL);
        device.setPadding(dp(16), dp(10), dp(12), dp(10));
        RideIcon symbol = switch (kind) {
            case TRAINER -> RideIcon.TRAINER;
            case CONTROLLER -> RideIcon.CONTROL;
            case HEART_RATE -> RideIcon.HEART;
        };
        device.addView(icon(symbol, 22, ACCENT), dp(22), dp(22));
        LinearLayout details = column();
        details.setPadding(dp(16), 0, 0, 0);
        details.addView(text(name, 15, INK, true));
        TextView status = text("", 12, DIM, false);
        details.addView(status);
        device.addView(details, weight(1));
        Button action = button("Suchen", false, v -> connectOrDisconnect(kind));
        device.addView(action, start(dp(86), dp(44), 9));
        if (devices.getChildCount() > 0) devices.addView(metricRule(), start(-1, 1, 54));
        devices.addView(device);
        settingsDevices.put(kind, new DeviceRow(name, status, action));
    }

    private void showSettings() {
        if (visibleSubpage == settingsPage) return;
        showSubpage(settingsPage);
        settingsScroll.scrollTo(0, 0);
        refreshSettingsDevices();
    }

    private void showSubpage(LinearLayout page) {
        if (page != resultPage || finishedRide == null) celebration.dismiss();
        if (visibleSubpage == page) return;
        if (visibleSubpage != null) {
            if (visibleSubpage == profilePage) {
                hideKeyboard();
                massInput.clearFocus();
            }
            visibleSubpage.setVisibility(View.GONE);
        }
        visibleSubpage = page;
        refreshRideView();
        ridePage.setVisibility(View.GONE);
        refreshStartAttention();
        page.setVisibility(View.VISIBLE);
        page.setAlpha(0.55f);
        page.setTranslationY(dp(8));
        page.animate().alpha(1).translationY(0).setDuration(160).start();
        page.requestFocus();
        if (Build.VERSION.SDK_INT >= 33 && subpageBack == null) {
            subpageBack = this::hideSubpage;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, subpageBack);
        }
    }

    private void hideSubpage() {
        hideSubpage(true);
    }

    private void hideSubpage(boolean confirmInvalidSettings) {
        if (visibleSubpage == null) return;
        if (visibleSubpage == resultPage) {
            if (savingResult || rideDecision != null && !rideDecision.canCancel()) return;
            rideDecision = null;
            LinearLayout parent = resultReturnPage;
            resultReturnPage = null;
            if (parent != null) {
                showSubpage(parent);
                refreshSettingsDevices();
                if (parent == statisticsPage) refreshStatistics();
                return;
            }
        }
        if (visibleSubpage == heartRateEditor.page || visibleSubpage == powerZoneEditor.page) {
            hideKeyboard();
            boolean valid = visibleSubpage == heartRateEditor.page
                ? heartRateEditor.saveChanges() : powerZoneEditor.saveChanges();
            if (!valid && confirmInvalidSettings) confirmDiscardSettings(() -> showSubpage(profilePage));
            else showSubpage(profilePage);
            return;
        }
        if (visibleSubpage == profilePage && !saveMass() && confirmInvalidSettings) {
            hideKeyboard();
            confirmDiscardSettings(() -> {
                showSavedMass();
                returnToSettings();
            });
            return;
        }
        if (visibleSubpage == savedRidesPage && savedRidesReturnPage != null) {
            LinearLayout parent = savedRidesReturnPage;
            savedRidesReturnPage = null;
            showSubpage(parent);
            refreshSettingsDevices();
            return;
        }
        if (visibleSubpage == workoutWorldPage) {
            showSubpage(workoutPreviewPage);
            return;
        }
        if (visibleSubpage == workoutPreviewPage) {
            showSubpage(workoutCategoryPage);
            return;
        }
        if (visibleSubpage == workoutCategoryPage) {
            showSubpage(workoutListPage);
            return;
        }
        if (visibleSubpage == workoutListPage || visibleSubpage == libraryPage) {
            showSubpage(rideChoicePage);
            return;
        }
        if (visibleSubpage == profilePage || visibleSubpage == displayPage
            || visibleSubpage == statisticsPage || visibleSubpage == savedRidesPage) {
            returnToSettings();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && subpageBack != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(subpageBack);
            subpageBack = null;
        }
        visibleSubpage.setVisibility(View.GONE);
        visibleSubpage = null;
        ridePage.setVisibility(View.VISIBLE);
        refreshRideView();
        refreshStartAttention();
    }

    private void returnToSettings() {
        showSubpage(settingsPage);
        refreshSettingsDevices();
    }

    private void confirmDiscardSettings(Runnable discard) {
        LinearLayout page = visibleSubpage;
        new AlertDialog.Builder(this).setTitle("Ungültige Eingaben")
            .setMessage("Korrigiere die markierten Felder oder verwirf deine Änderungen.")
            .setNegativeButton("Weiter bearbeiten", null)
            .setPositiveButton("Verwerfen", (dialog, which) -> {
                if (visibleSubpage == page) discard.run();
            })
            .show();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (visibleSubpage != null) hideSubpage();
        else if (fullscreen) toggleFullscreen();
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
        profileSummary.setText(format(mass == Math.rint(mass) ? "%.0f kg" : "%.1f kg", mass)
            + (powerZones == null ? "" : format(" · FTP %d W", powerZones.ftp)));
        int visibility = route == null && workout == null ? View.GONE : View.VISIBLE;
        settingsHistory.setVisibility(visibility);
        historyDivider.setVisibility(visibility);
        settingsDevices.forEach((kind, row) -> {
            String status = switch (kind) {
                case TRAINER -> trainerStatus;
                case CONTROLLER -> controllerStatus;
                case HEART_RATE -> heartRateStatus;
            };
            boolean ready = deviceReady(kind);
            String action = ready ? "Trennen" : "Suchen";
            row.status().setText(status);
            row.status().setTextColor(ready ? ACCENT : DIM);
            row.action().setText(action);
            row.action().setContentDescription(row.name() + " " + action.toLowerCase(Locale.GERMAN));
        });
        if (settingsDemo != null) {
            settingsDemo.setVisibility((!demoRoute || road.preparedRoute()) && !running ? View.VISIBLE : View.GONE);
        }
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
        TextView status = text("Suche läuft …", 13, INK, true);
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
        showSheet(scanDialog);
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

    private boolean saveMass() {
        try {
            float candidate = Float.parseFloat(massInput.getText().toString().replace(',', '.'));
            if (!Float.isFinite(candidate) || candidate < 30 || candidate > 200) throw new NumberFormatException();
            if (candidate != (float) mass) {
                pauseRide();
                mass = candidate;
                prefs.edit().putFloat("mass", candidate).apply();
            }
            showSavedMass();
            return true;
        } catch (NumberFormatException e) {
            massInput.setError("30 bis 200 kg eingeben.");
            return false;
        }
    }

    private void showSavedMass() {
        String saved = Float.toString((float) mass).replaceFirst("\\.0$", "").replace('.', ',');
        massInput.setText(saved);
        massInput.setError(null);
    }

    private void hideKeyboard() {
        var controller = getWindow().getInsetsController();
        if (controller != null) controller.hide(WindowInsets.Type.ime());
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_WORLD && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            if (rideDecision == null && !importing) {
                resolveRideBefore(() -> {
                    if (visibleSubpage != null) toast("3D-Paket wird geprüft …");
                    loadRoute(() -> library.importWorld(uri), false, true);
                });
            }
        } else if (requestCode == PICK_GPX && resultCode == RESULT_OK && data != null && data.getData() != null) {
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
        if ((route == null && workout == null) || importing) return;
        if (needsTrainer()) {
            connectOrDisconnect(DeviceKind.TRAINER);
            return;
        }
        boolean switchFromDemo = distance > 0 && demoRide && trainerReady;
        if (finishedRide != null || switchFromDemo) {
            resolveRideBefore(() -> {
                resetRide();
                startRide();
            });
        } else {
            startRide();
        }
    }

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        if (dummyMode && workout != null && workout3d && !running && elapsedMs == 0
                && visibleSubpage == null && event.getAction() == android.view.KeyEvent.ACTION_DOWN
                && event.getRepeatCount() == 0) {
            double step = switch (event.getKeyCode()) {
                case android.view.KeyEvent.KEYCODE_PAGE_DOWN -> 240;
                case android.view.KeyEvent.KEYCODE_PAGE_UP -> -240;
                case android.view.KeyEvent.KEYCODE_MOVE_HOME -> -workoutPreviewMeters;
                case android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> 20;
                case android.view.KeyEvent.KEYCODE_DPAD_LEFT -> -20;
                default -> 0;
            };
            if (step != 0) {
                workoutPreviewMeters = Math.max(0, workoutPreviewMeters + step);
                refreshData();
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    // Keyboard navigation for the offline Studio preview in the emulator.
    @Override public boolean onKeyDown(int keyCode, android.view.KeyEvent event) {
        if (workout == null && dummyMode && road.studioRoute() && route != null && !running && elapsedMs == 0
                && visibleSubpage == null && !importing && event.getRepeatCount() == 0) {
            double step = switch (keyCode) {
                case android.view.KeyEvent.KEYCODE_PAGE_DOWN -> 420;
                case android.view.KeyEvent.KEYCODE_PAGE_UP -> -420;
                case android.view.KeyEvent.KEYCODE_MOVE_HOME -> -route.length;
                case android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> 50;
                case android.view.KeyEvent.KEYCODE_DPAD_LEFT -> -50;
                default -> 0;
            };
            if (step != 0) {
                distance = Math.max(0, Math.min(route.length, distance + step));
                refreshData();
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }
    private void startRide() {
        if (workout == null && dummyMode && road.studioRoute() && elapsedMs == 0) distance = 0;
        requestWind();
        demoRide = dummyMode || !trainerReady;
        if (!demoRide && !bluetooth.start(rideGrade(), gear, mass)) {
            feedback = "Trainer noch beschäftigt. Bitte kurz warten.";
            refreshControls();
            return;
        }
        var service = new Intent(this, ActiveRideService.class)
            .putExtra(ActiveRideService.SIMULATED, demoRide);
        try {
            startService(service);
        } catch (IllegalStateException | SecurityException error) {
            if (!demoRide) bluetooth.pause();
            feedback = "Fahrtdienst konnte nicht gestartet werden.";
            refreshControls();
            return;
        }
        if (elapsedMs == 0) {
            rideRecording = new RideRecording(powerZones, heartRateZones);
            if (workout == null) rideRecording.segments(sections);
        }
        if (workout != null) {
            workout.resetHint();
            workoutPreviewMeters = 0;
        }
        if (demoRide) demoPowerAverage.clear();
        feedback = "";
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
            if (!running || (route == null && workout == null)) return;
            long now = SystemClock.elapsedRealtime();
            long interval = Math.max(0, now - tickAt);
            if (workout != null) interval = Math.min(interval, workout.duration() - elapsedMs);
            double dt = Math.min(0.5, interval / 1000.0);
            if (!demoRide && now - Math.max(startedAt, workout == null ? measurementAt : powerAt) > 5_000) {
                pauseRide();
                feedback = workout == null ? "Keine aktuellen Trainerdaten · Fahrt pausiert"
                    : "Keine aktuellen Leistungsdaten · Workout pausiert";
                refreshControls();
                return;
            }
            elapsedMs += interval;
            tickAt = now;
            double grade = rideGrade();
            if (demoRide) {
                double cadence = 88 - (gear - RidePhysics.DEFAULT_GEAR) * 2.0;
                int base = workout == null ? 170 : 100 + (gear - RidePhysics.DEFAULT_GEAR) * 15;
                int watts = Math.max(0, (int) Math.round(base + Math.max(0, grade) * 6 + 13 * Math.sin(elapsedMs / 6_000.0)));
                metrics = new BikeProtocol.Metrics(watts, cadence);
                demoPowerAverage.add(now, watts);
            }
            Integer watts = measuredPower(now);
            double headwind = routeWind == null ? 0 : routeWind.at(distance).headwind(route.headingRadians(distance));
            rideHeadwind += (headwind - rideHeadwind) * Math.min(1, dt / 2);
            speed = physics.advance(dt, watts == null ? 0 : watts, grade, mass, rideHeadwind);
            maxSpeed = Math.max(maxSpeed, speed);
            distance += speed * dt;
            if (workout == null) distance = Math.min(route.length, distance);
            rideRecording.update(elapsedMs, Math.min(interval, 500), distance, watts, dummyMode ? dummyPulse() : livePulse);
            if (workout == null) {
                approach.advance(speed, dt);
                cues.advance(sections, distance, speed, segmentEvents);
            } else if (workout.advance(elapsedMs, Math.min(interval, 500), watts, displayedPower(now)) && rideUiVisible) {
                segmentSounds.beep();
            }
            if (!demoRide) updateTrainer();
            if (goalReached()) {
                finishRide();
                return;
            }
            if (rideUiVisible) refreshData();
            ui.postDelayed(this, 200);
        }
    };

    private void pauseRide() {
        if (!running) return;
        running = false;
        stopService(new Intent(this, ActiveRideService.class));
        ui.removeCallbacks(tick);
        rideRecording.breakPowerInterval();
        if (workout != null) workout.resetHint();
        if (!demoRide) bluetooth.pause();
        physics.reset();
        speed = 0;
        approach.advance(0, 0);
        rideHeadwind = 0;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        refreshControls();
        refreshData();
    }

    private void resetRide() {
        pauseRide();
        cues = new Segments.Cues();
        celebration.dismiss();
        segmentSounds.stopReward();
        if (savedCompleteRide()) previousRides = previousRides.withCompletedRide(finishedRide);
        finishedRide = null;
        rideSaved = false;
        savedRideId = null;
        rideRecording = new RideRecording();
        distance = 0;
        speed = 0;
        maxSpeed = 0;
        elapsedMs = 0;
        workoutPreviewMeters = 0;
        if (workout != null) workout = new Workout.Session(workout.plan, workout.ftp);
        gear = RidePhysics.DEFAULT_GEAR;
        physics.reset();
        if (map != null) map.fit();
    }

    private void finishRide() {
        if ((route == null && workout == null) || elapsedMs == 0 || finishedRide != null) return;
        finishedRide = rideRecording.finish(elapsedMs, distance);
        pauseRide();
        feedback = workout == null ? "Ziel erreicht" : "Workout abgeschlossen";
        refreshControls();
        refreshData();
        if (rideUiVisible) showRideDecision(false, null);
    }

    private boolean savedCompleteRide() {
        return workout == null && rideSaved && finishedRide != null && goalReached();
    }

    private boolean goalReached() {
        return workout != null ? elapsedMs >= workout.duration() : route != null && distance >= route.length;
    }

    private double rideGrade() {
        return workout == null ? route.grade(distance) : 0;
    }

    private void resolveRideBefore(Runnable next) {
        if (elapsedMs > 0 && !rideSaved) showRideDecision(finishedRide == null, next);
        else next.run();
    }

    private void showRideDecision(boolean canCancel, Runnable next) {
        if (rideDecision != null) return;
        boolean completed = goalReached();
        var result = finishedRide == null ? rideRecording.finish(elapsedMs, distance) : finishedRide;
        Double energy = result.watts() == null ? null : rideRecording.kilojoules();
        var workoutSummary = workout == null ? null : workout.summary();
        rideDecision = new RideDecision(canCancel, next, result, completed, energy, workoutSummary);
        var slides = rideResultSlides(result.duration(), distance, result.watts(), result.pulse(),
            energy, result.powerZoneTimes(), result.powerDistribution(), result.heartRate(), result.peakPower(),
            workout == null && completed ? RideComparison.from(previousRides.last()) : null, null, workout == null);
        if (workout == null) {
            showResultPage(route.name + (completed ? " · Ziel erreicht" : " · Teilfahrt"), slides);
        } else {
            showResultPage(workoutName(workout.plan) + (completed ? " · Abgeschlossen" : " · Vorzeitig beendet"),
                workoutResultSlides(slides, workout.plan, workoutSummary, result.duration()));
        }
    }

    private void deleteResult() {
        if (savingResult || rideDecision == null) return;
        RideDecision decision = rideDecision;
        rideDecision = null;
        hideSubpage();
        resetRide();
        feedback = workout == null ? "Fahrt gelöscht" : "Workout gelöscht";
        refreshControls();
        refreshData();
        if (decision.next() != null) decision.next().run();
    }

    private void saveResult() {
        if (savingResult || rideDecision == null) return;
        RideDecision decision = rideDecision;
        String savedRoute = workout == null ? routeId : workout.plan.id();
        Route riddenRoute = workout == null ? route : null;
        setResultSaving(true);
        fileReader.execute(() -> {
            try {
                long id = library.saveRide(savedRoute, riddenRoute, decision.result(), decision.completed(), decision.energy(),
                    decision.workoutSummary());
                ui.post(() -> {
                    if (isDestroyed()) return;
                    finishedRide = decision.result();
                    rideSaved = true;
                    if (decision.workoutSummary() == null) segmentHistory.add(sections, finishedRide, System.currentTimeMillis());
                    savedRideId = id;
                    feedback = workout == null ? "Fahrt gespeichert" : "Workout gespeichert";
                    rideDecision = null;
                    setResultSaving(false);
                    hideSubpage();
                    if (visibleSubpage == savedRidesPage) refreshSavedRides();
                    refreshControls();
                    refreshData();
                    if (decision.next() != null) decision.next().run();
                });
            } catch (RuntimeException e) {
                android.util.Log.w("GPXRide", "Could not save ride", e);
                ui.post(() -> {
                    if (isDestroyed()) return;
                    setResultSaving(false);
                    toast("Fahrt konnte nicht gespeichert werden.");
                });
            }
        });
    }

    private void setResultSaving(boolean busy) {
        savingResult = busy;
        for (int i = 0; i < resultActions.getChildCount(); i++) {
            resultActions.getChildAt(i).setEnabled(!busy);
        }
    }

    @Override public void shift(int direction) {
        int next = Math.max(RidePhysics.LOW_GEAR, Math.min(RidePhysics.HIGH_GEAR, gear + direction));
        if (next == gear) return;
        gear = next;
        if (running && !demoRide) updateTrainer();
        refreshControls();
        refreshData();
    }

    private void updateTrainer() {
        bluetooth.update(rideGrade(), gear, RidePhysics.windGrade(speed, mass, rideHeadwind));
    }

    @Override public void metrics(BikeProtocol.Metrics value) {
        metrics = value;
        measurementAt = SystemClock.elapsedRealtime();
        if (value.hasPower()) {
            if (measurementAt - powerAt >= POWER_TIMEOUT_MS) trainerPowerAverage.clear();
            trainerPowerAverage.add(measurementAt, value.watts());
            trainerWatts = value.watts();
            powerAt = measurementAt;
            ui.removeCallbacks(expirePower);
            ui.postDelayed(expirePower, POWER_TIMEOUT_MS);
        }
        if (!running) refreshData();
    }

    private final Runnable expirePower = this::refreshData;

    @Override public void trainer(String status, boolean ready) {
        trainerStatus = status;
        trainerReady = ready;
        if (!ready) {
            measurementAt = 0;
            powerAt = 0;
            trainerPowerAverage.clear();
            ui.removeCallbacks(expirePower);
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
        displayHeartRate(bpm);
        ui.postDelayed(clearHeartRate, HEART_RATE_TIMEOUT_MS);
    }

    private final Runnable clearHeartRate = () -> {
        livePulse = 0;
        displayHeartRate(0);
    };

    private void displayHeartRate(int bpm) {
        HeartRateZones zones = rideInProgress() ? rideRecording.heartRateZones : heartRateZones;
        var zone = bpm > 0 && zones != null ? zones.zoneFor(bpm) : null;
        String value = bpm > 0 ? format("%d", bpm) : "—";
        if (!value.contentEquals(heartRateValue.getText())) heartRateValue.setText(value);
        int color = zone == null ? INK : zone.color();
        if (heartRateValue.getCurrentTextColor() != color) heartRateValue.setTextColor(color);
        heartRateValue.setContentDescription(zone == null ? null : format("%d Schläge pro Minute, %s", bpm, zone.name()));
        if (workout != null) {
            mirrorMetric(heartRateValue, workoutHeartRate);
            mirrorMetric(heartRateValue, workoutHudHeartRate);
            workoutHeartRate.setContentDescription(heartRateValue.getContentDescription());
            workoutHudHeartRate.setContentDescription(heartRateValue.getContentDescription());
        } else if (fullscreen) {
            mirrorMetric(heartRateValue, hudValues.get(heartRateValue));
        }
    }

    private int dummyPulse() {
        double bpm = 91 + metrics.watts() * 0.22 + 5 * Math.sin(elapsedMs / 25_000.0);
        return (int) Math.round(Math.min(185, bpm));
    }

    @Override public void controlLost(String message) {
        pauseRide();
        feedback = message + (workout == null ? " Fahrt pausiert." : " Workout pausiert.");
        refreshControls();
    }

    private void refreshControls() {
        if (mainAction == null) return;
        boolean deviceConnected = trainerReady || controllerReady || heartRateReady;
        settingsButton.getForeground().setTint(deviceConnected ? ACCENT : INK);
        refreshSettingsDevices();
        refreshRideView();
        if (workout != null) {
            refreshStartAttention();
            boolean workoutEnabled = !importing;
            Drawable workoutIcon = running ? workoutPauseIcon : workoutPlayIcon;
            workoutAction.setEnabled(workoutEnabled);
            workoutAction.setAlpha(workoutEnabled ? 1f : .45f);
            workoutAction.setForeground(workoutEnabled ? workoutIcon : null);
            workoutAction.setContentDescription(workoutActionLabel());
            Drawable workoutBackground = workoutEnabled && !running ? workoutActionStart : workoutActionIdle;
            if (workoutAction.getBackground() != workoutBackground) workoutAction.setBackground(workoutBackground);
            workoutEnd.setVisibility(canEndPausedRide() ? View.VISIBLE : View.GONE);
            String status = running ? (demoRide ? "Dummy · simulierte Leistung" : "Manueller Modus")
                : elapsedMs > 0 && finishedRide == null ? "Pausiert"
                : dummyMode ? "Dummy · manueller Modus" : trainerReady ? "Trainer bereit" : trainerStatus;
            workoutStatus.setText(feedback.isEmpty() ? status : feedback);
            refreshWorkoutHudNotice();
            return;
        }
        int mapVisibility = route == null ? View.GONE : View.VISIBLE;
        mapCredits.setVisibility(mapVisibility);
        mainAction.setVisibility(importing ? View.VISIBLE : mapVisibility);
        stopAction.setVisibility(canEndPausedRide() ? View.VISIBLE : View.GONE);
        manageSegments.setVisibility(mapVisibility);
        profileZoom.setVisibility(route != null && route.hasElevation ? View.VISIBLE : View.GONE);
        elevation.setVisibility(route != null && route.hasElevation ? View.VISIBLE : View.GONE);
        mapEmpty.setVisibility(route == null ? View.VISIBLE : View.GONE);
        mapEmpty.setEnabled(!importing);
        Drawable icon = running ? pauseIcon : playIcon;
        mainAction.setForeground(importing ? null : icon);
        mainAction.setText(importing ? "…" : "");
        mainAction.setContentDescription(rideActionLabel());
        mainAction.setEnabled(!importing && route != null);
        mainAction.setAlpha(mainAction.isEnabled() ? 1f : .45f);
        Drawable background = mainAction.isEnabled() && !running ? startActionBackground : idleActionBackground;
        if (mainAction.getBackground() != background) mainAction.setBackground(background);
        refreshStartAttention();
        refreshHudNotice();
        if (!feedback.isEmpty()) {
            notice.setText(feedback);
            notice.setTextColor(AMBER);
        } else if (dummyMode) {
            notice.setText(running ? "Dummy-Modus · simulierte Fahrdaten"
                : distance > 0 && distance < route.length ? "Dummy-Modus · pausiert" : "Dummy-Modus");
            notice.setTextColor(DIM);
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

    private void refreshHudNotice() {
        hudNotice.setText(feedback);
        hudNotice.setVisibility(fullscreen && !fullscreenWorkout && !feedback.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void positionRideControls(boolean showingModel) {
        float offset = 0;
        if (fullscreen) offset = dp(54);
        else if (showingModel) {
            float clearance = RoadCockpit.visibleHeight(road.getWidth(), road.getHeight()) + dp(6);
            float available = rideActions.getTop() - mapReadout.getBottom() - dp(8);
            offset = Math.max(0, Math.min(available, clearance - dp(28)));
        }
        rideActions.setTranslationY(-offset);
        windBadge.setTranslationY(-offset);
    }

    private void refreshRideView() {
        body.setVisibility(workout == null ? View.VISIBLE : View.GONE);
        workoutPanel.setVisibility(workout == null ? View.GONE : View.VISIBLE);
        if (workout != null) {
            road.show(false);
            refreshWorkoutWorld();
            return;
        }
        roadMode = road.show(roadMode);
        boolean showingModel = roadMode && road.ready();
        // Filament briefly loses readiness when the viewport changes size.
        boolean canExpand = roadMode && (fullscreen || showingModel) && visibleSubpage == null
            && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        expand.setVisibility(canExpand ? View.VISIBLE : View.GONE);
        setFullscreen(canExpand && prefs.getBoolean("fullscreen3d", false));
        mapReadout.setVisibility(route != null && !fullscreen ? View.VISIBLE : View.GONE);
        positionRideControls(showingModel);
        osmCredit.setVisibility(showingModel ? View.GONE : View.VISIBLE);
        map.setVisibility(showingModel ? View.GONE : View.VISIBLE);
        mapControls.setVisibility(route != null && !fullscreen && !showingModel ? View.VISIBLE : View.GONE);
        viewMode.setVisibility(road.available() || roadMode ? View.VISIBLE : View.GONE);
        viewMode.setText(showingModel || fullscreen ? "" : roadMode ? "3D …" : "3D");
        viewMode.setForeground(showingModel || fullscreen ? mapIcon : null);
        String action = roadMode ? "Streckenkarte anzeigen" : "3D-Ansicht anzeigen";
        viewMode.setContentDescription(action);
        viewMode.setTooltipText(action);
    }

    private void refreshStartAttention() {
        boolean visible = workout == null && mainAction.isEnabled() && !running && elapsedMs == 0
            && visibleSubpage == null && hasWindowFocus();
        if (visible == startAttentionVisible) return;
        startAttentionVisible = visible;
        if (visible && ValueAnimator.areAnimatorsEnabled()) {
            startActionPulse.start();
        } else {
            startActionPulse.cancel();
            startActionShape.setStroke(dp(2), START_EDGE);
        }
    }

    private void resetWind() {
        cancelWindRequest();
        routeWind = null;
        windFetchedAt = 0;
        requestWind();
        refreshWindBadge();
    }

    private void cancelWindRequest() {
        ++windRequestGeneration;
        if (windRequest != null) {
            windRequest.cancel(true);
            windRequest = null;
        }
    }

    private void requestWind() {
        if (workout != null || !windSimulation || route == null || windRequest != null) return;
        if (routeWind != null && SystemClock.elapsedRealtime() - windFetchedAt < WIND_REFRESH_MS) return;
        if (dummyMode) {
            routeWind = new RouteWind(List.of(new RouteWind.Sample(0, RouteWind.Wind.fromForecast(5, 135))));
            windFetchedAt = SystemClock.elapsedRealtime();
            refreshWindBadge();
            return;
        }
        Route selected = route;
        int generation = ++windRequestGeneration;
        windRequest = weatherReader.submit(() -> {
            RouteWind forecast;
            try {
                forecast = OpenMeteoWind.fetch(selected);
            } catch (IOException | JSONException e) {
                forecast = null;
            }
            RouteWind result = forecast;
            ui.post(() -> {
                if (generation != windRequestGeneration || isDestroyed()) return;
                windRequest = null;
                if (result != null) {
                    routeWind = result;
                    windFetchedAt = SystemClock.elapsedRealtime();
                }
                refreshWindBadge();
            });
        });
        refreshWindBadge();
    }

    private void refreshWindBadge() {
        boolean visible = windSimulation && route != null;
        windBadge.setVisibility(visible ? View.VISIBLE : View.GONE);
        windCredit.setVisibility(visible && routeWind != null && !dummyMode ? View.VISIBLE : View.GONE);
        if (!visible) return;
        String label;
        String spoken;
        if (routeWind == null) {
            windArrow.setVisibility(View.GONE);
            label = windRequest == null ? "Wind nicht verfügbar" : "Wind lädt …";
            spoken = label;
        } else {
            RouteWind.Wind wind = routeWind.at(distance);
            int kmh = (int) Math.round(wind.kmh());
            double direction = wind.towardDegrees();
            windArrow.setVisibility(kmh > 0 ? View.VISIBLE : View.GONE);
            double heading = roadMode && road.ready() ? route.headingRadians(distance) : 0;
            windArrow.setRotation((float) (direction - (Double.isFinite(heading) ? Math.toDegrees(heading) : 0)));
            label = format("%d km/h", kmh);
            spoken = kmh == 0 ? "Windstill" : format("Wind %d Kilometer pro Stunde nach %s",
                kmh, WIND_DIRECTIONS[(int) Math.round(direction / 45) % WIND_DIRECTIONS.length]);
        }
        if (!label.contentEquals(windText.getText())) windText.setText(label);
        if (!spoken.equals(windBadge.getContentDescription())) windBadge.setContentDescription(spoken);
    }

    private String rideActionLabel() {
        if (running) return "Pause";
        if (importing) return "Lädt …";
        if (route == null) return "Fahrt starten";
        if (needsTrainer()) return "Trainer verbinden";
        if (finishedRide != null) return "Neu starten";
        if (distance > 0 && (!demoRide || !trainerReady)) return "Weiterfahren";
        if (dummyMode) return "Testfahrt starten";
        return demoRoute && !trainerReady ? "Demo starten" : "Fahrt starten";
    }

    private String workoutActionLabel() {
        if (running) return "Pause";
        if (importing) return "Lädt …";
        if (needsTrainer()) return "Trainer verbinden";
        if (finishedRide != null) return "Neu starten";
        if (elapsedMs > 0) return "Weiterfahren";
        return "Workout starten";
    }

    private boolean needsTrainer() {
        return !dummyMode && !trainerReady && (workout != null || !demoRoute || elapsedMs > 0 && !demoRide);
    }

    private void toggleAveragePowerUnit() {
        averagePowerPerKg = !averagePowerPerKg;
        averagePowerCaption.setText(averagePowerPerKg ? "W/kg" : "Ø Watt");
        refreshData();
    }

    private void cycleSpeedInfo() {
        speedInfo = (speedInfo + 1) % 3;
        speedCaption.setText(switch (speedInfo) {
            case 1 -> "Ø km/h";
            case 2 -> "Max km/h";
            default -> "km/h";
        });
        refreshData();
    }

    private void refreshData() {
        if (powerValue == null) return;
        long now = SystemClock.elapsedRealtime();
        if (workout != null) {
            refreshWorkoutData(now);
            return;
        }
        displayPower(displayedPower(now));
        powerZoneBar.update(running ? rideRecording : null);
        boolean cadenceAvailable = running && demoRide
            || trainerReady && measurementAt > 0 && now - measurementAt < POWER_TIMEOUT_MS;
        cadenceValue.setText(cadenceAvailable ? format("%.0f", metrics.cadence()) : "—");
        Integer average = rideRecording.averageWatts();
        if (averagePowerPerKg) {
            Integer current = displayedPower(now);
            averagePowerValue.setText(current == null ? "—" : format("%.1f", current / mass));
        } else {
            averagePowerValue.setText(average == null ? "—" : format("%d", average));
        }
        energyValue.setText(average == null ? "—" : format("%.1f", rideRecording.kilojoules()));
        if (dummyMode) {
            displayHeartRate(running ? dummyPulse() : 0);
        }
        switch (speedInfo) {
            case 1 -> speedValue.setText(elapsedMs > 0 ? format("%.1f", 3.6 * distance / (elapsedMs / 1_000.0)) : "—");
            case 2 -> speedValue.setText(maxSpeed > 0 ? format("%.1f", 3.6 * maxSpeed) : "—");
            default -> speedValue.setText(format("%.1f", 3.6 * speed));
        }
        gearValue.setText(format("%02d", gear));
        if (route == null) return;
        refreshWindBadge();
        double grade = route.grade(distance);
        double remainingKm = Math.max(0, route.length - distance) / 1000;
        String remaining = format(remainingKm < 1 ? "%.2f" : "%.1f", remainingKm);
        routeMetrics.setText(format("Rest %s km  ·  %+.1f %%", remaining, Math.abs(grade) < 0.05 ? 0 : grade));
        profileInfo.setText(route.hasElevation ? format("%.0f m", route.at(distance).elevation()) : "Keine Höhendaten");
        refreshClimb();
        long seconds = elapsedMs / 1000;
        positionLabel.setText(distance > 0 ? format("%.2f km  ·  %02d:%02d", distance / 1000, seconds / 60, seconds % 60) : "Start");
        map.progress(distance);
        road.progress(distance, running);
        elevation.progress(distance);
        if (fullscreen) updateHud();
        refreshSegments();
        refreshComparison();
    }

    private boolean rideInProgress() {
        return running || (elapsedMs > 0 && finishedRide == null);
    }

    private boolean canEndPausedRide() {
        return (route != null || workout != null) && !importing && !running && rideInProgress();
    }

    private void refreshWorkoutData(long now) {
        var blocks = workout.plan.blocks();
        int index = workout.index();
        var block = blocks.get(index);
        workoutBlock.setText(block.name());
        workoutCountdown.setText(countdown(workout.remaining()));
        String totalRemaining = countdown(workout.totalRemaining());
        if (!totalRemaining.contentEquals(workoutTotalRemaining.getText())) workoutTotalRemaining.setText(totalRemaining);
        workoutTarget.setText(format("%d", block.watts(workout.ftp)));
        workoutPower.setText(displayMetric(running ? displayedPower(now) : null));
        workoutCadence.setText(running && (demoRide || trainerReady && now - measurementAt < POWER_TIMEOUT_MS)
            ? format("%.0f", metrics.cadence()) : "—");
        displayHeartRate(dummyMode ? (running ? dummyPulse() : 0) : livePulse);
        String hint = switch (workout.hint()) {
            case NONE -> "";
            case MORE -> "↑  Etwas mehr Leistung";
            case LESS -> "↓  Etwas weniger Leistung";
        };
        if (!hint.contentEquals(workoutHint.getText())) workoutHint.setText(hint);
        workoutProfile.progress(elapsedMs);
        workoutCircuit.progress(distance);
        workoutRoad.progress(distance + workoutPreviewMeters, running);
        if (workoutModel != null) {
            int lap = 1 + (int) ((distance + workoutPreviewMeters) / workoutModel.end());
            String label = format("%s · Runde %d", workoutWorld.title, lap);
            if (!label.contentEquals(workoutWorldName.getText())) workoutWorldName.setText(label);
            String lapLabel = format("Runde %d", lap);
            if (!lapLabel.contentEquals(workoutHudLap.getText())) workoutHudLap.setText(lapLabel);
        }
        workoutProgress.setText(format("%s · %s von %s", resultDistance(distance), duration(elapsedMs / 1_000 * 1_000),
            duration(workout.duration())));
        if (index + 1 < blocks.size()) {
            var next = blocks.get(index + 1);
            workoutNext.setText(format("Danach %s · %s · %d W", next.name(), duration(next.millis()), next.watts(workout.ftp)));
        } else {
            workoutNext.setText("Letzter Abschnitt");
        }
        if (fullscreenWorkout) {
            mirrorMetric(workoutBlock, workoutHudBlock);
            mirrorMetric(workoutCountdown, workoutHudClock);
            mirrorMetric(workoutTotalRemaining, workoutHudTotalRemaining);
            mirrorMetric(workoutTarget, workoutHudTarget);
            mirrorMetric(workoutPower, workoutHudPower);
            mirrorMetric(workoutCadence, workoutHudCadence);
            if (!workoutNext.getText().equals(workoutHudNext.getText())) workoutHudNext.setText(workoutNext.getText());
            workoutHudProfile.progress(elapsedMs);
            refreshWorkoutHudNotice();
        }
    }

    private void refreshWorkoutHudNotice() {
        CharSequence message = feedback.isEmpty() ? workoutHint.getText() : feedback;
        if (!workoutHudNotice.getText().equals(message)) workoutHudNotice.setText(message);
        workoutHudNotice.setVisibility(message.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private void displayPower(Integer watts) {
        PowerZones zones = rideInProgress() ? rideRecording.powerZones : powerZones;
        var zone = watts != null && zones != null ? PowerZones.zone(zones.count(), zones.indexFor(watts)) : null;
        powerValue.setText(watts == null ? "—" : format("%d", watts));
        powerValue.setTextColor(zone == null ? INK : zone.color());
        powerValue.setContentDescription(watts == null ? null : format("%d Watt, 3-Sekunden-Mittel%s", watts,
            zone == null ? "" : ", " + zone.name()));
    }

    private Integer displayedPower(long now) {
        if (running && demoRide) return demoPowerAverage.at(now);
        return measuredPower(now) == null ? null : trainerPowerAverage.at(now);
    }

    private Integer measuredPower(long now) {
        if (running && demoRide) return metrics.watts();
        return trainerReady && powerAt > 0 && now - powerAt < POWER_TIMEOUT_MS ? trainerWatts : null;
    }

    private void refreshComparison() {
        RideRecording.Result ghostRide = fastestGhost ? previousRides.fastest() : previousRides.last();
        double ghost = showGhost && ghostRide != null && finishedRide == null && elapsedMs > 0
            ? ghostRide.distanceAt(elapsedMs) : Double.NaN;
        if (segmentActive && finishedRide == null) {
            ghost = segmentGhost;
            comparisonRow.setVisibility(View.GONE);
            map.comparison(ghost);
            road.comparison(ghost);
            return;
        }
        map.comparison(ghost);
        road.comparison(ghost);
        String ghostLabel = fastestGhost ? FASTEST_RIDE : LAST_RIDE;
        if (finishedRide == null && (!showGhost || ghostRide == null)) {
            comparisonRow.setVisibility(View.GONE);
            return;
        }
        comparisonRow.setVisibility(View.VISIBLE);
        comparisonResult.setVisibility(finishedRide == null ? View.GONE : View.VISIBLE);
        if (finishedRide != null) {
            if (distance < route.length) comparisonInfo.setText("Fahrt beendet");
            else comparisonInfo.setText(previousRides.last() == null ? "Fahrt abgeschlossen" : timeDifference(finishedRide.duration() - previousRides.last().duration()));
        } else if (elapsedMs == 0) {
            comparisonInfo.setText(ghostLabel + " · " + duration(ghostRide.duration()));
        } else {
            double gap = ghost - distance;
            comparisonInfo.setText(Math.abs(gap) < 3 ? ghostLabel + " · gleichauf"
                : format("%s · %s %s", ghostLabel, shortDistance(Math.abs(gap)), gap > 0 ? "voraus" : "zurück"));
        }
    }

    private String timeDifference(long gap) {
        long seconds = Math.round(Math.abs(gap) / 1_000.0);
        if (seconds == 0) return "Gleiche Zeit wie zuletzt";
        String difference = seconds < 60 ? format("%d s", seconds) : duration(seconds * 1_000);
        return difference + (gap < 0 ? " schneller als zuletzt" : " langsamer als zuletzt");
    }

    private void createStatisticsPage() {
        statisticsPage = createSubpage("Statistiken", "Zurück zu den Einstellungen");
        statisticsScroll = new ScrollView(this);
        statisticsScroll.setClipToPadding(false);
        statisticsPage.addView(statisticsScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        statisticsContent = column();
        statisticsScroll.addView(statisticsContent);
    }

    private void showStatistics() {
        showSubpage(statisticsPage);
        statisticsScroll.scrollTo(0, 0);
        refreshStatistics();
    }

    private void refreshStatistics() {
        showStatisticsMessage("Statistiken werden geladen …");
        fileReader.execute(() -> {
            try {
                var totals = library.statistics();
                ui.post(() -> {
                    if (!isDestroyed() && visibleSubpage == statisticsPage) renderStatistics(totals);
                });
            } catch (RuntimeException e) {
                android.util.Log.w("GPXRide", "Could not load ride statistics", e);
                ui.post(() -> {
                    if (!isDestroyed() && visibleSubpage == statisticsPage) {
                        showStatisticsMessage("Statistiken konnten nicht geladen werden.");
                    }
                });
            }
        });
    }

    private void showStatisticsMessage(String message) {
        statisticsContent.removeAllViews();
        statisticsContent.addView(text(message, 15, DIM, false));
    }

    private void renderStatistics(RouteLibrary.Statistics totals) {
        if (totals.rides() == 0) {
            showStatisticsMessage("Noch keine gespeicherten Fahrten.");
            return;
        }
        statisticsContent.removeAllViews();
        LinearLayout overview = settingsCard(statisticsContent, "Gesamt", 0);
        String rideCount = totals.rides() == 1 ? "1 gespeicherte Fahrt" : format("%,d gespeicherte Fahrten", totals.rides());
        overview.addView(text(rideCount, 13, DIM, false), top(-1, -2, 4));
        LinearLayout travel = row();
        double km = totals.meters() / 1_000;
        addMetric(travel, "Gesamtdistanz", ACCENT, 30).setText(format(km < 1 ? "%.2f km" : "%,.1f km", km));
        addMetric(travel, "Fahrzeit", INK, 30).setText(duration(totals.duration()));
        overview.addView(travel, top(-1, -2, 12));
        LinearLayout effort = row();
        addMetric(effort, "Höhenmeter bergauf", INK, 24)
            .setText(totals.ridesWithClimb() == 0 ? "—" : format("%,.0f hm", totals.climb()));
        addMetric(effort, "Mechanische Arbeit", INK, 24)
            .setText(totals.ridesWithPower() == 0 ? "—" : format("%,.1f kJ", totals.kilojoules()));
        overview.addView(effort, top(-1, -2, 12));
        if (totals.ridesWithClimb() < totals.rides() || totals.ridesWithPower() < totals.rides()) {
            overview.addView(text("Höhenmeter und kJ basieren auf den vorhandenen Daten.", 13, DIM, false),
                top(-1, -2, 10));
        }
        addPeakCard(statisticsContent, "Leistungsbestwerte", totals.peaks());
    }

    private void createResultPage() {
        resultPage = column();
        resultPage.setVisibility(View.GONE);
        resultPage.setFocusableInTouchMode(true);
        TextView heading = text("Fahrtergebnis", 26, INK, true);
        heading.setAccessibilityHeading(true);
        resultPage.addView(heading, top(-1, -2, 4));
        resultSubtitle = text("", 14, DIM, false);
        resultPage.addView(resultSubtitle, top(-1, -2, 2));
        LinearLayout tabs = row();
        resultPage.addView(tabs, top(-1, -2, 8));
        ResultPager pager = new ResultPager(this, move -> setResultSlide(resultSlide + move));
        resultPage.addView(pager, new LinearLayout.LayoutParams(-1, 0, 1));
        for (int i = 0; i < RESULT_TABS.length; i++) {
            int index = i;
            resultTabs[i] = button(RESULT_TABS[i], false, v -> setResultSlide(index));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, dp(44), 1);
            if (i > 0) size.setMarginStart(dp(6));
            tabs.addView(resultTabs[i], size);
            ScrollView slide = new ScrollView(this);
            slide.setClipToPadding(false);
            slide.setPadding(0, 0, 0, dp(8));
            pager.addView(slide, new FrameLayout.LayoutParams(-1, -1));
            resultSlides[i] = slide;
        }
        setResultSlide(0);
        resultActions = row();
        resultPage.addView(resultActions, top(-1, -2, 4));
    }

    private void setResultSlide(int index) {
        if (index < 0 || index >= resultSlides.length) return;
        resultSlide = index;
        for (int i = 0; i < resultSlides.length; i++) {
            boolean selected = i == index;
            resultSlides[i].setVisibility(selected ? View.VISIBLE : View.GONE);
            resultTabs[i].setSelected(selected);
            styleButton(resultTabs[i], selected);
        }
    }

    private void showResultPage(String subtitle, List<View> slides) {
        if (visibleSubpage != resultPage) resultReturnPage = visibleSubpage;
        resultSubtitle.setText(subtitle);
        for (int i = 0; i < resultSlides.length; i++) {
            ScrollView slide = resultSlides[i];
            slide.removeAllViews();
            slide.addView(slides.get(i));
            slide.scrollTo(0, 0);
        }
        setResultSlide(0);
        resultActions.removeAllViews();
        if (rideDecision == null) {
            addResultAction("Schließen", true, v -> hideSubpage());
        } else {
            if (rideDecision.canCancel()) addResultAction("Abbrechen", false, v -> hideSubpage());
            addResultAction("Löschen", false, v -> deleteResult());
            addResultAction("Speichern", true, v -> saveResult());
        }
        showSubpage(resultPage);
    }

    private void addResultAction(String label, boolean primary, View.OnClickListener action) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, dp(48), 1);
        if (resultActions.getChildCount() > 0) size.setMarginStart(dp(8));
        resultActions.addView(button(label, primary, action), size);
    }

    private void showRideResult() {
        if (finishedRide == null) return;
        if (!rideSaved) {
            showRideDecision(false, null);
            return;
        }
        var comparison = workout == null && goalReached() ? RideComparison.from(previousRides.last()) : null;
        Double energy = finishedRide.watts() == null ? null : rideRecording.kilojoules();
        List<View> result = rideResultSlides(finishedRide.duration(), distance, finishedRide.watts(),
            finishedRide.pulse(), energy, finishedRide.powerZoneTimes(), finishedRide.powerDistribution(),
            finishedRide.heartRate(), finishedRide.peakPower(), comparison, savedRideId, workout == null);
        if (workout == null) {
            showResultPage(route.name + " · Gespeicherte Fahrt", result);
        } else {
            showResultPage(workoutName(workout.plan), workoutResultSlides(result, workout.plan, workout.summary(), elapsedMs));
        }
    }

    private void createSavedRidesPage() {
        savedRidesPage = createSubpage("Aktivitäten", "Zurück");
        savedRidesScroll = subpageScroll(savedRidesPage);
        savedRidesList = column();
        savedRidesList.setPadding(0, 0, 0, dp(8));
        savedRidesScroll.addView(savedRidesList);
    }

    private void showSavedRides() {
        if (route == null && workout == null) return;
        showSavedRides(workout == null ? null : workout.plan);
    }

    private void showSavedRides(Workout.Plan plan) {
        savedRidesWorkout = plan;
        savedRidesReturnPage = visibleSubpage;
        showSubpage(savedRidesPage);
        savedRidesScroll.scrollTo(0, 0);
        refreshSavedRides();
    }

    private void refreshSavedRides() {
        Workout.Plan selectedWorkout = savedRidesWorkout;
        String selectedId = selectedWorkout == null ? routeId : selectedWorkout.id();
        String selectedName = selectedWorkout == null ? route.name : workoutName(selectedWorkout);
        savedRidesList.removeAllViews();
        TextView status = text("Aktivitäten werden geladen …", 15, DIM, false);
        savedRidesList.addView(status, top(-1, -2, 12));
        fileReader.execute(() -> {
            try {
                var rides = library.savedRides(selectedId);
                ui.post(() -> {
                    if (isDestroyed() || status.getParent() != savedRidesList) return;
                    if (rides.isEmpty()) {
                        status.setText(selectedWorkout == null ? "Für diese Strecke gibt es noch keine Aktivitäten."
                            : "Für dieses Workout gibt es noch keine Aktivitäten.");
                    } else {
                        renderSavedRides(selectedName, selectedWorkout, rides);
                    }
                });
            } catch (RuntimeException e) {
                android.util.Log.w("GPXRide", "Could not read saved rides", e);
                ui.post(() -> {
                    if (!isDestroyed() && status.getParent() == savedRidesList) {
                        status.setText("Aktivitäten konnten nicht geladen werden.");
                    }
                });
            }
        });
    }

    private void renderSavedRides(String routeName, Workout.Plan workoutPlan, List<RouteLibrary.SavedRide> rides) {
        savedRidesList.removeAllViews();
        var date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.GERMANY);
        for (int i = 0; i < rides.size(); i++) {
            int index = i;
            var ride = rides.get(i);
            String savedAt = ride.savedAt() == 0 ? "Frühere Fahrt" : date.format(new Date(ride.savedAt()));
            String state = workoutPlan == null ? (ride.completed() ? "Ziel erreicht" : "Teilfahrt")
                : ride.completed() ? "Abgeschlossen" : "Vorzeitig beendet";
            String summary = format("%s · %s · %s", savedAt, resultDistance(ride.meters()), duration(ride.duration()));

            LinearLayout card = row();
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setMinimumHeight(dp(64));
            card.setPadding(dp(13), dp(10), dp(12), dp(10));
            card.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
                shape(SURFACE, 14, OUTLINE), null));
            card.setFocusable(true);
            card.setOnClickListener(v -> showSavedRide(rides, index, savedAt + " · " + state, workoutPlan));

            LinearLayout details = column();
            TextView status = text(state, 12, ride.completed() ? ACCENT : DIM, true);
            labelIcon(status, RideIcon.ROUTE, ride.completed() ? ACCENT : DIM);
            details.addView(status);
            details.addView(text(routeName, 17, INK, true), top(-1, -2, 5));
            details.addView(text(summary, 13, DIM, false), top(-1, -2, 3));
            card.addView(details, weight(1));
            card.addView(icon(RideIcon.NEXT, 20, DIM), start(dp(20), dp(20), 8));
            savedRidesList.addView(card, top(-1, -2, 8));
        }
    }

    private void showSavedRide(List<RouteLibrary.SavedRide> rides, int index, String subtitle, Workout.Plan workoutPlan) {
        var ride = rides.get(index);
        RideComparison comparison = null;
        if (workoutPlan == null && ride.completed()) {
            for (int i = index + 1; i < rides.size(); i++) {
                var previous = rides.get(i);
                if (previous.completed()) {
                    comparison = new RideComparison(previous.duration(), previous.watts(), previous.pulse());
                    break;
                }
            }
        }
        var slides = rideResultSlides(ride.duration(), ride.meters(), ride.watts(),
            ride.pulse(), ride.kilojoules(), ride.powerZoneTimes(), ride.powerDistribution(),
            ride.heartRate(), ride.peakPower(), comparison, ride.id(), workoutPlan == null);
        if (workoutPlan != null) {
            var summary = Workout.Summary.decode(ride.workoutSummary(), workoutPlan);
            if (summary != null) slides = workoutResultSlides(slides, workoutPlan, summary, ride.duration());
        }
        showResultPage(subtitle, slides);
    }

    private List<View> rideResultSlides(long elapsed, double meters, Integer watts, Integer pulse,
                                       Double energy, RideRecording.PowerZoneTimes zoneTimes,
                                       PowerDistribution distribution, RideRecording.HeartRateData heartRate,
                                       PeakPower.Bests peaks, RideComparison comparison, Long savedId, boolean showSegments) {
        LinearLayout overview = column();
        LinearLayout result = settingsSurface(overview, 12);
        LinearLayout headline = row();
        addMetric(headline, "Strecke", ACCENT, 30).setText(resultDistance(meters));
        addMetric(headline, "Fahrzeit", INK, 30).setText(duration(elapsed));
        result.addView(headline);
        if (comparison != null) {
            long gap = elapsed - comparison.duration();
            int color = Math.abs(gap) < 500 ? DIM : gap < 0 ? ACCENT : 0xffff909f;
            TextView delta = text(timeDifference(gap), 14, color, true);
            delta.setGravity(Gravity.CENTER);
            result.addView(delta, top(-1, -2, 10));
        }
        result.addView(metricRule(), top(-1, 1, 14));
        if (comparison != null) {
            addResultRow(result, "", "Diese Fahrt", "Letzte Fahrt");
            addResultRow(result, "Fahrzeit", duration(elapsed), duration(comparison.duration()));
        }
        addResultRow(result, "Ø Watt", displayMetric(watts), comparison == null ? null : displayMetric(comparison.watts()));
        addResultRow(result, "Ø Puls", displayMetric(pulse), comparison == null ? null : displayMetric(comparison.pulse()));
        addResultRow(result, "Arbeit", energy == null ? "—" : format("%.1f kJ", energy), comparison == null ? null : "");
        if (showSegments && !sections.isEmpty() && meters >= sections.get(0).end()) {
            LinearLayout container = column();
            overview.addView(container);
            if (savedId == null && rideDecision != null) {
                addSegmentResults(container, rideDecision.result());
            } else if (savedId != null) {
                fileReader.execute(() -> {
                    try {
                        var trace = library.rideTrace(savedId);
                        ui.post(() -> {
                            if (!isDestroyed() && container.isAttachedToWindow() && trace != null) {
                                addSegmentResults(container, trace);
                            }
                        });
                    } catch (RuntimeException e) {
                        android.util.Log.w("GPXRide", "Could not read ride trace", e);
                    }
                });
            }
        }
        addPeakComparison(overview, peaks, savedId);

        LinearLayout power = column();
        if (distribution != null) {
            addPowerDistribution(power, distribution, zoneTimes == null ? null : zoneTimes.zones());
        } else {
            LinearLayout card = settingsCard(power, "Leistungsverteilung", 12);
            card.addView(text("Für diese Fahrt liegt keine Leistungsverteilung vor.", 13, DIM, false), top(-1, -2, 8));
        }
        if (zoneTimes != null) addPowerZoneTimes(settingsCard(power, "Leistungszonen", 12), zoneTimes);
        return List.of(overview, power, heartRateResult(pulse, heartRate));
    }

    private List<View> workoutResultSlides(List<View> slides, Workout.Plan plan, Workout.Summary summary, long elapsed) {
        LinearLayout overview = column();
        LinearLayout card = settingsCard(overview, "Intervalle", 12);
        card.addView(text(format("FTP %d W · Soll und Ø Ist je Abschnitt", summary.ftp()), 13, DIM, false),
            top(-1, -2, 6));
        WorkoutProfile profile = new WorkoutProfile(this);
        profile.show(plan, summary, workoutZones(summary.ftp()));
        card.addView(profile, top(-1, dp(68), 8));
        long start = 0;
        for (int i = 0; i < plan.blocks().size() && start < elapsed; i++) {
            var block = plan.blocks().get(i);
            var result = summary.blocks().get(i);
            card.addView(metricRule(), top(-1, 1, 10));
            card.addView(text(block.name(), 14, INK, true), top(-1, -2, 7));
            String actual = result.average() == null ? "—" : format("%d W", result.average());
            String range = result.measured() == 0 ? "" : format(" · %s im Zielbereich", duration(result.inRange()));
            card.addView(text(format("Soll %d W · Ø Ist %s%s", result.target(), actual, range), 13, DIM, false),
                top(-1, -2, 3));
            start += block.millis();
        }
        overview.addView(slides.get(0));
        return List.of(overview, slides.get(1), slides.get(2));
    }

    private void addSegmentResults(LinearLayout container, RideRecording.Result trace) {
        LinearLayout results = null;
        for (var section : sections) {
            var attempt = section.attempt(trace);
            if (attempt == null) continue;
            if (results == null) results = settingsCard(container, "Wertungen", 12);
            var best = segmentHistory.best.get(section);
            boolean record = best == null || attempt.duration() <= best.duration();
            addResultRow(results, section.name(), Segments.clock(attempt.duration()),
                record ? "Bestzeit" : "Best " + Segments.clock(best.duration()));
        }
    }

    private void addPeakComparison(LinearLayout content, PeakPower.Bests current, Long savedId) {
        LinearLayout card = settingsCard(content, "Beste Durchschnittsleistung", 12);
        LinearLayout rows = column();
        card.addView(rows);
        renderPeakComparison(rows, current, null, "…");
        fileReader.execute(() -> {
            try {
                var previous = library.bestPowerBefore(savedId);
                ui.post(() -> {
                    if (!isDestroyed() && rows.isAttachedToWindow()) renderPeakComparison(rows, current, previous, "—");
                });
            } catch (RuntimeException e) {
                android.util.Log.w("GPXRide", "Could not read all-time power bests", e);
                ui.post(() -> {
                    if (isDestroyed() || !rows.isAttachedToWindow()) return;
                    renderPeakComparison(rows, current, null, "—");
                    rows.addView(text("Bisherige Bestwerte konnten nicht geladen werden.", 13, DIM, false), top(-1, -2, 8));
                });
            }
        });
    }

    private void renderPeakComparison(LinearLayout rows, PeakPower.Bests current,
                                      PeakPower.Bests previous, String placeholder) {
        rows.removeAllViews();
        LinearLayout header = row();
        header.setGravity(Gravity.BOTTOM);
        header.addView(new View(this), weight(1));
        header.addView(text("Diese Fahrt", 12, DIM, false), weight(1));
        header.addView(text("Bisheriger Bestwert", 12, DIM, false), weight(1));
        rows.addView(header, top(-1, -2, 10));

        PeakPower.Bests baseline = previous == null ? PeakPower.Bests.EMPTY : previous;
        addPeakComparisonRow(rows, "5 Sekunden", current.fiveSeconds(), baseline.fiveSeconds(), previous != null, placeholder);
        addPeakComparisonRow(rows, "1 Minute", current.oneMinute(), baseline.oneMinute(), previous != null, placeholder);
        addPeakComparisonRow(rows, "5 Minuten", current.fiveMinutes(), baseline.fiveMinutes(), previous != null, placeholder);
        addPeakComparisonRow(rows, "20 Minuten", current.twentyMinutes(), baseline.twentyMinutes(), previous != null, placeholder);
    }

    private void addPeakComparisonRow(LinearLayout rows, String interval, Integer watts, Integer best,
                                      boolean comparisonAvailable, String placeholder) {
        boolean record = comparisonAvailable && PeakPower.isNewBest(watts, best);
        LinearLayout values = row();
        values.addView(text(interval, 13, INK, false), weight(1));
        LinearLayout current = column();
        current.addView(text(displayWatts(watts), 15, record ? RECORD_GREEN : INK, true));
        if (record) {
            TextView badge = text("Neuer Bestwert", 11, RECORD_GREEN, true);
            labelIcon(badge, RideIcon.CUP, RECORD_GREEN);
            current.addView(badge);
        }
        values.addView(current, weight(1));
        values.addView(text(best == null ? placeholder : displayWatts(best), 15, DIM, false), weight(1));
        rows.addView(values, top(-1, -2, 8));
    }

    private void addPeakCard(LinearLayout content, String title, PeakPower.Bests peaks) {
        LinearLayout peakCard = settingsSurface(content, 12);
        TextView heading = text(title, 18, INK, true);
        labelIcon(heading, RideIcon.CUP, ACCENT);
        peakCard.addView(heading);
        LinearLayout shortIntervals = row();
        addPeakMetric(shortIntervals, "5 Sekunden", peaks.fiveSeconds());
        addPeakMetric(shortIntervals, "1 Minute", peaks.oneMinute());
        peakCard.addView(shortIntervals, top(-1, -2, 10));
        LinearLayout longIntervals = row();
        addPeakMetric(longIntervals, "5 Minuten", peaks.fiveMinutes());
        addPeakMetric(longIntervals, "20 Minuten", peaks.twentyMinutes());
        peakCard.addView(longIntervals, top(-1, -2, 10));
    }

    private void addPeakMetric(LinearLayout row, String label, Integer watts) {
        addMetric(row, label, INK, 24).setText(displayWatts(watts));
    }

    private static String displayWatts(Integer watts) {
        return watts == null ? "—" : format("%d W", watts);
    }

    private void addPowerZoneTimes(LinearLayout result, RideRecording.PowerZoneTimes zoneTimes) {
        TableLayout table = addZoneTable(result);
        int count = zoneTimes.zones().count();
        long total = 0;
        for (long time : zoneTimes.milliseconds()) total += time;
        for (int i = 0; i < count; i++) {
            long time = zoneTimes.milliseconds().get(i);
            var zone = PowerZones.zone(count, i);
            addZoneDuration(table, zone.name(), zone.color(), time, total);
        }
    }

    private TableLayout addZoneTable(LinearLayout card) {
        TableLayout table = new TableLayout(this);
        table.setColumnStretchable(0, true);
        table.setColumnShrinkable(0, true);
        card.addView(table);
        return table;
    }

    private void addZoneDuration(TableLayout table, String label, int color, long time, long total) {
        TableRow values = new TableRow(this);
        values.addView(text(label, 13, color, false));
        values.addView(zoneNumber(distributionDuration(time)));
        values.addView(zoneNumber(distributionShare(time, total)));
        TableLayout.LayoutParams size = new TableLayout.LayoutParams(-1, -2);
        size.topMargin = dp(9);
        table.addView(values, size);
    }

    private TextView zoneNumber(String value) {
        TextView number = text(value, 13, INK, true);
        number.setGravity(Gravity.END);
        number.setSingleLine(true);
        number.setFontFeatureSettings("tnum");
        number.setPaddingRelative(dp(12), 0, 0, 0);
        return number;
    }

    private void addPowerDistribution(LinearLayout content, PowerDistribution distribution, PowerZones zones) {
        LinearLayout card = settingsCard(content, "Leistungsverteilung", 12);
        DistributionChart chart = DistributionChart.power(this, distribution, zones,
            time -> distributionTime(time, distribution.total));
        card.addView(chart, top(-1, -2, 10));
    }

    private View heartRateResult(Integer pulse, RideRecording.HeartRateData heartRate) {
        LinearLayout content = column();
        LinearLayout card = settingsCard(content, "Herzfrequenzverteilung", 12);
        if (pulse != null) addResultRow(card, "Ø Puls", format("%d bpm", pulse), null);
        if (heartRate == null) {
            card.addView(text("Für diese Fahrt liegt keine Pulsverteilung vor.", 13, DIM, false), top(-1, -2, 8));
            return content;
        }
        HeartRateDistribution distribution = heartRate.distribution();
        addResultRow(card, "Max. Puls", format("%d bpm", distribution.maximum()), null);
        DistributionChart chart = DistributionChart.heartRate(this, distribution, heartRate.zones(),
            time -> distributionTime(time, distribution.total));
        card.addView(chart, top(-1, -2, 10));

        HeartRateZones zones = heartRate.zones();
        if (zones != null) {
            TableLayout table = addZoneTable(settingsCard(content, "Herzfrequenzbereiche", 12));
            int count = HeartRateZones.ZONES.size();
            for (int i = 0; i < count; i++) {
                var zone = HeartRateZones.ZONES.get(i);
                int upper = i + 1 == count ? Integer.MAX_VALUE : zones.lower(i + 1);
                long time = distribution.timeBetween(zones.lower(i), upper);
                addZoneDuration(table, zone.name(), zone.color(), time, distribution.total);
            }
        }
        return content;
    }

    private static String distributionTime(long time, long total) {
        return distributionDuration(time) + " · " + distributionShare(time, total);
    }

    private static String distributionDuration(long time) {
        return time > 0 && time < 1_000 ? "< 1 s" : duration(time);
    }

    private static String distributionShare(long time, long total) {
        return format("%.1f %%", 100.0 * time / total);
    }

    private static String resultDistance(double meters) {
        return meters == 0 ? "0 m" : shortDistance(meters);
    }

    private void addResultRow(LinearLayout result, String metric, String current, String historic) {
        LinearLayout values = row();
        values.addView(text(metric, 13, DIM, false), weight(1));
        values.addView(text(current, 15, INK, true), weight(1));
        if (historic != null) values.addView(text(historic, 13, GHOST, true), weight(1));
        result.addView(values, top(-1, -2, 9));
    }

    private static String displayMetric(Integer value) {
        return value == null ? "—" : format("%d", value);
    }

    private static String countdown(long millis) {
        return duration((millis + 999) / 1_000 * 1_000);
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

    @Override protected void onStart() {
        super.onStart();
        rideUiVisible = true;
        if (installedVersion().equals(riders.getString("updateVersion", "")) && updateCheckedToday()) {
            updateStatus = riders.getString("updateStatus", updateStatus);
            updateUrl = riders.getString("updateUrl", null);
            renderAbout();
        } else if (!dummyMode && !running && elapsedMs == 0) {
            checkUpdate();
        }
        requestWind();
        refreshData();
        if (finishedRide != null && !rideSaved && rideDecision == null) showRideDecision(false, null);
    }

    @Override protected void onStop() {
        rideUiVisible = false;
        celebration.dismiss();
        segmentSounds.silence();
        super.onStop();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (mainAction != null) refreshStartAttention();
    }

    @Override protected void onDestroy() {
        OfflineRoadJob.status(this).unregisterOnSharedPreferenceChangeListener(offlineListener);
        pauseRide();
        segmentSounds.close();
        ++loadGeneration;
        startActionPulse.cancel();
        cancelWindRequest();
        weatherReader.shutdownNow();
        road.close();
        workoutRoad.close();
        ui.removeCallbacksAndMessages(null);
        fileReader.execute(library::close);
        fileReader.shutdown();
        bluetooth.close();
        map.close();
        super.onDestroy();
    }

    private void labelIcon(TextView label, RideIcon symbol, int color) {
        label.setCompoundDrawablesWithIntrinsicBounds(symbol.draw(dp(16), color), null, null, null);
        label.setCompoundDrawablePadding(dp(4));
    }

    private View metricRule() {
        View rule = new View(this);
        rule.setBackgroundColor(OUTLINE);
        return rule;
    }

    private TextView addMetric(LinearLayout row, String label, int color, int size) {
        return addMetric(row, label, color, size, null);
    }

    private TextView addMetric(LinearLayout row, String label, int color, int size, RideIcon symbol) {
        return (TextView) addMetricGroup(row, label, color, size, symbol, null).getChildAt(0);
    }

    private void addSwapHint(TextView caption, int color) {
        caption.setCompoundDrawablesWithIntrinsicBounds(null, null, RideIcon.SWAP.draw(dp(12), color), null);
        caption.setCompoundDrawablePadding(dp(4));
    }

    private LinearLayout addMetricGroup(LinearLayout row, String label, int color, int size,
                                        RideIcon symbol, View.OnClickListener click) {
        LinearLayout group = column();
        boolean primary = symbol != null;
        group.setGravity(Gravity.CENTER);
        TextView value = text("—", size, color, true);
        value.setSingleLine();
        value.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        value.setIncludeFontPadding(false);
        value.setFontFeatureSettings("tnum");
        value.setGravity(Gravity.CENTER);
        TextView caption = text(label, primary ? 13 : 11, DIM, false);
        if (primary) labelIcon(caption, symbol, symbol == RideIcon.HEART ? 0xffff8695 : ACCENT);
        caption.setSingleLine(true);
        value.setAutoSizeTextTypeUniformWithConfiguration(13, size, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        group.addView(value, top(-1, dp(primary ? 64 : size * 1.18), 0));
        caption.setGravity(Gravity.CENTER);
        group.addView(caption, top(-2, -2, 0));
        if (click != null) {
            group.setOnClickListener(click);
            addSwapHint(caption, HINT);
        }
        row.addView(group, weight(1));
        return group;
    }

    private Button button(String label, boolean primary, View.OnClickListener action) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextSize(13);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setPadding(dp(4), 0, dp(4), 0);
        button.setStateListAnimator(null);
        styleButton(button, primary);
        button.setOnClickListener(action);
        return button;
    }

    private void styleButton(Button button, boolean primary) {
        button.setTextColor(primary ? BACKGROUND : INK);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
            shape(primary ? ACCENT : INSET, 12, 0), null));
    }

    private Button mapButton(String label, String accessible, View.OnClickListener action) {
        Button result = button(label, false, action);
        result.setTextSize(19);
        result.setContentDescription(accessible);
        return result;
    }

    private Drawable rideActionIcon(boolean paused) {
        Path path = new Path();
        if (paused) {
            path.addRect(4.5f, 3, 8, 17, Path.Direction.CW);
            path.addRect(12, 3, 15.5f, 17, Path.Direction.CW);
        } else {
            path.moveTo(4, 2);
            path.lineTo(19, 10);
            path.lineTo(4, 18);
            path.close();
        }
        return centeredIcon(path, 20);
    }

    // Green round surface for start buttons, matching the ride play button.
    private Drawable greenStartBackground() {
        GradientDrawable shape = shape(START_GREEN, 26, 0);
        shape.setStroke(dp(2), START_EDGE);
        return new RippleDrawable(ColorStateList.valueOf(0x33102519), shape, null);
    }

    private Drawable stopIcon() {
        Path path = new Path();
        path.addRoundRect(3, 3, 17, 17, 1, 1, Path.Direction.CW);
        return centeredIcon(path, 20);
    }

    private Drawable backIcon() {
        Path arrow = new Path();
        arrow.moveTo(11, 5);
        arrow.lineTo(4, 12);
        arrow.lineTo(11, 19);
        arrow.moveTo(4, 12);
        arrow.lineTo(20, 12);
        return lineIcon(arrow, INK);
    }

    private Drawable lineIcon(Path path, int color) {
        ShapeDrawable icon = centeredIcon(path, 24);
        icon.getPaint().setColor(color);
        Paint paint = icon.getPaint();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.4f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        return icon;
    }

    private Drawable foldedMapIcon() {
        Path map = new Path();
        map.moveTo(3, 6);
        map.lineTo(9, 3.5f);
        map.lineTo(15, 6);
        map.lineTo(21, 3.5f);
        map.lineTo(21, 18);
        map.lineTo(15, 20.5f);
        map.lineTo(9, 18);
        map.lineTo(3, 20.5f);
        map.close();
        map.moveTo(9, 3.5f);
        map.lineTo(9, 18);
        map.moveTo(15, 6);
        map.lineTo(15, 20.5f);

        ShapeDrawable icon = centeredIcon(map, 24);
        Paint paint = icon.getPaint();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.9f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        return icon;
    }

    private ShapeDrawable centeredIcon(Path path, int size) {
        ShapeDrawable icon = new ShapeDrawable(new PathShape(path, size, size));
        icon.setIntrinsicWidth(dp(size));
        icon.setIntrinsicHeight(dp(size));
        icon.getPaint().setColor(INK);
        icon.getPaint().setAntiAlias(true);
        return icon;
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

