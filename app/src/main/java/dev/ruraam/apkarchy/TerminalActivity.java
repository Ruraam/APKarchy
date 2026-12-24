package dev.ruraam.apkarchy;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.IBinder;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public final class TerminalActivity extends Activity {
    private TextView status;
    private TextView output;
    private EditText input;
    private ScrollView scroll;
    private UmlService service;
    private boolean bound;

    private final UmlService.TerminalListener listener = new UmlService.TerminalListener() {
        @Override public void onTerminalData(String text) {
            runOnUiThread(() -> appendOutput(text));
        }

        @Override public void onTerminalStatus(String value) {
            runOnUiThread(() -> status.setText("Console guest : " + value));
        }
    };

    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((UmlService.LocalBinder) binder).getService();
            service.addTerminalListener(listener);
        }

        @Override public void onServiceDisconnected(ComponentName name) {
            service = null;
            status.setText("Console guest : service déconnecté");
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(20, 16, 20, 16);

        TextView title = new TextView(this);
        title.setText("APKarchy — console Arch Linux");
        title.setTextSize(20);
        root.addView(title);

        status = new TextView(this);
        status.setText("Console guest : connexion au service…");
        status.setTextSize(12);
        status.setPadding(0, 10, 0, 10);
        root.addView(status);

        output = new TextView(this);
        output.setTextSize(12);
        output.setTextIsSelectable(true);
        output.setTypeface(android.graphics.Typeface.MONOSPACE);
        output.setText("En attente du terminal UML tty1…\n");

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(output);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);

        input = new EditText(this);
        input.setSingleLine(true);
        input.setTextSize(14);
        input.setHint("Commande ou saisie guest");
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        controls.addView(input, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button send = new Button(this);
        send.setText("Envoyer");
        send.setOnClickListener(v -> sendLine());
        controls.addView(send);

        Button interrupt = new Button(this);
        interrupt.setText("Ctrl+C");
        interrupt.setOnClickListener(v -> sendInterrupt());
        controls.addView(interrupt);

        input.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendLine();
                return true;
            }
            return false;
        });

        root.addView(controls);
        setContentView(root);

        bound = bindService(new Intent(this, UmlService.class), connection, Context.BIND_AUTO_CREATE);
        if (!bound) status.setText("Console guest : impossible de joindre le service");
    }

    private void sendLine() {
        if (service == null) {
            Toast.makeText(this, "Service UML indisponible", Toast.LENGTH_SHORT).show();
            return;
        }
        String text = input.getText().toString();
        if (text.isEmpty()) return;
        if (service.sendTerminalInput(text + "\n")) {
            input.setText("");
        } else {
            Toast.makeText(this, "PTY guest non connecté. Vérifie que le guest est démarré.", Toast.LENGTH_SHORT).show();
        }
    }

    private void sendInterrupt() {
        if (service == null || !service.sendTerminalInterrupt()) {
            Toast.makeText(this, "PTY guest non connecté", Toast.LENGTH_SHORT).show();
        }
    }

    private void appendOutput(String text) {
        String current = output.getText().toString();
        String next = current + text.replace("\r\n", "\n");
        if (next.length() > 262144) next = next.substring(next.length() - 262144);
        output.setText(next);
        scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    @Override protected void onDestroy() {
        if (service != null) service.removeTerminalListener(listener);
        if (bound) unbindService(connection);
        service = null;
        super.onDestroy();
    }
}
