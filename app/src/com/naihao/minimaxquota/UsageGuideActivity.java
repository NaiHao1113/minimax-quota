package com.naihao.minimaxquota;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;

/** 内置离线使用说明。 */
public class UsageGuideActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_usage_guide);
        findViewById(R.id.tvGuideBack).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        findViewById(R.id.guideBetaContainer).setVisibility(
                AppEdition.isBeta(this) ? View.VISIBLE : View.GONE);
    }
}
