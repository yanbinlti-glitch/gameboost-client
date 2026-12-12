package cn.xiaoduola.gameboost;

import android.content.Context;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.*;

final class SupportMedia {
    static final class Upload {final String name;final byte[] bytes;Upload(String name,byte[] bytes){this.name=name;this.bytes=bytes;}}
    static Upload prepare(Context c,Uri uri)throws Exception{
        String name="attachment";try(android.database.Cursor rows=c.getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){if(rows!=null&&rows.moveToFirst())name=rows.getString(0);}catch(Exception ignored){}
        if(name==null||name.isBlank())name="attachment";
        String type=c.getContentResolver().getType(uri);String lower=name.toLowerCase(java.util.Locale.ROOT);boolean image=type!=null&&type.startsWith("image/")||lower.endsWith(".jpg")||lower.endsWith(".jpeg")||lower.endsWith(".png")||lower.endsWith(".webp");
        byte[] data;try(InputStream in=c.getContentResolver().openInputStream(uri);ByteArrayOutputStream out=new ByteArrayOutputStream()){if(in==null)throw new IOException("附件无法读取，请重新选择");byte[] block=new byte[8192];int n,limit=image?16*1024*1024:2*1024*1024;while((n=in.read(block))!=-1){if(out.size()+n>limit)throw new IOException(image?"图片过大，请选择小于 16 MiB 的图片":"附件须小于 2 MiB");out.write(block,0,n);}data=out.toByteArray();}
        if(image){Bitmap bitmap=decode(data,1600);if(bitmap==null)throw new IOException("图片格式无法读取，请选择 PNG、JPEG 或 WebP");bitmap=orient(bitmap,data);try(ByteArrayOutputStream out=new ByteArrayOutputStream()){bitmap.compress(Bitmap.CompressFormat.JPEG,82,out);data=out.toByteArray();name="image.jpg";}finally{bitmap.recycle();}}
        if(data.length==0||data.length>2*1024*1024)throw new IOException("附件须小于 2 MiB");return new Upload(name,data);
    }
    @android.annotation.SuppressLint("ExifInterface") // Same bounded platform EXIF reader as the existing avatar flow; output is reencoded without source metadata.
    static Bitmap orient(Bitmap bitmap,byte[] bytes){
        android.graphics.Matrix matrix=new android.graphics.Matrix();try{android.media.ExifInterface exif=new android.media.ExifInterface(new ByteArrayInputStream(bytes));int value=exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,android.media.ExifInterface.ORIENTATION_NORMAL);
            switch(value){case 2->matrix.postScale(-1,1);case 3->matrix.postRotate(180);case 4->matrix.postScale(1,-1);case 5->{matrix.postRotate(90);matrix.postScale(-1,1);}case 6->matrix.postRotate(90);case 7->{matrix.postRotate(270);matrix.postScale(-1,1);}case 8->matrix.postRotate(270);default->{}}
        }catch(java.io.IOException ignored){}if(matrix.isIdentity())return bitmap;Bitmap result=Bitmap.createBitmap(bitmap,0,0,bitmap.getWidth(),bitmap.getHeight(),matrix,true);if(result!=bitmap)bitmap.recycle();return result;
    }
    static Bitmap decode(byte[] data,int maximum){
        BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,options);if(options.outWidth<=0||options.outHeight<=0)return null;
        options.inSampleSize=1;while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>maximum)options.inSampleSize*=2;options.inJustDecodeBounds=false;return BitmapFactory.decodeByteArray(data,0,data.length,options);
    }
    static byte[] cached(Context c,String owner,long id,String name)throws Exception{
        File dir=new File(c.getCacheDir(),"support-files");File file=new File(dir,AccountCache.key(owner)+"-"+id+suffix(name));
        if(!file.isFile()||file.length()>2*1024*1024||file.lastModified()<System.currentTimeMillis()-86400000L)return null;return java.nio.file.Files.readAllBytes(file.toPath());
    }
    private static String suffix(String name){String value=name.contains(".")?name.substring(name.lastIndexOf('.')).toLowerCase(java.util.Locale.ROOT):".bin";return value.matches("\\.[a-z0-9]{1,5}")?value:".bin";}
    static File save(Context c,String owner,long id,String name,byte[] bytes)throws Exception{
        File dir=new File(c.getCacheDir(),"support-files");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("无法保存附件");File[] old=dir.listFiles();if(old!=null)for(File f:old)if(f.isFile()&&f.lastModified()<System.currentTimeMillis()-86400000L)f.delete();
        String suffix=suffix(name);
        File file=new File(dir,AccountCache.key(owner)+"-"+id+suffix);try(FileOutputStream out=new FileOutputStream(file)){out.write(bytes);}return file;
    }
    private SupportMedia(){}
}
