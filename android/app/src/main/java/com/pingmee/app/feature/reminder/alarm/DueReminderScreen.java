package com.pingmee.app.feature.reminder.alarm;



import com.pingmee.app.feature.home.MainActivity;
import com.pingmee.app.feature.reminder.data.NativeCopy;
import com.pingmee.app.feature.reminder.data.ReminderStore;
import android.app.Dialog;
import android.app.PendingIntent;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.time.ZoneId;
import java.util.Locale;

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
            activity.runOnUiThread(() -> activity.showDueReminder(reminder));
        }
    }

    public static Dialog make(android.app.Activity activity, ReminderStore.Reminder reminder, boolean locked) {
        Dialog dialog = new Dialog(activity, android.R.style.Theme_Material_NoActionBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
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
        int baseTop = dp(activity, 36), baseBottom = dp(activity, 32);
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
                column.setPadding(left, top, right, bottom);
                return insets.consumeSystemWindowInsets();
            }
        });
        if (Build.VERSION.SDK_INT >= 28) column.setAccessibilityPaneTitle(NativeCopy.text(activity,"PingMee reminder"));
        scroll.addView(column, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ImageView bell = new ImageView(activity);
        bell.setImageResource(activity.getApplicationInfo().icon);
        bell.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        column.addView(bell, new LinearLayout.LayoutParams(dp(activity,72),dp(activity,72)));
        boolean event = !reminder.eventType.isEmpty();
        addText(column, NativeCopy.text(activity,event?"Event":"PingMee reminder"), 15, violet, true, 20);
        addText(column, locked?NativeCopy.text(activity,"Alarm"):reminder.title(), 29, white, true, 10);
        var schedule = ReminderAlertText.format(reminder.due(), ZoneId.systemDefault(),
            Locale.forLanguageTag(NativeCopy.language(activity)), android.text.format.DateFormat.is24HourFormat(activity));
        addText(column, schedule.time(), 25, white, true, 14);
        addText(column, schedule.date(), 15, muted, false, 3);

        if (!event) {
            addAction(column, NativeCopy.text(activity,"Done"), 0xffdac7ff, 0xff271340, 26,
                () -> act(activity, dialog, reminder, AlertEngine.DONE));
            addAction(column, NativeCopy.text(activity,"Snooze 10 min"), 0xff44335b, white, 8,
                () -> act(activity, dialog, reminder, AlertEngine.SNOOZE));
        }
        if(event||!AlarmMode.applies(activity,reminder))addAction(column, NativeCopy.text(activity,"Dismiss"), 0xff352648, white, event?26:8, dialog::dismiss);
        dialog.setContentView(scroll);
        scroll.requestApplyInsets();
        dialog.setCanceledOnTouchOutside(false);
        return dialog;
    }
    private static void act(android.app.Activity activity, Dialog dialog, ReminderStore.Reminder reminder, String action) {
        try {
            AlertEngine.intent(activity,action,reminder.id(),reminder.rev(),PendingIntent.FLAG_UPDATE_CURRENT).send();
        } catch (PendingIntent.CanceledException ignored) {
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
        if(bold)view.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        column.addView(view, row(c,top));
    }
    private static void addAction(LinearLayout column,String label,int fill,int color,int top,Runnable click) {
        Context c=column.getContext();
        Button button=new Button(c);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextColor(color);
        button.setTextSize(16);
        button.setMinHeight(dp(c,56));
        GradientDrawable background=new GradientDrawable();
        background.setColor(fill);
        background.setCornerRadius(dp(c,24));
        button.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(Color.argb(44,255,255,255)),background,null));
        button.setOnClickListener(v->{button.setEnabled(false);click.run();});
        column.addView(button,row(c,top));
    }
    private static LinearLayout.LayoutParams row(Context context,int top) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin=dp(context,top);
        return p;
    }
    private static int dp(Context context,int n) {return Math.round(n*context.getResources().getDisplayMetrics().density);}
}
