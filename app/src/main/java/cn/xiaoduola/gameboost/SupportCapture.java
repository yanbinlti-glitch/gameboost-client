package cn.xiaoduola.gameboost;

import android.content.Context;
import android.net.Uri;
import java.io.File;
import java.io.IOException;

/** Only our temporary full-size camera files are eligible for sharing and cleanup. */
final class SupportCapture {
    static File directory(Context c)throws IOException{File dir=new File(c.getCacheDir(),"support-captures");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("无法创建拍摄缓存");return dir;}
    static File file(Context c,String name)throws IOException{if(name==null||!name.matches("support-photo-[a-zA-Z0-9-]+\\.jpg"))throw new IOException("拍摄记录无效");File dir=directory(c),file=new File(dir,name);if(!file.getCanonicalFile().getParentFile().equals(dir.getCanonicalFile())||java.nio.file.Files.isSymbolicLink(file.toPath()))throw new IOException("拍摄记录无效");return file;}
    static File create(Context c)throws IOException{File dir=directory(c);File[] files=dir.listFiles();if(files!=null)for(File old:files)if(old.getName().matches("support-photo-[a-zA-Z0-9-]+\\.jpg")&&old.isFile()&&!java.nio.file.Files.isSymbolicLink(old.toPath())&&old.lastModified()<System.currentTimeMillis()-86400000L)old.delete();return File.createTempFile("support-photo-",".jpg",dir);}
    static Uri uri(Context c,String name)throws IOException{return androidx.core.content.FileProvider.getUriForFile(c,c.getPackageName()+".support",file(c,name));}
    static void discard(Context c,String name){if(name==null||name.isEmpty())return;try{Uri uri=uri(c,name);c.revokeUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION|android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION);file(c,name).delete();}catch(Exception ignored){}}
    private SupportCapture(){}
}
