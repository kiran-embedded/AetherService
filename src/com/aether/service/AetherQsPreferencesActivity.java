package com.aether.service;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;

/**
 * AETHER - Quick Settings Preferences Dispatcher
 * Resolves android.service.quicksettings.action.QS_TILE_PREFERENCES
 * for Quick Settings tiles.
 */
public class AetherQsPreferencesActivity extends Activity {
    private static final String TAG = "AetherQsPref";
    public static volatile String sLastInteractedTile = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (!AetherIpcHelper.isAetherKernel()) {
            AetherIpcHelper.syncTileAvailability(this);
            try {
                android.widget.Toast.makeText(this, R.string.toast_aether_required,
                        android.widget.Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {}
            finish();
            return;
        }

        Intent intent = getIntent();
        ComponentName component = null;

        if (intent != null) {
            // 1. Android 13+ (API 33, 34, 35, 36/Android 17) typed unparceling
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                try {
                    component = intent.getParcelableExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName.class);
                } catch (Throwable t) {
                    Log.w(TAG, "Failed typed unparceling", t);
                }
            }

            // 2. Legacy Parcelable fallback
            if (component == null) {
                try {
                    Object obj = intent.getParcelableExtra(Intent.EXTRA_COMPONENT_NAME);
                    if (obj instanceof ComponentName) {
                        component = (ComponentName) obj;
                    }
                } catch (Throwable ignored) {}
            }

            // 3. String extra check
            if (component == null && intent.hasExtra("android.intent.extra.COMPONENT_NAME")) {
                try {
                    Object obj = intent.getParcelableExtra("android.intent.extra.COMPONENT_NAME");
                    if (obj instanceof ComponentName) {
                        component = (ComponentName) obj;
                    }
                } catch (Throwable ignored) {}
            }

            // 4. Flattened string format fallback
            if (component == null) {
                String str = intent.getStringExtra(Intent.EXTRA_COMPONENT_NAME);
                if (str == null) str = intent.getStringExtra("android.intent.extra.COMPONENT_NAME");
                if (str != null) {
                    component = ComponentName.unflattenFromString(str);
                }
            }

            // 5. Deep inspection of all extras in Bundle
            if (component == null && intent.getExtras() != null) {
                Bundle extras = intent.getExtras();
                extras.setClassLoader(getClassLoader());
                for (String key : extras.keySet()) {
                    Object val = extras.get(key);
                    if (val instanceof ComponentName) {
                        component = (ComponentName) val;
                        break;
                    }
                }
            }
        }

        // 6. Consult memory or persistent cache if SystemUI omits extras
        String targetClass = null;
        if (component != null) {
            targetClass = component.getClassName();
        } else if (sLastInteractedTile != null) {
            targetClass = sLastInteractedTile;
        } else {
            SharedPreferences prefs = AetherIpcHelper.getPrefs(this);
            if (prefs != null) {
                targetClass = prefs.getString("last_interacted_tile", null);
            }
        }

        // Finish gracefully for QS tiles
        finish();
    }
}
