package net.edvhabeth.homelightscreensaver;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    public static final String PREFS = "homelight_screensaver";
    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_KEEP_AWAKE = "keep_awake";
    public static final String KEY_TIMEOUT_SECONDS = "timeout_seconds";
    public static final String KEY_BOOT = "boot_start";

    private SharedPreferences prefs;
    private Switch enabledSwitch;
    private Switch keepAwakeSwitch;
    private Switch bootSwitch;
    private Spinner timeoutSpinner;
    private TextView permissionStatus;
    private boolean updatingUi;

    private final int[] timeoutValues = {15, 30, 60, 120, 300};
    private final String[] timeoutLabels = {"15 Sekunden", "30 Sekunden", "60 Sekunden", "2 Minuten", "5 Minuten"};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(28), dp(24), dp(24));
        root.setBackgroundColor(Color.rgb(245, 245, 245));

        TextView title = new TextView(this);
        title.setText("HomeLight Screensaver");
        title.setTextSize(28);
        title.setTextColor(Color.rgb(25, 25, 25));
        title.setGravity(Gravity.START);
        root.addView(title, matchWrap(0, dp(10)));

        TextView info = new TextView(this);
        info.setText("Schwarzer Bildschirmschoner mit langsam wandernder Uhr. Der erste Touch weckt nur auf und wird nicht an die App darunter weitergegeben.");
        info.setTextSize(16);
        info.setTextColor(Color.DKGRAY);
        root.addView(info, matchWrap(0, dp(18)));

        permissionStatus = new TextView(this);
        permissionStatus.setTextSize(15);
        root.addView(permissionStatus, matchWrap(0, dp(8)));

        Button permissionButton = new Button(this);
        permissionButton.setText("Overlay-Berechtigung erteilen");
        permissionButton.setOnClickListener(v -> requestOverlayPermission());
        root.addView(permissionButton, matchWrap(0, dp(18)));

        enabledSwitch = new Switch(this);
        enabledSwitch.setText("Screensaver aktiv");
        enabledSwitch.setTextSize(18);
        root.addView(enabledSwitch, matchWrap(0, dp(12)));

        keepAwakeSwitch = new Switch(this);
        keepAwakeSwitch.setText("Bildschirm wach halten");
        keepAwakeSwitch.setTextSize(18);
        root.addView(keepAwakeSwitch, matchWrap(0, dp(12)));

        bootSwitch = new Switch(this);
        bootSwitch.setText("Nach Neustart automatisch starten");
        bootSwitch.setTextSize(18);
        root.addView(bootSwitch, matchWrap(0, dp(18)));

        TextView timeoutTitle = new TextView(this);
        timeoutTitle.setText("Screensaver nach letzter Touch-Eingabe:");
        timeoutTitle.setTextSize(16);
        timeoutTitle.setTextColor(Color.DKGRAY);
        root.addView(timeoutTitle, matchWrap(0, dp(6)));

        timeoutSpinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, timeoutLabels);
        timeoutSpinner.setAdapter(adapter);
        root.addView(timeoutSpinner, matchWrap(0, dp(18)));

        Button testButton = new Button(this);
        testButton.setText("Screensaver jetzt testen");
        testButton.setOnClickListener(v -> testScreensaver());
        root.addView(testButton, matchWrap(0, dp(8)));

        Button stopButton = new Button(this);
        stopButton.setText("Dienst komplett ausschalten");
        stopButton.setOnClickListener(v -> {
            prefs.edit().putBoolean(KEY_ENABLED, false).apply();
            enabledSwitch.setChecked(false);
            Intent i = new Intent(this, OverlayService.class).setAction(OverlayService.ACTION_STOP);
            startService(i);
            Toast.makeText(this, "Screensaver ausgeschaltet", Toast.LENGTH_SHORT).show();
        });
        root.addView(stopButton, matchWrap(0, dp(14)));

        TextView note = new TextView(this);
        note.setText("Testversion 0.1.1 • Standard: 60 Sekunden");
        note.setTextSize(13);
        note.setTextColor(Color.GRAY);
        root.addView(note, matchWrap(0, 0));

        setContentView(root);
        bindListeners();
        loadUiFromPrefs();
    }

    private void bindListeners() {
        enabledSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingUi) return;
            prefs.edit().putBoolean(KEY_ENABLED, isChecked).apply();
            if (isChecked) {
                if (!Settings.canDrawOverlays(this)) {
                    requestOverlayPermission();
                } else {
                    startOverlayService(null);
                }
            } else {
                Intent i = new Intent(this, OverlayService.class).setAction(OverlayService.ACTION_STOP);
                startService(i);
            }
        });

        keepAwakeSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingUi) return;
            prefs.edit().putBoolean(KEY_KEEP_AWAKE, isChecked).apply();
            refreshService();
        });

        bootSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingUi) return;
            prefs.edit().putBoolean(KEY_BOOT, isChecked).apply();
        });

        timeoutSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if (updatingUi) return;
                prefs.edit().putInt(KEY_TIMEOUT_SECONDS, timeoutValues[position]).apply();
                refreshService();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
    }

    private void loadUiFromPrefs() {
        updatingUi = true;
        enabledSwitch.setChecked(prefs.getBoolean(KEY_ENABLED, false));
        keepAwakeSwitch.setChecked(prefs.getBoolean(KEY_KEEP_AWAKE, false));
        bootSwitch.setChecked(prefs.getBoolean(KEY_BOOT, false));
        int timeout = prefs.getInt(KEY_TIMEOUT_SECONDS, 60);
        int selected = 2;
        for (int i = 0; i < timeoutValues.length; i++) if (timeoutValues[i] == timeout) selected = i;
        timeoutSpinner.setSelection(selected);
        updatingUi = false;
        updatePermissionStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updatePermissionStatus();
        if (prefs != null && prefs.getBoolean(KEY_ENABLED, false) && Settings.canDrawOverlays(this)) {
            startOverlayService(null);
        }
    }

    private void updatePermissionStatus() {
        if (permissionStatus == null) return;
        boolean ok = Settings.canDrawOverlays(this);
        permissionStatus.setText(ok ? "✓ Overlay-Berechtigung ist erteilt" : "⚠ Overlay-Berechtigung fehlt noch");
        permissionStatus.setTextColor(ok ? Color.rgb(20, 120, 55) : Color.rgb(180, 75, 0));
    }

    private void requestOverlayPermission() {
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
        }
    }

    private void testScreensaver() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Bitte zuerst die Overlay-Berechtigung erteilen", Toast.LENGTH_LONG).show();
            requestOverlayPermission();
            return;
        }
        if (!prefs.getBoolean(KEY_ENABLED, false)) {
            updatingUi = true;
            enabledSwitch.setChecked(true);
            updatingUi = false;
            prefs.edit().putBoolean(KEY_ENABLED, true).apply();
        }
        startOverlayService(OverlayService.ACTION_TEST);
    }

    private void refreshService() {
        if (prefs.getBoolean(KEY_ENABLED, false) && Settings.canDrawOverlays(this)) {
            startOverlayService(OverlayService.ACTION_REFRESH);
        }
    }

    private void startOverlayService(String action) {
        Intent i = new Intent(this, OverlayService.class);
        if (action != null) i.setAction(action);
        startForegroundService(i);
    }

    private LinearLayout.LayoutParams matchWrap(int top, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, top, 0, bottom);
        return p;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
