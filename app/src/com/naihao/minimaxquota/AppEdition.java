package com.naihao.minimaxquota;

import android.content.Context;

/** 普通版与 beta 版共用的构建期开关。 */
public final class AppEdition {
    private AppEdition() {
    }

    public static boolean isBeta(Context context) {
        return context.getResources().getBoolean(R.bool.is_beta);
    }
}
