package de.gpxride;

import android.content.Context;
import android.util.Log;
import android.view.Choreographer;
import android.view.Surface;
import android.view.TextureView;

import com.google.android.filament.Camera;
import com.google.android.filament.Engine;
import com.google.android.filament.EntityManager;
import com.google.android.filament.IndirectLight;
import com.google.android.filament.LightManager;
import com.google.android.filament.Renderer;
import com.google.android.filament.Scene;
import com.google.android.filament.Skybox;
import com.google.android.filament.SwapChain;
import com.google.android.filament.Texture;
import com.google.android.filament.View;
import com.google.android.filament.Viewport;
import com.google.android.filament.android.UiHelper;
import com.google.android.filament.gltfio.AssetLoader;
import com.google.android.filament.gltfio.FilamentAsset;
import com.google.android.filament.gltfio.Gltfio;
import com.google.android.filament.gltfio.ResourceLoader;
import com.google.android.filament.gltfio.UbershaderProvider;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.DoubleSupplier;

final class FilamentRoadScene implements RoadView.Scene, UiHelper.RendererCallback {
    private static final double EYE_HEIGHT = 1.65;
    private static final double LANE_OFFSET = 0.85;
    private static final double GHOST_LANE_OFFSET = 0.25;
    private static final long IDLE_REFRESH_NS = 250_000_000;
    private static final long FRAME_STALL_NS = 1_000_000_000;

    private final TextureView texture;
    private final Route route;
    private final DoubleSupplier position, ghostPosition;
    private final Runnable onReady;
    private final Engine engine;
    private final Renderer renderer;
    private final View view;
    private final Scene scene;
    private final int cameraEntity, sun;
    private final Camera camera;
    private final Texture skyTexture;
    private final Skybox sky;
    private final IndirectLight ambient;
    private final UbershaderProvider materials;
    private final AssetLoader assets;
    private final ResourceLoader resources;
    private final UiHelper surface = new UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK);
    private final Choreographer scheduler = Choreographer.getInstance();
    private final Choreographer.FrameCallback frame = this::render;
    private SwapChain swapChain;
    private Surface window;
    private FilamentAsset model, pendingAsset, ghost;
    private boolean preloading;
    private static final float SHADOW_DISTANCE = 105;
    private float sunShadowFar;
    private long loadStarted, sampleStart;
    private int sampleFrames;

    private RoadView.Model roadModel, pendingModel, renderedModel;
    private RoadView.Track track;
    private List<Segments.Section> sections = List.of();
    private final java.util.concurrent.ExecutorService markerWorker = Executors.newSingleThreadExecutor();
    private Future<?> markerJob;
    private FilamentAsset markers;
    private int markerVersion;
    private double aspectRatio;
    private int[] ghostEntities;
    private int ghostTransform;
    private final float[] ghostMatrix = new float[16];
    private boolean ghostVisible, ghostUnavailable;
    private boolean active, ready, closed;
    private long lastFrameAt, stalledAt;
    private int framesOnSurface;
    private double renderedMeters = Double.NaN, renderedGhostMeters = Double.NaN;

    static boolean available(Context context, RoadView.PreparedScene preview) {
        try (var file = context.getAssets().openFd(preview.asset("model.glb"))) {
            return file.getLength() > 0;
        } catch (IOException e) {
            return false;
        }
    }

    static RoadView.Scene create(Context context, Route route, RoadView.Model roadModel,
            DoubleSupplier position, DoubleSupplier ghostPosition, Runnable onReady) {
        FilamentRoadScene result = null;
        try {
            Gltfio.init();
            result = new FilamentRoadScene(context, route, position, ghostPosition, onReady);
            if (!result.replaceModel(roadModel)) {
                result.close();
                return null;
            }
            result.surface.setRenderCallback(result);
            result.surface.attachTo(result.texture);
            return result;
        } catch (RuntimeException | LinkageError error) {
            Log.w("GPXRide", "Could not open road scene", error);
            if (result != null) result.close();
            return null;
        }
    }

    private FilamentRoadScene(Context context, Route route,
            DoubleSupplier position, DoubleSupplier ghostPosition, Runnable onReady) {
        this.route = route;
        this.position = position;
        this.ghostPosition = ghostPosition;
        this.onReady = onReady;
        texture = new TextureView(context);
        texture.setAlpha(0);
        texture.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        engine = Engine.create(Engine.Backend.OPENGL);
        renderer = engine.createRenderer();
        var clear = new Renderer.ClearOptions();
        clear.clear = true;
        clear.clearColor = new double[] {0.33, 0.57, 0.82, 1};
        renderer.setClearOptions(clear);
        view = engine.createView();
        scene = engine.createScene();
        cameraEntity = EntityManager.get().create();
        camera = engine.createCamera(cameraEntity);
        camera.setExposure(16, 1f / 125, 100);
        view.setCamera(camera);
        view.setScene(scene);
        view.setAntiAliasing(View.AntiAliasing.FXAA);

        var haze = new View.FogOptions();
        haze.enabled = true;
        haze.distance = 90;
        haze.heightFalloff = 0;
        haze.density = 0.00042f;
        haze.maximumOpacity = .52f;
        haze.cutOffDistance = 5500;
        haze.color = new float[]{.64f, .76f, .84f};
        view.setFogOptions(haze);
        skyTexture = DaylightSky.create(engine);
        sky = new Skybox.Builder().environment(skyTexture).intensity(35_000).build(engine);
        ambient = new IndirectLight.Builder().irradiance(1, new float[] {0.92f, 0.97f, 1f})
            .intensity(35_000).build(engine);
        scene.setSkybox(sky);
        scene.setIndirectLight(ambient);
        sun = EntityManager.get().create();
        buildSun(0);
        scene.addEntity(sun);

        materials = new UbershaderProvider(engine);
        assets = new AssetLoader(engine, materials, EntityManager.get());
        resources = new ResourceLoader(engine);
    }

    @Override public void preload(RoadView.Model upcoming) {
        if (preloading && pendingModel != upcoming) cancelPendingModel();
        if (upcoming != null && pendingAsset == null && upcoming != roadModel && active) {
            preloading = replaceModel(upcoming);
        }
    }

    @Override public boolean replaceModel(RoadView.Model replacement) {
        if (replacement == pendingModel) {
            preloading = false;
            return true;
        }
        if (preloading && replacement == roadModel) return true;
        cancelPendingModel();
        if (replacement == roadModel) return true;
        try {
            loadStarted = android.os.SystemClock.elapsedRealtime();
            pendingAsset = assets.createAsset(modelData(texture.getContext(), replacement));
            if (pendingAsset != null && replacement.file() != null) addSharedFiles(pendingAsset, replacement.file().getParentFile());
            if (pendingAsset == null || !resources.asyncBeginLoad(pendingAsset)) throw new IOException("Invalid road model.");
            pendingModel = replacement;
            return true;
        } catch (IOException | RuntimeException | LinkageError error) {
            Log.w("GPXRide", "Could not load road model", error);
            cancelPendingModel();
            return false;
        }
    }

    private void cancelPendingModel() {
        preloading = false;
        if (pendingAsset == null) return;
        resources.asyncCancelLoad();
        resources.evictResourceData();
        assets.destroyAsset(pendingAsset);
        pendingAsset = null;
        pendingModel = null;
    }

    private void updateModel() {
        if (pendingAsset == null || (preloading && loadStarted == 0)) return;
        resources.asyncUpdateLoad();
        if (resources.asyncGetLoadProgress() < 1) return;
        if (loadStarted != 0 && studioSection(pendingModel) != null) {
            Log.i("StudioRide", studioSection(pendingModel) + " loadedMs=" + (android.os.SystemClock.elapsedRealtime()-loadStarted));
            loadStarted = 0;
        }
        if (preloading) return;

        // Keep the current entities and surface until the replacement is ready to render.
        if (model != null) {
            scene.removeEntities(model.getEntities());
            assets.destroyAsset(model);
        }
        model = pendingAsset;
        roadModel = pendingModel;
        pendingAsset = null;
        pendingModel = null;
        scene.addEntities(model.getEntities());
        model.releaseSourceData();
        resources.evictResourceData();
        track = new RoadView.Track(route, roadModel);
        rebuildMarkers();
        updateCameraProjection();
    }

    @Override public void segments(List<Segments.Section> value) {
        if (sections.equals(value)) return;
        sections = value;
        if (track != null) rebuildMarkers();
    }

    private void clearMarkers() {
        markerVersion++;
        if (markerJob != null) markerJob.cancel(true);
        if (markers != null) {
            scene.removeEntities(markers.getEntities());
            assets.destroyAsset(markers);
            markers = null;
        }
    }

    private void rebuildMarkers() {
        clearMarkers();
        if (route == null) return;
        int version = markerVersion;
        var source = track;
        var selection = sections;
        var files = texture.getContext().getAssets();
        markerJob = markerWorker.submit(() -> {
            try {
                var data = SegmentScenery.build(source, selection, files);
                if (data != null && !Thread.currentThread().isInterrupted()) {
                    texture.post(() -> {
                        if (!closed && version == markerVersion) loadMarkers(data);
                    });
                }
            } catch (Exception e) {
                Log.w("GPXRide", "Could not build segment scenery", e);
            }
        });
    }

    private void loadMarkers(ByteBuffer data) {
        ResourceLoader loader = null;
        try {
            markers = assets.createAsset(data);
            if (markers == null) throw new IOException("Invalid segment model");
            loader = new ResourceLoader(engine);
            loader.loadResources(markers);
            markers.releaseSourceData();
            scene.addEntities(markers.getEntities());
            renderedMeters = Double.NaN;
        } catch (Exception | LinkageError error) {
            Log.w("GPXRide", "Could not load segment scenery", error);
            clearMarkers();
        } finally {
            if (loader != null) loader.destroy();
        }
    }

    /** Sections of a Studio world share geometry and textures stored next to them. */
    private void addSharedFiles(FilamentAsset asset, File folder) throws IOException {
        for (String uri : asset.getResourceUris()) resources.addResourceData(uri, map(new File(folder, uri)));
    }

    private static ByteBuffer map(File file) throws IOException {
        try (var channel = FileChannel.open(file.toPath(), StandardOpenOption.READ)) {
            return channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size());
        }
    }

    private static ByteBuffer modelData(Context context, RoadView.Model roadModel) throws IOException {
        if (roadModel.file() != null) {
            return map(roadModel.file());
        }
        try (var file = context.getAssets().openFd(roadModel.asset()); var input = file.createInputStream()) {
            return input.getChannel().map(FileChannel.MapMode.READ_ONLY, file.getStartOffset(), file.getLength());
        }
    }

    @Override public TextureView view() { return texture; }
    @Override public boolean ready() { return ready; }
    @Override public boolean covers(double meters) { return renderedModel != null && renderedModel.covers(meters); }

    @Override public void active(boolean visible) {
        if (active == visible) return;
        active = visible;
        if (active) {
            renderedMeters = Double.NaN;
            stalledAt = 0;
            scheduler.postFrameCallback(frame);
        } else scheduler.removeFrameCallback(frame);
    }

    private void render(long frameTime) {
        if (!active) return;
        scheduler.postFrameCallback(frame);
        updateModel();
        if (model == null) return;
        if (swapChain == null || window == null || !window.isValid() || !surface.isReadyToRender()) {
            hideUntilFrame();
            return;
        }
        double meters = position.getAsDouble();
        double ghostMeters = ghostPosition.getAsDouble();
        boolean modelChanged = roadModel != renderedModel;
        if (ready && !modelChanged && meters == renderedMeters && Double.compare(ghostMeters, renderedGhostMeters) == 0
                && frameTime - lastFrameAt < IDLE_REFRESH_NS) return;
        updateCamera(meters);
        updateGhost(meters, ghostMeters);
        if (!renderer.beginFrame(swapChain, frameTime)) {
            if (stalledAt == 0) stalledAt = frameTime;
            else if (frameTime - stalledAt >= FRAME_STALL_NS) hideUntilFrame();
            return;
        }
        renderer.render(view);
        renderer.endFrame();
        stalledAt = 0;
        if (studioSection(roadModel) != null) {
            if (modelChanged) Log.i("StudioRide", "visible " + studioSection(roadModel) + " at " + meters);
            if (modelChanged || meters == renderedMeters || frameTime-lastFrameAt > 500_000_000L) {
                sampleStart = frameTime;
                sampleFrames = 0;
            } else {
                sampleFrames++;
            }
            if (frameTime-sampleStart >= 3_000_000_000L) {
                Log.i("StudioRide", "movingFps=" + (sampleFrames*1e9/(frameTime-sampleStart)));
                sampleStart = frameTime;
                sampleFrames = 0;
            }
        }
        lastFrameAt = frameTime;
        renderedModel = roadModel;
        renderedMeters = meters;
        renderedGhostMeters = ghostMeters;
        if (!ready && ++framesOnSurface >= 2) {
            ready = true;
            texture.setAlpha(1);
            onReady.run();
        } else if (ready && modelChanged) onReady.run();
    }

    private void updateCamera(double meters) {
        var point = roadPoint(meters);
        double heading = roadHeading(meters);
        double dx = Math.sin(heading);
        double dz = -Math.cos(heading);
        double offset = laneOffset(point.width(), LANE_OFFSET);
        double x = point.x() - offset * dz;
        double z = point.z() + offset * dx;
        double y = point.y() + EYE_HEIGHT;
        double rise = roadPoint(meters + 8).y() - point.y();
        camera.lookAt(x, y, z, x + 8 * dx, y + rise - 0.85, z + 8 * dz, 0, 1, 0);
    }

    private RoadView.TrackPoint roadPoint(double meters) {
        return track.point(meters);
    }

    private double roadHeading(double meters) {
        return track.heading(meters);
    }

    private static double laneOffset(double width, double wanted) {
        return Math.min(wanted, Math.max(0, width / 2 - 1.05));
    }

    private void updateGhost(double riderMeters, double meters) {
        boolean inScene = meters >= Math.max(roadModel.start(), riderMeters - 1) && meters <= roadModel.end();
        if (!inScene) {
            if (ghostVisible) scene.removeEntities(ghostEntities);
            ghostVisible = false;
            return;
        }
        if (ghost == null && !loadGhost()) return;

        var point = roadPoint(meters);
        double heading = roadHeading(meters);
        double dx = Math.sin(heading), dz = Math.cos(heading);
        double halfWheelbase = GhostCyclistModel.HALF_WHEELBASE;
        double front = Math.min(roadModel.end(), meters + halfWheelbase);
        double rear = Math.max(roadModel.start(), meters - halfWheelbase);
        double rise = roadPoint(front).y() - roadPoint(rear).y();
        double pitch = Math.atan2(rise, front - rear);
        double up = Math.sin(pitch), forward = Math.cos(pitch);

        // The cyclist model faces -Z. Tilt its local axes with the road grade.
        ghostMatrix[0] = (float) dz;
        ghostMatrix[2] = (float) dx;
        ghostMatrix[4] = (float) (-dx * up);
        ghostMatrix[5] = (float) forward;
        ghostMatrix[6] = (float) (dz * up);
        ghostMatrix[8] = (float) (-dx * forward);
        ghostMatrix[9] = (float) -up;
        ghostMatrix[10] = (float) (dz * forward);
        double offset = laneOffset(point.width(), GHOST_LANE_OFFSET);
        ghostMatrix[12] = (float) (point.x() + offset * dz);
        ghostMatrix[13] = (float) (point.y() + 0.02);
        ghostMatrix[14] = (float) (point.z() + offset * dx);
        ghostMatrix[15] = 1;
        engine.getTransformManager().setTransform(ghostTransform, ghostMatrix);
        if (!ghostVisible) {
            scene.addEntities(ghostEntities);
            ghostVisible = true;
        }
    }

    private boolean loadGhost() {
        if (ghostUnavailable) return false;
        ResourceLoader loader = null;
        try {
            ghost = assets.createAsset(GhostCyclistModel.data());
            if (ghost == null) throw new IOException("Invalid ghost cyclist model.");
            loader = new ResourceLoader(engine);
            loader.loadResources(ghost);
            ghost.releaseSourceData();
            ghostEntities = ghost.getEntities();
            ghostTransform = engine.getTransformManager().getInstance(ghost.getRoot());
            return true;
        } catch (Exception | LinkageError error) {
            Log.w("GPXRide", "Could not load ghost cyclist", error);
            if (ghost != null) assets.destroyAsset(ghost);
            ghost = null;
            ghostUnavailable = true;
            return false;
        } finally {
            if (loader != null) loader.destroy();
        }
    }

    @Override public void onNativeWindowChanged(Surface window) {
        if (swapChain != null) engine.destroySwapChain(swapChain);
        this.window = window;
        swapChain = engine.createSwapChain(window);
        hideUntilFrame();
    }

    @Override public void onDetachedFromSurface() {
        if (swapChain == null) return;
        engine.destroySwapChain(swapChain);
        engine.flushAndWait();
        swapChain = null;
        window = null;
        hideUntilFrame();
    }

    @Override public void onResized(int width, int height) {
        if (width <= 0 || height <= 0) return;
        view.setViewport(new Viewport(0, 0, width, height));
        aspectRatio = (double) width / height;
        updateCameraProjection();
        // Keep the last frame visible while redrawing the same surface at its new size.
        renderedMeters = Double.NaN;
    }

    private void buildSun(float shadowFar) {
        sunShadowFar = shadowFar;
        var shadows = new LightManager.ShadowOptions();
        shadows.shadowFar = shadowFar;
        if (shadowFar > 0) shadows.mapSize = 2048;
        // Replaces an existing light of the entity.
        new LightManager.Builder(LightManager.Type.DIRECTIONAL).color(1, .94f, .84f)
            .intensity(62_000).direction(-0.49f, -0.75f, -0.44f).castShadows(true).shadowOptions(shadows).build(engine, sun);
    }

    /** Name of a Studio section, or null for other road models. */
    private static String studioSection(RoadView.Model model) {
        if (model.file() != null) return model.file().getName().endsWith(".gltf") ? model.file().getName() : null;
        return model.asset().startsWith("werne/") ? model.asset() : null;
    }

    private void updateCameraProjection() {
        if (roadModel != null && aspectRatio > 0) {
            // Keep the shadow map for the surroundings of the rider. Zero follows the view distance.
            float shadowFar = studioSection(roadModel) != null ? SHADOW_DISTANCE : 0;
            if (shadowFar != sunShadowFar) buildSun(shadowFar);
            camera.setProjection(64, aspectRatio, 0.12, roadModel.viewDistance(), Camera.Fov.VERTICAL);
        }
    }

    private void hideUntilFrame() {
        framesOnSurface = 0;
        if (!ready) return;
        ready = false;
        texture.setAlpha(0);
        if (!closed) scheduler.postFrameCallback(time -> {
            if (!closed && !ready) onReady.run();
        });
    }

    @Override public void close() {
        closed = true;
        active(false);
        surface.detach();
        clearMarkers();
        markerWorker.shutdownNow();
        cancelPendingModel();
        if (ghost != null) {
            if (ghostVisible) scene.removeEntities(ghostEntities);
            assets.destroyAsset(ghost);
        }
        if (model != null) {
            scene.removeEntities(model.getEntities());
            assets.destroyAsset(model);
        }
        resources.destroy();
        assets.destroy();
        materials.destroyMaterials();
        materials.destroy();
        engine.destroyView(view);
        engine.destroyRenderer(renderer);
        engine.destroyScene(scene);
        engine.destroySkybox(sky);
        engine.destroyTexture(skyTexture);
        engine.destroyIndirectLight(ambient);
        engine.destroyEntity(sun);
        engine.destroyCameraComponent(cameraEntity);
        EntityManager.get().destroy(sun);
        EntityManager.get().destroy(cameraEntity);
        engine.destroy();
    }
}
