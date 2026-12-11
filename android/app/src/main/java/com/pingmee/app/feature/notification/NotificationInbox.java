package com.pingmee.app.feature.notification;

import android.app.NotificationManager;
import android.content.Context;
import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.family.alarm.FamilyAlarmReceiver;
import com.pingmee.app.feature.reminder.data.ReminderStore;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Current app-owned notifications only; no listener, system history, permissions or writes. */
public final class NotificationInbox {
    private NotificationInbox() {}
    public record Item(String key, String title, long postedAt, boolean family) {}
    /** Null means the snapshot could not be obtained for the caller's current session. */
    public static List<Item> read(Context context, String owner, String binding) {
        Context app = context.getApplicationContext();
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        if (manager == null || owner == null || owner.isEmpty()) return null;
        AuthGateway auth = new AuthGateway(app);
        try (ReminderStore store = new ReminderStore(app, owner, binding)) {
            if (!auth.localActionCurrent(owner, binding)) return null;
            ArrayList<Item> items = new ArrayList<>();
            for (var posted : manager.getActiveNotifications()) {
                if (!app.getPackageName().equals(posted.getPackageName()) || posted.getId() != 1) continue;
                String tag = posted.getTag();
                if (tag == null) continue;
                String title;
                boolean family = !tag.startsWith("reminder-");
                if (family) {
                    title = FamilyAlarmReceiver.inboxTitle(app, tag, owner, posted.getNotification());
                } else {
                    long id;
                    try { id = Long.parseLong(tag.substring("reminder-".length())); }
                    catch (NumberFormatException invalid) { continue; }
                    if (id <= 0 || !tag.equals("reminder-" + id)) continue;
                    var reminder = store.get(id);
                    title = reminder == null ? null : reminder.title();
                }
                if (title != null) items.add(new Item(posted.getKey(), title, posted.getPostTime(), family));
            }
            items.sort(Comparator.comparingLong(Item::postedAt).reversed().thenComparing(Item::key));
            return auth.localActionCurrent(owner, binding) ? java.util.Collections.unmodifiableList(items) : null;
        } catch (RuntimeException unavailable) {
            return null;
        } finally {
            auth.close();
        }
    }
}
