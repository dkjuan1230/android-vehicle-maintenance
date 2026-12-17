package com.dhst.autostep;

import android.app.Application;

import com.dhst.autostep.util.CrashHandler;

public class MyApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        com.dhst.autostep.util.DataManager.INSTANCE.init(this);

        // 在这里初始化 CrashHandler
        // 确保你已经把之前的 CrashHandler.java 放在了项目中
        CrashHandler.getInstance().init(this);
    }
}
