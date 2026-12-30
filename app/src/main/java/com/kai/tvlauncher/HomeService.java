package com.kai.tvlauncher;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;

/** Brings TV Launcher forward whenever Google TV's own home screen shows up. */
public class HomeService extends AccessibilityService {
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        CharSequence screen = event.getClassName();
        // Only the home screen, so Google TV's other screens keep working.
        if (screen != null && screen.toString().endsWith(".home.HomeActivity")) {
            startActivity(new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }

    @Override
    public void onInterrupt() {
    }
}
