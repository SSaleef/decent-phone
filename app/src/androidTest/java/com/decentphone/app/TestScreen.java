package com.decentphone.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.IOException;

/** Stands in for a video app: shows a sentence, or a photo of an astronaut. */
public class TestScreen extends Activity {
    @Override protected void onCreate(Bundle b) { super.onCreate(b); show(getIntent()); }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); show(i); }

    private void show(Intent i) {
        String text = i.getStringExtra("text");
        if (text != null) {
            TextView t = new TextView(this);
            t.setText(text);
            t.setTextSize(30);
            t.setPadding(40, 300, 40, 40);
            setContentView(t);
            return;
        }
        try {
            ImageView v = new ImageView(this);
            v.setImageBitmap(BitmapFactory.decodeStream(getAssets().open("face.png")));
            setContentView(v);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
