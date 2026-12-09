package com.minho.navvol;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.hardware.HardwareBuffer;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityWindowInfo;
import android.util.Log;
import android.widget.TextView;

import java.util.concurrent.Executors;

public class NavVolAccessibilityService extends AccessibilityService {
    private WindowManager windowManager;
    private AudioManager audioManager;
    private TextView leftButton;
    private TextView rightButton;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean screenshotInFlight;
    private long screenshotStartMs;
    private int screenshotRetries;
    private final Runnable colorUpdate = new Runnable() {
        @Override public void run() {
            if (updateNavBarVisibility()) {
                updateColorsFromScreenshot();
            }
            handler.postDelayed(this, 3000);
        }
    };

    @Override public void onServiceConnected() {
        super.onServiceConnected();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        leftButton = makeButton("−", AudioManager.ADJUST_LOWER, Gravity.BOTTOM | Gravity.LEFT);
        rightButton = makeButton("+", AudioManager.ADJUST_RAISE, Gravity.BOTTOM | Gravity.RIGHT);
        leftButton.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
        rightButton.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        handler.post(colorUpdate);
    }

    private TextView makeButton(String label, int direction, int gravity) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(26);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setTextColor(Color.WHITE);
        view.setGravity(Gravity.CENTER);
        view.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI);
                return true;
            }
            return false;
        });

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                dp(96), dp(48),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = gravity;
        params.x = dp(12);
        params.y = 0;
        windowManager.addView(view, params);
        return view;
    }

    private void updateColorsFromScreenshot() {
        long now = System.currentTimeMillis();
        if (screenshotInFlight && now - screenshotStartMs < 4000) return;
        screenshotInFlight = true;
        screenshotStartMs = now;
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY,
                    getMainExecutor(),
                    new TakeScreenshotCallback() {
                        @Override public void onSuccess(ScreenshotResult result) {
                            screenshotInFlight = false;
                            HardwareBuffer buffer = result.getHardwareBuffer();
                            try {
                                Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                                if (hardware == null) return;
                                Bitmap bitmap = hardware.copy(Bitmap.Config.ARGB_8888, false);
                                if (bitmap == null) return;
                                hardware.recycle();
                                int leftColor = averageLuminanceColor(bitmap, true);
                                int rightColor = averageLuminanceColor(bitmap, false);
                                handler.post(() -> {
                                    if (leftButton != null) leftButton.setTextColor(leftColor);
                                    if (rightButton != null) rightButton.setTextColor(rightColor);
                                });
                                screenshotRetries = 0;
                                bitmap.recycle();
                            } catch (Exception e) {
                                Log.w("NavVol", "screenshot sample failed", e);
                                scheduleRetry();
                            } finally {
                                buffer.close();
                            }
                        }

                        @Override public void onFailure(int errorCode) {
                            screenshotInFlight = false;
                            Log.w("NavVol", "screenshot failed code=" + errorCode);
                            scheduleRetry();
                        }
                    });
        } catch (Exception e) {
            screenshotInFlight = false;
        }
    }

    private int averageLuminanceColor(Bitmap bitmap, boolean leftSide) {
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int y = h - Math.max(1, h / 28);
        int x0 = leftSide ? 0 : (w * 3) / 4;
        int x1 = leftSide ? w / 4 : w;
        long sum = 0;
        int count = 0;
        for (int x = x0; x < x1; x += 8) {
            for (int yy = y; yy < h; yy += 8) {
                int pixel = bitmap.getPixel(x, yy);
                int r = Color.red(pixel);
                int g = Color.green(pixel);
                int b = Color.blue(pixel);
                sum += (2126L * r + 7152L * g + 722L * b) / 10000L;
                count++;
            }
        }
        double luminance = count == 0 ? 0 : (double) sum / count / 255.0;
        return luminance > 0.55 ? Color.BLACK : Color.WHITE;
    }

    private boolean updateNavBarVisibility() {
        boolean visible = false;
        try {
            int displayHeight = getResources().getDisplayMetrics().heightPixels;
            java.util.List<AccessibilityWindowInfo> windows = getWindows();
            Log.i("NavVol", "window count=" + windows.size());
            for (AccessibilityWindowInfo window : windows) {
                android.graphics.Rect bounds = new android.graphics.Rect();
                window.getBoundsInScreen(bounds);
                if (window.getType() != AccessibilityWindowInfo.TYPE_SYSTEM) {
                    continue;
                }
                Log.i("NavVol", "syswin bounds=" + bounds);
                if (window.getType() == AccessibilityWindowInfo.TYPE_SYSTEM
                        && bounds.bottom >= displayHeight - 5
                        && bounds.height() > 20 && bounds.height() <= 320
                        && bounds.top > displayHeight - 360) {
                    visible = true;
                    break;
                }
            }
        } catch (Exception e) {
            Log.w("NavVol", "visibility check failed", e);
            visible = true;
        }
        int value = visible ? android.view.View.VISIBLE : android.view.View.INVISIBLE;
        if (leftButton != null) leftButton.setVisibility(value);
        if (rightButton != null) rightButton.setVisibility(value);
        Log.i("NavVol", "navbar visible=" + visible);
        return visible;
    }

    private void scheduleRetry() {
        if (screenshotRetries < 4) {
            screenshotRetries++;
            handler.postDelayed(colorUpdate, 900);
        }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            handler.removeCallbacks(colorUpdate);
            handler.postDelayed(colorUpdate, 600);
        } else if (event.getEventType() == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            handler.removeCallbacks(colorUpdate);
            handler.postDelayed(colorUpdate, 300);
        }
    }

    @Override public void onInterrupt() {
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(colorUpdate);
        try { if (leftButton != null) windowManager.removeView(leftButton); } catch (Exception ignored) { }
        try { if (rightButton != null) windowManager.removeView(rightButton); } catch (Exception ignored) { }
        super.onDestroy();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
