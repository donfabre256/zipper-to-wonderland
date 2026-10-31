package app.zipper.lock;

import android.app.*;
import android.content.*;
import android.graphics.PixelFormat;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.webkit.WebView;
import android.widget.*;

public class LockScreenService extends Service {
    private WindowManager windows;
    private LinearLayout overlay;
    private WebView web;
    private boolean registered;
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) hide();
            if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) show();
        }
    };
    @Override public void onCreate() {
        super.onCreate();
        windows = (WindowManager) getSystemService(WINDOW_SERVICE);
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("zipper", "Zipper overlay", NotificationManager.IMPORTANCE_LOW));
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if ((intent != null && "STOP".equals(intent.getAction())) || !Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY; }
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, LockScreenService.class).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification = new Notification.Builder(this, "zipper")
            .setSmallIcon(android.R.drawable.ic_lock_lock).setContentTitle("Zipper overlay enabled")
            .setContentText("Decorative overlay · Android security stays active")
            .setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder(null, "Stop", stop).build()).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, notification);
        if (!registered) {
            IntentFilter filter = new IntentFilter(); filter.addAction(Intent.ACTION_SCREEN_ON); filter.addAction(Intent.ACTION_SCREEN_OFF);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(screen, filter, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(screen, filter);
            registered = true;
        }
        return START_NOT_STICKY;
    }
    private void show() {
        if (overlay != null || !Settings.canDrawOverlays(this)) return;
        overlay = new LinearLayout(this); overlay.setOrientation(LinearLayout.VERTICAL);
        Button dismiss = new Button(this); dismiss.setText("Dismiss zipper overlay"); dismiss.setOnClickListener(v -> hide()); overlay.addView(dismiss);
        web = new WebView(this); MainActivity.configure(web);
        overlay.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        try { windows.addView(overlay, params); web.loadUrl(BuildConfig.APP_URL); } catch (RuntimeException e) { hide(); stopSelf(); }
    }
    private void hide() {
        if (overlay != null) {
            if (overlay.isAttachedToWindow()) windows.removeView(overlay);
            if (web != null) web.destroy();
            web = null; overlay = null;
        }
    }
    @Override public void onDestroy() { hide(); if (registered) unregisterReceiver(screen); super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}
