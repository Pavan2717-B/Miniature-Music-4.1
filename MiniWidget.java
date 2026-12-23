package com.miniaturemusic.v2;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

public class MiniWidget extends AppWidgetProvider {
    static RemoteViews base(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.mini_widget);
        Intent open = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        PendingIntent p = PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE);
        int[] ids = { R.id.w_root, R.id.w_prev, R.id.w_play, R.id.w_next };
        for (int id : ids) v.setOnClickPendingIntent(id, p);
        return v;
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        m.updateAppWidget(ids, base(c));
    }
}
