package de.gpxride;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.SystemClock;

import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

@SuppressLint("MissingPermission") // The activity requests Nearby Devices before scanning.
final class BikeBluetooth {
    private static final UUID FTMS = standard(0x1826);
    private static final UUID BIKE_DATA = standard(0x2ad2);
    private static final UUID CONTROL_POINT = standard(0x2ad9);
    private static final UUID HEART_RATE_SERVICE = standard(0x180d);
    private static final UUID HEART_RATE_MEASUREMENT = standard(0x2a37);
    private static final UUID CCCD = standard(0x2902);
    private static final UUID ZWIFT = standard(0xfc82);
    private static final UUID LEGACY_ZWIFT = zwift(1);
    private static final UUID ZWIFT_DATA = zwift(2);
    private static final UUID ZWIFT_WRITE = zwift(3);
    private static final UUID ZWIFT_REPLY = zwift(4);
    private static final int COMPANY_ZWIFT = 0x094a;

    enum DeviceKind { TRAINER, CONTROLLER, HEART_RATE }

    record Found(BluetoothDevice device, String name) {}
    interface Listener {
        void trainer(String status, boolean ready);
        void controller(String status, boolean ready);
        void heartRateSensor(String status, boolean ready);
        void heartRate(int bpm);
        void metrics(BikeProtocol.Metrics metrics);
        void shift(int direction);
        void controlLost(String message);
    }

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final BluetoothAdapter adapter;
    private final Listener listener;
    private final Map<String, Found> found = new LinkedHashMap<>();
    private final Map<DeviceKind, Session> sessions = new EnumMap<>(DeviceKind.class);
    private ScanCallback scan;

    BikeBluetooth(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        adapter = manager == null ? null : manager.getAdapter();
    }

    boolean available() { return adapter != null; }
    boolean enabled() { return adapter != null && adapter.isEnabled(); }

    void scan(DeviceKind kind, Consumer<List<Found>> update, Consumer<String> failure) {
        stopScan();
        var scanner = adapter == null ? null : adapter.getBluetoothLeScanner();
        if (scanner == null) {
            failure.accept("Bluetooth ist ausgeschaltet.");
            return;
        }
        found.clear();
        scan = new ScanCallback() {
            @Override public void onScanResult(int callbackType, ScanResult result) {
                main.post(() -> {
                    if (scan != this || result.getScanRecord() == null || !result.isConnectable()) return;
                    var record = result.getScanRecord();
                    String name = record.getDeviceName();
                    if (name == null) name = result.getDevice().getName();
                    if (!matches(kind, record, name)) return;
                    String address = result.getDevice().getAddress();
                    if (!found.containsKey(address)) {
                        String label = name != null ? name : switch (kind) {
                            case TRAINER -> "Smarttrainer";
                            case CONTROLLER -> "Zwift Ride";
                            case HEART_RATE -> "Bluetooth-Pulsmesser";
                        };
                        found.put(address, new Found(result.getDevice(), label));
                        update.accept(List.copyOf(found.values()));
                    }
                });
            }

            @Override public void onScanFailed(int code) {
                main.post(() -> {
                    if (scan != this) return;
                    stopScan();
                    failure.accept("Bluetooth-Suche fehlgeschlagen (" + code + ").");
                });
            }
        };
        try {
            scanner.startScan(null, new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scan);
        } catch (IllegalStateException | SecurityException e) {
            scan = null;
            failure.accept("Bluetooth-Suche konnte nicht starten.");
        }
    }

    private static boolean matches(DeviceKind kind, ScanRecord record, String name) {
        String candidate = name == null ? "" : name.toLowerCase(Locale.ROOT);
        List<ParcelUuid> ids = record.getServiceUuids();
        return switch (kind) {
            case TRAINER -> ids != null && ids.contains(new ParcelUuid(FTMS)) || candidate.contains("kickr");
            case CONTROLLER -> {
                byte[] maker = record.getManufacturerSpecificData(COMPANY_ZWIFT);
                int model = maker == null || maker.length == 0 ? 0 : Byte.toUnsignedInt(maker[0]);
                yield model == 8 || model != 7 && (candidate.contains("sf2") || candidate.contains("zwift ride"));
            }
            case HEART_RATE -> ids != null && ids.contains(new ParcelUuid(HEART_RATE_SERVICE)) ||
                hasHeartRateAppearance(record) || candidate.contains("hrm") || candidate.contains("tickr") ||
                candidate.startsWith("polar h") || candidate.startsWith("polar verity") ||
                candidate.contains("trackr heart") || candidate.contains("heart rate");
        };
    }

    private static boolean hasHeartRateAppearance(ScanRecord record) {
        if (Build.VERSION.SDK_INT < 33) return false;
        byte[] appearance = record.getAdvertisingDataMap().get(0x19);
        // The Bluetooth assigned Appearance category for heart-rate sensors is 13.
        return appearance != null && appearance.length == 2 &&
            ((Byte.toUnsignedInt(appearance[1]) << 8 | Byte.toUnsignedInt(appearance[0])) >>> 6) == 13;
    }

    void stopScan() {
        ScanCallback previous = scan;
        scan = null;
        if (previous != null) {
            try {
                var scanner = adapter.getBluetoothLeScanner();
                if (scanner != null) scanner.stopScan(previous);
            } catch (IllegalStateException | SecurityException ignored) {
                // Already stopped by Android.
            }
        }
    }

    void connect(Found item, DeviceKind kind) {
        stopScan();
        disconnect(kind);
        Session session = new Session(item.name, kind);
        sessions.put(kind, session);
        session.report(item.name + " · verbindet …", false);
        try {
            session.gatt = item.device.connectGatt(context, false, session.callback, BluetoothDevice.TRANSPORT_LE);
            if (session.gatt == null) session.fail("Verbindung konnte nicht gestartet werden.");
            else main.postDelayed(session.connectTimeout, 14_000);
        } catch (IllegalStateException | SecurityException e) {
            session.fail("Bluetooth-Verbindung fehlgeschlagen.");
        }
    }

    void disconnect(DeviceKind kind) {
        Session previous = sessions.remove(kind);
        if (previous == null) return;
        previous.close();
        previous.report("Nicht verbunden", false);
    }

    void close() {
        stopScan();
        for (DeviceKind kind : DeviceKind.values()) disconnect(kind);
    }

    boolean start(double grade, int gear, double mass) {
        Session trainer = sessions.get(DeviceKind.TRAINER);
        if (trainer == null || !trainer.ready || trainer.running || trainer.stopping) return false;
        trainer.start(grade, gear, mass);
        return true;
    }

    void update(double grade, int gear, double windGrade) {
        Session trainer = sessions.get(DeviceKind.TRAINER);
        if (trainer != null && trainer.running) trainer.update(grade, gear, windGrade);
    }

    void pause() {
        Session trainer = sessions.get(DeviceKind.TRAINER);
        if (trainer != null) trainer.pause();
    }

    private record Operation(BluetoothGattDescriptor descriptor, BluetoothGattCharacteristic characteristic,
                             byte[] value, int responseOpcode, boolean streaming) {}

    private final class Session {
        final String name;
        final DeviceKind kind;
        final ArrayDeque<Operation> queue = new ArrayDeque<>();
        final BikeProtocol.ShiftButtons buttons = new BikeProtocol.ShiftButtons();
        final Runnable connectTimeout = () -> fail("Keine Antwort vom Bluetooth-Gerät.");
        final Runnable operationTimeout = () -> fail("Bluetooth-Gerät antwortet nicht.");
        BluetoothGatt gatt;
        BluetoothGattCharacteristic command;
        Operation inFlight;
        boolean writeCompleted;
        boolean responseReceived;
        boolean ready;
        boolean nativeShifting;
        boolean usesFtmsData;
        long lastFtmsPower;
        boolean readyAfterQueue;
        boolean running;
        boolean stopping;
        double mass;
        double lastGrade = Double.NaN;
        int lastGear;
        BikeProtocol.Metrics ftms = new BikeProtocol.Metrics(0, 0);

        Session(String name, DeviceKind kind) {
            this.name = name;
            this.kind = kind;
        }

        final BluetoothGattCallback callback = new BluetoothGattCallback() {
            @Override public void onConnectionStateChange(BluetoothGatt source, int status, int state) {
                main.post(() -> {
                    if (source != gatt) return;
                    if (status == BluetoothGatt.GATT_SUCCESS && state == BluetoothProfile.STATE_CONNECTED) {
                        if (!source.discoverServices()) fail("Bluetooth-Dienste konnten nicht geladen werden.");
                    } else if (status != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED) {
                        fail("Verbindung getrennt" + (status == 0 ? "." : " (" + status + ")."));
                    }
                });
            }

            @Override public void onServicesDiscovered(BluetoothGatt source, int status) {
                main.post(() -> {
                    if (source != gatt) return;
                    if (status == BluetoothGatt.GATT_SUCCESS) setup();
                    else fail("Bluetooth-Dienste konnten nicht geladen werden.");
                });
            }

            @Override public void onDescriptorWrite(BluetoothGatt source, BluetoothGattDescriptor descriptor, int status) {
                main.post(() -> {
                    if (source != gatt || inFlight == null || inFlight.descriptor != descriptor) return;
                    complete(status == BluetoothGatt.GATT_SUCCESS);
                });
            }

            @Override public void onCharacteristicWrite(BluetoothGatt source, BluetoothGattCharacteristic c, int status) {
                main.post(() -> {
                    if (source != gatt || inFlight == null || inFlight.characteristic != c) return;
                    if (status != BluetoothGatt.GATT_SUCCESS) {
                        complete(false);
                    } else {
                        writeCompleted = true;
                        if (inFlight.responseOpcode < 0 || responseReceived) complete(true);
                    }
                });
            }

            @Override public void onCharacteristicChanged(BluetoothGatt source, BluetoothGattCharacteristic c, byte[] data) {
                main.post(() -> {
                    if (source == gatt) received(c.getUuid(), data);
                });
            }

            @SuppressWarnings("deprecation")
            @Override public void onCharacteristicChanged(BluetoothGatt source, BluetoothGattCharacteristic c) {
                if (Build.VERSION.SDK_INT < 33 && c.getValue() != null) {
                    onCharacteristicChanged(source, c, c.getValue().clone());
                }
            }
        };

        void setup() {
            if (kind == DeviceKind.HEART_RATE) {
                var service = gatt.getService(HEART_RATE_SERVICE);
                if (!subscribe(characteristic(service, HEART_RATE_MEASUREMENT))) {
                    fail("Gerät bietet keine Bluetooth-Pulsmessung.");
                    return;
                }
                readyAfterQueue = true;
                pump();
                return;
            }
            BluetoothGattService proprietary = gatt.getService(ZWIFT);
            if (proprietary == null) proprietary = gatt.getService(LEGACY_ZWIFT);
            var events = characteristic(proprietary, ZWIFT_DATA);
            var reply = characteristic(proprietary, ZWIFT_REPLY);
            var write = characteristic(proprietary, ZWIFT_WRITE);
            boolean compatible = writable(write) && subscribable(events) && subscribable(reply);
            if (kind == DeviceKind.CONTROLLER) {
                if (!compatible || !subscribe(events) || !subscribe(reply)) {
                    fail("Lenkerprofil fehlt. Bei Ride V2 zuerst in der Zwift-App verbinden.");
                    return;
                }
                command = write;
                send(BikeProtocol.RIDE_HELLO, -1, false);
                pump();
                return;
            }

            var fitness = gatt.getService(FTMS);
            var ftmsData = characteristic(fitness, BIKE_DATA);
            var ftmsWrite = characteristic(fitness, CONTROL_POINT);
            // Capture telemetry via the standard service when it is offered.
            usesFtmsData = subscribable(ftmsData) && subscribe(ftmsData);
            nativeShifting = compatible;
            if (nativeShifting) {
                command = write;
                if (!subscribe(events) || !subscribe(reply)) {
                    fail("Trainer-Messwerte sind nicht verfügbar.");
                    return;
                }
            } else {
                command = ftmsWrite;
                if (!usesFtmsData || !writable(command) || !subscribe(command)) {
                    fail("Der Trainer bietet keine unterstützte Widerstandssteuerung.");
                    return;
                }
            }
            readyAfterQueue = true;
            pump();
        }

        boolean subscribable(BluetoothGattCharacteristic c) {
            return c != null && c.getDescriptor(CCCD) != null && (c.getProperties() &
                (BluetoothGattCharacteristic.PROPERTY_NOTIFY | BluetoothGattCharacteristic.PROPERTY_INDICATE)) != 0;
        }

        boolean writable(BluetoothGattCharacteristic c) {
            return c != null && (c.getProperties() &
                (BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0;
        }

        boolean subscribe(BluetoothGattCharacteristic c) {
            if (!subscribable(c) || !gatt.setCharacteristicNotification(c, true)) return false;
            byte[] value = (c.getProperties() & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                ? BluetoothGattDescriptor.ENABLE_INDICATION_VALUE : BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE;
            queue.add(new Operation(c.getDescriptor(CCCD), null, value, -1, false));
            return true;
        }

        void send(byte[] data, int responseOpcode, boolean streaming) {
            queue.add(new Operation(null, command, data, responseOpcode, streaming));
        }

        void pump() {
            if (gatt == null || inFlight != null) return;
            inFlight = queue.poll();
            if (inFlight == null) {
                stopping = false;
                if (readyAfterQueue) {
                    readyAfterQueue = false;
                    setReady();
                }
                return;
            }
            writeCompleted = false;
            responseReceived = false;
            try {
                if (write(inFlight)) main.postDelayed(operationTimeout, 4_000);
                else complete(false);
            } catch (SecurityException | IllegalStateException e) {
                fail("Bluetooth-Zugriff unterbrochen.");
            }
        }

        @SuppressWarnings("deprecation")
        boolean write(Operation operation) {
            if (operation.descriptor != null) {
                if (Build.VERSION.SDK_INT >= 33) {
                    return gatt.writeDescriptor(operation.descriptor, operation.value) == BluetoothStatusCodes.SUCCESS;
                }
                operation.descriptor.setValue(operation.value);
                return gatt.writeDescriptor(operation.descriptor);
            }
            var c = operation.characteristic;
            int type = (c.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
            if (Build.VERSION.SDK_INT >= 33) {
                return gatt.writeCharacteristic(c, operation.value, type) == BluetoothStatusCodes.SUCCESS;
            }
            c.setWriteType(type);
            c.setValue(operation.value);
            return gatt.writeCharacteristic(c);
        }

        void complete(boolean success) {
            main.removeCallbacks(operationTimeout);
            inFlight = null;
            if (success) pump();
            else fail("Der Bluetooth-Befehl wurde abgelehnt.");
        }

        void received(UUID id, byte[] data) {
            if (kind == DeviceKind.HEART_RATE) {
                if (ready && id.equals(HEART_RATE_MEASUREMENT)) {
                    Integer bpm = BikeProtocol.heartRate(data);
                    if (bpm != null) listener.heartRate(bpm);
                }
                return;
            }
            if (kind == DeviceKind.CONTROLLER) {
                if (id.equals(ZWIFT_REPLY) && BikeProtocol.rideHello(data)) setReady();
                if (id.equals(ZWIFT_DATA)) {
                    if (data.length > 0 && data[0] == 0x23) setReady();
                    int step = buttons.update(data);
                    if (ready && step != 0) listener.shift(step);
                }
                return;
            }
            if (id.equals(BIKE_DATA)) {
                var measurement = BikeProtocol.ftmsMetrics(data, ftms);
                if (measurement != null) {
                    ftms = measurement;
                    if (measurement.hasPower()) lastFtmsPower = SystemClock.elapsedRealtime();
                    listener.metrics(measurement);
                }
            } else if (id.equals(ZWIFT_DATA)) {
                if (data.length == 1 && data[0] == (byte) 0xfe && running) {
                    fail("Der Trainer hat die Steuerung getrennt.");
                } else if (!usesFtmsData || lastFtmsPower == 0 ||
                           SystemClock.elapsedRealtime() - lastFtmsPower > 2_500) {
                    var measurement = BikeProtocol.zwiftMetrics(data);
                    if (measurement != null) listener.metrics(measurement);
                }
            } else if (id.equals(CONTROL_POINT) && data.length >= 3 && data[0] == (byte) 0x80 &&
                       inFlight != null && inFlight.responseOpcode == Byte.toUnsignedInt(data[1])) {
                if (data[2] != 1) {
                    fail("Trainer lehnt die Steuerung ab. Andere Trainings-Apps schließen.");
                } else {
                    responseReceived = true;
                    if (writeCompleted) complete(true);
                }
            }
        }

        void setReady() {
            if (ready) return;
            main.removeCallbacks(connectTimeout);
            ready = true;
            report(kind == DeviceKind.TRAINER ? name + (nativeShifting ? " · Direktsteuerung" : " · FTMS")
                : name + " · verbunden", true);
        }

        void start(double grade, int gear, double weight) {
            running = true;
            mass = weight;
            lastGear = gear;
            lastGrade = Double.NaN;
            if (nativeShifting) {
                send(BikeProtocol.TRAINER_HELLO, -1, false);
                send(new byte[] {0x41, 0x08, 0x05}, -1, false);
                send(BikeProtocol.physical(gear, mass), -1, false);
            } else {
                send(new byte[] {0}, 0, false);
                send(new byte[] {7}, 7, false);
            }
            update(grade, gear, 0);
        }

        void update(double grade, int gear, double windGrade) {
            double baseline = nativeShifting ? grade : RidePhysics.ftmsGrade(grade, gear);
            double applied = Math.max(-10, Math.min(16, baseline + windGrade));
            if (nativeShifting && gear != lastGear) {
                queue.removeIf(op -> op.streaming && op.value.length > 1 && op.value[0] == 4 && op.value[1] == 0x2a);
                send(BikeProtocol.physical(gear, mass), -1, true);
            }
            boolean changed = !Double.isFinite(lastGrade) || Math.abs(applied - lastGrade) >= 0.15 || lastGear != gear;
            if (changed) {
                queue.removeIf(op -> op.streaming && (op.responseOpcode == 0x11 ||
                    op.value.length > 1 && op.value[0] == 4 && op.value[1] == 0x22));
                if (nativeShifting) send(BikeProtocol.simulation(applied), -1, true);
                else send(BikeProtocol.ftmsGrade(applied), 0x11, true);
                lastGrade = applied;
                lastGear = gear;
            }
            pump();
        }

        void pause() {
            if (!running) return;
            running = false;
            stopping = true;
            queue.clear();
            if (nativeShifting) {
                send(BikeProtocol.simulation(0), -1, false);
                send(BikeProtocol.physical(RidePhysics.DEFAULT_GEAR, mass), -1, false);
            } else {
                send(new byte[] {8, 2}, 8, false);
            }
            pump();
        }

        void fail(String message) {
            boolean active = running;
            close();
            report(message, false);
            if (active && kind == DeviceKind.TRAINER) listener.controlLost(message);
        }

        void close() {
            ready = false;
            running = false;
            queue.clear();
            inFlight = null;
            main.removeCallbacks(connectTimeout);
            main.removeCallbacks(operationTimeout);
            BluetoothGatt previous = gatt;
            gatt = null;
            if (previous != null) {
                try { previous.disconnect(); previous.close(); }
                catch (SecurityException ignored) { /* permission withdrawn */ }
            }
        }

        void report(String status, boolean available) {
            switch (kind) {
                case TRAINER -> listener.trainer(status, available);
                case CONTROLLER -> listener.controller(status, available);
                case HEART_RATE -> listener.heartRateSensor(status, available);
            }
        }
    }

    private static BluetoothGattCharacteristic characteristic(BluetoothGattService service, UUID id) {
        return service == null ? null : service.getCharacteristic(id);
    }

    private static UUID standard(int id) {
        return UUID.fromString(String.format(Locale.ROOT, "%08x-0000-1000-8000-00805f9b34fb", id));
    }

    private static UUID zwift(int id) {
        return UUID.fromString(String.format(Locale.ROOT, "%08x-19ca-4651-86e5-fa29dcdd09d1", id));
    }
}
