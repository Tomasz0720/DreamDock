package com.dreamdock;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.widget.Toast;

/**
 * Lets the headset start VR while the app is closed.
 *
 * The headset's tag names Google's VR app (com.google.vr.vrcore). When that app is missing, Android answers
 * the tag by opening the link market://details?id=com.google.vr.vrcore. If the user has turned on
 * "Start by itself" and chosen DreamDock for these links, that link arrives here. Every other store link is
 * passed on to the Play Store untouched.
 */
public final class StoreLinkActivity extends Activity {
    static final String VR_SERVICES = "com.google.vr.vrcore";
    static final Uri HEADSET_LINK = Uri.parse("market://details?id=" + VR_SERVICES);

    /** Set while the user is choosing the default app from the setup screen. */
    static long settingUpSince = -1;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Uri link = getIntent().getData();
        boolean store = Intent.ACTION_VIEW.equals(getIntent().getAction());
        if (store && (link == null || !link.isHierarchical() || !VR_SERVICES.equals(link.getQueryParameter("id")))) {
            passOn(link);
        } else if (settingUpSince >= 0 && SystemClock.elapsedRealtime() - settingUpSince < 60000) {
            settingUpSince = -1;
            Toast.makeText(this, "Done. DreamDock can now start from the headset.", Toast.LENGTH_LONG).show();
        } else {
            startActivity(new Intent(this, VrActivity.class).putExtra(VrActivity.FROM_HEADSET, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
        finish();
    }

    private void passOn(Uri link) {
        if (link == null) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, link).setPackage("com.android.vending"));
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?" + link.getEncodedQuery())));
            } catch (ActivityNotFoundException ignored) { }
        }
    }
}
