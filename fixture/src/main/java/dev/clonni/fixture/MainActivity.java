package dev.clonni.fixture;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class MainActivity extends Activity {
    private static final String KEY = "count";

    // Solo para verificar que Android registra la protección y el tipo del servicio clonado.
    public static final class Sync extends android.app.job.JobService {
        @Override public boolean onStartJob(android.app.job.JobParameters job) { return false; }
        @Override public boolean onStopJob(android.app.job.JobParameters job) { return false; }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SharedPreferences prefs = getSharedPreferences("counter", MODE_PRIVATE);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);

        TextView value = new TextView(this);
        value.setTextSize(32);
        value.setText("Contador: " + prefs.getInt(KEY, 0));
        layout.addView(value);

        Button increment = new Button(this);
        increment.setAllCaps(false);
        increment.setText("Incrementar");
        increment.setOnClickListener(view -> {
            int next = prefs.getInt(KEY, 0) + 1;
            // El orquestador puede detener la copia en cuanto vea el nuevo valor.
            if (prefs.edit().putInt(KEY, next).commit()) {
                value.setText("Contador: " + next);
            }
        });
        layout.addView(increment);
        setContentView(layout);
    }
}
