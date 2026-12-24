package dev.ruraam.apkarchy;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;

public final class MainActivity extends Activity {
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(32, 32, 32, 32);

        TextView title = new TextView(this);
        title.setText("APKarchy — UML bootstrap");
        title.setTextSize(22);
        root.addView(title);

        status = new TextView(this);
        status.setTextSize(14);
        status.setPadding(0, 24, 0, 24);
        root.addView(status);

        Button start = new Button(this);
        start.setText("Démarrer le guest UML");
        start.setOnClickListener(v -> {
            Intent intent = new Intent(this, UmlService.class)
                    .setAction(UmlService.ACTION_START);
            startForegroundService(intent);
            refreshStatus();
        });
        root.addView(start);

        Button stop = new Button(this);
        stop.setText("Arrêter UML");
        stop.setOnClickListener(v -> {
            Intent intent = new Intent(this, UmlService.class)
                    .setAction(UmlService.ACTION_STOP);
            startService(intent);
        });
        root.addView(stop);

        setContentView(root);
        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private void refreshStatus() {
        File nativeDir = new File(getApplicationInfo().nativeLibraryDir);
        File kernel = new File(nativeDir, "libuml.so");
        File stub = new File(nativeDir, "libumlstub.so");
        File guest = new File(getFilesDir(), "guest/rootfs.btrfs");
        status.setText(
                "ABI: " + android.os.Build.SUPPORTED_ABIS[0] + "\n" +
                "UML kernel: " + (kernel.isFile() ? "présent" : "absent") + "\n" +
                "UML stub: " + (stub.isFile() ? "présent" : "absent") + "\n" +
                "Guest Btrfs: " + (guest.isFile() ? "fichier présent — superbloc à vérifier" : "absent") + "\n\n" +
                "Aucun fallback ext4/PRoot n'est prévu."
        );
    }
}
