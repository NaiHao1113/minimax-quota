package com.naihao.minimaxquota;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 所有可编辑配置集中在这里；主页只保留仪表盘和操作入口。 */
public class SettingsActivity extends Activity {
    private static final int MIGRATION_REQUEST_CODE = 1001;
    private SharedPreferences prefs;
    private EditText etKey;
    private EditText etCustomMessage;
    private EditText etRikkaUrl;
    private EditText etRikkaPassword;
    private Spinner spInterval;
    private Spinner spRikkaInterval;
    private Button btnTest;
    private TextView tvTestResult;
    private CheckBox cbRikkaEnabled;
    private boolean testInFlight;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ExecutorService executor;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        prefs = getSharedPreferences(QuotaService.PREFS, MODE_PRIVATE);
        executor = Executors.newSingleThreadExecutor();

        findViewById(R.id.btnSettingsBack).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        btnTest = findViewById(R.id.btnTest);
        tvTestResult = findViewById(R.id.tvTestResult);
        etKey = findViewById(R.id.etKey);
        etCustomMessage = findViewById(R.id.etCustomMessage);
        spInterval = findViewById(R.id.spInterval);

        View migrationCard = findViewById(R.id.cardMigration);
        final String migrationTarget =
                getString(R.string.migration_target_package).trim();
        if (!migrationTarget.isEmpty()) {
            migrationCard.setVisibility(View.VISIBLE);
            findViewById(R.id.btnMigration).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    sendMigration(migrationTarget);
                }
            });
        }

        etKey.setText(prefs.getString(QuotaService.KEY_API, ""));
        etKey.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (!hasFocus) {
                    commitApiKey();
                }
            }
        });
        etKey.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                commitApiKey();
                etKey.clearFocus();
                return false;
            }
        });
        btnTest.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onTestClicked();
            }
        });

        etCustomMessage.setText(prefs.getString(QuotaService.KEY_CUSTOM_MESSAGE, ""));
        etCustomMessage.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                prefs.edit()
                        .putString(QuotaService.KEY_CUSTOM_MESSAGE, s.toString())
                        .apply();
                if (QuotaService.isRunning()) {
                    startService(new Intent(SettingsActivity.this, QuotaService.class)
                            .setAction(QuotaService.ACTION_DISPLAY_CHANGED));
                }
            }
        });

        findViewById(R.id.btnBattery).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBatteryClicked();
            }
        });
        findViewById(R.id.btnNotif).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openNotificationSettings();
            }
        });

        cbRikkaEnabled = findViewById(R.id.cbRikkaEnabled);
        etRikkaUrl = findViewById(R.id.etRikkaUrl);
        etRikkaPassword = findViewById(R.id.etRikkaPassword);
        spRikkaInterval = findViewById(R.id.spRikkaInterval);

        View rikkaCard = findViewById(R.id.cardRikkaSettings);
        rikkaCard.setVisibility(AppEdition.isBeta(this) ? View.VISIBLE : View.GONE);
        if (AppEdition.isBeta(this)) {
            etRikkaUrl.setText(prefs.getString(
                    QuotaService.KEY_RH_BASE_URL, RikkaHubUsageClient.DEFAULT_BASE_URL));
            etRikkaPassword.setText(prefs.getString(QuotaService.KEY_RH_PASSWORD, ""));
            cbRikkaEnabled.setChecked(prefs.getBoolean(QuotaService.KEY_RH_ENABLED, false));
            etRikkaUrl.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    prefs.edit()
                            .putString(QuotaService.KEY_RH_BASE_URL, s.toString().trim())
                            .apply();
                }
            });
            etRikkaPassword.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    prefs.edit()
                            .putString(QuotaService.KEY_RH_PASSWORD, s.toString())
                            .apply();
                }
            });
            cbRikkaEnabled.setOnCheckedChangeListener(
                    new CompoundButton.OnCheckedChangeListener() {
                        @Override
                        public void onCheckedChanged(CompoundButton buttonView,
                                                     boolean isChecked) {
                            prefs.edit()
                                    .putBoolean(QuotaService.KEY_RH_ENABLED, isChecked)
                                    .apply();
                            if (QuotaService.isRunning()) {
                                startService(new Intent(SettingsActivity.this,
                                        QuotaService.class).setAction(isChecked
                                        ? QuotaService.ACTION_RH_REFRESH
                                        : QuotaService.ACTION_RH_NOTIFY));
                            }
                        }
                    });
            setupRikkaIntervalSpinner();
            findViewById(R.id.btnOpenRikka).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivity(new Intent(SettingsActivity.this, RikkaHubActivity.class));
                }
            });
        }

        setupIntervalSpinner();
        findViewById(R.id.btnUsageGuide).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, UsageGuideActivity.class));
            }
        });
        setupAbout();
    }

    @Override
    protected void onPause() {
        commitApiKey();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (executor != null) {
            executor.shutdownNow();
        }
        mainHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void setupIntervalSpinner() {
        final int[] values = getResources().getIntArray(R.array.interval_values);
        String[] labels = getResources().getStringArray(R.array.interval_labels);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spInterval.setAdapter(adapter);
        int current = prefs.getInt(QuotaService.KEY_INTERVAL, 60);
        int index = 2;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == current) {
                index = i;
                break;
            }
        }
        spInterval.setSelection(index);
        spInterval.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                int seconds = values[position];
                if (prefs.getInt(QuotaService.KEY_INTERVAL, 60) == seconds) {
                    return;
                }
                prefs.edit().putInt(QuotaService.KEY_INTERVAL, seconds).apply();
                if (prefs.getBoolean(QuotaService.KEY_ENABLED, false)
                        && QuotaService.isRunning()) {
                    startService(new Intent(SettingsActivity.this, QuotaService.class)
                            .setAction(QuotaService.ACTION_RESCHEDULE));
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void setupRikkaIntervalSpinner() {
        final int[] values = getResources().getIntArray(R.array.interval_values);
        String[] labels = getResources().getStringArray(R.array.interval_labels);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spRikkaInterval.setAdapter(adapter);
        int current = prefs.getInt(QuotaService.KEY_RH_INTERVAL, 60);
        int index = 2;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == current) {
                index = i;
                break;
            }
        }
        spRikkaInterval.setSelection(index);
        spRikkaInterval.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                int seconds = values[position];
                if (prefs.getInt(QuotaService.KEY_RH_INTERVAL, 60) == seconds) {
                    return;
                }
                prefs.edit().putInt(QuotaService.KEY_RH_INTERVAL, seconds).apply();
                if (prefs.getBoolean(QuotaService.KEY_RH_ENABLED, false)
                        && QuotaService.isRunning()) {
                    startService(new Intent(SettingsActivity.this, QuotaService.class)
                            .setAction(QuotaService.ACTION_RH_RESCHEDULE));
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void setupAbout() {
        TextView tvAboutVersion = findViewById(R.id.tvAboutVersion);
        TextView tvAboutEdition = findViewById(R.id.tvAboutEdition);
        TextView tvAboutRikkaOnly = findViewById(R.id.tvAboutRikkaOnly);
        Button btnGithub = findViewById(R.id.btnGithub);

        int versionCode = 0;
        String versionName = "—";
        try {
            android.content.pm.PackageInfo info = getPackageManager()
                    .getPackageInfo(getPackageName(), 0);
            versionName = info.versionName == null ? "—" : info.versionName;
            versionCode = info.versionCode;
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        tvAboutVersion.setText(getString(R.string.about_version_fmt, versionName, versionCode));
        boolean beta = AppEdition.isBeta(this);
        tvAboutEdition.setText(beta ? R.string.about_edition_beta : R.string.about_edition_normal);
        tvAboutRikkaOnly.setVisibility(beta ? View.GONE : View.VISIBLE);

        String github = getString(R.string.github_url).trim();
        btnGithub.setVisibility(github.isEmpty() ? View.GONE : View.VISIBLE);
        btnGithub.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openLink(github);
            }
        });
        findViewById(R.id.btnShareApp).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shareApp();
            }
        });
    }

    private void openLink(String url) {
        if (url == null || url.trim().isEmpty()) {
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())));
        } catch (Exception e) {
            Toast.makeText(this, R.string.settings_open_link_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void shareApp() {
        String versionName = "—";
        try {
            android.content.pm.PackageInfo info = getPackageManager()
                    .getPackageInfo(getPackageName(), 0);
            if (info.versionName != null) {
                versionName = info.versionName;
            }
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        String github = getString(R.string.github_url).trim();
        StringBuilder text = new StringBuilder();
        text.append(getString(R.string.app_name))
                .append(" ")
                .append(versionName)
                .append("\n")
                .append(getString(R.string.about_share_body));
        if (!github.isEmpty()) {
            text.append("\n").append(github);
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.app_name));
        send.putExtra(Intent.EXTRA_TEXT, text.toString());
        startActivity(Intent.createChooser(send, getString(R.string.share_chooser_title)));
    }

    private void onTestClicked() {
        final String key = etKey.getText().toString().trim();
        if (key.isEmpty()) {
            Toast.makeText(this, "请先填写订阅 Key", Toast.LENGTH_SHORT).show();
            etKey.requestFocus();
            return;
        }
        commitApiKey();
        if (testInFlight) {
            return;
        }
        testInFlight = true;
        btnTest.setEnabled(false);
        btnTest.setText(R.string.btn_testing);
        tvTestResult.setTextColor(getColor(R.color.muted));
        tvTestResult.setText(R.string.settings_test_loading);

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final QuotaApi.Result result = QuotaApi.fetch(key);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            testInFlight = false;
                            btnTest.setEnabled(true);
                            btnTest.setText(R.string.btn_test);
                            if (isFinishing()) {
                                return;
                            }
                            tvTestResult.setTextColor(getColor(R.color.green));
                            tvTestResult.setText(describeResult(result));
                        }
                    });
                } catch (final Exception e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            testInFlight = false;
                            btnTest.setEnabled(true);
                            btnTest.setText(R.string.btn_test);
                            if (isFinishing()) {
                                return;
                            }
                            String message = e.getMessage();
                            if (message == null || message.trim().isEmpty()) {
                                message = e.getClass().getSimpleName();
                            }
                            tvTestResult.setTextColor(getColor(R.color.error));
                            tvTestResult.setText("测试失败：" + message);
                        }
                    });
                }
            }
        });
    }

    private String describeResult(QuotaApi.Result result) {
        StringBuilder message = new StringBuilder("连接成功");
        boolean dailyMode = QuotaMath.MODE_DAILY.equals(prefs.getString(
                QuotaService.KEY_DISPLAY_MODE, QuotaMath.MODE_ALL));
        if (result.unlimited) {
            message.append(" · 周额度不限");
        } else if (dailyMode) {
            double dailyRemain = QuotaMath.dailyRemaining(
                    result.totalPercent, result.usedPercent, result.remainingMsAtFetch);
            double dailyDisplay = QuotaMath.dailyRemainPercentOfDay(
                    result.totalPercent, dailyRemain);
            double dailyOver = QuotaMath.dailyOverPercent(
                    result.totalPercent, result.usedPercent, result.remainingMsAtFetch);
            if (dailyOver > 0.0001) {
                message.append(" · 今日已超 ")
                        .append(QuotaApi.formatPercent(dailyOver)).append("%");
            } else {
                message.append(" · 今日剩余 ")
                        .append(QuotaApi.formatPercent(dailyDisplay)).append("%");
            }
            message.append("\n本周剩余 ")
                    .append(QuotaApi.formatPercent(result.remainingPercent)).append("%");
        } else {
            message.append(" · 本周剩余 ")
                    .append(QuotaApi.formatPercent(result.remainingPercent)).append("%");
        }
        if (!result.unlimited && result.resetAtMillis > 0L) {
            message.append("\n周额度重置：")
                    .append(formatTime(result.resetAtMillis, "M月d日 HH:mm"));
        }
        return message.toString();
    }

    private void commitApiKey() {
        if (etKey == null) {
            return;
        }
        String key = etKey.getText().toString().trim();
        String oldKey = prefs.getString(QuotaService.KEY_API, "");
        if (key.equals(oldKey)) {
            return;
        }
        SharedPreferences.Editor editor = prefs.edit()
                .putString(QuotaService.KEY_API, key);
        if (!key.isEmpty() || !oldKey.isEmpty()) {
            clearDataForNewKey(editor);
        }
        if (key.isEmpty()) {
            editor.putBoolean(QuotaService.KEY_ENABLED, false);
        }
        editor.apply();

        if (key.isEmpty()) {
            stopService(new Intent(this, QuotaService.class));
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(QuotaService.NOTIF_ID);
            }
            Toast.makeText(this, R.string.settings_key_empty, Toast.LENGTH_SHORT).show();
        } else if (QuotaService.isRunning()) {
            startService(new Intent(this, QuotaService.class)
                    .setAction(QuotaService.ACTION_REFRESH));
        }
    }

    private void sendMigration(String targetPackage) {
        commitApiKey();
        String json;
        try {
            json = MigrationPrefs.encode(prefs);
        } catch (Exception e) {
            Toast.makeText(this, R.string.settings_migration_encode_failed,
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (json == null || json.length() > MigrationPrefs.MAX_JSON_CHARS) {
            Toast.makeText(this, R.string.settings_migration_too_big,
                    Toast.LENGTH_LONG).show();
            return;
        }

        Intent intent = new Intent();
        intent.setClassName(targetPackage, MigrationPrefs.IMPORT_ACTIVITY_CLASS);
        intent.putExtra(MigrationPrefs.EXTRA_PREFS_JSON, json);
        try {
            // 必须用带结果码的方式启动，目标 Activity 才能拿到发起方包名并校验签名。
            startActivityForResult(intent, MIGRATION_REQUEST_CODE);
            Toast.makeText(this, R.string.settings_migration_sent,
                    Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, R.string.settings_migration_no_target,
                    Toast.LENGTH_LONG).show();
        }
    }

    private void clearDataForNewKey(SharedPreferences.Editor editor) {
        editor.remove(QuotaService.KEY_LAST_VALUE)
                .remove(QuotaService.KEY_LAST_DAILY)
                .remove(QuotaService.KEY_LAST_DAILY_OVER)
                .remove(QuotaService.KEY_LAST_DAYS_LEFT)
                .remove(QuotaService.KEY_WEEK_REMAINS)
                .remove(QuotaService.KEY_TRACK_DAY_INDEX)
                .remove(QuotaService.KEY_DAY_START_USED)
                .remove(QuotaService.KEY_TODAY_USED)
                .remove(QuotaService.KEY_TODAY_START_AVAILABLE)
                .remove(QuotaService.KEY_TODAY_USED_RATIO)
                .remove(QuotaService.KEY_MODEL_NAME)
                .remove(QuotaService.KEY_BASE_CODE)
                .remove(QuotaService.KEY_BASE_MSG)
                .remove(QuotaService.KEY_5H_USED)
                .remove(QuotaService.KEY_5H_TOTAL)
                .remove(QuotaService.KEY_5H_REMAIN)
                .remove(QuotaService.KEY_5H_STATUS)
                .remove(QuotaService.KEY_5H_RESET)
                .remove(QuotaService.KEY_5H_REMAIN_MS)
                .remove(QuotaService.KEY_RAW_JSON)
                .remove(QuotaService.KEY_LAST_USED)
                .remove(QuotaService.KEY_LAST_TOTAL)
                .remove(QuotaService.KEY_LAST_SUCCESS)
                .remove(QuotaService.KEY_LAST_ERROR)
                .remove(QuotaService.KEY_WEEK_RESET)
                .remove(QuotaService.KEY_LAST_UNLIMITED)
                .remove(QuotaService.KEY_LAST_STATUS)
                .remove(QuotaService.KEY_LAST_RAW)
                .remove(QuotaService.KEY_SPEED_SAMPLES)
                .remove(QuotaService.KEY_SPEED_VALID)
                .remove(QuotaService.KEY_SPEED_PER_HOUR);
        RikkaHubUsageManager.clearUsage(editor);
    }

    private boolean hasNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) {
            return true;
        }
        return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean isIgnoringBatteryOptimizations() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void onBatteryClicked() {
        if (isIgnoringBatteryOptimizations()) {
            Toast.makeText(this, "已在电池优化白名单", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(new Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception ignored) {
                Toast.makeText(this, "无法打开电池优化设置", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void openNotificationSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(intent);
        } catch (Exception e) {
            try {
                startActivity(new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) {
                Toast.makeText(this, "无法打开通知设置", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private String formatTime(long millis, String pattern) {
        return new SimpleDateFormat(pattern, Locale.getDefault()).format(new Date(millis));
    }
}
