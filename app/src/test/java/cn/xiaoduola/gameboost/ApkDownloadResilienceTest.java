package cn.xiaoduola.gameboost;

import android.content.Context;
import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class ApkDownloadResilienceTest {
    Context context;byte[] bytes;JSONObject info;
    @Before public void setup()throws Exception{
        context=RuntimeEnvironment.getApplication();bytes=new byte[4*1024*1024+113];new Random(153).nextBytes(bytes);
        File f=File.createTempFile("apk-hash",".tmp",context.getCacheDir());Files.write(f.toPath(),bytes);
        info=new JSONObject().put("version_code",BuildConfig.VERSION_CODE+1).put("version_name","next").put("size",bytes.length).put("sha256",ApkDownload.sha256(f)).put("url","https://example.com/app.apk");assertTrue(f.delete());
    }
    class Server implements ApkDownload.ConnectionOpener {
        final List<String> requests=Collections.synchronizedList(new ArrayList<>());
        final AtomicInteger active=new AtomicInteger(),peak=new AtomicInteger(),faults=new AtomicInteger();
        volatile boolean ignoreRanges,invalidRange,corrupt,disconnectStreams,pause,failOnce;
        volatile int httpFailure;
        CountDownLatch concurrent;
        public HttpURLConnection open(URL url){return new HttpURLConnection(url){
            long start,end;int code,response;boolean entered;
            @Override public int getResponseCode(){
                if(response!=0)return response;String range=getRequestProperty("Range");requests.add(range==null?"full":range);code=range==null||ignoreRanges?200:206;
                start=0;end=bytes.length-1;if(code==206){String[] parts=range.substring(6).split("-",-1);start=Long.parseLong(parts[0]);if(!parts[1].isEmpty())end=Long.parseLong(parts[1]);}
                if(httpFailure!=0&&faults.getAndIncrement()==0)return response=httpFailure;return response=code;
            }
            @Override public String getHeaderField(String key){return "Content-Range".equals(key)?"bytes "+(invalidRange?start+1:start)+"-"+end+"/"+bytes.length:null;}
            @Override public long getContentLengthLong(){return end-start+1;}
            @Override public InputStream getInputStream()throws IOException{
                entered=true;int count=active.incrementAndGet();peak.accumulateAndGet(count,Math::max);
                if(concurrent!=null){concurrent.countDown();try{if(!concurrent.await(5,TimeUnit.SECONDS))throw new IOException("workers did not overlap");}catch(InterruptedException e){throw new IOException(e);}}
                boolean fault=failOnce&&faults.getAndIncrement()==0;long initial=start;
                return new InputStream(){long pos=initial;boolean failed;
                    public int read()throws IOException{byte[] b=new byte[1];int n=read(b,0,1);return n<0?-1:b[0]&255;}
                    public int read(byte[] b,int off,int len)throws IOException{
                        if(disconnectStreams)throw new SocketException("closed");
                        if(pause){try{Thread.sleep(2);}catch(InterruptedException e){throw new IOException(e);}len=Math.min(len,4096);}
                        if(fault&&!failed&&pos-initial>=131072){failed=true;throw new SocketTimeoutException("simulated read stall");}
                        if(pos>end)return -1;int n=(int)Math.min(len,end-pos+1);System.arraycopy(bytes,(int)pos,b,off,n);if(corrupt&&pos==0)b[off]^=1;pos+=n;return n;
                    }
                };
            }
            @Override public void disconnect(){if(entered){entered=false;active.decrementAndGet();}}
            @Override public void connect(){}@Override public boolean usingProxy(){return false;}
        };}
    }
    private ApkDownload.Progress quiet(){return (b,t,s)->{};}
    private void exact(File f)throws Exception{assertArrayEquals(bytes,Files.readAllBytes(f.toPath()));for(int i=0;i<3;i++)assertFalse(new File(f+".part"+i).exists());}
    @Test public void threeRangesOverlapAndMergeWithoutHoles()throws Exception{
        Server server=new Server();server.concurrent=new CountDownLatch(3);exact(new ApkDownload(context,server).run(info,quiet()));assertEquals(3,server.peak.get());assertEquals(3,server.requests.size());assertTrue(server.requests.stream().allMatch(s->s.matches("bytes=[0-9]+-[0-9]+")));
        new ApkDownload(context,u->{throw new AssertionError("verified cache needs no network");}).run(info,quiet());
    }
    @Test public void readTimeoutRetriesOnlyMissingBytes()throws Exception{
        Server server=new Server();server.failOnce=true;exact(new ApkDownload(context,server).run(info,quiet()));assertEquals(4,server.requests.size());
        assertTrue(server.requests.stream().anyMatch(s->{long offset=Long.parseLong(s.substring(6,s.indexOf('-')));return offset!=0&&offset!=bytes.length/3&&offset!=bytes.length*2L/3;}));
    }
    @Test public void transientServerErrorAutomaticallyRecovers()throws Exception{Server server=new Server();server.httpFailure=503;exact(new ApkDownload(context,server).run(info,quiet()));assertTrue(server.requests.size()>=4);}
    @Test public void ignoredRangesSafelyFallBackToSingleConnection()throws Exception{
        File f=ApkDownload.file(context,info);Files.write(f.toPath(),Arrays.copyOf(bytes,300000));Server server=new Server();server.ignoreRanges=true;exact(new ApkDownload(context,server).run(info,quiet()));assertEquals(2,server.requests.size());assertEquals("bytes=300000-",server.requests.get(1));
    }
    @Test public void existingContiguousPartialBecomesRangesWithoutLosingProgress()throws Exception{
        File f=ApkDownload.file(context,info);int cached=bytes.length/2;Files.write(f.toPath(),Arrays.copyOf(bytes,cached));Server server=new Server();exact(new ApkDownload(context,server).run(info,quiet()));assertEquals(2,server.requests.size());assertTrue(server.requests.stream().anyMatch(s->s.startsWith("bytes="+cached+"-")));
    }
    @Test public void pauseKeepsChunksAndNewTaskContinuesThem()throws Exception{
        Server server=new Server();server.pause=true;ApkDownload task=new ApkDownload(context,server);ExecutorService executor=Executors.newSingleThreadExecutor();CountDownLatch progressed=new CountDownLatch(1);
        Future<?> result=executor.submit(()->{try{task.run(info,(b,t,s)->{if(b>100000)progressed.countDown();});throw new AssertionError("cancel completed unexpectedly");}catch(IOException expected){}catch(Exception e){throw new RuntimeException(e);}});
        try{long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);long cached=0;while(System.nanoTime()<until){cached=0;for(int i=0;i<3;i++)cached+=new File(ApkDownload.file(context,info)+".part"+i).length();if(cached>100000)break;Thread.sleep(5);}assertTrue(cached>100000);task.close();result.get(5,TimeUnit.SECONDS);File f=ApkDownload.file(context,info);long saved=0;for(int i=0;i<3;i++)saved+=new File(f+".part"+i).length();assertTrue(saved>0&&saved<bytes.length);Server resumed=new Server();exact(new ApkDownload(context,resumed).run(info,quiet()));assertTrue(resumed.requests.stream().anyMatch(s->{long v=Long.parseLong(s.substring(6,s.indexOf('-')));return v!=0&&v!=bytes.length/3&&v!=bytes.length*2L/3;}));}finally{task.close();executor.shutdownNow();}
    }
    @Test public void wrongRangeAndHashFailClosed()throws Exception{
        Server server=new Server();server.invalidRange=true;try{new ApkDownload(context,server).run(info,quiet());fail();}catch(IOException expected){assertFalse(ApkDownload.file(context,info).exists());}
        server=new Server();server.corrupt=true;try{new ApkDownload(context,server).run(info,quiet());fail();}catch(IOException expected){assertTrue(expected.getMessage().contains("SHA-256"));}assertFalse(ApkDownload.file(context,info).exists());
    }
    @Test public void stalePackageReportsRecheckWithoutEndlessRetry()throws Exception{
        Server server=new Server();server.httpFailure=404;server.invalidRange=true;try{new ApkDownload(context,server).run(info,quiet());fail();}catch(IOException expected){assertEquals(1,server.requests.size());assertTrue(expected.getMessage().contains("重新检查更新"));}
    }
}
