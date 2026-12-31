package com.aether.service;

import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Quick Settings tile for AMOLED anti-flicker (DC Dimming).
 *
 * Service Architecture:
 * - 0ms instant UI update strictly from in-memory cache on onStartListening().
 * - ZERO file I/O or background scans on notification shade pulldown.
 * - Hardware write coalescing on tap.
 */
public class DcDimmingTileService extends TileService {

    private long mCurrentRequestId = 0;
    private boolean mActive = false;
    private int mLastRenderedState = -1;
    private Icon mIcon = null;

    @Override
    public void onStartListening() {
        super.onStartListening();
        if (AetherIpcHelper.handleForeignKernelTile(this, R.string.tile_dcdim_name, R.drawable.ic_qs_dcdim, false)) {
            return;
        }
        AetherQsPreferencesActivity.sLastInteractedTile = DcDimmingTileService.class.getName();
        // 0ms instant UI update strictly from in-memory cache — ZERO file I/O on panel open!
        mActive = AetherIpcHelper.isDcDimmingActive();
        updateTileUI(mActive);
    }

    @Override
    public void onClick() {
        super.onClick();
        if (AetherIpcHelper.handleForeignKernelTile(this, R.string.tile_dcdim_name, R.drawable.ic_qs_dcdim, true)) {
            return;
        }
        performClickAction();
    }

    private void performClickAction() {
        AetherQsPreferencesActivity.sLastInteractedTile = DcDimmingTileService.class.getName();

        // Stable instantaneous alternation on repeat taps without relying on asynchronous Binder tile.getState()
        final boolean willBeActive = !mActive;
        mActive = willBeActive;

        // Instant visual update (0ms UI latency)
        updateTileUI(willBeActive);

        // High-priority non-blocking kernel write
        final long reqId = ++mCurrentRequestId;
        AetherIpcHelper.setDcDimmingActiveAsync(this, willBeActive, reqId, null);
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
            try { mIcon = Icon.createWithResource(this, R.drawable.ic_qs_dcdim); } catch (Exception ignored) {}
        }
        if (mIcon != null) {
            tile.setIcon(mIcon);
        }
        try { tile.setLabel(getString(R.string.tile_dcdim_name)); } catch (Exception ignored) {}
        tile.setState(targetState);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                tile.setSubtitle(getString(active ? R.string.tile_dcdim_active : R.string.tile_dcdim_inactive));
            } catch (Exception ignored) {}
        }

        tile.updateTile();
    }
}
