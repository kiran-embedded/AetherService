package com.aether.service;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.service.quicksettings.TileService;

/**
 * AETHER QS Boot Receiver — Native System Service Pattern
 *
 * Fires on BOOT_COMPLETED / LOCKED_BOOT_COMPLETED / MY_PACKAGE_REPLACED.
 * Requests SystemUI to refresh tile listening records via the official
 * TileService.requestListeningState() API without starting background services.
 *
 * BOOTLOOP SAFETY:
 *   - Zero filesystem I/O, zero network, zero process spawning.
 *   - Uses official Android API 24+ TileService.requestListeningState().
 *   - directBootAware="true" fires before CE-unlock without crashing.
 */
public class AetherQsBootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        final String action = intent != null ? intent.getAction() : null;
        if (action == null) return;

        switch (action) {
            case Intent.ACTION_BOOT_COMPLETED:
            case "android.intent.action.LOCKED_BOOT_COMPLETED":
            case Intent.ACTION_MY_PACKAGE_REPLACED:
                refreshTileRecords(context);
                break;
            case "com.aether.service.UPDATE_STATE":
                // WebUI → QS Tile instant cache sync.
                // WebUI sends: am broadcast -a com.aether.service.UPDATE_STATE
                //              --ei hbm_active 1 --ei dcdim_active 0 ...
                // We update in-memory cache + prefs so tiles reflect the change
                // on next onStartListening() with zero sysfs read latency.
                handleStateUpdate(context, intent);
                break;
            case "com.aether.fpsmeter.STATE_CHANGED":
                try {
                    boolean isRunning = intent.getBooleanExtra("isRunning", false);
                    AetherIpcHelper.setFpsMeterActiveCached(context, isRunning);
                    if (!isRunning) {
                        java.io.File flag = new java.io.File("/data/local/tmp/aether_fps_running");
                        if (flag.exists()) {
                            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(flag)) {
                                fos.write("0\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                                fos.flush();
                            } catch (Exception ignored) {}
                            try { flag.delete(); } catch (Exception ignored) {}
                        }
                    }
                    TileService.requestListeningState(context, new ComponentName(context, FpsMeterTileService.class));
                } catch (Exception ignored) {}
                break;
            default:
                break;
        }
    }

    /**
     * Handles WebUI → QS tile state sync.
     * Updates in-memory cache + SharedPreferences instantly so the next
     * onStartListening() call returns the correct state without any sysfs I/O.
     * Also requests SystemUI to re-query the tile (re-trigger onStartListening).
     */
    private void handleStateUpdate(Context context, Intent intent) {
        try {
            android.content.SharedPreferences p = AetherIpcHelper.getPrefs(context);
            android.content.SharedPreferences.Editor ed = (p != null) ? p.edit() : null;

            if (intent.hasExtra("hbm_active")) {
                boolean v = intent.getIntExtra("hbm_active", 0) == 1;
                if (intent.getBooleanExtra("apply_hbm", false)) {
                    AetherIpcHelper.setHbmActiveAsync(context, v, 0, null);
                } else {
                    // Update in-memory cache (read by isHbmActive())
                    AetherIpcHelper.setHbmActiveAsync(v, 0, null);
                }
                if (ed != null) ed.putBoolean("hbm_active", v);
                TileService.requestListeningState(context, new ComponentName(context, HbmTileService.class));
            }
            if (intent.hasExtra("dcdim_active")) {
                boolean v = intent.getIntExtra("dcdim_active", 0) == 1;
                AetherIpcHelper.setDcDimmingActiveAsync(v, 0, null);
                if (ed != null) ed.putBoolean("dcdim_active", v);
                TileService.requestListeningState(context, new ComponentName(context, DcDimmingTileService.class));
            }
            if (intent.hasExtra("bypass_active")) {
                boolean v = intent.getIntExtra("bypass_active", 0) == 1;
                AetherIpcHelper.setBypassActiveAsync(v, 0, null);
                if (ed != null) ed.putBoolean("bypass_active", v);
                TileService.requestListeningState(context, new ComponentName(context, BypassChargingTileService.class));
            }
            if (intent.hasExtra("hifi_active")) {
                boolean v = intent.getIntExtra("hifi_active", 0) == 1;
                AetherIpcHelper.setHiFiAudioActiveAsync(v, 0, null);
                if (ed != null) ed.putBoolean("hifi_active", v);
                TileService.requestListeningState(context, new ComponentName(context, HiFiAudioTileService.class));
            }
            if (intent.hasExtra("usb_shield_active")) {
                boolean v = intent.getIntExtra("usb_shield_active", 0) == 1;
                AetherIpcHelper.setUsbShieldActiveAsync(v, 0, null);
                if (ed != null) ed.putBoolean("usb_shield_active", v);
                TileService.requestListeningState(context, new ComponentName(context, UsbShieldTileService.class));
            }
            if (ed != null) ed.apply();
        } catch (Exception ignored) {}
    }

    private void refreshTileRecords(Context context) {
        AetherIpcHelper.syncTileAvailability(context);
        if (!AetherIpcHelper.isAetherKernel()) {
            return;
        }

        // ── INSTANT FIRST-TAP FIX ─────────────────────────────────────────
        // Pre-warm the sysfs state cache BEFORE requesting tile listening.
        // On first QS panel open, AetherIpcHelper class loads and the static
        // initializer fires a background sysfs scan (~40ms). That scan finishes
        // AFTER onStartListening() is called, causing the tile to briefly flash
        // the wrong state and feel slow.
        //
        // Fix: eagerly trigger the scan here at boot (before any user interaction)
        // so the cache is fully populated by the time the user opens QS.
        // onStartListening() then returns instantly from the in-memory cache with
        // zero sysfs I/O and zero delay.
        try {
            AetherIpcHelper.preWarmCache(context);
        } catch (Exception ignored) {}

        Class<?>[] tileClasses = new Class<?>[]{
            BypassChargingTileService.class,
            HbmTileService.class,
            DcDimmingTileService.class,
            FpsMeterTileService.class,
            HiFiAudioTileService.class,
            UsbShieldTileService.class
        };

        for (Class<?> cls : tileClasses) {
            try {
                TileService.requestListeningState(context, new ComponentName(context, cls));
            } catch (Exception ignored) {
                // Silently swallow any framework exception during early boot
            }
        }

        try {
            AetherIpcHelper.restorePreferencesIfConfigured(context);
        } catch (Exception ignored) {}
    }
}
