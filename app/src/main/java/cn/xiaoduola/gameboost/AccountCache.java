package cn.xiaoduola.gameboost;

import android.content.Context;
import androidx.core.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.json.JSONObject;

/** Private offline data, separate from credentials and excluded from backup. */
final class AccountCache {
    static String key(String owner){
        try{byte[] bytes=MessageDigest.getInstance("SHA-256").digest(owner.trim().toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.UTF_8));StringBuilder value=new StringBuilder();for(byte b:bytes)value.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return value.toString();}
        catch(Exception e){throw new IllegalStateException(e);}
    }
    private static AtomicFile file(File root,String owner,String kind){
        if(!kind.matches("[a-z_]+"))throw new IllegalArgumentException("缓存类型无效");
        File dir=new File(root,"offline");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IllegalStateException("无法保存离线记录");
        return new AtomicFile(new File(dir,key(owner)+"-"+kind+".json"));
    }
    static JSONObject read(Context c,String owner,String kind){return read(c.getNoBackupFilesDir(),owner,kind);}
    static synchronized JSONObject read(File root,String owner,String kind){
        try{AtomicFile f=file(root,owner,kind);File backup=new File(f.getBaseFile().getPath()+".bak");if((!f.getBaseFile().exists()&&!backup.exists())||Math.max(f.getBaseFile().length(),backup.length())>4*1024*1024)return new JSONObject();byte[] bytes=f.readFully();if(bytes.length>4*1024*1024)return new JSONObject();return new JSONObject(new String(bytes,StandardCharsets.UTF_8));}
        catch(Exception ignored){return new JSONObject();}
    }
    static void write(Context c,String owner,String kind,JSONObject data)throws Exception{write(c.getNoBackupFilesDir(),owner,kind,data);}
    static synchronized void delete(File root,String owner,String kind){file(root,owner,kind).delete();}
    static synchronized void write(File root,String owner,String kind,JSONObject data)throws Exception{
        byte[] bytes=data.toString().getBytes(StandardCharsets.UTF_8);if(bytes.length>4*1024*1024)throw new java.io.IOException("离线记录超过上限");
        AtomicFile f=file(root,owner,kind);FileOutputStream out=f.startWrite();
        try{out.write(bytes);f.finishWrite(out);}catch(Exception e){f.failWrite(out);throw e;}
    }
    private AccountCache(){}
}
