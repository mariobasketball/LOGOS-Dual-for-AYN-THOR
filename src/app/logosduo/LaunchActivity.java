package app.logosduo;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Toast;

public class LaunchActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        // Bottom first, so the top screen ends up with the buttons and keyboard.
        if (!Hub.open(this, Hub.BOTTOM))
            Toast.makeText(this, "No second screen found, so only one is used.", Toast.LENGTH_LONG).show();
        Hub.open(this, Hub.TOP);
        finish();
    }
}
