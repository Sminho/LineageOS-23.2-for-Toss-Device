package com.minho.navvol;

import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.IBinder;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.widget.TextView;

public class OverlayService extends Service {
    private WindowManager windowManager;
    private TextView leftButton;
    private TextView rightButton;

    @Override public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        leftButton = makeButton("−", 25, Gravity.BOTTOM | Gravity.LEFT);
        rightButton = makeButton("+", 24, Gravity.BOTTOM | Gravity.RIGHT);
    }

    private TextView makeButton(String label, int keycode, int gravity) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(30);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setTextColor(Color.WHITE);
        view.setGravity(Gravity.CENTER);
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.argb(110, 0, 0, 0));
        background.setCornerRadius(dp(18));
        view.setBackground(background);
        view.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                sendKey(keycode);
                return true;
            }
            return false;
        });

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                dp(64), dp(48),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = gravity;
        params.x = dp(4);
        params.y = 0;
        windowManager.addView(view, params);
        return view;
    }

    private void sendKey(int keycode) {
        new Thread(() -> {
            try {
                Process process = Runtime.getRuntime()
                        .exec(new String[]{"su", "-c", "input keyevent " + keycode});
                process.waitFor();
            } catch (Exception ignored) { }
        }).start();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override public void onDestroy() {
        try { if (leftButton != null) windowManager.removeView(leftButton); } catch (Exception ignored) { }
        try { if (rightButton != null) windowManager.removeView(rightButton); } catch (Exception ignored) { }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
