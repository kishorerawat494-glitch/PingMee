package com.pingmee.app.feature.reminder.alarm;



import com.pingmee.app.feature.home.MainActivity;
import com.pingmee.app.feature.reminder.data.NativeCopy;
import com.pingmee.app.feature.reminder.data.ReminderStore;
import android.app.Dialog;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.content.Context;
import android.graphics.Color;
import com.pingmee.app.R;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.time.ZoneId;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DueReminderScreen {
    private static WeakReference<MainActivity> visible = new WeakReference<>(null);
    public static void resumed(MainActivity activity) { visible = new WeakReference<>(activity); }
    public static void paused(MainActivity activity) {
        if (visible.get() == activity) visible.clear();
        activity.closeDueReminder();
    }
    public static void delivered(Context context, ReminderStore.Reminder reminder) {
        MainActivity activity = visible.get();
        if (activity != null && activity.getApplicationContext() == context.getApplicationContext()) {
            activity.runOnUiThread(() -> {
                if (visible.get() == activity && !activity.isFinishing() && !activity.isDestroyed())
                    activity.showDueReminder(reminder);
            });
        }
    }

    public static Dialog make(android.app.Activity activity, ReminderStore.Reminder reminder, boolean privateWindow) {
        Dialog dialog = new Dialog(activity, android.R.style.Theme_Material_NoActionBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        KeyguardManager keyguard = activity.getSystemService(KeyguardManager.class);
        boolean locked = AlarmDeliveryPolicy.redactTitle(privateWindow, keyguard != null,
            keyguard == null || keyguard.isKeyguardLocked(), keyguard == null || keyguard.isDeviceLocked());
        int violet = 0xffc9aaff, white = 0xfffbf8ff, muted = 0xffd5c8e4;
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xff211633);
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER);
        int baseH = dp(activity, 28);
        int widthDp = activity.getResources().getConfiguration().screenWidthDp;
        if (widthDp > 520) baseH = dp(activity, (widthDp - 464) / 2);
        int heightDp = activity.getResources().getConfiguration().screenHeightDp;
        boolean shortScreen = heightDp < 540;
        int baseTop = dp(activity, shortScreen ? 12 : 36), baseBottom = dp(activity, shortScreen ? 12 : 32);
        final AtomicBoolean actionDispatched = new AtomicBoolean(false);
        column.setPadding(baseH, baseTop, baseH, baseBottom);
        final int padH = baseH;
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = baseTop, bottom = baseBottom, left = padH, right = padH;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                    android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout()
                    | android.view.WindowInsets.Type.ime());
                top += bars.top; bottom += bars.bottom;
                left = Math.max(left, bars.left + dp(activity, 16));
                right = Math.max(right, bars.right + dp(activity, 16));
                column.setPadding(left, top, right, bottom);
                return android.view.WindowInsets.CONSUMED;
            } else {
                top += insets.getSystemWindowInsetTop();
                bottom += insets.getSystemWindowInsetBottom();
                left = Math.max(left, insets.getSystemWindowInsetLeft() + dp(activity, 16));
                right = Math.max(right, insets.getSystemWindowInsetRight() + dp(activity, 16));
                if (Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
                    android.view.DisplayCutout cutout = insets.getDisplayCutout();
                    top = Math.max(top, baseTop + cutout.getSafeInsetTop());
                    bottom = Math.max(bottom, baseBottom + cutout.getSafeInsetBottom());
                    left = Math.max(left, cutout.getSafeInsetLeft() + dp(activity, 16));
                    right = Math.max(right, cutout.getSafeInsetRight() + dp(activity, 16));
                }
                column.setPadding(left, top, right, bottom);
                return insets.consumeSystemWindowInsets();
            }
        });
        if (Build.VERSION.SDK_INT >= 28) column.setAccessibilityPaneTitle(NativeCopy.text(activity,"PingMee reminder"));
        scroll.addView(column, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        boolean event = !reminder.eventType.isEmpty();
        var schedule = ReminderAlertText.format(reminder.due(), ZoneId.systemDefault(),
            Locale.forLanguageTag(NativeCopy.language(activity)), android.text.format.DateFormat.is24HourFormat(activity));
        addText(column, schedule.time(), shortScreen ? 32 : 40, white, true, 0);
        addText(column, NativeCopy.text(activity,!locked && event?"Event":"PingMee reminder"), 16, violet, true, 6);

        ImageView bell = new ImageView(activity);
        bell.setImageResource(activity.getApplicationInfo().icon);
        bell.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int iconSize = shortScreen ? 60 : 92;
        LinearLayout.LayoutParams iconRow = new LinearLayout.LayoutParams(dp(activity,iconSize),dp(activity,iconSize));
        iconRow.topMargin = dp(activity,shortScreen ? 12 : 28);
        column.addView(bell, iconRow);
        addText(column, locked?NativeCopy.text(activity,"Alarm"):reminder.title(), 27, white, true, shortScreen ? 12 : 24);
        addText(column, schedule.date(), 16, muted, false, 6);
        // Recurrence is user information; never expose it in a redacted window.
        if (!locked) {
            String recurrence = recurrenceLabel(reminder.repeat);
            if (recurrence != null) addText(column, NativeCopy.text(activity, recurrence), 14, muted, false, 6);
        }

        if (!event) {
            boolean compact = widthDp < 350 || activity.getResources().getConfiguration().fontScale > 1.15f;
            if (compact) {
                addAction(column, NativeCopy.text(activity,"Done"), 0xffdac7ff, 0xff271340, 28,
                    () -> act(activity, dialog, reminder, AlertEngine.DONE, actionDispatched));
                addAction(column, NativeCopy.text(activity,"Snooze 10 min"), 0xff44335b, white, 10,
                    () -> act(activity, dialog, reminder, AlertEngine.SNOOZE, actionDispatched));
            } else {
                LinearLayout actions = new LinearLayout(activity);
                actions.setOrientation(LinearLayout.HORIZONTAL);
                actions.setGravity(Gravity.CENTER);
                Button snooze = actionButton(activity, NativeCopy.text(activity,"Snooze 10 min"), 0xff44335b, white,
                    () -> act(activity, dialog, reminder, AlertEngine.SNOOZE, actionDispatched));
                Button done = actionButton(activity, NativeCopy.text(activity,"Done"), 0xffdac7ff, 0xff271340,
                    () -> act(activity, dialog, reminder, AlertEngine.DONE, actionDispatched));
                LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                left.setMarginEnd(dp(activity,10));
                actions.addView(snooze,left);
                actions.addView(done,new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT,1f));
                column.addView(actions,row(activity,32));
            }
        }
        if(event||!AlarmMode.applies(activity,reminder))addAction(column, NativeCopy.text(activity,"Dismiss"), 0xff352648, white, event?26:8, () -> {
            if (dialog.isShowing() && actionDispatched.compareAndSet(false, true)) dialog.dismiss();
        });
        dialog.setContentView(scroll);
        scroll.post(scroll::requestApplyInsets);
        dialog.setCanceledOnTouchOutside(false);
        return dialog;
    }
    private static String recurrenceLabel(String repeat) {
        if (repeat == null) return null;
        return switch (repeat.toLowerCase(Locale.ROOT)) {
            case "daily" -> "Daily";
            case "weekly" -> "Weekly";
            case "monthly" -> "Monthly";
            case "yearly" -> "Yearly";
            case "weekdays" -> "Weekdays";
            default -> null;
        };
    }
    private static void act(android.app.Activity activity, Dialog dialog, ReminderStore.Reminder reminder, String action, AtomicBoolean actionDispatched) {
        if (!dialog.isShowing() || activity.isFinishing() || activity.isDestroyed() || !actionDispatched.compareAndSet(false, true)) return;
        try(ReminderStore store=new ReminderStore(activity)){
            var active=store.get(reminder.id());
            if(active==null||!active.owner.equals(reminder.owner)||active.rev()!=reminder.rev()){dialog.dismiss();return;}
            AlertEngine.intent(activity,action,reminder.id(),reminder.rev(),PendingIntent.FLAG_UPDATE_CURRENT).send();
        } catch (PendingIntent.CanceledException | RuntimeException ignored) {
            // The standard notification remains available if this action is no longer current.
        }
        dialog.dismiss();
    }
    private static void addText(LinearLayout column,String label,int size,int color,boolean bold,int top) {
        Context c=column.getContext();
        TextView view=new TextView(c);
        view.setText(label);
        view.setGravity(Gravity.CENTER);
        view.setTextColor(color);
        view.setTextSize(size);
        view.setTypeface(c.getResources().getFont(size >= 26 ? R.font.pingmee_fraunces_title :
            bold ? R.font.pingmee_jakarta_bold : R.font.pingmee_jakarta_regular));
        column.addView(view, row(c,top));
    }
    private static void addAction(LinearLayout column,String label,int fill,int color,int top,Runnable click) {
        Context c=column.getContext();
        column.addView(actionButton(c,label,fill,color,click),row(c,top));
    }
    private static Button actionButton(Context c,String label,int fill,int color,Runnable click) {
        Button button=new Button(c);
        button.setTypeface(c.getResources().getFont(R.font.pingmee_jakarta_bold));
        button.setAllCaps(false);
        button.setText(label);
        button.setTextColor(color);
        button.setTextSize(16);
        button.setMinHeight(dp(c,58));
        button.setMinimumHeight(dp(c,58));
        button.setSingleLine(false);
        button.setPadding(dp(c,12),dp(c,10),dp(c,12),dp(c,10));
        GradientDrawable background=new GradientDrawable();
        background.setColor(fill);
        background.setCornerRadius(dp(c,24));
        button.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(Color.argb(44,255,255,255)),background,null));
        button.setOnClickListener(v->{button.setEnabled(false);click.run();});
        return button;
    }
    private static LinearLayout.LayoutParams row(Context context,int top) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin=dp(context,top);
        return p;
    }
    private static int dp(Context context,int n) {return Math.round(n*context.getResources().getDisplayMetrics().density);}
}
