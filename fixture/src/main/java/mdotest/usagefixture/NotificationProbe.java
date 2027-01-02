package mdotest.usagefixture;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Synthetic heads-up notification for the emulator, not part of MDO Usage. */
public final class NotificationProbe extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        if("mdotest.usagefixture.CANCEL_BANNER".equals(i.getAction())){nm.cancel(180);return;}
        if(!"mdotest.usagefixture.SHOW_BANNER".equals(i.getAction()))return;
        NotificationChannel channel=new NotificationChannel("fixture_heads_up","Synthetic test banner",NotificationManager.IMPORTANCE_HIGH);
        nm.createNotificationChannel(channel);
        PendingIntent open=PendingIntent.getActivity(c,0,new Intent(c,FixtureActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(180,new Notification.Builder(c,"fixture_heads_up").setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Synthetic system notification").setContentText("Test banner: takes precedence over the floating counter.")
            .setContentIntent(open).setCategory(Notification.CATEGORY_MESSAGE).setPriority(Notification.PRIORITY_HIGH)
            .setAutoCancel(true).build());
    }
}
