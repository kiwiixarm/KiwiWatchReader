package com.kiwi.watchreader;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class MainActivity extends Activity {
    private BluetoothAdapter adapter;
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private LinearLayout deviceList, report;
    private TextView status;
    private final Map<String, ScanResult> found = new LinkedHashMap<>();
    private boolean scanning = false;
    private Handler handler = new Handler(Looper.getMainLooper());

    private static final UUID CLIENT_CONFIG =
        UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
        BluetoothManager manager = (BluetoothManager)getSystemService(BLUETOOTH_SERVICE);
        adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null) setStatus("This phone does not expose Bluetooth.");
        else setStatus("Ready. Turn on your watch and keep it nearby.");
        requestNeededPermissions();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(24, 24, 24, 32);
        page.setBackgroundColor(0xFFF3F6F8);
        scroll.addView(page);

        TextView title = new TextView(this);
        title.setText("KIWI WATCH READER");
        title.setTextSize(23); title.setTextColor(0xFF102027);
        title.setTypeface(null, 1);
        page.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("BLE diagnostic tool • LY736(D) / T800 Ultra");
        subtitle.setTextSize(14); subtitle.setTextColor(0xFF52636B);
        page.addView(subtitle);

        status = new TextView(this);
        status.setTextSize(14); status.setPadding(0, 18, 0, 14);
        page.addView(status);

        Button scan = new Button(this);
        scan.setText("SCAN FOR WATCH");
        scan.setOnClickListener(v -> startScan());
        page.addView(scan);

        Button stop = new Button(this);
        stop.setText("STOP SCAN");
        stop.setOnClickListener(v -> stopScan());
        page.addView(stop);

        TextView devicesTitle = sectionTitle("Nearby Bluetooth devices");
        page.addView(devicesTitle);
        deviceList = new LinearLayout(this);
        deviceList.setOrientation(LinearLayout.VERTICAL);
        page.addView(deviceList);

        page.addView(sectionTitle("Watch information / GATT report"));
        report = new LinearLayout(this);
        report.setOrientation(LinearLayout.VERTICAL);
        page.addView(report);
        setContentView(scroll);
    }

    private TextView sectionTitle(String s) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(17); t.setTextColor(0xFF007F68);
        t.setTypeface(null, 1); t.setPadding(0, 22, 0, 8);
        return t;
    }

    private void setStatus(String s) { if (status != null) status.setText(s); }
    private void addReport(String s) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(13); t.setTextColor(0xFF17252B);
        t.setPadding(0, 5, 0, 5);
        report.addView(t);
    }

    private boolean has(String permission) {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestNeededPermissions() {
        ArrayList<String> p = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            if (!has(Manifest.permission.BLUETOOTH_SCAN)) p.add(Manifest.permission.BLUETOOTH_SCAN);
            if (!has(Manifest.permission.BLUETOOTH_CONNECT)) p.add(Manifest.permission.BLUETOOTH_CONNECT);
        } else if (Build.VERSION.SDK_INT >= 23 && !has(Manifest.permission.ACCESS_FINE_LOCATION)) {
            p.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (!p.isEmpty()) requestPermissions(p.toArray(new String[0]), 10);
    }

    private boolean permissionsOk() {
        if (Build.VERSION.SDK_INT >= 31)
            return has(Manifest.permission.BLUETOOTH_SCAN) && has(Manifest.permission.BLUETOOTH_CONNECT);
        return Build.VERSION.SDK_INT < 23 || has(Manifest.permission.ACCESS_FINE_LOCATION);
    }

    private void startScan() {
        if (adapter == null) { setStatus("Bluetooth unavailable."); return; }
        if (!permissionsOk()) { requestNeededPermissions(); setStatus("Grant Bluetooth permissions, then scan again."); return; }
        if (!adapter.isEnabled()) { setStatus("Please enable Bluetooth in Android settings."); return; }
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) { setStatus("BLE scanner unavailable."); return; }
        found.clear(); deviceList.removeAllViews();
        try {
            scanner.startScan(scanCallback);
            scanning = true;
            setStatus("Scanning for 15 seconds…");
            handler.postDelayed(() -> stopScan(), 15000);
        } catch (SecurityException e) { setStatus("Bluetooth permission missing: " + e.getMessage()); }
    }

    private void stopScan() {
        if (scanner != null && scanning && permissionsOk()) {
            try { scanner.stopScan(scanCallback); } catch (Exception ignored) {}
        }
        scanning = false;
        setStatus("Scan finished. Select your T800 Ultra below.");
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override public void onScanResult(int callbackType, ScanResult result) {
            BluetoothDevice d = result.getDevice();
            String key;
            String name;
            try { key = d.getAddress(); name = d.getName(); }
            catch (SecurityException e) { return; }
            if (name == null || name.trim().isEmpty()) name = result.getScanRecord() == null ? "(unnamed device)" :
                result.getScanRecord().getDeviceName();
            final String displayName = (name == null || name.isEmpty()) ? "(unnamed device)" : name;
            found.put(key, result);
            runOnUiThread(() -> showDevice(displayName, key, result.getRssi()));
        }
        @Override public void onScanFailed(int errorCode) {
            runOnUiThread(() -> setStatus("BLE scan failed. Error code: " + errorCode));
        }
    };

    private void showDevice(String name, String address, int rssi) {
        // Replace existing row for the same address.
        for (int i = 0; i < deviceList.getChildCount(); i++) {
            View v = deviceList.getChildAt(i);
            if (address.equals(v.getTag())) { deviceList.removeView(v); break; }
        }
        Button b = new Button(this);
        b.setTag(address);
        b.setText(name + "\n" + address + "   •   RSSI " + rssi + " dBm\nTAP TO CONNECT / INSPECT");
        b.setOnClickListener(v -> connect(address));
        deviceList.addView(b, 0);
    }

    private void connect(String address) {
        if (!permissionsOk()) { requestNeededPermissions(); return; }
        stopScan();
        report.removeAllViews();
        addReport("Connecting to " + address + " …");
        try {
            BluetoothDevice device = adapter.getRemoteDevice(address);
            if (gatt != null) { gatt.disconnect(); gatt.close(); gatt = null; }
            if (Build.VERSION.SDK_INT >= 23)
                gatt = device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE);
            else gatt = device.connectGatt(this, false, gattCallback);
        } catch (Exception e) { addReport("Connection error: " + e.getMessage()); }
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int statusCode, int newState) {
            runOnUiThread(() -> addReport("Connection state: " +
                (newState == BluetoothProfile.STATE_CONNECTED ? "CONNECTED" :
                 newState == BluetoothProfile.STATE_DISCONNECTED ? "DISCONNECTED" : newState) +
                " (status " + statusCode + ")"));
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                try { g.discoverServices(); } catch (SecurityException e) {
                    runOnUiThread(() -> addReport("Permission error discovering services."));
                }
            }
        }

        @Override public void onServicesDiscovered(BluetoothGatt g, int statusCode) {
            runOnUiThread(() -> {
                addReport("Service discovery status: " + statusCode);
                addReport("GATT services found: " + g.getServices().size());
                for (BluetoothGattService service : g.getServices()) {
                    addReport("\nSERVICE " + service.getUuid() + "  type=" + service.getType());
                    for (BluetoothGattCharacteristic c : service.getCharacteristics()) {
                        int props = c.getProperties();
                        addReport("  CHARACTERISTIC " + c.getUuid());
                        addReport("    properties: " + propertyNames(props));
                        if ((props & BluetoothGattCharacteristic.PROPERTY_READ) != 0) {
                            boolean started = false;
                            try { started = g.readCharacteristic(c); } catch (SecurityException ignored) {}
                            addReport("    read requested: " + started);
                        }
                        for (BluetoothGattDescriptor desc : c.getDescriptors())
                            addReport("    descriptor: " + desc.getUuid());
                    }
                }
                addReport("\nNote: UUIDs/properties are reported even when values are not readable.");
            });
        }

        @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, int statusCode) {
            byte[] value = c.getValue();
            final String line = "READ " + c.getUuid() + " status=" + statusCode +
                " value=" + formatValue(value);
            runOnUiThread(() -> addReport(line));
        }

        @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value, int statusCode) {
            final String line = "READ " + c.getUuid() + " status=" + statusCode +
                " value=" + formatValue(value);
            runOnUiThread(() -> addReport(line));
        }

        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            final String line = "NOTIFY " + c.getUuid() + " value=" + formatValue(c.getValue());
            runOnUiThread(() -> addReport(line));
        }

        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
            final String line = "NOTIFY " + c.getUuid() + " value=" + formatValue(value);
            runOnUiThread(() -> addReport(line));
        }
    };

    private String propertyNames(int p) {
        ArrayList<String> n = new ArrayList<>();
        if ((p & 2) != 0) n.add("READ");
        if ((p & 4) != 0) n.add("WRITE_NO_RESPONSE");
        if ((p & 8) != 0) n.add("WRITE");
        if ((p & 16) != 0) n.add("NOTIFY");
        if ((p & 32) != 0) n.add("INDICATE");
        if ((p & 64) != 0) n.add("SIGNED_WRITE");
        if ((p & 128) != 0) n.add("EXTENDED");
        return n.isEmpty() ? "none/unknown" : n.toString();
    }

    private String formatValue(byte[] b) {
        if (b == null) return "(null)";
        StringBuilder hex = new StringBuilder();
        for (byte x : b) hex.append(String.format(Locale.US, "%02X ", x));
        String ascii = new String(b, StandardCharsets.UTF_8).replaceAll("[^\\x20-\\x7E]", ".");
        return "HEX[" + hex.toString().trim() + "] ASCII[" + ascii + "]";
    }

    @Override protected void onDestroy() {
        stopScan();
        if (gatt != null) { try { gatt.close(); } catch (Exception ignored) {} }
        super.onDestroy();
    }
}
