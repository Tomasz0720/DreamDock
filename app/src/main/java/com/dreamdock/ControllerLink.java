package com.dreamdock;

import android.Manifest;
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
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.SystemClock;
import com.dreamdock.core.ControllerPacket;
import java.util.UUID;

/**
 * Talks to the Daydream controller directly over Bluetooth LE. Shared by both screens so the connection
 * survives moving between them. State changes happen on the main thread; packets arrive on a binder thread.
 */
@SuppressLint("MissingPermission")
final class ControllerLink {
    private static final UUID SERVICE = UUID.fromString("0000fe55-0000-1000-8000-00805f9b34fb");
    private static final UUID STATE = UUID.fromString("00000001-1000-1000-8000-00805f9b34fb");
    private static final UUID CCC = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final UUID BATTERY_SERVICE = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb");
    private static final UUID BATTERY = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb");
    private static final long STALE_MS = 1000;

    private static ControllerLink instance;
    static synchronized ControllerLink get(Context c) {
        if (instance == null) instance = new ControllerLink(c.getApplicationContext());
        return instance;
    }

    private final Context app;
    private final BluetoothAdapter bt;
    private final Handler main = new Handler(Looper.getMainLooper());
    private int users;
    private boolean running, receiving, scanning, linked, bondTried;
    private volatile BluetoothGatt gatt;
    private int drops;

    private volatile ControllerPacket packet;
    private volatile long packetAt;
    private volatile int battery = -1;
    private volatile String status = "Controller not connected";

    private ControllerLink(Context c) {
        app = c;
        BluetoothManager m = (BluetoothManager) c.getSystemService(Context.BLUETOOTH_SERVICE);
        bt = m == null ? null : m.getAdapter();
    }

    static String[] permissions() {
        return Build.VERSION.SDK_INT >= 31
                ? new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT}
                : new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
    }

    boolean allowed() {
        for (String p : permissions()) if (app.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }

    /** Newest state, or null when the controller is silent. Any thread. */
    ControllerPacket packet() {
        ControllerPacket p = packet;
        return p != null && SystemClock.elapsedRealtime() - packetAt < STALE_MS ? p : null;
    }

    /** Percent, or -1 while unknown or disconnected. */
    int battery() { return packet() == null ? -1 : battery; }

    String status() {
        if (packet() != null) return battery >= 0 ? "Controller connected, " + battery + "% battery" : "Controller connected";
        return status;
    }

    // ------------------------------------------------------------ lifecycle (main thread)

    void acquire() {
        users++;
        main.removeCallbacks(shutdown);
        if (!running) begin();
    }

    void release() {
        users--;
        main.postDelayed(shutdown, 4000);        // long enough to hand over between screens
    }

    private final Runnable shutdown = new Runnable() { @Override public void run() { if (users <= 0) stop(); } };

    /** Starts over, for example after a permission was granted. */
    void restart() { stop(); if (users > 0) begin(); }

    private void stop() {
        main.removeCallbacks(retry); main.removeCallbacks(watchdog); main.removeCallbacks(bondTimeout);
        stopScan();
        closeGatt();
        if (receiving) { app.unregisterReceiver(receiver); receiving = false; }
        running = false; bondTried = false; drops = 0;
    }

    private void begin() {
        if (bt == null) { status = "This phone has no Bluetooth"; return; }
        if (!allowed()) { status = "Allow Bluetooth to use the controller"; return; }
        running = true;
        if (!receiving) {
            IntentFilter f = new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
            f.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, f, Context.RECEIVER_EXPORTED);
            else app.registerReceiver(receiver, f);
            receiving = true;
        }
        seek();
    }

    private void seek() {
        if (!running) return;
        if (!bt.isEnabled()) { status = "Turn on Bluetooth to use the controller"; return; }
        status = drops >= 4 ? "Controller keeps dropping. In Bluetooth settings, forget it and pair again."
                : "Press the controller's Home button to wake it";
        // A paired controller may only answer the phone it knows, so wait for it and scan at the same time.
        if (gatt == null) for (BluetoothDevice d : bt.getBondedDevices()) {
            if (isController(d.getName())) { connect(d, true); break; }
        }
        startScan();
    }

    private static boolean isController(String name) {
        return name != null && name.toLowerCase(java.util.Locale.ROOT).startsWith("daydream controller");
    }

    private void startScan() {
        if (scanning) return;
        if (Build.VERSION.SDK_INT >= 28 && Build.VERSION.SDK_INT <= 30) {
            LocationManager lm = (LocationManager) app.getSystemService(Context.LOCATION_SERVICE);
            if (lm != null && !lm.isLocationEnabled() && gatt == null) {
                status = "Turn on Location so Android can find the controller";
            }
        }
        BluetoothLeScanner s = bt.getBluetoothLeScanner();
        if (s == null) return;
        s.startScan(null, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scan);
        scanning = true;
    }

    private void stopScan() {
        if (!scanning) return;
        scanning = false;
        BluetoothLeScanner s = bt.getBluetoothLeScanner();
        if (s != null) try { s.stopScan(scan); } catch (RuntimeException ignored) { }
    }

    private final ScanCallback scan = new ScanCallback() {
        @Override public void onScanResult(int type, ScanResult r) {
            if (!scanning || r.getScanRecord() == null) return;
            BluetoothDevice d = r.getDevice();
            java.util.List<ParcelUuid> ids = r.getScanRecord().getServiceUuids();
            if (!isController(r.getScanRecord().getDeviceName()) && !isController(d.getName())
                    && (ids == null || !ids.contains(new ParcelUuid(SERVICE)))) return;
            found(d);
        }
        @Override public void onScanFailed(int code) { scanning = false; again(5000); }
    };

    private void found(BluetoothDevice d) {
        stopScan();
        if (linked) return;
        closeGatt();
        // The controller only sends motion over an encrypted link, so pair first.
        if (d.getBondState() == BluetoothDevice.BOND_NONE && !bondTried) pair(d);
        else if (d.getBondState() != BluetoothDevice.BOND_BONDING) connect(d, false);
    }

    private BluetoothDevice pairing;

    private void pair(BluetoothDevice d) {
        bondTried = true;
        pairing = d;
        status = "Pairing. Tap Pair if Android asks.";
        if (!d.createBond()) { pairing = null; connect(d, false); return; }
        main.postDelayed(bondTimeout, 25000);
    }

    private final Runnable bondTimeout = new Runnable() {
        @Override public void run() { BluetoothDevice d = pairing; pairing = null; if (d != null && running) connect(d, false); }
    };

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(i.getAction())) {
                int s = i.getIntExtra(BluetoothAdapter.EXTRA_STATE, 0);
                if (s == BluetoothAdapter.STATE_ON) seek();
                else if (s == BluetoothAdapter.STATE_OFF) { scanning = false; closeGatt(); status = "Turn on Bluetooth to use the controller"; }
                return;
            }
            BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            int s = i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, 0);
            if (d == null || !d.equals(pairing) || s == BluetoothDevice.BOND_BONDING) return;
            main.removeCallbacks(bondTimeout);
            pairing = null;
            if (linked) subscribe();             // paired while already connected
            else connect(d, false);
        }
    };

    // ------------------------------------------------------------ connection

    private void connect(BluetoothDevice d, boolean whenSeen) {
        if (!running) return;
        closeGatt();
        if (!whenSeen) status = "Connecting to the controller…";
        gatt = d.connectGatt(app, whenSeen, callback, BluetoothDevice.TRANSPORT_LE);
        if (gatt == null) again(1500);
    }

    private void closeGatt() {
        linked = false;
        packet = null;
        main.removeCallbacks(watchdog);
        main.removeCallbacks(readBattery);
        if (gatt != null) { gatt.disconnect(); gatt.close(); gatt = null; }
    }

    private void again(long ms) { main.removeCallbacks(retry); main.postDelayed(retry, ms); }
    private final Runnable retry = new Runnable() { @Override public void run() { seek(); } };

    private void subscribe() {
        BluetoothGatt g = gatt;
        if (g == null) return;
        BluetoothGattService s = g.getService(SERVICE);
        BluetoothGattCharacteristic c = s == null ? null : s.getCharacteristic(STATE);
        BluetoothGattDescriptor d = c == null ? null : c.getDescriptor(CCC);
        if (d == null) { status = "Controller did not answer as expected"; drops++; closeGatt(); again(2000); return; }
        g.setCharacteristicNotification(c, true);
        d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
        g.writeDescriptor(d);
        main.removeCallbacks(watchdog);
        main.postDelayed(watchdog, 4000);
    }

    /** Connected but silent: pair if that has not happened yet, otherwise ask for the data again. */
    private final Runnable watchdog = new Runnable() {
        @Override public void run() {
            if (gatt == null || !linked || packet() != null) return;
            BluetoothDevice d = gatt.getDevice();
            if (d.getBondState() == BluetoothDevice.BOND_NONE && !bondTried) { pair(d); return; }
            status = "Controller connected but silent. Press its Home button.";
            subscribe();
        }
    };

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(final BluetoothGatt g, int s, final int state) {
            main.post(new Runnable() { @Override public void run() {
                if (g != gatt) return;
                if (state == BluetoothProfile.STATE_CONNECTED) {
                    linked = true;
                    stopScan();
                    status = "Connecting to the controller…";
                    g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH);
                    main.postDelayed(new Runnable() { @Override public void run() { if (g == gatt) g.discoverServices(); } }, 300);
                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    if (linked && packet == null) drops++;      // never got data: counts towards the re-pair hint
                    closeGatt();
                    again(800);
                }
            } });
        }

        @Override public void onServicesDiscovered(final BluetoothGatt g, int s) {
            main.post(new Runnable() { @Override public void run() { if (g == gatt) subscribe(); } });
        }

        @Override public void onDescriptorWrite(final BluetoothGatt g, BluetoothGattDescriptor d, final int s) {
            main.post(new Runnable() { @Override public void run() {
                if (g != gatt || s != BluetoothGatt.GATT_SUCCESS) return;
                main.removeCallbacks(readBattery);
                readBattery.run();
            } });
        }

        // Android 13 added versions that carry the value; older phones only call the ones without it.
        @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, int s) { read(c, c.getValue(), s); }
        @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] v, int s) { read(c, v, s); }
        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) { changed(g, c, c.getValue()); }
        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] v) { changed(g, c, v); }
    };

    /** Now and then, because the level only used to be read once per connection. */
    private final Runnable readBattery = new Runnable() {
        @Override public void run() {
            main.removeCallbacks(this);
            BluetoothGatt g = gatt;
            if (g == null || !linked) return;
            BluetoothGattService b = g.getService(BATTERY_SERVICE);
            BluetoothGattCharacteristic c = b == null ? null : b.getCharacteristic(BATTERY);
            if (c != null) g.readCharacteristic(c);
            main.postDelayed(this, 60000);
        }
    };

    private void read(BluetoothGattCharacteristic c, byte[] v, int s) {
        if (s == BluetoothGatt.GATT_SUCCESS && BATTERY.equals(c.getUuid()) && v != null && v.length > 0) battery = v[0] & 0xff;
    }

    private void changed(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] v) {
        if (g != gatt || !STATE.equals(c.getUuid())) return;
        ControllerPacket p = ControllerPacket.parse(v);
        if (p != null) { packet = p; packetAt = SystemClock.elapsedRealtime(); drops = 0; }
    }
}
