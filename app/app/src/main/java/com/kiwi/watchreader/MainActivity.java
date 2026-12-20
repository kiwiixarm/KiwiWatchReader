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
    private final StringBuilder reportText = new StringBuilder();
    private final ArrayDeque<BluetoothGattCharacteristic> readQueue = new ArrayDeque<>();
    private final ArrayDeque<BluetoothGattCharacteristic> notifyQueue = new ArrayDeque<>();
    private boolean scanning = false;
    private boolean operationPending = false;
    private boolean readingFinished = false;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private static final UUID CCCD =
        UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final UUID DEVICE_INFO =
        UUID.fromString("0000180A-0000-1000-8000-00805f9b34fb");
    private static final UUID BATTERY_SERVICE =
        UUID.fromString("0000180F-0000-1000-8000-00805f9b34fb");

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
        BluetoothManager manager = (BluetoothManager)getSystemService(BLUETOOTH_SERVICE);
        adapter = manager == null ? null : manager.getAdapter();
        setStatus(adapter == null ? "Bluetooth unavailable." :
            "Ready. Turn on your T800 Ultra and keep it nearby.");
        requestNeededPermissions();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(22, 22, 22, 30);
        page.setBackgroundColor(0xFFF3F6F8);
        scroll.addView(page);

        TextView title = new TextView(this);
        title.setText("KIWI WATCH READER 0.2");
        title.setTextSize(23); title.setTextColor(0xFF102027);
        title.setTypeface(null, 1); page.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("BLE diagnostics • LY736(D) / T800 Ultra");
        subtitle.setTextSize(14); subtitle.setTextColor(0xFF52636B);
        page.addView(subtitle);

        status = new TextView(this);
        status.setTextSize(14); status.setPadding(0, 16, 0, 12);
        page.addView(status);

        Button scan = new Button(this);
        scan.setText("SCAN FOR WATCH");
        scan.setOnClickListener(v -> startScan()); page.addView(scan);

        Button stop = new Button(this);
        stop.setText("STOP SCAN");
        stop.setOnClickListener(v -> stopScan()); page.addView(stop);

        Button export = new Button(this);
        export.setText("EXPORT DIAGNOSTIC REPORT");
        export.setOnClickListener(v -> exportReport()); page.addView(export);

        page.addView(sectionTitle("Nearby Bluetooth devices"));
        deviceList = new LinearLayout(this);
        deviceList.setOrientation(LinearLayout.VERTICAL); page.addView(deviceList);

        page.addView(sectionTitle("Watch information / GATT report"));
        report = new LinearLayout(this);
        report.setOrientation(LinearLayout.VERTICAL); page.addView(report);
        setContentView(scroll);
    }

    private TextView sectionTitle(String s) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(17); t.setTextColor(0xFF007F68);
        t.setTypeface(null, 1); t.setPadding(0, 20, 0, 8); return t;
    }

    private void setStatus(String s) { if (status != null) status.setText(s); }

    private void addReport(String s) {
        reportText.append(s).append('\n');
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(12); t.setTextColor(0xFF17252B);
        t.setPadding(0, 4, 0, 4); report.addView(t);
    }

    private boolean has(String p) {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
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
        if (!adapter.isEnabled()) { setStatus("Enable Bluetooth in Android settings."); return; }
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) { setStatus("BLE scanner unavailable."); return; }
        found.clear(); deviceList.removeAllViews();
        try {
            scanner.startScan(scanCallback); scanning = true;
            setStatus("Scanning for 15 seconds…");
            handler.postDelayed(this::stopScan, 15000);
        } catch (SecurityException e) { setStatus("Bluetooth permission error: " + e.getMessage()); }
    }

    private void stopScan() {
        if (scanner != null && scanning && permissionsOk()) {
            try { scanner.stopScan(scanCallback); } catch (Exception ignored) {}
        }
        scanning = false;
        if (status != null) setStatus("Scan finished. Select your T800 Ultra.");
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override public void onScanResult(int type, ScanResult result) {
            BluetoothDevice d = result.getDevice();
            String address, name;
            try { address = d.getAddress(); name = d.getName(); }
            catch (SecurityException e) { return; }
            if (name == null || name.trim().isEmpty())
                name = result.getScanRecord() == null ? "(unnamed device)" : result.getScanRecord().getDeviceName();
            final String shown = name == null || name.isEmpty() ? "(unnamed device)" : name;
            found.put(address, result);
            runOnUiThread(() -> showDevice(shown, address, result.getRssi(), result));
        }
        @Override public void onScanFailed(int code) {
            runOnUiThread(() -> setStatus("BLE scan failed. Error " + code));
        }
    };

    private void showDevice(String name, String address, int rssi, ScanResult result) {
        for (int i = 0; i < deviceList.getChildCount(); i++) {
            View v = deviceList.getChildAt(i);
            if (address.equals(v.getTag())) { deviceList.removeView(v); break; }
        }
        Button b = new Button(this);
        b.setTag(address);
        b.setText(name + "\n" + address + " • RSSI " + rssi + " dBm\nTAP TO CONNECT / INSPECT");
        b.setOnClickListener(v -> connect(address, result));
        deviceList.addView(b, 0);
    }

    private void connect(String address, ScanResult scanResult) {
        if (!permissionsOk()) { requestNeededPermissions(); return; }
        stopScan(); report.removeAllViews(); reportText.setLength(0);
        readQueue.clear(); notifyQueue.clear(); operationPending = false; readingFinished = false;
        addReport("KIWI WATCH READER 0.2");
        addReport("Connecting to " + address);
        if (scanResult != null && scanResult.getScanRecord() != null) {
            ScanRecord sr = scanResult.getScanRecord();
            addReport("Advertised name: " + sr.getDeviceName());
            addReport("Advertised services: " + sr.getServiceUuids());
            addReport("Manufacturer data: " + sr.getManufacturerSpecificData());
            addReport("Service data: " + sr.getServiceData());
            addReport("RSSI: " + scanResult.getRssi() + " dBm");
        }
        try {
            BluetoothDevice device = adapter.getRemoteDevice(address);
            if (gatt != null) { gatt.disconnect(); gatt.close(); gatt = null; }
            if (Build.VERSION.SDK_INT >= 23)
                gatt = device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE);
            else gatt = device.connectGatt(this, false, gattCallback);
        } catch (Exception e) { addReport("Connection error: " + e.getMessage()); }
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int code, int state) {
            runOnUiThread(() -> addReport("Connection: " +
                (state == BluetoothProfile.STATE_CONNECTED ? "CONNECTED" :
                 state == BluetoothProfile.STATE_DISCONNECTED ? "DISCONNECTED" : state) +
                " (GATT status " + code + ")"));
            if (state == BluetoothProfile.STATE_CONNECTED) {
                try { g.discoverServices(); } catch (SecurityException e) {
                    runOnUiThread(() -> addReport("Permission error discovering services."));
                }
            }
        }

        @Override public void onServicesDiscovered(BluetoothGatt g, int code) {
            runOnUiThread(() -> {
                addReport("Service discovery status: " + code);
                addReport("GATT services found: " + g.getServices().size());
                readQueue.clear(); notifyQueue.clear();

                for (BluetoothGattService service : g.getServices()) {
                    addReport("\nSERVICE " + service.getUuid() + " (" + serviceLabel(service.getUuid()) + ")");
                    for (BluetoothGattCharacteristic c : service.getCharacteristics()) {
                        int props = c.getProperties();
                        addReport("  CHARACTERISTIC " + c.getUuid() + " (" + characteristicLabel(c.getUuid()) + ")");
                        addReport("    properties: " + propertyNames(props));
                        for (BluetoothGattDescriptor d : c.getDescriptors())
                            addReport("    descriptor: " + d.getUuid());
                        if ((props & BluetoothGattCharacteristic.PROPERTY_READ) != 0)
                            readQueue.add(c);
                        if ((props & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 ||
                            (props & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0)
                            notifyQueue.add(c);
                    }
                }
                addReport("\nReading readable characteristics sequentially (one BLE request at a time) …");
                readNext(g);
            });
        }

        @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, int code) {
            byte[] value = c.getValue();
            runOnUiThread(() -> handleReadResult(g, c, value, code));
        }

        @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value, int code) {
            runOnUiThread(() -> handleReadResult(g, c, value, code));
        }

        @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int code) {
            runOnUiThread(() -> {
                addReport("Notification subscription " + d.getCharacteristic().getUuid() +
                    ": " + (code == BluetoothGatt.GATT_SUCCESS ? "enabled" : "failed (" + code + ")"));
                operationPending = false;
                subscribeNext(g);
            });
        }

        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            byte[] value = c.getValue();
            runOnUiThread(() -> addReport("LIVE NOTIFICATION " + c.getUuid() + ": " + formatValue(value)));
        }

        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
            runOnUiThread(() -> addReport("LIVE NOTIFICATION " + c.getUuid() + ": " + formatValue(value)));
        }
    };

    private void readNext(BluetoothGatt g) {
        if (operationPending) return;
        BluetoothGattCharacteristic c = readQueue.poll();
        if (c == null) {
            readingFinished = true;
            addReport("\nReadable characteristic scan complete.");
            addReport("Enabling supported notifications/indications …");
            subscribeNext(g);
            return;
        }
        try {
            operationPending = true;
            boolean started = g.readCharacteristic(c);
            addReport("READ REQUEST " + c.getUuid() + ": " + started);
            if (!started) {
                operationPending = false;
                handler.postDelayed(() -> readNext(g), 250);
            }
        } catch (SecurityException e) {
            operationPending = false;
            addReport("READ permission error for " + c.getUuid());
            handler.postDelayed(() -> readNext(g), 250);
        }
    }

    private void handleReadResult(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value, int code) {
        addReport("READ " + c.getUuid() + " (" + characteristicLabel(c.getUuid()) + ")" +
            " status=" + code + " value=" + formatValue(value));
        if (code == BluetoothGatt.GATT_SUCCESS) {
            String decoded = decodeKnownValue(c.getUuid(), value);
            if (decoded != null) addReport("  DECODED: " + decoded);
        }
        operationPending = false;
        handler.postDelayed(() -> readNext(g), 180);
    }

    private void subscribeNext(BluetoothGatt g) {
        if (operationPending) return;
        BluetoothGattCharacteristic c = notifyQueue.poll();
        if (c == null) {
            addReport("\nDiagnostic complete. This app has not sent proprietary commands or changed watch firmware.");
            setStatus("Connected. Diagnostic complete — export the report.");
            return;
        }
        BluetoothGattDescriptor d = c.getDescriptor(CCCD);
        if (d == null) {
            addReport("No CCCD descriptor for " + c.getUuid() + "; skipping subscription.");
            handler.postDelayed(() -> subscribeNext(g), 150);
            return;
        }
        try {
            boolean indicate = (c.getProperties() & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0 &&
                (c.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) == 0;
            byte[] value = indicate ? BluetoothGattDescriptor.ENABLE_INDICATION_VALUE :
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE;
            boolean local = g.setCharacteristicNotification(c, true);
            if (!local) {
                addReport("Could not enable local notification routing for " + c.getUuid());
                handler.postDelayed(() -> subscribeNext(g), 150);
                return;
            }
            operationPending = true;
            boolean started;
            if (Build.VERSION.SDK_INT >= 33)
                started = g.writeDescriptor(d, value) == BluetoothStatusCodes.SUCCESS;
            else {
                d.setValue(value);
                started = g.writeDescriptor(d);
            }
            if (!started) {
                operationPending = false;
                addReport("Could not write notification descriptor for " + c.getUuid());
                handler.postDelayed(() -> subscribeNext(g), 200);
            }
        } catch (Exception e) {
            operationPending = false;
            addReport("Subscription error for " + c.getUuid() + ": " + e.getMessage());
            handler.postDelayed(() -> subscribeNext(g), 200);
        }
    }

    private String serviceLabel(UUID u) {
        String s = u.toString().toLowerCase(Locale.US);
        if (s.startsWith("00001800-")) return "Generic Access";
        if (s.startsWith("00001801-")) return "Generic Attribute";
        if (s.startsWith("0000180a-")) return "Device Information";
        if (s.startsWith("0000180f-")) return "Battery Service";
        return "Vendor/custom or other service";
    }

    private String characteristicLabel(UUID u) {
        String s = u.toString().toLowerCase(Locale.US);
        if (s.startsWith("00002a00-")) return "Device Name";
        if (s.startsWith("00002a01-")) return "Appearance";
        if (s.startsWith("00002a19-")) return "Battery Level";
        if (s.startsWith("00002a24-")) return "Model Number";
        if (s.startsWith("00002a25-")) return "Serial Number";
        if (s.startsWith("00002a26-")) return "Firmware Revision";
        if (s.startsWith("00002a27-")) return "Hardware Revision";
        if (s.startsWith("00002a28-")) return "Software Revision";
        if (s.startsWith("00002a29-")) return "Manufacturer Name";
        if (s.startsWith("00002a23-")) return "System ID";
        if (s.startsWith("00002a2a-")) return "IEEE 11073 Regulatory Certification";
        return "Vendor/other characteristic";
    }

    private String decodeKnownValue(UUID u, byte[] b) {
        if (b == null || b.length == 0) return "(empty)";
        String s = u.toString().toLowerCase(Locale.US);
        if (s.startsWith("00002a19-") && b.length > 0)
            return (b[0] & 0xFF) + "% battery";
        if (s.startsWith("00002a00-") || s.startsWith("00002a24-") ||
            s.startsWith("00002a25-") || s.startsWith("00002a26-") ||
            s.startsWith("00002a27-") || s.startsWith("00002a28-") ||
            s.startsWith("00002a29-"))
            return new String(b, StandardCharsets.UTF_8).replace("\u0000", "").trim();
        return null;
    }

    private String propertyNames(int p) {
        ArrayList<String> n = new ArrayList<>();
        if ((p & 2) != 0) n.add("READ");
        if ((p & 4) != 0) n.add("WRITE_NO_RESPONSE");
        if ((p & 8) != 0) n.add("WRITE");
        if ((p & 16) != 0) n.add("NOTIFY");
        if ((p & 32) != 0) n.add("INDICATE");
        if ((p & 64) != 0) n.add("SIGNED_WRITE");
        if ((p & 128) != 0) n.add("EXTENDED");
        return n.isEmpty() ? "none" : n.toString();
    }

    private String formatValue(byte[] b) {
        if (b == null) return "(null)";
        StringBuilder hex = new StringBuilder();
        for (byte x : b) hex.append(String.format(Locale.US, "%02X ", x));
        String ascii = new String(b, StandardCharsets.UTF_8).replaceAll("[^\\x20-\\x7E]", ".");
        return "HEX[" + hex.toString().trim() + "] ASCII[" + ascii + "]";
    }

    private void exportReport() {
        if (reportText.length() == 0) {
            Toast.makeText(this, "No report yet. Connect to your watch first.", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "Kiwi Watch Reader 0.2 diagnostic report");
        send.putExtra(Intent.EXTRA_TEXT, reportText.toString());
        startActivity(Intent.createChooser(send, "Export watch diagnostic report"));
    }

    @Override protected void onDestroy() {
        stopScan();
        if (gatt != null) {
            try { gatt.disconnect(); gatt.close(); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }
}
