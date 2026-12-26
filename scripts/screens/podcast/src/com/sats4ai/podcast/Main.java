package com.sats4ai.podcast;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Starts the sample player and leaves. */
public class Main extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        startForegroundService(new Intent(this, Play.class));
        finish();
    }
}
