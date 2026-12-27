package cn.xiaoduola.gameboost;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashSet;
import org.json.JSONArray;
import org.json.JSONObject;

/** Bounded private history containing public operation messages, never credentials. */
final class LocalOperationLog {
    private static final int LIMIT=500;
    private static java.io.File directory;
    private static long revision;
    private static boolean pendingWrite;
    private static final java.util.concurrent.ExecutorService disk=java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final ArrayDeque<Entry> entries=new ArrayDeque<>();
    private static final LinkedHashSet<Runnable> listeners=new LinkedHashSet<>();
    private static long sequence;
    static synchronized void initialize(android.content.Context c){
        java.io.File target=c.getNoBackupFilesDir();if(target.equals(directory))return;directory=target;revision++;entries.clear();
        JSONArray rows=AccountCache.read(directory,"device","logs").optJSONArray("items");
        long cutoff=System.currentTimeMillis()-7*86400000L;
        if(rows!=null)for(int i=0;i<rows.length()&&entries.size()<LIMIT;i++){
            JSONObject r=rows.optJSONObject(i);
            if(r==null||r.optLong("at")<cutoff)continue;
            long id=r.optLong("id");
            String owner=r.optString("owner"),code=r.optString("diagnostic");
            // Old operation entries are unscoped. A partial diagnostic must never become one.
            if((r.has("owner")||r.has("diagnostic")) &&
                    (!owner.matches("[0-9a-f]{64}")||!code.matches("GB-[0-9a-f]{24}")))continue;
            Kind kind=r.optBoolean("dropped")?Kind.DROPPED:r.optBoolean("during_use")?Kind.USAGE:Kind.FAILURE;
            entries.addLast(new Entry(id,r.optLong("at"),r.optString("message"),owner,code,code.isEmpty()?Kind.OPERATION:kind,Math.max(0,r.optInt("event_seq"))));
            sequence=Math.max(sequence,id);
        }
    }
    private static void persist(){
        if(directory==null)return;
        revision++;
        if(pendingWrite)return;
        pendingWrite=true;
        disk.execute(()->{
            // Only copy immutable rows while locked. A slow filesystem must never
            // block a failback callback. Clears share this same ordered writer.
            java.io.File owner;
            List<Entry> snapshot;
            long version;
            synchronized(LocalOperationLog.class){
                pendingWrite=false;
                owner=directory;version=revision;snapshot=new ArrayList<>(entries);
            }
            if(owner==null)return;
            try{
                if(snapshot.isEmpty()){AccountCache.delete(owner,"device","logs");return;}
                JSONArray rows=new JSONArray();
                for(Entry entry:snapshot){
                    JSONObject row=new JSONObject().put("id",entry.id).put("at",entry.at).put("message",entry.message);
                    if(!entry.diagnostic.isEmpty())row.put("owner",entry.owner)
                            .put("diagnostic",entry.diagnostic).put("dropped",entry.kind==Kind.DROPPED)
                            .put("during_use",entry.kind==Kind.USAGE).put("event_seq",entry.eventSeq);
                    rows.put(row);
                }
                synchronized(LocalOperationLog.class){if(version!=revision||owner!=directory)return;}
                AccountCache.write(owner,"device","logs",new JSONObject().put("items",rows));
            }catch(Exception ignored){}
        });
    }
    private enum Kind { OPERATION, FAILURE, USAGE, DROPPED }
    static final class Entry {
        final long id,at;final int eventSeq;final String message,title,category,diagnostic;
        private final String owner;
        private final Kind kind;
        Entry(long id,long at,String message,String owner,String diagnostic,Kind kind,int eventSeq){
            this.eventSeq=eventSeq;this.id=id;this.at=at;this.message=message;
            this.owner=owner;this.diagnostic=diagnostic;this.kind=kind;
            if(!diagnostic.isEmpty()){
                title=switch(kind){
                    case DROPPED -> "连接异常断开";
                    case USAGE -> "使用中曾出现异常";
                    default -> "连接失败";
                };
                category="连接诊断";
            }
            else if(message.startsWith("启动")){title="开始加速";category="加速";}
            else if(message.startsWith("停止")){title="停止加速";category="加速";}
            else if(message.startsWith("选择游戏")){title="切换游戏";category="游戏";}
            else if(message.startsWith("打开游戏")){title="打开游戏";category="游戏";}
            else {title="应用操作";category="应用";}
        }
    }
    static void record(String message){
        if(message==null||message.trim().isEmpty())return;
        append(System.currentTimeMillis(),message.length()>512?message.substring(0,512):message,"","",Kind.OPERATION,0);
    }
    private static String ownerKey(String device){
        return device.isEmpty()?"":AccountCache.key("diagnostic:"+device);
    }
    static void usageFault(long at,String device,String diagnostic){
        if(device.isEmpty()||!diagnostic.matches("GB-[0-9a-f]{24}"))return;
        incident(at,device,diagnostic,0,"usage_fault","");
    }
    static void incident(long at,String device,String diagnostic,int seq,String code,String issue){
        if(device.isEmpty()||!diagnostic.matches("GB-[0-9a-f]{24}"))return;
        String label=switch(code){
            case "game_report" -> "我反馈的游戏掉线";
            case "game_fault" -> switch(issue){
                case "reset_in" -> "游戏连接收到 TCP 重置";
                case "reset_out" -> "手机发出游戏连接重置";
                case "tun_write" -> "游戏回包写入虚拟网卡失败";
                case "filter" -> "游戏上行未交给隧道";
                default -> "游戏回包持续中断";
            };
            case "failback_restore_unconfirmed" -> "回巢失败后原路径恢复未确认";
            case "failback_exit" -> "回巢后短时退出中转";
            case "failback_alert" -> "回巢持续异常";
            case "usage_fault" -> seq>0?"隧道收发或探测异常":"凭编号可查询本次异常与恢复记录";
            default -> "";
        };
        if(!label.isEmpty())append(at,label,ownerKey(device),diagnostic,Kind.USAGE,seq);
    }
    static void failure(long at,String device,String diagnostic,boolean dropped,String reason){
        failure(at,device,diagnostic,dropped,reason,0);
    }
    static void failure(long at,String device,String diagnostic,boolean dropped,String reason,int seq){
        if(device.isEmpty()||!diagnostic.matches("GB-[0-9a-f]{24}"))return;
        // Only local, fixed descriptions. Never persist free-form server text or raw identifiers.
        String detail=switch(reason){
            case "game_missing" -> "未检测到游戏国际服";
            case "vpn_denied" -> "VPN 授权未通过";
            case "vpn_start_failed" -> "VPN 启动失败";
            case "tunnel_start_failed" -> "VPN 网卡建立后隧道初始化失败";
            case "lease_unavailable" -> "未取得可用租约，请检查网络";
            case "lease_error" -> "授权响应异常，缺少具体原因码";
            case "lease_expired" -> "连接授权已到期";
            case "lease_ended" -> "连接授权已结束";
            case "lease_revoked" -> "连接授权已撤销";
            case "tunnel_closed" -> "本机 VPN 通道关闭";
            case "entry_timeout" -> "加速入口响应超时";
            case "probe_not_ready" -> "通道探测未就绪";
            case "probe_timeout" -> "通道探测超时";
            case "probe_submit_failed" -> "手机探测发送失败";
            case "probe_no_reply" -> "本轮等待期间未收到探测回包";
            case "probe_invalid" -> "探测回包校验未通过";
            case "probe_receive_failed" -> "接收探测回包时发生错误";
            case "probe_unstable" -> "有有效回包，未达到预热条件";
            case "path_unhealthy" -> "预热时通道健康状态中断";
            case "probe_socket_error","tunnel_not_found" -> TunnelService.warmupHint(reason);
            case "warmup_failed" -> "通道预热未通过";
            default -> "";
        };
        append(at,detail,ownerKey(device),diagnostic,dropped?Kind.DROPPED:Kind.FAILURE,seq);
    }
    private static void append(long at,String message,String owner,String diagnostic,Kind kind,int eventSeq){
        List<Runnable> notify;
        synchronized(LocalOperationLog.class){
            // Current clients retain distinct errors within an attempt. Only legacy rows
            // without source sequence numbers must collapse to one unambiguous card.
            if(!diagnostic.isEmpty())for(var iter=entries.iterator();iter.hasNext();){
                Entry entry=iter.next();
                if(!diagnostic.equals(entry.diagnostic)||!owner.equals(entry.owner))continue;
                if(eventSeq!=entry.eventSeq)continue;
                if(eventSeq!=0||kind!=Kind.DROPPED||entry.kind!=Kind.USAGE)return;
                iter.remove();
                break;
            }
            entries.addFirst(new Entry(++sequence,at,message,owner,diagnostic,kind,eventSeq));
            long cutoff=System.currentTimeMillis()-7*86400000L;
            while(!entries.isEmpty()&&(entries.size()>LIMIT||entries.peekLast().at<cutoff))entries.removeLast();
            persist();notify=new ArrayList<>(listeners);
        }
        for(Runnable listener:notify)listener.run();
    }
    // Generic exports remain limited to the original public operation log.
    static List<Entry> snapshot(){return snapshotFor("");}
    static synchronized List<Entry> snapshotFor(String device){
        String owner=ownerKey(device);
        List<Entry> result=new ArrayList<>();
        LinkedHashSet<String> shown=new LinkedHashSet<>();
        for(Entry entry:entries)
            if(entry.owner.isEmpty()||entry.owner.equals(owner)&&shown.add(entry.diagnostic))result.add(entry);
        return result;
    }
    static synchronized List<Entry> errorsFor(String device){
        String owner=ownerKey(device);
        List<Entry> result=new ArrayList<>();
        if(owner.isEmpty())return result;
        long cutoff=System.currentTimeMillis()-7*86400000L;
        for(Entry entry:entries)if(entry.at>=cutoff && entry.owner.equals(owner) && !entry.diagnostic.isEmpty())
            result.add(entry);
        return result;
    }
    static synchronized void listen(Runnable listener){listeners.add(listener);}
    static synchronized void remove(Runnable listener){listeners.remove(listener);}
    static void clear(){clearFor(null);}
    static void clearFor(String device){
        List<Runnable> notify;
        synchronized(LocalOperationLog.class){
            String owner=device==null?null:ownerKey(device);
            entries.removeIf(entry->owner==null||entry.owner.isEmpty()||entry.owner.equals(owner));
            persist();
            notify=new ArrayList<>(listeners);
        }
        for(Runnable listener:notify)listener.run();
    }
    private LocalOperationLog(){}
}
