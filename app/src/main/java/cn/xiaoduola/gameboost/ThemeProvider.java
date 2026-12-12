package cn.xiaoduola.gameboost;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

/** Same-UID palette snapshot for the isolated SC Store process; no credentials. */
public final class ThemeProvider extends ContentProvider {
    @Override public boolean onCreate(){return true;}
    @Override public Bundle call(String method,String arg,Bundle extras){if(!"palette".equals(method))throw new IllegalArgumentException("Unknown palette operation");Bundle b=new Bundle();b.putString("id",ThemePalette.current().id);b.putString("manual",ThemePalette.manual(getContext()));b.putBoolean("follow",ThemePalette.followsGame(getContext()));b.putBoolean("dark",ThemePalette.current().dark);b.putString("appearance",ThemePalette.appearance(getContext()));b.putBundle("custom",ThemePalette.current().options.bundle());return b;}
    @Override public Cursor query(Uri uri,String[] p,String s,String[] a,String o){return null;}
    @Override public String getType(Uri uri){return null;}
    @Override public Uri insert(Uri uri,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int delete(Uri uri,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int update(Uri uri,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
