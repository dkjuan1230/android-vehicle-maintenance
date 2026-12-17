package com.dhst.autostep.util;

import android.content.Context;
import android.os.Environment;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class CrashHandler implements Thread.UncaughtExceptionHandler {

    private static final String DIR_NAME = "except";
    private static final String FILE_NAME = "log.txt";
    private static CrashHandler instance;
    private Context mContext;

    private CrashHandler() {}

    public static synchronized CrashHandler getInstance() {
        if (instance == null) {
            instance = new CrashHandler();
        }
        return instance;
    }

    public void init(Context context) {
        this.mContext = context.getApplicationContext();
        Thread.setDefaultUncaughtExceptionHandler(this);
    }

    @Override
    public void uncaughtException(Thread t, Throwable e) {
        // 1. 将异常信息写入文件
        saveCrashInfoToFile(e);

        // 2. 结束程序
        android.os.Process.killProcess(android.os.Process.myPid());
        System.exit(1);
    }

    private void saveCrashInfoToFile(Throwable ex) {
        String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());

        // 获取外部存储路径: /sdcard/Android/data/包名/files/except/log.txt
        // 建议使用 getExternalFilesDir，这样不需要额外申请存储权限
        File dir = new File(mContext.getExternalFilesDir(null), DIR_NAME);
        if (!dir.exists()) {
            dir.mkdirs();
        }

        File file = new File(dir, FILE_NAME);
        try (FileOutputStream fos = new FileOutputStream(file, true);
             PrintWriter pw = new PrintWriter(fos)) {
            pw.println("----------------- " + time + " -----------------");
            ex.printStackTrace(pw);
            pw.println();
            pw.flush();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}