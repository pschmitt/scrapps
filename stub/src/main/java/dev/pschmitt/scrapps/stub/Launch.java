package dev.pschmitt.scrapps.stub;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.Toast;

/** Hands the launch to Scrapps, which opens the remote app this stub stands for. */
public final class Launch extends Activity {
    private static final String ACTION = "dev.pschmitt.scrapps.OPEN_REMOTE_APP";
    private static final String TARGET_ACTIVITY = "dev.pschmitt.scrapps.AppShortcutActivity";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            Bundle meta = getPackageManager()
                    .getApplicationInfo(getPackageName(), PackageManager.GET_META_DATA)
                    .metaData;
            Intent intent = new Intent(ACTION)
                    .setClassName(meta.getString("scrapps.target"), TARGET_ACTIVITY)
                    .putExtra("dev.pschmitt.scrapps.DEVICE_ID", meta.getString("scrapps.device"))
                    .putExtra("dev.pschmitt.scrapps.APP", meta.getString("scrapps.app"))
                    .putExtra("dev.pschmitt.scrapps.NONCE", meta.getString("scrapps.nonce"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (PackageManager.NameNotFoundException | ActivityNotFoundException | NullPointerException e) {
            Toast.makeText(this, "Scrapps is not installed", Toast.LENGTH_LONG).show();
        }
        finish();
    }
}
