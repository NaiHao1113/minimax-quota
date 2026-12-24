package com.naihao.minimaxquota;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.Toast;

/** Imports data sent by the same-signature old-package bridge. */
public class MigrationImportActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String caller = getCallingPackage();
        if (caller == null) {
            ComponentName callingActivity = getCallingActivity();
            if (callingActivity != null) {
                caller = callingActivity.getPackageName();
            }
        }
        if (caller == null || !isTrustedCaller(caller)) {
            Toast.makeText(this, R.string.settings_migration_import_untrusted,
                    Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        String json = getIntent().getStringExtra(MigrationPrefs.EXTRA_PREFS_JSON);
        if (json == null || json.length() > MigrationPrefs.MAX_JSON_CHARS) {
            Toast.makeText(this, R.string.settings_migration_import_failed,
                    Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        SharedPreferences prefs = getSharedPreferences(QuotaService.PREFS, MODE_PRIVATE);
        if (!MigrationPrefs.importJson(prefs, json)) {
            Toast.makeText(this, R.string.settings_migration_import_failed,
                    Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        Toast.makeText(this, R.string.settings_migration_import_ok,
                Toast.LENGTH_SHORT).show();
        Intent main = new Intent(this, MainActivity.class);
        main.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(main);
        finish();
    }

    private boolean isTrustedCaller(String caller) {
        try {
            return getPackageManager().checkSignatures(getPackageName(), caller)
                    == PackageManager.SIGNATURE_MATCH;
        } catch (Exception e) {
            return false;
        }
    }
}
