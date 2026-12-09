package com.minho.navvol;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    private Button toggle;
    private boolean running;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        int pad = dp(24);
        page.setPadding(pad, pad, pad, pad);

        TextView title = text("하단 볼륨 버튼", 26, true);
        page.addView(title);
        TextView desc = text("화면 하단 내비게이션 바 양끝에 볼륨 버튼을 표시합니다.\n"
                + "아래 버튼으로 접근성 서비스를 켜 주세요.", 16, false);
        LinearLayout.LayoutParams descParams = new LinearLayout.LayoutParams(-1, -2);
        descParams.topMargin = dp(12);
        page.addView(desc, descParams);

        toggle = new Button(this);
        toggle.setText("접근성 설정 열기");
        toggle.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        LinearLayout.LayoutParams toggleParams = new LinearLayout.LayoutParams(-1, dp(56));
        toggleParams.topMargin = dp(20);
        page.addView(toggle, toggleParams);

        setContentView(page);
    }

    private TextView text(String value, int sizeSp, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(Color.BLACK);
        view.setGravity(Gravity.CENTER);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
