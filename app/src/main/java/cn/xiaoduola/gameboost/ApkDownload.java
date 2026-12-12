package cn.xiaoduola.gameboost;

import android.content.Context;
import android.os.SystemClock;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.regex.*;
import org.json.JSONObject;

/** Hash-bound resumable download with three bounded ranges for larger APKs. */
final class ApkDownload implements AutoCloseable {
    interface Progress {void update(long bytes,long total,long speed);default void state(String value){}}
    interface ConnectionOpener {HttpURLConnection open(URL url)throws Exception;}
    private static final Object LOCK=new Object();
    private static final int LANES=3,RETRIES=3,READ_TIMEOUT=10000;
    private static final long PARALLEL_MIN=4L*1024*1024;
    private final Context context;
    private final ConnectionOpener opener;
    private final Set<HttpURLConnection> connections=ConcurrentHashMap.newKeySet();
    private volatile boolean cancelled;
    ApkDownload(Context c){this(c,url->NetworkPaths.direct(c.getApplicationContext(),url));}
    ApkDownload(Context c,ConnectionOpener opener){context=c.getApplicationContext();this.opener=opener;}
    boolean isCancelled(){return cancelled;}
    static File directory(Context c){File dir=new File(c.getCacheDir(),"app-updates");if(!dir.isDirectory()&&!dir.mkdirs())throw new IllegalStateException("无法创建更新缓存");return dir;}
    static File file(Context c,JSONObject r){return new File(directory(c),r.optLong("version_code")+"-"+r.optString("sha256")+".apk");}
    static void validate(JSONObject r)throws IOException{
        if(!r.optString("sha256").matches("[a-fA-F0-9]{64}")||r.optLong("size")<=0||r.optLong("size")>250L*1024*1024||!MessageHub.newer(r))throw new IOException("更新信息不完整，请联系管理员");
        try{URL u=new URL(r.getString("url"));if(!"https".equals(u.getProtocol())||u.getHost().isEmpty()||u.getUserInfo()!=null)throw new IOException("安装包须使用 HTTPS");}catch(org.json.JSONException e){throw new IOException("缺少下载地址",e);}
    }
    static void cleanup(Context c){File dir=new File(c.getCacheDir(),"app-updates");File[] files=dir.listFiles();if(files==null)return;for(File f:files){int split=f.getName().indexOf('-');if(split<1)continue;try{if(Long.parseLong(f.getName().substring(0,split))<=BuildConfig.VERSION_CODE)f.delete();}catch(NumberFormatException ignored){}}}
    File run(JSONObject release,Progress progress)throws Exception{synchronized(LOCK){return transfer(release,progress);}}
    private File part(File target,int index){return new File(target.getParentFile(),target.getName()+".part"+index);}
    private void remove(File f)throws IOException{if(f.exists()&&!f.delete())throw new IOException("无法清理更新残包，请检查存储空间");}
    private File transfer(JSONObject r,Progress progress)throws Exception{
        check();validate(r);File target=file(context,r);long total=r.getLong("size");
        if(target.length()>total)remove(target);
        if(target.length()<total){
            boolean complete=false;
            if(total>=PARALLEL_MIN)complete=parallel(r,target,total,progress);
            if(!complete)single(r,target,total,progress);
        }
        check();progress.state("下载完成，正在校验安装包…");
        if(!sha256(target).equalsIgnoreCase(r.getString("sha256"))){remove(target);for(int i=0;i<LANES;i++)remove(part(target,i));throw new IOException("SHA-256 校验失败，残包已清理，请重试");}
        check();for(int i=0;i<LANES;i++)part(target,i).delete();return target;
    }
    private void seedParts(File target,long total)throws Exception{
        if(!target.exists()||target.length()==0)return;
        try(RandomAccessFile source=new RandomAccessFile(target,"r")){
            byte[] block=new byte[128*1024];long length=source.length();
            for(int i=0;i<LANES;i++){
                long start=total*i/LANES,end=total*(i+1)/LANES,size=Math.max(0,Math.min(end,length)-start);File chunk=part(target,i);
                if(chunk.length()>=size)continue;
                try(RandomAccessFile out=new RandomAccessFile(chunk,"rw")){source.seek(start);out.setLength(0);for(long left=size;left>0;){check();int n=source.read(block,0,(int)Math.min(block.length,left));if(n<0)throw new EOFException();out.write(block,0,n);left-=n;}}
            }
        }
        remove(target);
    }
    private boolean parallel(JSONObject r,File target,long total,Progress progress)throws Exception{
        seedParts(target,total);Meter meter=new Meter(total,progress);int probe=-1;
        for(int i=0;i<LANES;i++){File chunk=part(target,i);long size=total*(i+1)/LANES-total*i/LANES;if(chunk.length()>size)remove(chunk);meter.seed(i,chunk.length());if(chunk.length()<size&&probe<0)probe=i;}
        meter.begin();HttpURLConnection prepared=null;
        if(probe>=0){
            try{prepared=open(r,total*probe/LANES+part(target,probe).length(),total*(probe+1)/LANES-1,total,true);}
            catch(NoRanges unsupported){joinParts(target,total,false);return false;}
            catch(IOException e){if(e instanceof InvalidResponse||e instanceof HttpFailure h&&!h.retryable())throw e;/* A worker retries this exact range. */}
        }
        AtomicBoolean stop=new AtomicBoolean();ExecutorService pool=Executors.newFixedThreadPool(LANES,run->{Thread t=new Thread(run,"apk-range");t.setDaemon(true);return t;});CompletionService<Void> done=new ExecutorCompletionService<>(pool);Exception failure=null;
        try{
            for(int i=0;i<LANES;i++){
                final int index=i;final HttpURLConnection initial=i==probe?prepared:null;
                done.submit(()->{transferPart(r,target,index,total,meter,stop,initial);return null;});
            }
            for(int i=0;i<LANES;i++)try{done.take().get();}catch(ExecutionException e){Throwable cause=e.getCause();throw cause instanceof Exception?(Exception)cause:new IOException("分段下载失败",cause);}
        }catch(Exception e){failure=e;stop.set(true);disconnectAll();}
        finally{pool.shutdownNow();if(!pool.awaitTermination(READ_TIMEOUT+3000L,TimeUnit.MILLISECONDS)&&failure==null)failure=new IOException("下载连接正在关闭，请稍后继续");disconnectAll();}
        check();
        if(failure instanceof NoRanges){joinParts(target,total,false);return false;}
        if(failure!=null)throw failure;
        progress.state("分段下载完成，正在合并与校验…");joinParts(target,total,true);return true;
    }
    private void transferPart(JSONObject r,File target,int index,long total,Meter meter,AtomicBoolean stop,HttpURLConnection prepared)throws Exception{
        File chunk=part(target,index);long start=total*index/LANES,end=total*(index+1)/LANES-1,size=end-start+1;
        for(int attempt=0;attempt<RETRIES;attempt++){
            check(stop);long offset=chunk.length();if(offset==size)return;HttpURLConnection http=null;
            try{
                http=prepared!=null?prepared:open(r,start+offset,end,total,true);prepared=null;
                try(InputStream in=new BufferedInputStream(http.getInputStream(),128*1024);RandomAccessFile out=new RandomAccessFile(chunk,"rw")){
                    out.seek(offset);byte[] block=new byte[128*1024];int n;
                    while((n=in.read(block))!=-1){check(stop);if(offset+n>size){out.setLength(0);throw new InvalidResponse("分段长度与更新信息不符");}out.write(block,0,n);offset+=n;meter.set(index,offset);}out.getFD().sync();
                }
                if(offset!=size)throw new EOFException("下载中断");return;
            }catch(IOException e){check(stop);if(e instanceof InvalidResponse||e instanceof NoRanges||e instanceof HttpFailure h&&!h.retryable()||attempt==RETRIES-1)throw e;retry(meter.progress,attempt);}
            finally{disconnect(http);if(prepared!=null){disconnect(prepared);prepared=null;}}
        }
    }
    private void single(JSONObject r,File target,long total,Progress progress)throws Exception{
        Meter meter=new Meter(total,progress);meter.seed(0,target.length());meter.begin();
        for(int attempt=0;attempt<RETRIES;attempt++){
            check();long offset=target.length();if(offset==total)return;HttpURLConnection http=null;
            try{
                http=open(r,offset,total-1,total,false);if(http.getResponseCode()==200)offset=0;meter.set(0,offset);
                try(InputStream in=new BufferedInputStream(http.getInputStream(),128*1024);RandomAccessFile out=new RandomAccessFile(target,"rw")){
                    if(offset==0)out.setLength(0);out.seek(offset);byte[] block=new byte[128*1024];int n;
                    while((n=in.read(block))!=-1){check();if(offset+n>total){out.setLength(0);throw new InvalidResponse("安装包超过预期大小");}out.write(block,0,n);offset+=n;meter.set(0,offset);}out.getFD().sync();
                }
                if(offset!=total)throw new EOFException("下载中断，可继续下载");return;
            }catch(IOException e){check();if(e instanceof HttpFailure h&&h.code==416){remove(target);}else if(e instanceof InvalidResponse||e instanceof HttpFailure h&&!h.retryable())throw e;if(attempt==RETRIES-1)throw e;retry(progress,attempt);}
            finally{disconnect(http);}
        }
    }
    private void retry(Progress progress,int attempt)throws Exception{progress.state("网络中断，正在自动续传（"+(attempt+2)+"/"+RETRIES+"）…");for(int i=0;i<3+attempt*3;i++){check();Thread.sleep(100);}}
    private void joinParts(File target,long total,boolean complete)throws Exception{
        try(RandomAccessFile out=new RandomAccessFile(target,"rw")){
            out.setLength(0);byte[] block=new byte[128*1024];
            for(int i=0;i<LANES;i++){
                File chunk=part(target,i);long size=total*(i+1)/LANES-total*i/LANES;
                if(!chunk.exists()){if(complete)throw new EOFException("分段文件缺失");break;}
                long copied=0;try(InputStream in=new FileInputStream(chunk)){int n;while((n=in.read(block))!=-1){check();if(copied+n>size)throw new InvalidResponse("分段文件长度无效");out.write(block,0,n);copied+=n;}}
                if(copied<size){if(complete)throw new EOFException("分段文件未完成");break;}
            }
            out.getFD().sync();
        }
    }
    private HttpURLConnection open(JSONObject r,long start,long end,long total,boolean bounded)throws Exception{
        URL url=new URL(r.getString("url"));HttpURLConnection http=null;
        try{
            for(int redirects=0;redirects<=5;redirects++){
                check();http=opener.open(url);connections.add(http);http.setConnectTimeout(10000);http.setReadTimeout(READ_TIMEOUT);http.setInstanceFollowRedirects(false);http.setRequestProperty("Accept-Encoding","identity");
                if(bounded||start>0)http.setRequestProperty("Range","bytes="+start+"-"+(bounded?end:""));
                int code=http.getResponseCode();
                if(code==301||code==302||code==303||code==307||code==308){String location=http.getHeaderField("Location");disconnect(http);http=null;if(location==null||redirects==5)throw new InvalidResponse("下载重定向异常");url=new URL(url,location);if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null)throw new InvalidResponse("下载重定向不安全");continue;}
                if(bounded&&code==200)throw new NoRanges();
                if(code!=200&&code!=206)throw new HttpFailure(code);
                String encoding=http.getContentEncoding();if(encoding!=null&&!"identity".equalsIgnoreCase(encoding))throw new InvalidResponse("下载响应编码无效");
                if(code==206)validateRange(http.getHeaderField("Content-Range"),start,bounded?end:total-1,total);
                long expected=code==200?total:end-start+1,declared=http.getContentLengthLong();if(declared>=0&&declared!=expected)throw new InvalidResponse("安装包长度与发布信息不符");return http;
            }
            throw new InvalidResponse("下载重定向异常");
        }catch(Exception e){disconnect(http);throw e;}
    }
    static void validateRange(String value,long offset,long total)throws IOException{validateRange(value,offset,total-1,total);}
    static void validateRange(String value,long offset,long end,long total)throws IOException{
        Matcher m=Pattern.compile("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matcher(value==null?"":value);
        try{if(!m.matches()||Long.parseLong(m.group(1))!=offset||Long.parseLong(m.group(2))!=end||Long.parseLong(m.group(3))!=total)throw new InvalidResponse("服务器断点响应无效，请重试");}catch(NumberFormatException e){throw new InvalidResponse("服务器断点响应无效");}
    }
    static String sha256(File file)throws Exception{MessageDigest sha=MessageDigest.getInstance("SHA-256");try(InputStream in=new BufferedInputStream(new FileInputStream(file),128*1024)){byte[] b=new byte[128*1024];int n;while((n=in.read(b))!=-1)sha.update(b,0,n);}StringBuilder result=new StringBuilder();for(byte b:sha.digest())result.append(String.format(Locale.ROOT,"%02x",b&255));return result.toString();}
    private static final class InvalidResponse extends IOException{InvalidResponse(String text){super(text);}}
    private static final class NoRanges extends IOException{}
    static final class HttpFailure extends IOException{final int code;HttpFailure(int code){super(code==404||code==410?"安装包已更新，请关闭弹窗后重新检查更新":"下载失败 HTTP "+code);this.code=code;}boolean retryable(){return code==408||code==429||code>=500&&code<=599;}}
    private static final class Meter{
        final Progress progress;final long total;final AtomicLongArray bytes=new AtomicLongArray(LANES);long mark,started,last;
        Meter(long total,Progress progress){this.total=total;this.progress=progress;}
        void seed(int index,long value){bytes.set(index,value);}
        synchronized long sum(){long sum=0;for(int i=0;i<LANES;i++)sum+=bytes.get(i);return sum;}
        synchronized void begin(){mark=sum();started=last=SystemClock.elapsedRealtime();progress.update(mark,total,0);}
        synchronized void set(int index,long value){bytes.set(index,value);long sum=sum(),at=SystemClock.elapsedRealtime();if(at-last>=200||sum==total){progress.update(sum,total,Math.max(0,sum-mark)*1000/Math.max(1,at-started));last=at;if(at-started>=1000){mark=sum;started=at;}}}
    }
    private void check()throws IOException{if(cancelled||Thread.currentThread().isInterrupted())throw new IOException("已暂停，可继续下载");}
    private void check(AtomicBoolean stop)throws IOException{check();if(stop.get())throw new IOException("下载连接已停止");}
    private void disconnect(HttpURLConnection http){if(http!=null){connections.remove(http);http.disconnect();}}
    private void disconnectAll(){for(HttpURLConnection http:connections)http.disconnect();}
    @Override public void close(){cancelled=true;Thread release=new Thread(this::disconnectAll,"apk-cancel");release.setDaemon(true);release.start();}
}
