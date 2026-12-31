package com.aether.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Quick Settings tile for Real-Time FPS HUD overlay.
 *
 * Service Architecture:
 * - 0ms instant UI update strictly from in-memory cache on onStartListening().
 * - ZERO file I/O or background scans on notification shade pulldown.
 * - Broadcast-driven state synchronization.
 */
public class FpsMeterTileService extends TileService {

    private boolean mActive = false;
    private boolean mReceiverRegistered = false;
    private int mLastRenderedState = -1;
    private Icon mIcon = null;

    private final BroadcastReceiver mStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent != null && "com.aether.fpsmeter.STATE_CHANGED".equals(intent.getAction())) {
                boolean running = intent.getBooleanExtra("isRunning", false);
                mActive = running;
                updateTileUI(running);
            }
        }
    };

    @Override
    public void onStartListening() {
        super.onStartListening();
        if (AetherIpcHelper.handleForeignKernelTile(this, R.string.tile_fps_name, R.drawable.ic_qs_fps, false)) {
            return;
        }
        AetherQsPreferencesActivity.sLastInteractedTile = FpsMeterTileService.class.getName();
        registerReceiverIfNeeded();
        // 0ms instant UI update strictly from in-memory cache — ZERO file I/O on panel open!
        mActive = AetherIpcHelper.isFpsMeterActive();
        updateTileUI(mActive);
    }

    @Override
    public void onStopListening() {
        unregisterReceiverIfNeeded();
        super.onStopListening();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (AetherIpcHelper.handleForeignKernelTile(this, R.string.tile_fps_name, R.drawable.ic_qs_fps, true)) {
            return;
        }
        AetherQsPreferencesActivity.sLastInteractedTile = FpsMeterTileService.class.getName();
        performClickAction();
    }

    private void performClickAction() {
        Tile tile = getQsTile();
        boolean currentlyActive = (tile != null)
                ? (tile.getState() == Tile.STATE_ACTIVE)
                : AetherIpcHelper.isFpsMeterActive();

        final boolean willRun = !currentlyActive;
        mActive = willRun;

        // Instant visual update (0ms UI latency)
        updateTileUI(willRun);

        // Async toggle service & broadcast
        AetherIpcHelper.toggleFpsMeter(this, willRun);
    }

    private void registerReceiverIfNeeded() {
        if (!mReceiverRegistered) {
            try {
                IntentFilter filter = new IntentFilter("com.aether.fpsmeter.STATE_CHANGED");
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    registerReceiver(mStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
                } else {
                    registerReceiver(mStateReceiver, filter);
                }
                mReceiverRegistered = true;
            } catch (Exception ignored) {}
        }
    }

    private void unregisterReceiverIfNeeded() {
        if (mReceiverRegistered) {
            try {
                unregisterReceiver(mStateReceiver);
            } catch (Exception ignored) {}
            mReceiverRegistered = false;
        }
    }

    private void updateTileUI(boolean active) {
        Tile tile = getQsTile();
        if (tile == null) return;

        int targetState = active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
        // DEDUPLICATION: If tile already shows targetState, do NOT spam updateTile() Binder IPC!
        if (mLastRenderedState == targetState && tile.getState() == targetState) {
            return;
        }
        mLastRenderedState = targetState;

        if (mIcon == null) {
            try { mIcon = Icon.createWithResource(this, R.drawable.ic_qs_fps); } catch (Exception ignored) {}
        }
        if (mIcon != null) {
            tile.setIcon(mIcon);
        }
        try { tile.setLabel(getString(R.string.tile_fps_name)); } catch (Exception ignored) {}
        tile.setState(targetState);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                tile.setSubtitle(getString(active ? R.string.tile_fps_running : R.string.tile_fps_stopped));
            } catch (Exception ignored) {}
        }

        tile.updateTile();
    }
}
