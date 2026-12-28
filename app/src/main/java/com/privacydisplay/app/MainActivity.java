package com.privacydisplay.app;

import android.Manifest;
import android.app.Activity;
import android.app.StatusBarManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final int REQ_NOTIF = 2001;

    private Prefs prefs;
    private PrivacyOverlayView previewOverlay;

    private LinearLayout permissionBanner;
    private LinearLayout statusBadge;
    private View statusDot;
    private TextView statusBadgeText;
    private Button btnToggle;

    private TextView presetLight, presetBalanced, presetMax;
    private TextView modeVignette, modeCurtain, modeKeyboard, modeLouvers, modeFull;
    private TextView tintBlack, tintNavy, tintWarm;

    private SeekBar seekDarkness, seekWidth, seekSoftness, seekKeyboard;
    private TextView tvDarknessValue, tvWidthValue, tvSoftnessValue, tvKeyboardValue;
    private LinearLayout rowWidth, rowSoftness, rowKeyboard;

    private Switch switchTilt, switchBubble, switchKeepTouch;
    private Button btnAddTile;

    private boolean bindingUi = false;

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateToggleStateUi();
            syncControlsFromPrefs();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        prefs = new Prefs(this);

        applyEdgeToEdgeInsets();
        bindViews();
        wireListeners();
        syncControlsFromPrefs();
        updatePermissionBanner();
        updateToggleStateUi();
        setupQuickTileButton();
    }

    private void applyEdgeToEdgeInsets() {
        View root = findViewById(R.id.rootContainer);
        if (root == null) return;
        final int baseStart = root.getPaddingStart();
        final int baseTop = root.getPaddingTop();
        final int baseEnd = root.getPaddingEnd();
        final int baseBottom = root.getPaddingBottom();

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, bottom, left, right;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.graphics.Insets sys = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars()
                                | android.view.WindowInsets.Type.displayCutout());
                top = sys.top;
                bottom = sys.bottom;
                left = sys.left;
                right = sys.right;
            } else {
                top = getLegacyTopInset(insets);
                bottom = getLegacyBottomInset(insets);
                left = getLegacyLeftInset(insets);
                right = getLegacyRightInset(insets);
            }
            v.setPadding(
                    baseStart + left,
                    baseTop + top,
                    baseEnd + right,
                    baseBottom + bottom
            );
            return insets;
        });
    }

    @SuppressWarnings("deprecation")
    private int getLegacyTopInset(android.view.WindowInsets insets) {
        return insets.getSystemWindowInsetTop();
    }

    @SuppressWarnings("deprecation")
    private int getLegacyBottomInset(android.view.WindowInsets insets) {
        return insets.getSystemWindowInsetBottom();
    }

    @SuppressWarnings("deprecation")
    private int getLegacyLeftInset(android.view.WindowInsets insets) {
        return insets.getSystemWindowInsetLeft();
    }

    @SuppressWarnings("deprecation")
    private int getLegacyRightInset(android.view.WindowInsets insets) {
        return insets.getSystemWindowInsetRight();
    }

    private void bindViews() {
        previewOverlay = findViewById(R.id.previewOverlay);
        permissionBanner = findViewById(R.id.permissionBanner);
        statusBadge = findViewById(R.id.statusBadge);
        statusDot = findViewById(R.id.statusDot);
        statusBadgeText = findViewById(R.id.statusBadgeText);
        btnToggle = findViewById(R.id.btnToggle);

        presetLight = findViewById(R.id.presetLight);
        presetBalanced = findViewById(R.id.presetBalanced);
        presetMax = findViewById(R.id.presetMax);

        modeVignette = findViewById(R.id.modeVignette);
        modeCurtain = findViewById(R.id.modeCurtain);
        modeKeyboard = findViewById(R.id.modeKeyboard);
        modeLouvers = findViewById(R.id.modeLouvers);
        modeFull = findViewById(R.id.modeFull);

        tintBlack = findViewById(R.id.tintBlack);
        tintNavy = findViewById(R.id.tintNavy);
        tintWarm = findViewById(R.id.tintWarm);

        seekDarkness = findViewById(R.id.seekDarkness);
        seekWidth = findViewById(R.id.seekWidth);
        seekSoftness = findViewById(R.id.seekSoftness);
        seekKeyboard = findViewById(R.id.seekKeyboard);

        tvDarknessValue = findViewById(R.id.tvDarknessValue);
        tvWidthValue = findViewById(R.id.tvWidthValue);
        tvSoftnessValue = findViewById(R.id.tvSoftnessValue);
        tvKeyboardValue = findViewById(R.id.tvKeyboardValue);

        rowWidth = findViewById(R.id.rowWidth);
        rowSoftness = findViewById(R.id.rowSoftness);
        rowKeyboard = findViewById(R.id.rowKeyboard);

        switchTilt = findViewById(R.id.switchTilt);
        switchBubble = findViewById(R.id.switchBubble);
        switchKeepTouch = findViewById(R.id.switchKeepTouch);
        btnAddTile = findViewById(R.id.btnAddTile);
    }

    private void wireListeners() {
        findViewById(R.id.btnGrantPermission).setOnClickListener(v -> requestOverlayPermission());

        btnToggle.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (!Settings.canDrawOverlays(this)) {
                requestOverlayPermission();
                return;
            }
            if (PrivacyService.isRunning()) {
                PrivacyService.stopOverlay(this);
            } else {
                maybeRequestNotificationPermission();
                PrivacyService.startOverlay(this);
            }
        });

        presetLight.setOnClickListener(v -> selectPreset(Prefs.PRESET_LIGHT));
        presetBalanced.setOnClickListener(v -> selectPreset(Prefs.PRESET_BALANCED));
        presetMax.setOnClickListener(v -> selectPreset(Prefs.PRESET_MAX));

        modeVignette.setOnClickListener(v -> selectMode(Prefs.MODE_VIGNETTE));
        modeCurtain.setOnClickListener(v -> selectMode(Prefs.MODE_CURTAIN));
        modeKeyboard.setOnClickListener(v -> selectMode(Prefs.MODE_KEYBOARD));
        modeLouvers.setOnClickListener(v -> selectMode(Prefs.MODE_LOUVERS));
        modeFull.setOnClickListener(v -> selectMode(Prefs.MODE_FULL));

        tintBlack.setOnClickListener(v -> selectTint(Prefs.TINT_BLACK));
        tintNavy.setOnClickListener(v -> selectTint(Prefs.TINT_NAVY));
        tintWarm.setOnClickListener(v -> selectTint(Prefs.TINT_WARM));

        SeekBar.OnSeekBarChangeListener sliderListener = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (bindingUi || !fromUser) return;
                if (seekBar == seekDarkness) {
                    int val = progress + 15; // 15..100
                    prefs.setDarkness(val);
                    tvDarknessValue.setText(val + "%");
                } else if (seekBar == seekWidth) {
                    int val = progress + 10; // 10..48
                    prefs.setSideWidth(val);
                    tvWidthValue.setText(val + "%");
                } else if (seekBar == seekSoftness) {
                    prefs.setSoftness(progress);
                    tvSoftnessValue.setText(progress + "%");
                } else if (seekBar == seekKeyboard) {
                    int val = progress + 20; // 20..55
                    prefs.setKeyboardPct(val);
                    tvKeyboardValue.setText(val + "%");
                }
                previewOverlay.applyPrefs(prefs);
                updatePresetHighlight();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        };

        seekDarkness.setOnSeekBarChangeListener(sliderListener);
        seekWidth.setOnSeekBarChangeListener(sliderListener);
        seekSoftness.setOnSeekBarChangeListener(sliderListener);
        seekKeyboard.setOnSeekBarChangeListener(sliderListener);

        switchTilt.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (bindingUi) return;
            prefs.setTiltEnabled(isChecked);
        });

        switchBubble.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (bindingUi) return;
            prefs.setBubbleEnabled(isChecked);
        });

        switchKeepTouch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (bindingUi) return;
            prefs.setKeepTouchSafe(isChecked);
        });
    }

    private void selectPreset(int preset) {
        prefs.applyPreset(preset);
        syncControlsFromPrefs();
        highlightPresetChip(preset);
    }

    private void selectMode(int mode) {
        prefs.setMode(mode);
        syncControlsFromPrefs();
    }

    private void selectTint(int tint) {
        prefs.setTint(tint);
        syncControlsFromPrefs();
    }

    private void syncControlsFromPrefs() {
        bindingUi = true;

        int d = prefs.getDarkness();
        int w = prefs.getSideWidth();
        int s = prefs.getSoftness();
        int kb = prefs.getKeyboardPct();
        int m = prefs.getMode();
        int t = prefs.getTint();

        seekDarkness.setProgress(d - 15);
        seekWidth.setProgress(w - 10);
        seekSoftness.setProgress(s);
        seekKeyboard.setProgress(kb - 20);

        tvDarknessValue.setText(d + "%");
        tvWidthValue.setText(w + "%");
        tvSoftnessValue.setText(s + "%");
        tvKeyboardValue.setText(kb + "%");

        rowKeyboard.setVisibility(m == Prefs.MODE_KEYBOARD ? View.VISIBLE : View.GONE);
        rowWidth.setVisibility(m == Prefs.MODE_FULL ? View.GONE : View.VISIBLE);
        rowSoftness.setVisibility(m == Prefs.MODE_FULL ? View.GONE : View.VISIBLE);

        modeVignette.setBackgroundResource(m == Prefs.MODE_VIGNETTE ? R.drawable.bg_chip_active : R.drawable.bg_chip_inactive);
        modeCurtain.setBackgroundResource(m == Prefs.MODE_CURTAIN ? R.drawable.bg_chip_active : R.drawable.bg_chip_inactive);
        modeKeyboard.setBackgroundResource(m == Prefs.MODE_KEYBOARD ? R.drawable.bg_chip_active : R.drawable.bg_chip_inactive);
        modeLouvers.setBackgroundResource(m == Prefs.MODE_LOUVERS ? R.drawable.bg_chip_active : R.drawable.bg_chip_inactive);
        modeFull.setBackgroundResource(m == Prefs.MODE_FULL ? R.drawable.bg_chip_active : R.drawable.bg_chip_inactive);

        tintBlack.setBackgroundResource(t == Prefs.TINT_BLACK ? R.drawable.bg_chip_active : R.drawable.bg_chip_inactive);
        tintNavy.setBackgroundResource(t == Prefs.TINT_NAVY ? R.drawable.bg_chip_active : R.drawable.bg_chip_inactive);
        tintWarm.setBackgroundResource(t == Prefs.TINT_WARM ? R.drawable.bg_chip_active : R.drawable.bg_chip_inactive);

        switchTilt.setChecked(prefs.isTiltEnabled());
        switchBubble.setChecked(prefs.isBubbleEnabled());
        switchKeepTouch.setChecked(prefs.isKeepTouchSafe());

        previewOverlay.applyPrefs(prefs);
        updatePresetHighlight();

        bindingUi = false;
    }

    private void updatePresetHighlight() {
        int m = prefs.getMode();
        int d = prefs.getDarkness();
        int w = prefs.getSideWidth();
        if (m == Prefs.MODE_VIGNETTE && d == 48 && w == 22) {
            highlightPresetChip(Prefs.PRESET_LIGHT);
        } else if (m == Prefs.MODE_VIGNETTE && d == 72 && w == 28) {
            highlightPresetChip(Prefs.PRESET_BALANCED);
        } else if (m == Prefs.MODE_KEYBOARD && d == 92 && w == 34) {
            highlightPresetChip(Prefs.PRESET_MAX);
        } else {
            highlightPresetChip(-1);
        }
    }

    private void highlightPresetChip(int preset) {
        presetLight.setBackgroundResource(preset == Prefs.PRESET_LIGHT ? R.drawable.bg_chip_active : R.drawable.bg_chip_inactive);
        presetBalanced.setBackgroundResource(preset == Prefs.PRESET_BALANCED ? R.drawable.bg_chip_active : R.drawable.bg_chip_inactive);
        presetMax.setBackgroundResource(preset == Prefs.PRESET_MAX ? R.drawable.bg_chip_active : R.drawable.bg_chip_inactive);
    }

    private void updateToggleStateUi() {
        boolean on = PrivacyService.isRunning();
        if (on) {
            btnToggle.setBackgroundResource(R.drawable.bg_btn_active);
            btnToggle.setText(R.string.btn_turn_off);
            statusBadge.setBackgroundResource(R.drawable.bg_chip_active);
            statusDot.setBackgroundResource(R.drawable.bg_dot_green);
            statusBadgeText.setText("مفعّل");
            statusBadgeText.setTextColor(getColor(R.color.accent_green));
        } else {
            btnToggle.setBackgroundResource(R.drawable.bg_btn_start);
            btnToggle.setText(R.string.btn_turn_on);
            statusBadge.setBackgroundResource(R.drawable.bg_chip_inactive);
            statusDot.setBackgroundResource(R.drawable.bg_dot_gray);
            statusBadgeText.setText("متوقف");
            statusBadgeText.setTextColor(getColor(R.color.text_secondary));
        }
    }

    private void updatePermissionBanner() {
        boolean granted = Settings.canDrawOverlays(this);
        permissionBanner.setVisibility(granted ? View.GONE : View.VISIBLE);
    }

    private void requestOverlayPermission() {
        Intent intent = new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName())
        );
        startActivity(intent);
        Toast.makeText(this, "فعّل خيار «السماح بالظهور فوق التطبيقات الأخرى»", Toast.LENGTH_LONG).show();
    }

    private void maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            }
        }
    }

    private void setupQuickTileButton() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            btnAddTile.setVisibility(View.VISIBLE);
            btnAddTile.setOnClickListener(v -> {
                StatusBarManager sbm = getSystemService(StatusBarManager.class);
                if (sbm == null) return;
                sbm.requestAddTileService(
                        new ComponentName(this, PrivacyTileService.class),
                        getString(R.string.tile_label),
                        Icon.createWithResource(this, R.drawable.ic_tile_privacy),
                        getMainExecutor(),
                        result -> {
                            if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                                Toast.makeText(this, "تمت الإضافة إلى اللوحة السريعة!", Toast.LENGTH_SHORT).show();
                            } else if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                                Toast.makeText(this, "الزر موجود بالفعل في اللوحة السريعة", Toast.LENGTH_SHORT).show();
                            }
                        }
                );
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updatePermissionBanner();
        updateToggleStateUi();
        IntentFilter filter = new IntentFilter(PrivacyService.ACTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stateReceiver, filter);
        }
    }

    @Override
    protected void onPause() {
        try {
            unregisterReceiver(stateReceiver);
        } catch (Throwable ignored) {
        }
        super.onPause();
    }
}
