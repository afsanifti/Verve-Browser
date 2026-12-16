// Copyright 2026 The Chromium Authors
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

package org.chromium.chrome.browser.verve;

import android.graphics.Bitmap;

import org.jni_zero.CalledByNative;
import org.jni_zero.NativeMethods;

import org.chromium.base.Callback;
import org.chromium.build.annotations.NullMarked;
import org.chromium.build.annotations.Nullable;
import org.chromium.content_public.browser.WebContents;

/**
 * Captures a downscaled compositor frame from a {@link WebContents} via
 * {@code RenderWidgetHostView::CopyFromSurface} for Verve adaptive theming.
 */
@NullMarked
public final class VerveSurfaceProbe {
    private VerveSurfaceProbe() {}

    /**
     * Asynchronously captures the current compositor surface of {@code webContents},
     * scaled to fit within {@code maxWidth} x {@code maxHeight}. Invokes {@code callback}
     * on the UI thread with the captured {@link Bitmap}, or {@code null} if unavailable.
     */
    public static void captureWebContents(
            @Nullable WebContents webContents,
            int maxWidth,
            int maxHeight,
            Callback<@Nullable Bitmap> callback) {
        if (webContents == null || webContents.isDestroyed()) {
            callback.onResult(null);
            return;
        }
        VerveSurfaceProbeJni.get().captureWebContents(webContents, maxWidth, maxHeight, callback);
    }

    @CalledByNative
    private static void onSurfaceCaptured(
            Callback<@Nullable Bitmap> callback, @Nullable Bitmap bitmap) {
        callback.onResult(bitmap);
    }

    @NativeMethods
    interface Natives {
        void captureWebContents(
                WebContents webContents,
                int maxWidth,
                int maxHeight,
                Callback<@Nullable Bitmap> callback);
    }
}
