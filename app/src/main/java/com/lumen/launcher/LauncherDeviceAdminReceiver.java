package com.lumen.launcher;

import android.app.admin.DeviceAdminReceiver;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

/** Device-admin hook whose only policy is force-lock (instant screen off, strict idle). */
public class LauncherDeviceAdminReceiver extends DeviceAdminReceiver {

    static ComponentName component(Context c) {
        return new ComponentName(c, LauncherDeviceAdminReceiver.class);
    }

    static boolean isActive(Context c) {
        DevicePolicyManager dpm = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        return dpm.isAdminActive(component(c));
    }

    /** Locks the screen now. Returns false when admin rights have not been granted. */
    static boolean lockNow(Context c) {
        DevicePolicyManager dpm = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (!dpm.isAdminActive(component(c))) {
            return false;
        }
        dpm.lockNow();
        return true;
    }

    static Intent enableIntent(Context c) {
        Intent i = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
        i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component(c));
        i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Lets Lumen lock the screen instantly from Clarity Mode and Deep Purge.");
        return i;
    }

    @Override
    public void onEnabled(Context context, Intent intent) {
        Ui.toast(context, "Lumen screen lock enabled");
    }

    @Override
    public void onDisabled(Context context, Intent intent) {
        Ui.toast(context, "Lumen screen lock disabled");
    }
}
