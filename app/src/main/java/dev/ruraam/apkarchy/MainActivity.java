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
        title.setText("APKarchy — UML Android");
        title.setTextSize(22);
        root.addView(title);

        status = new TextView(this);
        status.setTextSize(14);
        status.setPadding(0, 24, 0, 24);
        root.addView(status);

        Button start = new Button(this);
        start.setText("Démarrer le guest UML");
        start.setOnClickListener(v -> {
            Intent intent = new Intent(this, UmlService.class).setAction(UmlService.ACTION_START);
            startForegroundService(intent);
            refreshStatus();
        });
        root.addView(start);

        Button stop = new Button(this);
        stop.setText("Arrêter UML");
        stop.setOnClickListener(v -> {
            Intent intent = new Intent(this, UmlService.class).setAction(UmlService.ACTION_STOP);
            startService(intent);
            refreshStatus();
        });
        root.addView(stop);

        Button logs = new Button(this);
        logs.setText("Afficher le journal");
        logs.setOnClickListener(v -> {
            File log = new File(getFilesDir(), "logs/uml.log");
            status.setText(log.isFile() ? readLogTail(log) : "Aucun journal UML.");
        });
        root.addView(logs);

        setContentView(root);
        refreshStatus();
    }

    @Override protected void onResume() { super.onResume(); refreshStatus(); }

    private void refreshStatus() {
        File nativeDir = new File(getApplicationInfo().nativeLibraryDir);
        File kernel = new File(nativeDir, "libuml.so");
        File stub = new File(nativeDir, "libumlstub.so");
        String state = getSharedPreferences("uml-runtime", MODE_PRIVATE).getString("state", "stopped");
        status.setText(
                "ABI : " + android.os.Build.SUPPORTED_ABIS[0] + "\n" +
                "Noyau UML : " + (kernel.canExecute() ? "présent" : "absent") + "\n" +
                "Stub UML : " + (stub.canExecute() ? "présent" : "absent") + "\n" +
                "État : " + state + "\n" +
                "Données privées : " + getFilesDir().getAbsolutePath() + "\n" +
                "Système guest : Btrfs uniquement"
        );
    }

    private static String readLogTail(File file) {
        try {
            byte[] bytes = java.nio.file.Files.readAllBytes(file.toPath());
            int start = Math.max(0, bytes.length - 12000);
            return new String(bytes, start, bytes.length - start, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "Lecture du journal impossible : " + e;
        }
    }
}
