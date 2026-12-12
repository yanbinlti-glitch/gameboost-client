package cn.xiaoduola.gameboost;

import android.content.Context;
import androidx.core.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.json.*;

/** Device-local, account-separated growth. Not an entitlement or a server ledger. */
final class LocalGrowth {
    static final long INTERVAL_MS=15*60*1000L;
    static final int REWARD=5;
    static final int[] THRESHOLDS={0,200,1500,4500,10800,28800};
    static final ZoneId ZONE=ZoneId.of("Asia/Shanghai");
    record State(long experience,long remainderMs,long acceleratedMs,long lastDay,Set<Long> days,Set<String> redemptions,java.util.List<Integer> thresholds){
        State { thresholds=Collections.unmodifiableList(new ArrayList<>(thresholds)); }
        State(long experience,long remainderMs,long acceleratedMs,long lastDay,Set<Long> days,Set<String> redemptions){this(experience,remainderMs,acceleratedMs,lastDay,days,redemptions,defaultThresholds());}
        State(long experience,long remainderMs,long acceleratedMs,long lastDay,Set<Long> days){this(experience,remainderMs,acceleratedMs,lastDay,days,Collections.emptySet());}
        int level(){int value=1;while(value<6&&experience>=thresholds.get(value))value++;return value;}
        long next(){return level()==6?experience:thresholds.get(level());}
        int progress(){if(level()==6)return 1000;long base=thresholds.get(level()-1);return (int)((experience-base)*1000/(next()-base));}
        boolean checked(long now){return days.contains(day(now));}
        boolean canCheck(long now){return day(now)>lastDay;}
    }
    record CheckIn(State state,boolean awarded){}
    private static java.util.List<Integer> defaultThresholds(){java.util.List<Integer> result=new ArrayList<>();for(int value:THRESHOLDS)result.add(value);return result;}
    static long day(long now){return Instant.ofEpochMilli(now).atZone(ZONE).toLocalDate().toEpochDay();}
    static String owner(Context c){JSONObject account=AccountClient.state(c).optJSONObject("account");return account==null?"":account.optString("email","").trim().toLowerCase(Locale.ROOT);}
    private static AtomicFile file(Context c,String owner)throws IOException{
        if(owner.isEmpty())throw new IOException("请先登录账号");
        File dir=new File(c.getNoBackupFilesDir(),"member-growth");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("无法保存本机成长记录");
        return new AtomicFile(new File(dir,AccountCache.key(BuildConfig.PLATFORM_URL+"|"+owner)+".json"));
    }
    static synchronized State read(Context c,String owner)throws IOException{
        State old=readState(c,owner);JSONObject pending=pending(c,owner);
        Set<String> seen=new TreeSet<>(old.redemptions);long xp=old.experience;boolean changed=false;
        for(Iterator<String> keys=pending.keys();keys.hasNext();){String key=keys.next();if(seen.add(key)){if(seen.size()>4096)throw new IOException("本机兑换经验记录已达上限");xp=add(xp,pending.optLong(key));changed=true;}}
        State next=changed?new State(xp,old.remainderMs,old.acceleratedMs,old.lastDay,old.days,Collections.unmodifiableSet(seen)):old;
        // XP and receipt keys commit together. An interrupted pending-file cleanup cannot award twice.
        if(changed)write(c,owner,next);
        if(pending.length()>0)pendingFile(c,owner).delete();
        return next;
    }
    private static State readState(Context c,String owner)throws IOException{
        JSONObject data=readJson(file(c,owner),512*1024);
        if(data==null)return new State(0,0,0,Long.MIN_VALUE,Collections.emptySet());
        try{
            long xp=data.getLong("experience"),remainder=data.getLong("remainder_ms"),total=data.getLong("accelerated_ms"),last=data.getLong("last_day");
            if(data.optInt("schema")!=1||xp<0||remainder<0||remainder>=INTERVAL_MS||total<remainder)throw new IOException("本机成长记录无效");
            Set<Long> days=new TreeSet<>();JSONArray array=data.getJSONArray("days");if(array.length()>35)throw new IOException("本机签到记录无效");
            for(int i=0;i<array.length();i++){long value=array.getLong(i);if(value>last)throw new IOException("本机签到记录无效");days.add(value);}
            Set<String> receipts=new TreeSet<>();JSONArray redeemed=data.optJSONArray("redemptions");
            if(data.has("redemptions")&&redeemed==null||redeemed!=null&&redeemed.length()>4096)throw new IOException("本机兑换经验记录无效");
            if(redeemed!=null)for(int i=0;i<redeemed.length();i++){String key=redeemed.getString(i);if(!key.matches("[0-9a-f]{64}"))throw new IOException("本机兑换经验记录无效");receipts.add(key);}
            return new State(xp,remainder,total,last,Collections.unmodifiableSet(days),Collections.unmodifiableSet(receipts));
        }catch(JSONException error){throw new IOException("本机成长记录暂不可用",error);}
    }
    private static void write(Context c,String owner,State value)throws IOException{
        try{
            JSONObject data=new JSONObject().put("schema",1).put("experience",value.experience).put("remainder_ms",value.remainderMs).put("accelerated_ms",value.acceleratedMs).put("last_day",value.lastDay).put("days",new JSONArray(value.days)).put("redemptions",new JSONArray(value.redemptions));
            writeJson(file(c,owner),data);
        }catch(Exception error){throw new IOException("保存本机成长记录失败，请重试",error);}
    }
    static synchronized CheckIn checkIn(Context c,String expected,long now)throws IOException{
        if(!expected.equals(owner(c)))throw new IOException("账号已切换，请重新打开会员中心");
        State old=read(c,expected);if(!old.canCheck(now))return new CheckIn(old,false);
        TreeSet<Long> days=new TreeSet<>(old.days);long today=day(now);days.add(today);while(days.size()>35)days.pollFirst();
        State next=new State(add(old.experience,REWARD),old.remainderMs,old.acceleratedMs,today,Collections.unmodifiableSet(days),old.redemptions);
        write(c,expected,next);return new CheckIn(next,true);
    }
    static synchronized void addAcceleration(Context c,String owner,long millis)throws IOException{
        if(millis<=0)return;
        State old=read(c,owner);long combined=add(old.remainderMs,millis);
        long steps=combined/INTERVAL_MS;
        State next=new State(add(old.experience,steps*REWARD),combined%INTERVAL_MS,add(old.acceleratedMs,millis),old.lastDay,old.days,old.redemptions);
        write(c,owner,next);
    }
    /** Only a confirmed account-owned server response is passed here; no activation code is stored. */
    static synchronized long recordRedemption(Context c,String owner,JSONObject response)throws IOException{
        if(response==null||!(response.opt("tier") instanceof Number)||!(response.opt("days") instanceof Number))throw new IOException("兑换结果缺少成长凭据");
        Number rawTier=(Number)response.opt("tier"),rawDays=(Number)response.opt("days");int tier=rawTier.intValue(),days=rawDays.intValue();
        String order=response.optString("order_id","").toLowerCase(Locale.ROOT);
        if(rawTier.doubleValue()!=tier||rawDays.doubleValue()!=days||(tier!=1&&tier!=2)||days<1||days>3650||!order.matches("[0-9a-f]{32}"))throw new IOException("兑换结果缺少有效的成长凭据");
        String key=AccountCache.key("activation:"+order);long points=(long)days*(tier==2?4:2);
        try{
            JSONObject awards=pending(c,owner);
            if(awards.has(key)&&awards.getLong(key)!=points)throw new IOException("兑换经验凭据不一致");
            if(!awards.has(key)&&awards.length()>=256)throw new IOException("待处理兑换经验过多，请刷新成长记录");
            awards.put(key,points);writeJson(pendingFile(c,owner),new JSONObject().put("schema",1).put("awards",awards));
            State old=readState(c,owner);read(c,owner);
            return old.redemptions.contains(key)?0:points;
        }catch(JSONException e){throw new IOException("无法记录兑换经验",e);}
    }
    private static AtomicFile pendingFile(Context c,String owner)throws IOException{return new AtomicFile(new File(file(c,owner).getBaseFile().getPath()+".pending"));}
    private static JSONObject pending(Context c,String owner)throws IOException{
        JSONObject data=readJson(pendingFile(c,owner),64*1024);if(data==null)return new JSONObject();
        JSONObject awards=data.optJSONObject("awards");if(data.optInt("schema")!=1||awards==null||awards.length()>256)throw new IOException("待处理兑换经验记录无效");
        for(Iterator<String> keys=awards.keys();keys.hasNext();){String key=keys.next();Object raw=awards.opt(key);long points=awards.optLong(key);if(!key.matches("[0-9a-f]{64}")||!(raw instanceof Number)||((Number)raw).doubleValue()!=points||points<1||points>14600)throw new IOException("待处理兑换经验记录无效");}
        return awards;
    }
    private static JSONObject readJson(AtomicFile file,int limit)throws IOException{
        if(!file.getBaseFile().exists()&&!new File(file.getBaseFile()+".bak").exists())return null;
        try(InputStream in=file.openRead();ByteArrayOutputStream buffer=new ByteArrayOutputStream()){
            byte[] block=new byte[1024];int count;while((count=in.read(block))!=-1){if(buffer.size()+count>limit)throw new IOException("本机成长记录过大");buffer.write(block,0,count);}
            return new JSONObject(buffer.toString(StandardCharsets.UTF_8.name()));
        }catch(JSONException e){throw new IOException("本机成长记录暂不可用",e);}
    }
    private static void writeJson(AtomicFile file,JSONObject data)throws IOException{
        FileOutputStream out=file.startWrite();try{out.write(data.toString().getBytes(StandardCharsets.UTF_8));file.finishWrite(out);}catch(Exception e){file.failWrite(out);throw new IOException("保存本机成长记录失败，请重试",e);}
    }
    private static long add(long a,long b){return a>Long.MAX_VALUE-b?Long.MAX_VALUE:a+b;}

    interface Writer{void write(long millis)throws IOException;}
    /** Counts only consecutive fresh healthy samples on a monotonic clock. */
    static final class Session{
        private final String owner;private final Writer writer;
        private long previous=-1,pending,lastFlush=-1;private boolean valid,closed;
        Session(String owner,Writer writer){this.owner=owner;this.writer=writer;}
        synchronized void sample(long now,boolean healthy,String currentOwner){
            if(closed)return;
            boolean next=healthy&&!owner.isEmpty()&&owner.equals(currentOwner);
            long delta=previous<0?0:now-previous;
            if(valid&&next&&delta>0&&delta<=2500)pending=add(pending,delta);
            previous=now;valid=next;
            if(lastFlush<0)lastFlush=now;
            if(pending>0&&(now-lastFlush>=5000||!next)){flush();lastFlush=now;}
        }
        synchronized void pause(){valid=false;}
        synchronized void close(){if(closed)return;closed=true;valid=false;flush();}
        private void flush(){if(pending<=0)return;try{writer.write(pending);pending=0;}catch(IOException|RuntimeException ignored){/* Retain until the next checkpoint. Never affect the VPN. */}}
    }
    private LocalGrowth(){}
}
