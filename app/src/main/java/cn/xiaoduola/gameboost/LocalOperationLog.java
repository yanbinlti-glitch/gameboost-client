package cn.xiaoduola.gameboost;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashSet;

/** Bounded private history containing public operation messages, never credentials. */
final class LocalOperationLog {
    private static final int LIMIT=500;
    private static java.io.File directory;
    private static long revision;
    private static final java.util.concurrent.ExecutorService disk=java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final ArrayDeque<Entry> entries=new ArrayDeque<>();
    private static final LinkedHashSet<Runnable> listeners=new LinkedHashSet<>();
    private static long sequence;
    static synchronized void initialize(android.content.Context c){
        java.io.File target=c.getNoBackupFilesDir();if(target.equals(directory))return;directory=target;revision++;entries.clear();
        org.json.JSONArray rows=AccountCache.read(directory,"device","logs").optJSONArray("items");long cutoff=System.currentTimeMillis()-7*86400000L;
        if(rows!=null)for(int i=0;i<rows.length()&&entries.size()<LIMIT;i++){org.json.JSONObject r=rows.optJSONObject(i);if(r!=null&&r.optLong("at")>=cutoff){long id=r.optLong("id");entries.addLast(new Entry(id,r.optLong("at"),r.optString("message")));sequence=Math.max(sequence,id);}}
    }
    private static void persist(){
        if(directory==null)return;long version=++revision;java.io.File owner=directory;
        disk.execute(()->{synchronized(LocalOperationLog.class){if(version!=revision||directory!=owner)return;try{org.json.JSONArray rows=new org.json.JSONArray();for(Entry entry:entries)rows.put(new org.json.JSONObject().put("id",entry.id).put("at",entry.at).put("message",entry.message));AccountCache.write(owner,"device","logs",new org.json.JSONObject().put("items",rows));}catch(Exception ignored){}}});
    }
    static final class Entry {
        final long id,at;final String message,title,category;
        Entry(long id,long at,String message){
            this.id=id;this.at=at;this.message=message;
            if(message.startsWith("启动")){title="开始加速";category="加速";}
            else if(message.startsWith("停止")){title="停止加速";category="加速";}
            else if(message.startsWith("选择游戏")){title="切换游戏";category="游戏";}
            else if(message.startsWith("打开游戏")){title="打开游戏";category="游戏";}
            else {title="应用操作";category="应用";}
        }
    }
    static void record(String message){
        if(message==null||message.trim().isEmpty())return;List<Runnable> notify;
        synchronized(LocalOperationLog.class){entries.addFirst(new Entry(++sequence,System.currentTimeMillis(),message.length()>512?message.substring(0,512):message));long cutoff=System.currentTimeMillis()-7*86400000L;while(!entries.isEmpty()&&(entries.size()>LIMIT||entries.peekLast().at<cutoff))entries.removeLast();persist();notify=new ArrayList<>(listeners);}
        for(Runnable listener:notify)listener.run();
    }
    static synchronized List<Entry> snapshot(){return new ArrayList<>(entries);}
    static synchronized void listen(Runnable listener){listeners.add(listener);}
    static synchronized void remove(Runnable listener){listeners.remove(listener);}
    static void clear(){List<Runnable> notify;synchronized(LocalOperationLog.class){entries.clear();revision++;if(directory!=null)AccountCache.delete(directory,"device","logs");notify=new ArrayList<>(listeners);}for(Runnable listener:notify)listener.run();}
    private LocalOperationLog(){}
}
