package cn.xiaoduola.gameboost;

import android.content.Context;
import java.io.File;
import java.nio.charset.StandardCharsets;

final class DiagnosticExport {
    static File create(Context c)throws Exception{
        File dir=new File(c.getCacheDir(),"diagnostics");if(!dir.isDirectory()&&!dir.mkdirs())throw new java.io.IOException("无法保存诊断文件");
        StringBuilder text=new StringBuilder(MessageHub.diagnostic(c)).append("\n\n【本地操作记录】\n");
        java.text.SimpleDateFormat date=new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss",java.util.Locale.CHINA);
        for(LocalOperationLog.Entry row:LocalOperationLog.snapshot())text.append(date.format(new java.util.Date(row.at))).append(" · ").append(row.message).append('\n');
        File file=new File(dir,"gameboost-diagnostic.txt");try(java.io.FileOutputStream out=new java.io.FileOutputStream(file)){out.write(text.toString().getBytes(StandardCharsets.UTF_8));}return file;
    }
    private DiagnosticExport(){}
}
