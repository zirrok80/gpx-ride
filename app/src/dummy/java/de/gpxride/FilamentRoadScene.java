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
import com.google.android.filament.View;
import com.google.android.filament.Viewport;
import com.google.android.filament.android.UiHelper;
import com.google.android.filament.gltfio.AssetLoader;
import com.google.android.filament.gltfio.FilamentAsset;
import com.google.android.filament.gltfio.Gltfio;
import com.google.android.filament.gltfio.ResourceLoader;
import com.google.android.filament.gltfio.UbershaderProvider;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.util.function.DoubleSupplier;

final class FilamentRoadScene implements RoadView.Scene, UiHelper.RendererCallback {
    private static final double EYE_HEIGHT = 1.65;
    private static final double LANE_OFFSET = 0.85;

    private final TextureView texture;
    private final Route route;
    private final DoubleSupplier position;
    private final double originLon, originY, localCircumference;
    private final Engine engine;
    private final Renderer renderer;
    private final View view;
    private final Scene scene;
    private final int cameraEntity, sun;
    private final Camera camera;
    private final Skybox sky;
    private final IndirectLight ambient;
    private final UbershaderProvider materials;
    private final AssetLoader assets;
    private final ResourceLoader resources;
    private final UiHelper surface = new UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK);
    private final Choreographer scheduler = Choreographer.getInstance();
    private final Choreographer.FrameCallback frame = this::render;
    private SwapChain swapChain;
    private FilamentAsset model;
    private boolean active, loaded, ready;
    private double renderedMeters = Double.NaN;

    static RoadView.Scene create(Context context, Route route, RoadView.PreparedScene preview,
            DoubleSupplier position) {
        FilamentRoadScene result = null;
        try {
            Gltfio.init();
            result = new FilamentRoadScene(context, route, preview, position);
            result.load(context, preview.asset("model.glb"));
            return result;
        } catch (IOException | RuntimeException | LinkageError error) {
            Log.w("GPXRide", "Could not open prepared scene " + preview.directory, error);
            if (result != null) result.close();
            return null;
        }
    }

    private FilamentRoadScene(Context context, Route route, RoadView.PreparedScene preview, DoubleSupplier position) {
        this.route = route;
        this.position = position;
        // The glTF projection is centered on the midpoint of the OSM2World export bounds.
        originLon = preview.originLon;
        originY = mercatorY(preview.originLat);
        localCircumference = 40_075_016.686 * Math.cos(Math.toRadians(preview.originLat));
        texture = new TextureView(context);
        texture.setAlpha(0);
        texture.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        engine = Engine.create(Engine.Backend.OPENGL);
        renderer = engine.createRenderer();
        view = engine.createView();
        scene = engine.createScene();
        cameraEntity = EntityManager.get().create();
        camera = engine.createCamera(cameraEntity);
        camera.setExposure(16, 1f / 125, 100);
        view.setCamera(camera);
        view.setScene(scene);
        view.setAntiAliasing(View.AntiAliasing.FXAA);

        sky = new Skybox.Builder().color(0.33f, 0.57f, 0.82f, 1).build(engine);
        ambient = new IndirectLight.Builder().irradiance(1, new float[] {0.92f, 0.97f, 1f})
            .intensity(35_000).build(engine);
        scene.setSkybox(sky);
        scene.setIndirectLight(ambient);
        sun = EntityManager.get().create();
        new LightManager.Builder(LightManager.Type.DIRECTIONAL).color(1, 0.97f, 0.92f)
            .intensity(62_000).direction(-0.49f, -0.75f, -0.44f).castShadows(true).build(engine, sun);
        scene.addEntity(sun);

        materials = new UbershaderProvider(engine);
        assets = new AssetLoader(engine, materials, EntityManager.get());
        resources = new ResourceLoader(engine);
    }

    private void load(Context context, String assetPath) throws IOException {
        try (var file = context.getAssets().openFd(assetPath);
                var input = file.createInputStream()) {
            var data = input.getChannel().map(FileChannel.MapMode.READ_ONLY, file.getStartOffset(), file.getLength());
            model = assets.createAsset(data);
        }
        if (model == null || !resources.asyncBeginLoad(model)) throw new IOException("Invalid road model.");
        surface.setRenderCallback(this);
        surface.attachTo(texture);
    }

    @Override public TextureView view() { return texture; }
    @Override public boolean ready() { return ready; }

    @Override public void active(boolean visible) {
        if (active == visible) return;
        active = visible;
        if (active) scheduler.postFrameCallback(frame);
        else scheduler.removeFrameCallback(frame);
    }

    private void render(long frameTime) {
        if (!active) return;
        scheduler.postFrameCallback(frame);
        if (!loaded) {
            resources.asyncUpdateLoad();
            if (resources.asyncGetLoadProgress() < 1) return;
            scene.addEntities(model.getEntities());
            model.releaseSourceData();
            loaded = true;
        }
        if (swapChain == null || !surface.isReadyToRender()) return;
        double meters = position.getAsDouble();
        if (meters == renderedMeters) return;
        updateCamera(meters);
        if (!renderer.beginFrame(swapChain, frameTime)) return;
        renderer.render(view);
        renderer.endFrame();
        renderedMeters = meters;
        if (!ready) {
            ready = true;
            texture.setAlpha(1);
        }
    }

    private void updateCamera(double meters) {
        var point = route.at(meters);
        double heading = route.headingRadians(meters, 5);
        double dx = Math.sin(heading);
        double dz = -Math.cos(heading);
        double x = localCircumference * (point.lon() - originLon) / 360 - LANE_OFFSET * dz;
        double z = localCircumference * (originY - mercatorY(point.lat())) + LANE_OFFSET * dx;
        double y = point.elevation() + EYE_HEIGHT;
        double rise = route.at(meters + 8).elevation() - point.elevation();
        camera.lookAt(x, y, z, x + 8 * dx, y + rise - 0.85, z + 8 * dz, 0, 1, 0);
    }

    private static double mercatorY(double latitude) {
        double sin = Math.sin(Math.toRadians(latitude));
        return Math.log((1 + sin) / (1 - sin)) / (4 * Math.PI);
    }

    @Override public void onNativeWindowChanged(Surface window) {
        if (swapChain != null) engine.destroySwapChain(swapChain);
        swapChain = engine.createSwapChain(window);
        renderedMeters = Double.NaN;
    }

    @Override public void onDetachedFromSurface() {
        if (swapChain == null) return;
        engine.destroySwapChain(swapChain);
        engine.flushAndWait();
        swapChain = null;
    }

    @Override public void onResized(int width, int height) {
        if (width <= 0 || height <= 0) return;
        view.setViewport(new Viewport(0, 0, width, height));
        camera.setProjection(64, (double) width / height, 0.12, 340, Camera.Fov.VERTICAL);
        renderedMeters = Double.NaN;
    }

    @Override public void close() {
        active(false);
        surface.detach();
        resources.asyncCancelLoad();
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
        engine.destroyIndirectLight(ambient);
        engine.destroyEntity(sun);
        engine.destroyCameraComponent(cameraEntity);
        EntityManager.get().destroy(sun);
        EntityManager.get().destroy(cameraEntity);
        engine.destroy();
    }
}
