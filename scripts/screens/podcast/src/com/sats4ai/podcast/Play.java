package com.sats4ai.podcast;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.IBinder;

/** A podcast that does not exist, for the pictures: a media session with a title and a cover, and no sound. */
public class Play extends Service {
    private MediaSession session;

    @Override public int onStartCommand(Intent i, int flags, int id) {
        Bitmap cover = BitmapFactory.decodeResource(getResources(), R.drawable.cover);
        session = new MediaSession(this, "podcast");
        session.setMetadata(new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "Your map app talks too much")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "The Sats4AI Podcast")
            .putBitmap(MediaMetadata.METADATA_KEY_ART, cover)
            .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 42 * 60_000L)
            .build());
        session.setPlaybackState(new PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO)
            .setState(PlaybackState.STATE_PLAYING, 12 * 60_000L, 1f).build());
        session.setActive(true);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("play", "Playing", NotificationManager.IMPORTANCE_LOW));
        startForeground(1, new Notification.Builder(this, "play").setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("The Sats4AI Podcast").setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken())).build());
        return START_STICKY;
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
