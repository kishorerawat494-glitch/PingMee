package com.pingmee.app.feature.family.alarm;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.pingmee.app.R;
import com.pingmee.app.feature.reminder.data.NativeCopy;

/** Lock-screen safe Family alarm. The platform notification is the fallback. */
public final class FamilyAlarmActivity extends Activity {
    private static final int INK = 0xfffbf8ff;
    private static final int MUTED = 0xffdbcde9;
    private Uri occurrence;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        show(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        show(intent);
    }

    @Override protected void onResume() {
        super.onResume();
        if (occurrence == null || !FamilyAlarmReceiver.validAlarm(this, occurrence)) finish();
    }

    private void show(Intent intent) {
        occurrence = intent == null ? null : intent.getData();
        if (!FamilyAlarmReceiver.validAlarm(this, occurrence)) {
            finish();
            return;
        }
        final Uri displayed = occurrence;
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xff3d2c63, 0xff251a3d, 0xff191329}));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        int width = getResources().getConfiguration().screenWidthDp;
        int horizontal = dp(Math.max(24, (width - 460) / 2));
        int vertical = dp(24);
        card.setPadding(horizontal, vertical, horizontal, vertical);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                var safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                card.setPadding(Math.max(horizontal, safe.left + dp(16)), vertical + safe.top,
                    Math.max(horizontal, safe.right + dp(16)), vertical + safe.bottom);
                return WindowInsets.CONSUMED;
            }
            card.setPadding(Math.max(horizontal, insets.getSystemWindowInsetLeft() + dp(16)),
                vertical + insets.getSystemWindowInsetTop(),
                Math.max(horizontal, insets.getSystemWindowInsetRight() + dp(16)),
                vertical + insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        scroll.addView(card, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));

        ImageView icon = new ImageView(this);
        icon.setImageResource(getApplicationInfo().icon);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(icon, new LinearLayout.LayoutParams(dp(66), dp(66)));

        // Never fetch or display private task fields on an activity that can outlive an unlock.
        TextView title = text("Family reminder due", 29, INK, R.font.pingmee_fraunces_title);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        card.addView(title, row(16));
        card.addView(text("Unlock and open PingMee for reminder details.", 15, MUTED,
            R.font.pingmee_jakarta_regular), row(9));
        Button done = button("Done", 0xffe5d1ff, 0xff2a1746, displayed, true);
        done.setEnabled(FamilyAlarmReceiver.canDone(this, displayed));
        if (!done.isEnabled()) done.setAlpha(.55f);
        card.addView(done, row(25));
        card.addView(button("Snooze 10 min", 0xff44335b, INK, displayed, false), row(8));
        setContentView(scroll);
        scroll.requestApplyInsets();
    }

    private TextView text(String label, int size, int ink, int font) {
        TextView text = new TextView(this);
        text.setText(NativeCopy.text(this, label));
        text.setTextColor(ink);
        text.setTextSize(size);
        text.setTypeface(getResources().getFont(font));
        text.setGravity(Gravity.CENTER);
        return text;
    }

    private Button button(String label, int surface, int ink, Uri displayed, boolean done) {
        Button button = new Button(this);
        button.setText(NativeCopy.text(this, label));
        button.setTextColor(ink);
        button.setTextSize(16);
        button.setTypeface(getResources().getFont(R.font.pingmee_jakarta_bold));
        button.setAllCaps(false);
        button.setMinimumHeight(dp(56));
        button.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(surface);
        shape.setCornerRadius(dp(14));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.argb(44, 255, 255, 255)),
            shape, null));
        button.setOnClickListener(v -> {
            if (isFinishing() || !displayed.equals(occurrence)) return;
            button.setEnabled(false);
            if (FamilyAlarmReceiver.act(this, displayed, done)
                || !FamilyAlarmReceiver.validAlarm(this, displayed)) {
                finish();
            } else {
                button.setEnabled(true);
                Toast.makeText(this, NativeCopy.text(this, "Could not save action. Try again."),
                    Toast.LENGTH_SHORT).show();
            }
        });
        return button;
    }

    private LinearLayout.LayoutParams row(int top) {
        LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        row.topMargin = dp(top);
        return row;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
